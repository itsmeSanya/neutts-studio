#include <jni.h>
#include <neutts.h>

#include <mutex>
#include <string>
#include <cstdint>
#include <atomic>
#include <vector>

namespace {

neutts_model *g_model = nullptr;
neutts_voice *g_voice = nullptr;
std::mutex g_mutex;
std::string g_error;
std::atomic<bool> g_cancel_requested{false};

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
        ? message
        : fallback;
}

bool open_model(const std::string &folder, int thread_count) {
    const std::string separator =
        (!folder.empty() && folder.back() == '/') ? "" : "/";

    const std::string directory = folder + separator;
    const std::string backbone =
        directory + "neutts-backbone-q8_0.gguf";
    const std::string decoder =
        directory + "neutts-decoder-q8_0.gguf";
    const std::string data_directory =
        directory + "neutts-data";

    neutts_options options = neutts_options_default();
    options.n_threads = thread_count > 0 ? thread_count : 0;
    options.data_dir = data_directory.c_str();
    options.neural_engine = NEUTTS_NEURAL_ENGINE_OFF;
    options.telemetry = 0;

    const neutts_status status = neutts_model_open(
        backbone.c_str(),
        decoder.c_str(),
        &options,
        &g_model
    );

    if (status != NEUTTS_OK) {
        capture_error("NeuTTS could not load the model files.");
        close_engine();
        return false;
    }

    return true;
}

}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_neutts_studio_Speaker_nativeOpen(
    JNIEnv *env,
    jobject,
    jstring folder_value,
    jstring voice_file_value,
    jstring transcript_value,
    jstring language_value,
    jint thread_count
) {
    std::lock_guard<std::mutex> lock(g_mutex);

    close_engine();
    g_cancel_requested.store(false);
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

    if (!open_model(folder, thread_count)) {
        return JNI_FALSE;
    }

    const std::string separator =
        (!folder.empty() && folder.back() == '/') ? "" : "/";

    const std::string voice_path =
        folder + separator + voice_file;

    const neutts_status status = neutts_voice_open(
        g_model,
        voice_path.c_str(),
        transcript.c_str(),
        language.c_str(),
        &g_voice
    );

    if (status != NEUTTS_OK) {
        capture_error("NeuTTS could not load the selected voice.");
        close_engine();
        return JNI_FALSE;
    }

    g_error.clear();
    return JNI_TRUE;
}

namespace {

struct StreamAudioBuffer {
    std::vector<float> samples;
};

int collect_stream_audio(const float *samples, size_t count, void *user) {
    if (g_cancel_requested.load()) return 0;
    if (samples == nullptr || count == 0 || user == nullptr) return 1;
    auto *buffer = static_cast<StreamAudioBuffer *>(user);
    if (count > static_cast<size_t>(0x7fffffff) - buffer->samples.size()) {
        g_error = "Generated audio is too large to return to Android.";
        g_cancel_requested.store(true);
        return 0;
    }
    try {
        buffer->samples.insert(buffer->samples.end(), samples, samples + count);
    } catch (...) {
        try {
            g_error = "Not enough memory to collect generated audio.";
        } catch (...) {
        }
        g_cancel_requested.store(true);
        return 0;
    }
    return g_cancel_requested.load() ? 0 : 1;
}

}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_neutts_studio_Speaker_nativeSpeak(
    JNIEnv *env,
    jobject,
    jbyteArray text_value
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_error.clear();

    if (g_model == nullptr || g_voice == nullptr || text_value == nullptr) {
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
        text_value,
        0,
        length,
        reinterpret_cast<jbyte *>(&text[0])
    );
    if (env->ExceptionCheck()) {
        g_error = "Could not read the text input.";
        return nullptr;
    }

    StreamAudioBuffer buffer;
    neutts_audio *audio = nullptr;
    const neutts_status status = neutts_synthesize_stream(
        g_model,
        g_voice,
        text.c_str(),
        "en",
        0,
        collect_stream_audio,
        &buffer,
        &audio
    );

    if (g_cancel_requested.load()) {
        g_error = "Speech generation cancelled by user.";
        if (audio != nullptr) neutts_audio_free(audio);
        return nullptr;
    }

    if (status != NEUTTS_OK) {
        capture_error("Speech generation failed.");
        if (audio != nullptr) neutts_audio_free(audio);
        return nullptr;
    }

    if (audio != nullptr) neutts_audio_free(audio);

    if (buffer.samples.empty()) {
        g_error = "NeuTTS returned empty audio.";
        return nullptr;
    }

    jfloatArray result = env->NewFloatArray(
        static_cast<jsize>(buffer.samples.size())
    );
    if (result == nullptr) {
        g_error = "Not enough memory to prepare the audio.";
        return nullptr;
    }

    env->SetFloatArrayRegion(
        result,
        0,
        static_cast<jsize>(buffer.samples.size()),
        buffer.samples.data()
    );
    if (env->ExceptionCheck()) {
        g_error = "Could not transfer the generated audio.";
        return nullptr;
    }

    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_neutts_studio_Speaker_nativeCancel(
    JNIEnv *,
    jobject
) {
    g_cancel_requested.store(true);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_neutts_studio_Speaker_nativeCreateVoice(
    JNIEnv *env,
    jobject,
    jstring folder_value,
    jstring encoder_file_value,
    jfloatArray samples_value,
    jint sample_rate,
    jstring transcript_value,
    jstring language_value,
    jstring output_file_value,
    jint thread_count
) {
    std::lock_guard<std::mutex> lock(g_mutex);

    close_engine();
    g_error.clear();

    const std::string folder = from_jstring(env, folder_value);
    const std::string encoder_file =
        from_jstring(env, encoder_file_value);
    const std::string transcript =
        from_jstring(env, transcript_value);
    const std::string language =
        from_jstring(env, language_value);
    const std::string output_file =
        from_jstring(env, output_file_value);

    if (folder.empty() || encoder_file.empty() ||
        transcript.empty() || language.empty() ||
        output_file.empty() || samples_value == nullptr) {
        g_error = "Missing custom voice information.";
        return JNI_FALSE;
    }

    if (sample_rate < 8000 || sample_rate > 192000) {
        g_error = "Audio sample rate must be between 8000 and 192000 Hz.";
        return JNI_FALSE;
    }

    const jsize sample_count =
        env->GetArrayLength(samples_value);

    if (sample_count <= 0) {
        g_error = "The selected audio contains no samples.";
        return JNI_FALSE;
    }

    if (!open_model(folder, thread_count)) {
        return JNI_FALSE;
    }

    const std::string separator =
        (!folder.empty() && folder.back() == '/') ? "" : "/";

    const std::string encoder_path =
        folder + separator + encoder_file;

    const std::string output_path =
        folder + separator + output_file;

    jboolean is_copy = JNI_FALSE;

    jfloat *samples = env->GetFloatArrayElements(
        samples_value,
        &is_copy
    );

    if (samples == nullptr) {
        g_error = "Could not access the selected audio samples.";
        close_engine();
        return JNI_FALSE;
    }

    uint32_t warnings = 0;

    const neutts_status status = neutts_voice_create_ex(
        g_model,
        encoder_path.c_str(),
        samples,
        static_cast<size_t>(sample_count),
        static_cast<int>(sample_rate),
        transcript.c_str(),
        language.c_str(),
        output_path.c_str(),
        &warnings
    );

    env->ReleaseFloatArrayElements(
        samples_value,
        samples,
        JNI_ABORT
    );

    close_engine();

    if (status != NEUTTS_OK) {
        capture_error("Custom voice creation failed.");
        return JNI_FALSE;
    }

    g_error.clear();

    if (warnings != 0) {
        g_error = "Voice created with quality warnings: " +
            std::to_string(warnings);
    }

    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_neutts_studio_Speaker_nativeLastError(
    JNIEnv *env,
    jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return env->NewStringUTF(g_error.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_neutts_studio_Speaker_nativeClose(
    JNIEnv *,
    jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);

    close_engine();
    g_error.clear();
}
