// جسر جافا ↔ whisper.cpp: تحميل النموذج وتحويل الصوت لكلام، كله داخل التلفون بدون نت.
#include <jni.h>
#include <string>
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

extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_emad_amr_Asr_nFull(JNIEnv *env, jclass, jlong jctx, jfloatArray jpcm, jint n, jstring jprompt, jint threads, jint beam, jint audioCtx) {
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
            if (t) { if (!out.empty()) out += " "; out += t; }
        }
    } else {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full rc=%d", rc);
    }
    if (prompt) env->ReleaseStringUTFChars(jprompt, prompt);
    jbyteArray arr = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(arr, 0, (jsize) out.size(), (const jbyte *) out.data());
    return arr;
}
