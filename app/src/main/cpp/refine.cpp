#include "core.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <thread>
#include <vector>
namespace {
typedef std::vector<float> F;
template <class Fn> void rows(int n, int th, Fn f) {
    th = std::max(1, std::min(th, n)); if (th == 1) { f(0, n, 0); return; }
    std::vector<std::thread> t; for (int i = 0; i < th; i++) t.emplace_back([=] { f((int)((int64_t)n * i / th), (int)((int64_t)n * (i + 1) / th), i); });
    for (auto& x : t) x.join();
}
// three box passes, close to a gaussian; p has c channels interleaved
void blur(F& p, int w, int h, int c, int r, int th) {
    if (r < 1) return; F t(p.size()); const float d = 1.f / (2 * r + 1);
    for (int k = 0; k < 3; k++) {
        rows(h, th, [&](int a, int b, int) { for (int y = a; y < b; y++) for (int j = 0; j < c; j++) { const float* s = &p[(size_t)y * w * c + j]; float* o = &t[(size_t)y * w * c + j]; double q = 0;
            for (int i = -r; i <= r; i++) q += s[std::clamp(i, 0, w - 1) * c];
            for (int x = 0; x < w; x++) { o[x * c] = (float)(q * d); q += s[std::min(w - 1, x + r + 1) * c] - s[std::max(0, x - r) * c]; } } });
        rows(w * c, th, [&](int a, int b, int) { std::vector<double> q(b - a, 0.0); for (int i = -r; i <= r; i++) { const float* s = &t[(size_t)std::clamp(i, 0, h - 1) * w * c]; for (int x = a; x < b; x++) q[x - a] += s[x]; }
            for (int y = 0; y < h; y++) { const float* u = &t[(size_t)std::min(h - 1, y + r + 1) * w * c]; const float* v = &t[(size_t)std::max(0, y - r) * w * c]; float* o = &p[(size_t)y * w * c]; for (int x = a; x < b; x++) { o[x] = (float)(q[x - a] * d); q[x - a] += u[x] - v[x]; } } });
    }
}
struct Rng { uint32_t s; uint32_t n() { s ^= s << 13; s ^= s >> 17; s ^= s << 5; return s; } int in(int a, int b) { return b <= a ? a : a + (int)(n() % (uint32_t)(b - a + 1)); } };
}
extern "C" void ms_refine(uint8_t* img, const uint8_t* coarse, const uint8_t* mask, int w, int h, float scale, int th, uint32_t seed) {
    const size_t N = (size_t)w * h; if (w < 24 || h < 24) return;
    int x0 = w, y0 = h, x1 = -1, y1 = -1; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (mask[(size_t)y * w + x]) { x0 = std::min(x0, x); x1 = std::max(x1, x); y0 = std::min(y0, y); y1 = std::max(y1, y); }
    if (x1 < 0) return;
    // low = what a camera with the network's resolution would see; the network rebuilt that part, the rest is borrowed from the picture itself
    const int r = std::max(1, (int)lround(scale * .55f)); F I(N * 3), L(N * 3);
    for (size_t i = 0; i < N; i++) for (int c = 0; c < 3; c++) I[i * 3 + c] = L[i * 3 + c] = mask[i] ? coarse[i * 4 + c] : img[i * 4 + c];
    blur(L, w, h, 3, r, th);
    const int P = 3; // 7x7 patches
    // usable sources: patches that do not touch the hole (nor the blur that leaked out of it)
    std::vector<int> sat((size_t)(w + 1) * (h + 1), 0); for (int y = 0; y < h; y++) { int s = 0; for (int x = 0; x < w; x++) { s += mask[(size_t)y * w + x] ? 1 : 0; sat[(size_t)(y + 1) * (w + 1) + x + 1] = sat[(size_t)y * (w + 1) + x + 1] + s; } }
    auto holes = [&](int x, int y, int k) { int a = std::max(0, x - k), b = std::max(0, y - k), c = std::min(w, x + k + 1), d = std::min(h, y + k + 1); return sat[(size_t)d * (w + 1) + c] - sat[(size_t)b * (w + 1) + c] - sat[(size_t)d * (w + 1) + a] + sat[(size_t)b * (w + 1) + a]; };
    std::vector<uint8_t> ok(N, 0); std::vector<int> pool; const int clear = P + r;
    for (int y = P; y < h - P; y++) for (int x = P; x < w - P; x++) if (!holes(x, y, clear)) { ok[(size_t)y * w + x] = 1; if (((x ^ y) & 1) == 0) pool.push_back(y * w + x); }
    if (pool.size() < 64) { for (size_t i = 0; i < N; i++) if (mask[i]) { for (int c = 0; c < 3; c++) img[i * 4 + c] = coarse[i * 4 + c]; } return; }
    const int bx = std::max(P, x0), by = std::max(P, y0), ex = std::min(w - 1 - P, x1), ey = std::min(h - 1 - P, y1);
    std::vector<int> nn(N, -1); F best(N, 1e30f);
    const float diag = std::sqrt((float)w * w + (float)h * h);
    auto cost = [&](int p, int q, float stop) { const int px = p % w, py = p / w, qx = q % w, qy = q / w; float s = 0;
        const float dx = (float)(px - qx), dy = (float)(py - qy); s += 220.f * std::sqrt(dx * dx + dy * dy) / diag * 9;
        for (int j = -P; j <= P; j++) { const float* a = &L[((size_t)(py + j) * w + px - P) * 3]; const float* b = &L[((size_t)(qy + j) * w + qx - P) * 3]; float t = 0; for (int i = 0; i < (2 * P + 1) * 3; i++) { const float d = a[i] - b[i]; t += d * d; }
            const uint8_t* m = &mask[(size_t)(py + j) * w + px - P]; bool any = false; for (int i = 0; i <= 2 * P; i++) any |= !m[i];
            if (any) { const float* u = &I[((size_t)(py + j) * w + px - P) * 3]; const float* v = &I[((size_t)(qy + j) * w + qx - P) * 3]; for (int i = 0; i <= 2 * P; i++) if (!m[i]) for (int c = 0; c < 3; c++) { const float d = u[i * 3 + c] - v[i * 3 + c]; t += 1.5f * d * d; } }
            s += t; if (s >= stop) return s; }
        return s; };
    th = std::max(1, th);
    rows(ey - by + 1, th, [&](int a, int b, int id) { Rng g{seed * 2654435761u + 77u * (id + 1) + 1}; for (int y = by + a; y < by + b; y++) for (int x = bx; x <= ex; x++) { const int p = y * w + x; if (!mask[p]) continue; for (int k = 0; k < 3; k++) { const int q = pool[g.n() % pool.size()]; const float c = cost(p, q, best[p]); if (c < best[p]) { best[p] = c; nn[p] = q; } } } });
    for (int it = 0; it < 6; it++) { const int d = it & 1 ? -1 : 1; std::vector<int> prev = nn;
        rows(ey - by + 1, th, [&](int a, int b, int id) { Rng g{seed + 7919u * (it * 64 + id + 1)}; const int lo = by + a, hi = by + b - 1;
            for (int yy = 0; yy <= hi - lo; yy++) { const int y = d > 0 ? lo + yy : hi - yy; for (int xx = 0; xx <= ex - bx; xx++) { const int x = d > 0 ? bx + xx : ex - xx; const int p = y * w + x; if (!mask[p]) continue;
                auto test = [&](int qx, int qy) { if (qx < P || qy < P || qx >= w - P || qy >= h - P) return; const int q = qy * w + qx; if (!ok[q] || q == nn[p]) return; const float c = cost(p, q, best[p]); if (c < best[p]) { best[p] = c; nn[p] = q; } };
                auto from = [&](int nx, int ny) { if (nx < bx || nx > ex || ny < by || ny > ey) return; const int m = ny * w + nx; if (!mask[m]) return; const int q = (ny >= lo && ny <= hi) ? nn[m] : prev[m]; if (q >= 0) test(q % w + x - nx, q / w + y - ny); };
                from(x - d, y); from(x, y - d); from(x - 4 * d, y); from(x, y - 4 * d);
                if (nn[p] >= 0) for (int R = std::max(w, h) / 2; R >= 2; R = R * 2 / 5) test(nn[p] % w + g.in(-R, R), nn[p] / w + g.in(-R, R)); } } });
    }
    // neighbours that agree make real texture; a lone pixel follows its neighbourhood
    for (int k = 0; k < 2; k++) { std::vector<int> prev = nn; rows(ey - by + 1, th, [&](int a, int b, int) { for (int y = by + a; y < by + b; y++) for (int x = bx; x <= ex; x++) { const int p = y * w + x; if (!mask[p] || prev[p] < 0) continue; int bo = prev[p] - p, bn = 0; int off[9], cnt[9], n = 0;
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) { const int m = p + j * w + i; if (x + i < bx || x + i > ex || y + j < by || y + j > ey || !mask[m] || prev[m] < 0) continue; const int o = prev[m] - m; int z = 0; while (z < n && off[z] != o) z++; if (z == n) { off[n] = o; cnt[n++] = 0; } cnt[z]++; }
        for (int z = 0; z < n; z++) if (cnt[z] > bn) { const int q = p + off[z]; const int qx = q % w, qy = q / w; if (q >= 0 && q < (int)N && ok[q] && std::abs(qx - x) < w && qy >= P) { bn = cnt[z]; bo = off[z]; } }
        nn[p] = p + bo; } }); }
    rows(h, th, [&](int a, int b, int) { for (int y = a; y < b; y++) for (int x = 0; x < w; x++) { const size_t p = (size_t)y * w + x; if (!mask[p]) continue; const int q = nn[p];
        for (int c = 0; c < 3; c++) { float v = coarse[p * 4 + c]; if (q >= 0) v = L[p * 3 + c] + (I[(size_t)q * 3 + c] - L[(size_t)q * 3 + c]); img[p * 4 + c] = (uint8_t)std::clamp((int)lround(v), 0, 255); } } });
}
extern "C" void ms_membrane(uint8_t* img, const uint8_t* mask, int w, int h) {
    // coarse to fine push-pull, then a few relaxation sweeps
    struct Lv { int w, h; F p; F a; }; std::vector<Lv> l; Lv z{w, h, F((size_t)w * h * 3), F((size_t)w * h)};
    for (size_t i = 0; i < (size_t)w * h; i++) { z.a[i] = mask[i] ? 0.f : 1.f; for (int c = 0; c < 3; c++) z.p[i * 3 + c] = img[i * 4 + c] * z.a[i]; } l.push_back(std::move(z));
    while (l.back().w > 1 || l.back().h > 1) { Lv& s = l.back(); Lv d{std::max(1, (s.w + 1) / 2), std::max(1, (s.h + 1) / 2), F(), F()}; d.p.assign((size_t)d.w * d.h * 3, 0); d.a.assign((size_t)d.w * d.h, 0);
        for (int y = 0; y < s.h; y++) for (int x = 0; x < s.w; x++) { size_t i = (size_t)y * s.w + x, j = (size_t)(y / 2) * d.w + x / 2; d.a[j] += s.a[i]; for (int c = 0; c < 3; c++) d.p[j * 3 + c] += s.p[i * 3 + c]; }
        for (size_t j = 0; j < d.a.size(); j++) if (d.a[j] > 1) { for (int c = 0; c < 3; c++) d.p[j * 3 + c] /= d.a[j]; d.a[j] = 1; } l.push_back(std::move(d)); }
    for (int k = (int)l.size() - 2; k >= 0; k--) { Lv& s = l[k]; Lv& d = l[k + 1]; for (int y = 0; y < s.h; y++) for (int x = 0; x < s.w; x++) { size_t i = (size_t)y * s.w + x; if (s.a[i] >= 1) continue; float u = std::clamp((x + .5f) / 2 - .5f, 0.f, d.w - 1.f), v = std::clamp((y + .5f) / 2 - .5f, 0.f, d.h - 1.f); int X = (int)u, Y = (int)v, X1 = std::min(d.w - 1, X + 1), Y1 = std::min(d.h - 1, Y + 1); float fx = u - X, fy = v - Y;
            for (int c = 0; c < 3; c++) { auto g = [&](int a, int b) { size_t j = (size_t)b * d.w + a; return d.a[j] > 0 ? d.p[j * 3 + c] / d.a[j] : 0.f; }; float q = (g(X, Y) * (1 - fx) + g(X1, Y) * fx) * (1 - fy) + (g(X, Y1) * (1 - fx) + g(X1, Y1) * fx) * fy; s.p[i * 3 + c] += (1 - s.a[i]) * q; } s.a[i] = 1; } }
    F& p = l[0].p; for (int it = 0; it < 24; it++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { size_t i = (size_t)y * w + x; if (!mask[i]) continue; for (int c = 0; c < 3; c++) { float s = 0; int n = 0; if (x) { s += p[(i - 1) * 3 + c]; n++; } if (x < w - 1) { s += p[(i + 1) * 3 + c]; n++; } if (y) { s += p[(i - w) * 3 + c]; n++; } if (y < h - 1) { s += p[(i + w) * 3 + c]; n++; } p[i * 3 + c] = s / n; } }
    for (size_t i = 0; i < (size_t)w * h; i++) if (mask[i]) for (int c = 0; c < 3; c++) img[i * 4 + c] = (uint8_t)std::clamp((int)lround(p[i * 3 + c]), 0, 255);
}
void ms_rim(uint8_t* img, const uint8_t* before, const uint8_t* mask, int w, int h, int r) {
    if (r < 1) return; F a((size_t)w * h); for (size_t i = 0; i < a.size(); i++) a[i] = mask[i] ? 1.f : 0.f; blur(a, w, h, 1, r, 1);
    for (size_t i = 0; i < a.size(); i++) if (mask[i]) { const float k = std::clamp((a[i] - .5f) * 2.2f + .15f, 0.f, 1.f); if (k < 1) for (int c = 0; c < 3; c++) img[i * 4 + c] = (uint8_t)lround(before[i * 4 + c] + (img[i * 4 + c] - before[i * 4 + c]) * k); } }
