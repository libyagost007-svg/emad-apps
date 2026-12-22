// جسر جافا ↔ whisper.cpp لتفريغ المكالمات لنص بالتوقيت، كله داخل التلفون بدون نت.
#include <jni.h>
#include <string>
#include <android/log.h>
#include "whisper.h"

#define TAG "SadaAsr"

extern "C" JNIEXPORT jlong JNICALL
Java_ly_emad_sada_Asr_nInit(JNIEnv *env, jclass, jstring jpath) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = true;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cp);
    __android_log_print(ANDROID_LOG_INFO, TAG, "init %s -> %p", path, ctx);
    env->ReleaseStringUTFChars(jpath, path);
    return (jlong) ctx;
}

extern "C" JNIEXPORT void JNICALL
Java_ly_emad_sada_Asr_nFree(JNIEnv *, jclass, jlong ctx) {
    if (ctx) whisper_free((whisper_context *) ctx);
}

// يرجع أسطر: بداية_سنتي\tنهاية_سنتي\tالنص\n
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_emad_sada_Asr_nSegments(JNIEnv *env, jclass, jlong jctx, jfloatArray jpcm, jint n, jstring jprompt, jint threads, jint audioCtx, jboolean fallback, jstring jvad) {
    auto *ctx = (whisper_context *) jctx;
    if (!ctx) return env->NewByteArray(0);
    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.language = "ar";
    p.translate = false;
    p.detect_language = false;
    p.no_context = true;
    p.no_timestamps = false;
    p.single_segment = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_special = false;
    p.print_timestamps = false;
    p.suppress_blank = true;
    p.n_threads = threads;
    if (audioCtx > 0) p.audio_ctx = audioCtx;
    // بدون إعادة المحاولة بحرارة أعلى: أسرع بكثير على صوت المكالمات المشوّش
    if (!fallback) p.temperature_inc = 0.0f;
    else p.temperature_inc = 0.2f;   // لما يتلخبط (تكرار/احتمال ضعيف) يعاود بحرارة أعلى بدل ما يكرر نفس الجملة
    p.greedy.best_of = 1;
    p.suppress_nst = true;           // لا رموز وموسيقى وأصوات غير الكلام
    p.no_speech_thold = 0.6f;
    p.entropy_thold = 2.4f;
    p.logprob_thold = -1.0f;
    // كاشف الكلام (Silero): يشيل السكوت والضجة قبل التفريغ، فما يخترعش جمل في السكوت
    const char *vad = jvad ? env->GetStringUTFChars(jvad, nullptr) : nullptr;
    if (vad && vad[0]) {
        p.vad = true;
        p.vad_model_path = vad;
        p.vad_params = whisper_vad_default_params();
    }
    const char *prompt = jprompt ? env->GetStringUTFChars(jprompt, nullptr) : nullptr;
    if (prompt && prompt[0]) p.initial_prompt = prompt;
    jfloat *pcm = env->GetFloatArrayElements(jpcm, nullptr);
    int rc = whisper_full(ctx, p, pcm, n);
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    std::string out;
    if (rc == 0) {
        int ns = whisper_full_n_segments(ctx);
        for (int i = 0; i < ns; i++) {
            const char *t = whisper_full_get_segment_text(ctx, i);
            long t0 = (long) whisper_full_get_segment_t0(ctx, i), t1 = (long) whisper_full_get_segment_t1(ctx, i);
            if (!t) continue;
            out += std::to_string(t0); out += "\t"; out += std::to_string(t1); out += "\t";
            for (const char *c = t; *c; c++) out += (*c == '\n' || *c == '\t') ? ' ' : *c;
            out += "\n";
        }
    } else {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full rc=%d", rc);
    }
    if (prompt) env->ReleaseStringUTFChars(jprompt, prompt);
    if (vad) env->ReleaseStringUTFChars(jvad, vad);
    jbyteArray arr = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(arr, 0, (jsize) out.size(), (const jbyte *) out.data());
    return arr;
}

// كاشف الكلام وحده (Silero): كم ملي ثانية فيها كلام؟ — لفرز ملفات كيوب اللي فيها رنين بس.
extern "C" JNIEXPORT jlong JNICALL
Java_ly_emad_sada_CubeTalk_nVadInit(JNIEnv *env, jclass, jstring jpath) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_vad_context_params cp = whisper_vad_default_context_params();
    cp.n_threads = 2;
    cp.use_gpu = false;
    whisper_vad_context *v = whisper_vad_init_from_file_with_params(path, cp);
    env->ReleaseStringUTFChars(jpath, path);
    return (jlong) v;
}

extern "C" JNIEXPORT jint JNICALL
Java_ly_emad_sada_CubeTalk_nSpeechMs(JNIEnv *env, jclass, jlong jv, jfloatArray jpcm, jint n, jfloat thr) {
    auto *v = (whisper_vad_context *) jv;
    if (!v || n <= 0) return -1;
    jfloat *pcm = env->GetFloatArrayElements(jpcm, nullptr);
    int ms = -1;
    if (whisper_vad_detect_speech(v, pcm, n)) {
        int np = whisper_vad_n_probs(v);
        float *pr = whisper_vad_probs(v);
        if (np > 0 && pr) {
            long long hit = 0;
            for (int i = 0; i < np; i++) if (pr[i] >= thr) hit++;
            ms = (int) (hit * (long long) n * 1000LL / np / 16000LL);
        }
    }
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    return ms;
}
