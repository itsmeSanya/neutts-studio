#include <jni.h>
#include "g2p.h"
#include "tts.h"
#include <algorithm>
#include <atomic>
#include <climits>
#include <cmath>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::unique_ptr<TtsModel> g_model;
std::unique_ptr<HindiG2P> g_frontend;
std::mutex g_mutex;
std::atomic<bool> g_cancel_requested{false};
std::string g_error;

std::string from_jstring(JNIEnv *env, jstring value) {
    if (value == nullptr) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
void close_model() { g_frontend.reset(); g_model.reset(); }
void set_error(const char *message) {
    try { g_error = message == nullptr ? "Tiny Voca Hindi operation failed." : message; } catch (...) {}
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_neutts_studio_TinyVocaHindiSpeaker_nativeOpen(JNIEnv *env, jobject, jstring path_value, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    close_model();
    g_cancel_requested.store(false);
    g_error.clear();
    const std::string path = from_jstring(env, path_value);
    if (path.empty()) { set_error("Tiny Voca Hindi model path is missing."); return JNI_FALSE; }
    try {
        g_model = TtsModel::load(path, std::max(1, static_cast<int>(threads)));
        if (!g_model) { set_error("Tiny Voca Hindi could not load the GGUF model."); return JNI_FALSE; }
        if (g_model->sample_rate() != 24000) {
            close_model(); set_error("Unsupported Tiny Voca Hindi sample rate."); return JNI_FALSE;
        }
        g_frontend = std::make_unique<HindiG2P>(g_model->symbols());
        g_error.clear();
        return JNI_TRUE;
    } catch (const std::exception &error) {
        close_model(); set_error(error.what()); return JNI_FALSE;
    } catch (...) {
        close_model(); set_error("Unknown error while loading Tiny Voca Hindi."); return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_neutts_studio_TinyVocaHindiSpeaker_nativeSynthesize(JNIEnv *env, jobject, jbyteArray text_value, jstring style_value) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_error.clear();
    if (!g_model || !g_frontend || text_value == nullptr) {
        set_error("Load the Tiny Voca Hindi model before generating speech."); return nullptr;
    }
    const jsize length = env->GetArrayLength(text_value);
    if (length <= 0) { set_error("Enter Hindi text before generating speech."); return nullptr; }
    std::string text(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(text_value, 0, length, reinterpret_cast<jbyte *>(&text[0]));
    if (env->ExceptionCheck()) { set_error("Could not read the Hindi text input."); return nullptr; }
    try {
        const std::string normalized = normalize_text(text);
        const std::string style_name = from_jstring(env, style_value);
        const auto &styles = g_model->styles();
        const auto found = std::find(styles.begin(), styles.end(), style_name);
        if (found == styles.end()) {
            set_error("Unsupported Tiny Voca Hindi speaking style.");
            return nullptr;
        }
        const int style_index = static_cast<int>(std::distance(styles.begin(), found));
        const int token_limit = std::max(1, g_model->max_tokens() - 12);
        std::vector<std::vector<float>> waves;

        std::function<void(const std::string &)> read_piece = [&](const std::string &piece) {
            if (g_cancel_requested.load()) {
                throw std::runtime_error("Speech generation cancelled by user.");
            }
            Phonemized phonemized;
            try {
                phonemized = g_frontend->phonemize(piece);
            } catch (const NothingToPronounce &) {
                return;
            }

            if (static_cast<int>(phonemized.ids.size()) <= token_limit) {
                try {
                    TtsOptions options;
                    options.style = style_index;
                    options.speed = 1.0f;
                    options.seed = static_cast<uint64_t>(waves.size());
                    std::vector<float> wave = g_model->synthesize(
                        phonemized.ids,
                        phonemized.stress,
                        options
                    );
                    if (g_cancel_requested.load()) {
                        throw std::runtime_error("Speech generation cancelled by user.");
                    }
                    if (!wave.empty()) waves.push_back(std::move(wave));
                    return;
                } catch (const UtteranceTooLong &) {
                    // Fall through to the upstream sentence/phrase splitter.
                }
            }

            const std::vector<std::string> parts = shorter(piece);
            if (parts.empty()) {
                throw std::runtime_error("A single Hindi word is too long for this model.");
            }
            for (const auto &part : parts) read_piece(part);
        };

        for (const auto &sentence : split_sentences(finished(normalized))) {
            read_piece(sentence);
        }
        if (g_cancel_requested.load()) {
            throw std::runtime_error("Speech generation cancelled by user.");
        }
        if (waves.empty()) {
            throw NothingToPronounce("Nothing in the text could be read. Enter Hindi text in Devanagari.");
        }

        std::vector<float> samples;
        size_t total = 0;
        for (const auto &wave : waves) {
            if (wave.size() > samples.max_size() - total) {
                throw std::runtime_error("Generated audio is too large to assemble safely.");
            }
            total += wave.size();
        }
        samples.reserve(total);
        for (auto &wave : waves) samples.insert(samples.end(), wave.begin(), wave.end());

        float peak = 0.0f;
        for (float value : samples) peak = std::max(peak, std::fabs(value));
        if (peak > 0.99f) {
            const float scale = 0.99f / peak;
            for (float &value : samples) value *= scale;
        }
        if (samples.size() > static_cast<size_t>(INT_MAX)) {
            set_error("Generated audio is too large to transfer to Android.");
            return nullptr;
        }
        jfloatArray result = env->NewFloatArray(static_cast<jsize>(samples.size()));
        if (result == nullptr) {
            set_error("Not enough memory to prepare the generated audio.");
            return nullptr;
        }
        env->SetFloatArrayRegion(result, 0, static_cast<jsize>(samples.size()), samples.data());
        if (env->ExceptionCheck()) {
            set_error("Could not transfer generated audio to Android.");
            return nullptr;
        }
        return result;
    } catch (const NothingToPronounce &error) {
        set_error(error.what()); return nullptr;
    } catch (const UtteranceTooLong &error) {
        set_error(error.what()); return nullptr;
    } catch (const std::exception &error) {
        set_error(error.what()); return nullptr;
    } catch (...) {
        set_error("Unknown Tiny Voca Hindi synthesis error."); return nullptr;
    }
}
extern "C" JNIEXPORT void JNICALL
Java_com_neutts_studio_TinyVocaHindiSpeaker_nativeCancel(JNIEnv *, jobject) { g_cancel_requested.store(true); }
extern "C" JNIEXPORT jstring JNICALL
Java_com_neutts_studio_TinyVocaHindiSpeaker_nativeLastError(JNIEnv *env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex); return env->NewStringUTF(g_error.c_str());
}
extern "C" JNIEXPORT void JNICALL
Java_com_neutts_studio_TinyVocaHindiSpeaker_nativeClose(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex); close_model(); g_cancel_requested.store(false);
}
