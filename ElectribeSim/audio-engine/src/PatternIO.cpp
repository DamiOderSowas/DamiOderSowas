#include "e2/PatternIO.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace e2 {

namespace {
int clampi(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
const char* kBeatNames[] = {"16", "32", "8tri", "16tri"};
const char* kFilterNames[] = {"LPF", "HPF", "BPF"};
const char* kVoiceNames[] = {"Mono1", "Mono2", "Poly1", "Poly2"};
const char* kMotionNames[] = {"Off", "Smooth", "TrigHold"};

int indexOf(const char* const* names, int n, const std::string& s, int def) {
    for (int i = 0; i < n; ++i) if (s == names[i]) return i;
    return def;
}
}  // namespace

bool patternFromJson(const Json& j, Pattern& out, std::string* error) {
    if (!j.isObject()) { if (error) *error = "pattern is not an object"; return false; }
    out.reset();
    PatternParams& p = out.p;
    std::strncpy(p.name, j["name"].str().c_str(), sizeof(p.name) - 1);
    p.name[sizeof(p.name) - 1] = 0;
    p.tempo = static_cast<float>(std::clamp(j["tempo"].num(120.0), 20.0, 300.0));
    p.swing = static_cast<int8_t>(clampi(j["swing"].integer(0), -48, 48));
    p.length = static_cast<uint8_t>(clampi(j["length"].integer(1), 1, kMaxBars));
    p.beat = static_cast<uint8_t>(j["beat"].isString() ? indexOf(kBeatNames, 4, j["beat"].str(), 0) : clampi(j["beat"].integer(0), 0, 3));
    p.key = static_cast<uint8_t>(clampi(j["key"].integer(0), 0, 11));
    p.scale = static_cast<uint8_t>(clampi(j["scale"].integer(0), 0, 35));
    p.chordSet = static_cast<uint8_t>(clampi(j["chordSet"].integer(1), 1, 5));
    p.gateArp = static_cast<uint8_t>(clampi(j["gateArp"].integer(1), 1, 50));
    p.mfxType = static_cast<uint8_t>(clampi(j["mfxType"].integer(1), 1, 32));
    p.mfxHold = j["mfxHold"].boolean(false) ? 1 : 0;
    p.alt1314 = j["alt1314"].boolean(false) ? 1 : 0;
    p.alt1516 = j["alt1516"].boolean(false) ? 1 : 0;
    p.grooveType = static_cast<uint8_t>(clampi(j["grooveType"].integer(0), 0, 127));
    p.grooveDepth = static_cast<uint8_t>(clampi(j["grooveDepth"].integer(0), 0, 127));
    p.chainTo = static_cast<int8_t>(clampi(j["chainTo"].integer(-1), -1, 127));
    p.chainRepeat = static_cast<uint8_t>(clampi(j["chainRepeat"].integer(1), 1, 64));
    p.muteMask = 0;
    const Json& parts = j["parts"];
    for (size_t pi = 0; pi < parts.size() && pi < kNumParts; ++pi) {
        const Json& pj = parts[pi];
        Part& part = out.parts[pi];
        for (int id = 0; id < P_COUNT; ++id) {
            const Json& v = pj[kParamInfo[id].key];
            if (v.isNull()) continue;
            int iv;
            if (v.isString()) {
                if (id == P_FILTER_TYPE) iv = indexOf(kFilterNames, 3, v.str(), 0);
                else if (id == P_VOICE_ASSIGN) iv = indexOf(kVoiceNames, 4, v.str(), 2);
                else if (id == P_MOTION_SEQ) iv = indexOf(kMotionNames, 3, v.str(), 1);
                else continue;
            } else {
                iv = v.integer(kParamInfo[id].def);
            }
            part.params.v[id] = clampParam(id, iv);
        }
        if (pj["mute"].boolean(false)) p.muteMask |= static_cast<uint16_t>(1u << pi);
        const Json& steps = pj["steps"];
        for (size_t si = 0; si < steps.size(); ++si) {
            const Json& sj = steps[si];
            const int s = sj["s"].integer(-1);
            if (s < 0 || s >= kMaxSteps) continue;
            Step& st = part.steps[s];
            st.on = 1;
            const Json& n = sj["n"];
            if (n.isArray()) {
                st.noteCount = static_cast<uint8_t>(std::min<size_t>(n.size(), kMaxNotesPerStep));
                for (int k = 0; k < st.noteCount; ++k) st.notes[k] = static_cast<uint8_t>(clampi(n[k].integer(60), 0, 127));
            } else if (n.isNumber()) {
                st.noteCount = 1;
                st.notes[0] = static_cast<uint8_t>(clampi(n.integer(60), 0, 127));
            } else {
                st.noteCount = 0;
            }
            st.velocity = static_cast<uint8_t>(clampi(sj["v"].integer(100), 1, 127));
            st.gate = static_cast<uint8_t>(sj["g"].isString() ? kGateTie : clampi(sj["g"].integer(72), 0, kGateTie));
        }
    }
    const Json& motion = j["motion"];
    for (size_t li = 0, lane = 0; li < motion.size() && lane < kMaxMotionLanes; ++li) {
        const Json& mj = motion[li];
        const int part = mj["part"].integer(-1);
        const int param = mj["param"].isString() ? paramByKey(mj["param"].str().c_str()) : mj["param"].integer(-1);
        if (part < 0 || part >= kNumParts || param < 0 || !kParamInfo[param].motion) continue;
        MotionLane& L = out.motion[lane++];
        L.part = static_cast<int8_t>(part);
        L.param = static_cast<uint8_t>(param);
        L.smooth = mj["smooth"].boolean(true) ? 1 : 0;
        const Json& vals = mj["values"];
        for (size_t k = 0; k < vals.size() && k < kMaxSteps; ++k)
            L.values[k] = vals[k].isNull() ? MotionLane::kEmpty : clampParam(param, vals[k].integer(0));
    }
    return true;
}

Json patternToJson(const Pattern& pat) {
    const PatternParams& p = pat.p;
    Json j = Json::object();
    j.set("format", Json::string("electribesim-pattern"));
    j.set("version", Json::number(1));
    j.set("name", Json::string(p.name));
    j.set("tempo", Json::number(std::round(p.tempo * 10.0) / 10.0));
    j.set("swing", Json::number(p.swing));
    j.set("length", Json::number(p.length));
    j.set("beat", Json::string(kBeatNames[p.beat & 3]));
    j.set("key", Json::number(p.key));
    j.set("scale", Json::number(p.scale));
    j.set("chordSet", Json::number(p.chordSet));
    j.set("gateArp", Json::number(p.gateArp));
    j.set("mfxType", Json::number(p.mfxType));
    j.set("mfxHold", Json::boolean_(p.mfxHold != 0));
    j.set("alt1314", Json::boolean_(p.alt1314 != 0));
    j.set("alt1516", Json::boolean_(p.alt1516 != 0));
    j.set("grooveType", Json::number(p.grooveType));
    j.set("grooveDepth", Json::number(p.grooveDepth));
    j.set("chainTo", Json::number(p.chainTo));
    j.set("chainRepeat", Json::number(p.chainRepeat));
    Json parts = Json::array();
    for (int pi = 0; pi < kNumParts; ++pi) {
        const Part& part = pat.parts[pi];
        Json pj = Json::object();
        for (int id = 0; id < P_COUNT; ++id) {
            const int v = part.params.v[id];
            if (id == P_FILTER_TYPE) pj.set(kParamInfo[id].key, Json::string(kFilterNames[std::clamp(v, 0, 2)]));
            else if (id == P_VOICE_ASSIGN) pj.set(kParamInfo[id].key, Json::string(kVoiceNames[std::clamp(v, 0, 3)]));
            else if (id == P_MOTION_SEQ) pj.set(kParamInfo[id].key, Json::string(kMotionNames[std::clamp(v, 0, 2)]));
            else pj.set(kParamInfo[id].key, Json::number(v));
        }
        pj.set("mute", Json::boolean_(((p.muteMask >> pi) & 1u) != 0));
        Json steps = Json::array();
        for (int s = 0; s < kMaxSteps; ++s) {
            const Step& st = part.steps[s];
            if (!st.on) continue;
            Json sj = Json::object();
            sj.set("s", Json::number(s));
            if (st.noteCount > 0) {
                Json n = Json::array();
                for (int k = 0; k < st.noteCount; ++k) n.push(Json::number(st.notes[k]));
                sj.set("n", n);
            }
            sj.set("v", Json::number(st.velocity));
            if (st.gate >= kGateTie) sj.set("g", Json::string("TIE"));
            else sj.set("g", Json::number(st.gate));
            steps.push(sj);
        }
        pj.set("steps", steps);
        parts.push(pj);
    }
    j.set("parts", parts);
    Json motion = Json::array();
    for (const MotionLane& L : pat.motion) {
        if (L.part < 0) continue;
        Json mj = Json::object();
        mj.set("part", Json::number(L.part));
        mj.set("param", Json::string(kParamInfo[L.param].key));
        mj.set("smooth", Json::boolean_(L.smooth != 0));
        Json vals = Json::array();
        for (int k = 0; k < kMaxSteps; ++k) vals.push(L.values[k] == MotionLane::kEmpty ? Json() : Json::number(L.values[k]));
        mj.set("values", vals);
        motion.push(mj);
    }
    j.set("motion", motion);
    return j;
}

bool songFromJson(const Json& j, Song& song, Pattern* slots, int firstSlot, int maxSlots, std::string* error) {
    const Json& pats = j["patterns"];
    if (!pats.isArray() || pats.size() == 0) { if (error) *error = "song has no patterns"; return false; }
    if (static_cast<int>(pats.size()) > maxSlots) { if (error) *error = "too many patterns"; return false; }
    for (size_t i = 0; i < pats.size(); ++i)
        if (!patternFromJson(pats[i], slots[firstSlot + static_cast<int>(i)], error)) return false;
    song = Song{};
    std::strncpy(song.name, j["name"].str().c_str(), sizeof(song.name) - 1);
    const Json& secs = j["sections"];
    for (size_t i = 0; i < secs.size() && song.sectionCount < kMaxSongSections; ++i) {
        const Json& sj = secs[i];
        SongSection& s = song.sections[song.sectionCount++];
        s.pattern = static_cast<int16_t>(firstSlot + clampi(sj["pattern"].integer(0), 0, static_cast<int>(pats.size()) - 1));
        s.repeats = static_cast<uint8_t>(clampi(sj["repeats"].integer(1), 1, 255));
        s.tempo = static_cast<float>(sj["tempo"].num(0.0));
        std::strncpy(s.name, sj["name"].str().c_str(), sizeof(s.name) - 1);
        const Json& mute = sj["mute"];
        for (size_t k = 0; k < mute.size(); ++k) {
            const int part = mute[k].integer(-1);
            if (part >= 0 && part < kNumParts) s.muteMask |= static_cast<uint16_t>(1u << part);
        }
    }
    return true;
}

}  // namespace e2
