// ElectribeSim real-time engine: sequencer + sampler voices + effects + mixer.
//
// Threading model
//  * render() is called from the audio callback (Oboe) or the offline renderer.
//    It never allocates, locks or touches files.
//  * All control input arrives through a lock-free SPSC command queue
//    (one producer: the UI / JNI thread).
//  * State for the UI (current step, LEDs, meters) is published through atomics.
#pragma once

#include <atomic>
#include <cstdint>
#include <memory>

#include "Constants.h"
#include "Dsp.h"
#include "Effects.h"
#include "Pattern.h"
#include "Sample.h"
#include "SpscQueue.h"
#include "Tables.h"

namespace e2 {

enum CmdType : uint8_t {
    C_PLAY, C_STOP, C_SET_TEMPO, C_SET_PARAM, C_SET_STEP, C_CLEAR_STEP, C_NOTE_ON, C_NOTE_OFF, C_ALL_NOTES_OFF,
    C_SELECT_PATTERN,     // a = slot, b = 1 immediate / 0 at pattern end
    C_COMMIT_STAGED,      // copy staging pattern into slot a
    C_SET_MUTE,           // a = part, b = on
    C_SET_SOLO,           // a = part (-1 none)
    C_MFX_TOUCH,          // f1 = x, f2 = y, b = down
    C_MFX_TYPE, C_MFX_HOLD, C_MFX_ON,
    C_SET_MOTION,         // a = lane, b = part, c = param, d = step, i1 = value
    C_CLEAR_MOTION,       // a = part (-1 all), b = param (-1 all)
    C_SET_PATTERN_VALUE,  // a = PatternField, i1 = value
    C_MASTER_VOLUME,      // f1 = 0..1
    C_PLAY_SONG,          // start song mode (staged song)
    C_SET_POLY_LIMIT,     // a = voices
    C_PREVIEW,            // a = sample number, b = note, (part 0 voice path bypassed)
    C_TOUCH_KEY,          // touch scale / gate arp: a = part, f1 = x, f2 = y, b = down
    C_SET_TOUCH_MODE,     // a = 0 off, 1 touch scale, 2 gate arp
    C_SET_CHAIN_ENABLED,  // b = on
    C_RESET_MOTION_OVERRIDES,
    C_JUMP_STEP,          // a = step (Step Jump mode)
};

enum PatternField : uint8_t {
    PF_SWING, PF_LENGTH, PF_BEAT, PF_KEY, PF_SCALE, PF_CHORDSET, PF_GATEARP, PF_MFXTYPE, PF_ALT1314, PF_ALT1516,
    PF_GROOVE_TYPE, PF_GROOVE_DEPTH, PF_CHAIN_TO, PF_CHAIN_REPEAT, PF_MUTEMASK
};

struct Command {
    CmdType type;
    int16_t a = 0, b = 0, c = 0, d = 0;
    int32_t i1 = 0;
    float f1 = 0.0f, f2 = 0.0f;
    uint8_t notes[kMaxNotesPerStep] = {0, 0, 0, 0};
    uint8_t noteCount = 0;
};

struct EngineStatus {
    std::atomic<int> step{0};               // current step 0..63
    std::atomic<int> pattern{0};
    std::atomic<bool> playing{false};
    std::atomic<int> songSection{-1};
    std::atomic<uint32_t> partTrig[kNumParts];
    std::atomic<float> partPeak[kNumParts];
    std::atomic<float> masterPeakL{0.0f}, masterPeakR{0.0f};
    std::atomic<int> activeVoices{0};
    std::atomic<uint64_t> epoch{0};         // render() call counter
    std::atomic<uint64_t> samplePos{0};
    std::atomic<float> stepFraction{0.0f};  // position inside the current step
    std::atomic<uint32_t> loops{0};         // number of completed pattern loops
    EngineStatus() {
        for (auto& t : partTrig) t.store(0);
        for (auto& p : partPeak) p.store(0.0f);
    }
};

class Engine {
public:
    Engine();
    ~Engine();
    // Must be called before render(); allocates everything.
    void init(float sampleRate, int maxBlock = kMaxBlock);
    float sampleRate() const { return sr_; }

    // ---- audio thread
    void render(float* interleavedStereo, int frames);

    // ---- control thread
    bool send(const Command& c) { return queue_.push(c); }
    SampleBank& samples() { return bank_; }
    // Direct pattern access for the control thread. Only valid while the engine is
    // not rendering (offline setup / tests) - live edits must go through commands.
    Pattern& patternUnsafe(int slot) { return patterns_[slot]; }
    // Staging buffer for bulk pattern loads while running.
    Pattern& staging() { return staging_; }
    bool stagingBusy() const { return stagingBusy_.load(std::memory_order_acquire); }
    void markStagingBusy() { stagingBusy_.store(true, std::memory_order_release); }
    Song& stagedSong() { return song_; }
    const EngineStatus& status() const { return status_; }
    void collectGarbage() { bank_.collect(status_.epoch.load()); }

    // convenience helpers (control thread)
    void play() { send(Command{C_PLAY}); }
    void stop() { send(Command{C_STOP}); }
    void jumpToStep(int step) { Command c{C_JUMP_STEP}; c.a = (int16_t)step; send(c); }
    void setTempo(float bpm) { Command c{C_SET_TEMPO}; c.f1 = bpm; send(c); }
    void noteOn(int part, int note, int vel) { Command c{C_NOTE_ON}; c.a = (int16_t)part; c.b = (int16_t)note; c.c = (int16_t)vel; send(c); }
    void noteOff(int part, int note) { Command c{C_NOTE_OFF}; c.a = (int16_t)part; c.b = (int16_t)note; send(c); }
    void setParam(int part, int param, int value) { Command c{C_SET_PARAM}; c.a = (int16_t)part; c.b = (int16_t)param; c.i1 = value; send(c); }

    // Synchronous, for offline use when no render thread is running.
    void drainCommands();

private:
    struct Voice;
    struct PartRuntime;
    void handle(const Command& c);
    void startNote(int part, int note, int velocity, int gateSamples, bool fromSequencer);
    void releaseNote(int part, int note);
    void processStep(int step);
    void advancePatternEnd();
    void renderBlock(float* l, float* r, int n);
    float stepLengthSamples() const;
    int swingOffsetSamples(int step) const;
    int effectiveParam(int part, int param) const;
    Voice* allocVoice(int part, int note);
    Pattern& current() { return patterns_[curPattern_]; }
    void touchKeyTick(int n);

    float sr_ = 44100.0f;
    int maxBlock_ = kMaxBlock;
    SpscQueue<Command, 1024> queue_;
    SampleBank bank_;
    std::unique_ptr<Pattern[]> patterns_;
    Pattern staging_;
    std::atomic<bool> stagingBusy_{false};
    Song song_;
    EngineStatus status_;

    // transport
    bool playing_ = false;
    int curPattern_ = 0, queuedPattern_ = -1;
    int step_ = 0;
    double posInStep_ = 0.0;
    bool stepFired_ = false;
    int chainCount_ = 0;
    bool chainEnabled_ = false;
    bool songMode_ = false;
    int songSection_ = 0, songRepeat_ = 0;
    uint16_t songMute_ = 0;
    int solo_ = -1;
    float masterVolume_ = 0.8f;
    int polyLimit_ = kHwPolyphony;

    // voices & parts
    std::unique_ptr<Voice[]> voices_;
    std::unique_ptr<PartRuntime[]> parts_;
    uint32_t voiceAge_ = 0;
    int16_t motionValue_[kNumParts][P_COUNT];
    bool motionOverride_[kNumParts][P_COUNT];

    // master effect
    FxUnit mfx_;
    float mfxX_ = 0.5f, mfxY_ = 0.5f;
    bool mfxDown_ = false, mfxHold_ = false, mfxOn_ = true;
    Smoother mfxMix_;
    SafetyLimiter limiter_;

    // touch scale / gate arp
    int touchMode_ = 0, touchPart_ = 0, touchNote_ = -1;
    bool touchDown_ = false;
    float touchX_ = 0.0f, touchY_ = 0.0f;
    double arpPos_ = 0.0;
    int arpCell_ = 0;

    // scratch buffers
    std::unique_ptr<float[]> bufL_, bufR_, partL_, partR_, sendL_, sendR_;
    // preview voice (sample browser)
    int previewSample_ = 0;   // sample number (pointer re-fetched every block)
    double previewPos_ = 0.0, previewInc_ = 1.0;
};

}  // namespace e2
