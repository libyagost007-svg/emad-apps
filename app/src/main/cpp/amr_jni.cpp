// جسر جافا ↔ whisper.cpp: تحميل النموذج وتحويل الصوت لكلام، كله داخل التلفون بدون نت.
#include <jni.h>
#include <string>
#include <cstdio>
#include <chrono>
#include <android/log.h>
#include "whisper.h"

#define TAG "AmrAsr"

extern "C" JNIEXPORT jlong JNICALL
Java_ly_emad_amr_Asr_nInit(JNIEnv *env, jclass, jstring jpath) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = true;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cp);
    __android_log_print(ANDROID_LOG_INFO, TAG, "init %s -> %p", path, ctx);
    env->ReleaseStringUTFChars(jpath, path);
    return (jlong) ctx;
}

extern "C" JNIEXPORT jstring JNICALL
Java_ly_emad_amr_Asr_nInfo(JNIEnv *env, jclass) {
    return env->NewStringUTF(whisper_print_system_info());
}

extern "C" JNIEXPORT void JNICALL
Java_ly_emad_amr_Asr_nFree(JNIEnv *, jclass, jlong ctx) {
    if (ctx) whisper_free((whisper_context *) ctx);
}

// حد للوقت: المحرك يتوقف بعد كل خطوة لو الوقت خلص (ما يعلقش التطبيق)
struct Deadline { long long at_ms; bool hit; };
static long long now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}
static bool over(void *u) {
    auto *d = (Deadline *) u;
    if (d->at_ms > 0 && now_ms() > d->at_ms) { d->hit = true; return true; }
    return false;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_emad_amr_Asr_nFull(JNIEnv *env, jclass, jlong jctx, jfloatArray jpcm, jint n, jstring jprompt, jint threads, jint beam, jint audioCtx, jint limitMs) {
    auto *ctx = (whisper_context *) jctx;
    if (!ctx) return env->NewByteArray(0);
    whisper_full_params p = whisper_full_default_params(beam > 1 ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    p.language = "ar";
    p.translate = false;
    p.detect_language = false;
    p.no_context = true;
    p.no_timestamps = true;
    p.single_segment = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_special = false;
    p.print_timestamps = false;
    p.suppress_blank = true;
    p.n_threads = threads;
    p.audio_ctx = audioCtx;
    if (beam > 1) p.beam_search.beam_size = beam;
    Deadline dl = { limitMs > 0 ? now_ms() + limitMs : 0, false };
    p.abort_callback = over;
    p.abort_callback_user_data = &dl;
    const char *prompt = jprompt ? env->GetStringUTFChars(jprompt, nullptr) : nullptr;
    if (prompt && prompt[0]) p.initial_prompt = prompt;
    jfloat *pcm = env->GetFloatArrayElements(jpcm, nullptr);
    whisper_reset_timings(ctx);
    int rc = whisper_full(ctx, p, pcm, n);
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    std::string out;
    if (rc == 0) {
        int ns = whisper_full_n_segments(ctx);
        // مدى ثقة المحرك: احتمال «ما فيش كلام» ومتوسط احتمال الكلمات (باش ما نصدقوش اللي يخترعه من الضجة)
        float nsp = 0.f, psum = 0.f; int pn = 0;
        const whisper_token eot = whisper_token_eot(ctx);
        std::string text;
        for (int i = 0; i < ns; i++) {
            const char *t = whisper_full_get_segment_text(ctx, i);
            if (t) { if (!text.empty()) text += " "; text += t; }
            float sp = whisper_full_get_segment_no_speech_prob(ctx, i);
            if (sp > nsp) nsp = sp;
            int nt = whisper_full_n_tokens(ctx, i);
            for (int k = 0; k < nt; k++) {
                if (whisper_full_get_token_id(ctx, i, k) >= eot) continue;
                psum += whisper_full_get_token_p(ctx, i, k); pn++;
            }
        }
        char meta[64];
        snprintf(meta, sizeof meta, "\x01%.3f %.3f\x01", nsp, pn ? psum / pn : 0.f);
        out = std::string(meta) + text;
    } else if (dl.hit) {
        __android_log_print(ANDROID_LOG_WARN, TAG, "whisper_full stopped: time limit %d ms", limitMs);
        out = "\x02timeout";
    } else {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full rc=%d", rc);
    }
    if (prompt) env->ReleaseStringUTFChars(jprompt, prompt);
    jbyteArray arr = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(arr, 0, (jsize) out.size(), (const jbyte *) out.data());
    return arr;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_ly_emad_amr_Asr_nTimings(JNIEnv *env, jclass, jlong jctx) {
    auto *ctx = (whisper_context *) jctx;
    jfloatArray arr = env->NewFloatArray(4);
    if (!ctx) return arr;
    whisper_timings *t = whisper_get_timings(ctx);
    if (!t) return arr;
    float v[4] = {t->encode_ms, t->decode_ms, t->batchd_ms, t->prompt_ms};
    delete t;
    env->SetFloatArrayRegion(arr, 0, 4, v);
    return arr;
}
