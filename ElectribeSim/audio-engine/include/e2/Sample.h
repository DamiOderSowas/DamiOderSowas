// Sample storage with lock-free publication to the audio thread.
#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <utility>
#include <vector>

namespace e2 {

struct Sample {
    std::vector<float> left;
    std::vector<float> right;   // empty for mono
    int frames = 0;
    float sampleRate = 44100.0f;
    int rootNote = 60;
    bool loop = false;
    int loopStart = 0, loopEnd = 0;
    std::string name;
    bool stereo() const { return !right.empty(); }
};

// Slots 1..999 (0 unused). Factory bank 1..500, user samples from 501 (e2 convention).
class SampleBank {
public:
    static constexpr int kSlots = 1000;
    SampleBank() {
        for (auto& s : slots_) s.store(nullptr, std::memory_order_relaxed);
    }
    ~SampleBank() {
        for (auto& s : slots_) delete s.exchange(nullptr);
    }
    const Sample* get(int number) const {
        if (number <= 0 || number >= kSlots) return nullptr;
        return slots_[number].load(std::memory_order_acquire);
    }
    // UI / loader thread. The replaced sample is retired and freed only after the
    // audio thread has finished at least two render calls (epoch based reclamation).
    void set(int number, std::unique_ptr<Sample> s, uint64_t currentEpoch) {
        if (number <= 0 || number >= kSlots) return;
        const Sample* old = slots_[number].exchange(s.release(), std::memory_order_acq_rel);
        if (old) {
            std::lock_guard<std::mutex> g(mu_);
            graveyard_.emplace_back(currentEpoch, const_cast<Sample*>(old));
        }
    }
    void collect(uint64_t audioEpoch) {
        std::lock_guard<std::mutex> g(mu_);
        for (size_t i = 0; i < graveyard_.size();) {
            if (audioEpoch > graveyard_[i].first + 2) {
                delete graveyard_[i].second;
                graveyard_[i] = graveyard_.back();
                graveyard_.pop_back();
            } else {
                ++i;
            }
        }
    }
    int count() const {
        int n = 0;
        for (const auto& s : slots_) n += s.load(std::memory_order_relaxed) ? 1 : 0;
        return n;
    }

private:
    std::atomic<const Sample*> slots_[kSlots];
    std::mutex mu_;
    std::vector<std::pair<uint64_t, Sample*>> graveyard_;
};

}  // namespace e2
