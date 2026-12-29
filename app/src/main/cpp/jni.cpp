#include <jni.h>
#include <android/bitmap.h>
#include <cstdlib>
#include "scan.h"
#define FN(r, n) extern "C" JNIEXPORT r JNICALL Java_ly_emad_nasikh_Native_##n
struct Px { JNIEnv* e; jobject b; AndroidBitmapInfo i{}; uint8_t* p = nullptr;
    Px(JNIEnv* e, jobject b) : e(e), b(b) { AndroidBitmap_getInfo(e, b, &i); if (i.format == ANDROID_BITMAP_FORMAT_RGBA_8888) AndroidBitmap_lockPixels(e, b, (void**)&p); }
    ~Px() { if (p) AndroidBitmap_unlockPixels(e, b); } };
// مسار الصفحة، ولو آخره «#مقاس=عرضxطول» بالملّيمتر (جواز، بطاقة) صفحة الـPDF تاخذ مقاسها الحقيقي، و«#a4=1» ولا «#a4=2» تحطها على ورقة A4
static Page mkPage(std::string p, int w, int h) { float mw = 0, mh = 0; int sheet = 0; size_t a = p.find("#a4="); if (a != std::string::npos) { sheet = atoi(p.c_str() + a + 4); p = p.substr(0, a); } size_t k = p.find("#mm="); if (k != std::string::npos) { sscanf(p.c_str() + k + 4, "%fx%f", &mw, &mh); p = p.substr(0, k); }
    Page g{p.size() > 3 && p.substr(p.size() - 3) == ".g4" ? 'G' : p.size() > 4 && p.substr(p.size() - 4) == ".mrc" ? 'M' : 'J', p, w, h}; g.mmw = mw; g.mmh = mh; g.sheet = sheet; return g; }
static Quad getQ(JNIEnv* e, jfloatArray a) { Quad q; e->GetFloatArrayRegion(a, 0, 8, (jfloat*)q.p); return q; }
static jfloatArray ret(JNIEnv* e, const Quad& q, float s) { float v[9]; for (int k = 0; k < 4; k++) { v[2 * k] = q.p[k].x; v[2 * k + 1] = q.p[k].y; } v[8] = s; jfloatArray r = e->NewFloatArray(9); e->SetFloatArrayRegion(r, 0, 9, v); return r; }
FN(jfloatArray, detect)(JNIEnv* e, jclass, jobject b) { Px x(e, b); Quad q{}; float s = x.p ? sc_detect(x.p, x.i.width, x.i.height, x.i.stride, q, true) : 0; return ret(e, q, s); }
FN(jfloatArray, detectLive)(JNIEnv* e, jclass, jobject buf, jint w, jint h, jint st) { auto* p = (uint8_t*)e->GetDirectBufferAddress(buf); Quad q{}; float s = 0; if (p && e->GetDirectBufferCapacity(buf) >= (jlong)st * (h - 1) + w * 4) s = sc_detect(p, w, h, st, q, false); return ret(e, q, s); }
FN(jintArray, outSize)(JNIEnv* e, jclass, jfloatArray a, jint w, jint h, jint m, jboolean up) { int o[2]; sc_outsize(getQ(e, a), w, h, m, up, o[0], o[1]); jintArray r = e->NewIntArray(2); e->SetIntArrayRegion(r, 0, 2, o); return r; }
FN(jboolean, render)(JNIEnv* e, jclass, jobject s, jfloatArray a, jobject d, jint mode, jboolean clean, jbyteArray mask) {
    Px x(e, s), y(e, d); if (!x.p || !y.p) return false;
    if (!sc_warp(x.p, x.i.width, x.i.height, x.i.stride, getQ(e, a), y.p, y.i.width, y.i.height, y.i.stride, mode == SCAN)) return false;
    if (clean) sc_clean_edges(y.p, y.i.width, y.i.height, y.i.stride);
    if (mask && e->GetArrayLength(mask) == (jsize)(y.i.width * y.i.height)) { jbyte* m = e->GetByteArrayElements(mask, nullptr); sc_erase(y.p, y.i.width, y.i.height, y.i.stride, (const uint8_t*)m); e->ReleaseByteArrayElements(mask, m, JNI_ABORT); }
    sc_enhance(y.p, y.i.width, y.i.height, y.i.stride, mode); return true; }
FN(jint, textDir)(JNIEnv* e, jclass, jobject b) { Px x(e, b); return x.p ? sc_textdir(x.p, x.i.width, x.i.height, x.i.stride) : 0; }
// قناع «الطبقتين»: بايت لكل بكسل، 1 = كتابة سودة
FN(jboolean, g4m)(JNIEnv* e, jclass, jbyteArray m, jint w, jint h, jstring path) { jbyte* b = e->GetByteArrayElements(m, nullptr); if (!b) return false; const char* c = e->GetStringUTFChars(path, nullptr); bool r = sc_g4((const uint8_t*)b, w, h, w, c, 1); e->ReleaseStringUTFChars(path, c); e->ReleaseByteArrayElements(m, b, JNI_ABORT); return r; }
FN(jboolean, g4)(JNIEnv* e, jclass, jobject b, jstring path) { Px x(e, b); if (!x.p) return false; const char* c = e->GetStringUTFChars(path, nullptr); bool r = sc_g4(x.p, x.i.width, x.i.height, x.i.stride, c); e->ReleaseStringUTFChars(path, c); return r; }
FN(jboolean, pdf)(JNIEnv* e, jclass, jobjectArray ps, jintArray wh, jstring out, jstring title) {
    int n = e->GetArrayLength(ps); std::vector<int> d(n * 2); e->GetIntArrayRegion(wh, 0, n * 2, d.data()); std::vector<Page> v;
    for (int i = 0; i < n; i++) { auto s = (jstring)e->GetObjectArrayElement(ps, i); const char* c = e->GetStringUTFChars(s, nullptr); std::string p(c); e->ReleaseStringUTFChars(s, c); e->DeleteLocalRef(s); v.push_back(mkPage(p, d[2 * i], d[2 * i + 1])); }
    const jchar* t = e->GetStringChars(title, nullptr); std::u16string ti((const char16_t*)t, e->GetStringLength(title)); e->ReleaseStringChars(title, t);
    const char* o = e->GetStringUTFChars(out, nullptr); bool r = sc_pdf(v, o, ti); e->ReleaseStringUTFChars(out, o); return r; }
// PDF فيه كذا مستند: marks = أول صفحة لكل مستند، وعناوينهم تطلع في فهرس الملف
FN(jboolean, pdfMarked)(JNIEnv* e, jclass c, jobjectArray ps, jintArray wh, jstring out, jstring title, jintArray mp, jobjectArray mt) {
    int n = e->GetArrayLength(ps); std::vector<int> d(n * 2); e->GetIntArrayRegion(wh, 0, n * 2, d.data()); std::vector<Page> v;
    for (int i = 0; i < n; i++) { auto s = (jstring)e->GetObjectArrayElement(ps, i); const char* cc = e->GetStringUTFChars(s, nullptr); std::string p(cc); e->ReleaseStringUTFChars(s, cc); e->DeleteLocalRef(s); v.push_back(mkPage(p, d[2 * i], d[2 * i + 1])); }
    auto u16 = [&](jstring s) { const jchar* t = e->GetStringChars(s, nullptr); std::u16string r((const char16_t*)t, e->GetStringLength(s)); e->ReleaseStringChars(s, t); return r; };
    std::u16string ti = u16(title); int m = e->GetArrayLength(mp); std::vector<int> pi(m); if (m) e->GetIntArrayRegion(mp, 0, m, pi.data()); std::vector<Mark> mk;
    for (int i = 0; i < m && i < e->GetArrayLength(mt); i++) { auto s = (jstring)e->GetObjectArrayElement(mt, i); mk.push_back({pi[i], u16(s)}); e->DeleteLocalRef(s); }
    const char* o = e->GetStringUTFChars(out, nullptr); bool r = sc_pdf(v, o, ti, mk); e->ReleaseStringUTFChars(out, o); return r; }
FN(jfloatArray, tighten)(JNIEnv* e, jclass, jobject b, jfloatArray a) { Px x(e, b); Quad q = getQ(e, a); if (x.p) sc_tighten_quad(x.p, x.i.width, x.i.height, x.i.stride, q); return ret(e, q, 1); }
// مكان الصورة في صفحة A4 (للاختبارات): عرض الصفحة وطولها، وبعدهم x وy وعرض الصورة وطولها بنقاط PDF
FN(jfloatArray, sheet)(JNIEnv* e, jclass, jint w, jint h, jint kind) { Sheet s = sc_sheet(w, h, kind); float v[6] = {(float)s.W, (float)s.H, (float)s.x, (float)s.y, (float)s.w, (float)s.h}; jfloatArray r = e->NewFloatArray(6); e->SetFloatArrayRegion(r, 0, 6, v); return r; }
