package com.studio.audio

/**
 * JNI boundary for the C++ audio engine.
 *
 * Every function here is a control-path call: it may open/close Oboe streams,
 * touch the filesystem or push a command into the lock-free queue, so it must
 * never be invoked from the audio thread (it always originates on the Android
 * main thread). The Kotlin object is stateless; the engine itself is a
 * process-wide C++ singleton.
 */
object AudioEngine {
    init {
        System.loadLibrary("studioaudio")
    }

    /** Output stream: opens the low-latency stream + render thread if needed and starts it. */
    external fun start(): Boolean

    /** Output stream: stops the render thread and closes the output stream. Idempotent. */
    external fun stop(): Boolean

    /** Output stream: true while the output stream is started and healthy. */
    external fun isRunning(): Boolean

    /**
     * Recording: opens the mic input stream and captures mono PCM16 into the
     * WAV file at [wavPath]. Returns false if the stream or destination cannot be
     * opened. Only one recording can be active at a time.
     */
    external fun startRecording(wavPath: String): Boolean

    /** Opens the mic but gates samples until the count-in finishes. Pair with [startCountIn]. */
    external fun startRecordingDeferred(wavPath: String): Boolean

    /** Click-only pre-roll (bars * beatsPerBar) then transport starts at the last seek position. */
    external fun startCountIn(bpm: Int, beatsPerBar: Int, bars: Int, denominator: Int = 4): Boolean

    external fun isCountingIn(): Boolean
    external fun getCountInRemainingMs(): Long

    /** Measured input + output latency in ms when the mic opened (0 when unsupported). */
    external fun getRecordLatencyMs(): Float
    /**
     * Recording: closes the input stream, finalises the WAV header and
     * returns the captured duration in milliseconds. Returns 0 when no usable
     * audio was captured (the caller should discard the file).
     */
    external fun stopRecording(): Long

    /**
     * Playback timeline: tab-separated TRACK/CLIP lines, e.g.
     * `TRACK\t1.0\t0.0\t0\t0` and `CLIP\t0\t1500\t/abs/path.wav`. Replaces the
     * engine's timeline (mixer state included) and is picked up by the render
     * thread at the next block. False when the stream is not running.
     */
    external fun setTimeline(descriptor: String): Boolean

    external fun play(): Boolean
    external fun pause(): Boolean
    external fun seek(ms: Long): Boolean

    /** Loops the region [0, endMs] when [enabled]; loop end is normally the project duration. */
    external fun setLoop(enabled: Boolean, endMs: Long): Boolean

    external fun setTrackGain(index: Int, gain: Float): Boolean
    external fun setTrackPan(index: Int, pan: Float): Boolean
    external fun setTrackMuted(index: Int, muted: Boolean): Boolean
    external fun setTrackSolo(index: Int, solo: Boolean): Boolean

    /** Per-track 3-band EQ: low shelf 250 Hz, peak 1 kHz, high shelf 4 kHz; each -12..+12 dB. */
    external fun setTrackEq(index: Int, lowDb: Float, midDb: Float, highDb: Float): Boolean

    /** Linear master gain (0..1 on the UI fader), applied after the track sum. */
    external fun setMasterGain(gain: Float): Boolean

    /** Mastering trim in dB (-12..+12), applied with master gain before the limiter. */
    external fun setMasterTrimDb(trimDb: Float): Boolean

    /** Master bus 3-band EQ in dB (-12..+12), applied after fader/trim before the limiter. */
    external fun setMasterEq(lowDb: Float, midDb: Float, highDb: Float): Boolean

    /** Per-drum mixer (live): level 0..1.5; pan -1..1 and reverb/delay sends 0..1. */
    external fun setDrumLevel(sound: Int, level: Float): Boolean
    external fun setDrumMuted(sound: Int, muted: Boolean): Boolean
    external fun setDrumMix(sound: Int, pan: Float, reverb: Float, delay: Float): Boolean

    /** Beat bus strip (live while dragging): gain 0..1.5, pan -1..1, 3-band EQ dB, sends. */
    external fun setBeatGain(gain: Float): Boolean
    external fun setBeatPan(pan: Float): Boolean
    external fun setBeatEq(lowDb: Float, midDb: Float, highDb: Float): Boolean
    external fun setBeatSends(reverb: Float, delay: Float): Boolean

    external fun setTrackSends(index: Int, reverb: Float, delay: Float): Boolean

    external fun setTrackComp(index: Int, enabled: Boolean, thresholdDb: Float, ratio: Float): Boolean
    external fun setTrackGateEnabled(index: Int, enabled: Boolean): Boolean
    external fun setTrackGate(index: Int, thresholdDb: Float, rangeDb: Float): Boolean
    external fun setTrackGateTiming(index: Int, attackMs: Float, holdMs: Float, releaseMs: Float): Boolean
    external fun setTrackCompTiming(index: Int, attackMs: Float, releaseMs: Float, kneeDb: Float): Boolean
    external fun setTrackCompMakeup(index: Int, makeupDb: Float): Boolean
    external fun setTrackDeEss(index: Int, amount: Float): Boolean
    external fun setLimiterEnabled(enabled: Boolean): Boolean
    external fun setLimiterSettings(
        ceilingDb: Float,
        releaseMs: Float,
        lookaheadMs: Float,
        truePeak: Boolean,
    ): Boolean
    external fun setBusGain(index: Int, gain: Float): Boolean
    external fun setBusPan(index: Int, pan: Float): Boolean
    external fun setBusMuted(index: Int, muted: Boolean): Boolean
    external fun setBusSolo(index: Int, solo: Boolean): Boolean
    external fun setBusEq(index: Int, lowDb: Float, midDb: Float, highDb: Float): Boolean
    external fun setBusComp(index: Int, enabled: Boolean, thresholdDb: Float, ratio: Float): Boolean
    external fun setBusCompTiming(index: Int, attackMs: Float, releaseMs: Float, kneeDb: Float): Boolean
    external fun setBusCompMakeup(index: Int, makeupDb: Float): Boolean
    external fun setBusSends(index: Int, reverbSend: Float, delaySend: Float): Boolean

    /** Auditions one synthesized drum hit (0..7) at [velocity] (0..1); works while stopped. */
    external fun previewHit(sound: Int, velocity: Float): Boolean

    /** Auditions one piano-roll synth note ([pitch] MIDI, [synth] 0..2); works while stopped. */
    external fun previewMelody(pitch: Int, velocity: Float, synth: Int): Boolean

    /** Render load estimate 0..1+ (time spent rendering / real-time budget). */
    external fun getCpuLoad(): Float

    /** Master limiter gain reduction in dB (0 when no limiting). */
    external fun getMasterGainReductionDb(): Float

    /** Click track while the transport runs; accents the first beat of each bar. */
    external fun setMetronome(
        enabled: Boolean,
        bpm: Int,
        beatsPerBar: Int,
        denominator: Int = 4,
    ): Boolean

    /** Post-fader track peak level 0..1 for mixer meters (index 0..7). */
    external fun getTrackPeak(index: Int): Float

    /** Post-fader peak level 0..1 for the beat bus meter. */
    external fun getBeatPeak(): Float
    external fun getBusPeak(index: Int): Float

    /** Post-master peak level 0..1 for the master meter. */
    external fun getMasterPeak(): Float

    /**
     * Copies the most recent master output into [out] as interleaved stereo
     * floats (L,R,L,R...). Returns the number of frames copied.
     */
    external fun getMasterScope(out: FloatArray): Int

    /**
     * Offline mixdown: renders the timeline [descriptor] with the same mixer,
     * EQ, pan, sends, limiter and master gain as playback into a 48 kHz stereo
     * WAV at [outPath], 16 or 24 bit. Synchronous; call from a background
     * thread. Returns the duration in ms, or 0 when nothing could be rendered.
     */
    external fun exportWav(descriptor: String, outPath: String, bitDepth: Int): Long

    /**
     * Like [exportWav], but renders at least [minDurationMs] so a frozen track
     * captures FX tails that ring past its last clip.
     */
    external fun exportWavMinDuration(descriptor: String, outPath: String, bitDepth: Int, minDurationMs: Int): Long

    /**
     * Offline monophonic pitch correction ("Tune"). Writes a 48 kHz 24-bit
     * stereo WAV to [outPath] with the same duration as [inPath], snapping
     * voiced frames toward the nearest note of rootPc/scaleId (0 chromatic,
     * 1 major, 2 natural minor), scaled by strength 0..1.
     * Returns [ok, frames, voicedFrames, shiftedFrames, avgAbsCents] or null.
     */
    external fun tuneWav(
        inPath: String,
        outPath: String,
        strength: Float,
        rootPc: Int,
        scaleId: Int,
    ): FloatArray?

    /**
     * Measures a 48 kHz (or any rate) stereo WAV offline: ITU-R BS.1770-4
     * integrated loudness, 4x-interpolated true peak, sample peak and duration.
     * Returns [integratedLufs, truePeakDb, samplePeakDb, durationMs] or null.
     */
    external fun measureLoudness(wavPath: String): FloatArray?

    /** Playhead position in ms as heard from the speaker (render position minus buffered frames). */
    external fun getPositionMs(): Long

    /** Playback state as seen by the render thread (false at end of project or on pause). */
    external fun isPlaying(): Boolean

    /** Number of output callbacks that ran dry while the transport was playing. */
    external fun getUnderrunCount(): Long
}
