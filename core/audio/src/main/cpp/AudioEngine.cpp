#include "AudioEngine.h"

#include <android/log.h>

#include <algorithm>
#include <cstddef>
#include <utility>

namespace {
constexpr char kTag[] = "StudioAudio";

// Stereo float output. Oboe converts if the device prefers another native
// format or channel count, so the callback contract stays the same on every
// device and on both backends (AAudio / OpenSL ES).
constexpr int32_t kChannelCount = 2;
} // namespace

std::shared_ptr<AudioEngine> AudioEngine::instance() {
    // Intentionally leaked singleton: avoids static-destruction ordering
    // problems with Oboe/AAudio while the process is shutting down.
    // `new` (instead of make_shared) keeps the constructor private.
    static const std::shared_ptr<AudioEngine> engine(new AudioEngine());
    return engine;
}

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

void AudioEngine::drainCommands() noexcept {
    StudioCommand command;
    while (mCommands.tryPop(command)) {
        switch (command.type) {
            case CommandType::Noop:
            default:
                break; // P1/P2 command handlers plug in here
        }
    }
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* /*oboeStream*/,
                                                   void* audioData,
                                                   int32_t numFrames) {
    // Top of the callback: apply control changes produced on the UI thread.
    drainCommands();

    // P0 engine is deliberately empty: silence is the only signal. Writing the
    // buffer is bounded and allocation-free on the real-time thread.
    const auto frames = static_cast<size_t>(numFrames);
    float* out = static_cast<float*>(audioData);
    std::fill_n(out, frames * static_cast<size_t>(kChannelCount), 0.0f);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorBeforeClose(oboe::AudioStream* /*oboeStream*/, oboe::Result error) {
    // Non-real-time callback from Oboe, so logging is allowed here.
    __android_log_print(ANDROID_LOG_ERROR, kTag, "stream error before close: %s",
                        oboe::convertToText(error));
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*oboeStream*/, oboe::Result error) {
    // Stream was disconnected (e.g. audio route change). Reflect the stopped
    // state; the next Play tap reopens a fresh stream through start().
    __android_log_print(ANDROID_LOG_ERROR, kTag, "stream closed after error: %s",
                        oboe::convertToText(error));
    mRunning.store(false);
}
