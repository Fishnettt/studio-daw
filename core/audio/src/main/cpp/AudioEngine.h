#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

#include "CommandQueue.h"
#include "FloatRing.h"
#include "WavWriter.h"

struct Timeline;
struct MixState;

// Real-time audio engine.
//   P0: low-latency Oboe output stream.
//   P1: Oboe input stream -> lock-free PCM ring -> writer thread -> WAV file.
//   P2: multi-track timeline playback. A dedicated render thread decodes and
//       mixes timeline blocks (off the real-time path) into a stereo float ring
//       that the Oboe output callback drains; transport and mixer changes
//       travel UI -> render thread through the SPSC command queue.
//
// Threading contract (must never be relaxed in later phases):
//   * Control thread (JNI): start()/stop(), startRecording()/stopRecording(),
//     transport/mixer/timeline calls. May lock mControlMutex, touch the
//     filesystem and call Oboe control APIs. Only it pushes to mCommands.
//   * Oboe output callback (onAudioReady, output stream): lock-free. Only
//     copies frames out of mRing and zero-fills on underrun. Never allocates,
//     locks, logs, does I/O or calls JNI.
//   * Oboe input callback (onAudioReady, input stream): lock-free. Only pushes
//     captured PCM16 samples into mPcmQueue. Never touches files or logs.
//   * Render thread (renderLoop): normal-priority thread. Drains mCommands,
//     owns the transport/timeline/mixer state, decodes WAV blocks with pread
//     and mixes into mRing. It is not a real-time thread but it feeds one, so
//     it never blocks on I/O for long and never calls JNI.
//   * Recorder writer thread (writerLoop): normal-priority thread that pops PCM
//     from mPcmQueue and writes it to the WAV file.
class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback,
                    public std::enable_shared_from_this<AudioEngine> {
public:
    static std::shared_ptr<AudioEngine> instance();

    // Output stream control. start() opens the stream (48 kHz stereo float) and
    // launches the timeline render thread; stop() joins it and closes the
    // stream. Safe to call repeatedly.
    bool start();
    bool stop();
    bool isRunning() const noexcept;

    // Recording control (P1). startRecording() opens the mic stream and the
    // destination WAV; stopRecording() finalises the file and returns the
    // recorded duration in milliseconds (0 when nothing usable was captured).
    bool startRecording(const std::string& wavPath);
    // Opens the mic and destination WAV but keeps samples out of the file
    // until startCountIn() pre-roll finishes (or the recording is cancelled).
    bool startRecordingDeferred(const std::string& wavPath);
    // Plays a click-only count-in for bars * beatsPerBar beats, then starts
    // the transport at the last seek position and lets the take record.
    bool startCountIn(int bpm, int beatsPerBar, int bars, int denominator = 4);
    bool isCountingIn() const noexcept;
    long long countInRemainingMs() const noexcept;
    // Measured input + output latency (ms) captured when recording opened.
    float recordLatencyMs() const noexcept;
    long long stopRecording();

    // --- P2 playback / timeline ---

    // Replaces the timeline with one parsed from a tab-separated descriptor:
    //   TRACK\tgain\tpan\tmuted\tsolo      (one per track, max 16)
    //   CLIP\ttrackIndex\tstartMs\tpath    (absolute WAV path)
    // Tracks must precede clips. Returns false when the engine is not running
    // or the command queue is full (caller rebuilds on the next sync).
    bool setTimeline(const std::string& descriptor);

    bool play();
    bool pause();
    bool seek(long long ms);
    bool setLoop(bool enabled, long long endMs);
    bool setTrackGain(int index, float gain);
    bool setTrackPan(int index, float pan);
    bool setTrackMuted(int index, bool muted);
    bool setTrackSolo(int index, bool solo);
    bool setTrackEq(int index, float lowDb, float midDb, float highDb);
    bool setMasterGain(float gain);
    /** Sets the mastering trim in dB (-12..+12), applied before the limiter. */
    bool setMasterTrimDb(float trimDb);
    bool setMasterEq(float lowDb, float midDb, float highDb);
    bool setDrumLevel(int sound, float level);
    bool setDrumMuted(int sound, bool muted);
    bool setDrumMix(int sound, float pan, float reverb, float delay);
    bool setBeatGain(float gain);
    bool setBeatPan(float pan);
    bool setBeatEq(float lowDb, float midDb, float highDb);
    bool setBeatSends(float reverb, float delay);
    bool setTrackSends(int index, float reverb, float delay);
    bool setTrackComp(int index, bool enabled, float thresholdDb, float ratio);
    bool setTrackGateEnabled(int index, bool enabled);
    bool setTrackGate(int index, float thresholdDb, float rangeDb);
    bool setTrackGateTiming(int index, float attackMs, float holdMs, float releaseMs);
    bool setTrackCompTiming(int index, float attackMs, float releaseMs, float kneeDb);
    bool setTrackCompMakeup(int index, float makeupDb);
    bool setTrackDeEss(int index, float amount);
    bool setLimiterEnabled(bool enabled);
    /** Sets the master limiter ceiling (-6..0 dBFS) and release (20..500 ms). */
    bool setLimiterSettings(float ceilingDb, float releaseMs, float lookaheadMs = 2.0f,
                            bool truePeak = true);
    bool setBusGain(int index, float gain);
    bool setBusPan(int index, float pan);
    bool setBusMuted(int index, bool muted);
    bool setBusSolo(int index, bool solo);
    bool setBusEq(int index, float lowDb, float midDb, float highDb);
    bool setBusComp(int index, bool enabled, float thresholdDb, float ratio);
    bool setBusCompTiming(int index, float attackMs, float releaseMs, float kneeDb);
    bool setBusCompMakeup(int index, float makeupDb);
    bool setBusSends(int index, float reverbSend, float delaySend);

    // Auditions one synthesized drum hit on the output stream (works while the
    // transport is stopped; the Beat tab uses it when a pad is edited).
    bool previewHit(int sound, float velocity);
    // Auditions one piano-roll synth note while the transport is stopped.
    bool previewMelody(int pitch, float velocity, int synth);
    // Render load estimate 0..1+ (render time / real-time block budget).
    float cpuLoad() const noexcept;
    // Largest master limiter gain reduction in dB (decays while idle).
    float masterGainReductionDb() const noexcept;

    // Metronome (click) while the transport runs: synthesized in the render
    // thread, accents beat 1 of each bar. bpm is clamped to 40..240.
    bool setMetronome(bool enabled, int bpm, int beatsPerBar, int denominator = 4);

    // Post-fader peak levels (0..1) for the mixer meters. Decayed in the
    // render thread; control-path reads are lock-free.
    float trackPeak(int index) const noexcept;
    float beatPeak() const noexcept;
    float busPeak(int index) const noexcept;
    float masterPeak() const noexcept;
    /** Copies the most recent master-output frames (interleaved stereo) for
     *  the live analyzer; returns the number of frames copied (up to maxFrames). */
    size_t readMasterScope(float* outStereo, size_t maxFrames) const noexcept;

    // Offline mixdown (P3): renders the descriptor timeline (same mixer, EQ,
    // pan, mute/solo and master gain as live playback) to a 48 kHz stereo
    // PCM16 WAV at outPath. Control-path call, synchronous; returns the
    // rendered duration in ms, or 0 on failure/empty timeline.
    long long exportWav(const std::string& descriptor, const std::string& outPath,
                        int bitDepth = 16, long long minDurationMs = 0);

    // Playhead as heard from the speaker: rendered position minus the frames
    // still queued in the ring. Monotonic while playing, no drift accumulation.
    long long positionMs() const noexcept;
    bool isPlaying() const noexcept;
    long long underrunCount() const noexcept;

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

    // Input callback helper: allocation-free and lock-free.
    void captureInput(void* audioData, int32_t numFrames) noexcept;

    // Writer-thread loop: drains mPcmQueue into mWavWriter.
    void writerLoop();

    // Opens input stream + WAV; armed=true keeps the writer gated until the
    // render thread releases it after the count-in.
    bool startRecordingInternal(const std::string& wavPath, bool armed);
    // Render-thread loop: command handling, transport, block mixing, ring feed.
    void renderLoop();
    // Mixes one block: clips -> per-track EQ -> compressor insert -> pregain/pan -> master -> clamp.
    // trackScratch, clipScratch, reverbIn and delayIn must each hold at least
    // frames*2 floats. clipScratch isolates a single clip so fades can shape
    // it; reverbIn/delayIn collect post-fader sends for the shared FX buses.
    // writeMeters updates the peak meters (render thread only; export passes false).
    void mixBlock(float* dst, float* trackScratch, float* clipScratch, float* reverbIn,
                  float* delayIn, float* busScratch, MixState* fx, Timeline* timeline,
                  int64_t blockStartFrame, uint32_t frames, bool writeMeters);
    void publishPosition(int64_t frame) noexcept;
    bool pushCommand(CommandType type, int32_t index = 0, float value = 0.0f,
                     uintptr_t ptr = 0, float value2 = 0.0f, float value3 = 0.0f) noexcept;
    void clearPendingTimelines() noexcept;

    // Serialises all control-path calls. No callback and no render/writer
    // thread ever touches this mutex.
    std::mutex mControlMutex;

    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mRunning{false};

    // UI -> render thread command hand-off.
    CommandQueue mCommands;

    // --- P1 recording path ---
    std::shared_ptr<oboe::AudioStream> mInputStream;
    std::thread mRecordThread;
    WavWriter mWavWriter;
    SpscQueue<int16_t, 65536> mPcmQueue;
    std::atomic<bool> mRecordActive{false};
    std::atomic<bool> mRecordFailed{false};
    std::atomic<uint64_t> mRecordDropped{0};
    uint32_t mRecordSampleRate = 0;
    // True only while captured input should be written (false during a
    // count-in pre-roll and after stop is requested).
    std::atomic<bool> mRecordGateOpen{true};
    std::atomic<bool> mCountingIn{false};
    std::atomic<int64_t> mCountInRemainingUs{0};
    std::atomic<float> mRecordLatencyMs{0.0f};
    std::atomic<float> mCpuLoad{0.0f};
    std::atomic<float> mMasterGrDb{0.0f};

    // --- P2 timeline playback path ---
    static constexpr uint32_t kRingCapacityFrames = 32768; // ~683 ms at 48 kHz
    std::thread mRenderThread;
    std::atomic<bool> mRenderExit{false};
    // True only while the callback may legitimately expect audio (set after
    // the first block lands in the ring), so priming is not counted as an
    // underrun.
    std::atomic<bool> mTransportPlaying{false};
    std::atomic<bool> mPlayingFlag{false};
    std::atomic<int64_t> mPositionUs{0};
    std::atomic<uint64_t> mUnderruns{0};
    FloatRing mRing{kRingCapacityFrames};
    // Written by the control thread before the render thread starts; read only
    // by the render thread afterwards.
    int32_t mSampleRate = 48000;
    int32_t mFramesPerBurst = 128;
    oboe::AudioStream* mStreamForRender = nullptr;
    // Owned by the render thread once a SetTimeline command is consumed.
    Timeline* mRenderTimeline = nullptr;

    // Peak meters (P4): written by the render thread, read by the UI.
    static constexpr int kMeterTracks = 16;
    std::atomic<float> mTrackPeak[kMeterTracks]{};
    std::atomic<float> mBeatPeak{0.0f};
    static constexpr int kMeterBuses = 4;
    std::atomic<float> mBusPeak[kMeterBuses]{};
    std::atomic<float> mMasterPeak{0.0f};
    // Master scope ring for the live analyzer: audio thread writes, UI copies.
    static constexpr size_t kScopeFrames = 8192; // ~170 ms at 48 kHz
    std::array<float, kScopeFrames * 2> mScope{};
    std::atomic<uint64_t> mScopeWritten{0};
};
