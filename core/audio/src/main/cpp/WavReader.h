#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

// Read-only RIFF/WAVE decoder used by the timeline renderer.
//
// Supports PCM 16/24/32-bit and 32-bit float, mono or stereo, any sample rate.
// Decoding is stateless with respect to playback position: the render thread
// asks for a source frame range on every block and the reader uses pread(), so
// seeking, looping and overlapping clips need no reader state.
//
// Threading: opened on the control thread (setTimeline); mixInto() only runs on
// the render thread. Never touched by the real-time Oboe callback.
class WavReader {
public:
    WavReader() = default;
    ~WavReader();

    WavReader(const WavReader&) = delete;
    WavReader& operator=(const WavReader&) = delete;

    bool open(const std::string& path);
    void close();

    bool isOpen() const noexcept { return mFd >= 0; }
    uint32_t sampleRate() const noexcept { return mSampleRate; }
    uint64_t frames() const noexcept { return mFrames; }

    // Mixes clip-local output frames [clipFrame, clipFrame + outFrames) at
    // 48 kHz into dst (interleaved stereo, starting at dstFrameOffset frames
    // into the block), scaling left/right by gainL/gainR. Clip-local frame 0 is
    // the first sample of the file. Negative clip frames and positions past the
    // end of the file are skipped, so a clip is safe to render past its bounds.
    // [rate] is a tape-style speed factor (1.0 = normal, 2.0 = twice as fast
    // and one octave up, 0.5 = half speed and one octave down). The reader
    // consumes source frames at that rate from [clipFrame] onward.
    void mixInto(int64_t clipFrame,
                 uint32_t outFrames,
                 float* dst,
                 size_t dstFrameOffset,
                 float gainL,
                 float gainR,
                 double rate = 1.0);

    // Like mixInto, but also shifts pitch by [pitch] (2.0 = one octave up,
    // 0.5 = one octave down) WITHOUT changing how long the clip plays: [rate]
    // still controls the timeline speed/duration like tape varispeed, while
    // [pitch] is layered on top. Implemented as deterministic dual-grain
    // Hann-windowed overlap-add read from the absolute clip frame, so it is
    // stateless across render blocks, seeks and exports. pitch = 1.0 matches
    // mixInto() exactly.
    void mixIntoPitched(int64_t clipFrame,
                        uint32_t outFrames,
                        float* dst,
                        size_t dstFrameOffset,
                        float gainL,
                        float gainR,
                        double rate,
                        double pitch,
                        int64_t sourceOffset = 0);

private:
    size_t frameBytes() const noexcept {
        return static_cast<size_t>(mChannels) * (mBitsPerSample / 8);
    }
    void readRaw(uint64_t offset, uint8_t* dst, size_t bytes) const noexcept;
    void decodeFrames(const uint8_t* raw, uint32_t count, std::vector<float>& out) const;
    float sampleToFloat(const uint8_t* p) const noexcept;

    int mFd = -1;
    uint32_t mSampleRate = 0;
    uint16_t mChannels = 0;
    uint16_t mBitsPerSample = 0;
    bool mFloat = false;
    uint64_t mDataOffset = 0;
    uint64_t mFrames = 0;
    std::vector<uint8_t> mRaw;
    std::vector<float> mDecoded;
};
