// صدى 8: المعالجة قبل الضغط + الضغط بـ Opus. نفس الملف يتبنى في التطبيق وفي المختبر.
#include "s8core.h"
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include <opus.h>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

/* ---------------- Ogg ---------------- */
static unsigned CRC[256];
static void crc_init(void) {
    static int done = 0; if (done) return; done = 1;
    for (unsigned i = 0; i < 256; i++) { unsigned r = i << 24; for (int j = 0; j < 8; j++) r = (r & 0x80000000u) ? (r << 1) ^ 0x04c11db7u : (r << 1); CRC[i] = r; }
}
static unsigned crc(const unsigned char *b, size_t n) { unsigned c = 0; for (size_t i = 0; i < n; i++) c = (c << 8) ^ CRC[((c >> 24) ^ b[i]) & 0xff]; return c; }
static int put(S8Buf *b, const void *p, size_t n) {
    if (b->n + n > b->cap) { size_t c = b->cap ? b->cap * 2 : 65536; while (c < b->n + n) c *= 2; unsigned char *x = realloc(b->d, c); if (!x) return -1; b->d = x; b->cap = c; }
    memcpy(b->d + b->n, p, n); b->n += n; return 0;
}
static int page(S8Buf *o, int *seq, int type, long long gran, unsigned char **pk, int *len, int n) {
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

/* ---------------- كاشف الكلام والبوابة (نفس قاعدة التطبيق القديمة) ---------------- */
static int cmpd(const void *a, const void *b) { double x = *(const double *) a, y = *(const double *) b; return x < y ? -1 : x > y; }

int s8_speech(const short *s, int n, int rate, unsigned char *out, int maxn) {
    int F = rate / 50, nf = n / F; if (nf > maxn) nf = maxn; if (nf <= 0) return 0;
    double *db = malloc(sizeof(double) * nf), *so = malloc(sizeof(double) * nf);
    unsigned char *raw = calloc(nf, 1);
    for (int i = 0; i < nf; i++) { double e = 0; for (int j = i * F; j < (i + 1) * F; j++) e += (double) s[j] * s[j]; db[i] = 10 * log10(e / F + 1); }
    memcpy(so, db, sizeof(double) * nf); qsort(so, nf, sizeof(double), cmpd);
    int fi = (int) (nf * 0.10) - 1; if (fi < 0) fi = 0;
    double floor = so[fi];
    for (int i = 0; i < nf; i++) raw[i] = db[i] > floor + 9 && db[i] > 30;
    memset(out, 0, nf);
    for (int i = 0; i < nf; i++) if (raw[i]) for (int j = i - 3 < 0 ? 0 : i - 3; j < nf && j < i + 11; j++) out[j] = 1;
    free(db); free(so); free(raw);
    return nf;
}

void s8_gate(short *s, int n, int rate, const unsigned char *sp, int nsp, float g) {
    int F = rate / 50, w = rate / 100;
    float *gg = malloc(sizeof(float) * n), acc = 0;
    for (int i = 0; i < n; i++) { int f = i / F; gg[i] = f < nsp && sp[f] == 0 ? g : 1.f; }
    float *sm = malloc(sizeof(float) * n);
    for (int i = 0; i < n; i++) { acc += gg[i]; if (i >= w) acc -= gg[i - w]; sm[i] = acc / (i + 1 < w ? i + 1 : w); }
    for (int i = 0; i < n; i++) { float v = s[i] * sm[i]; s[i] = (short) lrintf(v); }
    free(gg); free(sm);
}

/* ---------------- فلاتر ---------------- */
typedef struct { double b0, b1, b2, a1, a2, z1, z2; } Bq;
static void bq_hp(Bq *q, double fs, double f, double Q) {
    double w = 2 * M_PI * f / fs, c = cos(w), al = sin(w) / (2 * Q), a0 = 1 + al;
    q->b0 = (1 + c) / 2 / a0; q->b1 = -(1 + c) / a0; q->b2 = (1 + c) / 2 / a0; q->a1 = -2 * c / a0; q->a2 = (1 - al) / a0; q->z1 = q->z2 = 0;
}
static void bq_peak(Bq *q, double fs, double f, double Q, double gdb) {
    double A = pow(10, gdb / 40), w = 2 * M_PI * f / fs, c = cos(w), al = sin(w) / (2 * Q), a0 = 1 + al / A;
    q->b0 = (1 + al * A) / a0; q->b1 = -2 * c / a0; q->b2 = (1 - al * A) / a0; q->a1 = -2 * c / a0; q->a2 = (1 - al / A) / a0; q->z1 = q->z2 = 0;
}
static inline double bq_run(Bq *q, double x) { double y = q->b0 * x + q->z1; q->z1 = q->b1 * x - q->a1 * y + q->z2; q->z2 = q->b2 * x - q->a2 * y; return y; }

/* ---------------- إزالة ضجة خفيفة (Wiener مع تقدير SNR مسبق، أرضية -12 ديسيبل) ---------------- */
static void fft(double *re, double *im, int N, int inv) {
    for (int i = 1, j = 0; i < N; i++) { int b = N >> 1; for (; j & b; b >>= 1) j ^= b; j ^= b; if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
    for (int len = 2; len <= N; len <<= 1) {
        double a = 2 * M_PI / len * (inv ? 1 : -1), wr = cos(a), wi = sin(a);
        for (int i = 0; i < N; i += len) { double cr = 1, ci = 0;
            for (int k = 0; k < len / 2; k++) {
                double ur = re[i + k], ui = im[i + k], vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci, vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr;
                re[i + k] = ur + vr; im[i + k] = ui + vi; re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi;
                double t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t; } } }
    if (inv) for (int i = 0; i < N; i++) { re[i] /= N; im[i] /= N; }
}
static void denoise(float *x, int n, int rate, double gmin) {
    int N = rate >= 24000 ? 1024 : 512, H = N / 2, K = N / 2 + 1;
    int nfr = (n + H - 1) / H + 1; if (nfr < 3) return;
    double *win = malloc(sizeof(double) * N); for (int i = 0; i < N; i++) win[i] = sqrt(0.5 - 0.5 * cos(2 * M_PI * i / N));
    float *pad = calloc(n + 2 * N, sizeof(float)); memcpy(pad + H, x, sizeof(float) * n);
    float *out = calloc(n + 2 * N, sizeof(float));
    double *pw = malloc(sizeof(double) * nfr * K), *re = malloc(sizeof(double) * N), *im = malloc(sizeof(double) * N);
    double *fe = malloc(sizeof(double) * nfr);
    for (int f = 0; f < nfr; f++) { double e = 0;
        for (int i = 0; i < N; i++) { re[i] = pad[f * H + i] * win[i]; im[i] = 0; } fft(re, im, N, 0);
        for (int k = 0; k < K; k++) { double p = re[k] * re[k] + im[k] * im[k]; pw[f * K + k] = p; e += p; } fe[f] = e; }
    // الضجة: متوسط أهدى 15% من الإطارات
    double *so = malloc(sizeof(double) * nfr); memcpy(so, fe, sizeof(double) * nfr); qsort(so, nfr, sizeof(double), cmpd);
    double thr = so[(int) (nfr * 0.15)];
    double *nz = calloc(K, sizeof(double)); int cnt = 0;
    for (int f = 0; f < nfr; f++) if (fe[f] <= thr) { for (int k = 0; k < K; k++) nz[k] += pw[f * K + k]; cnt++; }
    if (cnt == 0) cnt = 1; for (int k = 0; k < K; k++) nz[k] = nz[k] / cnt + 1e-9;
    double *prevA = calloc(K, sizeof(double));
    for (int f = 0; f < nfr; f++) {
        for (int i = 0; i < N; i++) { re[i] = pad[f * H + i] * win[i]; im[i] = 0; } fft(re, im, N, 0);
        for (int k = 0; k < K; k++) {
            double p = pw[f * K + k], post = p / nz[k];
            double prio = 0.98 * prevA[k] / nz[k] + 0.02 * (post - 1 > 0 ? post - 1 : 0);
            double g = prio / (1 + prio); if (g < gmin) g = gmin;
            prevA[k] = g * g * p;
            re[k] *= g; im[k] *= g; if (k > 0 && k < N / 2) { re[N - k] *= g; im[N - k] *= g; }
        }
        fft(re, im, N, 1);
        for (int i = 0; i < N; i++) out[f * H + i] += (float) (re[i] * win[i]);
    }
    memcpy(x, out + H, sizeof(float) * n);
    free(win); free(pad); free(out); free(pw); free(re); free(im); free(fe); free(so); free(nz); free(prevA);
}

/* ---------------- موازنة مستوى الكلام (على الملف كامل، بدون ضخ) ---------------- */
static void level_window(float *x, int n, int rate) {
    int F = rate / 50, nf = n / F; if (nf < 10) return;
    double *db = malloc(sizeof(double) * nf), *so = malloc(sizeof(double) * nf), *g = malloc(sizeof(double) * nf), *t = malloc(sizeof(double) * nf);
    for (int i = 0; i < nf; i++) { double e = 0; for (int j = i * F; j < (i + 1) * F; j++) e += (double) x[j] * x[j]; db[i] = 10 * log10(e / F / (32768.0 * 32768.0) + 1e-12); }
    memcpy(so, db, sizeof(double) * nf); qsort(so, nf, sizeof(double), cmpd);
    double floor = so[(int) (nf * 0.10)];
    const double target = -20, maxb = 18, maxc = -8;
    double capNoise = -56 - floor; if (capNoise > maxb) capNoise = maxb; if (capNoise < maxc) capNoise = maxc;
    for (int i = 0; i < nf; i++) {
        double p = 0; int c = 0;
        for (int j = i - 12; j <= i + 12; j++) if (j >= 0 && j < nf && db[j] > floor + 6 && db[j] > -60) { p += pow(10, db[j] / 10); c++; }
        int sp = db[i] > floor + 6 && db[i] > -60;
        if (c >= 3) {
            double L = 10 * log10(p / c), G = target - L;
            if (G > maxb) G = maxb; if (G < maxc) G = maxc;
            if (!sp && G > capNoise) G = capNoise;
            g[i] = G;
        } else g[i] = capNoise < 0 ? capNoise : 0;
    }
    for (int pass = 0; pass < 2; pass++) { // تنعيم 100 مل
        for (int i = 0; i < nf; i++) { double s = 0; int c = 0; for (int j = i - 2; j <= i + 2; j++) if (j >= 0 && j < nf) { s += g[j]; c++; } t[i] = s / c; }
        memcpy(g, t, sizeof(double) * nf);
    }
    for (int i = 0; i < n; i++) {
        double pos = (double) i / F - 0.5; int a = pos < 0 ? 0 : (int) pos; if (a >= nf - 1) a = nf - 2; double fr = pos - a; if (fr < 0) fr = 0; if (fr > 1) fr = 1;
        double gd = g[a] * (1 - fr) + g[a + 1] * fr;
        x[i] *= (float) pow(10, gd / 20);
    }
    free(db); free(so); free(g); free(t);
}


/* موازنة لكل جملة: كل مقطع كلام (يفصله سكوت 200 مل) ياخذ رفع واحد ثابت لين مستوى الهدف.
   رفع بس (الصوت العالي ما ينقصش)، فصوت القريب يقعد زي ما هو والطرف الواطي يطلع. */
static void level(float *x, int n, int rate) {
    int F = rate / 50, nf = n / F; if (nf < 10) return;
    double *db = malloc(sizeof(double) * nf), *so = malloc(sizeof(double) * nf), *g = calloc(nf, sizeof(double)), *t = malloc(sizeof(double) * nf);
    unsigned char *sp = calloc(nf, 1), *sd = calloc(nf, 1);
    for (int i = 0; i < nf; i++) { double e = 0; for (int j = i * F; j < (i + 1) * F; j++) e += (double) x[j] * x[j]; db[i] = 10 * log10(e / F / (32768.0 * 32768.0) + 1e-12); }
    memcpy(so, db, sizeof(double) * nf); qsort(so, nf, sizeof(double), cmpd);
    double fl = so[(int) (nf * 0.10)];
    for (int i = 0; i < nf; i++) sp[i] = db[i] > fl + 6 && db[i] > -62;
    for (int i = 0; i < nf; i++) if (sp[i]) for (int j = i - 2; j <= i + 6; j++) if (j >= 0 && j < nf) sd[j] = 1;
    const double target = -20, maxb = 16;
    int i = 0;
    while (i < nf) {
        if (!sd[i]) { i++; continue; }
        int a = i, b = i, quiet = 0;
        for (int k = i; k < nf; k++) { if (sd[k]) { b = k; quiet = 0; } else if (++quiet > 10) break; }
        double p = 0; int c = 0;
        for (int k = a; k <= b; k++) if (sp[k]) { p += pow(10, db[k] / 10); c++; }
        if (c >= 5) {
            double G = target - 10 * log10(p / c); if (G < 0) G = 0; if (G > maxb) G = maxb;
            for (int k = a; k <= b; k++) g[k] = G;
        }
        i = b + 1;
    }
    for (int pass = 0; pass < 2; pass++) { // انتقال 60 مل على الحواف بس
        for (int k = 0; k < nf; k++) { double s2 = 0; int c = 0; for (int j = k - 1; j <= k + 1; j++) if (j >= 0 && j < nf) { s2 += g[j]; c++; } t[k] = s2 / c; }
        memcpy(g, t, sizeof(double) * nf);
    }
    for (int k = 0; k < n; k++) {
        double pos = (double) k / F - 0.5; int a = pos < 0 ? 0 : (int) pos; if (a >= nf - 1) a = nf - 2; double fr = pos - a; if (fr < 0) fr = 0; if (fr > 1) fr = 1;
        x[k] *= (float) pow(10, (g[a] * (1 - fr) + g[a + 1] * fr) / 20);
    }
    free(db); free(so); free(g); free(t); free(sp); free(sd);
}

/* ---------------- سقف ناعم (نظرة قدام 5 مل) ---------------- */
static void limit(float *x, int n, int rate) {
    const float ceil = 0.89f * 32767; int L = rate / 200; float rel = 1 - expf(-1.0f / (0.06f * rate));
    float *req = malloc(sizeof(float) * n);
    for (int i = 0; i < n; i++) { float a = fabsf(x[i]); req[i] = a > ceil ? ceil / a : 1.f; }
    // أقل قيمة في النافذة القادمة
    float *mn = malloc(sizeof(float) * n);
    for (int i = n - 1; i >= 0; i--) { float m = req[i]; for (int j = 1; j <= L && i + j < n; j++) if (req[i + j] < m) m = req[i + j]; mn[i] = m; }
    float g = 1;
    for (int i = 0; i < n; i++) { if (mn[i] < g) g = mn[i]; else g += (1 - g) * rel; x[i] *= g; }
    free(req); free(mn);
}

void s8_dsp(short *s, int n, int rate, int flags) {
    if (!(flags & (S8_LEVEL | S8_LEVELOLD | S8_EQ | S8_LIMIT | S8_DENOISE)) || n < rate / 5) return;
    float *x = malloc(sizeof(float) * n);
    for (int i = 0; i < n; i++) x[i] = s[i];
    if (flags & S8_EQ) { Bq hp; bq_hp(&hp, rate, 80, 0.707); for (int i = 0; i < n; i++) x[i] = (float) bq_run(&hp, x[i]); }
    // الأرضية: -12 ديسيبل (أو -8 الأخف) — الضجة تنزل والكلام ما يتعدنش، فما فيش صوت معدني
    double gmin = (flags & S8_DNSOFT) ? 0.4 : 0.25;
    if ((flags & S8_DENOISE) && !(flags & S8_DNAFTER)) denoise(x, n, rate, gmin);
    if (flags & S8_LEVELOLD) level_window(x, n, rate);
    else if (flags & S8_LEVEL) level(x, n, rate);
    if ((flags & S8_DENOISE) && (flags & S8_DNAFTER)) denoise(x, n, rate, gmin);
    if (flags & S8_EQ) { Bq pk; bq_peak(&pk, rate, 2800, 0.9, 3.0); for (int i = 0; i < n; i++) x[i] = (float) bq_run(&pk, x[i]); }
    if (flags & (S8_LIMIT | S8_LEVEL | S8_LEVELOLD)) limit(x, n, rate);
    for (int i = 0; i < n; i++) { float v = x[i]; if (v > 32767) v = 32767; if (v < -32768) v = -32768; s[i] = (short) lrintf(v); }
    free(x);
}

/* ---------------- الضغط ---------------- */
static int bwval(int b) { return b == S8_NB ? OPUS_BANDWIDTH_NARROWBAND : b == S8_MB ? OPUS_BANDWIDTH_MEDIUMBAND : b == S8_WB ? OPUS_BANDWIDTH_WIDEBAND : OPUS_BANDWIDTH_SUPERWIDEBAND; }

/* لكل 20 مل: المحتوى ضيق؟ صوت الخط الضيق ما يطلعش فوق 4 كيلو أبداً (الطاقة هناك تقعد على مستوى الضجة)،
   وصوتك العريض يطلع هناك في الحروف (س، ش، ف، ت). نحكموا على نافذة نص ثانية. */
unsigned char *s8_narrow(const short *pcm, int n, int rate, int *outn) {
    int F = rate / 50, nf = n / F; *outn = nf; if (nf <= 0) return NULL;
    Bq h1, h2, h3; bq_hp(&h1, rate, 5000, 0.518); bq_hp(&h2, rate, 5000, 0.707); bq_hp(&h3, rate, 5000, 1.932); // بتروورث درجة 6: صوت الخط (تحت 4 كيلو) ما يعديش
    double *hd = malloc(sizeof(double) * nf), *ad = malloc(sizeof(double) * nf), *so = malloc(sizeof(double) * nf);
    unsigned char *m = calloc(nf, 1), *wide = calloc(nf, 1), *act = calloc(nf, 1);
    for (int i = 0; i < nf; i++) { double eh = 0, ea = 0;
        for (int j = i * F; j < (i + 1) * F; j++) { double h = bq_run(&h3, bq_run(&h2, bq_run(&h1, pcm[j]))); eh += h * h; ea += (double) pcm[j] * pcm[j]; }
        hd[i] = 10 * log10(eh / F + 1); ad[i] = 10 * log10(ea / F + 1); }
    memcpy(so, ad, sizeof(double) * nf); qsort(so, nf, sizeof(double), cmpd); double af = so[(int) (nf * 0.10)];
    // أرضية محلية للنطاق العالي (أقل قيمة في ثانية حوالين الإطار): الضجة الثابتة (وشّة الخط) ما تحسبش «عريض»
    double *hs = malloc(sizeof(double) * nf);
    for (int i = 0; i < nf; i++) { double s2 = 0; int c = 0; for (int j = i - 1; j <= i + 1; j++) if (j >= 0 && j < nf) { s2 += hd[j]; c++; } hs[i] = s2 / c; }
    for (int i = 0; i < nf; i++) {
        double lf = 1e9; for (int j = i - 50; j <= i + 50; j++) if (j >= 0 && j < nf && hs[j] < lf) lf = hs[j];
        act[i] = ad[i] > af + 9; wide[i] = hd[i] > lf + 12;
    }
    free(hs);
    for (int i = 0; i < nf; i++) { int a = 0, w = 0;
        for (int j = i - 12; j <= i + 12; j++) if (j >= 0 && j < nf && act[j]) { a++; if (wide[j]) w++; }
        m[i] = a >= 5 && w * 10 < a; }
    free(hd); free(ad); free(so); free(wide); free(act); return m;
}

static int encode_pass(const short *pcm, int n, const unsigned char *sp, int nsp, const S8Opts *o, int sp_bps, int si_bps, S8Buf *og, S8Buf *pkf, const unsigned char *nm, int nnm) {
    const int rate = o->rate, fms = o->fms, fs = rate / 1000 * fms, F = rate / 50;
    int err; OpusEncoder *e = opus_encoder_create(rate, 1, OPUS_APPLICATION_VOIP, &err);
    if (!e) return -1;
    opus_encoder_ctl(e, OPUS_SET_COMPLEXITY(o->complexity));
    opus_encoder_ctl(e, OPUS_SET_VBR(1));
    opus_encoder_ctl(e, OPUS_SET_SIGNAL(OPUS_SIGNAL_VOICE));
    opus_encoder_ctl(e, OPUS_SET_DTX(1));
    opus_encoder_ctl(e, OPUS_SET_MAX_BANDWIDTH(bwval(o->maxbw)));
    int look = 0; opus_encoder_ctl(e, OPUS_GET_LOOKAHEAD(&look));
    int seq = 0;
    unsigned char head[19]; memcpy(head, "OpusHead", 8); head[8] = 1; head[9] = 1;
    int ps = look * (48000 / rate); head[10] = ps & 0xff; head[11] = (ps >> 8) & 0xff;
    unsigned r = (unsigned) rate; for (int i = 0; i < 4; i++) head[12 + i] = (r >> (8 * i)) & 0xff;
    head[16] = head[17] = head[18] = 0;
    unsigned char tags[32]; int tl = 0; memcpy(tags, "OpusTags", 8); tl = 8;
    const char *v = "Sada8"; int vl = 5; tags[tl++] = vl; tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0; memcpy(tags + tl, v, vl); tl += vl;
    tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0; tags[tl++] = 0;
    unsigned char *p0[1] = {head}; int l0[1] = {19};
    if (page(og, &seq, 2, 0, p0, l0, 1)) goto fail;
    unsigned char *p1[1] = {tags}; int l1[1] = {tl};
    if (page(og, &seq, 0, 0, p1, l1, 1)) goto fail;
    unsigned char *pk[64]; int pl[64]; int np = 0, lacing = 0; long long gran = 0;
    short *frame = malloc(sizeof(short) * fs);
    for (int at = 0; at < n; at += fs) {
        int m = n - at < fs ? n - at : fs;
        memcpy(frame, pcm + at, sizeof(short) * m);
        if (m < fs) memset(frame + m, 0, sizeof(short) * (fs - m));
        int speech = 0;
        for (int k = 0; k < fms / 20; k++) { int idx = at / F + k; if (idx < nsp && sp[idx]) speech = 1; }
        opus_encoder_ctl(e, OPUS_SET_BITRATE(speech ? sp_bps : si_bps));
        if (nm) { int nar = 0; for (int k = 0; k < fms / 20; k++) { int idx = at / F + k; if (idx < nnm && nm[idx]) nar++; }
            opus_encoder_ctl(e, OPUS_SET_MAX_BANDWIDTH(nar * 2 > fms / 20 ? OPUS_BANDWIDTH_NARROWBAND : bwval(o->maxbw))); }
        unsigned char out[1500];
        int len = opus_encode(e, frame, fs, out, sizeof out);
        if (len < 0) { free(frame); goto fail; }
        if (pkf) { unsigned char h2[2] = {(unsigned char) (len & 0xff), (unsigned char) (len >> 8)}; put(pkf, h2, 2); put(pkf, out, len); }
        gran += 48 * fms;
        int need = len / 255 + 1;
        if (np > 0 && (lacing + need > 255 || np >= 50)) {
            if (page(og, &seq, 0, gran - 48 * fms, pk, pl, np)) { free(frame); goto fail; }
            for (int i = 0; i < np; i++) free(pk[i]);
            np = 0; lacing = 0;
        }
        pk[np] = malloc(len > 0 ? len : 1); memcpy(pk[np], out, len); pl[np] = len; np++; lacing += need;
    }
    free(frame);
    if (np > 0) { int rr = page(og, &seq, 4, gran, pk, pl, np); for (int i = 0; i < np; i++) free(pk[i]); if (rr) goto fail; }
    opus_encoder_destroy(e);
    return 0;
fail:
    opus_encoder_destroy(e);
    return -1;
}

int s8_encode(const short *pcm, int n, const unsigned char *sp, int nsp, const S8Opts *o, int target_bps, S8Buf *ogg, S8Buf *pkout) {
    crc_init();
    double secs = (double) n / o->rate;
    long long limit_b = (long long) (target_bps * secs / 8.0);
    int lo = 6000, hi = 64000, best = -1; S8Buf keep = {0}, keepk = {0};
    int nnm = o->nnm; const unsigned char *nm = (o->flags & S8_AUTOBW) && o->maxbw > S8_NB ? o->nm : NULL;
    for (int it = 0; it < 8 && lo <= hi; it++) {
        int mid = (lo + hi) / 2; S8Buf b = {0}, k = {0};
        if (encode_pass(pcm, n, sp, nsp, o, mid, 6000, &b, pkout ? &k : NULL, nm, nnm)) { free(b.d); free(k.d); break; }
        if ((long long) b.n <= limit_b) { best = mid; free(keep.d); free(keepk.d); keep = b; keepk = k; lo = mid + 1; }
        else { free(b.d); free(k.d); hi = mid - 1; }
    }
    if (best < 0) {
        S8Buf b = {0}, k = {0};
        if (!encode_pass(pcm, n, sp, nsp, o, 6000, 6000, &b, pkout ? &k : NULL, nm, nnm)) { keep = b; keepk = k; best = 6000; }
    }
    *ogg = keep;
    if (pkout) *pkout = keepk; else free(keepk.d);
    return best;
}
