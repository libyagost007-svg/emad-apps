// Speech to words with times, all inside the phone. Bridge between Whisper.kt and whisper.cpp.
#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <android/log.h>
#include "whisper.h"
#define J(r, n) extern "C" JNIEXPORT r JNICALL Java_ly_emad_laqta_Whisper_##n

static std::atomic<bool> stop_now{false};
static std::atomic<int> done_pct{0};
extern "C" bool laqta_stop(void *) { return stop_now.load(); } // asked inside the engine's long steps too, see lab/patch-whisper.py

J(jlong, nInit)(JNIEnv *env, jclass, jstring jpath, jboolean turbo) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = false;              // word times need the full attention
    cp.dtw_token_timestamps = true;
    cp.dtw_aheads_preset = turbo ? WHISPER_AHEADS_LARGE_V3_TURBO : WHISPER_AHEADS_SMALL;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cp);
    env->ReleaseStringUTFChars(jpath, path);
    return (jlong) ctx;
}
J(void, nFree)(JNIEnv *, jclass, jlong ctx) { if (ctx) whisper_free((whisper_context *) ctx); }
J(void, nStop)(JNIEnv *, jclass, jboolean on) { stop_now = on; }
J(jint, nProgress)(JNIEnv *, jclass) { return done_pct.load(); }

// Lines "t \t p \t text": one per word piece, time in 10 ms steps, p in thousandths. A new segment opens with "#".
J(jbyteArray, nRun)(JNIEnv *env, jclass, jlong jctx, jfloatArray jpcm, jstring jprompt, jint threads, jint actx) {
    auto *ctx = (whisper_context *) jctx;
    if (!ctx) return nullptr;
    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.language = "ar"; p.translate = false; p.detect_language = false; p.no_context = true;
    p.print_progress = p.print_realtime = p.print_special = p.print_timestamps = false;
    p.token_timestamps = true; p.suppress_blank = true; p.suppress_nst = true;
    p.n_threads = threads; p.greedy.best_of = 1; p.temperature_inc = 0.2f;
    if (actx > 0) p.audio_ctx = actx;
    done_pct = 0;
    p.progress_callback = [](whisper_context *, whisper_state *, int v, void *) { done_pct = v; };
    p.abort_callback = [](void *) { return stop_now.load(); };
    const char *prompt = env->GetStringUTFChars(jprompt, nullptr);
    if (prompt[0]) p.initial_prompt = prompt;
    jsize n = env->GetArrayLength(jpcm);
    jfloat *pcm = env->GetFloatArrayElements(jpcm, nullptr);
    int rc = whisper_full(ctx, p, pcm, n);
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    env->ReleaseStringUTFChars(jprompt, prompt);
    if (rc != 0) { __android_log_print(ANDROID_LOG_WARN, "laqta", "whisper rc=%d", rc); return nullptr; }
    std::string out;
    whisper_token eot = whisper_token_eot(ctx);
    for (int i = 0, ns = whisper_full_n_segments(ctx); i < ns; i++) {
        out += "#" + std::to_string(whisper_full_get_segment_t0(ctx, i)) + "\t" + std::to_string(whisper_full_get_segment_t1(ctx, i)) + "\n";
        for (int k = 0, nt = whisper_full_n_tokens(ctx, i); k < nt; k++) {
            whisper_token_data d = whisper_full_get_token_data(ctx, i, k);
            if (d.id >= eot) continue;
            const char *t = whisper_full_get_token_text(ctx, i, k);
            out += std::to_string(d.t_dtw >= 0 ? d.t_dtw : d.t0) + "\t" + std::to_string((int) (d.p * 1000)) + "\t";
            for (const char *c = t; *c; c++) out += (*c == '\n' || *c == '\t') ? ' ' : *c;
            out += "\n";
        }
    }
    jbyteArray a = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(a, 0, (jsize) out.size(), (const jbyte *) out.data());
    return a;
}
