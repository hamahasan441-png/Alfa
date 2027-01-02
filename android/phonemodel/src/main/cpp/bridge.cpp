// Between LlamaRunner.java and llama.cpp. One model at a time, called from one thread, except for cancel().
#include "jinja/lexer.h"
#include "jinja/parser.h"
#include "jinja/runtime.h"
#include "json.h"
#include "llama.h"
#include "ggml-backend.h"

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

#if defined(ALFA_CHOOSES_PROCESSOR)
#include <dlfcn.h>
#endif

namespace {

// What a model with a habit of thinking first may write before its answer begins.
constexpr int THINKING = 2048;
constexpr int BATCH = 512;

struct Stopped : std::exception {};
struct TooLong : std::exception {};

template <typename T, void (*F)(T *)> struct Free { void operator()(T * p) const { F(p); } };
using Model   = std::unique_ptr<llama_model, Free<llama_model, llama_model_free>>;
using Context = std::unique_ptr<llama_context, Free<llama_context, llama_free>>;
using Batch   = std::unique_ptr<llama_batch_ext, Free<llama_batch_ext, llama_batch_ext_free>>;
using Sampler = std::unique_ptr<llama_sampler, Free<llama_sampler, llama_sampler_free>>;

std::atomic<bool> cancelled{false};
// The last problem that the library told. It never holds the question: only errors are kept, and they are about the file.
std::string problem;

void listen(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR && problem.size() < 400) problem += text;
}

bool stop(void *) { return cancelled; }
bool go(float, void *) { return !cancelled; }

// The library that fits this processor best. On a computer it is linked in already.
void processor() {
    static bool ready = false;
    if (ready) return;
    llama_log_set(listen, nullptr);
#if defined(ALFA_CHOOSES_PROCESSOR)
    const char * best = nullptr;
    int most = 0;
    for (const char * name : {"android_armv8.0_1", "android_armv8.2_1", "android_armv8.2_2", "android_armv8.6_1", "android_armv9.0_1", "android_armv9.2_1", "android_armv9.2_2"}) {
        static std::vector<std::string> files;
        files.push_back(std::string("libggml-cpu-") + name + ".so");
        // The name alone is enough: Android finds the libraries of an app inside its APK.
        void * lib = dlopen(files.back().c_str(), RTLD_NOW | RTLD_LOCAL);
        if (!lib) continue;
        auto score = reinterpret_cast<int (*)()>(dlsym(lib, "ggml_backend_score"));
        const int points = score ? score() : 0;
        if (points > most) { most = points; best = name; }
        dlclose(lib);
    }
    if (!best || !ggml_backend_load((std::string("libggml-cpu-") + best + ".so").c_str())) throw std::runtime_error("No engine for this processor. " + problem);
#endif
    llama_backend_init();
    ready = true;
}

struct Engine {
    Model model;
    Context context;
    Batch batch;
    Sampler sampler;
    const llama_vocab * vocab = nullptr;
    int threads = 4;
    std::string form;                  // the chat template of the model
    std::vector<std::string> controls; // the texts that a template gives a meaning to
    std::vector<llama_token> held;     // what the memory of the context holds

    Engine(const char * path, int threads) : threads(threads) {
        problem.clear();
        llama_model_params p = llama_model_default_params();
        p.n_gpu_layers = 0;
        p.progress_callback = go;
        model.reset(llama_model_load_from_file(path, p));
        if (cancelled) throw Stopped();
        if (!model) throw std::runtime_error(problem.empty() ? "The file could not be read." : problem);
        if (llama_model_has_encoder(model.get()) || !llama_model_has_decoder(model.get())) throw std::runtime_error("This model does not write text.");
        vocab = llama_model_get_vocab(model.get());
        if (const char * text = llama_model_chat_template(model.get(), nullptr)) form = text;
        const int n = llama_vocab_n_tokens(vocab);
        for (llama_token t = 0; t < n; t++) {
            if (!llama_vocab_is_control(vocab, t)) continue;
            const std::string text = llama_vocab_get_text(vocab, t);
            if (text.size() > 2) controls.push_back(text);
        }
    }

    std::string text(llama_token t) const { return t == LLAMA_TOKEN_NULL ? "" : llama_vocab_get_text(vocab, t); }

    // Words of a person or of a file never end a turn or begin one: only the template does that.
    std::string plain(std::string s) const {
        for (const std::string & c : controls)
            for (size_t at = s.find(c); at != std::string::npos; at = s.find(c, at + 2)) s.insert(at + 1, " ");
        return s;
    }

    std::string render(const jinja::program & program, const std::string & system, const std::string & user, bool typed) const {
        auto said = [&](const char * role, const std::string & words) {
            common_json m = {{"role", role}};
            if (typed) m["content"] = common_json::array({common_json{{"type", "text"}, {"text", words}}});
            else m["content"] = words;
            return m;
        };
        common_json messages = common_json::array();
        if (!system.empty()) messages.push_back(said("system", system));
        messages.push_back(said("user", user));
        common_json in = {{"add_generation_prompt", true}, {"enable_thinking", false}, {"bos_token", text(llama_vocab_bos(vocab))}, {"eos_token", text(llama_vocab_eos(vocab))}};
        in["messages"] = messages;
        jinja::context context(form);
        jinja::global_from_json(context, in, false);
        jinja::runtime runtime(context);
        return jinja::runtime::gather_string_parts(runtime.execute(program))->as_string().str();
    }

    std::string prompt(const std::string & system, const std::string & user) const {
        if (!form.empty()) {
            try {
                jinja::lexer lexer;
                jinja::program program = jinja::parse_from_tokens(lexer.tokenize(form));
                const std::string both = system.empty() ? user : system + "\n\n" + user;
                // Some templates know no system role, and some take the words only as a list.
                for (int way = 0; way < 4; way++) {
                    try {
                        const bool joined = way > 1;
                        const std::string out = render(program, joined ? "" : system, joined ? both : user, way % 2);
                        // Templates trim the words they are given.
                        auto holds = [&](const std::string & s) { const size_t a = s.find_first_not_of(" \n\t"); return a == std::string::npos || out.find(s.substr(a, std::min<size_t>(200, s.find_last_not_of(" \n\t") - a + 1))) != std::string::npos; };
                        if (holds(system) && holds(user)) return out;
                    } catch (const std::exception &) { /* The next way may fit. */ }
                }
            } catch (const std::exception &) { /* Plain text below. */ }
        }
        return (system.empty() ? "" : system + "\n\n") + "User: " + user + "\nAssistant:";
    }

    std::vector<llama_token> tokens(const std::string & s) const {
        const std::string bos = text(llama_vocab_bos(vocab));
        const bool add = bos.empty() || s.compare(0, bos.size(), bos) != 0;
        std::vector<llama_token> out(s.size() + 8);
        int n = llama_tokenize(vocab, s.data(), (int) s.size(), out.data(), (int) out.size(), add, true);
        if (n < 0) throw TooLong();
        out.resize(n);
        return out;
    }

    void room(int need) {
        if (context && (int) llama_n_ctx(context.get()) >= need) return;
        batch.reset();
        context.reset();
        held.clear();
        problem.clear();
        llama_context_params p = llama_context_default_params();
        p.n_ctx = need;
        p.n_batch = BATCH;
        p.n_ubatch = BATCH;
        p.n_seq_max = 1;
        p.n_threads = threads;
        p.n_threads_batch = threads;
        p.abort_callback = stop;
        p.no_perf = true;
        context.reset(llama_init_from_model(model.get(), p));
        if (!context) throw std::runtime_error(problem.empty() ? "There is not enough memory for this model." : problem);
        batch.reset(llama_batch_ext_init(context.get()));
    }

    void read(const llama_token * t, int n) {
        for (int at = 0; at < n; at += BATCH) {
            if (cancelled) throw Stopped();
            const int part = std::min(BATCH, n - at);
            llama_batch_ext_clear(batch.get());
            for (int i = 0; i < part; i++) {
                const int index = llama_batch_ext_add_token(batch.get(), 0, t[at + i]);
                if (index < 0) throw std::runtime_error("The engine did not take the question.");
                const llama_pos where = (llama_pos) held.size() + i;
                llama_batch_ext_set_pos(batch.get(), index, &where);
                llama_batch_ext_set_output_logits(batch.get(), index, at + i == n - 1);
            }
            const int code = llama_process(context.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get());
            if (code != 0) {
                // Nobody knows what the memory holds now.
                llama_memory_clear(llama_get_memory(context.get()), true);
                held.clear();
                if (cancelled) throw Stopped();
                if (code == 1) throw TooLong();
                throw std::runtime_error(problem.empty() ? "The engine stopped." : problem);
            }
            held.insert(held.end(), t + at, t + at + part);
        }
    }

    template <typename Heard> std::string answer(const std::string & system, const std::string & user, int output, int limit, int & used, Heard heard) {
        problem.clear();
        const std::string asked = prompt(plain(system), plain(user));
        const std::vector<llama_token> question = tokens(asked);
        const int trained = llama_model_n_ctx_train(model.get());
        const int most = trained > 0 ? std::min(limit, trained) : limit;
        const int n = (int) question.size();
        if (n == 0 || n + std::min(output, 64) > most) throw TooLong();
        // Room for thinking too, where it fits. Steps of 1024 keep the context when the next question is a little longer.
        room(std::min(most, (n + output + THINKING + 1023) / 1024 * 1024));

        // A step of an agent repeats nearly all of the one before. Only what is new has to be read.
        size_t same = 0;
        while (same < held.size() && same + 1 < question.size() && held[same] == question[same]) same++;
        llama_memory_t memory = llama_get_memory(context.get());
        if (same < held.size() && !llama_memory_seq_rm(memory, 0, (llama_pos) same, -1)) {
            llama_memory_clear(memory, true); // Some models keep one running state, which has no way back.
            same = 0;
        }
        held.resize(same);

        sampler.reset(llama_sampler_chain_init(llama_sampler_chain_default_params()));
        // Calm, but not greedy: small models repeat themselves without end when they always take the likeliest word.
        for (llama_sampler * s : {llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.05f, 0, 0), llama_sampler_init_top_k(40), llama_sampler_init_top_p(0.9f, 1), llama_sampler_init_temp(0.3f), llama_sampler_init_dist(0)})
            llama_sampler_chain_add(sampler.get(), s);

        read(question.data() + same, n - (int) same);
        const int room = (int) llama_n_ctx(context.get());
        std::string out;
        const size_t end = asked.find_last_not_of(" \n\t");
        // A template may open the thinking itself.
        bool thinking = end != std::string::npos && end >= 6 && asked.compare(end - 6, 7, "<think>") == 0;
        int thought = 0, written = 0;
        while (written < output && thought < THINKING && (int) held.size() < room) {
            const llama_token t = llama_sampler_sample(sampler.get(), context.get(), -1);
            if (llama_vocab_is_eog(vocab, t)) break;
            char piece[512];
            const int size = llama_token_to_piece(vocab, t, piece, sizeof piece, 0, false);
            if (size > 0) out.append(piece, size);
            if (!thinking && written < 4 && out.find("<think>") != std::string::npos) thinking = true;
            if (thinking && out.find("</think>") != std::string::npos) { out.erase(0, out.find("</think>") + 8); thinking = false; written = 4; }
            thinking ? thought++ : written++;
            heard((int) out.size());
            read(&t, 1);
        }
        used = (int) held.size();
        if (thinking) out.clear();
        return out;
    }
};

std::string words(JNIEnv * env, jbyteArray a) {
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

// The kinds of problem that Java tells apart.
void tell(JNIEnv * env, const char * kind, const char * why) {
    if (env->ExceptionCheck()) return;
    env->ThrowNew(env->FindClass(kind), why);
}

} // namespace

#define NATIVE(type, name) extern "C" JNIEXPORT type JNICALL Java_com_fot_core_phonemodel_LlamaRunner_##name

NATIVE(jlong, load)(JNIEnv * env, jclass, jbyteArray path, jint threads) {
    try {
        processor();
        return reinterpret_cast<jlong>(new Engine(words(env, path).c_str(), threads));
    } catch (const Stopped &) { tell(env, "java/util/concurrent/CancellationException", "");
    } catch (const std::exception & e) { tell(env, "java/lang/IllegalStateException", e.what()); }
    return 0;
}

NATIVE(jbyteArray, answer)(JNIEnv * env, jclass, jlong at, jbyteArray system, jbyteArray user, jint output, jint limit, jintArray used, jobject heard) {
    try {
        Engine & engine = *reinterpret_cast<Engine *>(at);
        const jmethodID accept = env->GetMethodID(env->GetObjectClass(heard), "accept", "(I)V");
        if (!accept) return nullptr;
        int count = 0;
        const std::string out = engine.answer(words(env, system), words(env, user), output, limit, count, [&](int n) {
            env->CallVoidMethod(heard, accept, (jint) n);
            if (env->ExceptionCheck()) throw Stopped();
        });
        const jint total = count;
        env->SetIntArrayRegion(used, 0, 1, &total);
        jbyteArray result = env->NewByteArray((jsize) out.size());
        if (result) env->SetByteArrayRegion(result, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
        return result;
    } catch (const Stopped &) { tell(env, "java/util/concurrent/CancellationException", "");
    } catch (const TooLong &) { tell(env, "java/lang/IllegalArgumentException", "");
    } catch (const std::exception & e) { tell(env, "java/lang/IllegalStateException", e.what()); }
    return nullptr;
}

NATIVE(void, cancel)(JNIEnv *, jclass, jboolean on) { cancelled = on; }
NATIVE(void, free)(JNIEnv *, jclass, jlong at) { delete reinterpret_cast<Engine *>(at); }
