// QuickJS for the packaged Alfa modules. The script gets the language and
// nothing else: no files, no network, no timers, no way to call back into the
// app. A module can be imported only if the host handed it over by name.
#include <jni.h>
#include <atomic>
#include <chrono>
#include <map>
#include <string>
#include <vector>
extern "C" {
#include "quickjs.h"
}

namespace {
using Clock = std::chrono::steady_clock;

struct Engine {
    JSRuntime * rt = nullptr;
    JSContext * ctx = nullptr;
    std::map<std::string, std::string> modules;
    std::atomic<bool> cancelled{false};
    Clock::time_point deadline = Clock::time_point::max();
    ~Engine() {
        if (ctx) JS_FreeContext(ctx);
        if (rt) JS_FreeRuntime(rt);
    }
};

std::string bytes(JNIEnv * env, jbyteArray a) {
    std::string s(size_t(env->GetArrayLength(a)), '\0');
    env->GetByteArrayRegion(a, 0, jsize(s.size()), reinterpret_cast<jbyte *>(&s[0]));
    return s;
}
std::string text(JNIEnv * env, jstring j) { // ASCII names only
    const char * c = env->GetStringUTFChars(j, nullptr);
    std::string s(c ? c : "");
    if (c) env->ReleaseStringUTFChars(j, c);
    return s;
}
void fail(JNIEnv * env, const std::string & why) {
    std::string ascii;
    for (unsigned char c : why.substr(0, 800)) ascii += c < 0x80 ? char(c) : '?'; // NewStringUTF is not UTF-8
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), ascii.c_str());
}

int interrupted(JSContext *, void * o) {
    auto * e = static_cast<Engine *>(o);
    return e->cancelled.load() || Clock::now() > e->deadline;
}

JSModuleDef * load(JSContext * ctx, const char * name, void * o) {
    auto * e = static_cast<Engine *>(o);
    const auto it = e->modules.find(name);
    if (it == e->modules.end()) {
        JS_ThrowReferenceError(ctx, "module \"%s\" is not packaged with the app", name);
        return nullptr;
    }
    JSValue f = JS_Eval(ctx, it->second.c_str(), it->second.size(), name, JS_EVAL_TYPE_MODULE | JS_EVAL_FLAG_COMPILE_ONLY);
    if (JS_IsException(f)) return nullptr;
    auto * m = static_cast<JSModuleDef *>(JS_VALUE_GET_PTR(f));
    JS_FreeValue(ctx, f);
    return m;
}

std::string problem(Engine * e) {
    JSValue x = JS_GetException(e->ctx);
    std::string s = e->cancelled.load() ? "cancelled" : Clock::now() > e->deadline ? "deadline" : "";
    const char * c = JS_ToCString(e->ctx, x);
    if (c) { s += (s.empty() ? "" : ": ") + std::string(c); JS_FreeCString(e->ctx, c); }
    JSValue stack = JS_GetPropertyStr(e->ctx, x, "stack");
    if (JS_IsString(stack)) { const char * t = JS_ToCString(e->ctx, stack); if (t) { s += std::string("\n") + t; JS_FreeCString(e->ctx, t); } }
    JS_FreeValue(e->ctx, stack);
    JS_FreeValue(e->ctx, x);
    return s;
}
} // namespace

#define JS(name) Java_dev_alfa_prime_core_NativeJs_##name

extern "C" JNIEXPORT jlong JNICALL JS(create)(JNIEnv * env, jclass, jobjectArray names, jobjectArray sources, jstring boot, jlong memory, jlong stack) {
    auto * e = new Engine();
    for (jsize i = 0; i < env->GetArrayLength(names); i++) {
        auto n = static_cast<jstring>(env->GetObjectArrayElement(names, i));
        auto s = static_cast<jbyteArray>(env->GetObjectArrayElement(sources, i));
        e->modules[text(env, n)] = bytes(env, s);
        env->DeleteLocalRef(n); env->DeleteLocalRef(s);
    }
    e->rt = JS_NewRuntime();
    if (!e->rt) { delete e; fail(env, "no memory for the engine"); return 0; }
    JS_SetMemoryLimit(e->rt, size_t(memory));
    JS_SetMaxStackSize(e->rt, size_t(stack));
    JS_SetInterruptHandler(e->rt, interrupted, e);
    JS_SetModuleLoaderFunc(e->rt, nullptr, load, e);
    e->ctx = JS_NewContext(e->rt);
    if (!e->ctx) { delete e; fail(env, "no memory for the engine"); return 0; }
    const std::string src = text(env, boot);
    JSValue r = JS_Eval(e->ctx, src.c_str(), src.size(), "<boot>", JS_EVAL_TYPE_MODULE);
    JSContext * at = nullptr;
    while (JS_ExecutePendingJob(e->rt, &at) > 0) {}
    // a module's error is the state of its promise, not an exception
    if (JS_IsException(r) || JS_PromiseState(e->ctx, r) != JS_PROMISE_FULFILLED) {
        if (!JS_IsException(r) && JS_PromiseState(e->ctx, r) == JS_PROMISE_REJECTED) JS_Throw(e->ctx, JS_PromiseResult(e->ctx, r));
        const std::string why = problem(e);
        JS_FreeValue(e->ctx, r);
        delete e;
        fail(env, why.empty() ? "the engine did not start" : why);
        return 0;
    }
    JS_FreeValue(e->ctx, r);
    return reinterpret_cast<jlong>(e);
}

extern "C" JNIEXPORT jbyteArray JNICALL JS(call)(JNIEnv * env, jclass, jlong h, jstring fn, jbyteArray arg, jlong ms) {
    auto * e = reinterpret_cast<Engine *>(h);
    JS_UpdateStackTop(e->rt); // the caller may be another thread than last time
    e->deadline = Clock::now() + std::chrono::milliseconds(ms);
    const std::string in = bytes(env, arg);
    JSValue g = JS_GetGlobalObject(e->ctx), api = JS_GetPropertyStr(e->ctx, g, "alfa");
    JSValue f = JS_GetPropertyStr(e->ctx, api, text(env, fn).c_str());
    JSValue a = JS_NewStringLen(e->ctx, in.data(), in.size());
    JSValueConst args[1] = {a};
    JSValue r = JS_Call(e->ctx, f, api, 1, args);
    jbyteArray out = nullptr;
    size_t n = 0;
    const char * c = JS_IsException(r) ? nullptr : JS_ToCStringLen(e->ctx, &n, r);
    if (c) {
        out = env->NewByteArray(jsize(n));
        if (out) env->SetByteArrayRegion(out, 0, jsize(n), reinterpret_cast<const jbyte *>(c));
        JS_FreeCString(e->ctx, c);
    } else {
        fail(env, problem(e));
    }
    JS_FreeValue(e->ctx, r); JS_FreeValue(e->ctx, a); JS_FreeValue(e->ctx, f); JS_FreeValue(e->ctx, api); JS_FreeValue(e->ctx, g);
    e->deadline = Clock::time_point::max();
    return out;
}

// safe from any thread, also while call() runs
extern "C" JNIEXPORT void JNICALL JS(cancel)(JNIEnv *, jclass, jlong h) { reinterpret_cast<Engine *>(h)->cancelled = true; }
extern "C" JNIEXPORT void JNICALL JS(destroy)(JNIEnv *, jclass, jlong h) { delete reinterpret_cast<Engine *>(h); }
