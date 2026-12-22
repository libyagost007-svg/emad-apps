// صدى 8: مرمّز Opus يعطي البتات للكلام والسكوت تقريباً ببلاش، ومتوسط الملف كامل على الرقم المطلوب.
// يكتب Ogg Opus عادي يشتغل في أي مشغل.
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <opus.h>
#include <android/log.h>
#define TAG "Sada8"

static unsigned CRC[256];
static void crc_init(void) {
    static int done = 0; if (done) return; done = 1;
    for (unsigned i = 0; i < 256; i++) { unsigned r = i << 24; for (int j = 0; j < 8; j++) r = (r & 0x80000000u) ? (r << 1) ^ 0x04c11db7u : (r << 1); CRC[i] = r; }
}
static unsigned crc(const unsigned char *b, size_t n) { unsigned c = 0; for (size_t i = 0; i < n; i++) c = (c << 8) ^ CRC[((c >> 24) ^ b[i]) & 0xff]; return c; }

typedef struct { unsigned char *d; size_t n, cap; } Buf;
static int put(Buf *b, const void *p, size_t n) {
    if (b->n + n > b->cap) { size_t c = b->cap ? b->cap * 2 : 65536; while (c < b->n + n) c *= 2; unsigned char *x = realloc(b->d, c); if (!x) return -1; b->d = x; b->cap = c; }
    memcpy(b->d + b->n, p, n); b->n += n; return 0;
}

static int page(Buf *o, int *seq, int type, long long gran, unsigned char **pk, int *len, int n) {
    unsigned char lac[255]; int nl = 0; size_t body = 0;
    for (int i = 0; i < n; i++) { int l = len[i]; while (l >= 255) { lac[nl++] = 255; l -= 255; } lac[nl++] = (unsigned char) l; body += len[i]; }
    size_t hl = 27 + nl; unsigned char *h = calloc(hl + body, 1); if (!h) return -1;
    memcpy(h, "OggS", 4); h[5] = (unsigned char) type;
    for (int i = 0; i < 8; i++) h[6 + i] = (gran >> (8 * i)) & 0xff;
    unsigned serial = 0x53616461;
    for (int i = 0; i < 4; i++) h[14 + i] = (serial >> (8 * i)) & 0xff;
    for (int i = 0; i < 4; i++) h[18 + i] = ((unsigned) *seq >> (8 * i)) & 0xff;
    h[26] = (unsigned char) nl; memcpy(h + 27, lac, nl);
    size_t off = hl; for (int i = 0; i < n; i++) { memcpy(h + off, pk[i], len[i]); off += len[i]; }
    unsigned c = crc(h, hl + body); for (int i = 0; i < 4; i++) h[22 + i] = (c >> (8 * i)) & 0xff;
    int r = put(o, h, hl + body); free(h); (*seq)++; return r;
}

// مرور واحد: يرمّز الصوت كامل ويرجع ملف Ogg في الذاكرة.
static int encode_pass(const short *pcm, int n, const unsigned char *sp, int nsp, int narrow, int sp_bps, int si_bps, Buf *o) {
    const int fms = 60, fs = 16 * fms;
    int err; OpusEncoder *e = opus_encoder_create(16000, 1, OPUS_APPLICATION_VOIP, &err);
    if (!e) return -1;
    opus_encoder_ctl(e, OPUS_SET_COMPLEXITY(9));
    opus_encoder_ctl(e, OPUS_SET_VBR(1));
    opus_encoder_ctl(e, OPUS_SET_SIGNAL(OPUS_SIGNAL_VOICE));
    opus_encoder_ctl(e, OPUS_SET_DTX(1));
    opus_encoder_ctl(e, OPUS_SET_MAX_BANDWIDTH(narrow ? OPUS_BANDWIDTH_NARROWBAND : OPUS_BANDWIDTH_WIDEBAND));
    int look = 0; opus_encoder_ctl(e, OPUS_GET_LOOKAHEAD(&look));
    int seq = 0;
    unsigned char head[19]; memcpy(head, "OpusHead", 8); head[8] = 1; head[9] = 1;
    int ps = look * 3; head[10] = ps & 0xff; head[11] = (ps >> 8) & 0xff;
    unsigned rate = 16000; for (int i = 0; i < 4; i++) head[12 + i] = (rate >> (8 * i)) & 0xff;
    head[16] = head[17] = head[18] = 0;
    unsigned char tags[32]; int tl = 0; memcpy(tags, "OpusTags", 8); tl = 8;
    const char *v = "Sada8"; int vl = 5; tags[tl++] = vl; tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0; memcpy(tags + tl, v, vl); tl += vl;
    tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0;
    unsigned char *p0[1] = {head}; int l0[1] = {19};
    if (page(o, &seq, 2, 0, p0, l0, 1)) goto fail;
    unsigned char *p1[1] = {tags}; int l1[1] = {tl};
    if (page(o, &seq, 0, 0, p1, l1, 1)) goto fail;
    unsigned char *pk[64]; int pl[64]; int np = 0, lacing = 0; long long gran = 0;
    short *frame = malloc(sizeof(short) * fs);
    for (int at = 0; at < n; at += fs) {
        int m = n - at < fs ? n - at : fs;
        memcpy(frame, pcm + at, sizeof(short) * m);
        if (m < fs) memset(frame + m, 0, sizeof(short) * (fs - m));
        int speech = 0;
        for (int k = 0; k < fms / 20; k++) { int idx = at / 320 + k; if (idx < nsp && sp[idx]) speech = 1; }
        opus_encoder_ctl(e, OPUS_SET_BITRATE(speech ? sp_bps : si_bps));
        unsigned char out[1500];
        int len = opus_encode(e, frame, fs, out, sizeof out);
        if (len < 0) { free(frame); goto fail; }
        gran += 48 * fms;
        int need = len / 255 + 1;
        if (np > 0 && (lacing + need > 255 || np >= 50)) {
            if (page(o, &seq, 0, gran - 48 * fms, pk, pl, np)) { free(frame); goto fail; }
            for (int i = 0; i < np; i++) free(pk[i]);
            np = 0; lacing = 0;
        }
        pk[np] = malloc(len > 0 ? len : 1); memcpy(pk[np], out, len); pl[np] = len; np++; lacing += need;
    }
    free(frame);
    if (np > 0) { int r = page(o, &seq, 4, gran, pk, pl, np); for (int i = 0; i < np; i++) free(pk[i]); if (r) goto fail; }
    opus_encoder_destroy(e);
    return 0;
fail:
    opus_encoder_destroy(e);
    return -1;
}

JNIEXPORT jint JNICALL
Java_ly_emad_sada_Sada8_nEncode(JNIEnv *env, jclass cls, jshortArray jpcm, jbyteArray jsp, jboolean narrow, jint target, jstring jout) {
    crc_init();
    jsize n = (*env)->GetArrayLength(env, jpcm), nsp = (*env)->GetArrayLength(env, jsp);
    short *pcm = (*env)->GetShortArrayElements(env, jpcm, NULL);
    jbyte *sp = (*env)->GetByteArrayElements(env, jsp, NULL);
    const char *out = (*env)->GetStringUTFChars(env, jout, NULL);
    double secs = n / 16000.0;
    long long limit = (long long) (target * secs / 8.0);
    int lo = 6000, hi = 40000, best = -1; Buf keep = {0};
    // نلقوا أعلى معدل للكلام يخلي الملف كامل تحت الحد (بحث ثنائي، 7 مرات بالكثير)
    for (int it = 0; it < 7 && lo <= hi; it++) {
        int mid = (lo + hi) / 2; Buf b = {0};
        if (encode_pass(pcm, n, (unsigned char *) sp, nsp, narrow, mid, 6000, &b)) { free(b.d); break; }
        if ((long long) b.n <= limit) { best = mid; free(keep.d); keep = b; lo = mid + 1; }
        else { free(b.d); hi = mid - 1; }
    }
    if (best < 0) { // حتى أقل معدل ما دخلش: نكتبوا أقل شي
        Buf b = {0};
        if (!encode_pass(pcm, n, (unsigned char *) sp, nsp, narrow, 6000, 6000, &b)) { keep = b; best = 6000; }
    }
    int ret = -1;
    if (best > 0 && keep.n > 0) {
        FILE *f = fopen(out, "wb");
        if (f) { if (fwrite(keep.d, 1, keep.n, f) == keep.n) ret = best; fclose(f); }
    }
    __android_log_print(ANDROID_LOG_INFO, TAG, "%.1fs speech_bps=%d bytes=%zu file_bps=%.0f", secs, best, keep.n, keep.n * 8.0 / (secs > 0 ? secs : 1));
    free(keep.d);
    (*env)->ReleaseShortArrayElements(env, jpcm, pcm, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, jsp, sp, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, jout, out);
    return ret;
}
