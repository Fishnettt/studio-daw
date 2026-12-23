#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

#include "CommandQueue.h"
#include "WavWriter.h"

// Real-time audio engine.
//   P0: low-latency Oboe output stream that writes silence.
//   P1: Oboe input stream -> lock-free PCM ring -> writer thread -> WAV file.
//
// Threading contract (must never be relaxed in later phases):
//   * Control thread (JNI): start()/stop(), startRecording()/stopRecording().
//     May lock mControlMutex, touch the filesystem and call Oboe control APIs.
//   * Oboe output callback (onAudioReady, output stream): lock-free. Drains the
//     SPSC command queue, then renders the output buffer. Never allocates,
//     locks, logs, does I/O or calls JNI.
//   * Oboe input callback (onAudioReady, input stream): lock-free. Only pushes
//     captured PCM16 samples into mPcmQueue. Never touches files or logs.
//   * Recorder writer thread (writerLoop): normal-priority thread that pops PCM
//     from mPcmQueue and writes it to the WAV file. It is the only thread that
//     writes sample data, so the real-time input path never does file I/O.
class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback,
                    public std::enable_shared_from_this<AudioEngine> {
public:
    static std::shared_ptr<AudioEngine> instance();

    // Output stream control (P0). Safe to call repeatedly.
    bool start();
    bool stop();
    bool isRunning() const noexcept;

    // Recording control (P1). startRecording() opens the mic stream and the
    // destination WAV; stopRecording() finalises the file and returns the
    // recorded duration in milliseconds (0 when nothing usable was captured).
    bool startRecording(const std::string& wavPath);
    long long stopRecording();

    // Oboe data callback, shared by the output and input streams; the stream
    // direction selects the real-time path.
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* oboeStream,
                                          void* audioData,
                                          int32_t numFrames) override;

    // Non-real-time error callbacks from Oboe.
    void onErrorBeforeClose(oboe::AudioStream* oboeStream, oboe::Result error) override;
    void onErrorAfterClose(oboe::AudioStream* oboeStream, oboe::Result error) override;

private:
    AudioEngine() = default;

    // Audio-thread helpers: allocation-free and lock-free.
    void drainCommands() noexcept;
    void captureInput(void* audioData, int32_t numFrames) noexcept;

    // Writer-thread loop: drains mPcmQueue into mWavWriter.
    void writerLoop();

    // Serialises all control-path calls. No callback and no writer thread ever
    // touches this mutex.
    std::mutex mControlMutex;

    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mRunning{false};

    // UI -> output callback command hand-off, drained at the top of each pass.
    CommandQueue mCommands;

    // --- P1 recording path ---
    // Lifecycle of mInputStream/mRecordThread is owned by the control thread.
    // The input callback produces into mPcmQueue; the writer thread consumes.
    std::shared_ptr<oboe::AudioStream> mInputStream;
    std::thread mRecordThread;
    WavWriter mWavWriter;
    SpscQueue<int16_t, 65536> mPcmQueue;
    std::atomic<bool> mRecordActive{false};
    std::atomic<bool> mRecordFailed{false};
    std::atomic<uint64_t> mRecordDropped{0};
    uint32_t mRecordSampleRate = 0;
};
