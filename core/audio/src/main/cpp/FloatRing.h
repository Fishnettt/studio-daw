#pragma once

#include <atomic>
#include <cstdint>
#include <vector>

// Single-producer / single-consumer ring of interleaved stereo float frames.
//
// Producer: AudioEngine's render thread, which decodes and mixes timeline
// blocks off the real-time path. Consumer: the Oboe output callback, which only
// copies frames into the device buffer. Both sides only touch atomics and
// pre-allocated storage, so neither can block or allocate.
class FloatRing {
public:
    static constexpr uint32_t kChannels = 2;

    explicit FloatRing(uint32_t capacityFrames)
        : mCapacity(capacityFrames),
          mSamples(static_cast<size_t>(capacityFrames) * kChannels, 0.0f) {}

    uint32_t capacityFrames() const noexcept { return mCapacity; }

    uint32_t availableToRead() const noexcept {
        return mWrite.load(std::memory_order_acquire) - mRead.load(std::memory_order_relaxed);
    }

    uint32_t availableToWrite() const noexcept {
        return mCapacity - availableToRead();
    }

    // Copies up to `frames` stereo frames; returns the number written.
    uint32_t write(const float* interleaved, uint32_t frames) noexcept {
        const uint32_t writeIndex = mWrite.load(std::memory_order_relaxed);
        const uint32_t readIndex = mRead.load(std::memory_order_acquire);
        const uint32_t free = mCapacity - (writeIndex - readIndex);
        const uint32_t count = frames < free ? frames : free;
        if (count == 0) {
            return 0;
        }
        const uint32_t start = writeIndex & (mCapacity - 1);
        const uint32_t first = (mCapacity - start) < count ? (mCapacity - start) : count;
        copyFrames(start, interleaved, first);
        if (count > first) {
            copyFrames(0, interleaved + static_cast<size_t>(first) * kChannels, count - first);
        }
        mWrite.store(writeIndex + count, std::memory_order_release);
        return count;
    }

    // Copies up to `frames` stereo frames into `dst`; returns the number read.
    // Any remainder in `dst` is left untouched for the caller to zero.
    uint32_t read(float* dst, uint32_t frames) noexcept {
        const uint32_t readIndex = mRead.load(std::memory_order_relaxed);
        const uint32_t writeIndex = mWrite.load(std::memory_order_acquire);
        const uint32_t available = writeIndex - readIndex;
        const uint32_t count = frames < available ? frames : available;
        if (count == 0) {
            return 0;
        }
        const uint32_t start = readIndex & (mCapacity - 1);
        const uint32_t first = (mCapacity - start) < count ? (mCapacity - start) : count;
        copyOut(start, dst, first);
        if (count > first) {
            copyOut(0, dst + static_cast<size_t>(first) * kChannels, count - first);
        }
        mRead.store(readIndex + count, std::memory_order_release);
        return count;
    }

    // Only valid while producer and consumer are both quiescent.
    void reset() noexcept {
        mWrite.store(0, std::memory_order_relaxed);
        mRead.store(0, std::memory_order_relaxed);
    }

private:
    void copyFrames(uint32_t frameIndex, const float* src, uint32_t frames) noexcept {
        float* dst = mSamples.data() + static_cast<size_t>(frameIndex) * kChannels;
        for (size_t i = 0; i < static_cast<size_t>(frames) * kChannels; ++i) {
            dst[i] = src[i];
        }
    }

    void copyOut(uint32_t frameIndex, float* dst, uint32_t frames) noexcept {
        const float* src = mSamples.data() + static_cast<size_t>(frameIndex) * kChannels;
        for (size_t i = 0; i < static_cast<size_t>(frames) * kChannels; ++i) {
            dst[i] = src[i];
        }
    }

    uint32_t mCapacity;
    std::vector<float> mSamples;
    std::atomic<uint32_t> mWrite{0};
    std::atomic<uint32_t> mRead{0};
};
