#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>

#include "CommandQueue.h"

// Real-time audio engine. Phase P0: owns one low-latency Oboe output stream and
// writes silence. The stream + command queue are the skeleton P1/P2 fill with
// recorded takes and mixed clips.
//
// Threading contract (must never be relaxed in later phases):
//   * Control thread (JNI): start(), stop() - may lock mControlMutex and call
//     Oboe control APIs. Never called from the audio callback.
//   * Oboe callback thread: onAudioReady() - lock-free. It only drains the SPSC
//     command queue and writes the output buffer. No allocation, no mutex, no
//     file/device/log I/O, no JNI on this thread.
class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback,
                    public std::enable_shared_from_this<AudioEngine> {
public:
    static std::shared_ptr<AudioEngine> instance();

    // Control path. Safe to call repeatedly; both return false only when the
    // stream could not be opened/started.
    bool start();
    bool stop();
    bool isRunning() const noexcept;

    // Real-time callback.
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* oboeStream,
                                          void* audioData,
                                          int32_t numFrames) override;

    // Non-real-time error callbacks from Oboe.
    void onErrorBeforeClose(oboe::AudioStream* oboeStream, oboe::Result error) override;
    void onErrorAfterClose(oboe::AudioStream* oboeStream, oboe::Result error) override;

private:
    AudioEngine() = default;

    // Runs on the audio thread: must stay allocation-free and lock-free.
    void drainCommands() noexcept;

    // Serialises start()/stop() on the control path only. The audio callback
    // never touches this mutex.
    std::mutex mControlMutex;
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mRunning{false};

    // UI -> audio-thread command hand-off, drained at the top of every callback.
    CommandQueue mCommands;
};
