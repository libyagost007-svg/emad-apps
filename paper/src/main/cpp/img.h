// أدوات الصورة التي يحتاجها محرّك الورقة. كل صورة هنا قناة واحدة من الأعداد العشرية. بلا مكتبات خارجية.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <functional>
#include <thread>
#include <atomic>
#include <vector>
struct Im { int w = 0, h = 0; std::vector<float> d; Im() {} Im(int w, int h, float v = 0) : w(w), h(h), d((size_t)w * h, v) {}
    float* row(int y) { return d.data() + (size_t)y * w; } const float* row(int y) const { return d.data() + (size_t)y * w; }
    float& at(int x, int y) { return d[(size_t)y * w + x]; } float at(int x, int y) const { return d[(size_t)y * w + x]; } bool empty() const { return d.empty(); } };
struct Bits { int w = 0, h = 0; std::vector<uint8_t> d; Bits() {} Bits(int w, int h, uint8_t v = 0) : w(w), h(h), d((size_t)w * h, v) {}
    uint8_t* row(int y) { return d.data() + (size_t)y * w; } const uint8_t* row(int y) const { return d.data() + (size_t)y * w; }
    uint8_t& at(int x, int y) { return d[(size_t)y * w + x]; } uint8_t at(int x, int y) const { return d[(size_t)y * w + x]; }
    size_t count() const { size_t n = 0; for (uint8_t v : d) n += v != 0; return n; } };
struct Box { int x0 = 0, y0 = 0, x1 = 0, y1 = 0; int w() const { return x1 - x0; } int h() const { return y1 - y0; } bool none() const { return x1 <= x0 || y1 <= y0; } };

inline int cores() { static int n = std::max(1, std::min(4, (int)std::thread::hardware_concurrency() / 2)); return n; }
inline void par(int n, const std::function<void(int)>& f) {
    int t = std::min(cores(), n); if (t < 2) { for (int i = 0; i < n; i++) f(i); return; }
    std::atomic<int> at{0}; std::vector<std::thread> v; auto run = [&] { for (int i; (i = at++) < n;) f(i); };
    for (int k = 1; k < t; k++) v.emplace_back(run); run(); for (auto& x : v) x.join();
}
inline int mirror(int i, int n) { if (n == 1) return 0; while (i < 0 || i >= n) i = i < 0 ? -i : 2 * n - 2 - i; return i; }
inline Im turn(const Im& a) { Im o(a.h, a.w); const int B = 32; for (int y0 = 0; y0 < a.h; y0 += B) for (int x0 = 0; x0 < a.w; x0 += B) for (int y = y0; y < std::min(a.h, y0 + B); y++) for (int x = x0; x < std::min(a.w, x0 + B); x++) o.d[(size_t)x * a.h + y] = a.d[(size_t)y * a.w + x]; return o; }
namespace blur_ {
inline void convRows(Im& a, const std::vector<float>& k) { const int r = (int)k.size() / 2, w = a.w; std::vector<float> p(w + 2 * r), o(w); for (int y = 0; y < a.h; y++) { float* s = a.row(y); for (int x = -r; x < w + r; x++) p[x + r] = s[mirror(x, w)]; std::fill(o.begin(), o.end(), 0.f); for (int i = 0; i <= 2 * r; i++) { const float c = k[i]; const float* q = p.data() + i; float* z = o.data(); for (int x = 0; x < w; x++) z[x] += c * q[x]; } memcpy(s, o.data(), w * 4); } }
inline void convCols(Im& a, const std::vector<float>& k) { const int r = (int)k.size() / 2, w = a.w, h = a.h; Im o(w, h); for (int y = 0; y < h; y++) { float* z = o.row(y); for (int i = 0; i <= 2 * r; i++) { const float c = k[i]; const float* q = a.row(mirror(y + i - r, h)); for (int x = 0; x < w; x++) z[x] += c * q[x]; } } a = std::move(o); }
inline void boxRows(Im& a, int r) { const int w = a.w; std::vector<float> p(w + 2 * r + 1); const float n = 1.f / (2 * r + 1); for (int y = 0; y < a.h; y++) { float* s = a.row(y); for (int x = -r; x <= w + r - 1; x++) p[x + r] = s[mirror(x, w)]; p[w + 2 * r] = 0; double t = 0; for (int x = 0; x < 2 * r + 1; x++) t += p[x]; for (int x = 0; x < w; x++) { s[x] = (float)(t * n); t += p[x + 2 * r + 1] - p[x]; } } }
}
inline std::vector<float> bell(float s) { int r = std::max(1, (int)std::lround(s * 4)); std::vector<float> k(2 * r + 1); double t = 0; for (int i = -r; i <= r; i++) t += k[i + r] = std::exp(-.5f * i * i / (s * s)); for (float& v : k) v /= t; return k; }
/** تمويه غاوسي. الواسع منه ثلاث مرات متوسط متحرك، والفرق لا يُرى. */
inline Im gauss(Im a, float s) {
    if (s <= 0 || a.empty()) return a;
    if (s < 5) { auto k = bell(s); blur_::convRows(a, k); blur_::convCols(a, k); return a; }
    int W[3]; { double wi = std::sqrt(12. * s * s / 3 + 1); int l = (int)wi; if (l % 2 == 0) l--; int m = (int)std::lround((12. * s * s - 3. * l * l - 12. * l - 9) / (-4. * l - 4)); for (int i = 0; i < 3; i++) W[i] = i < m ? l : l + 2; }
    for (int i = 0; i < 3; i++) blur_::boxRows(a, W[i] / 2); Im t = turn(a); for (int i = 0; i < 3; i++) blur_::boxRows(t, W[i] / 2); return turn(t);
}
inline Im boxBlur(Im a, int k) { blur_::boxRows(a, k / 2); Im t = turn(a); blur_::boxRows(t, k / 2); return turn(t); }
namespace morph_ {
inline void maxRows(Im& a, int k) { const int r = k / 2, w = a.w; const float L = -1e30f; int n = (w + 2 * r + k - 1) / k * k; std::vector<float> p(n), f(n), b(n); for (int y = 0; y < a.h; y++) { float* s = a.row(y); std::fill(p.begin(), p.end(), L); memcpy(p.data() + r, s, w * 4); for (int i = 0; i < n; i++) f[i] = i % k ? std::max(f[i - 1], p[i]) : p[i]; for (int i = n - 1; i >= 0; i--) b[i] = (i % k == k - 1) ? p[i] : std::max(b[i + 1], p[i]); for (int x = 0; x < w; x++) s[x] = std::max(b[x], f[x + k - 1]); } }
}
inline Im dilate(Im a, int kx, int ky) { if (kx > 1) morph_::maxRows(a, kx | 1); if (ky > 1) { Im t = turn(a); morph_::maxRows(t, ky | 1); a = turn(t); } return a; }
inline Im erode(Im a, int kx, int ky) { for (float& v : a.d) v = -v; a = dilate(std::move(a), kx, ky); for (float& v : a.d) v = -v; return a; }
/** توسيع قناع بمستطيل، بنصفي عرضه وارتفاعه. */
inline Bits grow(const Bits& a, int rx, int ry) { Bits t(a.w, a.h), o(a.w, a.h); for (int y = 0; y < a.h; y++) { const uint8_t* s = a.row(y); uint8_t* z = t.row(y); int last = -1 << 30; for (int x = 0; x < a.w; x++) { if (s[x]) last = x; if (x - last <= rx) z[x] = 1; } last = 1 << 30; for (int x = a.w - 1; x >= 0; x--) { if (s[x]) last = x; if (last - x <= rx) z[x] = 1; } } for (int y = 0; y < a.h; y++) { uint8_t* z = o.row(y); for (int k = std::max(0, y - ry); k <= std::min(a.h - 1, y + ry); k++) { const uint8_t* s = t.row(k); for (int x = 0; x < a.w; x++) z[x] |= s[x]; } } return o; }
/** توسيع بدائرة نصف قطرها r. */
inline Bits growRound(const Bits& a, int r) { Bits o(a.w, a.h); std::vector<int> dx(2 * r + 1); for (int i = -r; i <= r; i++) dx[i + r] = r ? (int)std::lrint(r * std::sqrt((double)(r * r - i * i) / (r * r))) : 0; for (int i = -r; i <= r; i++) { const int R = dx[i + r]; for (int y = 0; y < a.h; y++) { int Y = y + i; if (Y < 0 || Y >= a.h) continue; const uint8_t* s = a.row(y); uint8_t* z = o.row(Y); int last = -1 << 30; for (int x = 0; x < a.w; x++) { if (s[x]) last = x; if (x - last <= R) z[x] = 1; } last = 1 << 30; for (int x = a.w - 1; x >= 0; x--) { if (s[x]) last = x; if (last - x <= R) z[x] = 1; } } } return o; }
inline Bits shrink(const Bits& a, int r, bool round) { Bits n(a.w, a.h); for (size_t i = 0; i < a.d.size(); i++) n.d[i] = !a.d[i]; n = round ? growRound(n, r) : grow(n, r, r); for (uint8_t& v : n.d) v = !v; return n; }
struct Blob { int x = 0, y = 0, w = 0, h = 0, n = 0; double cx = 0, cy = 0; };
/** أجزاء القناع المتصلة. الرقم صفر هو الفراغ. */
inline std::vector<Blob> blobs(const Bits& m, std::vector<int>& lb) {
    const int w = m.w, h = m.h; lb.assign((size_t)w * h, 0); std::vector<int> up{0}; auto find = [&](int a) { while (up[a] != a) a = up[a] = up[up[a]]; return a; };
    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { if (!m.at(x, y)) continue; int k = 0; const size_t i = (size_t)y * w + x; auto see = [&](int v) { if (!v) return; v = find(v); if (!k) k = v; else if (k != v) { int a = std::min(k, v), b = std::max(k, v); up[b] = a; k = a; } }; if (x) see(lb[i - 1]); if (y) { see(lb[i - w]); if (x) see(lb[i - w - 1]); if (x < w - 1) see(lb[i - w + 1]); } if (!k) { k = (int)up.size(); up.push_back(k); } lb[i] = k; }
    std::vector<int> id(up.size(), 0); std::vector<Blob> o(1); for (size_t i = 0; i < lb.size(); i++) if (lb[i]) { int r = find(lb[i]); if (!id[r]) { id[r] = (int)o.size(); Blob b; b.x = w; b.y = h; b.w = b.h = -1; o.push_back(b); } int k = lb[i] = id[r], x = (int)(i % w), y = (int)(i / w); Blob& b = o[k]; b.x = std::min(b.x, x); b.y = std::min(b.y, y); b.w = std::max(b.w, x); b.h = std::max(b.h, y); b.n++; b.cx += x; b.cy += y; }
    for (size_t k = 1; k < o.size(); k++) { Blob& b = o[k]; b.w = b.w - b.x + 1; b.h = b.h - b.y + 1; b.cx /= b.n; b.cy /= b.n; } return o;
}
/** النسبة المئوية بين القيم، مثل numpy. */
inline float pct(std::vector<float> v, double p) { if (v.empty()) return 0; double k = (v.size() - 1) * p / 100; size_t a = (size_t)k; std::nth_element(v.begin(), v.begin() + a, v.end()); float x = v[a]; if (a + 1 >= v.size()) return x; float y = *std::min_element(v.begin() + a + 1, v.end()); return x + (y - x) * (float)(k - a); }
inline float mid(std::vector<float> v) { return pct(std::move(v), 50); }
/** بُعد كل نقطة عن حافة الحرف: موجب داخله وسالب خارجه. */
inline std::vector<float> edt(const std::vector<uint8_t>& on, int w, int h) { // مربع البعد إلى أقرب نقطة فارغة (0)
    const double INF = 1e10; std::vector<float> f((size_t)w * h); for (size_t i = 0; i < f.size(); i++) f[i] = on[i] ? (float)INF : 0; int n = std::max(w, h); std::vector<double> a(n), b(n), z(n + 1); std::vector<int> v(n);
    auto one = [&](int n) { int k = 0; v[0] = 0; z[0] = -INF; z[1] = INF; for (int q = 1; q < n; q++) { double s; while (true) { s = ((a[q] + (double)q * q) - (a[v[k]] + (double)v[k] * v[k])) / (2. * q - 2. * v[k]); if (s <= z[k] && k > 0) k--; else break; } if (s <= z[k]) { v[k] = q; z[k] = -INF; z[k + 1] = INF; } else { k++; v[k] = q; z[k] = s; z[k + 1] = INF; } } k = 0; for (int q = 0; q < n; q++) { while (z[k + 1] < q) k++; double d = q - v[k]; b[q] = d * d + a[v[k]]; } };
    for (int x = 0; x < w; x++) { for (int y = 0; y < h; y++) a[y] = f[(size_t)y * w + x]; one(h); for (int y = 0; y < h; y++) f[(size_t)y * w + x] = (float)b[y]; }
    for (int y = 0; y < h; y++) { float* z_ = &f[(size_t)y * w]; for (int x = 0; x < w; x++) a[x] = z_[x]; one(w); for (int x = 0; x < w; x++) z_[x] = (float)b[x]; } return f;
}
inline float lerpAt(const Im& a, float x, float y, float out = 0) { int X = (int)std::floor(x), Y = (int)std::floor(y); float u = x - X, v = y - Y; auto g = [&](int i, int j) { return i < 0 || j < 0 || i >= a.w || j >= a.h ? out : a.d[(size_t)j * a.w + i]; }; return (g(X, Y) * (1 - u) + g(X + 1, Y) * u) * (1 - v) + (g(X, Y + 1) * (1 - u) + g(X + 1, Y + 1) * u) * v; }
inline float cubicAt(const Im& a, float x, float y) { int X = (int)std::floor(x), Y = (int)std::floor(y); if (X < -2 || Y < -2 || X > a.w + 1 || Y > a.h + 1) return 0; auto k = [](float t, float* c) { const float A = -.75f; c[0] = ((A * (t + 1) - 5 * A) * (t + 1) + 8 * A) * (t + 1) - 4 * A; c[1] = ((A + 2) * t - (A + 3)) * t * t + 1; float s = 1 - t; c[2] = ((A + 2) * s - (A + 3)) * s * s + 1; c[3] = 1 - c[0] - c[1] - c[2]; }; float cx[4], cy[4], o = 0; k(x - X, cx); k(y - Y, cy); for (int j = 0; j < 4; j++) { int q = Y + j - 1; if (q < 0 || q >= a.h) continue; float r = 0; for (int i = 0; i < 4; i++) { int p = X + i - 1; if (p >= 0 && p < a.w) r += cx[i] * a.at(p, q); } o += cy[j] * r; } return o; }
/** تصغير بمتوسط المساحة، وتكبير بخط مستقيم. */
inline Im resize(const Im& a, int W, int H) {
    auto axis = [](int n, int N, std::vector<std::vector<std::pair<int, float>>>& t) { t.resize(N); double k = (double)n / N; for (int i = 0; i < N; i++) { if (k > 1) { double s = i * k, e = std::min<double>(n, s + k); for (int q = (int)s; q < std::ceil(e - 1e-9); q++) { double c = std::min<double>(q + 1, e) - std::max<double>(q, s); if (c > 1e-9) t[i].push_back({std::min(q, n - 1), (float)(c / (e - s))}); } } else { double c = (i + .5) * k - .5; int q = (int)std::floor(c); float u = (float)(c - q); t[i].push_back({std::clamp(q, 0, n - 1), 1 - u}); t[i].push_back({std::clamp(q + 1, 0, n - 1), u}); } } };
    std::vector<std::vector<std::pair<int, float>>> X, Y; axis(a.w, W, X); axis(a.h, H, Y); Im t(W, a.h), o(W, H); for (int y = 0; y < a.h; y++) { const float* s = a.row(y); float* z = t.row(y); for (int x = 0; x < W; x++) { float v = 0; for (auto& p : X[x]) v += s[p.first] * p.second; z[x] = v; } } for (int y = 0; y < H; y++) { float* z = o.row(y); for (auto& p : Y[y]) { const float* s = t.row(p.first); for (int x = 0; x < W; x++) z[x] += s[x] * p.second; } } return o;
}
inline Im resizeCubic(const Im& a, int W, int H) { Im o(W, H); double kx = (double)a.w / W, ky = (double)a.h / H; Im p(a.w + 6, a.h + 6); for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) p.at(x, y) = a.at(std::clamp(x - 3, 0, a.w - 1), std::clamp(y - 3, 0, a.h - 1)); for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) o.at(x, y) = cubicAt(p, (float)((x + .5) * kx - .5) + 3, (float)((y + .5) * ky - .5) + 3); return o; }
inline Box around(const Bits& m) { Box b{m.w, m.h, 0, 0}; for (int y = 0; y < m.h; y++) { const uint8_t* r = m.row(y); for (int x = 0; x < m.w; x++) if (r[x]) { b.x0 = std::min(b.x0, x); b.x1 = std::max(b.x1, x + 1); b.y0 = std::min(b.y0, y); b.y1 = y + 1; } } return b.none() ? Box{} : b; }
