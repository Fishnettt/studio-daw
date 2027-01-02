// Host-side regression tests for the WAV reader/writer used by the native
// engine. Built and run on Linux CI (no Android or Oboe dependency).
#include "DrumSynth.h"
#include "Loudness.h"
#include "MelodySynth.h"
#include "MixFx.h"
#include "PitchFix.h"
#include "WavReader.h"
#include "WavWriter.h"

#include <cmath>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

static int failures = 0;

#define CHECK(cond)                                                              \
    do {                                                                         \
        if (!(cond)) {                                                           \
            std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); \
            ++failures;                                                          \
        }                                                                        \
    } while (0)

int main() {
    {
        // Drum synth: every kit/sound renders a bounded, click-free,
        // deterministic hit with a real signal in it.
        std::vector<float> hit(studio::drums::kMaxHitFrames, 0.0f);
        std::vector<float> again(studio::drums::kMaxHitFrames, 0.0f);
        for (int kit = 0; kit < studio::drums::kKitCount; ++kit) {
            for (int snd = 0; snd < studio::drums::kSoundCount; ++snd) {
                const int n = studio::drums::renderHit(kit, snd, hit.data(),
                                                       studio::drums::kMaxHitFrames);
                CHECK(n > 100 && n <= studio::drums::kMaxHitFrames);
                float peak = 0.0f;
                float tail = 0.0f;
                for (int i = 0; i < n; ++i) {
                    CHECK(std::isfinite(hit[i]));
                    peak = std::max(peak, std::fabs(hit[i]));
                }
                for (int i = std::max(0, n - 64); i < n; ++i) {
                    tail = std::max(tail, std::fabs(hit[i]));
                }
                CHECK(peak > 0.05f && peak <= 1.0001f);
                CHECK(tail < 0.02f);
                const int n2 = studio::drums::renderHit(kit, snd, again.data(),
                                                        studio::drums::kMaxHitFrames);
                CHECK(n2 == n);
                float diff = 0.0f;
                for (int i = 0; i < n; ++i) {
                    diff = std::max(diff, std::fabs(hit[i] - again[i]));
                }
                CHECK(diff < 1e-6f);
            }
        }
    }
    const std::string stereoPath = "/tmp/studio_wav_test_stereo.wav";
    {
        WavWriter writer;
        CHECK(writer.open(stereoPath, 48000, 2, 16));
        std::vector<int16_t> frames(480 * 2);
        for (int i = 0; i < 480; ++i) {
            frames[2 * i] = 16384;      // +0.5 left
            frames[2 * i + 1] = -8192;  // -0.25 right
        }
        CHECK(writer.write(frames.data(), frames.size()));
        CHECK(writer.framesWritten() == 480);
        CHECK(writer.finalize());
        // Writing after finalize must fail cleanly.
        int16_t extra = 0;
        CHECK(!writer.write(&extra, 1));
    }
    {
        WavReader reader;
        CHECK(reader.open(stereoPath));
        CHECK(reader.sampleRate() == 48000);
        CHECK(reader.frames() == 480);

        std::vector<float> out(100 * 2, 0.0f);
        reader.mixInto(0, 100, out.data(), 0, 1.0f, 1.0f);
        for (int i = 0; i < 100; ++i) {
            CHECK(std::fabs(out[2 * i] - 0.5f) < 0.01f);
            CHECK(std::fabs(out[2 * i + 1] + 0.25f) < 0.01f);
        }

        // Tape speed: rate 2.0 consumes the 480-frame file in 240 frames.
        std::vector<float> fast(300 * 2, 0.0f);
        reader.mixInto(0, 300, fast.data(), 0, 1.0f, 1.0f, 2.0);
        CHECK(std::fabs(fast[2 * 100] - 0.5f) < 0.01f);
        CHECK(std::fabs(fast[2 * 239] - 0.5f) < 0.02f);
        CHECK(std::fabs(fast[2 * 240]) < 1e-6f);
        CHECK(std::fabs(fast[2 * 241]) < 1e-6f);

        // Read past the end: valid frames only, remainder stays untouched.
        std::vector<float> tail(32 * 2, 0.0f);
        reader.mixInto(470, 32, tail.data(), 0, 1.0f, 1.0f);
        CHECK(std::fabs(tail[0] - 0.5f) < 0.01f);
        CHECK(std::fabs(tail[2 * 9] - 0.5f) < 0.01f);
        CHECK(std::fabs(tail[2 * 10]) < 1e-6f);

        // Negative clip frame: first 4 output frames are silence.
        std::vector<float> neg(8 * 2, 0.0f);
        reader.mixInto(-4, 8, neg.data(), 0, 1.0f, 1.0f);
        CHECK(std::fabs(neg[0]) < 1e-6f);
        CHECK(std::fabs(neg[2 * 3]) < 1e-6f);
        CHECK(std::fabs(neg[2 * 4] - 0.5f) < 0.01f);

        // dstFrameOffset and separate channel gains.
        std::vector<float> offs(16 * 2, 0.0f);
        reader.mixInto(0, 4, offs.data(), 4, 0.5f, 2.0f);
        CHECK(std::fabs(offs[2 * 4] - 0.25f) < 0.01f);
        CHECK(std::fabs(offs[2 * 4 + 1] + 0.5f) < 0.01f);
        CHECK(std::fabs(offs[0]) < 1e-6f);
        reader.close();
        CHECK(!reader.isOpen());
    }

    // Mono 24 kHz file read at 48 kHz (linear resample, mono to stereo).
    const std::string monoPath = "/tmp/studio_wav_test_mono.wav";
    {
        WavWriter writer;
        CHECK(writer.open(monoPath, 24000, 1, 16));
        std::vector<int16_t> samples(2400);
        for (int i = 0; i < 2400; ++i) {
            samples[i] = static_cast<int16_t>(std::sin(i * 0.05) * 12000.0);
        }
        CHECK(writer.write(samples.data(), samples.size()));
        CHECK(writer.finalize());
    }
    {
        WavReader reader;
        CHECK(reader.open(monoPath));
        CHECK(reader.sampleRate() == 24000);
        CHECK(reader.frames() == 2400);
        std::vector<float> out(4800 * 2, 0.0f);
        reader.mixInto(0, 4800, out.data(), 0, 0.5f, 0.5f);
        bool anySignal = false;
        for (float value : out) {
            CHECK(std::isfinite(value));
            if (std::fabs(value) > 0.05f) anySignal = true;
        }
        CHECK(anySignal);
    }

    // 24-bit export path: writeFloat quantises to 24-bit PCM and the reader
    // sees the same signal back with far more precision than 16-bit.
    const std::string hdPath = "/tmp/studio_wav_test_24.wav";
    {
        WavWriter writer;
        CHECK(writer.open(hdPath, 48000, 2, 24));
        std::vector<float> samples(240 * 2);
        for (int i = 0; i < 240; ++i) {
            samples[2 * i] = 0.25f + static_cast<float>(i) * 0.0001f;
            samples[2 * i + 1] = -0.5f;
        }
        CHECK(writer.writeFloat(samples.data(), samples.size()));
        CHECK(writer.framesWritten() == 240);
        CHECK(writer.finalize());
    }
    {
        FILE* f = std::fopen(hdPath.c_str(), "rb");
        CHECK(f != nullptr);
        if (f) {
            unsigned char hdr[44];
            CHECK(std::fread(hdr, 1, 44, f) == 44);
            CHECK(hdr[34] == 24 && hdr[35] == 0);         // bits per sample
            CHECK(hdr[32] == 6 && hdr[33] == 0);          // block align = 2ch * 3B
            std::fclose(f);
        }
        WavReader reader;
        CHECK(reader.open(hdPath));
        CHECK(reader.sampleRate() == 48000);
        CHECK(reader.frames() == 240);
        std::vector<float> out(240 * 2, 0.0f);
        reader.mixInto(0, 240, out.data(), 0, 1.0f, 1.0f);
        for (int i = 0; i < 240; ++i) {
            const float expectL = 0.25f + static_cast<float>(i) * 0.0001f;
            CHECK(std::fabs(out[2 * i] - expectL) < 0.0005f);
            CHECK(std::fabs(out[2 * i + 1] + 0.5f) < 0.0005f);
        }
        reader.close();
    }
    std::remove(hdPath.c_str());

    // Reject a non-WAV file and a missing path.
    {
        FILE* f = std::fopen("/tmp/studio_wav_test_bad.wav", "wb");
        if (f) {
            std::fputs("not a wave file", f);
            std::fclose(f);
        }
        WavReader reader;
        CHECK(!reader.open("/tmp/studio_wav_test_bad.wav"));
        CHECK(!reader.open("/tmp/studio_wav_test_missing.wav"));
    }

    // Compressor insert: gain reduction above threshold, bypass below/off.
    {
        constexpr uint32_t frames = 4800; // 100 ms
        std::vector<float> loud(frames * 2, 0.5f);
        StudioCompressor comp;
        comp.process(loud.data(), frames, true, -18.0f, 4.0f);
        const float tail = std::fabs(loud[(frames - 1) * 2]);
        CHECK(tail < 0.30f);   // ~ -18 dB threshold, 4:1 on +6 dBFS peak -> heavy cut
        CHECK(tail > 0.05f);   // never mutes

        std::vector<float> quiet(frames * 2, 0.01f); // -40 dBFS, below -18 dB threshold
        comp.reset();
        comp.process(quiet.data(), frames, true, -18.0f, 4.0f);
        CHECK(std::fabs(quiet[(frames - 1) * 2] - 0.01f) < 0.001f);

        std::vector<float> bypass(frames * 2, 0.5f);
        comp.reset();
        comp.process(bypass.data(), frames, false, -18.0f, 4.0f);
        CHECK(std::fabs(bypass[(frames - 1) * 2] - 0.5f) < 1e-6f);

        // Makeup gain scales the compressed output without changing detection.
        std::vector<float> flat(frames * 2, 0.5f);
        std::vector<float> lifted(frames * 2, 0.5f);
        comp.reset();
        comp.process(flat.data(), frames, true, -18.0f, 4.0f, 10.0f, 140.0f, 0.0f, 0.0f);
        comp.reset();
        comp.process(lifted.data(), frames, true, -18.0f, 4.0f, 10.0f, 140.0f, 0.0f, 6.0f);
        const float ratio = lifted[(frames - 1) * 2] / flat[(frames - 1) * 2];
        CHECK(std::fabs(ratio - 1.995f) < 0.05f);

        // Soft knee starts gentle gain reduction below threshold where hard knee does nothing.
        std::vector<float> hard(frames * 2, 0.1f);
        std::vector<float> soft(frames * 2, 0.1f);
        comp.reset();
        comp.process(hard.data(), frames, true, -18.0f, 4.0f, 10.0f, 140.0f, 0.0f, 0.0f);
        comp.reset();
        comp.process(soft.data(), frames, true, -18.0f, 4.0f, 10.0f, 140.0f, 12.0f, 0.0f);
        CHECK(std::fabs(soft[(frames - 1) * 2]) < std::fabs(hard[(frames - 1) * 2]));

        // Faster attack clamps a step sooner than a slow attack.
        std::vector<float> fast(frames * 2, 0.5f);
        std::vector<float> slow(frames * 2, 0.5f);
        comp.reset();
        comp.process(fast.data(), frames, true, -18.0f, 4.0f, 1.0f, 140.0f, 0.0f, 0.0f);
        comp.reset();
        comp.process(slow.data(), frames, true, -18.0f, 4.0f, 100.0f, 140.0f, 0.0f, 0.0f);
        CHECK(std::fabs(fast[(frames - 1) * 2]) < std::fabs(slow[(frames - 1) * 2]));
    }

    // Master limiter: lookahead starts gain reduction before a sudden peak.
    {
        constexpr uint32_t frames = 2000;
        std::vector<float> none(frames * 2, 0.0f);
        std::vector<float> lead(frames * 2, 0.0f);
        for (uint32_t n = 0; n < frames; ++n) {
            const float v = n < 480 ? 0.1f : 0.5f;
            none[n * 2] = none[n * 2 + 1] = v;
            lead[n * 2] = lead[n * 2 + 1] = v;
        }
        StudioLimiter a, b;
        a.process(none.data(), frames, true, 0.25f, 0.9997f, false, 0.0f);
        b.process(lead.data(), frames, true, 0.25f, 0.9997f, false, 2.0f);
        CHECK(std::fabs(none[479 * 2] - 0.1f) < 1e-4f);
        CHECK(std::fabs(lead[479 * 2]) < 0.09f);
        CHECK(std::fabs(lead[(frames - 1) * 2]) <= 0.2501f);
    }

    // True-peak mode catches inter-sample peaks that sample-peak mode misses.
    {
        constexpr uint32_t frames = 4800;
        std::vector<float> samplePeak(frames * 2, 0.0f);
        std::vector<float> truePeak(frames * 2, 0.0f);
        for (uint32_t n = 0; n < frames; ++n) {
            const float v = 0.70710678f * std::sin(1.57079633f * static_cast<float>(n) +
                                                    0.78539816f);
            samplePeak[n * 2] = samplePeak[n * 2 + 1] = v;
            truePeak[n * 2] = truePeak[n * 2 + 1] = v;
        }
        StudioLimiter a, b;
        // Sample peaks are 0.5 while the inter-sample peak is ~0.707; a 0.55 ceiling
        // is above every sample yet below the true peak.
        a.process(samplePeak.data(), frames, true, 0.55f, 0.9999f, false, 0.0f);
        b.process(truePeak.data(), frames, true, 0.55f, 0.9999f, true, 0.0f);
        CHECK(std::fabs(samplePeak[(frames - 1) * 2]) > 0.49f);
        CHECK(std::fabs(truePeak[(frames - 1) * 2]) < 0.49f);
    }

    // Independent pitch shift: time preserved, octave up, identity at 1.0,
    // and block-split invariance (stateless absolute-frame reading).
    const std::string pitchPath = "/tmp/studio_wav_test_pitch.wav";
    {
        WavWriter writer;
        CHECK(writer.open(pitchPath, 48000, 2, 24));
        constexpr int frames = 48000;
        std::vector<float> samples(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) {
            const float v = 0.5f * std::sin(2.0f * 3.14159265358979f * 440.0f *
                                            static_cast<float>(i) / 48000.0f);
            samples[2 * i] = v;
            samples[2 * i + 1] = v;
        }
        CHECK(writer.writeFloat(samples.data(), samples.size()));
        CHECK(writer.finalize());
    }
    {
        WavReader reader;
        CHECK(reader.open(pitchPath));
        CHECK(reader.frames() == 48000);
        std::vector<float> plain(4096 * 2, 0.0f);
        std::vector<float> identity(4096 * 2, 0.0f);
        reader.mixInto(1000, 4096, plain.data(), 0, 1.0f, 1.0f);
        reader.mixIntoPitched(1000, 4096, identity.data(), 0, 1.0f, 1.0f, 1.0, 1.0);
        float maxDiff = 0.0f;
        for (size_t i = 0; i < plain.size(); ++i) {
            CHECK(std::isfinite(identity[i]));
            maxDiff = std::max(maxDiff, std::fabs(plain[i] - identity[i]));
        }
        CHECK(maxDiff < 0.002f);

        std::vector<float> up(48000 * 2, 0.0f);
        reader.mixIntoPitched(0, 48000, up.data(), 0, 1.0f, 1.0f, 1.0, 2.0);
        int crossings = 0;
        float peak = 0.0f;
        for (int i = 9600; i < 38400; ++i) {
            CHECK(std::isfinite(up[2 * i]));
            if (up[2 * (i - 1)] <= 0.0f && up[2 * i] > 0.0f) {
                ++crossings;
            }
            peak = std::max(peak, std::fabs(up[2 * i]));
        }
        const float freq = static_cast<float>(crossings) /
                           (static_cast<float>(38400 - 9600) / 48000.0f);
        CHECK(freq > 820.0f && freq < 940.0f);
        CHECK(peak > 0.4f && peak < 0.65f);
        // Silence stays silent before the source starts.
        std::vector<float> before(512 * 2, 0.0f);
        reader.mixIntoPitched(-4096, 512, before.data(), 0, 1.0f, 1.0f, 1.0, 2.0);
        for (float v : before) {
            CHECK(v == 0.0f);
        }
        // Block-split invariance: 512-frame chunks equal one 4096-frame call.
        std::vector<float> chunked(4096 * 2, 0.0f);
        for (uint32_t off = 0; off < 4096; off += 512) {
            reader.mixIntoPitched(2000 + static_cast<int64_t>(off), 512, chunked.data(),
                                  off, 1.0f, 1.0f, 1.0, 1.5);
        }
        std::vector<float> single(4096 * 2, 0.0f);
        reader.mixIntoPitched(2000, 4096, single.data(), 0, 1.0f, 1.0f, 1.0, 1.5);
        float splitDiff = 0.0f;
        for (size_t i = 0; i < single.size(); ++i) {
            splitDiff = std::max(splitDiff, std::fabs(single[i] - chunked[i]));
        }
        CHECK(splitDiff < 1e-6f);

        // Pitch-preserved time stretch: half read rate, double grain pitch
        // keeps 440 Hz while the same source lasts twice as long.
        std::vector<float> stretched(96000 * 2, 0.0f);
        reader.mixIntoPitched(0, 96000, stretched.data(), 0, 1.0f, 1.0f, 0.5, 2.0);
        int stretchCrossings = 0;
        float stretchPeak = 0.0f;
        for (int i = 9600; i < 86400; ++i) {
            CHECK(std::isfinite(stretched[2 * i]));
            if (stretched[2 * (i - 1)] <= 0.0f && stretched[2 * i] > 0.0f) {
                ++stretchCrossings;
            }
            stretchPeak = std::max(stretchPeak, std::fabs(stretched[2 * i]));
        }
        const float stretchFreq = static_cast<float>(stretchCrossings) /
                                  (static_cast<float>(86400 - 9600) / 48000.0f);
        CHECK(stretchFreq > 420.0f && stretchFreq < 460.0f);
        CHECK(stretchPeak > 0.35f && stretchPeak < 0.7f);
        std::vector<float> stretchChunked(8192 * 2, 0.0f);
        for (uint32_t off = 0; off < 8192; off += 512) {
            reader.mixIntoPitched(static_cast<int64_t>(off), 512, stretchChunked.data(), off,
                                  1.0f, 1.0f, 0.5, 2.0);
        }
        std::vector<float> stretchSingle(8192 * 2, 0.0f);
        reader.mixIntoPitched(0, 8192, stretchSingle.data(), 0, 1.0f, 1.0f, 0.5, 2.0);
        float stretchSplitDiff = 0.0f;
        for (size_t i = 0; i < stretchSingle.size(); ++i) {
            stretchSplitDiff = std::max(stretchSplitDiff, std::fabs(stretchSingle[i] - stretchChunked[i]));
        }
        CHECK(stretchSplitDiff < 1e-6f);
        reader.close();
    }
    std::remove(pitchPath.c_str());

    {
        // Trim offset on a pitched/stretched path: the offset is in source
        // frames and must not be multiplied by the read rate.
        const std::string trimPath = "/tmp/studio_wav_test_trim.wav";
        {
            WavWriter writer;
            CHECK(writer.open(trimPath, 48000, 2, 24));
            std::vector<float> samples(48000 * 2);
            for (int i = 0; i < 48000; ++i) {
                const float f = i < 24000 ? 220.0f : 880.0f;
                const float v = 0.5f * std::sin(2.0f * 3.14159265358979f * f *
                                                static_cast<float>(i) / 48000.0f);
                samples[2 * i] = v;
                samples[2 * i + 1] = v;
            }
            CHECK(writer.writeFloat(samples.data(), samples.size()));
            CHECK(writer.finalize());
        }
        WavReader reader;
        CHECK(reader.open(trimPath));
        auto toneFreq = [&](const std::vector<float>& buf, int from, int to) {
            int crossings = 0;
            for (int i = from; i < to; ++i) {
                if (buf[2 * (i - 1)] <= 0.0f && buf[2 * i] > 0.0f) ++crossings;
            }
            return static_cast<float>(crossings) /
                   (static_cast<float>(to - from) / 48000.0f);
        };
        std::vector<float> trimmed(8192 * 2, 0.0f);
        reader.mixIntoPitched(0, 8192, trimmed.data(), 0, 1.0f, 1.0f, 2.0, 0.5, 24000);
        float trimPeak = 0.0f;
        for (int i = 0; i < 8192; ++i) {
            CHECK(std::isfinite(trimmed[2 * i]));
            trimPeak = std::max(trimPeak, std::fabs(trimmed[2 * i]));
        }
        const float trimFreq = toneFreq(trimmed, 1024, 7168);
        CHECK(trimPeak > 0.3f);
        CHECK(trimFreq > 820.0f && trimFreq < 940.0f);
        std::vector<float> untrimmed(8192 * 2, 0.0f);
        reader.mixIntoPitched(0, 8192, untrimmed.data(), 0, 1.0f, 1.0f, 2.0, 0.5, 0);
        const float untrimFreq = toneFreq(untrimmed, 1024, 7168);
        CHECK(untrimFreq > 200.0f && untrimFreq < 240.0f);
        reader.close();
        std::remove(trimPath.c_str());
    }

    {
        // De-esser: ducks the high band on sibilant signal, leaves lows alone.
        const uint32_t frames = 4800;
        auto make = [&](float lowAmp, float highAmp) {
            std::vector<float> buf(frames * 2, 0.0f);
            for (uint32_t i = 0; i < frames; ++i) {
                const float low = lowAmp * std::sin(6.2831853f * 200.0f * i / 48000.0f);
                const float high = highAmp * std::sin(6.2831853f * 8000.0f * i / 48000.0f);
                buf[2 * i] = low + high;
                buf[2 * i + 1] = low + high;
            }
            return buf;
        };
        auto rms = [&](const std::vector<float>& buf) {
            double sum = 0.0;
            for (float v : buf) sum += static_cast<double>(v) * v;
            return std::sqrt(sum / static_cast<double>(buf.size()));
        };
        StudioDeEsser bypass;
        std::vector<float> raw = make(0.3f, 0.5f);
        std::vector<float> same = raw;
        bypass.process(same.data(), frames, 0.0f);
        float bypassDiff = 0.0f;
        for (size_t i = 0; i < raw.size(); ++i) bypassDiff = std::max(bypassDiff, std::fabs(raw[i] - same[i]));
        CHECK(bypassDiff == 0.0f);

        StudioDeEsser ess;
        std::vector<float> ducked = raw;
        ess.process(ducked.data(), frames, 1.0f);
        const float rawRms = rms(raw);
        const float duckedRms = rms(ducked);
        CHECK(duckedRms < rawRms * 0.88f);
        CHECK(duckedRms > rawRms * 0.6f);
        bool allFinite = true;
        float peak = 0.0f;
        for (float v : ducked) {
            allFinite = allFinite && std::isfinite(v);
            peak = std::max(peak, std::fabs(v));
        }
        CHECK(allFinite);
        CHECK(peak < 1.2f);

        std::vector<float> lowOnly = make(0.5f, 0.0f);
        const float lowRawRms = rms(lowOnly);
        StudioDeEsser lowEss;
        lowEss.process(lowOnly.data(), frames, 1.0f);
        const float lowAfterRms = rms(lowOnly);
        CHECK(lowAfterRms > lowRawRms * 0.98f);
        CHECK(lowAfterRms < lowRawRms * 1.02f);

        std::vector<float> again = raw;
        ess.reset();
        ess.process(again.data(), frames, 1.0f);
        float repeatDiff = 0.0f;
        for (size_t i = 0; i < again.size(); ++i) repeatDiff = std::max(repeatDiff, std::fabs(again[i] - ducked[i]));
        CHECK(repeatDiff < 1e-6f);
    }

    {
        // Auto-tune ("Tune"): snap synthesized sine tones to nearest notes.
        const std::string tuneIn = "/tmp/studio_tune_in.wav";
        const std::string tuneOut = "/tmp/studio_tune_out.wav";
        auto writeSine = [&](const std::string& path, float freq, uint32_t rate) {
            WavWriter w;
            if (!w.open(path, rate, 2, 16)) return false;
            const int frames = static_cast<int>(rate / 2);
            std::vector<float> buf(static_cast<size_t>(frames) * 2);
            for (int i = 0; i < frames; ++i) {
                const float v = 0.35f * std::sin(6.2831853f * freq * static_cast<float>(i) /
                                                 static_cast<float>(rate));
                buf[2 * i] = v;
                buf[2 * i + 1] = v;
            }
            return w.writeFloat(buf.data(), buf.size()) && w.finalize();
        };
        auto measureFreq = [&](const std::string& path) {
            WavReader r;
            if (!r.open(path)) return 0.0;
            const uint32_t frames = 24000;
            std::vector<float> buf(static_cast<size_t>(frames) * 2, 0.0f);
            r.mixInto(0, frames, buf.data(), 0, 1.0f, 1.0f);
            int crossings = 0;
            double firstPos = 0.0;
            double lastPos = 0.0;
            for (uint32_t i = 4000; i + 1 < 20000; ++i) {
                const float a = buf[2 * i];
                const float b = buf[2 * (i + 1)];
                if (a <= 0.0f && b > 0.0f) {
                    const double pos = static_cast<double>(i) + (-a) / (b - a);
                    if (crossings == 0) firstPos = pos;
                    lastPos = pos;
                    ++crossings;
                }
            }
            r.close();
            if (crossings < 2) return 0.0;
            return static_cast<double>(crossings - 1) * 48000.0 / (lastPos - firstPos);
        };

        // 445 Hz -> A4 (440 Hz) with chromatic snapping.
        CHECK(writeSine(tuneIn, 445.0f, 48000));
        studio::TuneResult tres;
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 0, &tres));
        CHECK(tres.frames == 24000);
        CHECK(tres.voicedFrames > 20);
        CHECK(tres.shiftedFrames > 10);
        CHECK(tres.avgAbsCents > 10.0f && tres.avgAbsCents < 25.0f);
        const double tuned445 = measureFreq(tuneOut);
        CHECK(std::fabs(tuned445 - 440.0) < 2.5);

        // Already in tune: stays on 440 Hz.
        CHECK(writeSine(tuneIn, 440.0f, 48000));
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 0, &tres));
        const double tuned440 = measureFreq(tuneOut);
        CHECK(std::fabs(tuned440 - 440.0) < 2.0);

        // Half strength: 445 Hz moves about halfway toward 440 Hz.
        CHECK(writeSine(tuneIn, 445.0f, 48000));
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 0.5f, 0, 0, &tres));
        const double half445 = measureFreq(tuneOut);
        CHECK(half445 > 441.0 && half445 < 444.2);

        // 425 Hz: chromatic snaps down to G#4 (415.3); C major snaps up to A4 (440).
        CHECK(writeSine(tuneIn, 425.0f, 48000));
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 0, &tres));
        const double chrom425 = measureFreq(tuneOut);
        CHECK(std::fabs(chrom425 - 415.3) < 3.5);
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 1, &tres));
        const double major425 = measureFreq(tuneOut);
        CHECK(std::fabs(major425 - 440.0) < 4.0);

        // Non-48 kHz input keeps duration (0.5 s -> 24000 output frames at 48 kHz).
        CHECK(writeSine(tuneIn, 445.0f, 44100));
        CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 0, &tres));
        CHECK(tres.frames == 24000);
        WavReader checkRate;
        CHECK(checkRate.open(tuneOut));
        CHECK(checkRate.sampleRate() == 48000);
        CHECK(checkRate.frames() == 24000);
        checkRate.close();

        // Silence: no voiced frames, silent output of the same length.
        {
            WavWriter w;
            CHECK(w.open(tuneIn, 48000, 2, 16));
            std::vector<float> zeros(24000 * 2, 0.0f);
            CHECK(w.writeFloat(zeros.data(), zeros.size()));
            CHECK(w.finalize());
            CHECK(studio::tuneWavFile(tuneIn, tuneOut, 1.0f, 0, 0, &tres));
            CHECK(tres.frames == 24000);
            CHECK(tres.voicedFrames == 0);
            WavReader r;
            CHECK(r.open(tuneOut));
            std::vector<float> buf(24000 * 2, 0.0f);
            r.mixInto(0, 24000, buf.data(), 0, 1.0f, 1.0f);
            float peak = 0.0f;
            for (float v : buf) peak = std::max(peak, std::fabs(v));
            CHECK(peak < 1e-4f);
            r.close();
        }
        CHECK(!studio::tuneWavFile("/tmp/studio_missing_input.wav", tuneOut, 1.0f, 0, 0, &tres));
        std::remove(tuneIn.c_str());
        std::remove(tuneOut.c_str());
    }

    {
        // Loudness / mastering measurement (ITU-R BS.1770-4 integrated LUFS + peaks).
        auto writeTone = [](const std::string& path, float freq, float amp, double seconds,
                            bool leftOnly, double tailSilence) {
            WavWriter w;
            if (!w.open(path, 48000, 2, 24)) return false;
            const int frames = static_cast<int>(seconds * 48000.0 + 0.5);
            const int tail = static_cast<int>(tailSilence * 48000.0 + 0.5);
            std::vector<float> buf(static_cast<size_t>(frames + tail) * 2, 0.0f);
            for (int i = 0; i < frames; ++i) {
                const float v = amp * std::sin(6.28318530718f * freq * static_cast<float>(i) / 48000.0f);
                buf[2 * i] = v;
                if (!leftOnly) buf[2 * i + 1] = v;
            }
            return w.writeFloat(buf.data(), buf.size()) && w.finalize();
        };
        const std::string tone = "/tmp/studio_loud_tone.wav";
        const std::string toneQ = "/tmp/studio_loud_quiet.wav";
        const std::string toneTail = "/tmp/studio_loud_tail.wav";
        const std::string toneLeft = "/tmp/studio_loud_left.wav";
        const std::string tonePure = "/tmp/studio_loud_pure.wav";
        const std::string toneShort = "/tmp/studio_loud_short.wav";
        const std::string silent = "/tmp/studio_loud_silent.wav";
        studio::LoudnessResult lr;
        // 997 Hz stereo sine, amplitude 0.1 (-20 dBFS peak) = -20.0 LUFS.
        CHECK(writeTone(tone, 997.0f, 0.1f, 3.0, false, 0.0));
        CHECK(studio::measureWavLoudness(tone, &lr));
        CHECK(lr.ok);
        CHECK(std::fabs(lr.integratedLufs + 20.0) < 0.2);
        CHECK(std::fabs(lr.samplePeakDb + 20.0) < 0.15);
        CHECK(lr.truePeakDb >= lr.samplePeakDb - 0.03);
        CHECK(lr.truePeakDb <= -19.5);
        CHECK(std::fabs(lr.durationMs - 3000.0) < 2.0);

        // 10 dB quieter reads 10 dB lower.
        CHECK(writeTone(toneQ, 997.0f, 0.0316228f, 3.0, false, 0.0));
        CHECK(studio::measureWavLoudness(toneQ, &lr));
        CHECK(lr.ok);
        CHECK(std::fabs(lr.integratedLufs + 30.0) < 0.25);

        // Gating ignores a silent tail: 2 s tone + 6 s silence stays close to
        // the pure 2 s tone instead of dropping by ~6 dB as ungated RMS would.
        CHECK(writeTone(tonePure, 997.0f, 0.1f, 2.0, false, 0.0));
        studio::LoudnessResult pureRes;
        CHECK(studio::measureWavLoudness(tonePure, &pureRes));
        CHECK(pureRes.ok);
        CHECK(writeTone(toneTail, 997.0f, 0.1f, 2.0, false, 6.0));
        CHECK(studio::measureWavLoudness(toneTail, &lr));
        CHECK(lr.ok);
        CHECK(std::fabs(lr.integratedLufs - pureRes.integratedLufs) < 0.5);
        CHECK(std::fabs(lr.integratedLufs + 20.0) < 0.6);
        CHECK(std::fabs(lr.durationMs - 8000.0) < 2.0);

        // One channel only: 3.01 dB lower than the identical stereo tone.
        CHECK(writeTone(toneLeft, 997.0f, 0.1f, 3.0, true, 0.0));
        CHECK(studio::measureWavLoudness(toneLeft, &lr));
        CHECK(lr.ok);
        CHECK(std::fabs(lr.integratedLufs + 23.0) < 0.2);

        // Shorter than one 400 ms block: falls back to ungated whole-file loudness.
        CHECK(writeTone(toneShort, 997.0f, 0.1f, 0.2, false, 0.0));
        CHECK(studio::measureWavLoudness(toneShort, &lr));
        CHECK(lr.ok);
        CHECK(std::fabs(lr.integratedLufs + 20.0) < 0.5);

        // Silence is finite and very low, never NaN.
        CHECK(writeTone(silent, 997.0f, 0.0f, 1.0, false, 0.0));
        CHECK(studio::measureWavLoudness(silent, &lr));
        CHECK(lr.ok);
        CHECK(lr.integratedLufs <= -69.0);
        CHECK(lr.truePeakDb <= -100.0);
        CHECK(!studio::measureWavLoudness("/tmp/studio_missing_tone.wav", &lr));
        for (const auto& p : {tone, toneQ, tonePure, toneTail, toneLeft, toneShort, silent}) std::remove(p.c_str());
    }

    {
        // Melody synth voices: bounded output, pitch, release and block
        // continuity (the Beat tab piano roll relies on all four).
        using namespace studio::melody;
        std::vector<float> buf(static_cast<size_t>(48000) * 2, 0.0f);
        renderNote(buf.data(), 48000, 0, 0.0, 24000.0, 69, 0.8f, kSynthSub);
        float peak = 0.0f;
        bool finite = true;
        for (float v : buf) {
            finite = finite && std::isfinite(v);
            peak = std::max(peak, std::fabs(v));
        }
        CHECK(finite);
        CHECK(peak > 0.05f && peak <= 1.0f);
        // SUB plays A4 an octave down: 220 Hz. Count sign changes over 0.4 s.
        int crossings = 0;
        const int zFrom = 4800;
        const int zTo = 24000;
        float prev = buf[static_cast<size_t>(zFrom) * 2];
        for (int f = zFrom + 1; f < zTo; ++f) {
            const float cur = buf[static_cast<size_t>(f) * 2];
            if ((prev < 0.0f && cur >= 0.0f) || (prev > 0.0f && cur <= 0.0f)) ++crossings;
            prev = cur;
        }
        CHECK(crossings >= 160 && crossings <= 195);
        // Gate ends at 0.5 s + 90 ms release; later frames stay silent.
        CHECK(std::fabs(buf[static_cast<size_t>(29000) * 2]) < 1e-7f);

        for (int synth : {kSynthPluck, kSynthKeys}) {
            std::fill(buf.begin(), buf.end(), 0.0f);
            renderNote(buf.data(), 48000, 0, 0.0, 24000.0, 60, 0.8f, synth);
            float p = 0.0f;
            for (float v : buf) {
                CHECK(std::isfinite(v));
                p = std::max(p, std::fabs(v));
            }
            CHECK(p > 0.03f && p <= 1.0f);
        }
        std::fill(buf.begin(), buf.end(), 0.0f);
        renderNote(buf.data(), 48000, 0, 0.0, 24000.0, 60, 0.8f, kSynthPluck);
        double early = 0.0;
        double late = 0.0;
        for (int f = 1000; f < 5000; ++f) early += buf[static_cast<size_t>(f) * 2] * buf[static_cast<size_t>(f) * 2];
        for (int f = 18000; f < 22000; ++f) late += buf[static_cast<size_t>(f) * 2] * buf[static_cast<size_t>(f) * 2];
        CHECK(early > late * 4.0);

        // Block-by-block rendering matches one pass exactly enough.
        std::vector<float> one(static_cast<size_t>(2048) * 2, 0.0f);
        std::vector<float> split(static_cast<size_t>(2048) * 2, 0.0f);
        renderNote(one.data(), 2048, 0, 100.0, 10000.0, 64, 0.9f, kSynthPluck);
        renderNote(split.data(), 512, 0, 100.0, 10000.0, 64, 0.9f, kSynthPluck);
        renderNote(split.data() + 512 * 2, 1536, 512, 100.0, 10000.0, 64, 0.9f, kSynthPluck);
        float maxDiff = 0.0f;
        for (size_t i = 0; i < one.size(); ++i) {
            maxDiff = std::max(maxDiff, std::fabs(one[i] - split[i]));
        }
        CHECK(maxDiff < 1e-6f);
    }

    std::remove(stereoPath.c_str());
    std::remove(monoPath.c_str());
    std::remove("/tmp/studio_wav_test_bad.wav");

    if (failures == 0) {
        std::printf("wav_test: all checks passed\n");
        return 0;
    }
    std::printf("wav_test: %d checks failed\n", failures);
    return 1;
}
