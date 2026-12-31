#include <jni.h>
#include <llama.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    std::atomic<bool> stopped{false};
    ~Engine() {
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
    }
};

std::string bytes(JNIEnv * env, jbyteArray array) {
    std::string s(env->GetArrayLength(array), '\0');
    env->GetByteArrayRegion(array, 0, s.size(), reinterpret_cast<jbyte *>(s.data()));
    return s;
}

bool stopped(void * ptr) {
    return static_cast<Engine *>(ptr)->stopped.load();
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_amirhossein_jalaseyar_ai_LlamaSummarizer_open(JNIEnv * env, jclass, jbyteArray path) {
    try {
        static std::once_flag once;
        std::call_once(once, llama_backend_init);
        auto engine = std::make_unique<Engine>();
        auto params = llama_model_default_params();
        params.n_gpu_layers = 0;
        params.use_mmap = true;
        engine->model = llama_model_load_from_file(bytes(env, path).c_str(), params);
        if (!engine->model) return 0;
        auto cp = llama_context_default_params();
        cp.n_ctx = 4096;
        cp.n_batch = 256;
        cp.n_ubatch = 128;
        cp.n_threads = cp.n_threads_batch = 4;
        engine->ctx = llama_init_from_model(engine->model, cp);
        if (!engine->ctx) return 0;
        llama_set_abort_callback(engine->ctx, stopped, engine.get());
        return reinterpret_cast<jlong>(engine.release());
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_amirhossein_jalaseyar_ai_LlamaSummarizer_generate(JNIEnv * env, jclass, jlong ptr,
        jbyteArray prompt, jbyteArray rules) {
    auto engine = reinterpret_cast<Engine *>(ptr);
    if (!engine || stopped(engine)) return nullptr;
    try {
        auto ctx = engine->ctx;
        auto vocab = llama_model_get_vocab(engine->model);
        auto input = bytes(env, prompt);
        std::vector<llama_token> tokens(3300);
        int n = llama_tokenize(vocab, input.data(), input.size(), tokens.data(), tokens.size(), false, true);
        if (n < 0) return env->NewByteArray(0);
        if (n == 0) return nullptr;
        llama_memory_clear(llama_get_memory(ctx), true);
        for (int i = 0; i < n; i += 256) {
            auto batch = llama_batch_get_one(tokens.data() + i, std::min(256, n - i));
            if (stopped(engine) || llama_decode(ctx, batch) != 0) return nullptr;
        }
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
                llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
        auto grammar = llama_sampler_init_grammar(vocab, bytes(env, rules).c_str(), "root");
        if (!sampler || !grammar) {
            if (grammar) llama_sampler_free(grammar);
            return nullptr;
        }
        llama_sampler_chain_add(sampler.get(), grammar);
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
        std::string output;
        for (int i = 0; i < 740; ++i) {
            if (stopped(engine)) return nullptr;
            llama_token id = llama_sampler_sample(sampler.get(), ctx, -1);
            if (llama_vocab_is_eog(vocab, id)) {
                auto result = env->NewByteArray(output.size());
                if (result) env->SetByteArrayRegion(result, 0, output.size(),
                        reinterpret_cast<const jbyte *>(output.data()));
                return result;
            }
            char piece[1024];
            int len = llama_token_to_piece(vocab, id, piece, sizeof(piece), 0, false);
            if (len < 0) return nullptr;
            output.append(piece, len);
            if (llama_decode(ctx, llama_batch_get_one(&id, 1)) != 0) return nullptr;
        }
        return env->NewByteArray(0);
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_amirhossein_jalaseyar_ai_LlamaSummarizer_abort(JNIEnv *, jclass, jlong ptr) {
    if (ptr) reinterpret_cast<Engine *>(ptr)->stopped = true;
}

extern "C" JNIEXPORT void JNICALL
Java_com_amirhossein_jalaseyar_ai_LlamaSummarizer_release(JNIEnv *, jclass, jlong ptr) {
    delete reinterpret_cast<Engine *>(ptr);
}
