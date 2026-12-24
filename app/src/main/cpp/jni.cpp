#include <jni.h>
#include <android/bitmap.h>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include <cstdio>
#include <cstring>
#include "core.h"
#include "scan.h"
#define FN(r, n) extern "C" JNIEXPORT r JNICALL Java_ly_emad_marsam_Core_##n
namespace {
struct Px { JNIEnv* e; jobject b; AndroidBitmapInfo i{}; uint8_t* p = nullptr;
    Px(JNIEnv* e, jobject b) : e(e), b(b) { if (b && !AndroidBitmap_getInfo(e, b, &i) && i.format == ANDROID_BITMAP_FORMAT_RGBA_8888) AndroidBitmap_lockPixels(e, b, (void**)&p); }
    ~Px() { if (p) AndroidBitmap_unlockPixels(e, b); }
    std::vector<uint8_t> tight() const { std::vector<uint8_t> v((size_t)i.width * i.height * 4); for (uint32_t y = 0; y < i.height; y++) memcpy(&v[(size_t)y * i.width * 4], p + (size_t)y * i.stride, (size_t)i.width * 4); return v; }
    void put(const std::vector<uint8_t>& v) { for (uint32_t y = 0; y < i.height; y++) memcpy(p + (size_t)y * i.stride, &v[(size_t)y * i.width * 4], (size_t)i.width * 4); } };
struct Str { JNIEnv* e; jstring s; const char* c; Str(JNIEnv* e, jstring s) : e(e), s(s), c(e->GetStringUTFChars(s, nullptr)) {} ~Str() { e->ReleaseStringUTFChars(s, c); } };
// the file is read through the page cache, never copied into the app's memory
struct Map { const uint8_t* p = nullptr; size_t n = 0; Map(const char* f) { int d = open(f, O_RDONLY); if (d < 0) return; struct stat s; if (!fstat(d, &s) && s.st_size > 0) { void* m = mmap(nullptr, s.st_size, PROT_READ, MAP_PRIVATE, d, 0); if (m != MAP_FAILED) { p = (const uint8_t*)m; n = s.st_size; } } close(d); } ~Map() { if (p) munmap((void*)p, n); } };
bool writeAll(const char* f, const std::vector<uint8_t>& v) { FILE* o = fopen(f, "wb"); if (!o) return false; bool ok = fwrite(v.data(), 1, v.size(), o) == v.size(); ok &= !fclose(o); return ok; }
void fail(JNIEnv* e, const std::string& s) { e->ThrowNew(e->FindClass("java/io/IOException"), s.c_str()); }
Quad getQ(JNIEnv* e, jfloatArray a) { Quad q; e->GetFloatArrayRegion(a, 0, 8, (jfloat*)q.p); return q; }
}
FN(jintArray, jpegInfo)(JNIEnv* e, jclass, jstring f) { Str s(e, f); Map m(s.c); MsInfo i; if (!m.p || !ms_jpeg_info(m.p, m.n, i)) return nullptr; jint v[9] = {i.w, i.h, i.orientation, i.comps, i.hs, i.vs, i.progressive, i.gain, i.icc}; jintArray r = e->NewIntArray(9); e->SetIntArrayRegion(r, 0, 9, v); return r; }
FN(void, jpegRegion)(JNIEnv* e, jclass, jstring f, jint x, jint y, jobject bmp) { Str s(e, f); Map m(s.c); std::string err = "cannot open"; { Px b(e, bmp); if (m.p && b.p && ms_jpeg_region(m.p, m.n, x, y, b.i.width, b.i.height, b.p, b.i.stride, err)) return; } fail(e, err); }
// pics and masks: ARGB bitmaps of the same size; a mask pixel counts when its alpha is not zero
FN(jlongArray, jpegPatch)(JNIEnv* e, jclass, jstring f, jstring to, jintArray xy, jobjectArray pics, jobjectArray masks) {
    Str s(e, f), t(e, to); Map m(s.c); if (!m.p) { fail(e, "cannot open"); return nullptr; } const int n = e->GetArrayLength(pics); std::vector<jint> at(n * 2); if (n) e->GetIntArrayRegion(xy, 0, n * 2, at.data()); std::vector<std::vector<uint8_t>> px(n), mk(n); std::vector<MsPatch> p(n);
    for (int i = 0; i < n; i++) { jobject a = e->GetObjectArrayElement(pics, i), b = e->GetObjectArrayElement(masks, i); { Px A(e, a), B(e, b); if (!A.p || !B.p || A.i.width != B.i.width || A.i.height != B.i.height) { fail(e, "bad patch"); return nullptr; } px[i] = A.tight(); mk[i].resize((size_t)A.i.width * A.i.height); for (uint32_t y = 0; y < A.i.height; y++) for (uint32_t x = 0; x < A.i.width; x++) mk[i][(size_t)y * A.i.width + x] = B.p[(size_t)y * B.i.stride + x * 4 + 3]; p[i] = {at[i * 2], at[i * 2 + 1], (int)A.i.width, (int)A.i.height, px[i].data(), mk[i].data()}; } e->DeleteLocalRef(a); e->DeleteLocalRef(b); }
    std::vector<uint8_t> out; long st[4]; std::string err; if (!ms_jpeg_patch(m.p, m.n, p.data(), n, out, st, err) || !writeAll(t.c, out)) { fail(e, err.empty() ? "cannot write" : err); return nullptr; }
    jlong v[4] = {st[0], st[1], st[2], st[3]}; jlongArray r = e->NewLongArray(4); e->SetLongArrayRegion(r, 0, 4, v); return r; }
static MsTone tone(JNIEnv* e, jbyteArray lut, jfloat sat) { MsTone t; e->GetByteArrayRegion(lut, 0, 768, (jbyte*)t.lut); t.sat = sat; return t; }
FN(void, jpegTone)(JNIEnv* e, jclass, jstring f, jstring to, jbyteArray lut, jfloat sat) { Str s(e, f), t(e, to); Map m(s.c); std::vector<uint8_t> out; std::string err = "cannot open"; if (!m.p || !ms_jpeg_tone(m.p, m.n, tone(e, lut, sat), out, err) || !writeAll(t.c, out)) fail(e, err.empty() ? "cannot write" : err); }
FN(void, tone)(JNIEnv* e, jclass, jobject bmp, jbyteArray lut, jfloat sat) { MsTone t = tone(e, lut, sat); Px b(e, bmp); if (b.p) for (uint32_t y = 0; y < b.i.height; y++) ms_tone_row(b.p + (size_t)y * b.i.stride, b.i.width, 4, t); }
FN(void, refine)(JNIEnv* e, jclass, jobject img, jobject coarse, jobject mask, jfloat scale, jint th, jint rim) { Px a(e, img), c(e, coarse), m(e, mask); if (!a.p || !c.p || !m.p || a.i.width != c.i.width || a.i.height != c.i.height || a.i.width != m.i.width || a.i.height != m.i.height) return; std::vector<uint8_t> A = a.tight(), C = c.tight(), M((size_t)a.i.width * a.i.height); for (uint32_t y = 0; y < m.i.height; y++) for (uint32_t x = 0; x < m.i.width; x++) M[(size_t)y * m.i.width + x] = m.p[(size_t)y * m.i.stride + x * 4 + 3] ? 255 : 0; std::vector<uint8_t> B = A; ms_refine(A.data(), C.data(), M.data(), a.i.width, a.i.height, scale, th, 1); ms_rim(A.data(), B.data(), M.data(), a.i.width, a.i.height, rim); a.put(A); }
// the sheet of paper inside a picture: eight corner numbers and how sure
FN(jfloatArray, page)(JNIEnv* e, jclass, jobject bmp) { float v[9] = {0}; { Px b(e, bmp); Quad q{}; if (b.p) { v[8] = sc_detect(b.p, b.i.width, b.i.height, b.i.stride, q, true); memcpy(v, q.p, 32); } } jfloatArray r = e->NewFloatArray(9); e->SetFloatArrayRegion(r, 0, 9, v); return r; }
FN(jintArray, pageSize)(JNIEnv* e, jclass, jfloatArray q, jint w, jint h, jint longest) { jint o[2]; int a, b; sc_outsize(getQ(e, q), w, h, longest, false, a, b); o[0] = a; o[1] = b; jintArray r = e->NewIntArray(2); e->SetIntArrayRegion(r, 0, 2, o); return r; }
FN(jboolean, flatten)(JNIEnv* e, jclass, jobject src, jfloatArray q, jobject dst) { Px a(e, src), b(e, dst); return a.p && b.p && sc_warp(a.p, a.i.width, a.i.height, a.i.stride, getQ(e, q), b.p, b.i.width, b.i.height, b.i.stride); }
// mode: 0 colour, 1 grey, 2 black and white
FN(void, clean)(JNIEnv* e, jclass, jobject bmp, jint mode) { Px b(e, bmp); if (b.p) sc_enhance(b.p, b.i.width, b.i.height, b.i.stride, mode); }
