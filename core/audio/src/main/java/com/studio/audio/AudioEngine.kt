package com.studio.audio

/**
 * JNI boundary for the C++ audio engine.
 *
 * Every function here is a control-path call: it may open/close Oboe streams
 * and touch the filesystem, so it must never be invoked from the audio thread
 * (it always originates on the Android main thread). The Kotlin object is
 * stateless; the engine itself is a process-wide C++ singleton.
 */
object AudioEngine {
    init {
        System.loadLibrary("studioaudio")
    }

    /** Output stream (P0): opens the low-latency silent stream if needed and starts it. */
    external fun start(): Boolean

    /** Output stream (P0): stops and closes the output stream. Idempotent. */
    external fun stop(): Boolean

    /** Output stream (P0): true while the output stream is started and healthy. */
    external fun isRunning(): Boolean

    /**
     * Recording (P1): opens the mic input stream and captures mono PCM16 into the
     * WAV file at [wavPath]. Returns false if the stream or destination cannot be
     * opened. Only one recording can be active at a time.
     */
    external fun startRecording(wavPath: String): Boolean

    /**
     * Recording (P1): closes the input stream, finalises the WAV header and
     * returns the captured duration in milliseconds. Returns 0 when no usable
     * audio was captured (the caller should discard the file).
     */
    external fun stopRecording(): Long
}
