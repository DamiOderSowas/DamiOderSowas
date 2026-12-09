#include "e2/Engine.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace e2 {

namespace {
constexpr int kSub = 32;                 // control rate sub block
constexpr int16_t kNoMotion = MotionLane::kEmpty;
// Summing-bus headroom (-8 dB): 16 parts at nominal level must not drive the
// safety limiter permanently. Master volume is applied on top of this.
constexpr float kMixHeadroom = 0.4f;

inline float hermite(const float* d, int frames, int i, float f) {
    auto at = [&](int k) { return (k >= 0 && k < frames) ? d[k] : 0.0f; };
    const float xm1 = at(i - 1), x0 = at(i), x1 = at(i + 1), x2 = at(i + 2);
    const float c = (x1 - xm1) * 0.5f;
    const float v = x0 - x1;
    const float w = c + v;
    const float a = w + v + (x2 - x0) * 0.5f;
    const float b = w + a;
    return ((a * f - b) * f + c) * f + x0;
}

float lfoPeriodSeconds(int speed, bool sync, float tempo) {
    if (sync) {
        static const float beats[] = {64, 32, 16, 8, 4, 3, 2, 1.5f, 1, 0.75f, 0.5f, 0.375f, 0.25f, 0.1875f, 0.125f, 0.0625f};
        int i = speed * 16 / 128;
        return beats[i] * 60.0f / tempo;
    }
    return 1.0f / (0.05f * std::pow(600.0f, static_cast<float>(speed) / 127.0f));
}
}  // namespace

struct Engine::Voice {
    bool active = false;
    int part = -1;
    int note = 60;
    int sampleNo = 0;
    const Sample* smp = nullptr;
    double pos = 0.0;
    bool reverse = false;
    float velGain = 1.0f;
    Envelope env;
    Svf fL, fR;
    Lfo lfo;
    int64_t gateRemaining = -1;   // samples until note-off, -1 = held
    float glideSemis = 0.0f;      // current glide offset (decays to 0)
    float glideCoef = 0.0f;
    uint32_t age = 0;
    bool stealing = false;
};

struct Engine::PartRuntime {
    FxUnit ifx;
    Lfo lfo;
    float lastNote = 60.0f;
    float peak = 0.0f;
    bool hasTail = false;
    int heldNotes = 0;
};

Engine::Engine() = default;
Engine::~Engine() = default;

void Engine::init(float sampleRate, int maxBlock) {
    sr_ = sampleRate;
    maxBlock_ = maxBlock;
    patterns_.reset(new Pattern[kNumPatterns]);
    for (int i = 0; i < kNumPatterns; ++i) patterns_[i].reset();
    staging_.reset();
    voices_.reset(new Voice[kVoicePool]);
    parts_.reset(new PartRuntime[kNumParts]);
    for (int p = 0; p < kNumParts; ++p) {
        parts_[p].ifx.init(sr_, 2.2f);
        parts_[p].ifx.setType(&kIfxTypes[0]);
        parts_[p].lfo.rng = 1000u + static_cast<uint32_t>(p) * 7919u;
    }
    for (int v = 0; v < kVoicePool; ++v) voices_[v].lfo.rng = 333u + static_cast<uint32_t>(v) * 104729u;
    mfx_.init(sr_, 8.0f);
    mfx_.setType(&kMfxTypes[0]);
    mfxMix_.init(sr_, 8.0f, 0.0f);
    limiter_.init(sr_);
    bufL_.reset(new float[kSub]);
    bufR_.reset(new float[kSub]);
    partL_.reset(new float[kSub]);
    partR_.reset(new float[kSub]);
    sendL_.reset(new float[kSub]);
    sendR_.reset(new float[kSub]);
    for (auto& row : motionValue_) for (auto& v : row) v = kNoMotion;
    for (auto& row : motionOverride_) for (auto& v : row) v = false;
    // warm up function-static tables so the audio thread never constructs them
    (void)modType(1);
    (void)gateArp(1);
}

void Engine::drainCommands() {
    Command c;
    while (queue_.pop(c)) handle(c);
}

float Engine::stepLengthSamples() const {
    const Pattern& pat = patterns_[curPattern_];
    const float beatS = 60.0f / clampf(pat.p.tempo, kMinTempo, kMaxTempo);
    float stepS;
    switch (pat.p.beat) {
        case BEAT_32: stepS = beatS / 8.0f; break;
        case BEAT_8TRI: stepS = beatS / 3.0f; break;
        case BEAT_16TRI: stepS = beatS / 6.0f; break;
        default: stepS = beatS / 4.0f; break;
    }
    return stepS * sr_;
}

int Engine::swingOffsetSamples(int step) const {
    const int sw = patterns_[curPattern_].p.swing;
    if (sw == 0) return 0;
    const bool odd = (step & 1) != 0;
    if ((sw > 0 && odd) || (sw < 0 && !odd && step != 0))
        return static_cast<int>(std::fabs(static_cast<float>(sw)) / 100.0f * stepLengthSamples());
    return 0;
}

int Engine::effectiveParam(int part, int param) const {
    const int16_t mv = motionValue_[part][param];
    if (mv != kNoMotion && !motionOverride_[part][param] && patterns_[curPattern_].parts[part].params.v[P_MOTION_SEQ] != 0)
        return mv;
    return patterns_[curPattern_].parts[part].params.v[param];
}

Engine::Voice* Engine::allocVoice(int part, int note) {
    (void)note;
    int active = 0;
    Voice* freeV = nullptr;
    for (int i = 0; i < kVoicePool; ++i) {
        Voice& v = voices_[i];
        if (!v.active) { if (!freeV) freeV = &v; }
        else if (!v.stealing) ++active;
    }
    if (active >= polyLimit_) {
        // steal: prefer normal-priority parts, then the oldest voice
        Voice* victim = nullptr;
        for (int i = 0; i < kVoicePool; ++i) {
            Voice& v = voices_[i];
            if (!v.active || v.stealing) continue;
            const bool hi = patterns_[curPattern_].parts[v.part].params.v[P_PRIORITY] != 0;
            if (!victim) { victim = &v; continue; }
            const bool vhi = patterns_[curPattern_].parts[victim->part].params.v[P_PRIORITY] != 0;
            if ((vhi && !hi) || (vhi == hi && v.age < victim->age)) victim = &v;
        }
        if (victim) { victim->env.kill(sr_); victim->stealing = true; }
    }
    return freeV;  // may be null if the whole pool (incl. spare slots) is busy
}

void Engine::startNote(int part, int note, int velocity, int gateSamples, bool fromSequencer) {
    (void)fromSequencer;
    Pattern& pat = current();
    const PartParams& pp = pat.parts[part].params;
    const int sampleNo = pp.v[P_SAMPLE];
    const Sample* smp = bank_.get(sampleNo);
    if (!smp || smp->frames <= 0) return;
    PartRuntime& pr = parts_[part];
    const int assign = pp.v[P_VOICE_ASSIGN];

    // Alt 13-14 / Alt 15-16: the two parts choke each other
    auto choke = [&](int other) {
        for (int i = 0; i < kVoicePool; ++i)
            if (voices_[i].active && voices_[i].part == other && !voices_[i].stealing) {
                voices_[i].env.kill(sr_);
                voices_[i].stealing = true;
            }
    };
    if (pat.p.alt1314 && (part == 12 || part == 13)) choke(part == 12 ? 13 : 12);
    if (pat.p.alt1516 && (part == 14 || part == 15)) choke(part == 14 ? 15 : 14);

    const float glideS = knobToSeconds(static_cast<float>(effectiveParam(part, P_GLIDE)), 0.001f, 2.0f);
    const bool glideOn = effectiveParam(part, P_GLIDE) > 0;

    if (assign <= 1) {  // Mono1 / Mono2
        for (int i = 0; i < kVoicePool; ++i) {
            Voice& v = voices_[i];
            if (!v.active || v.part != part || v.stealing) continue;
            if (assign == 1 && v.env.stage != Envelope::Release && v.env.stage != Envelope::Idle) {
                // Mono2 = legato: keep the voice, glide to the new note
                v.glideSemis = static_cast<float>(v.note - note) + v.glideSemis;
                v.glideCoef = glideOn ? std::exp(-1.0f / (glideS * sr_ / 4.0f)) : 0.0f;
                v.note = note;
                v.gateRemaining = gateSamples;
                v.velGain = 0.25f + 0.75f * static_cast<float>(velocity) / 127.0f;
                pr.lastNote = static_cast<float>(note);
                return;
            }
            v.env.kill(sr_);
            v.stealing = true;
        }
    } else if (assign == 3) {  // Poly2: same note retriggers
        for (int i = 0; i < kVoicePool; ++i) {
            Voice& v = voices_[i];
            if (v.active && v.part == part && v.note == note && !v.stealing) { v.env.kill(sr_); v.stealing = true; }
        }
    }

    Voice* v = allocVoice(part, note);
    if (!v) return;
    v->active = true;
    v->stealing = false;
    v->part = part;
    v->note = note;
    v->sampleNo = sampleNo;
    v->smp = smp;
    v->reverse = effectiveParam(part, P_REVERSE) != 0;
    const double startFrac = static_cast<double>(effectiveParam(part, P_START)) / 1024.0;
    v->pos = v->reverse ? (smp->frames - 1) * (1.0 - startFrac) : (smp->frames - 1) * startFrac;
    v->velGain = 0.25f + 0.75f * static_cast<float>(velocity) / 127.0f;
    v->gateRemaining = gateSamples;
    v->glideSemis = glideOn ? pr.lastNote - static_cast<float>(note) : 0.0f;
    v->glideCoef = glideOn ? std::exp(-1.0f / (glideS * sr_ / 4.0f)) : 0.0f;
    v->age = ++voiceAge_;
    v->fL.reset();
    v->fR.reset();
    const bool ampEg = effectiveParam(part, P_AMP_EG) != 0;
    float attackS = static_cast<float>(effectiveParam(part, P_ATTACK)) <= 0 ? 0.0f
                    : knobToSeconds(static_cast<float>(effectiveParam(part, P_ATTACK)), 0.001f, 5.0f);
    if ((startFrac > 0.0 || v->reverse) && attackS < 0.0015f) attackS = 0.0015f;  // de-click mid-sample starts
    const float decayS = knobToSeconds(static_cast<float>(effectiveParam(part, P_DECAY)), 0.01f, 10.0f);
    v->env.start(sr_, attackS, decayS, ampEg);
    const ModType& mt = modType(pp.v[P_MOD_TYPE]);
    if (mt.keySync) { v->lfo.reset(0.0f); pr.lfo.reset(0.0f); }
    else v->lfo.phase = pr.lfo.phase;
    pr.lastNote = static_cast<float>(note);
    status_.partTrig[part].fetch_add(1, std::memory_order_relaxed);
}

void Engine::releaseNote(int part, int note) {
    for (int i = 0; i < kVoicePool; ++i) {
        Voice& v = voices_[i];
        if (v.active && v.part == part && (note < 0 || v.note == note) && !v.stealing) {
            v.gateRemaining = 0;
        }
    }
}

void Engine::processStep(int step) {
    Pattern& pat = current();
    const float stepLen = stepLengthSamples();
    // 1) motion sequence: step values
    for (int l = 0; l < kMaxMotionLanes; ++l) {
        const MotionLane& lane = pat.motion[l];
        if (lane.part < 0) continue;
        const int16_t val = lane.values[step];
        if (val == kNoMotion) continue;
        const int mode = pat.parts[lane.part].params.v[P_MOTION_SEQ];
        if (mode == 0) continue;
        if (mode == 2 && !pat.parts[lane.part].steps[step].on) continue;  // Trig Hold
        motionValue_[lane.part][lane.param] = val;
    }
    // 2) note triggers
    const uint16_t mute = pat.p.muteMask | songMute_;
    for (int p = 0; p < kNumParts; ++p) {
        const Step& s = pat.parts[p].steps[step];
        if (!s.on) continue;
        if ((mute >> p) & 1u) continue;
        if (solo_ >= 0 && solo_ != p) continue;
        int gate;
        if (s.gate >= kGateTie) gate = static_cast<int>(stepLen * 1.05f);
        else gate = std::max(static_cast<int>(stepLen * static_cast<float>(s.gate) / 96.0f), static_cast<int>(sr_ * 0.002f));
        const int nc = s.noteCount == 0 ? 1 : s.noteCount;
        for (int k = 0; k < nc; ++k) {
            const int note = s.noteCount == 0 ? kDefaultNote : s.notes[k];
            startNote(p, note, s.velocity, gate, true);
        }
    }
    status_.step.store(step, std::memory_order_relaxed);
}

void Engine::advancePatternEnd() {
    status_.loops.fetch_add(1, std::memory_order_relaxed);
    for (auto& row : motionOverride_) for (auto& v : row) v = false;
    int next = -1;
    if (songMode_ && song_.sectionCount > 0) {
        if (++songRepeat_ >= std::max<int>(1, song_.sections[songSection_].repeats)) {
            songRepeat_ = 0;
            if (++songSection_ >= song_.sectionCount) { songMode_ = false; playing_ = false; songSection_ = 0; status_.songSection.store(-1); status_.playing.store(false); return; }
            next = song_.sections[songSection_].pattern;
        }
        songMute_ = song_.sections[songSection_].muteMask;
        status_.songSection.store(songSection_);
    } else if (queuedPattern_ >= 0) {
        next = queuedPattern_;
        queuedPattern_ = -1;
        chainCount_ = 0;
    } else if (chainEnabled_ && current().p.chainTo >= 0) {
        if (++chainCount_ >= std::max<int>(1, current().p.chainRepeat)) {
            chainCount_ = 0;
            next = current().p.chainTo;
        }
    }
    if (next >= 0 && next < kNumPatterns && next != curPattern_) {
        curPattern_ = next;
        for (auto& row : motionValue_) for (auto& v : row) v = kNoMotion;
        if (songMode_ && song_.sections[songSection_].tempo > 0.0f) current().p.tempo = song_.sections[songSection_].tempo;
        mfx_.setType(&kMfxTypes[std::clamp<int>(current().p.mfxType, 1, kNumMfxTypes) - 1]);
        status_.pattern.store(curPattern_);
    }
}

void Engine::handle(const Command& c) {
    switch (c.type) {
        case C_PLAY:
            if (!playing_) {
                playing_ = true;
                step_ = 0;
                posInStep_ = 0.0;
                stepFired_ = false;
                chainCount_ = 0;
                for (auto& row : motionValue_) for (auto& v : row) v = kNoMotion;
            }
            status_.playing.store(true);
            break;
        case C_STOP:
            playing_ = false;
            songMode_ = false;
            songMute_ = 0;
            status_.songSection.store(-1);
            status_.playing.store(false);
            for (int i = 0; i < kVoicePool; ++i)
                if (voices_[i].active) voices_[i].gateRemaining = 0;  // release (one-shots ring out)
            break;
        case C_SET_TEMPO: current().p.tempo = clampf(c.f1, kMinTempo, kMaxTempo); break;
        case C_SET_PARAM:
            if (c.a >= 0 && c.a < kNumParts && c.b >= 0 && c.b < P_COUNT) {
                current().parts[c.a].params.v[c.b] = clampParam(c.b, c.i1);
                if (kParamInfo[c.b].motion) motionOverride_[c.a][c.b] = true;
                if (c.b == P_IFX_TYPE) parts_[c.a].ifx.setType(&kIfxTypes[current().parts[c.a].params.v[P_IFX_TYPE] - 1]);
            }
            break;
        case C_SET_STEP:
            if (c.a >= 0 && c.a < kNumParts && c.b >= 0 && c.b < kMaxSteps) {
                Step& s = current().parts[c.a].steps[c.b];
                s.on = c.c != 0;
                s.noteCount = c.noteCount;
                for (int k = 0; k < kMaxNotesPerStep; ++k) s.notes[k] = c.notes[k];
                s.velocity = static_cast<uint8_t>(std::clamp<int>(c.d, 1, 127));
                s.gate = static_cast<uint8_t>(std::clamp<int>(c.i1, 0, kGateTie));
            }
            break;
        case C_CLEAR_STEP:
            if (c.a >= 0 && c.a < kNumParts && c.b >= 0 && c.b < kMaxSteps) current().parts[c.a].steps[c.b].on = 0;
            break;
        case C_NOTE_ON:
            if (c.a >= 0 && c.a < kNumParts) startNote(c.a, c.b, std::clamp<int>(c.c, 1, 127), -1, false);
            break;
        case C_NOTE_OFF:
            if (c.a >= 0 && c.a < kNumParts) releaseNote(c.a, c.b);
            break;
        case C_ALL_NOTES_OFF:
            for (int i = 0; i < kVoicePool; ++i) if (voices_[i].active) { voices_[i].env.kill(sr_); voices_[i].stealing = true; }
            break;
        case C_SELECT_PATTERN:
            if (c.a >= 0 && c.a < kNumPatterns) {
                if (!playing_ || c.b) {
                    curPattern_ = c.a;
                    queuedPattern_ = -1;
                    for (auto& row : motionValue_) for (auto& v : row) v = kNoMotion;
                    if (c.b && playing_) { step_ = 0; posInStep_ = 0.0; stepFired_ = false; }
                    for (int p = 0; p < kNumParts; ++p)
                        parts_[p].ifx.setType(&kIfxTypes[std::clamp<int>(current().parts[p].params.v[P_IFX_TYPE], 1, kNumIfxTypes) - 1]);
                    mfx_.setType(&kMfxTypes[std::clamp<int>(current().p.mfxType, 1, kNumMfxTypes) - 1]);
                    status_.pattern.store(curPattern_);
                } else {
                    queuedPattern_ = c.a;  // e2 behaviour: switch at the end of the pattern
                }
            }
            break;
        case C_COMMIT_STAGED:
            if (c.a >= 0 && c.a < kNumPatterns) {
                std::memcpy(static_cast<void*>(&patterns_[c.a]), &staging_, sizeof(Pattern));
                if (c.a == curPattern_) {
                    for (int p = 0; p < kNumParts; ++p)
                        parts_[p].ifx.setType(&kIfxTypes[std::clamp<int>(current().parts[p].params.v[P_IFX_TYPE], 1, kNumIfxTypes) - 1]);
                    mfx_.setType(&kMfxTypes[std::clamp<int>(current().p.mfxType, 1, kNumMfxTypes) - 1]);
                }
            }
            stagingBusy_.store(false, std::memory_order_release);
            break;
        case C_SET_MUTE:
            if (c.a >= 0 && c.a < kNumParts) {
                if (c.b) current().p.muteMask |= static_cast<uint16_t>(1u << c.a);
                else current().p.muteMask &= static_cast<uint16_t>(~(1u << c.a));
            }
            break;
        case C_SET_SOLO: solo_ = c.a; break;
        case C_MFX_TOUCH: mfxX_ = c.f1; mfxY_ = c.f2; mfxDown_ = c.b != 0; break;
        case C_MFX_TYPE:
            current().p.mfxType = static_cast<uint8_t>(std::clamp<int>(c.a, 1, kNumMfxTypes));
            mfx_.setType(&kMfxTypes[current().p.mfxType - 1]);
            break;
        case C_MFX_HOLD: mfxHold_ = c.b != 0; current().p.mfxHold = mfxHold_ ? 1 : 0; break;
        case C_MFX_ON: mfxOn_ = c.b != 0; break;
        case C_SET_MOTION:
            if (c.a >= 0 && c.a < kMaxMotionLanes && c.d >= 0 && c.d < kMaxSteps) {
                MotionLane& lane = current().motion[c.a];
                lane.part = static_cast<int8_t>(c.b);
                lane.param = static_cast<uint8_t>(c.c);
                lane.values[c.d] = c.i1 == kNoMotion ? kNoMotion : clampParam(c.c, c.i1);
            }
            break;
        case C_CLEAR_MOTION:
            for (auto& lane : current().motion)
                if (lane.part >= 0 && (c.a < 0 || lane.part == c.a) && (c.b < 0 || lane.param == c.b)) lane.clear();
            for (int p = 0; p < kNumParts; ++p)
                if (c.a < 0 || p == c.a)
                    for (int q = 0; q < P_COUNT; ++q)
                        if (c.b < 0 || q == c.b) motionValue_[p][q] = kNoMotion;
            break;
        case C_JUMP_STEP:
            if (playing_ && c.a >= 0 && c.a < current().p.length * kStepsPerBar) {
                step_ = c.a;
                posInStep_ = 0.0;
                stepFired_ = false;
            }
            break;
        case C_RESET_MOTION_OVERRIDES:
            for (auto& row : motionOverride_) for (auto& v : row) v = false;
            break;
        case C_SET_PATTERN_VALUE: {
            PatternParams& pp = current().p;
            const int v = c.i1;
            switch (c.a) {
                case PF_SWING: pp.swing = static_cast<int8_t>(std::clamp(v, -48, 48)); break;
                case PF_LENGTH: pp.length = static_cast<uint8_t>(std::clamp(v, 1, kMaxBars)); if (step_ >= pp.length * kStepsPerBar) step_ = 0; break;
                case PF_BEAT: pp.beat = static_cast<uint8_t>(std::clamp(v, 0, 3)); break;
                case PF_KEY: pp.key = static_cast<uint8_t>(std::clamp(v, 0, 11)); break;
                case PF_SCALE: pp.scale = static_cast<uint8_t>(std::clamp(v, 0, kNumScales - 1)); break;
                case PF_CHORDSET: pp.chordSet = static_cast<uint8_t>(std::clamp(v, 1, kNumChordSets)); break;
                case PF_GATEARP: pp.gateArp = static_cast<uint8_t>(std::clamp(v, 1, kNumGateArp)); break;
                case PF_MFXTYPE: pp.mfxType = static_cast<uint8_t>(std::clamp(v, 1, kNumMfxTypes)); mfx_.setType(&kMfxTypes[pp.mfxType - 1]); break;
                case PF_ALT1314: pp.alt1314 = v ? 1 : 0; break;
                case PF_ALT1516: pp.alt1516 = v ? 1 : 0; break;
                case PF_GROOVE_TYPE: pp.grooveType = static_cast<uint8_t>(std::clamp(v, 0, 127)); break;
                case PF_GROOVE_DEPTH: pp.grooveDepth = static_cast<uint8_t>(std::clamp(v, 0, 127)); break;
                case PF_CHAIN_TO: pp.chainTo = static_cast<int8_t>(std::clamp(v, -1, kNumPatterns - 1 > 127 ? 127 : kNumPatterns - 1)); break;
                case PF_CHAIN_REPEAT: pp.chainRepeat = static_cast<uint8_t>(std::clamp(v, 1, 64)); break;
                case PF_MUTEMASK: pp.muteMask = static_cast<uint16_t>(v); break;
                default: break;
            }
            break;
        }
        case C_MASTER_VOLUME: masterVolume_ = clampf(c.f1, 0.0f, 1.0f); break;
        case C_PLAY_SONG:
            if (song_.sectionCount > 0) {
                songMode_ = true;
                songSection_ = 0;
                songRepeat_ = 0;
                curPattern_ = song_.sections[0].pattern;
                songMute_ = song_.sections[0].muteMask;
                if (song_.sections[0].tempo > 0.0f) current().p.tempo = song_.sections[0].tempo;
                for (int p = 0; p < kNumParts; ++p)
                    parts_[p].ifx.setType(&kIfxTypes[std::clamp<int>(current().parts[p].params.v[P_IFX_TYPE], 1, kNumIfxTypes) - 1]);
                mfx_.setType(&kMfxTypes[std::clamp<int>(current().p.mfxType, 1, kNumMfxTypes) - 1]);
                playing_ = true;
                step_ = 0;
                posInStep_ = 0.0;
                stepFired_ = false;
                status_.pattern.store(curPattern_);
                status_.songSection.store(0);
                status_.playing.store(true);
            }
            break;
        case C_SET_POLY_LIMIT: polyLimit_ = std::clamp<int>(c.a, 1, kExtPolyphony); break;
        case C_PREVIEW: {
            previewSample_ = c.a;
            const Sample* s = bank_.get(c.a);
            previewPos_ = 0.0;
            previewInc_ = s ? s->sampleRate / sr_ * semitoneRatio(static_cast<float>(c.b - 60)) : 1.0;
            break;
        }
        case C_TOUCH_KEY:
            touchPart_ = std::clamp<int>(c.a, 0, kNumParts - 1);
            touchX_ = c.f1;
            touchY_ = c.f2;
            if (c.b && !touchDown_) { arpPos_ = 0.0; arpCell_ = 0; }
            touchDown_ = c.b != 0;
            break;
        case C_SET_TOUCH_MODE:
            if (touchNote_ >= 0) { releaseNote(touchPart_, touchNote_); touchNote_ = -1; }
            touchMode_ = c.a;
            break;
        case C_SET_CHAIN_ENABLED: chainEnabled_ = c.b != 0; break;
    }
}

void Engine::touchKeyTick(int n) {
    if (touchMode_ == 0) return;
    const Pattern& pat = current();
    const int root = 48 + pat.p.key;
    if (!touchDown_) {
        if (touchNote_ >= 0) { releaseNote(touchPart_, touchNote_); touchNote_ = -1; }
        return;
    }
    const int note = scaleNote(root, pat.p.scale, touchX_, 2);
    const int vel = 40 + static_cast<int>(87.0f * clampf(touchY_, 0.0f, 1.0f));
    if (touchMode_ == 1) {  // Touch Scale: X = note (scale quantised), Y = velocity
        if (note != touchNote_) {
            if (touchNote_ >= 0) releaseNote(touchPart_, touchNote_);
            startNote(touchPart_, note, vel, -1, false);
            touchNote_ = note;
        }
        return;
    }
    // Gate Arp: tempo synced rhythmic retrigger; X = note, Y = gate length
    const GateArpPattern& g = gateArp(pat.p.gateArp);
    const double cellLen = 60.0 / clampf(pat.p.tempo, kMinTempo, kMaxTempo) / g.division * sr_;
    if (arpPos_ <= 0.0) {
        const int cell = arpCell_ % g.length;
        if (touchNote_ >= 0) releaseNote(touchPart_, touchNote_);
        touchNote_ = -1;
        if (g.gate[cell] > 0) {
            const int nn = note + 12 * g.octave[cell];
            const int gateS = static_cast<int>(cellLen * g.gate[cell] / 10.0 * (0.2 + 0.8 * clampf(touchY_, 0.0f, 1.0f)));
            startNote(touchPart_, nn, 110, std::max(gateS, 64), false);
            touchNote_ = nn;
        }
        arpPos_ += cellLen;
        ++arpCell_;
    }
    arpPos_ -= n;
}

void Engine::renderBlock(float* outL, float* outR, int n) {
    // n <= kSub
    Pattern& pat = current();
    const float tempo = clampf(pat.p.tempo, kMinTempo, kMaxTempo);
    for (int i = 0; i < n; ++i) { outL[i] = 0.0f; outR[i] = 0.0f; sendL_[i] = 0.0f; sendR_[i] = 0.0f; }

    touchKeyTick(n);

    // smooth motion interpolation for this sub block
    if (playing_) {
        const float frac = static_cast<float>(posInStep_ / std::max(1.0f, stepLengthSamples()));
        status_.stepFraction.store(frac, std::memory_order_relaxed);
        const int total = pat.totalSteps();
        for (int l = 0; l < kMaxMotionLanes; ++l) {
            const MotionLane& lane = pat.motion[l];
            if (lane.part < 0 || !lane.smooth) continue;
            if (pat.parts[lane.part].params.v[P_MOTION_SEQ] != 1) continue;
            const int16_t a = lane.values[step_];
            const int16_t b = lane.values[(step_ + 1) % total];
            if (a == kNoMotion || b == kNoMotion || !stepFired_) continue;
            motionValue_[lane.part][lane.param] = static_cast<int16_t>(std::lround(lerp(a, b, clampf(frac, 0.0f, 1.0f))));
        }
    }

    int activeVoices = 0;
    for (int p = 0; p < kNumParts; ++p) {
        PartRuntime& pr = parts_[p];
        const PartParams& pp = pat.parts[p].params;
        const bool ifxOn = effectiveParam(p, P_IFX_ON) != 0;
        bool any = false;
        for (int i = 0; i < n; ++i) { partL_[i] = 0.0f; partR_[i] = 0.0f; }

        // part level values for this block
        const ModType& mt = modType(pp.v[P_MOD_TYPE]);
        const float depth = static_cast<float>(effectiveParam(p, P_MOD_DEPTH)) / 127.0f;
        const float lfoInc = 1.0f / (lfoPeriodSeconds(effectiveParam(p, P_MOD_SPEED), pp.v[P_BPM_SYNC] != 0, tempo) * sr_);
        const float partLfo = pr.lfo.tick(lfoInc * static_cast<float>(n), mt.shape, mt.oneShot);
        const float pitchKnob = static_cast<float>(effectiveParam(p, P_PITCH));
        const float cutoffKnob = static_cast<float>(effectiveParam(p, P_CUTOFF));
        const float res = static_cast<float>(effectiveParam(p, P_RESONANCE)) / 127.0f;
        const float egInt = static_cast<float>(effectiveParam(p, P_EG_INT)) / 63.0f;
        const int ftype = pp.v[P_FILTER_TYPE];
        const float panKnob = static_cast<float>(effectiveParam(p, P_PAN)) / 63.0f;
        const float level = static_cast<float>(effectiveParam(p, P_LEVEL)) / 127.0f;
        const float levelGain = level * std::sqrt(level) * 1.4f;

        for (int vi = 0; vi < kVoicePool; ++vi) {
            Voice& v = voices_[vi];
            if (!v.active || v.part != p) continue;
            const Sample* smp = bank_.get(v.sampleNo);
            if (smp != v.smp || !smp) { v.active = false; continue; }  // sample replaced under us
            any = true;
            if (!v.stealing) ++activeVoices;
            const float lfo = v.lfo.tick(lfoInc * static_cast<float>(n), mt.shape, mt.oneShot);
            const float modPitch = (mt.dest & MD_PITCH) ? lfo * depth * 12.0f : 0.0f;
            const float modCut = (mt.dest & MD_CUTOFF) ? lfo * depth * 63.0f : 0.0f;
            const float modAmp = (mt.dest & MD_AMP) ? 1.0f - depth * (0.5f - 0.5f * lfo) : 1.0f;
            const float modPan = (mt.dest & MD_PAN) ? lfo * depth : 0.0f;
            // glide
            if (v.glideCoef > 0.0f) v.glideSemis *= std::pow(v.glideCoef, static_cast<float>(n));
            else v.glideSemis = 0.0f;
            const float semis = static_cast<float>(v.note - 60) + pitchKnob + v.glideSemis + modPitch;
            const double inc = static_cast<double>(smp->sampleRate / sr_) * std::exp2(static_cast<double>(semis) / 12.0);
            const float envNow = v.env.value;
            const float cutK = cutoffKnob + modCut + egInt * 64.0f * envNow;
            const bool filterOn = !(ftype == 0 && cutK >= 127.0f && res <= 0.0f);
            if (filterOn) {
                const float hz = cutoffToHz(clampf(cutK, 0.0f, 127.0f));
                v.fL.set(hz, res, sr_);
                v.fR.copyCoeffs(v.fL);  // right channel: independent state, shared coefficients
            }
            const float pan = clampf(panKnob + modPan, -1.0f, 1.0f);
            const float gL = std::cos((pan + 1.0f) * kPi * 0.25f) * 1.4142f;
            const float gR = std::sin((pan + 1.0f) * kPi * 0.25f) * 1.4142f;
            const float g = v.velGain * modAmp;
            const float* dl = smp->left.data();
            const float* dr = smp->stereo() ? smp->right.data() : dl;
            const int frames = smp->frames;
            float peak = 0.0f;
            for (int i = 0; i < n; ++i) {
                if (v.gateRemaining == 0) { v.env.release(); v.gateRemaining = -1; }
                else if (v.gateRemaining > 0) --v.gateRemaining;
                const int ip = static_cast<int>(v.pos);
                if ((!v.reverse && ip >= frames) || (v.reverse && v.pos < 0.0)) {
                    if (smp->loop && !v.reverse && smp->loopEnd > smp->loopStart && v.env.stage != Envelope::Release) {
                        v.pos -= (smp->loopEnd - smp->loopStart);
                    } else { v.active = false; break; }
                }
                const int i0 = static_cast<int>(v.pos);
                const float f = static_cast<float>(v.pos - i0);
                float sl = hermite(dl, frames, i0, f);
                float sr = smp->stereo() ? hermite(dr, frames, i0, f) : sl;
                if (filterOn) { sl = v.fL.process(sl, ftype); sr = smp->stereo() ? v.fR.process(sr, ftype) : sl; }
                const float e = v.env.next() * g;
                sl *= e; sr *= e;
                partL_[i] += sl * gL;
                partR_[i] += sr * gR;
                peak = std::max(peak, std::fabs(sl));
                v.pos += v.reverse ? -inc : inc;
                if (smp->loop && !v.reverse && smp->loopEnd > smp->loopStart && v.pos >= smp->loopEnd && v.env.stage != Envelope::Release)
                    v.pos -= (smp->loopEnd - smp->loopStart);
                if (!v.env.active()) { v.active = false; break; }
            }
            (void)peak;
        }
        if (!any && !(ifxOn && pr.hasTail)) continue;

        if (ifxOn) {
            const FxType* t = &kIfxTypes[std::clamp<int>(pp.v[P_IFX_TYPE], 1, kNumIfxTypes) - 1];
            pr.ifx.setType(t);
            float edit = static_cast<float>(effectiveParam(p, P_IFX_EDIT)) / 127.0f;
            if (mt.dest & MD_IFX) edit = clampf(edit + partLfo * depth * 0.5f, 0.0f, 1.0f);
            pr.ifx.process(partL_.get(), partR_.get(), n, edit, t->p2, tempo, true);
            pr.hasTail = true;
            // tails stop being processed after ~4 s of silence
        } else {
            pr.hasTail = false;
        }
        float pk = 0.0f;
        const bool send = pp.v[P_MFX_SEND] != 0;
        float* dstL = send ? sendL_.get() : outL;
        float* dstR = send ? sendR_.get() : outR;
        for (int i = 0; i < n; ++i) {
            const float a = partL_[i] * levelGain, b = partR_[i] * levelGain;
            dstL[i] += a;
            dstR[i] += b;
            pk = std::max(pk, std::max(std::fabs(a), std::fabs(b)));
        }
        pr.peak = std::max(pk, pr.peak * 0.995f);
        if (!any && pk < 1e-5f) pr.hasTail = false;
    }

    // master FX on the send bus
    const bool engaged = mfxOn_ && touchMode_ == 0 && (mfxDown_ || mfxHold_);
    mfxMix_.set(engaged ? 1.0f : 0.0f);
    for (int i = 0; i < n; ++i) { bufL_[i] = sendL_[i]; bufR_[i] = sendR_[i]; }
    mfx_.process(bufL_.get(), bufR_.get(), n, mfxX_, mfxY_, tempo, engaged);
    for (int i = 0; i < n; ++i) {
        const float m = mfxMix_.next();
        outL[i] += sendL_[i] * (1.0f - m) + bufL_[i] * m;
        outR[i] += sendR_[i] * (1.0f - m) + bufR_[i] * m;
    }

    // sample browser preview
    if (previewSample_ > 0) {
        const Sample* s = bank_.get(previewSample_);
        if (!s) previewSample_ = 0;
        else {
            for (int i = 0; i < n; ++i) {
                const int ip = static_cast<int>(previewPos_);
                if (ip >= s->frames) { previewSample_ = 0; break; }
                const float f = static_cast<float>(previewPos_ - ip);
                const float a = hermite(s->left.data(), s->frames, ip, f);
                const float b = s->stereo() ? hermite(s->right.data(), s->frames, ip, f) : a;
                outL[i] += a * 0.8f;
                outR[i] += b * 0.8f;
                previewPos_ += previewInc_;
            }
        }
    }

    float pl = 0.0f, prr = 0.0f;
    for (int i = 0; i < n; ++i) {
        float a = outL[i] * masterVolume_ * kMixHeadroom, b = outR[i] * masterVolume_ * kMixHeadroom;
        limiter_.process(a, b);
        outL[i] = a;
        outR[i] = b;
        pl = std::max(pl, std::fabs(a));
        prr = std::max(prr, std::fabs(b));
    }
    status_.masterPeakL.store(std::max(pl, status_.masterPeakL.load(std::memory_order_relaxed) * 0.99f), std::memory_order_relaxed);
    status_.masterPeakR.store(std::max(prr, status_.masterPeakR.load(std::memory_order_relaxed) * 0.99f), std::memory_order_relaxed);
    for (int p = 0; p < kNumParts; ++p) status_.partPeak[p].store(parts_[p].peak, std::memory_order_relaxed);
    status_.activeVoices.store(activeVoices, std::memory_order_relaxed);
    // reclaim voices that finished stealing
    for (int vi = 0; vi < kVoicePool; ++vi) if (!voices_[vi].active) voices_[vi].stealing = false;
}

void Engine::render(float* io, int frames) {
    drainCommands();
    float l[kSub], r[kSub];
    int done = 0;
    while (done < frames) {
        int seg = std::min(kSub, frames - done);
        if (playing_) {
            const double stepLen = stepLengthSamples();
            if (!stepFired_) {
                const double trig = swingOffsetSamples(step_);
                if (posInStep_ >= trig) {
                    processStep(step_);
                    stepFired_ = true;
                } else {
                    seg = std::min(seg, std::max(1, static_cast<int>(std::ceil(trig - posInStep_))));
                }
            }
            const double toEnd = stepLen - posInStep_;
            if (toEnd <= 0.0) {
                posInStep_ -= stepLen;
                stepFired_ = false;
                if (++step_ >= current().totalSteps()) {
                    step_ = 0;
                    advancePatternEnd();
                }
                continue;
            }
            seg = std::min(seg, std::max(1, static_cast<int>(std::ceil(toEnd))));
        }
        renderBlock(l, r, seg);
        for (int i = 0; i < seg; ++i) {
            io[2 * (done + i)] = l[i];
            io[2 * (done + i) + 1] = r[i];
        }
        if (playing_) posInStep_ += seg;
        done += seg;
    }
    status_.samplePos.fetch_add(static_cast<uint64_t>(frames), std::memory_order_relaxed);
    status_.epoch.fetch_add(1, std::memory_order_release);
}

}  // namespace e2
