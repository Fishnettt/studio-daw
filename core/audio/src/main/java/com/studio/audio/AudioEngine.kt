package com.studio.audio

/**
 * JNI boundary for the C++ audio engine.
 *
 * These are control-path calls: they may open/close the Oboe stream and can
 * block briefly, so they must never be invoked from the audio thread. They
 * always originate on the Android main thread. The Kotlin object is stateless;
 * the engine itself is a process-wide C++ singleton.
 */
object AudioEngine {
    init {
        System.loadLibrary("studioaudio")
    }

    /** Opens the low-latency output stream if needed and starts it. */
    external fun start(): Boolean

    /** Stops and closes the output stream. Idempotent. */
    external fun stop(): Boolean

    /** True while the output stream is started and healthy. */
    external fun isRunning(): Boolean
}
