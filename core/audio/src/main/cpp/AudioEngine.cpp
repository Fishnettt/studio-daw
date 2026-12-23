#include "AudioEngine.h"

#include <android/log.h>

#include <algorithm>
#include <chrono>
#include <cstddef>
#include <utility>

namespace {
constexpr char kTag[] = "StudioAudio";

// Stereo float output. Oboe converts if the device prefers another native
// format or channel count, so the callback contract stays the same on every
// device and on both backends (AAudio / OpenSL ES).
constexpr int32_t kChannelCount = 2;

// Mono PCM16 recording. The input stream asks Oboe for this exact layout and
// enables format/channel conversion so the callback always sees int16 mono.
constexpr int32_t kRecordChannels = 1;

// Number of samples drained per filesystem write on the writer thread.
constexpr size_t kWriterChunkSamples = 1024;
} // namespace

std::shared_ptr<AudioEngine> AudioEngine::instance() {
    // Intentionally leaked singleton: avoids static-destruction ordering
    // problems with Oboe/AAudio while the process is shutting down.
    // `new` (instead of make_shared) keeps the constructor private.
    static const std::shared_ptr<AudioEngine> engine(new AudioEngine());
    return engine;
}

// ---------------------------------------------------------------------------
// Output stream (P0)
// ---------------------------------------------------------------------------

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (mRunning.load()) {
        return true;
    }

    // A route change / audio-server restart can close the stream behind our
    // back (see onErrorAfterClose). Drop that dead object before opening anew.
    if (mStream) {
        const oboe::StreamState state = mStream->getState();
        if (state == oboe::StreamState::Closed || state == oboe::StreamState::Closing) {
            mStream.reset();
        }
    }

    if (!mStream) {
        const auto self = shared_from_this();
        oboe::AudioStreamBuilder builder;
        // LowLatency + Shared is the portable fast path: AAudio is chosen on
        // API 27+, OpenSL ES on API 26, and an exclusive-mode failure cannot
        // make Play fail. Buffer size is deliberately left at Oboe's smallest
        // burst-derived default rather than inflated up front; underrun-driven
        // growth (in burst steps) plugs in here once real audio exists.
        builder.setDirection(oboe::Direction::Output)
                ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                ->setSharingMode(oboe::SharingMode::Shared)
                ->setFormat(oboe::AudioFormat::Float)
                ->setChannelCount(kChannelCount)
                ->setUsage(oboe::Usage::Media)
                ->setDataCallback(self)
                ->setErrorCallback(self);

        std::shared_ptr<oboe::AudioStream> stream;
        const oboe::Result result = builder.openStream(stream);
        if (result != oboe::Result::OK || !stream) {
            __android_log_print(ANDROID_LOG_ERROR, kTag, "openStream failed: %s",
                                oboe::convertToText(result));
            return false;
        }
        mStream = std::move(stream);
        __android_log_print(ANDROID_LOG_INFO, kTag,
                            "stream opened: %d Hz, %d ch, burst=%d frames, buffer=%d frames",
                            mStream->getSampleRate(), mStream->getChannelCount(),
                            mStream->getFramesPerBurst(), mStream->getBufferSizeInFrames());
    }

    const oboe::Result result = mStream->requestStart();
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "requestStart failed: %s",
                            oboe::convertToText(result));
        mStream->close();
        mStream.reset();
        return false;
    }

    mRunning.store(true);
    __android_log_print(ANDROID_LOG_INFO, kTag, "stream started");
    return true;
}

bool AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mRunning.store(false);
    if (!mStream) {
        return true;
    }

    mStream->requestStop();
    // close() waits for the in-flight callback to return. That is safe here
    // because this is the control thread, never the audio thread.
    const oboe::Result result = mStream->close();
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_WARN, kTag, "close failed: %s",
                            oboe::convertToText(result));
    }
    mStream.reset();
    __android_log_print(ANDROID_LOG_INFO, kTag, "stream stopped");
    return true;
}

bool AudioEngine::isRunning() const noexcept {
    return mRunning.load();
}

// ---------------------------------------------------------------------------
// Recording path (P1)
// ---------------------------------------------------------------------------

bool AudioEngine::startRecording(const std::string& wavPath) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (mInputStream || mRecordThread.joinable()) {
        return false; // one recording session at a time
    }

    const auto self = shared_from_this();
    oboe::AudioStreamBuilder builder;
    // Input: mono PCM16 at the device's native rate. Format and channel
    // conversion are explicitly enabled so the callback always receives the
    // layout the WAV header advertises, even on devices whose mic is stereo or
    // does not expose I16 natively. Same portable LowLatency + Shared path as
    // the output stream.
    builder.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::I16)
            ->setChannelCount(kRecordChannels)
            ->setFormatConversionAllowed(true)
            ->setChannelConversionAllowed(true)
            ->setDataCallback(self)
            ->setErrorCallback(self);

    std::shared_ptr<oboe::AudioStream> stream;
    const oboe::Result opened = builder.openStream(stream);
    if (opened != oboe::Result::OK || !stream) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "input openStream failed: %s",
                            oboe::convertToText(opened));
        return false;
    }

    const auto sampleRate = static_cast<uint32_t>(stream->getSampleRate());
    // File I/O on the control thread is fine (never the audio thread). Opening
    // the destination before starting the stream means a bad path fails fast.
    if (sampleRate == 0 || !mWavWriter.open(wavPath, sampleRate, kRecordChannels, 16)) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "could not open WAV destination: %s",
                            wavPath.c_str());
        stream->close();
        return false;
    }

    mRecordSampleRate = sampleRate;
    mRecordDropped.store(0, std::memory_order_relaxed);
    mRecordFailed.store(false, std::memory_order_relaxed);
    mPcmQueue.reset();
    mInputStream = std::move(stream);
    mRecordActive.store(true, std::memory_order_release);

    try {
        mRecordThread = std::thread(&AudioEngine::writerLoop, this);
    } catch (...) {
        mRecordActive.store(false, std::memory_order_release);
        mInputStream->close();
        mInputStream.reset();
        mWavWriter.finalize();
        return false;
    }

    const oboe::Result started = mInputStream->requestStart();
    if (started != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "input requestStart failed: %s",
                            oboe::convertToText(started));
        mRecordActive.store(false, std::memory_order_release);
        mInputStream->close();
        mInputStream.reset();
        mRecordThread.join();
        mWavWriter.finalize();
        return false;
    }

    __android_log_print(ANDROID_LOG_INFO, kTag,
                        "recording started: %u Hz, %d ch, PCM16 -> %s",
                        sampleRate, kRecordChannels, wavPath.c_str());
    return true;
}

long long AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mInputStream && !mRecordThread.joinable()) {
        return 0;
    }

    // Close the input stream first: close() waits for the in-flight callback,
    // so once it returns no more samples can be produced. Only then can the
    // writer thread drain the ring and exit.
    if (mInputStream) {
        mInputStream->requestStop();
        const oboe::Result closed = mInputStream->close();
        if (closed != oboe::Result::OK) {
            __android_log_print(ANDROID_LOG_WARN, kTag, "input close failed: %s",
                                oboe::convertToText(closed));
        }
        mInputStream.reset();
    }
    mRecordActive.store(false, std::memory_order_release);
    if (mRecordThread.joinable()) {
        mRecordThread.join();
    }

    const uint64_t frames = mWavWriter.framesWritten();
    const uint32_t sampleRate = mRecordSampleRate;
    const bool finalized = mWavWriter.finalize();
    const uint64_t dropped = mRecordDropped.load(std::memory_order_relaxed);
    const bool failed = mRecordFailed.load(std::memory_order_relaxed);

    if (dropped > 0) {
        __android_log_print(ANDROID_LOG_WARN, kTag,
                            "recording dropped %llu samples (writer fell behind)",
                            static_cast<unsigned long long>(dropped));
    }
    if (!finalized || failed || sampleRate == 0 || frames == 0) {
        __android_log_print(ANDROID_LOG_ERROR, kTag,
                            "recording unusable (finalized=%d failed=%d frames=%llu)",
                            finalized ? 1 : 0, failed ? 1 : 0,
                            static_cast<unsigned long long>(frames));
        return 0;
    }

    const long long durationMs = static_cast<long long>((frames * 1000ull) / sampleRate);
    __android_log_print(ANDROID_LOG_INFO, kTag, "recording stopped: %llu frames, %lld ms",
                        static_cast<unsigned long long>(frames), durationMs);
    return durationMs;
}

void AudioEngine::captureInput(void* audioData, int32_t numFrames) noexcept {
    // Real-time input callback: copy PCM16 mono samples into the SPSC ring and
    // return immediately. A full ring (writer stalled) drops samples instead
    // of blocking the audio thread; the control side logs the count on stop.
    const auto* samples = static_cast<const int16_t*>(audioData);
    const auto count = static_cast<size_t>(numFrames);
    for (size_t i = 0; i < count; ++i) {
        if (!mPcmQueue.tryPush(samples[i])) {
            mRecordDropped.fetch_add(1, std::memory_order_relaxed);
        }
    }
}

void AudioEngine::writerLoop() {
    // Normal-priority thread: the only place where recorded samples touch disk.
    int16_t buffer[kWriterChunkSamples];
    for (;;) {
        size_t filled = 0;
        while (filled < kWriterChunkSamples && mPcmQueue.tryPop(buffer[filled])) {
            ++filled;
        }
        if (filled > 0) {
            if (!mWavWriter.write(buffer, filled)) {
                mRecordFailed.store(true, std::memory_order_relaxed);
            }
            continue;
        }
        // Ring empty. Once the control thread has closed the input stream and
        // cleared mRecordActive, no producer remains: drain is complete.
        if (!mRecordActive.load(std::memory_order_acquire)) {
            break;
        }
        // Not a real-time thread, so sleeping here is fine: the ring absorbs
        // input jitter while the writer polls cheaply.
        std::this_thread::sleep_for(std::chrono::milliseconds(4));
    }
}

// ---------------------------------------------------------------------------
// Oboe callbacks
// ---------------------------------------------------------------------------

void AudioEngine::drainCommands() noexcept {
    StudioCommand command;
    while (mCommands.tryPop(command)) {
        switch (command.type) {
            case CommandType::Noop:
            default:
                break; // P2 command handlers plug in here
        }
    }
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* oboeStream,
                                                   void* audioData,
                                                   int32_t numFrames) {
    if (oboeStream->getDirection() == oboe::Direction::Input) {
        captureInput(audioData, numFrames);
        return oboe::DataCallbackResult::Continue;
    }

    // Output callback. Top of the callback: apply control changes produced on
    // the UI thread.
    drainCommands();

    // P0/P1 output engine is deliberately empty: silence is the only signal.
    // Writing the buffer is bounded and allocation-free on the real-time thread.
    const auto frames = static_cast<size_t>(numFrames);
    float* out = static_cast<float*>(audioData);
    std::fill_n(out, frames * static_cast<size_t>(kChannelCount), 0.0f);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorBeforeClose(oboe::AudioStream* oboeStream, oboe::Result error) {
    // Non-real-time callback from Oboe, so logging is allowed here.
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s stream error before close: %s",
                        oboeStream->getDirection() == oboe::Direction::Input ? "input" : "output",
                        oboe::convertToText(error));
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* oboeStream, oboe::Result error) {
    // Stream was disconnected (e.g. audio route change). Reflect the stopped
    // state; the next Play/Record tap reopens a fresh stream through the
    // control path. For recording, clearing mRecordActive lets the writer
    // thread finish and the pending stopRecording() call finalise the WAV.
    const bool isInput = oboeStream->getDirection() == oboe::Direction::Input;
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s stream closed after error: %s",
                        isInput ? "input" : "output", oboe::convertToText(error));
    if (isInput) {
        mRecordActive.store(false, std::memory_order_release);
    } else {
        mRunning.store(false);
    }
}
