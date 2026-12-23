#include "AudioEngine.h"

#include <android/log.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstddef>
#include <cstdlib>
#include <memory>
#include <utility>
#include <vector>

#include "WavReader.h"

namespace {
constexpr char kTag[] = "StudioAudio";

// Stereo float output at a fixed internal rate. Oboe converts format, channel
// count and sample rate if the device prefers something else, so the callback
// contract stays the same on every device and on both backends.
constexpr int32_t kChannelCount = 2;
constexpr int32_t kOutputSampleRate = 48000;

// Mono PCM16 recording. The input stream asks Oboe for this exact layout and
// enables format/channel conversion so the callback always sees int16 mono.
constexpr int32_t kRecordChannels = 1;

// Number of samples drained per filesystem write on the writer thread.
constexpr size_t kWriterChunkSamples = 1024;

// Timeline mixing constants.
constexpr int kMaxTracks = 8;
constexpr double kTimelineRate = 48000.0;
constexpr double kMsToTimelineFrames = kTimelineRate / 1000.0;

std::vector<std::string> splitTabs(const std::string& line) {
    std::vector<std::string> tokens;
    size_t start = 0;
    for (;;) {
        const size_t tab = line.find('\t', start);
        if (tab == std::string::npos) {
            tokens.push_back(line.substr(start));
            break;
        }
        tokens.push_back(line.substr(start, tab - start));
        start = tab + 1;
    }
    return tokens;
}
} // namespace

// Timeline snapshot built on the control thread and handed to the render
// thread by pointer through the command queue. The render thread owns it from
// the moment it pops the SetTimeline command and deletes it on replacement or
// shutdown; the control thread deletes it only if the push failed.
struct Timeline {
    struct TrackMix {
        float gain = 1.0f;
        float pan = 0.0f;
        bool muted = false;
        bool solo = false;
    };
    struct Clip {
        int trackIndex = 0;
        int64_t startFrame = 0;
        int64_t endFrame = 0;
        std::unique_ptr<WavReader> reader;
    };
    TrackMix tracks[kMaxTracks];
    int trackCount = 0;
    std::vector<Clip> clips;
    int64_t endFrame = 0;
};


std::shared_ptr<AudioEngine> AudioEngine::instance() {
    // Intentionally leaked singleton: avoids static-destruction ordering
    // problems with Oboe/AAudio while the process is shutting down.
    // `new` (instead of make_shared) keeps the constructor private.
    static const std::shared_ptr<AudioEngine> engine(new AudioEngine());
    return engine;
}

// ---------------------------------------------------------------------------
// Output stream + render thread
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
        // make Play fail. Buffer size is left at Oboe's burst-derived default;
        // underrun-driven growth (in burst steps) happens on the render thread
        // once real audio is flowing.
        builder.setDirection(oboe::Direction::Output)
                ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                ->setSharingMode(oboe::SharingMode::Shared)
                ->setFormat(oboe::AudioFormat::Float)
                ->setChannelCount(kChannelCount)
                ->setSampleRate(kOutputSampleRate)
                ->setFormatConversionAllowed(true)
                ->setChannelConversionAllowed(true)
                ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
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

    // Everything the render thread reads is set up before it is spawned. The
    // reported stream rate is what the callback actually receives, so the
    // renderer and the ring always agree even if Oboe picked a different rate.
    const int32_t rate = mStream->getSampleRate();
    mSampleRate = rate > 0 ? rate : kOutputSampleRate;
    mFramesPerBurst = mStream->getFramesPerBurst();
    mStreamForRender = mStream.get();
    mRing.reset();
    mRenderExit.store(false, std::memory_order_release);
    mTransportPlaying.store(false, std::memory_order_relaxed);
    mPlayingFlag.store(false, std::memory_order_relaxed);
    mUnderruns.store(0, std::memory_order_relaxed);
    mCommands.reset();

    try {
        mRenderThread = std::thread(&AudioEngine::renderLoop, this);
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "could not start render thread");
        mStreamForRender = nullptr;
        mStream->requestStop();
        mStream->close();
        mStream.reset();
        return false;
    }

    mRunning.store(true);
    __android_log_print(ANDROID_LOG_INFO, kTag, "stream started (%d Hz internal)", mSampleRate);
    return true;
}

bool AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mRunning.store(false);
    mRenderExit.store(true, std::memory_order_release);
    if (mRenderThread.joinable()) {
        mRenderThread.join(); // render thread deletes its own timeline on exit
    }
    // Commands the render thread never consumed still hold timeline pointers.
    clearPendingTimelines();
    mStreamForRender = nullptr;
    mRing.reset();
    mTransportPlaying.store(false, std::memory_order_relaxed);
    mPlayingFlag.store(false, std::memory_order_relaxed);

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
// P2 transport / timeline API (control thread)
// ---------------------------------------------------------------------------

bool AudioEngine::pushCommand(CommandType type, int32_t index, float value,
                              uintptr_t ptr) noexcept {
    if (!mRunning.load(std::memory_order_acquire)) {
        return false;
    }
    StudioCommand command;
    command.type = type;
    command.index = index;
    command.value = value;
    command.ptr = ptr;
    return mCommands.tryPush(command);
}

void AudioEngine::clearPendingTimelines() noexcept {
    StudioCommand command;
    while (mCommands.tryPop(command)) {
        if (command.type == CommandType::SetTimeline && command.ptr != 0) {
            delete reinterpret_cast<Timeline*>(command.ptr);
        }
    }
    mCommands.reset();
}

bool AudioEngine::setTimeline(const std::string& descriptor) {
    if (!mRunning.load(std::memory_order_acquire)) {
        return false;
    }
    std::unique_ptr<Timeline> timeline(new (std::nothrow) Timeline());
    if (!timeline) {
        return false;
    }

    size_t lineStart = 0;
    while (lineStart < descriptor.size()) {
        const size_t lineEnd = descriptor.find('\n', lineStart);
        const size_t stop = lineEnd == std::string::npos ? descriptor.size() : lineEnd;
        const std::string line = descriptor.substr(lineStart, stop - lineStart);
        lineStart = stop + 1;
        if (line.empty()) {
            continue;
        }
        const std::vector<std::string> tokens = splitTabs(line);
        if (tokens.empty()) {
            continue;
        }
        if (tokens[0] == "TRACK") {
            if (tokens.size() < 5 || timeline->trackCount >= kMaxTracks) {
                continue;
            }
            Timeline::TrackMix& mix = timeline->tracks[timeline->trackCount++];
            mix.gain = std::strtof(tokens[1].c_str(), nullptr);
            mix.pan = std::strtof(tokens[2].c_str(), nullptr);
            mix.muted = std::strtol(tokens[3].c_str(), nullptr, 10) != 0;
            mix.solo = std::strtol(tokens[4].c_str(), nullptr, 10) != 0;
            mix.gain = std::clamp(mix.gain, 0.0f, 2.0f);
            mix.pan = std::clamp(mix.pan, -1.0f, 1.0f);
        } else if (tokens[0] == "CLIP") {
            if (tokens.size() < 4 || timeline->trackCount == 0) {
                continue;
            }
            const long trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
            if (trackIndex < 0 || trackIndex >= timeline->trackCount) {
                continue;
            }
            const double startMs = std::strtod(tokens[2].c_str(), nullptr);
            auto reader = std::make_unique<WavReader>();
            if (!reader->open(tokens[3])) {
                __android_log_print(ANDROID_LOG_WARN, kTag,
                                    "skipping unreadable clip: %s", tokens[3].c_str());
                continue;
            }
            Timeline::Clip clip;
            clip.trackIndex = static_cast<int>(trackIndex);
            clip.startFrame = static_cast<int64_t>(
                std::llround(std::max(0.0, startMs) * kMsToTimelineFrames));
            const double outFrames = static_cast<double>(reader->frames()) * kTimelineRate /
                                     static_cast<double>(reader->sampleRate());
            clip.endFrame = clip.startFrame + static_cast<int64_t>(std::llround(outFrames));
            clip.reader = std::move(reader);
            if (clip.endFrame > timeline->endFrame) {
                timeline->endFrame = clip.endFrame;
            }
            timeline->clips.push_back(std::move(clip));
        }
    }

    const int trackCount = timeline->trackCount;
    const size_t clipCount = timeline->clips.size();
    Timeline* raw = timeline.release();
    if (!pushCommand(CommandType::SetTimeline, 0, 0.0f,
                     reinterpret_cast<uintptr_t>(raw))) {
        delete raw;
        return false;
    }
    __android_log_print(ANDROID_LOG_INFO, kTag, "timeline queued: %d tracks, %zu clips",
                        trackCount, clipCount);
    return true;
}

bool AudioEngine::play() {
    return pushCommand(CommandType::Play);
}

bool AudioEngine::pause() {
    return pushCommand(CommandType::Pause);
}

bool AudioEngine::seek(long long ms) {
    return pushCommand(CommandType::Seek, 0, static_cast<float>(ms < 0 ? 0 : ms));
}

bool AudioEngine::setLoop(bool enabled, long long endMs) {
    return pushCommand(CommandType::SetLoop, enabled ? 1 : 0,
                       static_cast<float>(endMs < 0 ? 0 : endMs));
}

bool AudioEngine::setTrackGain(int index, float gain) {
    return pushCommand(CommandType::SetTrackGain, index, gain);
}

bool AudioEngine::setTrackPan(int index, float pan) {
    return pushCommand(CommandType::SetTrackPan, index, pan);
}

bool AudioEngine::setTrackMuted(int index, bool muted) {
    return pushCommand(CommandType::SetTrackMuted, index, muted ? 1.0f : 0.0f);
}

bool AudioEngine::setTrackSolo(int index, bool solo) {
    return pushCommand(CommandType::SetTrackSolo, index, solo ? 1.0f : 0.0f);
}

long long AudioEngine::positionMs() const noexcept {
    return mPositionUs.load(std::memory_order_relaxed) / 1000;
}

bool AudioEngine::isPlaying() const noexcept {
    return mPlayingFlag.load(std::memory_order_acquire);
}

long long AudioEngine::underrunCount() const noexcept {
    return static_cast<long long>(mUnderruns.load(std::memory_order_relaxed));
}

// ---------------------------------------------------------------------------
// Render thread (P2)
// ---------------------------------------------------------------------------

void AudioEngine::publishPosition(int64_t frame) noexcept {
    if (frame < 0) {
        frame = 0;
    }
    const int64_t us = static_cast<int64_t>(
        (static_cast<double>(frame) * 1000000.0) / static_cast<double>(mSampleRate));
    mPositionUs.store(us, std::memory_order_relaxed);
}

void AudioEngine::mixBlock(float* dst, const Timeline* timeline, int64_t blockStartFrame,
                           uint32_t frames) {
    if (!timeline || frames == 0) {
        return;
    }
    bool anySolo = false;
    for (int i = 0; i < timeline->trackCount; ++i) {
        anySolo = anySolo || timeline->tracks[i].solo;
    }
    float gainL[kMaxTracks]{};
    float gainR[kMaxTracks]{};
    constexpr float kCentreGain = 1.41421356f; // sqrt(2): constant power, unity at centre
    constexpr float kQuarterPi = 0.78539816f;
    for (int i = 0; i < timeline->trackCount; ++i) {
        const Timeline::TrackMix& mix = timeline->tracks[i];
        const bool audible = !mix.muted && (!anySolo || mix.solo);
        if (!audible) {
            continue;
        }
        const float angle = (mix.pan + 1.0f) * kQuarterPi;
        gainL[i] = mix.gain * std::cos(angle) * kCentreGain;
        gainR[i] = mix.gain * std::sin(angle) * kCentreGain;
    }

    const int64_t blockEndFrame = blockStartFrame + static_cast<int64_t>(frames);
    for (const Timeline::Clip& clip : timeline->clips) {
        if (clip.trackIndex < 0 || clip.trackIndex >= timeline->trackCount) {
            continue;
        }
        if (clip.endFrame <= blockStartFrame || clip.startFrame >= blockEndFrame) {
            continue;
        }
        const float gL = gainL[clip.trackIndex];
        const float gR = gainR[clip.trackIndex];
        if (gL == 0.0f && gR == 0.0f) {
            continue;
        }
        int64_t clipFrame = blockStartFrame - clip.startFrame;
        size_t dstOffset = 0;
        if (clipFrame < 0) {
            // Clip begins partway through this block.
            dstOffset = static_cast<size_t>(-clipFrame);
            clipFrame = 0;
        }
        if (dstOffset >= frames) {
            continue;
        }
        clip.reader->mixInto(clipFrame, frames - static_cast<uint32_t>(dstOffset), dst,
                             dstOffset, gL, gR);
    }

    const size_t samples = static_cast<size_t>(frames) * 2;
    for (size_t i = 0; i < samples; ++i) {
        dst[i] = std::clamp(dst[i], -1.0f, 1.0f);
    }
}

void AudioEngine::renderLoop() {
    constexpr uint32_t kBlockFrames = 512;
    constexpr uint32_t kInitialTargetFill = 1024; // ~21 ms at 48 kHz
    constexpr uint32_t kMaxTargetFill = 8192;

    std::vector<float> block(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    uint32_t targetFill = kInitialTargetFill;
    uint64_t seenUnderruns = 0;
    const double msToFrames = static_cast<double>(mSampleRate) / 1000.0;

    bool playing = false;
    bool loopEnabled = false;
    int64_t loopEndFrame = 0;
    int64_t renderFrame = 0;

    auto publish = [this](int64_t frame) { publishPosition(frame); };

    while (!mRenderExit.load(std::memory_order_acquire)) {
        // Top of every pass: apply control changes. Deleting an old timeline
        // closes its file descriptors; this is the render thread, not the
        // Oboe callback, so that is allowed.
        StudioCommand command;
        while (mCommands.tryPop(command)) {
            switch (command.type) {
                case CommandType::SetTimeline: {
                    Timeline* next = reinterpret_cast<Timeline*>(command.ptr);
                    delete mRenderTimeline;
                    mRenderTimeline = next;
                    break;
                }
                case CommandType::Play: {
                    if (mRenderTimeline && mRenderTimeline->endFrame > 0 &&
                        renderFrame >= mRenderTimeline->endFrame) {
                        renderFrame = 0;
                    }
                    if (loopEnabled && loopEndFrame > 0 && renderFrame >= loopEndFrame) {
                        renderFrame = 0;
                    }
                    playing = true;
                    mTransportPlaying.store(false, std::memory_order_release);
                    mPlayingFlag.store(true, std::memory_order_release);
                    break;
                }
                case CommandType::Pause: {
                    if (playing) {
                        playing = false;
                        mTransportPlaying.store(false, std::memory_order_release);
                        mPlayingFlag.store(false, std::memory_order_release);
                        publish(renderFrame);
                    }
                    break;
                }
                case CommandType::Seek: {
                    int64_t frame = static_cast<int64_t>(
                        std::llround(static_cast<double>(command.value) * msToFrames));
                    if (frame < 0) {
                        frame = 0;
                    }
                    renderFrame = frame;
                    publish(renderFrame);
                    break;
                }
                case CommandType::SetLoop: {
                    loopEnabled = command.index != 0;
                    loopEndFrame = static_cast<int64_t>(
                        std::llround(static_cast<double>(command.value) * msToFrames));
                    break;
                }
                case CommandType::SetTrackGain:
                case CommandType::SetTrackPan:
                case CommandType::SetTrackMuted:
                case CommandType::SetTrackSolo: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->trackCount) {
                        break;
                    }
                    Timeline::TrackMix& mix = mRenderTimeline->tracks[command.index];
                    switch (command.type) {
                        case CommandType::SetTrackGain:
                            mix.gain = std::clamp(command.value, 0.0f, 2.0f);
                            break;
                        case CommandType::SetTrackPan:
                            mix.pan = std::clamp(command.value, -1.0f, 1.0f);
                            break;
                        case CommandType::SetTrackMuted:
                            mix.muted = command.value > 0.5f;
                            break;
                        case CommandType::SetTrackSolo:
                            mix.solo = command.value > 0.5f;
                            break;
                        default:
                            break;
                    }
                    break;
                }
                case CommandType::Noop:
                default:
                    break;
            }
        }

        if (!playing) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
            continue;
        }

        // Buffer strategy: start at the smallest practical fill and grow the
        // target (and the device buffer) in burst-sized steps whenever the
        // callback reports an underrun.
        const uint64_t ur = mUnderruns.load(std::memory_order_relaxed);
        if (ur != seenUnderruns) {
            seenUnderruns = ur;
            if (targetFill < kMaxTargetFill) {
                const uint32_t step =
                    mFramesPerBurst > 0 ? static_cast<uint32_t>(mFramesPerBurst) : 256u;
                targetFill = std::min(kMaxTargetFill, targetFill + std::max(256u, step));
                oboe::AudioStream* s = mStreamForRender;
                if (s) {
                    const int32_t current = s->getBufferSizeInFrames();
                    s->setBufferSizeInFrames(current + static_cast<int32_t>(step));
                }
                __android_log_print(ANDROID_LOG_WARN, kTag,
                                    "underrun (%llu), growing target fill to %u frames",
                                    static_cast<unsigned long long>(ur), targetFill);
            }
        }

        if (mRing.availableToRead() >= targetFill) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
            continue;
        }
        if (mRing.availableToWrite() < kBlockFrames) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
            continue;
        }

        const Timeline* timeline = mRenderTimeline;
        const int64_t timelineEnd = timeline ? timeline->endFrame : 0;
        if (loopEnabled && loopEndFrame > 0 && renderFrame >= loopEndFrame) {
            renderFrame = 0;
        }

        uint32_t frames = kBlockFrames;
        if (!loopEnabled && timelineEnd > 0) {
            if (renderFrame >= timelineEnd) {
                playing = false;
                mTransportPlaying.store(false, std::memory_order_release);
                mPlayingFlag.store(false, std::memory_order_release);
                publish(renderFrame);
                continue;
            }
            if (renderFrame + static_cast<int64_t>(frames) > timelineEnd) {
                frames = static_cast<uint32_t>(timelineEnd - renderFrame);
            }
        }
        if (loopEnabled && loopEndFrame > 0 && renderFrame < loopEndFrame &&
            renderFrame + static_cast<int64_t>(frames) > loopEndFrame) {
            frames = static_cast<uint32_t>(loopEndFrame - renderFrame);
        }
        if (frames == 0) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
            continue;
        }

        std::fill_n(block.data(), static_cast<size_t>(frames) * 2, 0.0f);
        mixBlock(block.data(), timeline, renderFrame, frames);
        mRing.write(block.data(), frames);
        renderFrame += static_cast<int64_t>(frames);
        if (loopEnabled && loopEndFrame > 0 && renderFrame >= loopEndFrame) {
            renderFrame = 0;
        }

        if (!mTransportPlaying.load(std::memory_order_relaxed)) {
            // First block is in the ring: from now on an empty ring is a real
            // underrun rather than priming latency.
            mTransportPlaying.store(true, std::memory_order_release);
        }
        // What the listener hears is the rendered position minus the frames
        // still buffered in the ring.
        int64_t heard = renderFrame - static_cast<int64_t>(mRing.availableToRead());
        if (heard < 0) {
            heard = 0;
        }
        publish(heard);

        if (!loopEnabled && timelineEnd > 0 && renderFrame >= timelineEnd) {
            playing = false;
            mTransportPlaying.store(false, std::memory_order_release);
            mPlayingFlag.store(false, std::memory_order_release);
            publish(renderFrame);
        }
    }

    delete mRenderTimeline;
    mRenderTimeline = nullptr;
    mTransportPlaying.store(false, std::memory_order_release);
    mPlayingFlag.store(false, std::memory_order_release);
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

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* oboeStream,
                                                   void* audioData,
                                                   int32_t numFrames) {
    if (oboeStream->getDirection() == oboe::Direction::Input) {
        captureInput(audioData, numFrames);
        return oboe::DataCallbackResult::Continue;
    }

    // Output callback: strictly a ring consumer. Frames already mixed by the
    // render thread are copied straight to the device buffer; if the ring ran
    // dry the remainder is zero-filled (silence, never garbage) and counted as
    // an underrun while the transport is actually playing.
    const auto frames = static_cast<size_t>(numFrames);
    float* out = static_cast<float*>(audioData);
    const uint32_t got = mRing.read(out, static_cast<uint32_t>(frames));
    const size_t gotSamples = static_cast<size_t>(got) * 2;
    if (got < frames) {
        std::fill(out + gotSamples, out + frames * 2, 0.0f);
        if (mTransportPlaying.load(std::memory_order_relaxed)) {
            mUnderruns.fetch_add(1, std::memory_order_relaxed);
        }
    }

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
    // state; the next start()/Record tap reopens a fresh stream through the
    // control path. For recording, clearing mRecordActive lets the writer
    // thread finish and the pending stopRecording() call finalise the WAV.
    const bool isInput = oboeStream->getDirection() == oboe::Direction::Input;
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s stream closed after error: %s",
                        isInput ? "input" : "output", oboe::convertToText(error));
    if (isInput) {
        mRecordActive.store(false, std::memory_order_release);
    } else {
        mRunning.store(false);
        mPlayingFlag.store(false, std::memory_order_release);
    }
}
