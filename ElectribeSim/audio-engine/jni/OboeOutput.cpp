// Oboe output (Android only). Low latency, exclusive, float stereo; the engine renders
// directly into Oboe's buffer. Restarts itself after a disconnect (headphones etc.).
#include "AudioOutput.h"

#ifdef E2_WITH_OBOE
#include <oboe/Oboe.h>
#include <android/log.h>
#include <atomic>
#include <mutex>

namespace e2 {
namespace {

class OboeOutput : public AudioOutput, public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeOutput(bool lowLatency, int bursts) : lowLatency_(lowLatency), bursts_(bursts) {}
    ~OboeOutput() override { stop(); }

    bool start(Engine& e) override {
        std::lock_guard<std::mutex> g(mu_);
        engine_ = &e;
        return open();
    }
    void stop() override {
        std::lock_guard<std::mutex> g(mu_);
        if (stream_) { stream_->stop(); stream_->close(); stream_.reset(); }
    }
    bool running() const override { return stream_ && stream_->getState() == oboe::StreamState::Started; }
    int sampleRate() const override { return stream_ ? stream_->getSampleRate() : 0; }
    int framesPerBurst() const override { return stream_ ? stream_->getFramesPerBurst() : 0; }
    int xruns() const override {
        if (!stream_) return 0;
        auto r = stream_->getXRunCount();
        return r ? r.value() : 0;
    }
    double latencyMs() const override {
        if (!stream_) return 0;
        auto r = stream_->calculateLatencyMillis();
        return r ? r.value() : 0;
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream*, void* data, int32_t frames) override {
        engine_->render(static_cast<float*>(data), frames);
        return oboe::DataCallbackResult::Continue;
    }
    void onErrorAfterClose(oboe::AudioStream*, oboe::Result r) override {
        if (r == oboe::Result::ErrorDisconnected) {
            std::lock_guard<std::mutex> g(mu_);
            stream_.reset();
            open();  // reopen on the new default device
        }
    }

private:
    bool open() {
        oboe::AudioStreamBuilder b;
        b.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(lowLatency_ ? oboe::PerformanceMode::LowLatency : oboe::PerformanceMode::None)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this)
            ->setErrorCallback(this);
        if (engine_->sampleRate() > 0) b.setSampleRate(static_cast<int>(engine_->sampleRate()));
        b.setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium);
        oboe::Result r = b.openStream(stream_);
        if (r != oboe::Result::OK) {
            __android_log_print(ANDROID_LOG_ERROR, "ElectribeSim", "openStream: %s", oboe::convertToText(r));
            return false;
        }
        stream_->setBufferSizeInFrames(stream_->getFramesPerBurst() * bursts_);
        return stream_->requestStart() == oboe::Result::OK;
    }

    std::mutex mu_;
    std::shared_ptr<oboe::AudioStream> stream_;
    Engine* engine_ = nullptr;
    bool lowLatency_;
    int bursts_;
};

}  // namespace

AudioOutput* AudioOutput::create(bool lowLatency, int bursts) { return new OboeOutput(lowLatency, bursts < 1 ? 2 : bursts); }

}  // namespace e2

#else
namespace e2 {
AudioOutput* AudioOutput::create(bool, int) { return nullptr; }
}  // namespace e2
#endif
