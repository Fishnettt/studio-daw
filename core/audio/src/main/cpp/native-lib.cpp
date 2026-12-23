#include <jni.h>

#include <string>

#include "AudioEngine.h"

namespace {
AudioEngine& engine() {
    return *AudioEngine::instance();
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
Java_com_studio_audio_AudioEngine_startRecording(JNIEnv* env, jobject /*thiz*/, jstring wavPath) {
    if (wavPath == nullptr) {
        return JNI_FALSE;
    }
    const char* chars = env->GetStringUTFChars(wavPath, nullptr);
    if (chars == nullptr) {
        return JNI_FALSE;
    }
    // Copy on the control thread (JNI strings must not be held), then release.
    const std::string path(chars);
    env->ReleaseStringUTFChars(wavPath, chars);
    return engine().startRecording(path) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_studio_audio_AudioEngine_stopRecording(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jlong>(engine().stopRecording());
}

} // extern "C"
