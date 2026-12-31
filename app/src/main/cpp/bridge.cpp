#include <jni.h>
#include <android/asset_manager_jni.h>
#include <whisper.h>
#include <atomic>
#include <algorithm>
#include <string>
#include <vector>
#include <memory>

struct Session {
    whisper_context * model = nullptr;
    std::atomic<bool> stopped{false};
    ~Session() { if (model) whisper_free(model); }
};

static size_t read_asset(void * ctx, void * dest, size_t count) {
    auto asset = static_cast<AAsset *>(ctx);
    size_t done = 0;
    while (done < count) {
        int n = AAsset_read(asset, static_cast<char *>(dest) + done, count - done);
        if (n <= 0) break;
        done += n;
    }
    return done;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_amirhossein_jalaseyar_ai_WhisperTranscriber_open(JNIEnv * env, jclass, jobject manager, jboolean draft) {
    try {
        auto session = std::make_unique<Session>();
        auto assets = AAssetManager_fromJava(env, manager);
        if (!assets) return 0;
        std::unique_ptr<AAsset, decltype(&AAsset_close)> asset(
                AAssetManager_open(assets, draft ? "whisper-small.bin" : "whisper.bin", AASSET_MODE_STREAMING), AAsset_close);
        if (!asset) return 0;
        whisper_model_loader loader = {
                asset.get(), read_asset,
                [](void * ctx) { return AAsset_getRemainingLength64(static_cast<AAsset *>(ctx)) <= 0; },
                [](void *) {}
        };
        auto params = whisper_context_default_params();
        params.use_gpu = false;
        params.flash_attn = true;
        session->model = whisper_init_with_params(&loader, params);
        if (!session->model || !whisper_is_multilingual(session->model)) return 0;
        return reinterpret_cast<jlong>(session.release());
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_amirhossein_jalaseyar_ai_WhisperTranscriber_recognize(
        JNIEnv * env, jclass, jlong ptr, jfloatArray samples, jboolean english, jint beam, jint threads) {
    auto session = reinterpret_cast<Session *>(ptr);
    if (!session || session->stopped || !samples) return nullptr;
    try {
        int count = env->GetArrayLength(samples);
        if (count < 1 || count > 30 * 16000) return nullptr;
        std::vector<float> audio(std::max(count, 16000), 0.0f);
        env->GetFloatArrayRegion(samples, 0, count, audio.data());
        if (env->ExceptionCheck()) return nullptr;
        auto params = whisper_full_default_params(beam == 1 ? WHISPER_SAMPLING_GREEDY : WHISPER_SAMPLING_BEAM_SEARCH);
        params.n_threads = std::clamp<int>(threads, 1, 4);
        params.greedy.best_of = 1;
        params.beam_search.beam_size = beam;
        params.language = english ? "en" : "fa";
        params.detect_language = false;
        params.translate = false;
        params.no_context = true;
        params.no_timestamps = false;
        params.temperature = 0.0f;
        params.temperature_inc = 0.0f;
        params.print_realtime = false;
        params.print_progress = false;
        params.print_special = false;
        params.print_timestamps = false;
        params.abort_callback = [](void * ctx) { return static_cast<Session *>(ctx)->stopped.load(); };
        params.abort_callback_user_data = session;
        auto model = session->model;
        if (whisper_full(model, params, audio.data(), static_cast<int>(audio.size())) != 0 ||
                session->stopped) return nullptr;
        std::string result;
        for (int i = 0; i < whisper_full_n_segments(model); i++) {
            std::string line = whisper_full_get_segment_text(model, i);
            for (auto & c : line) if (c == '\n' || c == '\r' || c == '\t') c = ' ';
            result += std::to_string(10 * whisper_full_get_segment_t0(model, i)) + "\t";
            result += std::to_string(10 * whisper_full_get_segment_t1(model, i)) + "\t" + line + "\n";
        }
        jbyteArray bytes = env->NewByteArray(static_cast<jsize>(result.size()));
        if (bytes && !result.empty()) env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(result.size()),
                reinterpret_cast<const jbyte *>(result.data()));
        return bytes;
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_amirhossein_jalaseyar_ai_WhisperTranscriber_abort(JNIEnv *, jclass, jlong ptr) {
    if (ptr) reinterpret_cast<Session *>(ptr)->stopped = true;
}

extern "C" JNIEXPORT void JNICALL
Java_com_amirhossein_jalaseyar_ai_WhisperTranscriber_release(JNIEnv *, jclass, jlong ptr) {
    delete reinterpret_cast<Session *>(ptr);
}
