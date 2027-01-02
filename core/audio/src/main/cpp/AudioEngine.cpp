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
#include "MixFx.h"
#include "DrumSynth.h"
#include "MelodySynth.h"

namespace drums = studio::drums;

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
constexpr int kMaxTracks = 16;
constexpr int kMaxBuses = 4;
constexpr double kTimelineRate = 48000.0;
constexpr double kMsToTimelineFrames = kTimelineRate / 1000.0;

// --- P3 per-track 3-band EQ: RBJ biquads, zero-latency and RT-safe ---
// Direct form II transposed, one state pair per channel. Flat (0 dB) bands
// are unity coefficients and the whole chain is skipped when inactive.
struct Biquad {
    float b0 = 1.0f;
    float b1 = 0.0f;
    float b2 = 0.0f;
    float a1 = 0.0f;
    float a2 = 0.0f;
    float z1[2] = {0.0f, 0.0f};
    float z2[2] = {0.0f, 0.0f};

    void reset() noexcept {
        b0 = 1.0f;
        b1 = 0.0f;
        b2 = 0.0f;
        a1 = 0.0f;
        a2 = 0.0f;
        z1[0] = z1[1] = 0.0f;
        z2[0] = z2[1] = 0.0f;
    }

    float process(float x, int channel) noexcept {
        const float y = b0 * x + z1[channel];
        z1[channel] = b1 * x - a1 * y + z2[channel];
        z2[channel] = b2 * x - a2 * y;
        return y;
    }
};

constexpr float kEqLowHz = 250.0f;
constexpr float kEqMidHz = 1000.0f;
constexpr float kEqHighHz = 4000.0f;
constexpr float kEqMaxDb = 12.0f;

enum class FilterKind { LowShelf, Peak, HighShelf };

void configureBiquad(Biquad& q, FilterKind kind, float f0, float qValue, float db, double sampleRate) {
    q.reset();
    if (std::fabs(db) < 0.05f) {
        return;
    }
    const double A = std::pow(10.0, static_cast<double>(db) / 40.0);
    const double w0 = 2.0 * 3.14159265358979323846 * static_cast<double>(f0) / sampleRate;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    double b0 = 1.0, b1 = 0.0, b2 = 0.0, a0 = 1.0, a1 = 0.0, a2 = 0.0;
    if (kind == FilterKind::Peak) {
        const double alpha = sinw / (2.0 * static_cast<double>(qValue));
        b0 = 1.0 + alpha * A;
        b1 = -2.0 * cosw;
        b2 = 1.0 - alpha * A;
        a0 = 1.0 + alpha / A;
        a1 = -2.0 * cosw;
        a2 = 1.0 - alpha / A;
    } else {
        // Shelf slope S = 1.
        const double alpha = sinw * 0.70710678118654752;
        const double shelf = 2.0 * std::sqrt(A) * alpha;
        if (kind == FilterKind::LowShelf) {
            b0 = A * ((A + 1.0) - (A - 1.0) * cosw + shelf);
            b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosw);
            b2 = A * ((A + 1.0) - (A - 1.0) * cosw - shelf);
            a0 = (A + 1.0) + (A - 1.0) * cosw + shelf;
            a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosw);
            a2 = (A + 1.0) + (A - 1.0) * cosw - shelf;
        } else {
            b0 = A * ((A + 1.0) + (A - 1.0) * cosw + shelf);
            b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosw);
            b2 = A * ((A + 1.0) + (A - 1.0) * cosw - shelf);
            a0 = (A + 1.0) - (A - 1.0) * cosw + shelf;
            a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosw);
            a2 = (A + 1.0) - (A - 1.0) * cosw - shelf;
        }
    }
    q.b0 = static_cast<float>(b0 / a0);
    q.b1 = static_cast<float>(b1 / a0);
    q.b2 = static_cast<float>(b2 / a0);
    q.a1 = static_cast<float>(a1 / a0);
    q.a2 = static_cast<float>(a2 / a0);
}

// P4 click track: deterministic from the absolute project frame, so clicks
// stay on the beat across blocks and need no per-block state in the render
// thread. Accents beat 1 of each bar.
void addMetronome(float* dst, int64_t startFrame, uint32_t frames, int bpm, int beatsPerBar,
                  int denominator = 4) noexcept {
    if (bpm <= 0 || frames == 0) {
        return;
    }
    if (beatsPerBar <= 0) {
        beatsPerBar = 4;
    }
    if (denominator != 8) {
        denominator = 4;
    }
    constexpr double kPi = 3.14159265358979323846;
    const double sr = kTimelineRate;
    const double beatFrames = (60.0 * sr / static_cast<double>(bpm)) *
                              (denominator == 8 ? 0.5 : 1.0);
    const int accentEvery = (denominator == 8 && beatsPerBar % 3 == 0) ? 3 : beatsPerBar;
    const int64_t clickFrames = static_cast<int64_t>(std::llround(0.05 * sr));
    const int64_t blockEnd = startFrame + static_cast<int64_t>(frames);
    int64_t beat = static_cast<int64_t>(std::floor(static_cast<double>(startFrame) / beatFrames));
    for (;; ++beat) {
        const int64_t beatStart =
            static_cast<int64_t>(std::llround(static_cast<double>(beat) * beatFrames));
        if (beatStart >= blockEnd) {
            break;
        }
        if (beatStart + clickFrames <= startFrame) {
            continue;
        }
        const bool accent = ((beat % accentEvery) + accentEvery) % accentEvery == 0;
        const double freq = accent ? 1500.0 : 1000.0;
        const double amp = accent ? 0.65 : 0.45;
        const int64_t from = std::max<int64_t>(beatStart, startFrame);
        const int64_t to = std::min<int64_t>(beatStart + clickFrames, blockEnd);
        for (int64_t fr = from; fr < to; ++fr) {
            const double t = static_cast<double>(fr - beatStart) / sr;
            const double attack = std::min(1.0, t / 0.001);
            const double env = attack * std::exp(-t / 0.012);
            const float click =
                static_cast<float>(std::sin(2.0 * kPi * freq * t) * env * amp);
            const size_t idx = static_cast<size_t>(fr - startFrame) * 2;
            dst[idx] = std::clamp(dst[idx] + click, -1.0f, 1.0f);
            dst[idx + 1] = std::clamp(dst[idx + 1] + click, -1.0f, 1.0f);
        }
    }
}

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
// Gain of a sorted automation lane at a timeline frame (linear between points,
// held flat outside the points, unity when empty). Deterministic from the
// absolute frame so playback and export evaluate the exact same envelope.
float automationGainAt(const std::vector<std::pair<int64_t, float>>& points, int64_t frame) {
    if (points.empty()) {
        return 1.0f;
    }
    if (frame <= points.front().first) {
        return points.front().second;
    }
    if (frame >= points.back().first) {
        return points.back().second;
    }
    size_t lo = 0;
    size_t hi = points.size() - 1;
    while (hi - lo > 1) {
        const size_t mid = (lo + hi) / 2;
        if (points[mid].first <= frame) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    const auto& a = points[lo];
    const auto& b = points[hi];
    const int64_t span = b.first - a.first;
    if (span <= 0) {
        return b.second;
    }
    const float t = static_cast<float>(frame - a.first) / static_cast<float>(span);
    return a.second + (b.second - a.second) * t;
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
        // Submix bus routing: 1..busCount index into buses, 0 = straight to master.
        int bus = 0;
        float eqLowDb = 0.0f;
        float eqMidDb = 0.0f;
        float eqHighDb = 0.0f;
        bool eqActive = false;
        Biquad eq[3];
        // Post-fader send levels into the shared reverb / delay buses (0..1).
        float reverbSend = 0.0f;
        float delaySend = 0.0f;
        // Per-track compressor insert (pre-fader).
        bool compEnabled = false;
        float compThresholdDb = -18.0f;
        float compRatio = 4.0f;
        float compAttackMs = 10.0f;
        float compReleaseMs = 140.0f;
        float compKneeDb = 0.0f;
        float compMakeupDb = 0.0f;
        StudioCompressor comp;
        // Pre-compressor de-esser insert (0 = bypass, 1 = full sibilance taming).
        float deEssAmount = 0.0f;
        bool deEssActive = false;
        StudioDeEsser deEss;
        // Pre-compressor noise gate insert (TRACK tokens 16..18).
        bool gateEnabled = false;
        float gateThresholdDb = -45.0f;
        float gateRangeDb = -40.0f;
        float gateAttackMs = 2.0f;
        float gateHoldMs = 0.0f;
        float gateReleaseMs = 120.0f;
        StudioGate gate;
        // Volume automation (AUTO lines): sorted (timeline frame, gain) points.
        std::vector<std::pair<int64_t, float>> automation;
        // Pan / reverb-send / delay-send automation lanes (PAN / REV / DLY).
        std::vector<std::pair<int64_t, float>> panAuto;
        std::vector<std::pair<int64_t, float>> revAuto;
        std::vector<std::pair<int64_t, float>> dlyAuto;
    };
    // Submix bus: tracks routed to it sum here, then pass its EQ, fader,
    // pan and meter before reaching the master bus. No sends/compressor.
    struct BusMix {
        float gain = 1.0f;
        float pan = 0.0f;
        bool muted = false;
        bool solo = false;
        float eqLowDb = 0.0f;
        float eqMidDb = 0.0f;
        float eqHighDb = 0.0f;
        bool eqActive = false;
        Biquad eq[3];
        float reverbSend = 0.0f;
        float delaySend = 0.0f;
        bool compEnabled = false;
        float compThresholdDb = -18.0f;
        float compRatio = 4.0f;
        float compAttackMs = 10.0f;
        float compReleaseMs = 140.0f;
        float compKneeDb = 0.0f;
        float compMakeupDb = 0.0f;
        StudioCompressor comp;
        std::vector<std::pair<int64_t, float>> automation;
        std::vector<std::pair<int64_t, float>> panAuto;
        std::vector<std::pair<int64_t, float>> revAuto;
        std::vector<std::pair<int64_t, float>> dlyAuto;
    };
    struct Clip {
        int trackIndex = 0;
        int64_t startFrame = 0;
        int64_t endFrame = 0;
        // Frames into the source file where this (possibly trimmed) clip
        // starts. Non-destructive: trimming only changes the descriptor.
        int64_t sourceOffsetFrames = 0;
        // Linear fade envelopes at the clip edges, in timeline frames.
        int64_t fadeInFrames = 0;
        int64_t fadeOutFrames = 0;
        // Smooth (S-curve) fade envelope instead of linear.
        bool smoothFade = false;
        // Clip-level DSP: gain (linear, from dB), tape-style speed, an
        // independent pitch ratio (2^(semitones/12), 1 = no shift), and a
        // pitch-preserved time stretch (length multiplier, 1 = off).
        float gain = 1.0f;
        double speed = 1.0;
        double pitch = 1.0;
        double timeStretch = 1.0;
        bool muted = false;
        std::unique_ptr<WavReader> reader;
    };
    // Beat sequencer (step grid rendered natively on the master bus).
    struct Beat {
        bool enabled = false;
        int kit = 0;
        int steps = 16;
        double swing = 0.0;
        float gain = 0.8f;
        // Beat bus strip: pan, 3-band EQ and shared reverb/delay sends.
        float pan = 0.0f;
        float eqLowDb = 0.0f;
        float eqMidDb = 0.0f;
        float eqHighDb = 0.0f;
        bool eqActive = false;
        Biquad eq[3];
        float reverbSend = 0.0f;
        float delaySend = 0.0f;
        int64_t stepFrames = 0;
        // Base tempo from BEAT token 1; tempo changes come from TEMPO lines.
        double bpm = 120.0;
        // [pattern 0 = A, 1 = B][sound][step] velocities; 0 = off.
        int stepsPerBar = 16;
        float velocity[2][drums::kSoundCount][64]{};
        // Chain of pattern slots (A=0, B=1), looping; 1..8 entries.
        int chainLength = 1;
        int chain[8] = {0, 0, 0, 0, 0, 0, 0, 0};
        // Per-drum mix: user level (0..1.5) and mute, independent of kits.
        float soundGain[drums::kSoundCount] = {1.0f, 1.0f, 1.0f, 1.0f,
                                               1.0f, 1.0f, 1.0f, 1.0f};
        bool soundMuted[drums::kSoundCount] = {};
        // Per-drum pan (-1..1) and post-fader FX sends (0..1), DRUM tokens 5..7.
        float soundPan[drums::kSoundCount] = {0.0f, 0.0f, 0.06f, 0.22f,
                                              0.22f, -0.18f, 0.18f, -0.12f};
        float soundReverb[drums::kSoundCount] = {};
        float soundDelay[drums::kSoundCount] = {};
        // Sidechain-style pump: tracks duck on every kick (0 = off .. 1 = full mute).
        float duckDepth = 0.0f;
        // Ducking recovery time in frames (40..400 ms).
        int64_t duckReleaseFrames = 0;
        // Submix bus index (1-based, 0 = straight to Master), BEAT token 17.
        int bus = 0;
        // Per-drum output override: -1 = follow the Beat strip/bus, 0 = Master
        // direct (bypasses Beat strip), 1..4 = that bus direct. DRUM token 8.
        int soundBus[drums::kSoundCount] = {-1, -1, -1, -1, -1, -1, -1, -1};
        // Cached mono hits for the active kit, rendered on the control thread.
        std::vector<float> hit[drums::kSoundCount];
    };
    // Built-in piano-roll melody synth; notes loop on the 16th-step grid.
    struct MelodyNote {
        int step = 0;
        int length = 2;
        int pitch = 48;
        float velocity = 0.8f;
        double nudge = 0.0;
    };
    struct Melody {
        bool enabled = false;
        int synth = 0;
        int bars = 1;
        float gain = 0.7f;
        int stepsPerBar = 16;
        int steps = 0;
        // Delays odd 16th-step note starts by this fraction of a step (0..0.5).
        double swing = 0.0;
        std::vector<MelodyNote> notes;
    };
    Beat beat;
    Melody melody;
    TrackMix tracks[kMaxTracks];
    BusMix buses[kMaxBuses];
    int busCount = 0;
    // Optional per-track frozen mixdowns (FREEZE line): played instead of the
    // track's clips and live chain (EQ, compressor, fader, sends).
    std::unique_ptr<WavReader> frozen[kMaxTracks];
    int trackCount = 0;
    std::vector<Clip> clips;
    int64_t endFrame = 0;
    float masterGain = 1.0f;
    // Mastering trim (MASTER line token 4, dB): applied with master gain before
    // the limiter, independent of the master fader automation lane.
    float masterTrim = 1.0f;
    // Master fader automation (MASTER_AUTO lines): sorted (frame, gain) points.
    std::vector<std::pair<int64_t, float>> masterAuto;
    bool limiterEnabled = true;
    // Master limiter ceiling/release (MASTER tokens 8..9). Defaults match the
    // historical fixed -0.5 dBFS ceiling and ~70 ms release.
    float limiterCeiling = 0.945f;
    float limiterReleaseCoef = 0.9997f;
    float limiterLookaheadMs = 2.0f;
    bool limiterTruePeak = true;
    // Master bus 3-band EQ (MASTER tokens 5..7, dB); applied after fader/trim, before limiter.
    float masterEqLowDb = 0.0f;
    float masterEqMidDb = 0.0f;
    float masterEqHighDb = 0.0f;
    bool masterEqActive = false;
    Biquad masterEq[3];
    // Tempo map: BPM changes at bar boundaries. Each segment starts at an
    // absolute 16th-step position (startStep) and its matching timeline frame.
    struct TempoSeg {
        int bar = 0;
        int64_t startFrame = 0;
        double bpm = 120.0;
        double startStep = 0.0;
    };
    std::vector<TempoSeg> tempoSegs;
    std::vector<std::pair<int, double>> tempoMarks;
    double stepToFrame(double step) const noexcept {
        if (tempoSegs.empty()) return 0.0;
        const TempoSeg* seg = &tempoSegs[0];
        for (const TempoSeg& cand : tempoSegs) {
            if (cand.startStep <= step + 1e-9) seg = &cand;
            else break;
        }
        const double bpm = seg->bpm > 1.0 ? seg->bpm : 120.0;
        return static_cast<double>(seg->startFrame) +
               (step - seg->startStep) * 720000.0 / bpm;
    }
    double frameToStep(double frame) const noexcept {
        if (frame <= 0.0 || tempoSegs.empty()) return 0.0;
        const TempoSeg* seg = &tempoSegs[0];
        for (const TempoSeg& cand : tempoSegs) {
            if (static_cast<double>(cand.startFrame) <= frame + 1e-9) seg = &cand;
            else break;
        }
        const double bpm = seg->bpm > 1.0 ? seg->bpm : 120.0;
        return seg->startStep +
               (frame - static_cast<double>(seg->startFrame)) * bpm / 720000.0;
    }
};


namespace {
void configureTrackEq(Timeline::TrackMix& mix) {
    configureBiquad(mix.eq[0], FilterKind::LowShelf, kEqLowHz, 0.7f, mix.eqLowDb, kTimelineRate);
    configureBiquad(mix.eq[1], FilterKind::Peak, kEqMidHz, 0.9f, mix.eqMidDb, kTimelineRate);
    configureBiquad(mix.eq[2], FilterKind::HighShelf, kEqHighHz, 0.7f, mix.eqHighDb, kTimelineRate);
    mix.eqActive = std::fabs(mix.eqLowDb) >= 0.05f || std::fabs(mix.eqMidDb) >= 0.05f ||
                   std::fabs(mix.eqHighDb) >= 0.05f;
}
void configureBusEq(Timeline::BusMix& bus) {
    configureBiquad(bus.eq[0], FilterKind::LowShelf, kEqLowHz, 0.7f, bus.eqLowDb, kTimelineRate);
    configureBiquad(bus.eq[1], FilterKind::Peak, kEqMidHz, 0.9f, bus.eqMidDb, kTimelineRate);
    configureBiquad(bus.eq[2], FilterKind::HighShelf, kEqHighHz, 0.7f, bus.eqHighDb, kTimelineRate);
    bus.eqActive = std::fabs(bus.eqLowDb) >= 0.05f || std::fabs(bus.eqMidDb) >= 0.05f ||
                   std::fabs(bus.eqHighDb) >= 0.05f;
}
void configureBeatEq(Timeline::Beat& beat) {
    configureBiquad(beat.eq[0], FilterKind::LowShelf, kEqLowHz, 0.7f, beat.eqLowDb, kTimelineRate);
    configureBiquad(beat.eq[1], FilterKind::Peak, kEqMidHz, 0.9f, beat.eqMidDb, kTimelineRate);
    configureBiquad(beat.eq[2], FilterKind::HighShelf, kEqHighHz, 0.7f, beat.eqHighDb, kTimelineRate);
    beat.eqActive = std::fabs(beat.eqLowDb) >= 0.05f || std::fabs(beat.eqMidDb) >= 0.05f ||
                    std::fabs(beat.eqHighDb) >= 0.05f;
}
void configureMasterEq(Timeline& timeline) {
    configureBiquad(timeline.masterEq[0], FilterKind::LowShelf, kEqLowHz, 0.7f,
                    timeline.masterEqLowDb, kTimelineRate);
    configureBiquad(timeline.masterEq[1], FilterKind::Peak, kEqMidHz, 0.9f,
                    timeline.masterEqMidDb, kTimelineRate);
    configureBiquad(timeline.masterEq[2], FilterKind::HighShelf, kEqHighHz, 0.7f,
                    timeline.masterEqHighDb, kTimelineRate);
    timeline.masterEqActive = std::fabs(timeline.masterEqLowDb) >= 0.05f ||
                              std::fabs(timeline.masterEqMidDb) >= 0.05f ||
                              std::fabs(timeline.masterEqHighDb) >= 0.05f;
}
} // namespace

namespace {
// Tempo-map metronome: clicks sit on musical denominator beats mapped through
// the timeline's tempo segments, with the same accent pattern as the fixed
// tempo click track (3+3 for 6/8, 9/8, 12/8).
void addMetronomeMapped(float* dst, int64_t startFrame, uint32_t frames,
                        const Timeline& timeline, int beatsPerBar, int denominator) noexcept {
    if (frames == 0) {
        return;
    }
    if (timeline.tempoSegs.empty() || beatsPerBar <= 0) {
        return;
    }
    if (denominator != 8) {
        denominator = 4;
    }
    constexpr double kPi = 3.14159265358979323846;
    const double sr = kTimelineRate;
    const double beatStep = denominator == 8 ? 2.0 : 4.0;
    const int accentEvery = (denominator == 8 && beatsPerBar % 3 == 0) ? 3 : beatsPerBar;
    const int64_t clickFrames = static_cast<int64_t>(std::llround(0.05 * sr));
    const int64_t blockEnd = startFrame + static_cast<int64_t>(frames);
    const double startStep = timeline.frameToStep(static_cast<double>(startFrame));
    int64_t beat = static_cast<int64_t>(std::floor(startStep / beatStep));
    if (beat < 0) {
        beat = 0;
    }
    for (;; ++beat) {
        const int64_t beatStart = static_cast<int64_t>(
            std::llround(timeline.stepToFrame(static_cast<double>(beat) * beatStep)));
        if (beatStart >= blockEnd) {
            break;
        }
        if (beatStart + clickFrames <= startFrame) {
            continue;
        }
        const bool accent = ((beat % accentEvery) + accentEvery) % accentEvery == 0;
        const double freq = accent ? 1500.0 : 1000.0;
        const double amp = accent ? 0.65 : 0.45;
        const int64_t from = std::max<int64_t>(beatStart, startFrame);
        const int64_t to = std::min<int64_t>(beatStart + clickFrames, blockEnd);
        for (int64_t fr = from; fr < to; ++fr) {
            const double t = static_cast<double>(fr - beatStart) / sr;
            const double attack = std::min(1.0, t / 0.001);
            const double env = attack * std::exp(-t / 0.012);
            const float click =
                static_cast<float>(std::sin(2.0 * kPi * freq * t) * env * amp);
            const size_t idx = static_cast<size_t>(fr - startFrame) * 2;
            dst[idx] += click;
            dst[idx + 1] += click;
        }
    }
}
} // namespace


namespace {
// Parses the tab-separated descriptor (TRACK / MASTER / CLIP lines) into a
// ready-to-render Timeline: files are opened and EQ coefficients computed here
// on the calling (control) thread so the render thread only does math.
std::unique_ptr<Timeline> buildTimeline(const std::string& descriptor) {
    std::unique_ptr<Timeline> timeline(new (std::nothrow) Timeline());
    if (!timeline) {
        return nullptr;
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
            mix.gain = std::clamp(std::strtof(tokens[1].c_str(), nullptr), 0.0f, 2.0f);
            mix.pan = std::clamp(std::strtof(tokens[2].c_str(), nullptr), -1.0f, 1.0f);
            mix.muted = std::strtol(tokens[3].c_str(), nullptr, 10) != 0;
            mix.solo = std::strtol(tokens[4].c_str(), nullptr, 10) != 0;
            if (tokens.size() >= 8) {
                mix.eqLowDb = std::clamp(std::strtof(tokens[5].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                mix.eqMidDb = std::clamp(std::strtof(tokens[6].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                mix.eqHighDb = std::clamp(std::strtof(tokens[7].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
            }
            if (tokens.size() >= 10) {
                // P1e format adds reverb / delay send levels after the EQ gains.
                mix.reverbSend = std::clamp(std::strtof(tokens[8].c_str(), nullptr), 0.0f, 1.0f);
                mix.delaySend = std::clamp(std::strtof(tokens[9].c_str(), nullptr), 0.0f, 1.0f);
            }
            if (tokens.size() >= 13) {
                // P1e insert format adds compressor enabled / threshold dB / ratio.
                mix.compEnabled = std::strtol(tokens[10].c_str(), nullptr, 10) != 0;
                mix.compThresholdDb = std::clamp(std::strtof(tokens[11].c_str(), nullptr), -60.0f, 0.0f);
                mix.compRatio = std::clamp(std::strtof(tokens[12].c_str(), nullptr), 1.0f, 20.0f);
            }
            if (tokens.size() >= 25) {
                // Compressor timing/tone: attack ms / release ms / knee dB / makeup dB.
                mix.compAttackMs = std::clamp(
                    std::strtof(tokens[21].c_str(), nullptr), 0.5f, 100.0f);
                mix.compReleaseMs = std::clamp(
                    std::strtof(tokens[22].c_str(), nullptr), 20.0f, 1000.0f);
                mix.compKneeDb = std::clamp(
                    std::strtof(tokens[23].c_str(), nullptr), 0.0f, 24.0f);
                mix.compMakeupDb = std::clamp(
                    std::strtof(tokens[24].c_str(), nullptr), 0.0f, 24.0f);
            }
            if (tokens.size() >= 14) {
                // Vocal chain format adds the de-esser amount after the compressor.
                mix.deEssAmount = std::clamp(std::strtof(tokens[13].c_str(), nullptr), 0.0f, 1.0f);
                mix.deEssActive = mix.deEssAmount > 0.0005f;
            }
            if (tokens.size() >= 15) {
                // Submix bus routing: token 15 is a 1-based bus index (0 = master).
                mix.bus = std::clamp(
                    static_cast<int>(std::strtol(tokens[14].c_str(), nullptr, 10)), 0, kMaxBuses);
            }
            if (tokens.size() >= 18) {
                // Noise gate: enabled / threshold dB / range dB after the bus index.
                mix.gateEnabled = std::strtol(tokens[15].c_str(), nullptr, 10) != 0;
                mix.gateThresholdDb = std::clamp(
                    std::strtof(tokens[16].c_str(), nullptr), -80.0f, 0.0f);
                mix.gateRangeDb = std::clamp(
                    std::strtof(tokens[17].c_str(), nullptr), -80.0f, 0.0f);
            }
            if (tokens.size() >= 21) {
                // Gate timing: attack ms / hold ms / release ms after range.
                mix.gateAttackMs = std::clamp(
                    std::strtof(tokens[18].c_str(), nullptr), 0.5f, 50.0f);
                mix.gateHoldMs = std::clamp(
                    std::strtof(tokens[19].c_str(), nullptr), 0.0f, 500.0f);
                mix.gateReleaseMs = std::clamp(
                    std::strtof(tokens[20].c_str(), nullptr), 20.0f, 1000.0f);
            }
            configureTrackEq(mix);
        } else if (tokens[0] == "BUS") {
            // BUS, gain, pan, muted, solo, eqLow, eqMid, eqHigh.
            if (tokens.size() >= 8 && timeline->busCount < kMaxBuses) {
                Timeline::BusMix& bus = timeline->buses[timeline->busCount++];
                bus.gain = std::clamp(std::strtof(tokens[1].c_str(), nullptr), 0.0f, 2.0f);
                bus.pan = std::clamp(std::strtof(tokens[2].c_str(), nullptr), -1.0f, 1.0f);
                bus.muted = std::strtol(tokens[3].c_str(), nullptr, 10) != 0;
                bus.solo = std::strtol(tokens[4].c_str(), nullptr, 10) != 0;
                bus.eqLowDb = std::clamp(std::strtof(tokens[5].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                bus.eqMidDb = std::clamp(std::strtof(tokens[6].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                bus.eqHighDb = std::clamp(std::strtof(tokens[7].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                if (tokens.size() >= 10) {
                    bus.reverbSend = std::clamp(
                        std::strtof(tokens[8].c_str(), nullptr), 0.0f, 1.0f);
                    bus.delaySend = std::clamp(
                        std::strtof(tokens[9].c_str(), nullptr), 0.0f, 1.0f);
                }
                if (tokens.size() >= 17) {
                    bus.compEnabled = std::strtol(tokens[10].c_str(), nullptr, 10) != 0;
                    bus.compThresholdDb = std::clamp(
                        std::strtof(tokens[11].c_str(), nullptr), -60.0f, 0.0f);
                    bus.compRatio = std::clamp(
                        std::strtof(tokens[12].c_str(), nullptr), 1.0f, 20.0f);
                    bus.compAttackMs = std::clamp(
                        std::strtof(tokens[13].c_str(), nullptr), 0.5f, 100.0f);
                    bus.compReleaseMs = std::clamp(
                        std::strtof(tokens[14].c_str(), nullptr), 20.0f, 1000.0f);
                    bus.compKneeDb = std::clamp(
                        std::strtof(tokens[15].c_str(), nullptr), 0.0f, 24.0f);
                    bus.compMakeupDb = std::clamp(
                        std::strtof(tokens[16].c_str(), nullptr), 0.0f, 24.0f);
                }
                configureBusEq(bus);
            }
        } else if (tokens[0] == "MASTER") {
            if (tokens.size() >= 2) {
                timeline->masterGain = std::clamp(std::strtof(tokens[1].c_str(), nullptr), 0.0f, 2.0f);
            }
            if (tokens.size() >= 3) {
                timeline->limiterEnabled = tokens[2] != "0";
            }
            if (tokens.size() >= 4) {
                const float trimDb = std::clamp(
                    std::strtof(tokens[3].c_str(), nullptr), -12.0f, 12.0f);
                timeline->masterTrim = std::pow(10.0f, trimDb / 20.0f);
            }
            if (tokens.size() >= 7) {
                timeline->masterEqLowDb = std::clamp(
                    std::strtof(tokens[4].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                timeline->masterEqMidDb = std::clamp(
                    std::strtof(tokens[5].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                timeline->masterEqHighDb = std::clamp(
                    std::strtof(tokens[6].c_str(), nullptr), -kEqMaxDb, kEqMaxDb);
                configureMasterEq(*timeline);
            }
            if (tokens.size() >= 9) {
                const float ceilingDb = std::clamp(
                    std::strtof(tokens[7].c_str(), nullptr), -6.0f, 0.0f);
                const float releaseMs = std::clamp(
                    std::strtof(tokens[8].c_str(), nullptr), 20.0f, 500.0f);
                timeline->limiterCeiling = std::pow(10.0f, ceilingDb / 20.0f);
                timeline->limiterReleaseCoef = std::exp(
                    -1.0f / (releaseMs * 0.001f * 48000.0f));
            }
            if (tokens.size() >= 11) {
                timeline->limiterLookaheadMs = std::clamp(
                    std::strtof(tokens[9].c_str(), nullptr), 0.0f, 10.0f);
                timeline->limiterTruePeak = tokens[10] != "0";
            }
        } else if (tokens[0] == "MASTER_AUTO") {
            // MASTER_AUTO, timeMs, gain: one master fader breakpoint.
            if (tokens.size() >= 3) {
                const double timeMs = std::strtod(tokens[1].c_str(), nullptr);
                const float gain = std::clamp(std::strtof(tokens[2].c_str(), nullptr), 0.0f, 2.0f);
                timeline->masterAuto.emplace_back(
                    static_cast<int64_t>(std::llround(timeMs * 0.001 * kTimelineRate)), gain);
            }
        } else if (tokens[0] == "TEMPO") {
            // TEMPO, bar (1-based), bpm: tempo change from that bar onward.
            if (tokens.size() >= 3) {
                const int bar = std::clamp(
                    static_cast<int>(std::strtol(tokens[1].c_str(), nullptr, 10)), 1, 9999);
                const double bpm = std::clamp(
                    std::strtod(tokens[2].c_str(), nullptr), 40.0, 240.0);
                timeline->tempoMarks.emplace_back(bar, bpm);
            }
        } else if (tokens[0] == "BUS_AUTO") {
            // BUS_AUTO, busIndex, timeMs, gain: one bus fader breakpoint.
            if (tokens.size() >= 4 && timeline->busCount > 0) {
                const long busIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
                if (busIndex >= 0 && busIndex < timeline->busCount) {
                    const double timeMs = std::strtod(tokens[2].c_str(), nullptr);
                    const float gain = std::clamp(
                        std::strtof(tokens[3].c_str(), nullptr), 0.0f, 1.5f);
                    timeline->buses[busIndex].automation.emplace_back(
                        static_cast<int64_t>(std::llround(timeMs * 0.001 * kTimelineRate)),
                        gain);
                }
            }
        } else if (tokens[0] == "BUS_PAN" || tokens[0] == "BUS_REV" || tokens[0] == "BUS_DLY") {
            // BUS_PAN/BUS_REV/BUS_DLY, busIndex, timeMs, value: bus lane breakpoint.
            if (tokens.size() >= 4 && timeline->busCount > 0) {
                const long busIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
                if (busIndex >= 0 && busIndex < timeline->busCount) {
                    const double timeMs = std::strtod(tokens[2].c_str(), nullptr);
                    const int64_t frame = static_cast<int64_t>(
                        std::llround(timeMs * 0.001 * kTimelineRate));
                    if (tokens[0] == "BUS_PAN") {
                        const float v = std::clamp(
                            std::strtof(tokens[3].c_str(), nullptr), -1.0f, 1.0f);
                        timeline->buses[busIndex].panAuto.emplace_back(frame, v);
                    } else {
                        const float v = std::clamp(
                            std::strtof(tokens[3].c_str(), nullptr), 0.0f, 1.0f);
                        if (tokens[0] == "BUS_REV") {
                            timeline->buses[busIndex].revAuto.emplace_back(frame, v);
                        } else {
                            timeline->buses[busIndex].dlyAuto.emplace_back(frame, v);
                        }
                    }
                }
            }
        } else if (tokens[0] == "AUTO") {
            // AUTO, trackIndex, timeMs, gain: one volume-automation breakpoint.
            if (tokens.size() < 4 || timeline->trackCount == 0) {
                continue;
            }
            const long trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
            if (trackIndex < 0 || trackIndex >= timeline->trackCount) {
                continue;
            }
            const double timeMs = std::strtod(tokens[2].c_str(), nullptr);
            const float gain =
                std::clamp(std::strtof(tokens[3].c_str(), nullptr), 0.0f, 1.5f);
            timeline->tracks[trackIndex].automation.emplace_back(
                static_cast<int64_t>(std::llround(timeMs * 0.001 * kTimelineRate)), gain);
        } else if (tokens[0] == "PAN" || tokens[0] == "REV" || tokens[0] == "DLY") {
            // PAN|REV|DLY, trackIndex, timeMs, value: one lane breakpoint.
            if (tokens.size() < 4 || timeline->trackCount == 0) {
                continue;
            }
            const long trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
            if (trackIndex < 0 || trackIndex >= timeline->trackCount) {
                continue;
            }
            const double timeMs = std::strtod(tokens[2].c_str(), nullptr);
            const int64_t frame =
                static_cast<int64_t>(std::llround(timeMs * 0.001 * kTimelineRate));
            const float raw = std::strtof(tokens[3].c_str(), nullptr);
            Timeline::TrackMix& mix = timeline->tracks[trackIndex];
            if (tokens[0] == "PAN") {
                mix.panAuto.emplace_back(frame, std::clamp(raw, -1.0f, 1.0f));
            } else if (tokens[0] == "REV") {
                mix.revAuto.emplace_back(frame, std::clamp(raw, 0.0f, 1.0f));
            } else {
                mix.dlyAuto.emplace_back(frame, std::clamp(raw, 0.0f, 1.0f));
            }
        } else if (tokens[0] == "FREEZE") {
            if (tokens.size() < 3 || timeline->trackCount == 0) {
                continue;
            }
            const long trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
            if (trackIndex < 0 || trackIndex >= timeline->trackCount) {
                continue;
            }
            auto reader = std::make_unique<WavReader>();
            if (!reader->open(tokens[2])) {
                __android_log_print(ANDROID_LOG_WARN, kTag,
                                    "skipping frozen track, unreadable file: %s",
                                    tokens[2].c_str());
                continue;
            }
            timeline->frozen[trackIndex] = std::move(reader);
        } else if (tokens[0] == "CLIP") {
            if (timeline->trackCount == 0) {
                continue;
            }
            long trackIndex = 0;
            double startMs = 0.0;
            double durationMs = 0.0;
            double sourceOffsetMs = 0.0;
            double fadeInMs = 0.0;
            double fadeOutMs = 0.0;
            double gainDb = 0.0;
            double speed = 1.0;
            double pitchSemitones = 0.0;
            double timeStretch = 1.0;
            bool muted = false;
            int fadeShape = 0;
            std::string path;
            if (tokens.size() >= 6) {
                // P4 format: CLIP, track, startMs, durationMs, sourceOffsetMs, path.
                trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
                startMs = std::strtod(tokens[2].c_str(), nullptr);
                durationMs = std::strtod(tokens[3].c_str(), nullptr);
                sourceOffsetMs = std::strtod(tokens[4].c_str(), nullptr);
                path = tokens[5];
                if (tokens.size() >= 8) {
                    // P1d format adds fade-in / fade-out milliseconds after the path.
                    fadeInMs = std::strtod(tokens[6].c_str(), nullptr);
                    fadeOutMs = std::strtod(tokens[7].c_str(), nullptr);
                }
                if (tokens.size() >= 9) {
                    // Clip DSP format adds gain in dB after the fades.
                    gainDb = std::clamp(std::strtod(tokens[8].c_str(), nullptr), -48.0, 24.0);
                }
                if (tokens.size() >= 10) {
                    // Followed by tape-style speed (0.5..2.0).
                    speed = std::clamp(std::strtod(tokens[9].c_str(), nullptr), 0.5, 2.0);
                }
                if (tokens.size() >= 11) {
                    // Independent pitch shift in semitones (-12..+12), does
                    // not change the clip's duration (that is [speed]).
                    pitchSemitones = std::clamp(std::strtod(tokens[10].c_str(), nullptr),
                                                -12.0, 12.0);
                }
                if (tokens.size() >= 12) {
                    // Pitch-preserved time stretch (0.5..2.0, length multiplier).
                    timeStretch = std::clamp(std::strtod(tokens[11].c_str(), nullptr),
                                             0.5, 2.0);
                }
                if (tokens.size() >= 13) {
                    // Optional clip mute flag; muted clips keep their slot.
                    muted = tokens[12] == "1" || tokens[12] == "true";
                }
                if (tokens.size() >= 14) {
                    // Optional fade curve: 0 linear, 1 smooth S-curve.
                    fadeShape = std::clamp(
                        static_cast<int>(std::strtol(tokens[13].c_str(), nullptr, 10)),
                        0, 1);
                }
            } else if (tokens.size() >= 4) {
                // Legacy format: CLIP, track, startMs, path (full file).
                trackIndex = std::strtol(tokens[1].c_str(), nullptr, 10);
                startMs = std::strtod(tokens[2].c_str(), nullptr);
                path = tokens[3];
            } else {
                continue;
            }
            if (trackIndex < 0 || trackIndex >= timeline->trackCount) {
                continue;
            }
            auto reader = std::make_unique<WavReader>();
            if (!reader->open(path)) {
                __android_log_print(ANDROID_LOG_WARN, kTag,
                                    "skipping unreadable clip: %s", path.c_str());
                continue;
            }
            const double outFrames = static_cast<double>(reader->frames()) * kTimelineRate /
                                     static_cast<double>(reader->sampleRate());
            const int64_t fileFrames = static_cast<int64_t>(std::llround(outFrames));
            int64_t offsetFrames = static_cast<int64_t>(
                std::llround(std::max(0.0, sourceOffsetMs) * kMsToTimelineFrames));
            if (offsetFrames > fileFrames) {
                offsetFrames = fileFrames;
            }
            const int64_t available = fileFrames - offsetFrames;
            // A source frame lasts 1/speed timeline frames, so the clip can
            // occupy at most available/speed timeline frames. Stretch makes
            // the same source span last timeStretch times longer.
            const int64_t maxClipFrames = static_cast<int64_t>(
                std::floor(static_cast<double>(available) * timeStretch / speed));
            int64_t clipFrames = durationMs > 0.0
                ? static_cast<int64_t>(std::llround(durationMs * kMsToTimelineFrames))
                : maxClipFrames;
            clipFrames = std::min(clipFrames, maxClipFrames);
            if (clipFrames <= 0) {
                continue;
            }
            int64_t fadeInFrames = static_cast<int64_t>(
                std::llround(std::max(0.0, fadeInMs) * kMsToTimelineFrames));
            int64_t fadeOutFrames = static_cast<int64_t>(
                std::llround(std::max(0.0, fadeOutMs) * kMsToTimelineFrames));
            fadeInFrames = std::clamp<int64_t>(fadeInFrames, 0, clipFrames);
            fadeOutFrames = std::clamp<int64_t>(fadeOutFrames, 0, clipFrames);
            if (fadeInFrames + fadeOutFrames > clipFrames) {
                const double scale = static_cast<double>(clipFrames) /
                                     static_cast<double>(fadeInFrames + fadeOutFrames);
                fadeInFrames = static_cast<int64_t>(std::llround(fadeInFrames * scale));
                fadeOutFrames = clipFrames - fadeInFrames;
            }
            Timeline::Clip clip;
            clip.trackIndex = static_cast<int>(trackIndex);
            clip.startFrame = static_cast<int64_t>(
                std::llround(std::max(0.0, startMs) * kMsToTimelineFrames));
            clip.endFrame = clip.startFrame + clipFrames;
            clip.sourceOffsetFrames = offsetFrames;
            clip.fadeInFrames = fadeInFrames;
            clip.fadeOutFrames = fadeOutFrames;
            clip.gain = static_cast<float>(std::pow(10.0, gainDb / 20.0));
            clip.speed = speed;
            clip.pitch = std::pow(2.0, pitchSemitones / 12.0);
            clip.timeStretch = timeStretch;
            clip.muted = muted;
            clip.smoothFade = fadeShape == 1;
            clip.reader = std::move(reader);
            if (clip.endFrame > timeline->endFrame) {
                timeline->endFrame = clip.endFrame;
            }
            timeline->clips.push_back(std::move(clip));
        } else if (tokens[0] == "BEAT") {
            // BEAT, bpm, kit, bars, swing (0..0.5 step), gain, enabled, chainLen
            if (tokens.size() < 7) {
                continue;
            }
            Timeline::Beat& beat = timeline->beat;
            const double bpm = std::clamp(std::strtod(tokens[1].c_str(), nullptr), 40.0, 240.0);
            beat.kit = std::clamp(static_cast<int>(std::strtol(tokens[2].c_str(), nullptr, 10)),
                                  0, drums::kKitCount - 1);
            const int bars = std::clamp(static_cast<int>(std::strtol(tokens[3].c_str(), nullptr, 10)),
                                        1, 2);
            beat.stepsPerBar = 16;
            if (tokens.size() >= 19) {
                const int num = static_cast<int>(std::strtol(tokens[17].c_str(), nullptr, 10));
                const int den = static_cast<int>(std::strtol(tokens[18].c_str(), nullptr, 10));
                if (den == 4 || den == 8) {
                    beat.stepsPerBar = std::clamp(num * (16 / den), 4, 32);
                }
            }
            beat.steps = bars * beat.stepsPerBar;
            beat.bpm = bpm;
            beat.swing = std::clamp(std::strtod(tokens[4].c_str(), nullptr), 0.0, 0.5);
            beat.gain = std::clamp(std::strtof(tokens[5].c_str(), nullptr), 0.0f, 1.5f);
            beat.enabled = std::strtol(tokens[6].c_str(), nullptr, 10) != 0;
            beat.chainLength = 1;
            for (int i = 0; i < 8; ++i) {
                beat.chain[i] = 0;
            }
            if (tokens.size() >= 8) {
                beat.chainLength = std::clamp(
                    static_cast<int>(std::strtol(tokens[7].c_str(), nullptr, 10)), 1, 8);
            }
            beat.duckDepth = 0.0f;
            beat.duckReleaseFrames = 0;
            if (tokens.size() >= 9) {
                beat.duckDepth =
                    std::clamp(std::strtof(tokens[8].c_str(), nullptr), 0.0f, 1.0f);
            }
            if (tokens.size() >= 10) {
                const int releaseMs = std::clamp(
                    static_cast<int>(std::strtol(tokens[9].c_str(), nullptr, 10)), 40, 400);
                beat.duckReleaseFrames = static_cast<int64_t>(
                    std::llround(static_cast<double>(releaseMs) * 0.001 *
                                 static_cast<double>(kTimelineRate)));
            }
            beat.pan = 0.0f;
            beat.eqLowDb = 0.0f;
            beat.eqMidDb = 0.0f;
            beat.eqHighDb = 0.0f;
            beat.reverbSend = 0.0f;
            beat.delaySend = 0.0f;
            beat.eqActive = false;
            beat.bus = 0;
            if (tokens.size() >= 17) {
                beat.bus = std::clamp(
                    static_cast<int>(std::strtol(tokens[16].c_str(), nullptr, 10)), 0,
                    kMaxBuses);
            }
            if (tokens.size() >= 16) {
                beat.pan = std::clamp(std::strtof(tokens[10].c_str(), nullptr), -1.0f, 1.0f);
                beat.eqLowDb = std::clamp(std::strtof(tokens[11].c_str(), nullptr),
                                          -kEqMaxDb, kEqMaxDb);
                beat.eqMidDb = std::clamp(std::strtof(tokens[12].c_str(), nullptr),
                                          -kEqMaxDb, kEqMaxDb);
                beat.eqHighDb = std::clamp(std::strtof(tokens[13].c_str(), nullptr),
                                           -kEqMaxDb, kEqMaxDb);
                beat.reverbSend = std::clamp(std::strtof(tokens[14].c_str(), nullptr),
                                             0.0f, 1.0f);
                beat.delaySend = std::clamp(std::strtof(tokens[15].c_str(), nullptr),
                                            0.0f, 1.0f);
                configureBeatEq(beat);
            }
            // A 16th note is 15/bpm seconds at 4/4 (60/bpm / 4).
            beat.stepFrames = static_cast<int64_t>(
                std::llround((15.0 / bpm) * static_cast<double>(kTimelineRate)));
            if (beat.stepFrames < 1) {
                beat.stepFrames = 1;
            }
            std::fill(&beat.velocity[0][0][0], &beat.velocity[0][0][0] +
                      2 * drums::kSoundCount * 64, 0.0f);
            for (int snd = 0; snd < drums::kSoundCount; ++snd) {
                beat.hit[snd].assign(drums::kMaxHitFrames, 0.0f);
                const int frames = drums::renderHit(beat.kit, snd, beat.hit[snd].data(),
                                                    drums::kMaxHitFrames);
                beat.hit[snd].resize(static_cast<size_t>(std::max(0, frames)));
            }
        } else if (tokens[0] == "MELODY") {
            // MELODY, enabled, synth (0 SUB / 1 PLUCK / 2 KEYS), bars (1..2),
            // gain (0..1.2), numerator, denominator, swing (0..0.5 step).
            if (tokens.size() < 7) {
                continue;
            }
            Timeline::Melody& mel = timeline->melody;
            mel.enabled = std::strtol(tokens[1].c_str(), nullptr, 10) != 0;
            mel.synth = std::clamp(
                static_cast<int>(std::strtol(tokens[2].c_str(), nullptr, 10)), 0, 2);
            mel.bars = std::clamp(
                static_cast<int>(std::strtol(tokens[3].c_str(), nullptr, 10)), 1, 2);
            mel.gain = std::clamp(std::strtof(tokens[4].c_str(), nullptr), 0.0f, 1.2f);
            int stepsPerBar = 16;
            const int num = static_cast<int>(std::strtol(tokens[5].c_str(), nullptr, 10));
            const int den = static_cast<int>(std::strtol(tokens[6].c_str(), nullptr, 10));
            if (den == 4 || den == 8) {
                stepsPerBar = std::clamp(num * (16 / den), 4, 32);
            }
            mel.swing = tokens.size() >= 8
                ? std::clamp(std::strtod(tokens[7].c_str(), nullptr), 0.0, 0.5)
                : 0.0;
            mel.stepsPerBar = stepsPerBar;
            mel.steps = mel.bars * stepsPerBar;
            mel.notes.clear();
        } else if (tokens[0] == "MNOTE") {
            // MNOTE, step, length (steps), pitch (MIDI), velocity (0..1),
            // optional nudge (-0.5..0.5 of a sixteenth step).
            if (tokens.size() < 5) {
                continue;
            }
            Timeline::Melody& mel = timeline->melody;
            if (mel.steps <= 0 || mel.notes.size() >= 64) {
                continue;
            }
            const int rawStep = static_cast<int>(std::strtol(tokens[1].c_str(), nullptr, 10));
            const int step = std::clamp(rawStep, 0, mel.steps - 1);
            const int maxLen = std::min(16, mel.steps - step);
            Timeline::MelodyNote note;
            note.step = step;
            note.length = std::clamp(
                static_cast<int>(std::strtol(tokens[2].c_str(), nullptr, 10)), 1, maxLen);
            note.pitch = std::clamp(
                static_cast<int>(std::strtol(tokens[3].c_str(), nullptr, 10)), 0, 127);
            note.velocity = std::clamp(std::strtof(tokens[4].c_str(), nullptr), 0.0f, 1.0f);
            if (tokens.size() >= 6) {
                note.nudge = std::clamp(std::strtod(tokens[5].c_str(), nullptr), -0.5, 0.5);
            }
            mel.notes.push_back(note);
        } else if (tokens[0] == "STEP") {
            // STEP, pattern (0 = A, 1 = B), sound, step, velocity (0 = off)
            if (tokens.size() < 5) {
                continue;
            }
            const int pat = static_cast<int>(std::strtol(tokens[1].c_str(), nullptr, 10));
            const int snd = static_cast<int>(std::strtol(tokens[2].c_str(), nullptr, 10));
            const int step = static_cast<int>(std::strtol(tokens[3].c_str(), nullptr, 10));
            if (pat < 0 || pat > 1 || snd < 0 || snd >= drums::kSoundCount ||
                step < 0 || step >= 64) {
                continue;
            }
            timeline->beat.velocity[pat][snd][step] =
                std::clamp(std::strtof(tokens[4].c_str(), nullptr), 0.0f, 1.0f);
        } else if (tokens[0] == "CHAIN") {
            // CHAIN, slot (0..7), pattern (0 = A, 1 = B)
            if (tokens.size() < 3) {
                continue;
            }
            const int slot = static_cast<int>(std::strtol(tokens[1].c_str(), nullptr, 10));
            if (slot < 0 || slot >= 8) {
                continue;
            }
            timeline->beat.chain[slot] =
                std::clamp(static_cast<int>(std::strtol(tokens[2].c_str(), nullptr, 10)), 0, 1);
            if (slot + 1 > timeline->beat.chainLength) {
                timeline->beat.chainLength = slot + 1;
            }
        } else if (tokens[0] == "DRUM") {
            // DRUM, sound, level (0..1.5), muted (0/1)
            if (tokens.size() < 4) {
                continue;
            }
            const int snd = static_cast<int>(std::strtol(tokens[1].c_str(), nullptr, 10));
            if (snd < 0 || snd >= drums::kSoundCount) {
                continue;
            }
            timeline->beat.soundGain[snd] =
                std::clamp(std::strtof(tokens[2].c_str(), nullptr), 0.0f, 1.5f);
            timeline->beat.soundMuted[snd] = std::strtol(tokens[3].c_str(), nullptr, 10) != 0;
            if (tokens.size() >= 7) {
                timeline->beat.soundPan[snd] =
                    std::clamp(std::strtof(tokens[4].c_str(), nullptr), -1.0f, 1.0f);
                timeline->beat.soundReverb[snd] =
                    std::clamp(std::strtof(tokens[5].c_str(), nullptr), 0.0f, 1.0f);
                timeline->beat.soundDelay[snd] =
                    std::clamp(std::strtof(tokens[6].c_str(), nullptr), 0.0f, 1.0f);
            }
            if (tokens.size() >= 8) {
                timeline->beat.soundBus[snd] = std::clamp(
                    static_cast<int>(std::strtol(tokens[7].c_str(), nullptr, 10)),
                    -1, kMaxBuses);
            }
        }
    }
    // Build the tempo map from TEMPO lines: bar 1 is the base BEAT tempo;
    // later bars start at bar * stepsPerBar absolute 16th steps.
    timeline->tempoSegs.clear();
    timeline->tempoSegs.push_back({0, 0, timeline->beat.bpm, 0.0});
    std::stable_sort(timeline->tempoMarks.begin(), timeline->tempoMarks.end(),
                     [](const std::pair<int, double>& a, const std::pair<int, double>& b) {
                         return a.first < b.first;
                     });
    for (const auto& mark : timeline->tempoMarks) {
        if (mark.first <= 1) {
            timeline->tempoSegs[0].bpm = mark.second;
            continue;
        }
        const double startStep = static_cast<double>(mark.first - 1) *
                                 static_cast<double>(std::max(1, timeline->beat.stepsPerBar));
        if (startStep <= timeline->tempoSegs.back().startStep + 1e-9) {
            timeline->tempoSegs.back().bpm = mark.second;
            continue;
        }
        const Timeline::TempoSeg& prev = timeline->tempoSegs.back();
        const double prevBpm = prev.bpm > 1.0 ? prev.bpm : 120.0;
        const int64_t startFrame = prev.startFrame + static_cast<int64_t>(std::llround(
            (startStep - prev.startStep) * 720000.0 / prevBpm));
        timeline->tempoSegs.push_back({mark.first - 1, startFrame, mark.second, startStep});
    }
    // Sort automation lanes by time and let a trailing automation point extend
    // the timeline, so a fader ride after the last clip still plays and exports.
    auto sortLane = [&](std::vector<std::pair<int64_t, float>>& lane) {
        if (lane.empty()) {
            return;
        }
        std::stable_sort(lane.begin(), lane.end(),
                         [](const std::pair<int64_t, float>& a,
                            const std::pair<int64_t, float>& b) { return a.first < b.first; });
        if (lane.back().first > timeline->endFrame) {
            timeline->endFrame = lane.back().first;
        }
    };
    sortLane(timeline->masterAuto);
    for (int b = 0; b < timeline->busCount && b < kMaxBuses; ++b) {
        sortLane(timeline->buses[b].automation);
        sortLane(timeline->buses[b].panAuto);
        sortLane(timeline->buses[b].revAuto);
        sortLane(timeline->buses[b].dlyAuto);
    }
    for (int t = 0; t < timeline->trackCount; ++t) {
        sortLane(timeline->tracks[t].automation);
        sortLane(timeline->tracks[t].panAuto);
        sortLane(timeline->tracks[t].revAuto);
        sortLane(timeline->tracks[t].dlyAuto);
    }
    // A beat-only project still needs a timeline: export four repeats of the
    // pattern when there are no clips; otherwise the beat loops under the song.
    if (timeline->beat.enabled && timeline->beat.stepFrames > 0 && timeline->beat.steps > 0) {
        const double patternSteps = static_cast<double>(timeline->beat.steps);
        const double cycleSteps = patternSteps * std::clamp(timeline->beat.chainLength, 1, 8);
        const bool empty = timeline->clips.empty();
        const int64_t patternFrames = static_cast<int64_t>(
            std::llround(timeline->stepToFrame(patternSteps)));
        const int64_t cycleFrames = static_cast<int64_t>(
            std::llround(timeline->stepToFrame(cycleSteps)));
        const int64_t fourPatternFrames = static_cast<int64_t>(
            std::llround(timeline->stepToFrame(patternSteps * 4.0)));
        const int64_t minEnd = std::max(empty ? fourPatternFrames : patternFrames, cycleFrames);
        if (timeline->endFrame < minEnd) {
            timeline->endFrame = minEnd;
        }
    }
    // A melody-only project behaves the same way: four loops when there are no
    // clips, one loop under a song. The Beat strip processes it either way.
    if (timeline->melody.enabled && timeline->melody.steps > 0 &&
        !timeline->melody.notes.empty()) {
        const double melSteps = static_cast<double>(timeline->melody.steps);
        const bool empty = timeline->clips.empty();
        const int64_t melPattern = static_cast<int64_t>(
            std::llround(timeline->stepToFrame(melSteps)));
        const int64_t melFour = static_cast<int64_t>(
            std::llround(timeline->stepToFrame(melSteps * 4.0)));
        const int64_t melMin = empty ? melFour : melPattern;
        if (timeline->endFrame < melMin) {
            timeline->endFrame = melMin;
        }
    }
    return timeline;
}
} // namespace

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
                              uintptr_t ptr, float value2, float value3) noexcept {
    if (!mRunning.load(std::memory_order_acquire)) {
        return false;
    }
    StudioCommand command;
    command.type = type;
    command.index = index;
    command.value = value;
    command.value2 = value2;
    command.value3 = value3;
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
    std::unique_ptr<Timeline> timeline = buildTimeline(descriptor);
    if (!timeline) {
        return false;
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

bool AudioEngine::setTrackEq(int index, float lowDb, float midDb, float highDb) {
    return pushCommand(CommandType::SetTrackEq, index,
                       std::clamp(lowDb, -kEqMaxDb, kEqMaxDb), 0,
                       std::clamp(midDb, -kEqMaxDb, kEqMaxDb),
                       std::clamp(highDb, -kEqMaxDb, kEqMaxDb));
}

bool AudioEngine::setMasterGain(float gain) {
    return pushCommand(CommandType::SetMasterGain, 0, gain);
}

bool AudioEngine::setDrumLevel(int sound, float level) {
    if (sound < 0 || sound >= drums::kSoundCount) {
        return false;
    }
    return pushCommand(CommandType::SetDrumLevel, sound, std::clamp(level, 0.0f, 1.5f));
}

bool AudioEngine::setDrumMuted(int sound, bool muted) {
    if (sound < 0 || sound >= drums::kSoundCount) {
        return false;
    }
    return pushCommand(CommandType::SetDrumMuted, sound, muted ? 1.0f : 0.0f);
}

bool AudioEngine::setDrumMix(int sound, float pan, float reverb, float delay) {
    if (sound < 0 || sound >= drums::kSoundCount) {
        return false;
    }
    return pushCommand(CommandType::SetDrumMix, sound, std::clamp(pan, -1.0f, 1.0f), 0,
                       std::clamp(reverb, 0.0f, 1.0f), std::clamp(delay, 0.0f, 1.0f));
}

bool AudioEngine::setMasterEq(float lowDb, float midDb, float highDb) {
    return pushCommand(CommandType::SetMasterEq, 0,
                       std::clamp(lowDb, -kEqMaxDb, kEqMaxDb), 0,
                       std::clamp(midDb, -kEqMaxDb, kEqMaxDb),
                       std::clamp(highDb, -kEqMaxDb, kEqMaxDb));
}

bool AudioEngine::setMasterTrimDb(float trimDb) {
    const float clamped = std::clamp(trimDb, -12.0f, 12.0f);
    return pushCommand(CommandType::SetMasterTrim, 0, std::pow(10.0f, clamped / 20.0f));
}

bool AudioEngine::setBeatGain(float gain) {
    return pushCommand(CommandType::SetBeatGain, 0, std::clamp(gain, 0.0f, 1.5f));
}

bool AudioEngine::setBeatPan(float pan) {
    return pushCommand(CommandType::SetBeatPan, 0, std::clamp(pan, -1.0f, 1.0f));
}

bool AudioEngine::setBeatEq(float lowDb, float midDb, float highDb) {
    return pushCommand(CommandType::SetBeatEq, 0,
                       std::clamp(lowDb, -kEqMaxDb, kEqMaxDb), 0,
                       std::clamp(midDb, -kEqMaxDb, kEqMaxDb),
                       std::clamp(highDb, -kEqMaxDb, kEqMaxDb));
}

bool AudioEngine::setBeatSends(float reverb, float delay) {
    return pushCommand(CommandType::SetBeatSends, 0, std::clamp(reverb, 0.0f, 1.0f), 0,
                       std::clamp(delay, 0.0f, 1.0f));
}

bool AudioEngine::setTrackSends(int index, float reverb, float delay) {
    return pushCommand(CommandType::SetTrackSends, index, std::clamp(reverb, 0.0f, 1.0f), 0,
                       std::clamp(delay, 0.0f, 1.0f));
}

bool AudioEngine::setTrackComp(int index, bool enabled, float thresholdDb, float ratio) {
    return pushCommand(CommandType::SetTrackComp, index,
                       std::clamp(thresholdDb, -60.0f, 0.0f), 0,
                       std::clamp(ratio, 1.0f, 20.0f), enabled ? 1.0f : 0.0f);
}

bool AudioEngine::setTrackGateEnabled(int index, bool enabled) {
    if (index < 0 || index >= kMaxTracks) {
        return false;
    }
    return pushCommand(CommandType::SetTrackGateEnabled, index, enabled ? 1.0f : 0.0f);
}

bool AudioEngine::setTrackGate(int index, float thresholdDb, float rangeDb) {
    if (index < 0 || index >= kMaxTracks) {
        return false;
    }
    const float threshold = std::clamp(thresholdDb, -80.0f, 0.0f);
    const float range = std::clamp(rangeDb, -80.0f, 0.0f);
    return pushCommand(CommandType::SetTrackGate, index, threshold, 0, range);
}

bool AudioEngine::setTrackGateTiming(int index, float attackMs, float holdMs,
                                     float releaseMs) {
    if (index < 0 || index >= kMaxTracks) {
        return false;
    }
    return pushCommand(CommandType::SetTrackGateTiming, index,
                       std::clamp(attackMs, 0.5f, 50.0f), 0,
                       std::clamp(holdMs, 0.0f, 500.0f),
                       std::clamp(releaseMs, 20.0f, 1000.0f));
}

bool AudioEngine::setTrackCompTiming(int index, float attackMs, float releaseMs,
                                     float kneeDb) {
    if (index < 0 || index >= kMaxTracks) {
        return false;
    }
    return pushCommand(CommandType::SetTrackCompTiming, index,
                       std::clamp(attackMs, 0.5f, 100.0f), 0,
                       std::clamp(releaseMs, 20.0f, 1000.0f),
                       std::clamp(kneeDb, 0.0f, 24.0f));
}

bool AudioEngine::setTrackCompMakeup(int index, float makeupDb) {
    if (index < 0 || index >= kMaxTracks) {
        return false;
    }
    return pushCommand(CommandType::SetTrackCompMakeup, index,
                       std::clamp(makeupDb, 0.0f, 24.0f));
}

bool AudioEngine::setTrackDeEss(int index, float amount) {
    return pushCommand(CommandType::SetTrackDeEss, index,
                       std::clamp(amount, 0.0f, 1.0f));
}

bool AudioEngine::setLimiterEnabled(bool enabled) {
    return pushCommand(CommandType::SetLimiter, enabled ? 1 : 0);
}

bool AudioEngine::setLimiterSettings(float ceilingDb, float releaseMs,
                                     float lookaheadMs, bool truePeak) {
    const float ceiling = std::clamp(ceilingDb, -6.0f, 0.0f);
    const float release = std::clamp(releaseMs, 20.0f, 500.0f);
    const float lookahead = std::clamp(lookaheadMs, 0.0f, 10.0f);
    return pushCommand(CommandType::SetLimiterSettings, truePeak ? 1 : 0, ceiling, 0,
                       release, lookahead);
}

bool AudioEngine::setBusGain(int index, float gain) {
    return pushCommand(CommandType::SetBusGain, index, gain);
}

bool AudioEngine::setBusPan(int index, float pan) {
    return pushCommand(CommandType::SetBusPan, index, pan);
}

bool AudioEngine::setBusMuted(int index, bool muted) {
    return pushCommand(CommandType::SetBusMuted, index, muted ? 1.0f : 0.0f);
}

bool AudioEngine::setBusSolo(int index, bool solo) {
    return pushCommand(CommandType::SetBusSolo, index, solo ? 1.0f : 0.0f);
}

bool AudioEngine::setBusComp(int index, bool enabled, float thresholdDb, float ratio) {
    return pushCommand(CommandType::SetBusComp, index, enabled ? 1.0f : 0.0f, 0,
                       std::clamp(thresholdDb, -60.0f, 0.0f),
                       std::clamp(ratio, 1.0f, 20.0f));
}

bool AudioEngine::setBusCompTiming(int index, float attackMs, float releaseMs,
                                   float kneeDb) {
    return pushCommand(CommandType::SetBusCompTiming, index,
                       std::clamp(attackMs, 0.5f, 100.0f), 0,
                       std::clamp(releaseMs, 20.0f, 1000.0f),
                       std::clamp(kneeDb, 0.0f, 24.0f));
}

bool AudioEngine::setBusCompMakeup(int index, float makeupDb) {
    return pushCommand(CommandType::SetBusCompMakeup, index,
                       std::clamp(makeupDb, 0.0f, 24.0f));
}

bool AudioEngine::setBusSends(int index, float reverbSend, float delaySend) {
    return pushCommand(CommandType::SetBusSends, index,
                       std::clamp(reverbSend, 0.0f, 1.0f), 0,
                       std::clamp(delaySend, 0.0f, 1.0f));
}

bool AudioEngine::setBusEq(int index, float lowDb, float midDb, float highDb) {
    return pushCommand(CommandType::SetBusEq, index,
                       std::clamp(lowDb, -kEqMaxDb, kEqMaxDb), 0,
                       std::clamp(midDb, -kEqMaxDb, kEqMaxDb),
                       std::clamp(highDb, -kEqMaxDb, kEqMaxDb));
}

bool AudioEngine::previewHit(int sound, float velocity) {
    if (!mRunning.load(std::memory_order_acquire)) {
        return false;
    }
    return pushCommand(CommandType::PreviewHit,
                       std::clamp(sound, 0, drums::kSoundCount - 1),
                       std::clamp(velocity, 0.0f, 1.0f));
}

bool AudioEngine::previewMelody(int pitch, float velocity, int synth) {
    if (!mRunning.load(std::memory_order_acquire)) {
        return false;
    }
    return pushCommand(CommandType::PreviewMelody, std::clamp(pitch, 0, 127),
                       std::clamp(velocity, 0.0f, 1.0f),
                       static_cast<float>(std::clamp(synth, 0, studio::melody::kSynthCount - 1)));
}

float AudioEngine::cpuLoad() const noexcept {
    return mCpuLoad.load(std::memory_order_relaxed);
}

float AudioEngine::masterGainReductionDb() const noexcept {
    return mMasterGrDb.load(std::memory_order_relaxed);
}

bool AudioEngine::setMetronome(bool enabled, int bpm, int beatsPerBar, int denominator) {
    const int clampedBpm = std::clamp(bpm, 40, 240);
    const int beats = beatsPerBar > 0 ? beatsPerBar : 4;
    const int den = denominator == 8 ? 8 : 4;
    return pushCommand(CommandType::SetMetronome, enabled ? 1 : 0,
                       static_cast<float>(clampedBpm), 0, static_cast<float>(beats),
                       static_cast<float>(den));
}

float AudioEngine::trackPeak(int index) const noexcept {
    if (index < 0 || index >= kMaxTracks) {
        return 0.0f;
    }
    return mTrackPeak[index].load(std::memory_order_relaxed);
}

float AudioEngine::beatPeak() const noexcept {
    return mBeatPeak.load(std::memory_order_relaxed);
}

float AudioEngine::busPeak(int index) const noexcept {
    if (index < 0 || index >= kMaxBuses) {
        return 0.0f;
    }
    return mBusPeak[index].load(std::memory_order_relaxed);
}

float AudioEngine::masterPeak() const noexcept {
    return mMasterPeak.load(std::memory_order_relaxed);
}

size_t AudioEngine::readMasterScope(float* outStereo, size_t maxFrames) const noexcept {
    if (outStereo == nullptr || maxFrames == 0) {
        return 0;
    }
    const uint64_t written = mScopeWritten.load(std::memory_order_acquire);
    const size_t available = static_cast<size_t>(std::min<uint64_t>(written, kScopeFrames));
    const size_t count = std::min(available, maxFrames);
    const uint64_t start = written - count;
    for (size_t i = 0; i < count; ++i) {
        const size_t src = static_cast<size_t>((start + i) % kScopeFrames) * 2;
        outStereo[i * 2] = mScope[src];
        outStereo[i * 2 + 1] = mScope[src + 1];
    }
    return count;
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

void AudioEngine::mixBlock(float* dst, float* trackScratch, float* clipScratch,
                           float* reverbIn, float* delayIn, float* busScratch,
                           MixState* fx, Timeline* timeline,
                           int64_t blockStartFrame, uint32_t frames, bool writeMeters) {
    if (!timeline || frames == 0) {
        return;
    }
    const size_t samples = static_cast<size_t>(frames) * 2;
    constexpr float kMeterDecay = 0.88f;
    std::fill_n(reverbIn, samples, 0.0f);
    std::fill_n(delayIn, samples, 0.0f);
    std::fill_n(busScratch, static_cast<size_t>(kMaxBuses) * samples, 0.0f);
    if (writeMeters) {
        for (int t = 0; t < kMaxTracks; ++t) {
            const float prev = mTrackPeak[t].load(std::memory_order_relaxed);
            mTrackPeak[t].store(prev * kMeterDecay, std::memory_order_relaxed);
        }
        const float prevBeat = mBeatPeak.load(std::memory_order_relaxed);
        mBeatPeak.store(prevBeat * kMeterDecay, std::memory_order_relaxed);
        for (int b = 0; b < kMaxBuses; ++b) {
            const float prev = mBusPeak[b].load(std::memory_order_relaxed);
            mBusPeak[b].store(prev * kMeterDecay, std::memory_order_relaxed);
        }
        const float prevMaster = mMasterPeak.load(std::memory_order_relaxed);
        mMasterPeak.store(prevMaster * kMeterDecay, std::memory_order_relaxed);
    }
    bool anySolo = false;
    for (int i = 0; i < timeline->trackCount; ++i) {
        anySolo = anySolo || timeline->tracks[i].solo;
    }
    bool anyBusSolo = false;
    for (int b = 0; b < timeline->busCount && b < kMaxBuses; ++b) {
        anyBusSolo = anyBusSolo || timeline->buses[b].solo;
    }
    float gainL[kMaxTracks]{};
    float gainR[kMaxTracks]{};
    bool audibleTrack[kMaxTracks]{};
    int trackBus[kMaxTracks];
    for (int i = 0; i < kMaxTracks; ++i) {
        trackBus[i] = -1;
    }
    constexpr float kCentreGain = 1.41421356f; // sqrt(2): constant power, unity at centre
    constexpr float kQuarterPi = 0.78539816f;
    for (int i = 0; i < timeline->trackCount; ++i) {
        const Timeline::TrackMix& mix = timeline->tracks[i];
        const int busIdx = (mix.bus >= 1 && mix.bus <= timeline->busCount && mix.bus <= kMaxBuses)
            ? mix.bus - 1
            : -1;
        trackBus[i] = busIdx;
        bool audible = !mix.muted;
        if (busIdx >= 0) {
            const Timeline::BusMix& bus = timeline->buses[busIdx];
            if (bus.muted) {
                audible = false;
            }
            // Bus solo isolates its tracks from other buses; a soloed track
            // stays audible even while another bus is soloed.
            if (anyBusSolo && !bus.solo && !mix.solo) {
                audible = false;
            }
            if (anySolo && !mix.solo && !bus.solo) {
                audible = false;
            }
        } else if (anySolo && !mix.solo) {
            audible = false;
        }
        audibleTrack[i] = audible;
        if (!audible) {
            continue;
        }
        const float angle = (mix.pan + 1.0f) * kQuarterPi;
        gainL[i] = mix.gain * std::cos(angle) * kCentreGain;
        gainR[i] = mix.gain * std::sin(angle) * kCentreGain;
    }

    const int64_t blockEndFrame = blockStartFrame + static_cast<int64_t>(frames);
    for (int t = 0; t < timeline->trackCount; ++t) {
        if (timeline->frozen[t]) {
            if (!audibleTrack[t] || t >= kMeterTracks) {
                continue;
            }
            // Frozen track: its mixdown already carries gain, pan, EQ,
            // compressor and FX returns, so it goes straight to the master
            // bus at unity, gated only by mute/solo.
            std::fill_n(trackScratch, samples, 0.0f);
            timeline->frozen[t]->mixInto(blockStartFrame, frames, trackScratch, 0, 1.0f, 1.0f);
            const auto& frozenAuto = timeline->tracks[t].automation;
            if (!frozenAuto.empty()) {
                const float a0 = automationGainAt(frozenAuto, blockStartFrame);
                const float a1 = automationGainAt(frozenAuto, blockEndFrame);
                const float invFrames = 1.0f / static_cast<float>(frames);
                for (uint32_t k = 0; k < frames; ++k) {
                    const float ag = a0 + (a1 - a0) * (static_cast<float>(k) * invFrames);
                    const size_t i = static_cast<size_t>(k) * 2;
                    trackScratch[i] *= ag;
                    trackScratch[i + 1] *= ag;
                }
            }
            float* busOut = trackBus[t] >= 0
                ? busScratch + static_cast<size_t>(trackBus[t]) * samples
                : dst;
            float frozenPeak = 0.0f;
            for (size_t i = 0; i < samples; ++i) {
                const float v = trackScratch[i];
                busOut[i] += v;
                frozenPeak = std::max(frozenPeak, std::fabs(v));
            }
            if (writeMeters) {
                const float prev = mTrackPeak[t].load(std::memory_order_relaxed);
                mTrackPeak[t].store(std::max(prev, frozenPeak), std::memory_order_relaxed);
            }
            continue;
        }
        if (gainL[t] == 0.0f && gainR[t] == 0.0f) {
            continue;
        }
        std::fill_n(trackScratch, samples, 0.0f);
        bool hasAudio = false;
        for (const Timeline::Clip& clip : timeline->clips) {
            if (clip.trackIndex != t || clip.muted) {
                continue;
            }
            if (clip.endFrame <= blockStartFrame || clip.startFrame >= blockEndFrame) {
                continue;
            }
            // Intersect [blockStart, blockEnd) with [clip.startFrame, clip.endFrame)
            // so trimmed clips end exactly where the arrangement says.
            const int64_t overlapStart = std::max(blockStartFrame, clip.startFrame);
            const int64_t overlapEnd = std::min(blockEndFrame, clip.endFrame);
            if (overlapEnd <= overlapStart) {
                continue;
            }
            const size_t dstOffset = static_cast<size_t>(overlapStart - blockStartFrame);
            const uint32_t outFrames = static_cast<uint32_t>(overlapEnd - overlapStart);
            if (dstOffset >= frames || outFrames == 0) {
                continue;
            }
            const int64_t localFrame = overlapStart - clip.startFrame;
            const int64_t clipFrame = localFrame + clip.sourceOffsetFrames;
            const int64_t clipFrames = clip.endFrame - clip.startFrame;
            const bool stretched = std::fabs(clip.timeStretch - 1.0) > 1e-4;
            const bool pitched = std::fabs(clip.pitch - 1.0) > 1e-4;
            const bool plain = clip.fadeInFrames <= 0 && clip.fadeOutFrames <= 0 &&
                               clip.gain == 1.0f && clip.speed == 1.0 && !pitched && !stretched;
            if (plain) {
                clip.reader->mixInto(clipFrame, outFrames, trackScratch,
                                     static_cast<size_t>(dstOffset), 1.0f, 1.0f);
            } else {
                // Render the clip into its own scratch so per-sample fades and
                // clip gain only scale this clip, then sum into the track.
                const size_t clipSamples = static_cast<size_t>(outFrames) * 2;
                std::fill_n(clipScratch, clipSamples, 0.0f);
                if (pitched || stretched) {
                    // Time stretch: slow the read rate by the stretch while
                    // raising the grain pitch by the same factor, so duration
                    // scales with stretch and pitch only follows the semitones.
                    const double readRate = clip.speed / clip.timeStretch;
                    const double grainPitch = clip.pitch * clip.timeStretch;
                    clip.reader->mixIntoPitched(localFrame, outFrames, clipScratch, 0, 1.0f,
                                                1.0f, readRate, grainPitch,
                                                clip.sourceOffsetFrames);
                } else {
                    clip.reader->mixInto(clipFrame, outFrames, clipScratch, 0, 1.0f, 1.0f,
                                         clip.speed);
                }
                const int64_t localStart = overlapStart - clip.startFrame;
                const float invIn = clip.fadeInFrames > 0
                    ? 1.0f / static_cast<float>(clip.fadeInFrames) : 0.0f;
                const float invOut = clip.fadeOutFrames > 0
                    ? 1.0f / static_cast<float>(clip.fadeOutFrames) : 0.0f;
                for (uint32_t k = 0; k < outFrames; ++k) {
                    const int64_t local = localStart + static_cast<int64_t>(k);
                    float env = 1.0f;
                    if (clip.fadeInFrames > 0 && local < clip.fadeInFrames) {
                        float p = static_cast<float>(local) * invIn;
                        if (clip.smoothFade) p = p * p * (3.0f - 2.0f * p);
                        env *= p;
                    }
                    if (clip.fadeOutFrames > 0) {
                        const int64_t fromEnd = clipFrames - 1 - local;
                        if (fromEnd < clip.fadeOutFrames) {
                            float p = static_cast<float>(fromEnd) * invOut;
                            if (clip.smoothFade) p = p * p * (3.0f - 2.0f * p);
                            env *= p;
                        }
                    }
                    const float gain = env * clip.gain;
                    const size_t si = static_cast<size_t>(k) * 2;
                    const size_t di = (dstOffset + static_cast<size_t>(k)) * 2;
                    trackScratch[di] += clipScratch[si] * gain;
                    trackScratch[di + 1] += clipScratch[si + 1] * gain;
                }
            }
            hasAudio = true;
        }
        if (!hasAudio) {
            continue;
        }
        Timeline::TrackMix& mix = timeline->tracks[t];
        if (mix.gateEnabled) {
            mix.gate.process(trackScratch, frames, true, mix.gateThresholdDb, mix.gateRangeDb,
                             mix.gateAttackMs, mix.gateHoldMs, mix.gateReleaseMs);
        }
        if (mix.eqActive) {
            for (size_t i = 0; i < samples; i += 2) {
                trackScratch[i] = mix.eq[2].process(
                    mix.eq[1].process(mix.eq[0].process(trackScratch[i], 0), 0), 0);
                trackScratch[i + 1] = mix.eq[2].process(
                    mix.eq[1].process(mix.eq[0].process(trackScratch[i + 1], 1), 1), 1);
            }
        }
        if (mix.deEssActive) {
            mix.deEss.process(trackScratch, frames, mix.deEssAmount);
        }
        if (mix.compEnabled) {
            mix.comp.process(trackScratch, frames, true, mix.compThresholdDb, mix.compRatio,
                             mix.compAttackMs, mix.compReleaseMs, mix.compKneeDb,
                             mix.compMakeupDb);
        }
        const float gL = gainL[t];
        const float gR = gainR[t];
        const float rev = mix.reverbSend;
        const float dly = mix.delaySend;
        float* busOut = trackBus[t] >= 0
            ? busScratch + static_cast<size_t>(trackBus[t]) * samples
            : dst;
        const bool volAutoOn = !mix.automation.empty();
        const bool panAutoOn = !mix.panAuto.empty();
        const bool revAutoOn = !mix.revAuto.empty();
        const bool dlyAutoOn = !mix.dlyAuto.empty();
        float trackPeakValue = 0.0f;
        if (!volAutoOn && !panAutoOn && !revAutoOn && !dlyAutoOn) {
            for (size_t i = 0; i < samples; i += 2) {
                const float l = trackScratch[i] * gL;
                const float r = trackScratch[i + 1] * gR;
                busOut[i] += l;
                busOut[i + 1] += r;
                if (rev > 0.0f) {
                    reverbIn[i] += l * rev;
                    reverbIn[i + 1] += r * rev;
                }
                if (dly > 0.0f) {
                    delayIn[i] += l * dly;
                    delayIn[i + 1] += r * dly;
                }
                trackPeakValue =
                    std::max(trackPeakValue, std::max(std::fabs(l), std::fabs(r)));
            }
        } else {
            // Ride fader, pan and sends with their automation envelopes,
            // linearly ramped across the block between start and end values.
            const float a0 = automationGainAt(mix.automation, blockStartFrame);
            const float a1 = automationGainAt(mix.automation, blockEndFrame);
            const float p0 = panAutoOn
                ? std::clamp(automationGainAt(mix.panAuto, blockStartFrame), -1.0f, 1.0f)
                : mix.pan;
            const float p1 = panAutoOn
                ? std::clamp(automationGainAt(mix.panAuto, blockEndFrame), -1.0f, 1.0f)
                : mix.pan;
            const float r0 = revAutoOn
                ? std::clamp(automationGainAt(mix.revAuto, blockStartFrame), 0.0f, 1.0f)
                : rev;
            const float r1 = revAutoOn
                ? std::clamp(automationGainAt(mix.revAuto, blockEndFrame), 0.0f, 1.0f)
                : rev;
            const float d0 = dlyAutoOn
                ? std::clamp(automationGainAt(mix.dlyAuto, blockStartFrame), 0.0f, 1.0f)
                : dly;
            const float d1 = dlyAutoOn
                ? std::clamp(automationGainAt(mix.dlyAuto, blockEndFrame), 0.0f, 1.0f)
                : dly;
            const float invFrames = 1.0f / static_cast<float>(frames);
            for (uint32_t k = 0; k < frames; ++k) {
                const float u = static_cast<float>(k) * invFrames;
                const float ag = a0 + (a1 - a0) * u;
                const size_t i = static_cast<size_t>(k) * 2;
                float l;
                float r;
                if (panAutoOn) {
                    const float angle = ((p0 + (p1 - p0) * u) + 1.0f) * kQuarterPi;
                    const float pg = mix.gain * ag * kCentreGain;
                    l = trackScratch[i] * pg * std::cos(angle);
                    r = trackScratch[i + 1] * pg * std::sin(angle);
                } else {
                    l = trackScratch[i] * gL * ag;
                    r = trackScratch[i + 1] * gR * ag;
                }
                busOut[i] += l;
                busOut[i + 1] += r;
                const float rv = r0 + (r1 - r0) * u;
                const float dv = d0 + (d1 - d0) * u;
                if (rv > 0.0f) {
                    reverbIn[i] += l * rv;
                    reverbIn[i + 1] += r * rv;
                }
                if (dv > 0.0f) {
                    delayIn[i] += l * dv;
                    delayIn[i + 1] += r * dv;
                }
                trackPeakValue =
                    std::max(trackPeakValue, std::max(std::fabs(l), std::fabs(r)));
            }
        }
        if (writeMeters) {
            const float prev = mTrackPeak[t].load(std::memory_order_relaxed);
            mTrackPeak[t].store(std::max(prev, std::min(1.0f, trackPeakValue)),
                                std::memory_order_relaxed);
        }
    }

    // Beat strip: render the sequencer into its own buffer, apply the beat bus
    // EQ and pan, and feed post-fader sends into the shared FX buses before
    // those returns are rendered. The dry beat is added after the ducking pass
    // so the sidechain pump ducks tracks and returns but never the beat itself.
    float* beatBuf = clipScratch;
    // trackScratch is free once the track loop has finished; reuse it for
    // drums that route straight to Master (bypassing the Beat strip).
    float* beatDirectBuf = trackScratch;
    bool beatRendered = false;
    bool beatRouted = false;
    bool beatDirectActive = false;
    bool beatBusDeferred[kMaxBuses] = {};
    {
        Timeline::Beat& beat = timeline->beat;
        const double patternSteps = static_cast<double>(beat.steps);
        const int chainLen = std::clamp(beat.chainLength, 1, 8);
        const double cycleSteps = patternSteps * static_cast<double>(chainLen);
        Timeline::Melody& mel = timeline->melody;
        const bool beatDrumsActive = beat.enabled && beat.steps > 0 && patternSteps > 0.0;
        const bool melodyOn = mel.enabled && mel.steps > 0 && !mel.notes.empty();
        if (beatDrumsActive || melodyOn) {
            std::fill_n(beatBuf, samples, 0.0f);
            std::fill_n(beatDirectBuf, samples, 0.0f);
            int maxHit = 0;
            if (beatDrumsActive) {
                for (int snd = 0; snd < drums::kSoundCount; ++snd) {
                    maxHit = std::max(maxHit, static_cast<int>(beat.hit[snd].size()));
                }
            }
            if (maxHit > 0) {
                // The chain loops as A/B slots in musical 16th-step time; the
                // tempo map turns each step into an absolute timeline frame.
                const double startStep = timeline->frameToStep(
                    static_cast<double>(std::max<int64_t>(0, blockStartFrame - maxHit)));
                int64_t firstCycle = static_cast<int64_t>(std::floor(startStep / cycleSteps));
                if (firstCycle < 0) {
                    firstCycle = 0;
                }
                for (int64_t cycle = firstCycle; ; ++cycle) {
                    if (timeline->stepToFrame(static_cast<double>(cycle) * cycleSteps) >=
                        static_cast<double>(blockEndFrame)) {
                        break;
                    }
                    for (int slot = 0; slot < chainLen; ++slot) {
                        const double pStartStep =
                            static_cast<double>(cycle) * cycleSteps +
                            static_cast<double>(slot) * patternSteps;
                        if (timeline->stepToFrame(pStartStep) >=
                                static_cast<double>(blockEndFrame) ||
                            timeline->stepToFrame(pStartStep + patternSteps + 1.0) +
                                    static_cast<double>(maxHit) <=
                                static_cast<double>(blockStartFrame)) {
                            continue;
                        }
                        const int pat = std::clamp(beat.chain[slot], 0, 1);
                        for (int snd = 0; snd < drums::kSoundCount; ++snd) {
                            const std::vector<float>& hit = beat.hit[snd];
                            if (hit.empty()) {
                                continue;
                            }
                            if (beat.soundMuted[snd] || beat.soundGain[snd] <= 0.0f) {
                                continue;
                            }
                            const float drumGain = beat.gain * beat.soundGain[snd];
                            const float drumPan =
                                std::clamp(beat.soundPan[snd], -1.0f, 1.0f);
                            const float angle = (drumPan + 1.0f) * kQuarterPi;
                            const float gl = drumGain * std::cos(angle) * kCentreGain;
                            const float gr = drumGain * std::sin(angle) * kCentreGain;
                            const float dRev =
                                std::clamp(beat.soundReverb[snd], 0.0f, 1.0f);
                            const float dDly =
                                std::clamp(beat.soundDelay[snd], 0.0f, 1.0f);
                            const int drumDest =
                                std::clamp(beat.soundBus[snd], -1, timeline->busCount);
                            for (int st = 0; st < beat.steps; ++st) {
                                const float vel = beat.velocity[pat][snd][st];
                                if (vel <= 0.0f) {
                                    continue;
                                }
                                double stepPos = pStartStep + static_cast<double>(st);
                                if ((st & 1) != 0) {
                                    stepPos += beat.swing;
                                }
                                const int64_t hitStart = static_cast<int64_t>(
                                    std::llround(timeline->stepToFrame(stepPos)));
                                const int64_t hitEnd =
                                    hitStart + static_cast<int64_t>(hit.size());
                                if (hitEnd <= blockStartFrame || hitStart >= blockEndFrame) {
                                    continue;
                                }
                                const int64_t from = std::max(hitStart, blockStartFrame);
                                const int64_t to = std::min(hitEnd, blockEndFrame);
                                for (int64_t tf = from; tf < to; ++tf) {
                                    const float v =
                                        hit[static_cast<size_t>(tf - hitStart)] * vel;
                                    const size_t di =
                                        static_cast<size_t>(tf - blockStartFrame) * 2;
                                    const float sl = v * gl;
                                    const float sr = v * gr;
                                    bool drumAudible = true;
                                    if (drumDest < 0) {
                                        beatBuf[di] += sl;
                                        beatBuf[di + 1] += sr;
                                    } else if (drumDest == 0) {
                                        beatDirectBuf[di] += sl;
                                        beatDirectBuf[di + 1] += sr;
                                        beatDirectActive = true;
                                    } else {
                                        const int b = drumDest - 1;
                                        const Timeline::BusMix& destBus = timeline->buses[b];
                                        const bool busAudible = !destBus.muted &&
                                            !(anyBusSolo && !destBus.solo);
                                        if (busAudible) {
                                            float* target =
                                                busScratch + static_cast<size_t>(b) * samples;
                                            target[di] += sl;
                                            target[di + 1] += sr;
                                            beatBusDeferred[b] = true;
                                        } else {
                                            drumAudible = false;
                                        }
                                    }
                                    if (drumAudible) {
                                        if (dRev > 0.0f) {
                                            reverbIn[di] += sl * dRev;
                                            reverbIn[di + 1] += sr * dRev;
                                        }
                                        if (dDly > 0.0f) {
                                            delayIn[di] += sl * dDly;
                                            delayIn[di + 1] += sr * dDly;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (melodyOn) {
                // Melody loops on the 16th-step grid and lands in the Beat strip
                // before its EQ/pan/sends, so the piano roll shares the beat mix.
                const double mSteps = static_cast<double>(mel.steps);
                const double tail = static_cast<double>(studio::melody::maxReleaseFrames());
                const double lookEnd = static_cast<double>(blockEndFrame);
                const double startStep = timeline->frameToStep(
                    std::max(0.0, static_cast<double>(blockStartFrame) - tail));
                int64_t firstCycle = static_cast<int64_t>(std::floor(startStep / mSteps));
                if (firstCycle < 0) firstCycle = 0;
                const float melGain = std::max(0.0f, beat.gain) * mel.gain;
                for (int64_t cycle = firstCycle; ; ++cycle) {
                    if (timeline->stepToFrame(static_cast<double>(cycle) * mSteps) >= lookEnd) {
                        break;
                    }
                    for (const Timeline::MelodyNote& note : mel.notes) {
                        const double rawStep =
                            static_cast<double>(cycle) * mSteps + note.step;
                        const double stepFrames =
                            timeline->stepToFrame(rawStep + 1.0) -
                            timeline->stepToFrame(rawStep);
                        double swingFrames = 0.0;
                        if (mel.swing > 0.0 && (note.step & 1) != 0) {
                            swingFrames = stepFrames * mel.swing;
                        }
                        const double nudgeFrames = note.nudge * stepFrames;
                        const double ns = timeline->stepToFrame(rawStep) +
                            swingFrames + nudgeFrames;
                        const double ne = timeline->stepToFrame(rawStep + note.length) +
                            swingFrames + nudgeFrames;
                        if (ne + tail <= static_cast<double>(blockStartFrame) || ns >= lookEnd) {
                            continue;
                        }
                        studio::melody::renderNote(beatBuf, samples, blockStartFrame, ns, ne,
                                                   note.pitch, note.velocity * melGain, mel.synth);
                    }
                }
            }
            if (beat.eqActive) {
                for (size_t i = 0; i < samples; i += 2) {
                    beatBuf[i] = beat.eq[2].process(
                        beat.eq[1].process(beat.eq[0].process(beatBuf[i], 0), 0), 0);
                    beatBuf[i + 1] = beat.eq[2].process(
                        beat.eq[1].process(beat.eq[0].process(beatBuf[i + 1], 1), 1), 1);
                }
            }
            const float beatPan = std::clamp(beat.pan, -1.0f, 1.0f);
            if (std::fabs(beatPan) > 0.0005f) {
                const float angle = (beatPan + 1.0f) * kQuarterPi;
                const float panL = std::cos(angle) * kCentreGain;
                const float panR = std::sin(angle) * kCentreGain;
                for (size_t i = 0; i < samples; i += 2) {
                    beatBuf[i] *= panL;
                    beatBuf[i + 1] *= panR;
                }
            }
            const float brev = std::clamp(beat.reverbSend, 0.0f, 1.0f);
            const float bdly = std::clamp(beat.delaySend, 0.0f, 1.0f);
            if (brev > 0.0f || bdly > 0.0f) {
                for (size_t i = 0; i < samples; ++i) {
                    if (brev > 0.0f) {
                        reverbIn[i] += beatBuf[i] * brev;
                    }
                    if (bdly > 0.0f) {
                        delayIn[i] += beatBuf[i] * bdly;
                    }
                }
            }
            beatRendered = true;
        }
    }

    if (beatRendered) {
        float beatPeakValue = 0.0f;
        for (size_t i = 0; i < samples; ++i) {
            beatPeakValue = std::max(beatPeakValue, std::fabs(beatBuf[i]));
        }
        if (writeMeters) {
            const float prev = mBeatPeak.load(std::memory_order_relaxed);
            mBeatPeak.store(std::max(prev, std::min(1.0f, beatPeakValue)),
                            std::memory_order_relaxed);
        }
        const int beatBusIdx =
            std::clamp(timeline->beat.bus, 0, timeline->busCount);
        if (beatRendered && beatBusIdx > 0) {
            beatRouted = true;
            const Timeline::BusMix& routedBus = timeline->buses[beatBusIdx - 1];
            bool anyBusSolo = false;
            for (int b = 0; b < timeline->busCount && b < kMaxBuses; ++b) {
                anyBusSolo = anyBusSolo || timeline->buses[b].solo;
            }
            const bool audible =
                !routedBus.muted && !(anyBusSolo && !routedBus.solo);
            if (audible) {
                float* routed =
                    busScratch + static_cast<size_t>(beatBusIdx - 1) * samples;
                for (size_t i = 0; i < samples; ++i) {
                    routed[i] += beatBuf[i];
                }
                beatBusDeferred[beatBusIdx - 1] = true;
            }
        }
    }
    // Submix buses: sum routed tracks, apply bus EQ, fader, pan and meter, then
    // add to the master bus before FX returns and sidechain ducking.
    for (int b = 0; b < timeline->busCount && b < kMaxBuses; ++b) {
        Timeline::BusMix& bus = timeline->buses[b];
        float* buf = busScratch + static_cast<size_t>(b) * samples;
        if (bus.eqActive) {
            for (size_t i = 0; i < samples; i += 2) {
                buf[i] = bus.eq[2].process(
                    bus.eq[1].process(bus.eq[0].process(buf[i], 0), 0), 0);
                buf[i + 1] = bus.eq[2].process(
                    bus.eq[1].process(bus.eq[0].process(buf[i + 1], 1), 1), 1);
            }
        }
        if (bus.compEnabled) {
            bus.comp.process(buf, frames, true, bus.compThresholdDb, bus.compRatio,
                             bus.compAttackMs, bus.compReleaseMs, bus.compKneeDb,
                             bus.compMakeupDb);
        }
        const float gain = std::clamp(bus.gain, 0.0f, 2.0f);
        const float pan = std::clamp(bus.pan, -1.0f, 1.0f);
        const float angle = (pan + 1.0f) * kQuarterPi;
        const float gl = gain * std::cos(angle) * kCentreGain;
        const float gr = gain * std::sin(angle) * kCentreGain;
        const float revSend = std::clamp(bus.reverbSend, 0.0f, 1.0f);
        const float dlySend = std::clamp(bus.delaySend, 0.0f, 1.0f);
        const bool busAutoOn = !bus.automation.empty();
        const bool busPanAutoOn = !bus.panAuto.empty();
        const bool busRevAutoOn = !bus.revAuto.empty();
        const bool busDlyAutoOn = !bus.dlyAuto.empty();
        const float busA0 = busAutoOn
            ? std::clamp(automationGainAt(bus.automation, blockStartFrame), 0.0f, 1.5f)
            : 1.0f;
        const float busA1 = busAutoOn
            ? std::clamp(automationGainAt(bus.automation, blockEndFrame), 0.0f, 1.5f)
            : 1.0f;
        const float busP0 = busPanAutoOn
            ? std::clamp(automationGainAt(bus.panAuto, blockStartFrame), -1.0f, 1.0f)
            : pan;
        const float busP1 = busPanAutoOn
            ? std::clamp(automationGainAt(bus.panAuto, blockEndFrame), -1.0f, 1.0f)
            : pan;
        const float busR0 = busRevAutoOn
            ? std::clamp(automationGainAt(bus.revAuto, blockStartFrame), 0.0f, 1.0f)
            : revSend;
        const float busR1 = busRevAutoOn
            ? std::clamp(automationGainAt(bus.revAuto, blockEndFrame), 0.0f, 1.0f)
            : revSend;
        const float busD0 = busDlyAutoOn
            ? std::clamp(automationGainAt(bus.dlyAuto, blockStartFrame), 0.0f, 1.0f)
            : dlySend;
        const float busD1 = busDlyAutoOn
            ? std::clamp(automationGainAt(bus.dlyAuto, blockEndFrame), 0.0f, 1.0f)
            : dlySend;
        const float invBusFrames = frames > 0 ? 1.0f / static_cast<float>(frames) : 0.0f;
        const bool deferred = beatBusDeferred[b];
        float busPeakValue = 0.0f;
        // The bus carrying the beat is held back until after the ducking
        // pass so the sidechain pump never ducks the drums themselves.
        for (uint32_t k = 0; k < frames; ++k) {
            const size_t i = static_cast<size_t>(k) * 2;
            const float u = static_cast<float>(k) * invBusFrames;
            const float ag = busAutoOn ? busA0 + (busA1 - busA0) * u : 1.0f;
            float bgl;
            float bgr;
            if (busPanAutoOn) {
                const float p = busP0 + (busP1 - busP0) * u;
                const float angled = (p + 1.0f) * kQuarterPi;
                const float pg = gain * ag * kCentreGain;
                bgl = pg * std::cos(angled);
                bgr = pg * std::sin(angled);
            } else {
                bgl = gl * ag;
                bgr = gr * ag;
            }
            const float l = buf[i] * bgl;
            const float r = buf[i + 1] * bgr;
            if (deferred) {
                buf[i] = l;
                buf[i + 1] = r;
            } else {
                dst[i] += l;
                dst[i + 1] += r;
            }
            const float bRev = busRevAutoOn ? busR0 + (busR1 - busR0) * u : revSend;
            const float bDly = busDlyAutoOn ? busD0 + (busD1 - busD0) * u : dlySend;
            if (bRev > 0.0f) {
                reverbIn[i] += l * bRev;
                reverbIn[i + 1] += r * bRev;
            }
            if (bDly > 0.0f) {
                delayIn[i] += l * bDly;
                delayIn[i + 1] += r * bDly;
            }
            busPeakValue = std::max(busPeakValue, std::max(std::fabs(l), std::fabs(r)));
        }
        if (writeMeters) {
            const float prev = mBusPeak[b].load(std::memory_order_relaxed);
            mBusPeak[b].store(std::max(prev, std::min(1.0f, busPeakValue)),
                              std::memory_order_relaxed);
        }
    }

    // Shared FX returns are summed into the master bus after the track faders.
    if (fx) {
        fx->reverb.process(reverbIn, dst, frames);
        fx->delay.process(delayIn, dst, frames);
    }
    // Sidechain-style ducking: tracks and their FX returns pump down on every
    // kick of the beat and recover linearly over the release time. The beat
    // itself and the metronome are not ducked.
    if (timeline->beat.enabled && timeline->beat.duckDepth > 0.0f &&
        timeline->beat.duckReleaseFrames > 0 && timeline->beat.stepFrames > 0 &&
        timeline->beat.steps > 0 && frames > 0) {
        const Timeline::Beat& beat = timeline->beat;
        const double patternSteps = static_cast<double>(beat.steps);
        const int chainLen = std::clamp(beat.chainLength, 1, 8);
        const double cycleSteps = patternSteps * static_cast<double>(chainLen);
        const int64_t releaseFrames = beat.duckReleaseFrames;
        const int64_t blockEndFrame = blockStartFrame + static_cast<int64_t>(frames);
        const double startStep = timeline->frameToStep(
            static_cast<double>(std::max<int64_t>(0, blockStartFrame - releaseFrames)));
        int64_t firstCycle = static_cast<int64_t>(std::floor(startStep / cycleSteps));
        if (firstCycle < 0) {
            firstCycle = 0;
        }
        for (int64_t cycle = firstCycle; ; ++cycle) {
            if (timeline->stepToFrame(static_cast<double>(cycle) * cycleSteps) >=
                static_cast<double>(blockEndFrame)) {
                break;
            }
            for (int slot = 0; slot < chainLen; ++slot) {
                const double pStartStep =
                    static_cast<double>(cycle) * cycleSteps +
                    static_cast<double>(slot) * patternSteps;
                if (timeline->stepToFrame(pStartStep) >=
                    static_cast<double>(blockEndFrame)) {
                    break;
                }
                const int pat = std::clamp(beat.chain[slot], 0, 1);
                for (int st = 0; st < beat.steps; ++st) {
                    const float vel = beat.velocity[pat][0][st];
                    if (vel <= 0.0f) {
                        continue;
                    }
                    double stepPos = pStartStep + static_cast<double>(st);
                    if ((st & 1) != 0) {
                        stepPos += beat.swing;
                    }
                    const int64_t onset = static_cast<int64_t>(
                        std::llround(timeline->stepToFrame(stepPos)));
                    if (onset + releaseFrames <= blockStartFrame || onset >= blockEndFrame) {
                        continue;
                    }
                    const int64_t from = std::max(onset, blockStartFrame);
                    const int64_t to = std::min(onset + releaseFrames, blockEndFrame);
                    const float depth = beat.duckDepth * std::min(1.0f, vel);
                    const float invRelease = 1.0f / static_cast<float>(releaseFrames);
                    for (int64_t tf = from; tf < to; ++tf) {
                        const float elapsed = static_cast<float>(tf - onset);
                        const float dip = depth * std::max(0.0f, 1.0f - elapsed * invRelease);
                        const float g = 1.0f - dip;
                        const size_t di = static_cast<size_t>(tf - blockStartFrame) * 2;
                        dst[di] *= g;
                        dst[di + 1] *= g;
                    }
                }
            }
        }
    }
    for (int b = 0; b < timeline->busCount && b < kMaxBuses; ++b) {
        if (beatBusDeferred[b]) {
            const float* routed = busScratch + static_cast<size_t>(b) * samples;
            for (size_t i = 0; i < samples; ++i) {
                dst[i] += routed[i];
            }
        }
    }
    if (beatDirectActive) {
        for (size_t i = 0; i < samples; ++i) {
            dst[i] += beatDirectBuf[i];
        }
    }
    if (beatRendered && !beatRouted) {
        for (size_t i = 0; i < samples; ++i) {
            dst[i] += beatBuf[i];
        }
    }
    const float trim = timeline->masterTrim;
    if (timeline->masterAuto.empty()) {
        const float master = timeline->masterGain * trim;
        for (size_t i = 0; i < samples; ++i) {
            dst[i] *= master;
        }
    } else {
        // Master fader ride: linearly ramped across the block like track lanes.
        const float m0 = std::clamp(
            automationGainAt(timeline->masterAuto, blockStartFrame), 0.0f, 2.0f) * trim;
        const float m1 = std::clamp(
            automationGainAt(timeline->masterAuto, blockStartFrame + static_cast<int64_t>(frames)),
            0.0f, 2.0f) * trim;
        if (m0 == m1) {
            for (size_t i = 0; i < samples; ++i) {
                dst[i] *= m0;
            }
        } else {
            const float invFrames = frames > 1 ? 1.0f / static_cast<float>(frames - 1) : 0.0f;
            for (uint32_t k = 0; k < frames; ++k) {
                const float g = m0 + (m1 - m0) * (static_cast<float>(k) * invFrames);
                const size_t i = static_cast<size_t>(k) * 2;
                dst[i] *= g;
                dst[i + 1] *= g;
            }
        }
    }
    if (timeline->masterEqActive) {
        for (size_t i = 0; i < samples; i += 2) {
            dst[i] = timeline->masterEq[2].process(
                timeline->masterEq[1].process(timeline->masterEq[0].process(dst[i], 0), 0), 0);
            dst[i + 1] = timeline->masterEq[2].process(
                timeline->masterEq[1].process(timeline->masterEq[0].process(dst[i + 1], 1), 1), 1);
        }
    }
    const float reductionDb = fx ? fx->limiter.process(
                                       dst, frames, timeline->limiterEnabled,
                                       timeline->limiterCeiling, timeline->limiterReleaseCoef,
                                       timeline->limiterTruePeak, timeline->limiterLookaheadMs)
                                 : 0.0f;
    float masterPeakValue = 0.0f;
    for (size_t i = 0; i < samples; ++i) {
        const float out = std::clamp(dst[i], -1.0f, 1.0f);
        dst[i] = out;
        masterPeakValue = std::max(masterPeakValue, std::fabs(out));
    }
    if (writeMeters) {
        const float prev = mMasterPeak.load(std::memory_order_relaxed);
        mMasterPeak.store(std::max(prev, masterPeakValue), std::memory_order_relaxed);
        const float prevGr = mMasterGrDb.load(std::memory_order_relaxed);
        mMasterGrDb.store(std::max(reductionDb, prevGr * kMeterDecay), std::memory_order_relaxed);
    }
}

void AudioEngine::renderLoop() {
    constexpr uint32_t kBlockFrames = 512;
    constexpr uint32_t kInitialTargetFill = 1024; // ~21 ms at 48 kHz
    constexpr uint32_t kMaxTargetFill = 8192;

    std::vector<float> block(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    std::vector<float> trackScratch(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    std::vector<float> clipScratch(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    std::vector<float> reverbIn(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    std::vector<float> delayIn(static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    std::vector<float> busScratch(
        static_cast<size_t>(kMaxBuses) * static_cast<size_t>(kBlockFrames) * 2, 0.0f);
    auto fx = std::make_unique<MixState>();
    float cpuSmoothed = 0.0f;
    uint32_t targetFill = kInitialTargetFill;
    uint64_t seenUnderruns = 0;
    const double msToFrames = static_cast<double>(mSampleRate) / 1000.0;

    bool playing = false;
    bool loopEnabled = false;
    int64_t loopEndFrame = 0;
    int64_t renderFrame = 0;
    bool metronomeEnabled = false;
    int metronomeBpm = 120;
    int metronomeBeats = 4;
    int metronomeDen = 4;
    bool countingIn = false;
    int countInBpm = 120;
    int countInBeats = 4;
    int countInDen = 4;
    int64_t countInFrame = 0;
    int64_t countInTotalFrames = 0;
    // Drum pad audition (works while the transport is stopped): one hit is
    // streamed into the ring from the render thread, never touching the mixer.
    int previewSound = -1;
    int previewKind = 0; // 0 = drum hit, 1 = melody synth note
    int previewPitch = 60;
    int previewSynth = 0;
    int previewPos = 0;
    float previewVel = 0.0f;
    bool previewActive = false;
    auto resetMeters = [this]() {
        for (int i = 0; i < kMaxTracks; ++i) {
            mTrackPeak[i].store(0.0f, std::memory_order_relaxed);
        }
        mBeatPeak.store(0.0f, std::memory_order_relaxed);
        for (int b = 0; b < kMaxBuses; ++b) {
            mBusPeak[b].store(0.0f, std::memory_order_relaxed);
        }
        mMasterPeak.store(0.0f, std::memory_order_relaxed);
        mMasterGrDb.store(0.0f, std::memory_order_relaxed);
        mCpuLoad.store(0.0f, std::memory_order_relaxed);
    };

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
                    fx->limiter.reset();
                    previewActive = false;
                    break;
                }
                case CommandType::Play: {
                    countingIn = false;
                    previewActive = false;
                    mCountingIn.store(false, std::memory_order_release);
                    mCountInRemainingUs.store(0, std::memory_order_relaxed);
                    // Only auto-rewind from the project end when looping is off:
                    // overdub recording enables a long loop and starts at the end.
                    if (!loopEnabled && mRenderTimeline && mRenderTimeline->endFrame > 0 &&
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
                    countingIn = false;
                    previewActive = false;
                    mCountingIn.store(false, std::memory_order_release);
                    mCountInRemainingUs.store(0, std::memory_order_relaxed);
                    mRecordGateOpen.store(false, std::memory_order_release);
                    if (playing) {
                        playing = false;
                        mTransportPlaying.store(false, std::memory_order_release);
                        mPlayingFlag.store(false, std::memory_order_release);
                        publish(renderFrame);
                    }
                    resetMeters();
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
                case CommandType::SetTrackEq: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->trackCount) {
                        break;
                    }
                    Timeline::TrackMix& mix = mRenderTimeline->tracks[command.index];
                    mix.eqLowDb = std::clamp(command.value, -kEqMaxDb, kEqMaxDb);
                    mix.eqMidDb = std::clamp(command.value2, -kEqMaxDb, kEqMaxDb);
                    mix.eqHighDb = std::clamp(command.value3, -kEqMaxDb, kEqMaxDb);
                    configureTrackEq(mix);
                    break;
                }
                case CommandType::SetBusGain:
                case CommandType::SetBusPan:
                case CommandType::SetBusMuted:
                case CommandType::SetBusSolo: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    Timeline::BusMix& bus = mRenderTimeline->buses[command.index];
                    switch (command.type) {
                        case CommandType::SetBusGain:
                            bus.gain = std::clamp(command.value, 0.0f, 2.0f);
                            break;
                        case CommandType::SetBusPan:
                            bus.pan = std::clamp(command.value, -1.0f, 1.0f);
                            break;
                        case CommandType::SetBusMuted:
                            bus.muted = command.value > 0.5f;
                            break;
                        case CommandType::SetBusSolo:
                            bus.solo = command.value > 0.5f;
                            break;
                        default:
                            break;
                    }
                    break;
                }
                case CommandType::SetBusEq: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    Timeline::BusMix& bus = mRenderTimeline->buses[command.index];
                    bus.eqLowDb = std::clamp(command.value, -kEqMaxDb, kEqMaxDb);
                    bus.eqMidDb = std::clamp(command.value2, -kEqMaxDb, kEqMaxDb);
                    bus.eqHighDb = std::clamp(command.value3, -kEqMaxDb, kEqMaxDb);
                    configureBusEq(bus);
                    break;
                }
                case CommandType::SetBusComp: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    Timeline::BusMix& bus = mRenderTimeline->buses[command.index];
                    const bool on = command.value > 0.5f;
                    bus.compEnabled = on;
                    bus.compThresholdDb = std::clamp(command.value2, -60.0f, 0.0f);
                    bus.compRatio = std::clamp(command.value3, 1.0f, 20.0f);
                    if (!on) bus.comp.reset();
                    break;
                }
                case CommandType::SetBusCompTiming: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    Timeline::BusMix& bus = mRenderTimeline->buses[command.index];
                    bus.compAttackMs = std::clamp(command.value, 0.5f, 100.0f);
                    bus.compReleaseMs = std::clamp(command.value2, 20.0f, 1000.0f);
                    bus.compKneeDb = std::clamp(command.value3, 0.0f, 24.0f);
                    break;
                }
                case CommandType::SetBusCompMakeup: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    mRenderTimeline->buses[command.index].compMakeupDb =
                        std::clamp(command.value, 0.0f, 24.0f);
                    break;
                }
                case CommandType::SetBusSends: {
                    if (!mRenderTimeline || command.index < 0 ||
                        command.index >= mRenderTimeline->busCount ||
                        command.index >= kMaxBuses) {
                        break;
                    }
                    Timeline::BusMix& bus = mRenderTimeline->buses[command.index];
                    bus.reverbSend = std::clamp(command.value, 0.0f, 1.0f);
                    bus.delaySend = std::clamp(command.value2, 0.0f, 1.0f);
                    break;
                }
                case CommandType::SetDrumLevel: {
                    if (mRenderTimeline && command.index >= 0 &&
                        command.index < drums::kSoundCount) {
                        mRenderTimeline->beat.soundGain[command.index] =
                            std::clamp(command.value, 0.0f, 1.5f);
                    }
                    break;
                }
                case CommandType::SetDrumMuted: {
                    if (mRenderTimeline && command.index >= 0 &&
                        command.index < drums::kSoundCount) {
                        mRenderTimeline->beat.soundMuted[command.index] = command.value > 0.5f;
                    }
                    break;
                }
                case CommandType::SetDrumMix: {
                    if (mRenderTimeline && command.index >= 0 &&
                        command.index < drums::kSoundCount) {
                        const int s = command.index;
                        mRenderTimeline->beat.soundPan[s] =
                            std::clamp(command.value, -1.0f, 1.0f);
                        mRenderTimeline->beat.soundReverb[s] =
                            std::clamp(command.value2, 0.0f, 1.0f);
                        mRenderTimeline->beat.soundDelay[s] =
                            std::clamp(command.value3, 0.0f, 1.0f);
                    }
                    break;
                }
                case CommandType::SetMasterGain: {
                    if (mRenderTimeline) {
                        mRenderTimeline->masterGain = std::clamp(command.value, 0.0f, 2.0f);
                    }
                    break;
                }
                case CommandType::SetMasterTrim: {
                    if (mRenderTimeline) {
                        mRenderTimeline->masterTrim = std::clamp(command.value, 0.25118864f, 3.9810717f);
                    }
                    break;
                }
                case CommandType::SetMasterEq: {
                    if (mRenderTimeline) {
                        mRenderTimeline->masterEqLowDb = std::clamp(command.value, -kEqMaxDb, kEqMaxDb);
                        mRenderTimeline->masterEqMidDb = std::clamp(command.value2, -kEqMaxDb, kEqMaxDb);
                        mRenderTimeline->masterEqHighDb = std::clamp(command.value3, -kEqMaxDb, kEqMaxDb);
                        configureMasterEq(*mRenderTimeline);
                    }
                    break;
                }
                case CommandType::StartCountIn: {
                    const int bars = std::clamp(command.index, 1, 4);
                    countInBpm = std::clamp(static_cast<int>(std::lround(command.value)), 40, 240);
                    countInBeats = command.value2 > 0.5f
                        ? std::clamp(static_cast<int>(std::lround(command.value2)), 1, 12)
                        : 4;
                    countInDen = command.value3 > 0.5f &&
                                         std::lround(command.value3) == 8 ? 8 : 4;
                    const double beatFrames = (60.0 * static_cast<double>(mSampleRate) /
                                               static_cast<double>(countInBpm)) *
                                              (countInDen == 8 ? 0.5 : 1.0);
                    countInTotalFrames = static_cast<int64_t>(std::llround(
                        static_cast<double>(bars * countInBeats) * beatFrames));
                    countInFrame = 0;
                    countingIn = countInTotalFrames > 0;
                    playing = false;
                    mTransportPlaying.store(false, std::memory_order_release);
                    mPlayingFlag.store(false, std::memory_order_release);
                    mRecordGateOpen.store(false, std::memory_order_release);
                    mCountingIn.store(countingIn, std::memory_order_release);
                    mCountInRemainingUs.store(
                        countingIn ? countInTotalFrames * 1000000LL /
                                         std::max(1, mSampleRate)
                                   : 0,
                        std::memory_order_relaxed);
                    publish(renderFrame);
                    break;
                }
                case CommandType::SetMetronome: {
                    metronomeEnabled = command.index != 0;
                    metronomeBpm = std::clamp(static_cast<int>(std::lround(command.value)), 40, 240);
                    const int beats = static_cast<int>(std::lround(command.value2));
                    metronomeBeats = beats > 0 ? beats : 4;
                    metronomeDen = std::lround(command.value3) == 8 ? 8 : 4;
                    break;
                }
                case CommandType::SetTrackSends: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        tl->tracks[command.index].reverbSend =
                            std::clamp(command.value, 0.0f, 1.0f);
                        tl->tracks[command.index].delaySend =
                            std::clamp(command.value2, 0.0f, 1.0f);
                    }
                    break;
                }
                case CommandType::SetBeatGain: {
                    if (mRenderTimeline) {
                        mRenderTimeline->beat.gain = std::clamp(command.value, 0.0f, 1.5f);
                    }
                    break;
                }
                case CommandType::SetBeatPan: {
                    if (mRenderTimeline) {
                        mRenderTimeline->beat.pan = std::clamp(command.value, -1.0f, 1.0f);
                    }
                    break;
                }
                case CommandType::SetBeatEq: {
                    if (mRenderTimeline) {
                        Timeline::Beat& beat = mRenderTimeline->beat;
                        beat.eqLowDb = std::clamp(command.value, -kEqMaxDb, kEqMaxDb);
                        beat.eqMidDb = std::clamp(command.value2, -kEqMaxDb, kEqMaxDb);
                        beat.eqHighDb = std::clamp(command.value3, -kEqMaxDb, kEqMaxDb);
                        configureBeatEq(beat);
                    }
                    break;
                }
                case CommandType::SetBeatSends: {
                    if (mRenderTimeline) {
                        mRenderTimeline->beat.reverbSend =
                            std::clamp(command.value, 0.0f, 1.0f);
                        mRenderTimeline->beat.delaySend =
                            std::clamp(command.value2, 0.0f, 1.0f);
                    }
                    break;
                }
                case CommandType::PreviewHit: {
                    const int snd = std::clamp(static_cast<int>(command.index), 0,
                                               drums::kSoundCount - 1);
                    previewSound = snd;
                    previewKind = 0;
                    previewVel = std::clamp(command.value, 0.0f, 1.0f);
                    previewPos = 0;
                    previewActive = !playing && mRenderTimeline != nullptr &&
                                    !mRenderTimeline->beat.hit[snd].empty();
                    break;
                }
                case CommandType::PreviewMelody: {
                    previewKind = 1;
                    previewPitch = std::clamp(static_cast<int>(command.index), 0, 127);
                    previewVel = std::clamp(command.value, 0.0f, 1.0f);
                    previewSynth = std::clamp(static_cast<int>(command.value2), 0,
                                              studio::melody::kSynthCount - 1);
                    previewPos = 0;
                    previewActive = !playing && mRenderTimeline != nullptr;
                    break;
                }
                case CommandType::SetTrackComp: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.compThresholdDb = std::clamp(command.value, -60.0f, 0.0f);
                        mix.compRatio = std::clamp(command.value2, 1.0f, 20.0f);
                        const bool on = command.value3 > 0.5f;
                        if (!on && mix.compEnabled) mix.comp.reset();
                        mix.compEnabled = on;
                    }
                    break;
                }
                case CommandType::SetTrackGateEnabled: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.gateEnabled = command.value > 0.5f;
                        if (!mix.gateEnabled) mix.gate.reset();
                    }
                    break;
                }
                case CommandType::SetTrackGate: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.gateThresholdDb = std::clamp(command.value, -80.0f, 0.0f);
                        mix.gateRangeDb = std::clamp(command.value2, -80.0f, 0.0f);
                        if (!mix.gateEnabled) mix.gate.reset();
                    }
                    break;
                }
                case CommandType::SetTrackGateTiming: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.gateAttackMs = std::clamp(command.value, 0.5f, 50.0f);
                        mix.gateHoldMs = std::clamp(command.value2, 0.0f, 500.0f);
                        mix.gateReleaseMs = std::clamp(command.value3, 20.0f, 1000.0f);
                        if (!mix.gateEnabled) mix.gate.reset();
                    }
                    break;
                }
                case CommandType::SetTrackCompTiming: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.compAttackMs = std::clamp(command.value, 0.5f, 100.0f);
                        mix.compReleaseMs = std::clamp(command.value2, 20.0f, 1000.0f);
                        mix.compKneeDb = std::clamp(command.value3, 0.0f, 24.0f);
                    }
                    break;
                }
                case CommandType::SetTrackCompMakeup: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        tl->tracks[command.index].compMakeupDb =
                            std::clamp(command.value, 0.0f, 24.0f);
                    }
                    break;
                }
                case CommandType::SetTrackDeEss: {
                    Timeline* tl = mRenderTimeline;
                    if (tl && command.index >= 0 && command.index < tl->trackCount) {
                        Timeline::TrackMix& mix = tl->tracks[command.index];
                        mix.deEssAmount = std::clamp(command.value, 0.0f, 1.0f);
                        const bool on = mix.deEssAmount > 0.0005f;
                        if (!on && mix.deEssActive) mix.deEss.reset();
                        mix.deEssActive = on;
                    }
                    break;
                }
                case CommandType::SetLimiter: {
                    Timeline* tl = mRenderTimeline;
                    if (tl) {
                        tl->limiterEnabled = command.index != 0;
                    }
                    break;
                }
                case CommandType::SetLimiterSettings: {
                    Timeline* tl = mRenderTimeline;
                    if (tl) {
                        const float ceilingDb = std::clamp(command.value, -6.0f, 0.0f);
                        const float releaseMs = std::clamp(command.value2, 20.0f, 500.0f);
                        tl->limiterCeiling = std::pow(10.0f, ceilingDb / 20.0f);
                        tl->limiterReleaseCoef = std::exp(
                            -1.0f / (releaseMs * 0.001f * 48000.0f));
                        tl->limiterLookaheadMs = std::clamp(command.value3, 0.0f, 10.0f);
                        tl->limiterTruePeak = command.index != 0;
                    }
                    break;
                }
                case CommandType::Noop:
                default:
                    break;
            }
        }

        if (countingIn) {
            if (mRing.availableToRead() >= targetFill) {
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
                continue;
            }
            if (mRing.availableToWrite() < kBlockFrames) {
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
                continue;
            }
            const int64_t remaining = countInTotalFrames - countInFrame;
            const uint32_t frames = static_cast<uint32_t>(
                std::min<int64_t>(kBlockFrames, std::max<int64_t>(0, remaining)));
            if (frames == 0) {
                countingIn = false;
            } else {
                std::fill_n(block.data(), static_cast<size_t>(frames) * 2, 0.0f);
                addMetronome(block.data(), countInFrame, frames, countInBpm, countInBeats,
                             countInDen);
                mRing.write(block.data(), frames);
                countInFrame += static_cast<int64_t>(frames);
                mCountInRemainingUs.store(
                    (countInTotalFrames - countInFrame) * 1000000LL / std::max(1, mSampleRate),
                    std::memory_order_relaxed);
                if (countInFrame < countInTotalFrames) {
                    continue;
                }
                countingIn = false;
            }
            // Pre-roll finished: release the take and start the transport at
            // the frame chosen by the last Seek.
            mCountingIn.store(false, std::memory_order_release);
            mCountInRemainingUs.store(0, std::memory_order_relaxed);
            mRecordGateOpen.store(true, std::memory_order_release);
            playing = true;
            mTransportPlaying.store(false, std::memory_order_release);
            mPlayingFlag.store(true, std::memory_order_release);
            publish(renderFrame);
            continue;
        }

        // Pad audition while stopped: stream the cached hit into the ring.
        if (!playing && previewActive) {
            if (mRing.availableToRead() >= targetFill) {
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
                continue;
            }
            if (mRing.availableToWrite() < kBlockFrames) {
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
                continue;
            }
            Timeline* tl = mRenderTimeline;
            if (previewKind == 1) {
                if (!tl) {
                    previewActive = false;
                } else {
                    constexpr int kPreviewGate = 9600; // 200 ms
                    const int total = kPreviewGate + studio::melody::releaseFrames(previewSynth);
                    if (previewPos < 0 || previewPos >= total) previewPos = 0;
                    const uint32_t n = std::min(
                        kBlockFrames, static_cast<uint32_t>(total - previewPos));
                    std::fill_n(block.data(), static_cast<size_t>(n) * 2, 0.0f);
                    const float vel = previewVel * std::max(0.5f, tl->melody.gain);
                    studio::melody::renderNote(block.data(), n, previewPos, 0.0,
                                               static_cast<double>(kPreviewGate),
                                               previewPitch, vel, previewSynth);
                    mRing.write(block.data(), n);
                    previewPos += static_cast<int>(n);
                    if (previewPos >= total) previewActive = false;
                    continue;
                }
            } else if (!tl || previewSound < 0 || previewSound >= drums::kSoundCount ||
                tl->beat.hit[previewSound].empty()) {
                previewActive = false;
            } else {
                const std::vector<float>& hit = tl->beat.hit[previewSound];
                if (previewPos >= static_cast<int>(hit.size()) || previewPos < 0) {
                    previewPos = 0;
                }
                const uint32_t remaining =
                    static_cast<uint32_t>(hit.size()) - static_cast<uint32_t>(previewPos);
                const uint32_t n = std::min(kBlockFrames, remaining);
                const float gain = previewVel * tl->beat.soundGain[previewSound] *
                                   std::max(0.5f, tl->beat.gain);
                constexpr float kPreviewQuarterPi = 0.78539816f;
                constexpr float kPreviewCentreGain = 1.41421356f;
                const float angle = (std::clamp(tl->beat.soundPan[previewSound], -1.0f, 1.0f) + 1.0f) *
                                    kPreviewQuarterPi;
                const float gl = gain * std::cos(angle) * kPreviewCentreGain;
                const float gr = gain * std::sin(angle) * kPreviewCentreGain;
                std::fill_n(block.data(), static_cast<size_t>(n) * 2, 0.0f);
                for (uint32_t k = 0; k < n; ++k) {
                    const float v = hit[static_cast<size_t>(previewPos) + k];
                    block[static_cast<size_t>(k) * 2] = v * gl;
                    block[static_cast<size_t>(k) * 2 + 1] = v * gr;
                }
                mRing.write(block.data(), n);
                previewPos += static_cast<int>(n);
                if (previewPos >= static_cast<int>(hit.size())) {
                    previewActive = false;
                }
                continue;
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

        Timeline* timeline = mRenderTimeline;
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
                resetMeters();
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

        const auto renderStart = std::chrono::steady_clock::now();
        std::fill_n(block.data(), static_cast<size_t>(frames) * 2, 0.0f);
        mixBlock(block.data(), trackScratch.data(), clipScratch.data(), reverbIn.data(),
                 delayIn.data(), busScratch.data(), fx.get(), timeline, renderFrame, frames, true);
        {
            uint64_t written = mScopeWritten.load(std::memory_order_relaxed);
            for (uint32_t i = 0; i < frames; ++i) {
                const size_t pos = static_cast<size_t>((written + i) % kScopeFrames) * 2;
                mScope[pos] = block[static_cast<size_t>(i) * 2];
                mScope[pos + 1] = block[static_cast<size_t>(i) * 2 + 1];
            }
            mScopeWritten.store(written + frames, std::memory_order_release);
        }
        if (metronomeEnabled) {
            if (!timeline->tempoSegs.empty()) {
                addMetronomeMapped(block.data(), renderFrame, frames, *timeline,
                                   metronomeBeats, metronomeDen);
            } else {
                addMetronome(block.data(), renderFrame, frames, metronomeBpm, metronomeBeats,
                             metronomeDen);
            }
        }
        mRing.write(block.data(), frames);
        const auto renderEnd = std::chrono::steady_clock::now();
        const double elapsedUs =
            std::chrono::duration<double, std::micro>(renderEnd - renderStart).count();
        const double budgetUs =
            static_cast<double>(frames) * 1000000.0 / static_cast<double>(std::max(1, mSampleRate));
        const float blockLoad =
            static_cast<float>(elapsedUs / std::max(1.0, budgetUs));
        cpuSmoothed = cpuSmoothed * 0.9f + blockLoad * 0.1f;
        mCpuLoad.store(std::clamp(cpuSmoothed, 0.0f, 9.99f), std::memory_order_relaxed);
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
            resetMeters();
        }
    }

    delete mRenderTimeline;
    mRenderTimeline = nullptr;
    mTransportPlaying.store(false, std::memory_order_release);
    mPlayingFlag.store(false, std::memory_order_release);
    mCountingIn.store(false, std::memory_order_release);
    mCountInRemainingUs.store(0, std::memory_order_relaxed);
    mRecordGateOpen.store(false, std::memory_order_release);
}

// ---------------------------------------------------------------------------
// Offline mixdown export (P3)
// ---------------------------------------------------------------------------

long long AudioEngine::exportWav(const std::string& descriptor, const std::string& outPath,
                                 int bitDepth, long long minDurationMs) {
    if (bitDepth != 24) {
        bitDepth = 16;
    }
    std::unique_ptr<Timeline> timeline = buildTimeline(descriptor);
    if (!timeline || timeline->endFrame <= 0) {
        __android_log_print(ANDROID_LOG_WARN, kTag, "export: empty timeline");
        return 0;
    }
    if (outPath.empty()) {
        return 0;
    }
    WavWriter writer;
    if (!writer.open(outPath, static_cast<uint32_t>(kOutputSampleRate),
                     static_cast<uint16_t>(kChannelCount), static_cast<uint16_t>(bitDepth))) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "export: cannot open %s", outPath.c_str());
        return 0;
    }
    constexpr uint32_t kExportBlockFrames = 1024;
    std::vector<float> mix(static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    std::vector<float> trackScratch(static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    std::vector<float> clipScratch(static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    std::vector<float> reverbIn(static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    std::vector<float> delayIn(static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    std::vector<float> busScratch(
        static_cast<size_t>(kMaxBuses) * static_cast<size_t>(kExportBlockFrames) * 2, 0.0f);
    auto fx = std::make_unique<MixState>();
    int64_t total = timeline->endFrame;
    const int64_t minFrames = static_cast<int64_t>(
        std::llround(std::max(0LL, minDurationMs) * kMsToTimelineFrames));
    if (minFrames > total) {
        total = minFrames;
    }
    int64_t pos = 0;
    while (pos < total) {
        const uint32_t frames =
            static_cast<uint32_t>(std::min<int64_t>(kExportBlockFrames, total - pos));
        const size_t samples = static_cast<size_t>(frames) * 2;
        std::fill_n(mix.data(), samples, 0.0f);
        mixBlock(mix.data(), trackScratch.data(), clipScratch.data(), reverbIn.data(),
                 delayIn.data(), busScratch.data(), fx.get(), timeline.get(), pos, frames, false);
        if (!writer.writeFloat(mix.data(), samples)) {
            writer.finalize();
            __android_log_print(ANDROID_LOG_ERROR, kTag, "export: write failed");
            return 0;
        }
        pos += static_cast<int64_t>(frames);
    }
    if (!writer.finalize()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "export: finalize failed");
        return 0;
    }
    const long long durationMs = static_cast<long long>(
        (total * 1000) / static_cast<int64_t>(kOutputSampleRate));
    __android_log_print(ANDROID_LOG_INFO, kTag, "export: %s, %lld ms, %d-bit",
                        outPath.c_str(), durationMs, bitDepth);
    return durationMs;
}

// ---------------------------------------------------------------------------
// Recording path (P1)
// ---------------------------------------------------------------------------

bool AudioEngine::startRecording(const std::string& wavPath) {
    return startRecordingInternal(wavPath, false);
}

bool AudioEngine::startRecordingDeferred(const std::string& wavPath) {
    return startRecordingInternal(wavPath, true);
}

bool AudioEngine::startRecordingInternal(const std::string& wavPath, bool armed) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (mInputStream || mRecordThread.joinable()) {
        return false; // one recording session at a time
    }

    const auto self = shared_from_this();
    auto openInput = [&self](bool force48k,
                             std::shared_ptr<oboe::AudioStream>& out) -> oboe::Result {
        oboe::AudioStreamBuilder builder;
        // Input: mono PCM16. Format, channel and (when forced) sample-rate
        // conversion are enabled so the callback layout always matches the WAV
        // header on every device/backend.
        builder.setDirection(oboe::Direction::Input)
                ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                ->setSharingMode(oboe::SharingMode::Shared)
                ->setFormat(oboe::AudioFormat::I16)
                ->setChannelCount(kRecordChannels)
                ->setFormatConversionAllowed(true)
                ->setChannelConversionAllowed(true)
                ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
                ->setDataCallback(self)
                ->setErrorCallback(self);
        if (force48k) {
            builder.setSampleRate(kOutputSampleRate);
        }
        return builder.openStream(out);
    };

    std::shared_ptr<oboe::AudioStream> stream;
    // Try the 48 kHz project rate first so takes line up with the timeline
    // without drift; fall back to the device rate if the mic refuses it.
    oboe::Result opened = openInput(true, stream);
    if (opened != oboe::Result::OK || !stream) {
        if (stream) {
            stream->close();
            stream.reset();
        }
        opened = openInput(false, stream);
    }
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

    // Input + output latency estimate reported by the audio backend (ms).
    double latencyMs = 0.0;
    if (mStream) {
        auto r = mStream->calculateLatencyMillis();
        if (r.error() == oboe::Result::OK) {
            latencyMs += r.value();
        }
    }
    {
        auto r = stream->calculateLatencyMillis();
        if (r.error() == oboe::Result::OK) {
            latencyMs += r.value();
        }
    }
    mRecordLatencyMs.store(static_cast<float>(latencyMs), std::memory_order_relaxed);

    mRecordSampleRate = sampleRate;
    mRecordDropped.store(0, std::memory_order_relaxed);
    mRecordFailed.store(false, std::memory_order_relaxed);
    mRecordGateOpen.store(!armed, std::memory_order_release);
    mCountingIn.store(false, std::memory_order_release);
    mCountInRemainingUs.store(0, std::memory_order_relaxed);
    mPcmQueue.reset();
    mInputStream = std::move(stream);
    mRecordActive.store(true, std::memory_order_release);

    try {
        mRecordThread = std::thread(&AudioEngine::writerLoop, this);
    } catch (...) {
        mRecordActive.store(false, std::memory_order_release);
        mRecordGateOpen.store(false, std::memory_order_release);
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
        mRecordGateOpen.store(false, std::memory_order_release);
        mInputStream->close();
        mInputStream.reset();
        mRecordThread.join();
        mWavWriter.finalize();
        return false;
    }

    __android_log_print(ANDROID_LOG_INFO, kTag,
                        "recording opened: %u Hz, %d ch, PCM16, latency %.1f ms, armed=%d -> %s",
                        sampleRate, kRecordChannels, latencyMs, armed ? 1 : 0, wavPath.c_str());
    return true;
}

bool AudioEngine::startCountIn(int bpm, int beatsPerBar, int bars, int denominator) {
    const int clampedBpm = std::clamp(bpm, 40, 240);
    const int beats = beatsPerBar > 0 ? beatsPerBar : 4;
    const int den = denominator == 8 ? 8 : 4;
    const int clampedBars = std::clamp(bars, 1, 4);
    mCountingIn.store(true, std::memory_order_release);
    if (!pushCommand(CommandType::StartCountIn, clampedBars,
                     static_cast<float>(clampedBpm), 0, static_cast<float>(beats),
                     static_cast<float>(den))) {
        mCountingIn.store(false, std::memory_order_release);
        return false;
    }
    return true;
}

bool AudioEngine::isCountingIn() const noexcept {
    return mCountingIn.load(std::memory_order_acquire);
}

long long AudioEngine::countInRemainingMs() const noexcept {
    return mCountInRemainingUs.load(std::memory_order_relaxed) / 1000;
}

float AudioEngine::recordLatencyMs() const noexcept {
    return mRecordLatencyMs.load(std::memory_order_relaxed);
}

long long AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mInputStream && !mRecordThread.joinable()) {
        return 0;
    }

    // Stop any count-in pre-roll / transport and gate off captured samples so
    // nothing new enters the file while we close.
    mRecordGateOpen.store(false, std::memory_order_release);
    mCountingIn.store(false, std::memory_order_release);
    mCountInRemainingUs.store(0, std::memory_order_relaxed);
    pushCommand(CommandType::Pause);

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
    // Samples are discarded while the take is gated (count-in pre-roll).
    if (!mRecordGateOpen.load(std::memory_order_acquire)) {
        return;
    }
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
        mRecordGateOpen.store(false, std::memory_order_release);
        mCountingIn.store(false, std::memory_order_release);
        mCountInRemainingUs.store(0, std::memory_order_relaxed);
    } else {
        mRunning.store(false);
        mPlayingFlag.store(false, std::memory_order_release);
    }
}
