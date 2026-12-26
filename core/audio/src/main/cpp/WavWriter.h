#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

// Writes a canonical 44-byte RIFF/WAVE PCM file (16-bit or 24-bit little-endian).
//
// Threading: open() runs on the control thread before the recorder writer
// thread is spawned; write() runs only on that writer thread; finalize() runs
// on the control thread after the writer thread has been joined. No locking is
// needed and the real-time input callback never touches this class.
class WavWriter {
public:
    WavWriter() = default;
    ~WavWriter();

    WavWriter(const WavWriter&) = delete;
    WavWriter& operator=(const WavWriter&) = delete;

    // Creates/truncates the file and reserves the header.
    bool open(const std::string& path, uint32_t sampleRate, uint16_t channels, uint16_t bitsPerSample);

    // Appends interleaved 16-bit samples. Returns false on any write error.
    bool write(const int16_t* samples, size_t count);

    // Appends interleaved float samples in [-1, 1], quantised to the bit depth
    // passed to open() (16 or 24). Used by the offline mixdown export.
    bool writeFloat(const float* samples, size_t count);

    // Rewrites the header with the real sizes and closes the file.
    bool finalize();

    uint64_t framesWritten() const noexcept;

private:
    bool writeHeader(uint32_t dataBytes);
    bool writeAll(const uint8_t* data, size_t bytes);
    void closeFile();

    int mFd = -1;
    uint32_t mSampleRate = 0;
    uint16_t mChannels = 0;
    uint16_t mBitsPerSample = 0;
    uint64_t mDataBytes = 0;
    bool mFailed = false;
};
