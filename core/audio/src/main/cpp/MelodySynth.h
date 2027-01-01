#pragma once

// Small built-in melody synth voices for the Beat tab piano roll. Pure math,
// header-only, so the host WAV test can verify the oscillators and envelopes.
// Voices: 0 SUB (sine stack, plays one octave below written pitch), 1 PLUCK
// (polyBLEP saw), 2 KEYS (soft sine stack). Every note is stateless: its phase
// is derived from absolute time, so rendering block by block is continuous.

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace studio {
namespace melody {

constexpr int kSynthSub = 0;
constexpr int kSynthPluck = 1;
constexpr int kSynthKeys = 2;
constexpr int kSynthCount = 3;

constexpr double kRate = 48000.0;

inline double midiToFreq(int pitch) noexcept {
    return 440.0 * std::pow(2.0, (static_cast<double>(pitch) - 69.0) / 12.0);
}

inline int releaseFrames(int synth) noexcept {
    switch (synth) {
        case kSynthSub:
            return 4320;   // 90 ms
        case kSynthPluck:
            return 7680;   // 160 ms
        default:
            return 10560;  // 220 ms
    }
}

inline int maxReleaseFrames() noexcept { return 10560; }

inline double polyBlep(double t, double dt) noexcept {
    if (dt <= 0.0) return 0.0;
    if (t < dt) {
        t /= dt;
        return t + t - t * t - 1.0;
    }
    if (t > 1.0 - dt) {
        t = (t - 1.0) / dt;
        return t * t + t + t + 1.0;
    }
    return 0.0;
}

// Adds one note into a stereo interleaved buffer whose first frame is
// [blockStart]. [noteStart] and [noteEnd] are absolute frames on the same
// basis as blockStart. Velocity is 0..1 (caller already applies pattern gain
// if desired). Output is softly clamped to [-1, 1].
inline void renderNote(float* dst, uint32_t frames, int64_t blockStart,
                       double noteStart, double noteEnd, int midiPitch,
                       float velocity, int synth) noexcept {
    if (dst == nullptr || frames == 0 || velocity <= 0.0f) return;
    if (synth < 0 || synth >= kSynthCount) synth = kSynthSub;
    const int64_t gateStart = static_cast<int64_t>(std::llround(noteStart));
    int64_t gateEnd = static_cast<int64_t>(std::llround(noteEnd));
    if (gateEnd <= gateStart) gateEnd = gateStart + 1;
    const int rel = releaseFrames(synth);
    const int64_t soundEnd = gateEnd + rel;
    const int64_t blockEnd = blockStart + static_cast<int64_t>(frames);
    const int64_t from = std::max(blockStart, gateStart);
    const int64_t to = std::min(blockEnd, soundEnd);
    if (from >= to) return;

    const double written = midiToFreq(std::clamp(midiPitch, 0, 127));
    const double freq = synth == kSynthSub ? written * 0.5 : written;
    const double dt = freq / kRate;
    double attack = 0.006;
    double decay = 0.18;
    double sustain = 0.72;
    double release = 0.09;
    double amp = 0.46;
    if (synth == kSynthPluck) {
        attack = 0.004;
        decay = 0.12;
        sustain = 0.22;
        release = 0.16;
        amp = 0.38;
    } else if (synth == kSynthKeys) {
        attack = 0.012;
        decay = 0.35;
        sustain = 0.62;
        release = 0.22;
        amp = 0.36;
    }
    const double relSec = static_cast<double>(rel) / kRate;
    constexpr double kTwoPi = 6.28318530717958647692;
    constexpr double kCenter = 0.70710678;
    const double vel = static_cast<double>(std::clamp(velocity, 0.0f, 2.0f));

    for (int64_t fr = from; fr < to; ++fr) {
        const double t = static_cast<double>(fr - gateStart) / kRate;
        double env;
        if (t < attack) {
            env = t / attack;
        } else {
            const double intoDecay = t - attack;
            if (intoDecay < decay) {
                env = 1.0 - (1.0 - sustain) * (intoDecay / decay);
            } else {
                env = sustain;
            }
            if (fr > gateEnd) {
                const double relT = static_cast<double>(fr - gateEnd) / kRate;
                env *= std::max(0.0, 1.0 - relT / relSec);
            }
        }
        if (env <= 0.0) continue;
        double osc;
        if (synth == kSynthPluck) {
            const double ph = freq * t - std::floor(freq * t);
            osc = 2.0 * ph - 1.0 - polyBlep(ph, dt);
        } else if (synth == kSynthKeys) {
            const double x = kTwoPi * freq * t;
            osc = (std::sin(x) + 0.35 * std::sin(2.0 * x) + 0.15 * std::sin(3.0 * x)) / 1.5;
        } else {
            const double x = kTwoPi * freq * t;
            osc = (std::sin(x) + 0.24 * std::sin(2.0 * x) + 0.07 * std::sin(3.0 * x)) / 1.31;
        }
        const float value = static_cast<float>(osc * env * vel * amp * kCenter);
        const std::size_t idx = static_cast<std::size_t>(fr - blockStart) * 2;
        dst[idx] = std::clamp(dst[idx] + value, -1.0f, 1.0f);
        dst[idx + 1] = std::clamp(dst[idx + 1] + value, -1.0f, 1.0f);
    }
}

} // namespace melody
} // namespace studio
