// صدى 8: واجهة التطبيق لمحرك s8core.c (نفس الكود اللي اتجرب في المختبر).
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <android/log.h>
#include "s8core.h"
#define TAG "Sada8"

/** المعالجة (موازنة/إبراز/تنظيف/سقف) + كاشف الكلام + البوابة + الضغط على الحجم المطلوب. يرجع معدل الكلام أو -1. */
JNIEXPORT jint JNICALL
Java_ly_emad_sada_Sada8_nProcess(JNIEnv *env, jclass cls, jshortArray jpcm, jint rate, jint flags, jfloat gate, jint fms, jint maxbw, jint cx, jint target, jstring jout) {
    jsize n = (*env)->GetArrayLength(env, jpcm);
    short *src = (*env)->GetShortArrayElements(env, jpcm, NULL);
    short *s = malloc(sizeof(short) * (n > 0 ? n : 1));
    memcpy(s, src, sizeof(short) * n);
    (*env)->ReleaseShortArrayElements(env, jpcm, src, JNI_ABORT);
    const char *out = (*env)->GetStringUTFChars(env, jout, NULL);
    int nnm = 0; unsigned char *nm = (flags & S8_AUTOBW) ? s8_narrow(s, n, rate, &nnm) : NULL; // على الصوت الأصلي قبل الرفع
    s8_dsp(s, n, rate, flags);
    int maxn = n / (rate / 50) + 1; unsigned char *sp = calloc(maxn, 1);
    int nsp = s8_speech(s, n, rate, sp, maxn);
    s8_gate(s, n, rate, sp, nsp, gate);
    S8Opts o = { rate, fms, maxbw, flags, cx, nm, nnm };
    S8Buf og = {0};
    int best = s8_encode(s, n, sp, nsp, &o, target, &og, NULL);
    int ret = -1;
    if (best > 0 && og.n > 0) {
        FILE *f = fopen(out, "wb");
        if (f) { if (fwrite(og.d, 1, og.n, f) == og.n) ret = best; fclose(f); }
    }
    double secs = (double) n / rate;
    __android_log_print(ANDROID_LOG_INFO, TAG, "%.1fs rate=%d flags=%d speech_bps=%d bytes=%zu file_bps=%.0f", secs, rate, flags, best, og.n, og.n * 8.0 / (secs > 0 ? secs : 1));
    free(og.d); free(sp); free(s); free(nm);
    (*env)->ReleaseStringUTFChars(env, jout, out);
    return ret;
}
