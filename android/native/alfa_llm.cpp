// llama.cpp behind a small surface: open one model, turn messages into its own
// prompt format, count tokens, generate with an optional grammar, stop, close.
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <mutex>
#include <string>
#include <vector>
#include "ggml-backend.h"
#include "llama.h"
#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace {
using Clock = std::chrono::steady_clock;
std::mutex log_lock;
std::string last_error; // the most recent error line, to say why a load failed

void on_log(ggml_log_level level, const char * t, void *) {
    if (level != GGML_LOG_LEVEL_ERROR && level != GGML_LOG_LEVEL_WARN) return;
    std::lock_guard<std::mutex> g(log_lock);
    if (level == GGML_LOG_LEVEL_ERROR) last_error = t;
#ifdef __ANDROID__
    __android_log_write(ANDROID_LOG_WARN, "alfa-llm", t);
#endif
}

struct Model {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * batch = nullptr;
    std::vector<llama_token> seen; // what the KV cache holds, in order
    std::atomic<bool> stop{false};
    int prompt_tokens = 0, reused_tokens = 0, output_tokens = 0;
    double load_ms = 0, prompt_ms = 0, output_ms = 0;
    ~Model() {
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
    }
};

std::string bytes(JNIEnv * env, jbyteArray a) {
    if (!a) return "";
    std::string s(size_t(env->GetArrayLength(a)), '\0');
    env->GetByteArrayRegion(a, 0, jsize(s.size()), reinterpret_cast<jbyte *>(&s[0]));
    return s;
}
jbyteArray to_java(JNIEnv * env, const std::string & s) {
    jbyteArray a = env->NewByteArray(jsize(s.size()));
    if (a) env->SetByteArrayRegion(a, 0, jsize(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    return a;
}
void fail(JNIEnv * env, const std::string & why) {
    std::string ascii;
    for (unsigned char c : why.substr(0, 400)) ascii += c < 0x80 && c >= 0x20 ? char(c) : ' ';
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), ascii.c_str());
}
double since(Clock::time_point t) { return std::chrono::duration<double, std::milli>(Clock::now() - t).count(); }

std::string meta(const llama_model * m, const char * key) {
    char buf[256];
    const int n = llama_model_meta_val_str(m, key, buf, sizeof buf);
    return n < 0 ? "" : std::string(buf);
}

std::vector<llama_token> tokenize(const llama_vocab * v, const std::string & s, bool special) {
    int n = llama_tokenize(v, s.data(), int(s.size()), nullptr, 0, special, special);
    if (n == INT32_MIN) return {};
    std::vector<llama_token> t(size_t(std::abs(n)));
    n = llama_tokenize(v, s.data(), int(s.size()), t.data(), int(t.size()), special, special);
    t.resize(size_t(std::max(0, n)));
    return t;
}

// one run of tokens through the model; the last one's logits are kept
int feed(Model * m, const std::vector<llama_token> & t, size_t from) {
    const size_t step = llama_n_batch(m->ctx);
    for (size_t i = from; i < t.size(); i += step) {
        if (m->stop) return 2;
        llama_batch_ext_clear(m->batch);
        const size_t end = std::min(t.size(), i + step);
        for (size_t k = i; k < end; k++) {
            const int at = llama_batch_ext_add_token(m->batch, 0, t[k]);
            const llama_pos pos = llama_pos(k);
            if (at < 0) return -1;
            llama_batch_ext_set_pos(m->batch, at, &pos);
            llama_batch_ext_set_output_logits(m->batch, at, k + 1 == t.size());
        }
        const int r = llama_process(m->ctx, LLAMA_PROCESS_TYPE_DECODE, m->batch);
        if (r != 0) return r;
        m->seen.insert(m->seen.end(), t.begin() + long(i), t.begin() + long(end));
    }
    return 0;
}
} // namespace

#define LLM(name) Java_dev_alfa_prime_core_NativeLlm_##name

// dir: the folder with ggml's CPU libraries ("" = built in)
extern "C" JNIEXPORT void JNICALL LLM(init)(JNIEnv * env, jclass, jbyteArray dir) {
    static std::once_flag once;
    const std::string d = bytes(env, dir);
    std::call_once(once, [&] {
        llama_log_set(on_log, nullptr);
        if (!d.empty()) ggml_backend_load_all_from_path(d.c_str());
        llama_backend_init();
    });
}

extern "C" JNIEXPORT jbyteArray JNICALL LLM(system)(JNIEnv * env, jclass) { return to_java(env, llama_print_system_info()); }

// The handle exists before the model is read, so that loading can be stopped.
extern "C" JNIEXPORT jlong JNICALL LLM(create)(JNIEnv *, jclass) { return reinterpret_cast<jlong>(new Model()); }

extern "C" JNIEXPORT void JNICALL LLM(load)(JNIEnv * env, jclass, jlong h, jbyteArray path, jint n_ctx, jint n_batch, jint threads, jboolean vocab_only) {
    auto * m = reinterpret_cast<Model *>(h);
    { std::lock_guard<std::mutex> g(log_lock); last_error.clear(); }
    const auto t0 = Clock::now();
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.vocab_only = vocab_only;
    mp.check_tensors = false; // the file's digest was compared before this
    mp.progress_callback = [](float, void * o) { return !static_cast<Model *>(o)->stop.load(); };
    mp.progress_callback_user_data = m;
    m->model = llama_model_load_from_file(bytes(env, path).c_str(), mp);
    if (!m->model) {
        std::lock_guard<std::mutex> g(log_lock);
        return fail(env, m->stop ? "cancelled" : "the model could not be loaded: " + last_error);
    }
    m->vocab = llama_model_get_vocab(m->model);
    if (vocab_only) return;
    auto cp = llama_context_default_params();
    cp.n_ctx = uint32_t(n_ctx);
    cp.n_batch = uint32_t(n_batch);
    cp.n_ubatch = uint32_t(n_batch);
    cp.n_outputs_max = 1; // only the next token is ever read
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.abort_callback = [](void * o) { return static_cast<Model *>(o)->stop.load(); };
    cp.abort_callback_data = m;
    m->ctx = llama_init_from_model(m->model, cp);
    if (!m->ctx) {
        std::lock_guard<std::mutex> g(log_lock);
        return fail(env, "no memory for the model's working space: " + last_error);
    }
    m->batch = llama_batch_ext_init(m->ctx);
    m->load_ms = since(t0);
}

extern "C" JNIEXPORT jbyteArray JNICALL LLM(describe)(JNIEnv * env, jclass, jlong h) {
    auto * m = reinterpret_cast<Model *>(h);
    char desc[256] = "";
    llama_model_desc(m->model, desc, sizeof desc);
    const char * t = llama_model_chat_template(m->model, nullptr);
    std::string s = meta(m->model, "general.architecture") + "\n" + desc + "\n" + std::to_string(llama_model_n_ctx_train(m->model)) + "\n" +
        std::to_string(llama_vocab_n_tokens(m->vocab)) + "\n" + std::to_string(m->ctx ? llama_n_ctx(m->ctx) : 0) + "\n" + (t ? "1" : "0");
    return to_java(env, s);
}

// The model's own prompt format, or null when llama.cpp does not know it.
// Guessing another one would give wrong answers that look like bad reasoning.
extern "C" JNIEXPORT jbyteArray JNICALL LLM(format)(JNIEnv * env, jclass, jlong h, jobjectArray roles, jobjectArray contents) {
    auto * m = reinterpret_cast<Model *>(h);
    const char * t = llama_model_chat_template(m->model, nullptr);
    if (!t) return nullptr;
    std::vector<std::string> keep;
    const jsize n = env->GetArrayLength(roles);
    size_t size = 1024;
    for (jsize i = 0; i < n; i++) for (auto a : {roles, contents}) {
        auto b = static_cast<jbyteArray>(env->GetObjectArrayElement(a, i));
        keep.push_back(bytes(env, b));
        size += keep.back().size() * 2 + 64;
        env->DeleteLocalRef(b);
    }
    std::vector<llama_chat_message> msgs;
    for (jsize i = 0; i < n; i++) msgs.push_back({keep[size_t(i) * 2].c_str(), keep[size_t(i) * 2 + 1].c_str()});
    std::vector<char> buf(size);
    int r = llama_chat_apply_template(t, msgs.data(), msgs.size(), true, buf.data(), int(buf.size()));
    if (r > int(buf.size())) { buf.resize(size_t(r)); r = llama_chat_apply_template(t, msgs.data(), msgs.size(), true, buf.data(), int(buf.size())); }
    if (r < 0) return nullptr;
    return to_java(env, std::string(buf.data(), size_t(r)));
}

extern "C" JNIEXPORT jint JNICALL LLM(count)(JNIEnv * env, jclass, jlong h, jbyteArray s) {
    return jint(tokenize(reinterpret_cast<Model *>(h)->vocab, bytes(env, s), true).size());
}

// 0 the model ended · 1 output limit · 2 stopped · 3 does not fit the context · <0 failed
extern "C" JNIEXPORT jint JNICALL LLM(generate)(JNIEnv * env, jclass, jlong h, jbyteArray prompt, jbyteArray grammar, jint max, jfloat temp, jint top_k, jfloat top_p, jlong seed, jobject sink) {
    auto * m = reinterpret_cast<Model *>(h);
    m->prompt_tokens = m->reused_tokens = m->output_tokens = 0;
    m->prompt_ms = m->output_ms = 0;
    if (m->stop) return 2;
    const auto t = tokenize(m->vocab, bytes(env, prompt), true);
    if (t.empty()) return -1;
    if (t.size() + size_t(max) > llama_n_ctx(m->ctx)) return 3;

    const std::string gbnf = bytes(env, grammar);
    llama_sampler * g = gbnf.empty() ? nullptr : llama_sampler_init_grammar(m->vocab, gbnf.c_str(), "root");
    if (!gbnf.empty() && !g) return -2;
    llama_sampler * chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temp <= 0) llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    else {
        llama_sampler_chain_add(chain, llama_sampler_init_top_k(top_k));
        llama_sampler_chain_add(chain, llama_sampler_init_top_p(top_p, 1));
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(uint32_t(seed)));
    }

    // what the cache already holds is not computed again (a repair repeats its
    // whole beginning); at least one token must run to give logits
    size_t same = 0;
    while (same < m->seen.size() && same + 1 < t.size() && m->seen[same] == t[same]) same++;
    if (!llama_memory_seq_rm(llama_get_memory(m->ctx), 0, llama_pos(same), -1)) {
        llama_memory_clear(llama_get_memory(m->ctx), true);
        same = 0;
    }
    m->seen.resize(same);
    m->prompt_tokens = int(t.size());
    m->reused_tokens = int(same);
    auto t0 = Clock::now();
    int rc = feed(m, t, same);
    m->prompt_ms = since(t0);

    const jclass sink_class = env->GetObjectClass(sink);
    const jmethodID on = env->GetMethodID(sink_class, "bytes", "([B)V");
    const int n_vocab = llama_vocab_n_tokens(m->vocab);
    std::vector<llama_token_data> c(static_cast<size_t>(n_vocab));
    t0 = Clock::now();
    int out = 1;
    if (rc != 0) out = rc == 2 ? 2 : rc == 1 ? 3 : -3;
    else for (int i = 0; i < max; i++) {
        const float * logits = llama_get_logits_ith(m->ctx, -1);
        if (!logits) { out = -3; break; }
        const auto fresh = [&] { for (int k = 0; k < n_vocab; k++) c[size_t(k)] = {k, logits[k], 0.0f}; return llama_token_data_array{c.data(), c.size(), -1, false}; };
        auto cand = fresh();
        llama_sampler_apply(chain, &cand);
        llama_token id = cand.selected < 0 ? LLAMA_TOKEN_NULL : cand.data[cand.selected].id;
        if (g) {
            // testing one token against the grammar is cheap; all of them only
            // when that one does not fit
            llama_token_data one = {id, 1.0f, 0.0f};
            llama_token_data_array a = {&one, 1, -1, false};
            if (id != LLAMA_TOKEN_NULL) llama_sampler_apply(g, &a);
            if (id == LLAMA_TOKEN_NULL || one.logit == -INFINITY) {
                cand = fresh();
                llama_sampler_apply(g, &cand);
                llama_sampler_apply(chain, &cand);
                id = cand.selected < 0 ? LLAMA_TOKEN_NULL : cand.data[cand.selected].id;
            }
        }
        if (id == LLAMA_TOKEN_NULL) { out = -4; break; }
        if (llama_vocab_is_eog(m->vocab, id)) { out = 0; break; }
        if (g) llama_sampler_accept(g, id);
        llama_sampler_accept(chain, id);
        char piece[256];
        const int n = llama_token_to_piece(m->vocab, id, piece, sizeof piece, 0, false);
        m->output_tokens++;
        if (n > 0) {
            jbyteArray b = to_java(env, std::string(piece, size_t(n)));
            env->CallVoidMethod(sink, on, b);
            env->DeleteLocalRef(b);
            if (env->ExceptionCheck()) { out = -5; break; }
        }
        if (m->stop) { out = 2; break; }
        if (i + 1 == max) break;
        std::vector<llama_token> next = m->seen;
        next.push_back(id);
        rc = feed(m, next, next.size() - 1);
        if (rc != 0) { out = rc == 2 ? 2 : rc == 1 ? 3 : -3; break; }
    }
    m->output_ms = since(t0);
    if (g) llama_sampler_free(g);
    llama_sampler_free(chain);
    return out;
}

// load ms, prompt tokens, of them reused, prompt ms, output tokens, output ms, context memory in bytes
extern "C" JNIEXPORT jdoubleArray JNICALL LLM(stats)(JNIEnv * env, jclass, jlong h) {
    auto * m = reinterpret_cast<Model *>(h);
    const jdouble v[6] = {m->load_ms, double(m->prompt_tokens), double(m->reused_tokens), m->prompt_ms, double(m->output_tokens), m->output_ms};
    jdoubleArray a = env->NewDoubleArray(6);
    if (a) env->SetDoubleArrayRegion(a, 0, 6, v);
    return a;
}

extern "C" JNIEXPORT void JNICALL LLM(stop)(JNIEnv *, jclass, jlong h, jboolean on) { reinterpret_cast<Model *>(h)->stop = on; }
extern "C" JNIEXPORT void JNICALL LLM(close)(JNIEnv *, jclass, jlong h) { delete reinterpret_cast<Model *>(h); }
