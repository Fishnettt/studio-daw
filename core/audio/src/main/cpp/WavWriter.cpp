#include "WavWriter.h"

#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstring>
#include <fcntl.h>
#include <unistd.h>

namespace {
constexpr size_t kHeaderBytes = 44;

void put16(uint8_t* p, uint16_t v) {
    p[0] = static_cast<uint8_t>(v & 0xFF);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
}

void put32(uint8_t* p, uint32_t v) {
    p[0] = static_cast<uint8_t>(v & 0xFF);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
    p[2] = static_cast<uint8_t>((v >> 16) & 0xFF);
    p[3] = static_cast<uint8_t>((v >> 24) & 0xFF);
}

// Canonical PCM RIFF header:
//   RIFF <size> WAVE fmt <16> <PCM=1> <channels> <rate> <byteRate> <blockAlign>
//   <bits> data <dataBytes>
void buildHeader(uint8_t* h, uint32_t sampleRate, uint16_t channels, uint16_t bitsPerSample,
                 uint32_t dataBytes) {
    const uint16_t blockAlign = static_cast<uint16_t>(channels * (bitsPerSample / 8));
    const uint32_t byteRate = sampleRate * static_cast<uint32_t>(blockAlign);

    std::memcpy(h + 0, "RIFF", 4);
    put32(h + 4, 36u + dataBytes);
    std::memcpy(h + 8, "WAVE", 4);
    std::memcpy(h + 12, "fmt ", 4);
    put32(h + 16, 16u);          // fmt chunk size for PCM
    put16(h + 20, 1u);           // audio format: PCM
    put16(h + 22, channels);
    put32(h + 24, sampleRate);
    put32(h + 28, byteRate);
    put16(h + 32, blockAlign);
    put16(h + 34, bitsPerSample);
    std::memcpy(h + 36, "data", 4);
    put32(h + 40, dataBytes);
}
} // namespace

WavWriter::~WavWriter() {
    closeFile();
}

void WavWriter::closeFile() {
    if (mFd >= 0) {
        ::close(mFd);
        mFd = -1;
    }
}

bool WavWriter::open(const std::string& path, uint32_t sampleRate, uint16_t channels,
                     uint16_t bitsPerSample) {
    closeFile();
    mSampleRate = sampleRate;
    mChannels = channels;
    mBitsPerSample = bitsPerSample;
    mDataBytes = 0;
    mFailed = false;

    mFd = ::open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (mFd < 0) {
        return false;
    }
    return writeHeader(0);
}

bool WavWriter::writeAll(const uint8_t* data, size_t bytes) {
    size_t offset = 0;
    while (offset < bytes) {
        const ssize_t written = ::write(mFd, data + offset, bytes - offset);
        if (written < 0) {
            if (errno == EINTR) {
                continue;
            }
            mFailed = true;
            return false;
        }
        if (written == 0) {
            mFailed = true;
            return false;
        }
        offset += static_cast<size_t>(written);
    }
    return true;
}

bool WavWriter::writeHeader(uint32_t dataBytes) {
    if (mFd < 0) {
        return false;
    }
    uint8_t header[kHeaderBytes];
    buildHeader(header, mSampleRate, mChannels, mBitsPerSample, dataBytes);
    if (::lseek(mFd, 0, SEEK_SET) < 0) {
        mFailed = true;
        return false;
    }
    return writeAll(header, sizeof(header));
}

bool WavWriter::write(const int16_t* samples, size_t count) {
    if (mFd < 0 || mFailed) {
        return false;
    }
    const size_t bytes = count * sizeof(int16_t);
    // RIFF sizes are 32-bit; refuse to grow past the format's addressable limit.
    if (mDataBytes + bytes > 0xFFFFFFFFull - 36ull) {
        mFailed = true;
        return false;
    }
    if (!writeAll(reinterpret_cast<const uint8_t*>(samples), bytes)) {
        return false;
    }
    mDataBytes += bytes;
    return true;
}

bool WavWriter::writeFloat(const float* samples, size_t count) {
    if (mFd < 0 || mFailed) {
        return false;
    }
    const size_t bytesPerSample = static_cast<size_t>(mBitsPerSample / 8);
    if (bytesPerSample != 2 && bytesPerSample != 3) {
        mFailed = true;
        return false;
    }
    const size_t bytes = count * bytesPerSample;
    if (mDataBytes + bytes > 0xFFFFFFFFull - 36ull) {
        mFailed = true;
        return false;
    }
    constexpr size_t kChunkSamples = 512;
    uint8_t buf[kChunkSamples * 3];
    size_t offset = 0;
    while (offset < count) {
        const size_t n = std::min(kChunkSamples, count - offset);
        for (size_t i = 0; i < n; ++i) {
            const float clamped = std::clamp(samples[offset + i], -1.0f, 1.0f);
            if (bytesPerSample == 2) {
                const uint16_t v = static_cast<uint16_t>(
                    static_cast<int16_t>(std::lrintf(clamped * 32767.0f)));
                buf[i * 2] = static_cast<uint8_t>(v & 0xFF);
                buf[i * 2 + 1] = static_cast<uint8_t>((v >> 8) & 0xFF);
            } else {
                const uint32_t v = static_cast<uint32_t>(
                    static_cast<int32_t>(std::lrintf(clamped * 8388607.0f)));
                buf[i * 3] = static_cast<uint8_t>(v & 0xFF);
                buf[i * 3 + 1] = static_cast<uint8_t>((v >> 8) & 0xFF);
                buf[i * 3 + 2] = static_cast<uint8_t>((v >> 16) & 0xFF);
            }
        }
        if (!writeAll(buf, n * bytesPerSample)) {
            return false;
        }
        offset += n;
    }
    mDataBytes += bytes;
    return true;
}

bool WavWriter::finalize() {
    if (mFd < 0) {
        return false;
    }
    const uint32_t dataBytes = static_cast<uint32_t>(
        std::min<uint64_t>(mDataBytes, 0xFFFFFFFFull - 36ull));
    const bool headerOk = writeHeader(dataBytes);
    closeFile();
    return headerOk && !mFailed;
}

uint64_t WavWriter::framesWritten() const noexcept {
    const uint64_t bytesPerFrame = static_cast<uint64_t>(mChannels) * (mBitsPerSample / 8);
    return bytesPerFrame == 0 ? 0 : mDataBytes / bytesPerFrame;
}
