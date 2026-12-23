#include <jni.h>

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

} // extern "C"
