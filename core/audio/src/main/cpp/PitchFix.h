#pragma once

// Offline monophonic pitch correction ("Tune") for a clip WAV file.
//
// Analysis runs on a 16 kHz mono downmix (YIN-style cumulative-mean
// normalized difference, harp 80-1000 Hz); synthesis streams the source at
// 48 kHz through a time-preserving dual-grain Hann overlap-add with a
// time-varying pitch ratio (grain 2048, hop 1024), so playback length stays
// identical while voiced frames snap toward the nearest note. Only small
// corrections are attempted (max +-200 cents, and chromatic snapping is
// always within +-50 cents), which keeps formant/grain artifacts mild.
//
// Deterministic and file-based: used on a worker thread while editing, never
// from the real-time audio callback.

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <string>
#include <vector>

#include "WavReader.h"
#include "WavWriter.h"

namespace studio {

struct TuneResult {
    int64_t frames = 0;
    int voicedFrames = 0;
    int shiftedFrames = 0;
    float avgAbsCents = 0.0f;
};

inline bool tuneWavFile(const std::string& inPath,
                        const std::string& outPath,
                        float strength,
                        int rootPc,
                        int scaleId,
                        TuneResult* result) {
    constexpr int kOutRate = 48000;
    constexpr int kAnaRate = 16000;
    constexpr int kHop = 320;      // 20 ms at 16 kHz
    constexpr int kWin = 512;      // 32 ms analysis window
    constexpr int kMinLag = 16;    // 1000 Hz
    constexpr int kMaxLag = 200;   // 80 Hz
    const float strengthClamped = std::clamp(strength, 0.0f, 1.0f);
    rootPc = ((rootPc % 12) + 12) % 12;
    if (scaleId < 0 || scaleId > 2) {
        scaleId = 0;
    }

    WavReader reader;
    if (!reader.open(inPath) || reader.frames() == 0) {
        return false;
    }
    const double exactFrames =
        static_cast<double>(reader.frames()) * kOutRate / static_cast<double>(reader.sampleRate());
    const int64_t totalOut = static_cast<int64_t>(std::llround(exactFrames));
    if (totalOut <= 0) {
        return false;
    }

    // --- Pass 1: decode to a 16 kHz mono analysis signal (3:1 box decimation).
    std::vector<float> mono;
    mono.reserve(static_cast<size_t>(totalOut / 3) + 16);
    std::vector<float> chunk(48000 * 2, 0.0f);
    int64_t pos = 0;
    while (pos < totalOut) {
        const uint32_t n = static_cast<uint32_t>(std::min<int64_t>(48000, totalOut - pos));
        std::fill(chunk.begin(), chunk.begin() + static_cast<size_t>(n) * 2, 0.0f);
        reader.mixInto(pos, n, chunk.data(), 0, 1.0f, 1.0f);
        uint32_t i = 0;
        for (; i + 2 < n; i += 3) {
            const float m0 = (chunk[2 * i] + chunk[2 * i + 1]) * 0.5f;
            const float m1 = (chunk[2 * (i + 1)] + chunk[2 * (i + 1) + 1]) * 0.5f;
            const float m2 = (chunk[2 * (i + 2)] + chunk[2 * (i + 2) + 1]) * 0.5f;
            mono.push_back((m0 + m1 + m2) / 3.0f);
        }
        if (i < n) {
            float sum = 0.0f;
            const uint32_t left = n - i;
            for (; i < n; ++i) {
                sum += (chunk[2 * i] + chunk[2 * i + 1]) * 0.5f;
            }
            mono.push_back(sum / static_cast<float>(left));
        }
        pos += n;
    }
    const size_t realMono = mono.size();
    const size_t pad = static_cast<size_t>(kHop + kWin + kMaxLag + 4);
    mono.resize(realMono + pad, 0.0f);
    const int nFrames = static_cast<int>(realMono / kHop) + 1;

    auto allowed = [&](int pc) {
        pc = ((pc % 12) + 12) % 12;
        if (scaleId == 0) {
            return true;
        }
        const int rel = ((pc - rootPc) % 12 + 12) % 12;
        if (scaleId == 1) {
            return rel == 0 || rel == 2 || rel == 4 || rel == 5 || rel == 7 || rel == 9 || rel == 11;
        }
        return rel == 0 || rel == 2 || rel == 3 || rel == 5 || rel == 7 || rel == 8 || rel == 10;
    };

    // --- Pass 2: pitch detection + note snapping per 20 ms frame.
    std::vector<float> rawCents(static_cast<size_t>(nFrames), 0.0f);
    std::vector<float> period48(static_cast<size_t>(nFrames), 0.0f);
    std::vector<uint8_t> voiced(static_cast<size_t>(nFrames), 0);
    int voicedCount = 0;
    int shiftedCount = 0;
    double absCentsSum = 0.0;
    std::vector<double> d(kMaxLag + 2, 0.0);
    std::vector<double> dp(kMaxLag + 2, 1.0);
    for (int f = 0; f < nFrames; ++f) {
        const float* x = mono.data() + static_cast<size_t>(f) * kHop;
        double energy = 0.0;
        for (int i = 0; i < kWin; ++i) {
            energy += static_cast<double>(x[i]) * x[i];
        }
        const double rms = std::sqrt(energy / kWin);
        if (rms < 0.006) {
            continue;
        }
        for (int tau = 1; tau <= kMaxLag + 1; ++tau) {
            double sum = 0.0;
            const float* y = x + tau;
            for (int i = 0; i < kWin; ++i) {
                const double diff = static_cast<double>(x[i]) - static_cast<double>(y[i]);
                sum += diff * diff;
            }
            d[tau] = sum;
        }
        double running = 0.0;
        dp[0] = 1.0;
        for (int tau = 1; tau <= kMaxLag + 1; ++tau) {
            running += d[tau];
            dp[tau] = running > 1e-12 ? d[tau] * tau / running : 1.0;
        }
        int bestTau = -1;
        double bestVal = 1e9;
        for (int tau = kMinLag + 1; tau < kMaxLag; ++tau) {
            if (dp[tau] <= dp[tau - 1] && dp[tau] <= dp[tau + 1] && dp[tau] < 0.35) {
                bestTau = tau;
                bestVal = dp[tau];
                break;
            }
            if (dp[tau] < bestVal) {
                bestVal = dp[tau];
                bestTau = tau;
            }
        }
        if (bestTau < kMinLag || bestVal > 0.35) {
            continue;
        }
        const double denom = dp[bestTau - 1] - 2.0 * dp[bestTau] + dp[bestTau + 1];
        double adjust = 0.0;
        if (denom > 1e-12) {
            adjust = 0.5 * (dp[bestTau - 1] - dp[bestTau + 1]) / denom;
        }
        adjust = std::clamp(adjust, -1.0, 1.0);
        const double tauRef = static_cast<double>(bestTau) + adjust;
        if (tauRef <= 0.0) {
            continue;
        }
        const double f0 = static_cast<double>(kAnaRate) / tauRef;
        if (f0 < 70.0 || f0 > 1100.0) {
            continue;
        }
        const double midi = 69.0 + 12.0 * std::log2(f0 / 440.0);
        const int base = static_cast<int>(std::floor(midi));
        double bestDiff = 1e9;
        int target = base;
        for (int cand = base - 4; cand <= base + 4; ++cand) {
            if (!allowed(cand)) {
                continue;
            }
            const double diff = std::fabs(static_cast<double>(cand) - midi);
            if (diff < bestDiff) {
                bestDiff = diff;
                target = cand;
            }
        }
        double cents = (static_cast<double>(target) - midi) * 100.0 * strengthClamped;
        cents = std::clamp(cents, -200.0, 200.0);
        voiced[static_cast<size_t>(f)] = 1;
        rawCents[static_cast<size_t>(f)] = static_cast<float>(cents);
        period48[static_cast<size_t>(f)] = static_cast<float>(48000.0 / f0);
        ++voicedCount;
        if (std::fabs(cents) >= 1.0) {
            ++shiftedCount;
        }
        absCentsSum += std::fabs(cents);
    }

    // Median-3 smoothing of the correction curve to soften octave/frame jumps.
    std::vector<float> centsCurve(static_cast<size_t>(nFrames), 0.0f);
    for (int f = 0; f < nFrames; ++f) {
        const float a = rawCents[static_cast<size_t>(std::max(0, f - 1))];
        const float b = rawCents[static_cast<size_t>(f)];
        const float c = rawCents[static_cast<size_t>(std::min(nFrames - 1, f + 1))];
        centsCurve[static_cast<size_t>(f)] = std::max(std::min(a, b), std::min(std::max(a, b), c));
    }

    // Frame f window starts at f*kHop (16 kHz) and is centred kWin/2 later;
    // convert that centre to 48 kHz output frames at grain-lookup time.
    auto shiftAtFrame = [&](double frame48) {
        const double centre16 = frame48 / 3.0;
        const double fi = (centre16 - kWin * 0.5) / static_cast<double>(kHop);
        if (fi <= 0.0) {
            return centsCurve[0];
        }
        if (fi >= static_cast<double>(nFrames - 1)) {
            return centsCurve.back();
        }
        const int i = static_cast<int>(fi);
        const double frac = fi - static_cast<double>(i);
        return static_cast<float>(
            centsCurve[static_cast<size_t>(i)] * (1.0 - frac) +
            centsCurve[static_cast<size_t>(i + 1)] * frac);
    };
    // Detected source period (in 48 kHz frames) at a grain centre; 0 = unvoiced.
    auto periodAtFrame = [&](double frame48) {
        const double centre16 = frame48 / 3.0;
        const double fi = (centre16 - kWin * 0.5) / static_cast<double>(kHop);
        if (fi <= 0.0) {
            return static_cast<double>(period48[0]);
        }
        if (fi >= static_cast<double>(nFrames - 1)) {
            return static_cast<double>(period48.back());
        }
        const int i = static_cast<int>(fi);
        const double frac = fi - static_cast<double>(i);
        return static_cast<double>(period48[static_cast<size_t>(i)]) * (1.0 - frac) +
               static_cast<double>(period48[static_cast<size_t>(i + 1)]) * frac;
    };

    // --- Pass 3: streaming dual-grain Hann pitch shifter at 48 kHz.
    WavWriter writer;
    if (!writer.open(outPath, kOutRate, 2, 24)) {
        return false;
    }
    constexpr int kGrain = 2048;
    constexpr int kOutHop = 1024;
    std::vector<float> hann(kGrain);
    for (int i = 0; i < kGrain; ++i) {
        hann[i] = 0.5f * (1.0f - std::cos(6.283185307179586f * static_cast<float>(i) /
                                           static_cast<float>(kGrain)));
    }
    std::vector<float> pending(static_cast<size_t>(kGrain) * 2, 0.0f);
    std::vector<float> raw;
    int64_t outPos = 0;
    int64_t g = 0;
    bool wroteOk = true;
    // PSOLA-style phase tracking: each grain's source centre is the previous
    // centre advanced by hop * previous ratio (so consecutive grains stay
    // phase-coherent) wrapped by an integer number of detected pitch periods
    // so it stays anchored near the grain's output time (no timing drift).
    double prevSrcCentre = 0.0;
    double prevRatio = 1.0;
    bool hasPrevGrain = false;
    while (outPos < totalOut && wroteOk) {
        const double centre = static_cast<double>(g) * kOutHop + kOutHop;
        const double cents = static_cast<double>(shiftAtFrame(centre));
        const double ratio = std::pow(2.0, cents / 1200.0);
        double srcCentre;
        if (!hasPrevGrain) {
            srcCentre = centre;
        } else {
            const double desired = prevSrcCentre + kOutHop * prevRatio;
            const double period = periodAtFrame(centre);
            if (period > 2.0) {
                const double wraps = std::round((desired - centre) / period);
                srcCentre = desired - wraps * period;
            } else {
                srcCentre = centre;
            }
        }
        prevSrcCentre = srcCentre;
        prevRatio = ratio;
        hasPrevGrain = true;
        const double first = srcCentre - kOutHop * ratio;
        const double last = srcCentre + kOutHop * ratio;
        int64_t readStart = static_cast<int64_t>(std::floor(first)) - 1;
        if (readStart < 0) {
            readStart = 0;
        }
        int64_t readEnd = static_cast<int64_t>(std::ceil(last)) + 2;
        if (readEnd > totalOut) {
            readEnd = totalOut;
        }
        const int64_t readCount = readEnd > readStart ? readEnd - readStart : 0;
        raw.assign(static_cast<size_t>(readCount) * 2, 0.0f);
        if (readCount > 0) {
            reader.mixInto(readStart, static_cast<uint32_t>(readCount), raw.data(), 0, 1.0f, 1.0f);
        }
        if (readCount > 1) {
            for (int u = 0; u < kGrain; ++u) {
                const double p = srcCentre + (static_cast<double>(u) - kOutHop) * ratio;
                if (p < static_cast<double>(readStart) || p > static_cast<double>(readEnd - 1)) {
                    continue;
                }
                const double rel = p - static_cast<double>(readStart);
                const size_t i0 = static_cast<size_t>(rel);
                if (i0 + 1 >= static_cast<size_t>(readCount)) {
                    continue;
                }
                const float frac = static_cast<float>(rel - static_cast<double>(i0));
                const float l = raw[2 * i0] + (raw[2 * (i0 + 1)] - raw[2 * i0]) * frac;
                const float r = raw[2 * i0 + 1] + (raw[2 * (i0 + 1) + 1] - raw[2 * i0 + 1]) * frac;
                const float w = hann[u];
                pending[2 * u] += l * w;
                pending[2 * u + 1] += r * w;
            }
        }
        const uint32_t emit = static_cast<uint32_t>(std::min<int64_t>(kOutHop, totalOut - outPos));
        if (emit > 0) {
            wroteOk = writer.writeFloat(pending.data(), static_cast<size_t>(emit) * 2);
        }
        for (int i = 0; i < kOutHop * 2; ++i) {
            pending[i] = pending[i + kOutHop * 2];
        }
        std::fill(pending.end() - kOutHop * 2, pending.end(), 0.0f);
        outPos += emit;
        ++g;
    }
    if (!wroteOk || !writer.finalize()) {
        return false;
    }
    if (result != nullptr) {
        result->frames = totalOut;
        result->voicedFrames = voicedCount;
        result->shiftedFrames = shiftedCount;
        result->avgAbsCents =
            voicedCount > 0 ? static_cast<float>(absCentsSum / voicedCount) : 0.0f;
    }
    reader.close();
    return true;
}

} // namespace studio
