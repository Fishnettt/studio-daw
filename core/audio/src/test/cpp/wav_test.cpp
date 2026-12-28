// Host-side regression tests for the WAV reader/writer used by the native
// engine. Built and run on Linux CI (no Android or Oboe dependency).
#include "DrumSynth.h"
#include "MixFx.h"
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
        reader.close();
    }
    std::remove(pitchPath.c_str());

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
