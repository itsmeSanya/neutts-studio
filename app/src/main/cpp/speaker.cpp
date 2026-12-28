#include <jni.h>
#include <neutts.h>

#include <mutex>
#include <string>

namespace {

neutts_model *g_model = nullptr;
neutts_voice *g_voice = nullptr;
std::mutex g_mutex;
std::string g_error;

std::string from_jstring(JNIEnv *env, jstring value) {
    if (value == nullptr) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

void close_engine() {
    if (g_voice != nullptr) {
        neutts_voice_close(g_voice);
        g_voice = nullptr;
    }
    if (g_model != nullptr) {
        neutts_model_close(g_model);
        g_model = nullptr;
    }
}

void capture_error(const char *fallback) {
    const char *message = neutts_last_error();
    g_error = (message != nullptr && message[0] != '\0')
        ? message : fallback;
}

}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_neutts_studio_Speaker_nativeOpen(
    JNIEnv *env, jobject,
    jstring folder_value,
    jstring voice_file_value,
    jstring transcript_value,
    jstring language_value,
    jint thread_count
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    close_engine();
    g_error.clear();

    const std::string folder = from_jstring(env, folder_value);
    const std::string voice_file = from_jstring(env, voice_file_value);
    const std::string transcript = from_jstring(env, transcript_value);
    const std::string language = from_jstring(env, language_value);

    if (folder.empty() || voice_file.empty() ||
        transcript.empty() || language.empty()) {
        g_error = "Missing model or voice information.";
        return JNI_FALSE;
    }

    const std::string separator =
        (!folder.empty() && folder.back() == '/') ? "" : "/";
    const std::string directory = folder + separator;
    const std::string backbone =
        directory + "neutts-backbone-q8_0.gguf";
    const std::string decoder =
        directory + "neutts-decoder-q8_0.gguf";
    const std::string data_directory =
        directory + "neutts-data";
    const std::string voice_path = directory + voice_file;

    neutts_options options = neutts_options_default();
    options.n_threads = thread_count > 0 ? thread_count : 0;
    options.data_dir = data_directory.c_str();
    options.neural_engine = NEUTTS_NEURAL_ENGINE_OFF;
    options.telemetry = 0;

    const neutts_status model_status = neutts_model_open(
        backbone.c_str(), decoder.c_str(), &options, &g_model
    );

    if (model_status != NEUTTS_OK) {
        capture_error("NeuTTS could not load the model files.");
        close_engine();
        return JNI_FALSE;
    }

    const neutts_status voice_status = neutts_voice_open(
        g_model, voice_path.c_str(), transcript.c_str(),
        language.c_str(), &g_voice
    );

    if (voice_status != NEUTTS_OK) {
        capture_error("NeuTTS could not load the selected voice.");
        close_engine();
        return JNI_FALSE;
    }

    g_error.clear();
    return JNI_TRUE;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_neutts_studio_Speaker_nativeSpeak(
    JNIEnv *env, jobject, jbyteArray text_value
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_error.clear();

    if (g_model == nullptr || g_voice == nullptr ||
        text_value == nullptr) {
        g_error = "Load a model and voice before generating speech.";
        return nullptr;
    }

    const jsize length = env->GetArrayLength(text_value);
    if (length <= 0) {
        g_error = "Enter some text first.";
        return nullptr;
    }

    std::string text(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(
        text_value, 0, length,
        reinterpret_cast<jbyte *>(&text[0])
    );

    if (env->ExceptionCheck()) {
        g_error = "Could not read the text input.";
        return nullptr;
    }

    neutts_audio *audio = nullptr;
    const neutts_status status = neutts_synthesize(
        g_model, g_voice, text.c_str(), "en", 0, &audio
    );

    if (status != NEUTTS_OK || audio == nullptr) {
        capture_error("Speech generation failed.");
        if (audio != nullptr) neutts_audio_free(audio);
        return nullptr;
    }

    size_t sample_count = 0;
    const float *samples = neutts_audio_samples(audio, &sample_count);

    if (samples == nullptr || sample_count == 0 ||
        sample_count > static_cast<size_t>(0x7fffffff)) {
        g_error = "NeuTTS returned empty or invalid audio.";
        neutts_audio_free(audio);
        return nullptr;
    }

    jfloatArray result =
        env->NewFloatArray(static_cast<jsize>(sample_count));

    if (result == nullptr) {
        g_error = "Not enough memory to prepare the audio.";
        neutts_audio_free(audio);
        return nullptr;
    }

    env->SetFloatArrayRegion(
        result, 0, static_cast<jsize>(sample_count), samples
    );

    neutts_audio_free(audio);

    if (env->ExceptionCheck()) {
        g_error = "Could not transfer the generated audio.";
        return nullptr;
    }

    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_neutts_studio_Speaker_nativeLastError(
    JNIEnv *env, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return env->NewStringUTF(g_error.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_neutts_studio_Speaker_nativeClose(
    JNIEnv *, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    close_engine();
    g_error.clear();
}
