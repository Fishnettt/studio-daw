#pragma once

#include <atomic>
#include <cstdint>
#include <type_traits>

// Lock-free single-producer / single-consumer ring buffer.
//
// WHY: the UI thread produces control changes through JNI while the render
// thread consumes them. Anything that can block (a mutex, an allocation, file
// I/O) on the audio path causes dropouts, so commands travel through this
// fixed-size ring instead. The UI only pushes; the render thread only pops.
template <typename T, uint32_t Capacity>
class SpscQueue {
    static_assert(Capacity > 0 && (Capacity & (Capacity - 1)) == 0,
                  "Capacity must be a power of two");
    static_assert(std::is_trivially_copyable<T>::value,
                  "Commands must be trivially copyable");

public:
    bool tryPush(const T& value) noexcept {
        const uint32_t write = mWrite.load(std::memory_order_relaxed);
        const uint32_t next = (write + 1) & kMask;
        if (next == mRead.load(std::memory_order_acquire)) {
            return false; // full: control side decides what to do, never the audio thread
        }
        mSlots[write] = value;
        mWrite.store(next, std::memory_order_release);
        return true;
    }

    bool tryPop(T& out) noexcept {
        const uint32_t read = mRead.load(std::memory_order_relaxed);
        if (read == mWrite.load(std::memory_order_acquire)) {
            return false; // empty
        }
        out = mSlots[read];
        mRead.store((read + 1) & kMask, std::memory_order_release);
        return true;
    }

    // Only valid while both producer and consumer are quiescent (used by the
    // control thread between sessions, never from the audio thread).
    void reset() noexcept {
        mWrite.store(0, std::memory_order_relaxed);
        mRead.store(0, std::memory_order_relaxed);
    }

private:
    static constexpr uint32_t kMask = Capacity - 1;
    T mSlots[Capacity]{};
    std::atomic<uint32_t> mWrite{0};
    std::atomic<uint32_t> mRead{0};
};

// Fixed-layout command. P2 adds transport, mixer and timeline commands; the
// POD layout is what lets the queue stay allocation-free on the audio side.
enum class CommandType : uint8_t {
    Noop = 0,
    Play,
    Pause,
    Seek,          // value = position in ms
    SetLoop,       // index = enabled (0/1), value = loop end in ms (loop starts at 0)
    SetTrackGain,  // index = track, value = linear gain
    SetTrackPan,   // index = track, value = -1 (left) .. 1 (right)
    SetTrackMuted, // index = track, value > 0.5 = muted
    SetTrackSolo,  // index = track, value > 0.5 = solo
    SetTrackEq,    // index = track, value/value2/value3 = low/mid/high dB
    SetMasterGain, // value = linear master gain
    SetMasterTrim, // value = linear mastering trim (0.25..4)
    SetMasterEq,   // value/value2/value3 = low/mid/high dB
    SetDrumLevel,  // index = sound, value = level (0..1.5)
    SetDrumMuted,  // index = sound, value > 0.5 = muted
    SetDrumMix,    // index = sound, value = pan, value2 = reverb, value3 = delay
    SetBusGain,    // index = bus, value = linear gain
    SetBusPan,     // index = bus, value = -1..1
    SetBusMuted,   // index = bus, value > 0.5 = muted
    SetBusSolo,    // index = bus, value > 0.5 = solo
    SetBusEq,      // index = bus, value/value2/value3 = low/mid/high dB
    SetBusComp,    // index = bus, value = enabled, value2 = threshold dB, value3 = ratio
    SetBusCompTiming, // index = bus, value = attack ms, value2 = release ms, value3 = knee dB
    SetBusCompMakeup, // index = bus, value = makeup dB
    SetBusSends,   // index = bus, value = reverb send, value2 = delay send
    SetMetronome,  // index = enabled, value = bpm, value2 = beats per bar
    SetTimeline,   // ptr = ownership of a heap Timeline built on the control thread
    StartCountIn,  // index = bars, value = bpm, value2 = beats per bar
    SetTrackSends, // index = track, value = reverb send, value2 = delay send (0..1)
    SetLimiter,    // index = enabled (0/1)
    SetLimiterSettings,  // value = ceiling dBFS (-6..0), value2 = release ms (20..500)
    SetTrackComp,  // index = track, value = threshold dB, value2 = ratio, value3 = enabled
    SetTrackDeEss, // index = track, value = de-esser amount (0..1)
    SetTrackGateEnabled,  // index = track, value > 0.5 = gate on
    SetTrackGate,         // index = track, value = threshold dB, value2 = range dB
    SetTrackGateTiming,   // index = track, value = attack ms, value2 = hold ms, value3 = release ms
    SetTrackCompTiming,   // index = track, value = attack ms, value2 = release ms, value3 = knee dB
    SetTrackCompMakeup,   // index = track, value = makeup gain dB
    PreviewHit,    // index = drum sound (0..7), value = velocity (0..1)
    PreviewMelody, // index = midi pitch, value = velocity, value2 = synth (0..2)
    SetBeatGain,   // value = beat bus gain (0..1.5)
    SetBeatPan,    // value = beat bus pan (-1..1)
    SetBeatEq,     // value/value2/value3 = low/mid/high dB
    SetBeatSends,  // value = reverb send, value2 = delay send (0..1)
};

struct StudioCommand {
    CommandType type = CommandType::Noop;
    int32_t index = 0;
    float value = 0.0f;
    float value2 = 0.0f;
    float value3 = 0.0f;
    uintptr_t ptr = 0;
};

using CommandQueue = SpscQueue<StudioCommand, 64>;
