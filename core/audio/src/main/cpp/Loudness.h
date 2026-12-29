#pragma once

// Offline loudness measurement for the mastering dialog.
//
// Integrated loudness follows ITU-R BS.1770-4 / EBU R128: K-weighting with the
// standard 48 kHz pre-filter (high shelf) and RLB high-pass, 400 ms blocks
// with 100 ms hop, -70 LUFS absolute gate and -10 LU relative gate. Sample
// peak is the raw decoded peak; true peak is estimated with 4x cubic
// (Catmull-Rom) interpolation between decoded 48 kHz samples.

#include "WavReader.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <string>
#include <vector>

namespace studio {

struct LoudnessResult {
    double integratedLufs = -70.0;
    double truePeakDb = -120.0;
    double samplePeakDb = -120.0;
    double durationMs = 0.0;
    bool ok = false;
};

namespace loudness_detail {

struct Biquad {
    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a1 = 0.0, a2 = 0.0;
    double z1 = 0.0, z2 = 0.0;

    void reset() noexcept {
        z1 = 0.0;
        z2 = 0.0;
    }

    inline double process(double x) noexcept {
        const double y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

struct KWeight {
    Biquad shelf;
    Biquad highpass;

    KWeight() noexcept {
        // ITU-R BS.1770-4 coefficients for 48 kHz.
        shelf.b0 = 1.53512485958697;
        shelf.b1 = -2.69169618940638;
        shelf.b2 = 1.19839281085285;
        shelf.a1 = -1.69065929318241;
        shelf.a2 = 0.73248077421585;
        highpass.b0 = 1.0;
        highpass.b1 = -2.0;
        highpass.b2 = 1.0;
        highpass.a1 = -1.99004745483398;
        highpass.a2 = 0.99007225036621;
    }

    void reset() noexcept {
        shelf.reset();
        highpass.reset();
    }

    inline double process(double x) noexcept {
        return highpass.process(shelf.process(x));
    }
};

struct TruePeakChannel {
    double h0 = 0.0, h1 = 0.0, h2 = 0.0;
    double peak = 0.0;

    inline void push(double x) noexcept {
        const double p0 = h0, p1 = h1, p2 = h2, p3 = x;
        for (int s = 1; s <= 3; ++s) {
            const double t = 0.25 * s;
            const double t2 = t * t;
            const double t3 = t2 * t;
            const double y = 0.5 * (2.0 * p1 + (-p0 + p2) * t +
                                    (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 +
                                    (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3);
            peak = std::max(peak, std::fabs(y));
        }
        peak = std::max(peak, std::fabs(p2));
        h0 = h1;
        h1 = h2;
        h2 = x;
    }
};

inline double toDb(double linear) noexcept {
    return linear > 1e-12 ? 20.0 * std::log10(linear) : -120.0;
}

} // namespace loudness_detail

inline bool measureWavLoudness(const std::string& path, LoudnessResult* out) {
    using namespace loudness_detail;
    if (out == nullptr) {
        return false;
    }
    *out = LoudnessResult{};
    WavReader reader;
    if (!reader.open(path) || reader.frames() == 0 || reader.sampleRate() == 0) {
        return false;
    }
    const double exactFrames =
        static_cast<double>(reader.frames()) * 48000.0 / static_cast<double>(reader.sampleRate());
    const int64_t totalFrames = static_cast<int64_t>(std::llround(exactFrames));
    if (totalFrames <= 0) {
        return false;
    }

    constexpr int kBlock = 19200; // 400 ms at 48 kHz
    constexpr int kHop = 4800;    // 100 ms at 48 kHz
    constexpr double kAbsGate = -70.0;

    KWeight kL;
    KWeight kR;
    TruePeakChannel tpL;
    TruePeakChannel tpR;
    std::vector<double> ring(static_cast<size_t>(kBlock), 0.0);
    int ringPos = 0;
    double rollingEnergy = 0.0;
    double totalEnergy = 0.0;
    double samplePeak = 0.0;
    int64_t frameCount = 0;
    std::vector<double> blocks; // mean square per 400 ms block
    blocks.reserve(static_cast<size_t>(totalFrames / kHop) + 4);

    std::vector<float> chunk(4096 * 2, 0.0f);
    int64_t pos = 0;
    while (pos < totalFrames) {
        const uint32_t n = static_cast<uint32_t>(std::min<int64_t>(4096, totalFrames - pos));
        std::fill(chunk.begin(), chunk.begin() + static_cast<size_t>(n) * 2, 0.0f);
        reader.mixInto(pos, n, chunk.data(), 0, 1.0f, 1.0f);
        for (uint32_t i = 0; i < n; ++i) {
            const double l = static_cast<double>(chunk[2 * i]);
            const double r = static_cast<double>(chunk[2 * i + 1]);
            samplePeak = std::max(samplePeak, std::max(std::fabs(l), std::fabs(r)));
            tpL.push(l);
            tpR.push(r);
            const double kl = kL.process(l);
            const double kr = kR.process(r);
            const double e = kl * kl + kr * kr;
            totalEnergy += e;
            rollingEnergy += e - ring[static_cast<size_t>(ringPos)];
            ring[static_cast<size_t>(ringPos)] = e;
            ringPos = (ringPos + 1) % kBlock;
            ++frameCount;
            if (frameCount >= kBlock && ((frameCount - kBlock) % kHop) == 0) {
                blocks.push_back(rollingEnergy / static_cast<double>(kBlock));
            }
        }
        pos += n;
    }

    double integrated = -70.0;
    if (blocks.empty()) {
        // Shorter than one gating block: ungated measurement of the whole file.
        const double mean = totalEnergy / static_cast<double>(frameCount);
        integrated = mean > 0.0 ? -0.691 + 10.0 * std::log10(mean) : -70.0;
    } else {
        double absSum = 0.0;
        int absCount = 0;
        for (double e : blocks) {
            if (e <= 0.0) {
                continue;
            }
            const double l = -0.691 + 10.0 * std::log10(e);
            if (l > kAbsGate) {
                absSum += e;
                ++absCount;
            }
        }
        if (absCount > 0) {
            const double relGate = -0.691 + 10.0 * std::log10(absSum / absCount) - 10.0;
            double relSum = 0.0;
            int relCount = 0;
            for (double e : blocks) {
                if (e <= 0.0) {
                    continue;
                }
                const double l = -0.691 + 10.0 * std::log10(e);
                if (l > kAbsGate && l > relGate) {
                    relSum += e;
                    ++relCount;
                }
            }
            if (relCount > 0) {
                integrated = -0.691 + 10.0 * std::log10(relSum / relCount);
            }
        }
    }

    out->integratedLufs = integrated;
    out->samplePeakDb = toDb(samplePeak);
    out->truePeakDb = toDb(std::max(samplePeak, std::max(tpL.peak, tpR.peak)));
    out->durationMs = static_cast<double>(totalFrames) / 48.0;
    out->ok = true;
    return true;
}

} // namespace studio
