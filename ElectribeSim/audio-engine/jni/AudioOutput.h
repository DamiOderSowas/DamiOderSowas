// Audio output abstraction: Oboe on Android, none on host builds (offline only).
#pragma once
#include "e2/Engine.h"

namespace e2 {

class AudioOutput {
public:
    virtual ~AudioOutput() = default;
    virtual bool start(Engine& e) = 0;
    virtual void stop() = 0;
    virtual bool running() const = 0;
    virtual int sampleRate() const = 0;
    virtual int framesPerBurst() const = 0;
    virtual int xruns() const = 0;
    virtual double latencyMs() const = 0;
    static AudioOutput* create(bool lowLatency, int bufferBursts);  // nullptr when unsupported
};

}  // namespace e2
