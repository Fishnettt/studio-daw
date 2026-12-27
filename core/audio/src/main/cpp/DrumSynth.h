#pragma once

// Deterministic, allocation-free drum synthesis for the Beat sequencer.
// Every hit is rendered once on the control thread (Timeline build) into a
// mono float buffer and mixed sample-accurately by the render thread. No
// samples are shipped with the app: all three kits are generated from
// oscillators and seeded noise so they stay tiny and license-free.

#include <algorithm>
#include <cmath>
#include <cstdint>

namespace studio {
namespace drums {

constexpr int kSoundCount = 8;
constexpr int kKitCount = 3;
constexpr int kRate = 48000;
constexpr int kMaxHitFrames = 48000;
constexpr double kPi = 3.14159265358979323846;

enum Sound : int {
    Kick = 0,
    Snare = 1,
    Clap = 2,
    ClosedHat = 3,
    OpenHat = 4,
    LowTom = 5,
    HighTom = 6,
    Rim = 7,
};

inline const char* soundName(int s) {
    static const char* kNames[kSoundCount] = {"KICK", "SNARE", "CLAP", "CH",
                                              "OH",   "LTOM",  "HTOM", "RIM"};
    return kNames[(s < 0 || s >= kSoundCount) ? 0 : s];
}

inline const char* kitName(int k) {
    static const char* kNames[kKitCount] = {"SUB", "PUNCH", "ROOM"};
    return kNames[(k < 0 || k >= kKitCount) ? 0 : k];
}

// Constant-power stereo position for each drum sound (-1 left .. +1 right).
inline float soundPan(int s) {
    static const float kPan[kSoundCount] = {0.0f, 0.0f, 0.06f, 0.22f,
                                            0.22f, -0.18f, 0.18f, -0.12f};
    return kPan[(s < 0 || s >= kSoundCount) ? 0 : s];
}

inline float soundLevel(int s) {
    static const float kLevel[kSoundCount] = {1.0f, 0.78f, 0.62f, 0.42f,
                                              0.38f, 0.7f, 0.7f, 0.5f};
    return kLevel[(s < 0 || s >= kSoundCount) ? 0 : s];
}

namespace detail {

struct Noise {
    uint32_t state;
    explicit Noise(uint32_t seed) : state(seed ? seed : 1u) {}
    float next() {
        state ^= state << 13;
        state ^= state >> 17;
        state ^= state << 5;
        return static_cast<float>(static_cast<int32_t>(state)) * (1.0f / 2147483648.0f);
    }
};

struct OnePole {
    float z = 0.0f;
    float lp(float x, float cutoff) {
        const float a = 1.0f - std::exp(-2.0f * static_cast<float>(kPi) * cutoff /
                                        static_cast<float>(kRate));
        z += a * (x - z);
        return z;
    }
    float hp(float x, float cutoff) { return x - lp(x, cutoff); }
};

inline float softClip(float x, float drive) {
    const float d = std::max(1.0f, drive);
    return std::clamp(std::tanh(x * d) / std::tanh(d), -1.0f, 1.0f);
}

} // namespace detail

// Renders one hit of [sound] from [kit] into out (mono), returning the number
// of frames written. Output is deterministic for the same (kit, sound).
inline int renderHit(int kit, int sound, float* out, int maxFrames) {
    if (!out || maxFrames <= 0) {
        return 0;
    }
    kit = std::clamp(kit, 0, kKitCount - 1);
    sound = std::clamp(sound, 0, kSoundCount - 1);
    auto put = [&](int i, float v, int frames) {
        if (i < frames && i < maxFrames) {
            out[i] = v;
        }
    };
    const float sr = static_cast<float>(kRate);
    const float level = soundLevel(sound);
    const uint32_t seed = static_cast<uint32_t>(kit * 977 + sound * 131 + 7);
    detail::Noise noise(seed);
    int frames = 0;

    auto synthTone = [&](float f0, float f1, float pitchDecay, float ampDecay,
                         float click, float drive, float seconds) {
        frames = std::min(maxFrames, static_cast<int>(seconds * sr));
        detail::OnePole clickHp;
        double phase = 0.0;
        for (int i = 0; i < frames; ++i) {
            const float t = static_cast<float>(i) / sr;
            const float freq = f1 + (f0 - f1) * std::exp(-t / pitchDecay);
            phase += 2.0 * kPi * static_cast<double>(freq) / static_cast<double>(sr);
            float x = static_cast<float>(std::sin(phase)) * std::exp(-t / ampDecay);
            if (click > 0.0f) {
                x += clickHp.hp(noise.next(), 900.0f) * std::exp(-t / 0.004f) * click;
            }
            put(i, detail::softClip(x, drive) * level, frames);
        }
    };

    switch (sound) {
    case Kick: {
        if (kit == 0) {
            synthTone(118.0f, 43.0f, 0.045f, 0.40f, 0.25f, 1.5f, 0.85f);
        } else if (kit == 1) {
            synthTone(185.0f, 52.0f, 0.028f, 0.20f, 0.65f, 2.2f, 0.42f);
        } else {
            synthTone(140.0f, 47.0f, 0.040f, 0.30f, 0.40f, 1.3f, 0.65f);
        }
        break;
    }
    case LowTom: {
        if (kit == 0) {
            synthTone(120.0f, 68.0f, 0.040f, 0.26f, 0.20f, 1.2f, 0.65f);
        } else if (kit == 1) {
            synthTone(135.0f, 75.0f, 0.032f, 0.20f, 0.25f, 1.6f, 0.50f);
        } else {
            synthTone(112.0f, 64.0f, 0.045f, 0.33f, 0.18f, 1.1f, 0.80f);
        }
        break;
    }
    case HighTom: {
        if (kit == 0) {
            synthTone(195.0f, 118.0f, 0.036f, 0.19f, 0.20f, 1.2f, 0.45f);
        } else if (kit == 1) {
            synthTone(215.0f, 130.0f, 0.028f, 0.15f, 0.25f, 1.6f, 0.36f);
        } else {
            synthTone(185.0f, 110.0f, 0.040f, 0.24f, 0.18f, 1.1f, 0.55f);
        }
        break;
    }
    case Snare: {
        const float toneFreq = kit == 0 ? 170.0f : kit == 1 ? 200.0f : 188.0f;
        const float toneAmt = kit == 1 ? 0.52f : 0.45f;
        const float decay = kit == 0 ? 0.15f : kit == 1 ? 0.11f : 0.22f;
        const float drive = kit == 0 ? 1.3f : kit == 1 ? 1.9f : 1.1f;
        const float seconds = kit == 1 ? 0.30f : kit == 0 ? 0.40f : 0.55f;
        frames = std::min(maxFrames, static_cast<int>(seconds * sr));
        detail::OnePole hp;
        detail::OnePole lp;
        for (int i = 0; i < frames; ++i) {
            const float t = static_cast<float>(i) / sr;
            const float tone = std::sin(2.0f * static_cast<float>(kPi) * toneFreq * t) *
                               std::exp(-t / 0.055f) * toneAmt;
            float n = hp.hp(noise.next(), 400.0f);
            n = lp.lp(n, 6500.0f);
            const float body = n * std::exp(-t / decay);
            put(i, detail::softClip(tone + body * 0.85f, drive) * level, frames);
        }
        break;
    }
    case Clap: {
        const float tail = kit == 0 ? 0.09f : kit == 1 ? 0.07f : 0.14f;
        const float seconds = kit == 0 ? 0.35f : kit == 1 ? 0.28f : 0.48f;
        const float drive = kit == 1 ? 1.8f : 1.2f;
        frames = std::min(maxFrames, static_cast<int>(seconds * sr));
        detail::OnePole hp;
        detail::OnePole lp;
        const float bursts[4] = {0.0f, 0.010f, 0.021f, 0.032f};
        for (int i = 0; i < frames; ++i) {
            const float t = static_cast<float>(i) / sr;
            float env = 0.0f;
            for (float b : bursts) {
                if (t >= b) {
                    env += std::exp(-(t - b) / 0.009f);
                }
            }
            if (t >= bursts[3]) {
                env += 0.55f * std::exp(-(t - bursts[3]) / tail);
            }
            float n = hp.hp(noise.next(), 550.0f);
            n = lp.lp(n, 4200.0f);
            put(i, detail::softClip(n * env * 0.9f, drive) * level, frames);
        }
        break;
    }
    case ClosedHat:
    case OpenHat: {
        const bool open = sound == OpenHat;
        const float decay = open ? (kit == 0 ? 0.26f : kit == 1 ? 0.19f : 0.38f)
                                 : (kit == 0 ? 0.032f : kit == 1 ? 0.024f : 0.050f);
        const float seconds = open ? (kit == 0 ? 0.75f : kit == 1 ? 0.55f : 0.95f)
                                   : (kit == 0 ? 0.12f : kit == 1 ? 0.09f : 0.16f);
        const float cutoff = kit == 0 ? 5500.0f : kit == 1 ? 6200.0f : 4800.0f;
        frames = std::min(maxFrames, static_cast<int>(seconds * sr));
        detail::OnePole hp1;
        detail::OnePole hp2;
        for (int i = 0; i < frames; ++i) {
            const float t = static_cast<float>(i) / sr;
            float n = hp1.hp(noise.next(), cutoff);
            n = hp2.hp(n, cutoff);
            float env = std::exp(-t / decay);
            if (i < 48) {
                env *= static_cast<float>(i) / 48.0f;
            }
            put(i, std::clamp(n * env * 0.9f, -1.0f, 1.0f) * level, frames);
        }
        break;
    }
    case Rim:
    default: {
        const float f = kit == 0 ? 1650.0f : kit == 1 ? 1780.0f : 1620.0f;
        frames = std::min(maxFrames, static_cast<int>(0.085f * sr));
        detail::OnePole hp;
        for (int i = 0; i < frames; ++i) {
            const float t = static_cast<float>(i) / sr;
            const float a = std::sin(2.0f * static_cast<float>(kPi) * f * t) *
                            std::exp(-t / 0.009f);
            const float b = std::sin(2.0f * static_cast<float>(kPi) * f * 1.48f * t) *
                            std::exp(-t / 0.006f) * 0.35f;
            const float click = hp.hp(noise.next(), 1500.0f) * std::exp(-t / 0.003f) * 0.5f;
            put(i, std::clamp((a + b + click) * 1.2f, -1.0f, 1.0f) * level, frames);
        }
        break;
    }
    }

    // Smooth half-cosine release over the second half of the hit so it
    // always lands on true silence (no clicks, no abrupt cut-off).
    const int fade = frames / 2;
    for (int i = 0; i < fade; ++i) {
        const int idx = frames - fade + i;
        const float u = static_cast<float>(i) / static_cast<float>(fade);
        out[idx] *= 0.5f * (1.0f + std::cos(static_cast<float>(kPi) * u));
    }
    return frames;
}

} // namespace drums
} // namespace studio
