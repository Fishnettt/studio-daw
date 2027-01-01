#include <jni.h>

#include <string>

#include "AudioEngine.h"
#include "Loudness.h"
#include "PitchFix.h"

namespace {
AudioEngine& engine() {
    return *AudioEngine::instance();
}

bool jstringToStd(JNIEnv* env, jstring value, std::string& out) {
    if (value == nullptr) {
        return false;
    }
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        return false;
    }
    // Copy on the control thread (JNI strings must not be held), then release.
    out.assign(chars);
    env->ReleaseStringUTFChars(value, chars);
    return true;
}
} // namespace

extern "C" {

// Kotlin: com.studio.audio.AudioEngine (object) - instance native methods.
JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_start(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_stop(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().stop() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_isRunning(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().isRunning() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackSends(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                                jfloat reverb, jfloat delay) {
    return engine().setTrackSends(static_cast<int>(index), static_cast<float>(reverb),
                                  static_cast<float>(delay))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackComp(JNIEnv* /*env*/, jobject /*thiz*/,
                                                   jint index, jboolean enabled,
                                                   jfloat thresholdDb, jfloat ratio) {
    return engine().setTrackComp(static_cast<int>(index), enabled == JNI_TRUE,
                                 static_cast<float>(thresholdDb),
                                 static_cast<float>(ratio))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackGateEnabled(JNIEnv* /*env*/, jobject /*thiz*/,
                                                      jint index, jboolean enabled) {
    return engine().setTrackGateEnabled(static_cast<int>(index), enabled == JNI_TRUE)
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackGate(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                               jfloat thresholdDb, jfloat rangeDb) {
    return engine().setTrackGate(static_cast<int>(index), static_cast<float>(thresholdDb),
                                 static_cast<float>(rangeDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackGateTiming(JNIEnv* /*env*/, jobject /*thiz*/,
                                                     jint index, jfloat attackMs, jfloat holdMs,
                                                     jfloat releaseMs) {
    return engine().setTrackGateTiming(static_cast<int>(index), static_cast<float>(attackMs),
                                       static_cast<float>(holdMs),
                                       static_cast<float>(releaseMs))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackCompTiming(JNIEnv* /*env*/, jobject /*thiz*/,
                                                     jint index, jfloat attackMs, jfloat releaseMs,
                                                     jfloat kneeDb) {
    return engine().setTrackCompTiming(static_cast<int>(index), static_cast<float>(attackMs),
                                       static_cast<float>(releaseMs), static_cast<float>(kneeDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackCompMakeup(JNIEnv* /*env*/, jobject /*thiz*/,
                                                     jint index, jfloat makeupDb) {
    return engine().setTrackCompMakeup(static_cast<int>(index), static_cast<float>(makeupDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackDeEss(JNIEnv* /*env*/, jobject /*thiz*/,
                                                jint index, jfloat amount) {
    return engine().setTrackDeEss(static_cast<int>(index), static_cast<float>(amount))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setLimiterSettings(JNIEnv* /*env*/, jobject /*thiz*/,
                                                     jfloat ceilingDb, jfloat releaseMs,
                                                     jfloat lookaheadMs, jboolean truePeak) {
    return engine().setLimiterSettings(static_cast<float>(ceilingDb),
                                       static_cast<float>(releaseMs),
                                       static_cast<float>(lookaheadMs),
                                       truePeak == JNI_TRUE)
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setLimiterEnabled(JNIEnv* /*env*/, jobject /*thiz*/,
                                                    jboolean enabled) {
    return engine().setLimiterEnabled(enabled == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_previewHit(JNIEnv* /*env*/, jobject /*thiz*/,
                                             jint sound, jfloat velocity) {
    return engine().previewHit(static_cast<int>(sound),
                               static_cast<float>(velocity)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_previewMelody(JNIEnv* /*env*/, jobject /*thiz*/,
                                                jint pitch, jfloat velocity, jint synth) {
    return engine().previewMelody(static_cast<int>(pitch),
                                  static_cast<float>(velocity),
                                  static_cast<int>(synth)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getCpuLoad(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(engine().cpuLoad());
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getMasterGainReductionDb(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(engine().masterGainReductionDb());
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_startRecording(JNIEnv* env, jobject /*thiz*/, jstring wavPath) {
    std::string path;
    if (!jstringToStd(env, wavPath, path)) {
        return JNI_FALSE;
    }
    return engine().startRecording(path) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_startRecordingDeferred(JNIEnv* env, jobject /*thiz*/,
                                                         jstring wavPath) {
    std::string path;
    if (!jstringToStd(env, wavPath, path)) {
        return JNI_FALSE;
    }
    return engine().startRecordingDeferred(path) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_startCountIn(JNIEnv* /*env*/, jobject /*thiz*/, jint bpm,
                                               jint beatsPerBar, jint bars, jint denominator) {
    return engine().startCountIn(static_cast<int>(bpm), static_cast<int>(beatsPerBar),
                                 static_cast<int>(bars), static_cast<int>(denominator))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_isCountingIn(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().isCountingIn() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_getCountInRemainingMs(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jlong>(engine().countInRemainingMs());
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getRecordLatencyMs(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(engine().recordLatencyMs());
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_stopRecording(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jlong>(engine().stopRecording());
}

// --- P2 timeline / transport / mixer ---

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTimeline(JNIEnv* env, jobject /*thiz*/, jstring descriptor) {
    std::string text;
    if (!jstringToStd(env, descriptor, text)) {
        return JNI_FALSE;
    }
    return engine().setTimeline(text) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_play(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().play() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_pause(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().pause() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_seek(JNIEnv* /*env*/, jobject /*thiz*/, jlong ms) {
    return engine().seek(static_cast<long long>(ms)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setLoop(JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled,
                                          jlong endMs) {
    return engine().setLoop(enabled == JNI_TRUE, static_cast<long long>(endMs)) ? JNI_TRUE
                                                                                : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackGain(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                               jfloat gain) {
    return engine().setTrackGain(static_cast<int>(index), static_cast<float>(gain)) ? JNI_TRUE
                                                                                   : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackPan(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                              jfloat pan) {
    return engine().setTrackPan(static_cast<int>(index), static_cast<float>(pan)) ? JNI_TRUE
                                                                                 : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackMuted(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                                jboolean muted) {
    return engine().setTrackMuted(static_cast<int>(index), muted == JNI_TRUE) ? JNI_TRUE
                                                                              : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackSolo(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                               jboolean solo) {
    return engine().setTrackSolo(static_cast<int>(index), solo == JNI_TRUE) ? JNI_TRUE
                                                                            : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setTrackEq(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                             jfloat lowDb, jfloat midDb, jfloat highDb) {
    return engine().setTrackEq(static_cast<int>(index), static_cast<float>(lowDb),
                               static_cast<float>(midDb), static_cast<float>(highDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusGain(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                             jfloat gain) {
    return engine().setBusGain(static_cast<int>(index), static_cast<float>(gain)) ? JNI_TRUE
                                                                                  : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusPan(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                            jfloat pan) {
    return engine().setBusPan(static_cast<int>(index), static_cast<float>(pan)) ? JNI_TRUE
                                                                                : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusMuted(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                              jboolean muted) {
    return engine().setBusMuted(static_cast<int>(index), muted == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusSolo(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                             jboolean solo) {
    return engine().setBusSolo(static_cast<int>(index), solo == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusComp(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                             jboolean enabled, jfloat thresholdDb, jfloat ratio) {
    return engine().setBusComp(static_cast<int>(index), enabled == JNI_TRUE,
                               static_cast<float>(thresholdDb), static_cast<float>(ratio))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusCompTiming(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                                   jfloat attackMs, jfloat releaseMs,
                                                   jfloat kneeDb) {
    return engine().setBusCompTiming(static_cast<int>(index), static_cast<float>(attackMs),
                                     static_cast<float>(releaseMs), static_cast<float>(kneeDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusCompMakeup(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                                   jfloat makeupDb) {
    return engine().setBusCompMakeup(static_cast<int>(index), static_cast<float>(makeupDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusSends(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                              jfloat reverbSend, jfloat delaySend) {
    return engine().setBusSends(static_cast<int>(index), static_cast<float>(reverbSend),
                                static_cast<float>(delaySend))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBusEq(JNIEnv* /*env*/, jobject /*thiz*/, jint index,
                                           jfloat lowDb, jfloat midDb, jfloat highDb) {
    return engine().setBusEq(static_cast<int>(index), static_cast<float>(lowDb),
                             static_cast<float>(midDb), static_cast<float>(highDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setDrumLevel(JNIEnv* /*env*/, jobject /*thiz*/, jint sound,
                                               jfloat level) {
    return engine().setDrumLevel(static_cast<int>(sound), static_cast<float>(level)) ? JNI_TRUE
                                                                                      : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setDrumMuted(JNIEnv* /*env*/, jobject /*thiz*/, jint sound,
                                               jboolean muted) {
    return engine().setDrumMuted(static_cast<int>(sound), muted == JNI_TRUE) ? JNI_TRUE
                                                                             : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setDrumMix(JNIEnv* /*env*/, jobject /*thiz*/, jint sound,
                                             jfloat pan, jfloat reverb, jfloat delay) {
    return engine().setDrumMix(static_cast<int>(sound), static_cast<float>(pan),
                               static_cast<float>(reverb), static_cast<float>(delay))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setMasterEq(JNIEnv* /*env*/, jobject /*thiz*/, jfloat lowDb,
                                              jfloat midDb, jfloat highDb) {
    return engine().setMasterEq(static_cast<float>(lowDb), static_cast<float>(midDb),
                                static_cast<float>(highDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setMasterGain(JNIEnv* /*env*/, jobject /*thiz*/, jfloat gain) {
    return engine().setMasterGain(static_cast<float>(gain)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setMasterTrimDb(JNIEnv* /*env*/, jobject /*thiz*/, jfloat trimDb) {
    return engine().setMasterTrimDb(static_cast<float>(trimDb)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloatArray JNICALL
Java_com_studio_audio_AudioEngine_tuneWav(JNIEnv* env, jobject /*thiz*/, jstring inPath,
                                          jstring outPath, jfloat strength, jint rootPc,
                                          jint scaleId) {
    std::string input;
    std::string output;
    if (!jstringToStd(env, inPath, input) || !jstringToStd(env, outPath, output)) {
        return nullptr;
    }
    studio::TuneResult result;
    if (!studio::tuneWavFile(input, output, static_cast<float>(strength), static_cast<int>(rootPc),
                             static_cast<int>(scaleId), &result)) {
        return nullptr;
    }
    jfloatArray array = env->NewFloatArray(5);
    if (array == nullptr) {
        return nullptr;
    }
    const jfloat values[5] = {
        1.0f,
        static_cast<jfloat>(result.frames),
        static_cast<jfloat>(result.voicedFrames),
        static_cast<jfloat>(result.shiftedFrames),
        result.avgAbsCents,
    };
    env->SetFloatArrayRegion(array, 0, 5, values);
    return array;
}

JNIEXPORT jfloatArray JNICALL
Java_com_studio_audio_AudioEngine_measureLoudness(JNIEnv* env, jobject /*thiz*/, jstring wavPath) {
    std::string path;
    if (!jstringToStd(env, wavPath, path)) {
        return nullptr;
    }
    studio::LoudnessResult result;
    if (!studio::measureWavLoudness(path, &result) || !result.ok) {
        return nullptr;
    }
    jfloatArray array = env->NewFloatArray(4);
    if (array == nullptr) {
        return nullptr;
    }
    const jfloat values[4] = {
        static_cast<jfloat>(result.integratedLufs),
        static_cast<jfloat>(result.truePeakDb),
        static_cast<jfloat>(result.samplePeakDb),
        static_cast<jfloat>(result.durationMs),
    };
    env->SetFloatArrayRegion(array, 0, 4, values);
    return array;
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_exportWav(JNIEnv* env, jobject /*thiz*/, jstring descriptor,
                                            jstring outPath, jint bitDepth) {
    std::string text;
    std::string path;
    if (!jstringToStd(env, descriptor, text) || !jstringToStd(env, outPath, path)) {
        return 0;
    }
    return static_cast<jlong>(
        engine().exportWav(text, path, static_cast<int>(bitDepth)));
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_exportWavMinDuration(JNIEnv* env, jobject /*thiz*/,
                                                       jstring descriptor, jstring outPath,
                                                       jint bitDepth, jint minDurationMs) {
    std::string text;
    std::string path;
    if (!jstringToStd(env, descriptor, text) || !jstringToStd(env, outPath, path)) {
        return 0;
    }
    return static_cast<jlong>(
        engine().exportWav(text, path, static_cast<int>(bitDepth),
                           static_cast<long long>(minDurationMs)));
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setMetronome(JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled,
                                               jint bpm, jint beatsPerBar, jint denominator) {
    return engine().setMetronome(enabled == JNI_TRUE, static_cast<int>(bpm),
                                 static_cast<int>(beatsPerBar), static_cast<int>(denominator))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBeatGain(JNIEnv* /*env*/, jobject /*thiz*/, jfloat gain) {
    return engine().setBeatGain(static_cast<float>(gain)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBeatPan(JNIEnv* /*env*/, jobject /*thiz*/, jfloat pan) {
    return engine().setBeatPan(static_cast<float>(pan)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBeatEq(JNIEnv* /*env*/, jobject /*thiz*/, jfloat lowDb,
                                            jfloat midDb, jfloat highDb) {
    return engine().setBeatEq(static_cast<float>(lowDb), static_cast<float>(midDb),
                              static_cast<float>(highDb))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_setBeatSends(JNIEnv* /*env*/, jobject /*thiz*/, jfloat reverb,
                                               jfloat delay) {
    return engine().setBeatSends(static_cast<float>(reverb), static_cast<float>(delay))
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getBeatPeak(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(engine().beatPeak());
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getBusPeak(JNIEnv* /*env*/, jobject /*thiz*/, jint index) {
    return static_cast<jfloat>(engine().busPeak(static_cast<int>(index)));
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getTrackPeak(JNIEnv* /*env*/, jobject /*thiz*/, jint index) {
    return static_cast<jfloat>(engine().trackPeak(static_cast<int>(index)));
}

JNIEXPORT jfloat JNICALL
Java_com_studio_audio_AudioEngine_getMasterPeak(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(engine().masterPeak());
}

JNIEXPORT jint JNICALL
Java_com_studio_audio_AudioEngine_getMasterScope(JNIEnv* env, jobject /*thiz*/, jfloatArray out) {
    if (out == nullptr) {
        return 0;
    }
    const jsize len = env->GetArrayLength(out);
    const size_t frameCapacity = static_cast<size_t>(len) / 2;
    if (frameCapacity == 0) {
        return 0;
    }
    static std::vector<float> scratch;
    if (scratch.size() < frameCapacity * 2) {
        scratch.resize(frameCapacity * 2);
    }
    const size_t frames = engine().readMasterScope(scratch.data(), frameCapacity);
    if (frames > 0) {
        env->SetFloatArrayRegion(out, 0, static_cast<jsize>(frames * 2), scratch.data());
    }
    return static_cast<jint>(frames);
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_getPositionMs(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jlong>(engine().positionMs());
}

JNIEXPORT jboolean JNICALL
Java_com_studio_audio_AudioEngine_isPlaying(JNIEnv* /*env*/, jobject /*thiz*/) {
    return engine().isPlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_getUnderrunCount(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jlong>(engine().underrunCount());
}

} // extern "C"
