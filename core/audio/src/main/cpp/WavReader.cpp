#include "WavReader.h"

#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstring>

namespace {
uint16_t le16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>(p[0] | (static_cast<uint16_t>(p[1]) << 8));
}

uint32_t le32(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

bool preadExact(int fd, uint64_t offset, uint8_t* dst, size_t bytes) noexcept {
    size_t done = 0;
    while (done < bytes) {
        const ssize_t n = ::pread(fd, dst + done, bytes - done,
                                  static_cast<off_t>(offset + done));
        if (n < 0) {
            if (errno == EINTR) {
                continue;
            }
            return false;
        }
        if (n == 0) {
            return false;
        }
        done += static_cast<size_t>(n);
    }
    return true;
}
} // namespace

WavReader::~WavReader() {
    close();
}

void WavReader::close() {
    if (mFd >= 0) {
        ::close(mFd);
        mFd = -1;
    }
    mSampleRate = 0;
    mChannels = 0;
    mBitsPerSample = 0;
    mFloat = false;
    mDataOffset = 0;
    mFrames = 0;
    mRaw.clear();
    mDecoded.clear();
}

bool WavReader::open(const std::string& path) {
    close();
    const int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        return false;
    }
    struct stat st {};
    if (::fstat(fd, &st) != 0 || st.st_size < 12) {
        ::close(fd);
        return false;
    }
    const auto fileSize = static_cast<uint64_t>(st.st_size);
    uint8_t riff[12];
    if (!preadExact(fd, 0, riff, sizeof(riff)) || std::memcmp(riff, "RIFF", 4) != 0 ||
        std::memcmp(riff + 8, "WAVE", 4) != 0) {
        ::close(fd);
        return false;
    }

    uint16_t formatTag = 0;
    uint16_t channels = 0;
    uint16_t bits = 0;
    uint32_t rate = 0;
    uint64_t dataOffset = 0;
    uint64_t dataBytes = 0;
    bool haveFmt = false;
    bool haveData = false;

    uint64_t pos = 12;
    while (pos + 8 <= fileSize) {
        uint8_t chunk[8];
        if (!preadExact(fd, pos, chunk, sizeof(chunk))) {
            break;
        }
        const uint32_t size = le32(chunk + 4);
        const uint64_t body = pos + 8;
        if (std::memcmp(chunk, "fmt ", 4) == 0) {
            uint8_t fmt[40]{};
            const uint32_t toRead = size < sizeof(fmt) ? size : static_cast<uint32_t>(sizeof(fmt));
            if (size < 16 || body + size > fileSize || !preadExact(fd, body, fmt, toRead)) {
                ::close(fd);
                return false;
            }
            formatTag = le16(fmt);
            channels = le16(fmt + 2);
            rate = le32(fmt + 4);
            bits = le16(fmt + 14);
            // WAVE_FORMAT_EXTENSIBLE: the real format tag is the first two
            // bytes of the SubFormat GUID at offset 24 of the fmt chunk.
            if (formatTag == 0xFFFE && size >= 40 && le16(fmt + 16) >= 22) {
                formatTag = le16(fmt + 24);
            }
            haveFmt = true;
        } else if (std::memcmp(chunk, "data", 4) == 0) {
            dataOffset = body;
            const uint64_t available = fileSize > body ? fileSize - body : 0;
            // Streaming writers leave the data size as 0 or 0xFFFFFFFF; fall
            // back to the physical file size in that case.
            dataBytes = (size == 0 || size == 0xFFFFFFFFu || size > available) ? available : size;
            haveData = true;
            break;
        }
        if (size == 0xFFFFFFFFu) {
            break;
        }
        pos = body + size + (size & 1u);
    }

    if (!haveFmt || !haveData) {
        ::close(fd);
        return false;
    }
    const bool pcm = formatTag == 1 &&
                     (bits == 16 || bits == 24 || bits == 32);
    const bool flt = formatTag == 3 && bits == 32;
    if ((!pcm && !flt) || (channels != 1 && channels != 2) || rate < 8000 ||
        rate > 384000) {
        ::close(fd);
        return false;
    }
    const uint64_t bytesPerFrame =
        static_cast<uint64_t>(channels) * (static_cast<uint64_t>(bits) / 8);
    if (bytesPerFrame == 0) {
        ::close(fd);
        return false;
    }

    mFd = fd;
    mSampleRate = rate;
    mChannels = channels;
    mBitsPerSample = bits;
    mFloat = flt;
    mDataOffset = dataOffset;
    mFrames = dataBytes / bytesPerFrame;
    if (mFrames == 0) {
        close();
        return false;
    }
    return true;
}

void WavReader::readRaw(uint64_t offset, uint8_t* dst, size_t bytes) const noexcept {
    if (!preadExact(mFd, offset, dst, bytes)) {
        std::memset(dst, 0, bytes);
    }
}

float WavReader::sampleToFloat(const uint8_t* p) const noexcept {
    if (mFloat) {
        float v = 0.0f;
        std::memcpy(&v, p, sizeof(v));
        return std::isfinite(v) ? v : 0.0f;
    }
    switch (mBitsPerSample) {
        case 16: {
            auto v = static_cast<int16_t>(le16(p));
            return static_cast<float>(v) / 32768.0f;
        }
        case 24: {
            int32_t v = static_cast<int32_t>(p[0]) | (static_cast<int32_t>(p[1]) << 8) |
                        (static_cast<int32_t>(p[2]) << 16);
            if (v & 0x800000) {
                v |= ~0xFFFFFF;
            }
            return static_cast<float>(v) / 8388608.0f;
        }
        case 32: {
            const uint32_t u = le32(p);
            int32_t v = 0;
            std::memcpy(&v, &u, sizeof(v));
            return static_cast<float>(static_cast<double>(v) / 2147483648.0);
        }
        default:
            return 0.0f;
    }
}

void WavReader::decodeFrames(const uint8_t* raw, uint32_t count, std::vector<float>& out) const {
    out.resize(static_cast<size_t>(count) * 2);
    const size_t bytesPerSample = mBitsPerSample / 8;
    const size_t stride = bytesPerSample * mChannels;
    for (uint32_t i = 0; i < count; ++i) {
        const uint8_t* frame = raw + static_cast<size_t>(i) * stride;
        const float l = sampleToFloat(frame);
        const float r = mChannels == 2 ? sampleToFloat(frame + bytesPerSample) : l;
        out[static_cast<size_t>(i) * 2] = l;
        out[static_cast<size_t>(i) * 2 + 1] = r;
    }
}

void WavReader::mixInto(int64_t clipFrame,
                        uint32_t outFrames,
                        float* dst,
                        size_t dstFrameOffset,
                        float gainL,
                        float gainR,
                        double rate) {
    if (mFd < 0 || outFrames == 0 || mFrames == 0) {
        return;
    }
    if (!(rate > 0.0)) {
        rate = 1.0;
    }
    // Output timeline runs at 48 kHz; each output frame maps linearly into the
    // source file's own sample rate, advancing by [rate] output frames per
    // played frame (tape-style varispeed).
    const double step = static_cast<double>(mSampleRate) / 48000.0;
    int64_t k0 = clipFrame < 0 ? -clipFrame : 0;
    int64_t k1 = static_cast<int64_t>(outFrames);
    const double lastK =
        (static_cast<double>(mFrames - 1) / step - static_cast<double>(clipFrame)) / rate;
    if (lastK < 0.0) {
        return;
    }
    if (lastK + 1.0 < static_cast<double>(k1)) {
        k1 = static_cast<int64_t>(std::floor(lastK)) + 1;
    }
    if (k0 >= k1) {
        return;
    }

    const double firstPos = static_cast<double>(clipFrame) + static_cast<double>(k0) * rate;
    const double lastPos = static_cast<double>(clipFrame) + static_cast<double>(k1 - 1) * rate;
    int64_t srcStart = static_cast<int64_t>(std::floor(firstPos * step));
    int64_t srcEnd = static_cast<int64_t>(std::floor(lastPos * step)) + 2;
    srcStart = std::max<int64_t>(srcStart, 0);
    srcEnd = std::min<int64_t>(srcEnd, static_cast<int64_t>(mFrames));
    if (srcEnd <= srcStart) {
        return;
    }
    const auto srcCount = static_cast<uint32_t>(srcEnd - srcStart);
    const size_t bytes = static_cast<size_t>(srcCount) * frameBytes();
    mRaw.resize(bytes);
    readRaw(mDataOffset + static_cast<uint64_t>(srcStart) * frameBytes(), mRaw.data(), bytes);
    decodeFrames(mRaw.data(), srcCount, mDecoded);
    const int64_t decodedFrames = static_cast<int64_t>(srcCount);

    for (int64_t k = k0; k < k1; ++k) {
        const double srcPos =
            (static_cast<double>(clipFrame) + static_cast<double>(k) * rate) * step;
        int64_t idx0 = static_cast<int64_t>(std::floor(srcPos));
        const auto frac = static_cast<float>(srcPos - static_cast<double>(idx0));
        int64_t i0 = idx0 - srcStart;
        int64_t i1 = i0 + 1;
        i0 = std::clamp<int64_t>(i0, 0, decodedFrames - 1);
        i1 = std::clamp<int64_t>(i1, 0, decodedFrames - 1);
        const float l = mDecoded[i0 * 2] + (mDecoded[i1 * 2] - mDecoded[i0 * 2]) * frac;
        const float r = mDecoded[i0 * 2 + 1] + (mDecoded[i1 * 2 + 1] - mDecoded[i0 * 2 + 1]) * frac;
        const size_t di = (dstFrameOffset + static_cast<size_t>(k)) * 2;
        dst[di] += l * gainL;
        dst[di + 1] += r * gainR;
    }
}


void WavReader::mixIntoPitched(int64_t clipFrame,
                               uint32_t outFrames,
                               float* dst,
                               size_t dstFrameOffset,
                               float gainL,
                               float gainR,
                               double rate,
                               double pitch,
                               int64_t sourceOffset) {
    if (mFd < 0 || outFrames == 0 || mFrames == 0) {
        return;
    }
    if (!(rate > 0.0)) {
        rate = 1.0;
    }
    if (!(pitch > 0.0)) {
        pitch = 1.0;
    }
    const double step = static_cast<double>(mSampleRate) / 48000.0;
    constexpr int64_t kGrain = 2048; // ~43 ms grains at 48 kHz
    constexpr int64_t kHop = kGrain / 2; // 50% overlap: two Hann windows sum to 1
    constexpr double kTwoPi = 6.28318530717958647692;
    auto floorDiv = [](int64_t a, int64_t b) {
        int64_t q = a / b;
        if ((a % b != 0) && ((a < 0) != (b < 0))) {
            --q;
        }
        return q;
    };

    const int64_t first = clipFrame;
    const int64_t last = clipFrame + static_cast<int64_t>(outFrames) - 1;
    const int64_t gFirst = floorDiv(first, kHop) - 1;
    const int64_t gLast = floorDiv(last, kHop);
    const double offset = static_cast<double>(sourceOffset);
    // Source sample window touched by every grain overlapping this block.
    // `sourceOffset` is the clip's source trim in 48 kHz frames; it is added
    // after the local position is scaled by `rate`, so trims are not stretched.
    // Each grain starts kHop*(1-pitch) before its timed position so that the
    // window centre (where the Hann weight is 1) lands on the right source
    // frame, keeping transients aligned in time.
    int64_t srcMin = INT64_MAX;
    int64_t srcMax = INT64_MIN;
    for (int64_t g = gFirst; g <= gLast; ++g) {
        const double base =
            (offset + (static_cast<double>(g * kHop) +
             static_cast<double>(kHop) * (1.0 - pitch)) * rate) * step;
        const double end = base + static_cast<double>(kGrain) * pitch * rate * step;
        const double lo = std::min(base, end);
        const double hi = std::max(base, end);
        srcMin = std::min(srcMin, static_cast<int64_t>(std::floor(lo)));
        srcMax = std::max(srcMax, static_cast<int64_t>(std::ceil(hi)) + 1);
    }
    srcMin = std::max<int64_t>(srcMin, 0);
    srcMax = std::min<int64_t>(srcMax, static_cast<int64_t>(mFrames));
    if (srcMax <= srcMin) {
        return;
    }
    const auto srcCount = static_cast<uint32_t>(srcMax - srcMin);
    const size_t bytes = static_cast<size_t>(srcCount) * frameBytes();
    mRaw.resize(bytes);
    readRaw(mDataOffset + static_cast<uint64_t>(srcMin) * frameBytes(), mRaw.data(), bytes);
    decodeFrames(mRaw.data(), srcCount, mDecoded);
    const int64_t decodedFrames = static_cast<int64_t>(srcCount);

    auto sampleAt = [&](double globalPos, float& l, float& r) {
        const double rel = globalPos - static_cast<double>(srcMin);
        if (rel < 0.0 || rel > static_cast<double>(decodedFrames - 1)) {
            l = 0.0f;
            r = 0.0f;
            return;
        }
        const int64_t i0 = static_cast<int64_t>(std::floor(rel));
        const float frac = static_cast<float>(rel - static_cast<double>(i0));
        const int64_t i1 = std::min(i0 + 1, decodedFrames - 1);
        l = mDecoded[i0 * 2] + (mDecoded[i1 * 2] - mDecoded[i0 * 2]) * frac;
        r = mDecoded[i0 * 2 + 1] + (mDecoded[i1 * 2 + 1] - mDecoded[i0 * 2 + 1]) * frac;
    };

    for (int64_t k = 0; k < static_cast<int64_t>(outFrames); ++k) {
        const int64_t n = clipFrame + k;
        const int64_t g = floorDiv(n, kHop);
        float l = 0.0f;
        float r = 0.0f;
        for (int64_t gg = g - 1; gg <= g; ++gg) {
            const int64_t u = n - gg * kHop;
            if (u < 0 || u >= kGrain) {
                continue;
            }
            const double w =
                0.5 - 0.5 * std::cos(kTwoPi * static_cast<double>(u) /
                                     static_cast<double>(kGrain));
            const double src =
                (offset + (static_cast<double>(gg * kHop) +
                 static_cast<double>(kHop) * (1.0 - pitch) +
                 static_cast<double>(u) * pitch) * rate) * step;
            float sl = 0.0f;
            float sr = 0.0f;
            sampleAt(src, sl, sr);
            l += sl * static_cast<float>(w);
            r += sr * static_cast<float>(w);
        }
        const size_t di = (dstFrameOffset + static_cast<size_t>(k)) * 2;
        dst[di] += l * gainL;
        dst[di + 1] += r * gainR;
    }
}
