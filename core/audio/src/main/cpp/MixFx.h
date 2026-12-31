#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

// Master-bus and send effects for the Studio engine. Everything here is
// real-time safe after construction: fixed buffers, no locks, no allocation.

// Compact Freeverb-style reverb: 4 damped comb filters + 2 allpass filters per
// channel, slightly detuned right channel for stereo width.
struct StudioReverb {
    static constexpr int kCombs = 4;
    static constexpr int kAllpasses = 2;
    static constexpr int kMaxComb = 1600;
    static constexpr int kMaxAllpass = 640;

    float comb[2][kCombs][kMaxComb]{};
    float allpass[2][kAllpasses][kMaxAllpass]{};
    int combLen[2][kCombs]{};
    int apLen[2][kAllpasses]{};
    int combIdx[2][kCombs]{};
    int apIdx[2][kAllpasses]{};
    float combStore[2][kCombs]{};

    StudioReverb() {
        const int c[kCombs] = {1216, 1294, 1391, 1477};
        const int a[kAllpasses] = {605, 480};
        for (int ch = 0; ch < 2; ++ch) {
            for (int i = 0; i < kCombs; ++i) combLen[ch][i] = c[i] + (ch == 1 ? 23 : 0);
            for (int i = 0; i < kAllpasses; ++i) apLen[ch][i] = a[i] + (ch == 1 ? 17 : 0);
        }
    }

    void process(const float* sendIn, float* io, uint32_t frames) noexcept {
        constexpr float kFeedback = 0.84f;
        constexpr float kDamp = 0.2f;
        for (uint32_t n = 0; n < frames; ++n) {
            const float input = 0.5f * (sendIn[n * 2] + sendIn[n * 2 + 1]) * 0.03f;
            float wet[2] = {0.0f, 0.0f};
            for (int ch = 0; ch < 2; ++ch) {
                float acc = 0.0f;
                for (int i = 0; i < kCombs; ++i) {
                    float& cell = comb[ch][i][combIdx[ch][i]];
                    const float out = cell;
                    combStore[ch][i] = out * (1.0f - kDamp) + combStore[ch][i] * kDamp;
                    cell = input + combStore[ch][i] * kFeedback;
                    if (++combIdx[ch][i] >= combLen[ch][i]) combIdx[ch][i] = 0;
                    acc += out;
                }
                for (int i = 0; i < kAllpasses; ++i) {
                    float& cell = allpass[ch][i][apIdx[ch][i]];
                    const float bufOut = cell;
                    const float out = -acc + bufOut;
                    cell = acc + bufOut * 0.5f;
                    if (++apIdx[ch][i] >= apLen[ch][i]) apIdx[ch][i] = 0;
                    acc = out;
                }
                wet[ch] = acc;
            }
            io[n * 2] += wet[0];
            io[n * 2 + 1] += wet[1];
        }
    }
};

// 350 ms ping-pong echo with a damped feedback path.
struct StudioDelay {
    static constexpr int kBufFrames = 24000;   // 500 ms at 48 kHz
    static constexpr int kDelayFrames = 16800; // 350 ms at 48 kHz
    float bufL[kBufFrames]{};
    float bufR[kBufFrames]{};
    int writeIdx = 0;
    float lpL = 0.0f;
    float lpR = 0.0f;

    void process(const float* sendIn, float* io, uint32_t frames) noexcept {
        constexpr float kFeedback = 0.38f;
        constexpr float kWet = 0.7f;
        constexpr float kDamp = 0.35f;
        for (uint32_t n = 0; n < frames; ++n) {
            const float inMono = 0.5f * (sendIn[n * 2] + sendIn[n * 2 + 1]);
            int readIdx = writeIdx - kDelayFrames;
            if (readIdx < 0) readIdx += kBufFrames;
            const float dL = bufL[readIdx];
            const float dR = bufR[readIdx];
            lpL += kDamp * (dL - lpL);
            lpR += kDamp * (dR - lpR);
            bufL[writeIdx] = inMono + lpR * kFeedback;
            bufR[writeIdx] = dL;
            if (++writeIdx >= kBufFrames) writeIdx = 0;
            io[n * 2] += dL * kWet;
            io[n * 2 + 1] += dR * kWet;
        }
    }
};

// Brickwall peak limiter: instant attack, ~70 ms release. Guarantees the
// output stays under the threshold so nothing hard-clips after the master gain.
// Feed-forward peak compressor used as a per-track insert. Processes fixed
// 32-frame chunks so the log/pow cost stays small with 16 live tracks; the
// detector and the gain reduction in dB are both smoothed with separate
// attack/release times. No makeup gain: the fader stays the level control.
struct StudioCompressor {
    static constexpr int kChunk = 32;
    float envelope = 0.0f; // linear peak detector
    float gainDb = 0.0f;   // current gain reduction in dB (<= 0)

    void reset() noexcept {
        envelope = 0.0f;
        gainDb = 0.0f;
    }

    void process(float* io, uint32_t frames, bool enabled, float thresholdDb,
                 float ratio, float attackMs = 10.0f, float releaseMs = 140.0f,
                 float kneeDb = 0.0f, float makeupDb = 0.0f) noexcept {
        if (!enabled) {
            reset();
            return;
        }
        constexpr float kSampleRate = 48000.0f;
        const float chunkSec = static_cast<float>(kChunk) / kSampleRate;
        const float attack = std::clamp(attackMs, 0.5f, 100.0f);
        const float release = std::clamp(releaseMs, 20.0f, 1000.0f);
        const float knee = std::clamp(kneeDb, 0.0f, 24.0f);
        const float makeup = std::clamp(makeupDb, 0.0f, 24.0f);
        const float envAttack = std::exp(-chunkSec / (attack * 0.001f));
        const float envRelease = std::exp(-chunkSec / (release * 0.001f));
        const float gainAttack = envAttack;
        const float gainRelease = envRelease;
        const float invRatio = 1.0f / std::max(1.0f, ratio);
        for (uint32_t start = 0; start < frames; start += kChunk) {
            const uint32_t n = std::min(static_cast<uint32_t>(kChunk), frames - start);
            float peak = 0.0f;
            for (uint32_t k = 0; k < n; ++k) {
                const size_t i = static_cast<size_t>(start + k) * 2;
                peak = std::max(peak, std::max(std::fabs(io[i]), std::fabs(io[i + 1])));
            }
            const float envCoeff = peak > envelope ? envAttack : envRelease;
            envelope = envCoeff * envelope + (1.0f - envCoeff) * peak;
            const float envDb = 20.0f * std::log10(std::max(envelope, 1e-5f));
            const float over = envDb - thresholdDb;
            float targetDb = 0.0f;
            if (knee <= 0.0f) {
                targetDb = over > 0.0f ? -over * (1.0f - invRatio) : 0.0f;
            } else if (2.0f * over < -knee) {
                targetDb = 0.0f;
            } else if (2.0f * std::fabs(over) <= knee) {
                const float x = over + knee * 0.5f;
                targetDb = -(1.0f - invRatio) * x * x / (2.0f * knee);
            } else {
                targetDb = -over * (1.0f - invRatio);
            }
            const float gainCoeff = targetDb < gainDb ? gainAttack : gainRelease;
            gainDb = gainCoeff * gainDb + (1.0f - gainCoeff) * targetDb;
            const float g = std::pow(10.0f, (gainDb + makeup) / 20.0f);
            for (uint32_t k = 0; k < n; ++k) {
                const size_t i = static_cast<size_t>(start + k) * 2;
                io[i] *= g;
                io[i + 1] *= g;
            }
        }
    }
};

struct StudioLimiter {
    static constexpr float kThreshold = 0.945f;
    static constexpr float kReleaseCoef = 0.9997f;
    static constexpr int kBlock = 512;
    float gain = 1.0f;
    float histL[3] = {0.0f, 0.0f, 0.0f};
    float histR[3] = {0.0f, 0.0f, 0.0f};

    void reset() noexcept {
        gain = 1.0f;
        for (int i = 0; i < 3; ++i) {
            histL[i] = 0.0f;
            histR[i] = 0.0f;
        }
    }

    static float cubic(float p0, float p1, float p2, float p3, float t) noexcept {
        const float t2 = t * t;
        const float t3 = t2 * t;
        return 0.5f * ((2.0f * p1) + (-p0 + p2) * t +
                       (2.0f * p0 - 5.0f * p1 + 4.0f * p2 - p3) * t2 +
                       (-p0 + 3.0f * p1 - 3.0f * p2 + p3) * t3);
    }

    float estimatePeak(float x, float* hist, bool truePeak) noexcept {
        float peak = std::fabs(x);
        if (truePeak) {
            const float p0 = hist[0], p1 = hist[1], p2 = hist[2], p3 = x;
            for (int k = 1; k <= 3; ++k) {
                const float t = static_cast<float>(k) * 0.25f;
                peak = std::max(peak, std::fabs(cubic(p0, p1, p2, p3, t)));
            }
        }
        hist[0] = hist[1];
        hist[1] = hist[2];
        hist[2] = x;
        return peak;
    }

    // Returns the largest gain reduction in dB this block (0 when untouched).
    // True-peak uses causal cubic interpolation between samples; lookahead
    // shapes gain before upcoming peaks inside the block without adding latency.
    float process(float* io, uint32_t frames, bool enabled,
                  float ceiling = kThreshold, float releaseCoef = kReleaseCoef,
                  bool truePeak = true, float lookaheadMs = 2.0f) noexcept {
        if (!enabled) {
            reset();
            return 0.0f;
        }
        const float threshold = std::clamp(ceiling, 0.05f, 1.0f);
        const float release = std::clamp(releaseCoef, 0.5f, 0.99999f);
        const int lookahead = static_cast<int>(std::lround(
            std::clamp(lookaheadMs, 0.0f, 10.0f) * 0.001f * 48000.0f));
        float minGain = 1.0f;
        float desired[kBlock];
        float ahead[kBlock];
        for (uint32_t base = 0; base < frames; base += kBlock) {
            const uint32_t count = std::min(static_cast<uint32_t>(kBlock), frames - base);
            for (uint32_t n = 0; n < count; ++n) {
                const size_t i = static_cast<size_t>(base + n) * 2;
                const float l = io[i];
                const float r = io[i + 1];
                const float peak = std::max(estimatePeak(l, histL, truePeak),
                                            estimatePeak(r, histR, truePeak));
                desired[n] = peak > threshold ? threshold / peak : 1.0f;
            }
            for (uint32_t n = 0; n < count; ++n) {
                float m = desired[n];
                const uint32_t last = std::min<uint32_t>(
                    count, n + 1 + static_cast<uint32_t>(lookahead));
                for (uint32_t k = n + 1; k < last; ++k) {
                    m = std::min(m, desired[k]);
                }
                ahead[n] = m;
            }
            for (uint32_t n = 0; n < count; ++n) {
                const size_t i = static_cast<size_t>(base + n) * 2;
                if (ahead[n] < gain) {
                    gain = ahead[n];
                } else {
                    gain = release * gain + (1.0f - release) * ahead[n];
                }
                io[i] = std::clamp(io[i] * gain, -threshold, threshold);
                io[i + 1] = std::clamp(io[i + 1] * gain, -threshold, threshold);
                minGain = std::min(minGain, gain);
            }
        }
        return minGain < 0.9999f ? -20.0f * std::log10(minGain) : 0.0f;
    }
};

// Per-track de-esser: splits each channel with a one-pole low-pass (~4 kHz; sibilance sits above it),
// tracks the high-band envelope and ducks only the high band when sibilance
// exceeds the threshold. amount 0 = bypass, 1 = full duck to threshold.
// Noise gate / downward expander: opens in ~2 ms above the threshold and
// closes over ~120 ms below it, with 3 dB of hysteresis and a smoothed detector.
// Range sets how far the signal drops when closed (0 dB = no attenuation).
struct StudioGate {
    float env = 0.0f;
    float gain = 1.0f;
    bool open = false;
    int holdCounter = 0;

    void reset() noexcept {
        env = 0.0f;
        gain = 1.0f;
        open = false;
        holdCounter = 0;
    }

    void process(float* io, uint32_t frames, bool enabled, float thresholdDb,
                 float rangeDb, float attackMs = 2.0f, float holdMs = 0.0f,
                 float releaseMs = 120.0f) noexcept {
        if (!enabled) {
            reset();
            return;
        }
        const float threshold = std::pow(10.0f, std::clamp(thresholdDb, -80.0f, 0.0f) / 20.0f);
        const float closedGain = std::pow(10.0f, std::clamp(rangeDb, -80.0f, 0.0f) / 20.0f);
        const float detectorCoef = std::exp(-1.0f / (0.050f * 48000.0f));
        const float attack = std::clamp(attackMs, 0.5f, 50.0f);
        const float releaseTime = std::clamp(releaseMs, 20.0f, 1000.0f);
        const int holdFrames = static_cast<int>(
            std::lround(std::clamp(holdMs, 0.0f, 500.0f) * 0.001f * 48000.0f));
        const float attackCoef = std::exp(-1.0f / (attack * 0.001f * 48000.0f));
        const float releaseCoef = std::exp(-1.0f / (releaseTime * 0.001f * 48000.0f));
        for (uint32_t n = 0; n < frames; ++n) {
            const size_t i = static_cast<size_t>(n) * 2;
            const float peak = std::max(std::fabs(io[i]), std::fabs(io[i + 1]));
            if (peak > env) {
                env = peak;
            } else {
                env = detectorCoef * env + (1.0f - detectorCoef) * peak;
            }
            if (env >= threshold) {
                open = true;
                holdCounter = holdFrames;
            } else if (open) {
                if (holdCounter > 0) {
                    --holdCounter;
                } else if (env < threshold * 0.7079458f) {
                    open = false;
                }
            }
            const float target = open ? 1.0f : closedGain;
            if (target > gain) {
                gain = attackCoef * gain + (1.0f - attackCoef) * target;
            } else {
                gain = releaseCoef * gain + (1.0f - releaseCoef) * target;
            }
            io[i] *= gain;
            io[i + 1] *= gain;
        }
    }
};

class StudioDeEsser {
public:
    void reset() {
        mLowL = 0.0f;
        mLowR = 0.0f;
        mEnvL = 0.0f;
        mEnvR = 0.0f;
    }

    void process(float* stereo, uint32_t frames, float amount) {
        const float a = std::clamp(amount, 0.0f, 1.0f);
        if (a <= 0.0001f || frames == 0) {
            return;
        }
        constexpr float kSplitHz = 4000.0f;
        constexpr float kRate = 48000.0f;
        constexpr float kThreshold = 0.14f; // usable sibilance threshold on the high band
        constexpr float kAttack = 0.35f;
        constexpr float kRelease = 0.9994f; // ~ 35 ms at 48 kHz
        const float lowCoef = 1.0f - std::exp(-6.283185307179586f * kSplitHz / kRate);
        for (uint32_t n = 0; n < frames; ++n) {
            const float l = stereo[n * 2];
            const float r = stereo[n * 2 + 1];
            mLowL += lowCoef * (l - mLowL);
            mLowR += lowCoef * (r - mLowR);
            const float highL = l - mLowL;
            const float highR = r - mLowR;
            const float absL = std::fabs(highL);
            const float absR = std::fabs(highR);
            mEnvL = absL > mEnvL ? mEnvL + kAttack * (absL - mEnvL) : mEnvL * kRelease;
            mEnvR = absR > mEnvR ? mEnvR + kAttack * (absR - mEnvR) : mEnvR * kRelease;
            const float gL = mEnvL > kThreshold
                                 ? 1.0f - a * std::min(1.0f, (mEnvL - kThreshold) / mEnvL)
                                 : 1.0f;
            const float gR = mEnvR > kThreshold
                                 ? 1.0f - a * std::min(1.0f, (mEnvR - kThreshold) / mEnvR)
                                 : 1.0f;
            stereo[n * 2] = mLowL + highL * gL;
            stereo[n * 2 + 1] = mLowR + highR * gR;
        }
    }

private:
    float mLowL = 0.0f;
    float mLowR = 0.0f;
    float mEnvL = 0.0f;
    float mEnvR = 0.0f;
};

// Per-render-context effect state (render thread owns one, export owns one).
struct MixState {
    StudioReverb reverb;
    StudioDelay delay;
    StudioLimiter limiter;
};
