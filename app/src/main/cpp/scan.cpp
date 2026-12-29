#include "scan.h"
#include "g4tables.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
using std::max; using std::min; using std::vector;
typedef vector<float> F;
static inline int clampi(int v, int a, int b) { return v < a ? a : v > b ? b : v; }
// فحص NaN واللانهاية بالبتات: -ffast-math يشيل std::isfinite
static inline bool finiteBits(double v) { uint64_t b; memcpy(&b, &v, 8); return ((b >> 52) & 0x7ff) != 0x7ff; }
static inline bool finiteBits(float v) { uint32_t b; memcpy(&b, &v, 4); return ((b >> 23) & 0xff) != 0xff; }

// ---------- أدوات ----------
static void resizeArea(const uint8_t* s, int w, int h, int st, int W, int H, F out[3]) {
    for (int c = 0; c < 3; c++) out[c].assign(W * H, 0);
    for (int y = 0; y < H; y++) {
        int y0 = (int64_t)y * h / H, y1 = max(y0 + 1, (int)((int64_t)(y + 1) * h / H));
        int sy = max(1, (y1 - y0) / 6);
        for (int x = 0; x < W; x++) {
            int x0 = (int64_t)x * w / W, x1 = max(x0 + 1, (int)((int64_t)(x + 1) * w / W));
            int sx = max(1, (x1 - x0) / 6);
            int r = 0, g = 0, b = 0, n = 0;
            for (int yy = y0; yy < y1; yy += sy) { const uint8_t* p = s + (size_t)yy * st + x0 * 4;
                for (int xx = x0; xx < x1; xx += sx, p += 4 * sx) { r += p[0]; g += p[1]; b += p[2]; n++; } }
            out[0][y * W + x] = (float)r / n; out[1][y * W + x] = (float)g / n; out[2][y * W + x] = (float)b / n;
        }
    }
}
static void morph1(const F& a, F& b, int W, int H, int r, bool mx, bool horiz) {
    b.resize(a.size());
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
        float v = a[y * W + x];
        for (int k = -r; k <= r; k++) {
            int i = horiz ? y * W + clampi(x + k, 0, W - 1) : clampi(y + k, 0, H - 1) * W + x;
            v = mx ? max(v, a[i]) : min(v, a[i]);
        }
        b[y * W + x] = v;
    }
}
static void closing(F& a, int W, int H, int r) {
    F t; morph1(a, t, W, H, r, true, true); morph1(t, a, W, H, r, true, false);
    morph1(a, t, W, H, r, false, true); morph1(t, a, W, H, r, false, false);
}
static void blur5(F& a, int W, int H) {
    static const float k[5] = {.0625f, .25f, .375f, .25f, .0625f};
    F t(a.size());
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { float s = 0; for (int i = -2; i <= 2; i++) s += k[i + 2] * a[y * W + clampi(x + i, 0, W - 1)]; t[y * W + x] = s; }
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { float s = 0; for (int i = -2; i <= 2; i++) s += k[i + 2] * t[clampi(y + i, 0, H - 1) * W + x]; a[y * W + x] = s; }
}

// ---------- كشف الحواف ----------
struct Line { float nx, ny, d, w; bool border; }; // nx*x+ny*y=d
static bool cross(const Line& a, const Line& b, P2& p) {
    float D = a.nx * b.ny - a.ny * b.nx; if (fabsf(D) < .05f) return false;
    p.x = (a.d * b.ny - b.d * a.ny) / D; p.y = (a.nx * b.d - b.nx * a.d) / D; return true;
}
static float at(const F& a, int W, int H, float x, float y) {
    x = min(max(x, 0.f), W - 1.001f); y = min(max(y, 0.f), H - 1.001f);
    int i = (int)x, j = (int)y; float u = x - i, v = y - j; const float* p = &a[j * W + i];
    return (p[0] * (1 - u) + p[1] * u) * (1 - v) + (p[W] * (1 - u) + p[W + 1] * u) * v;
}
static Quad order(Quad q) {
    float A = 0; for (int i = 0; i < 4; i++) { P2 a = q.p[i], b = q.p[(i + 1) % 4]; A += a.x * b.y - b.x * a.y; }
    if (A < 0) std::swap(q.p[1], q.p[3]);
    int best = 0; float bs = -1e9; // أعلى ضلع = الأكثر اتجاها لليمين
    for (int i = 0; i < 4; i++) { P2 a = q.p[i], b = q.p[(i + 1) % 4]; float dx = b.x - a.x, dy = b.y - a.y; float s = dx / (hypotf(dx, dy) + 1e-3f); if (s > bs + .02f) { bs = s; best = i; } }
    Quad r; for (int i = 0; i < 4; i++) r.p[i] = q.p[(best + i) % 4]; return r;
}

float sc_detect(const uint8_t* img, int w, int h, int stride, Quad& out, bool refine) {
    const int L = 300; float sc = (float)L / max(w, h);
    int W = max(32, (int)lroundf(w * sc)), H = max(32, (int)lroundf(h * sc));
    F ch[3]; resizeArea(img, w, h, stride, W, H, ch);
    F raw[3] = {ch[0], ch[1], ch[2]};
    for (auto& c : ch) { closing(c, W, H, 4); blur5(c, W, H); }
    // ميل موحّد لكل القنوات
    F mag(W * H, 0), gx(W * H, 0), gy(W * H, 0);
    for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) { int i = y * W + x;
        for (auto& c : ch) {
            float a = (c[i + 1] - c[i - 1]) * 2 + c[i - W + 1] - c[i - W - 1] + c[i + W + 1] - c[i + W - 1];
            float b = (c[i + W] - c[i - W]) * 2 + c[i + W - 1] - c[i - W - 1] + c[i + W + 1] - c[i - W + 1];
            float m = hypotf(a, b) / 4; if (m > mag[i]) { mag[i] = m; gx[i] = a; gy[i] = b; }
        } }
    const int TB = 180; int R = (int)ceilf(hypotf(W, H)); int RB = 2 * R + 1;
    F acc(TB * RB, 0); struct Tr { float c[180], s[180]; Tr() { for (int t = 0; t < 180; t++) { c[t] = cosf(t * M_PI / 180); s[t] = sinf(t * M_PI / 180); } } }; static const Tr tr; const float *cs = tr.c, *sn = tr.s;
    struct E { int x, y; float w; int t; }; vector<E> es;
    for (int y = 2; y < H - 2; y++) for (int x = 2; x < W - 2; x++) { int i = y * W + x; float m = mag[i]; if (m < 2.2f) continue;
        int dx = fabsf(gx[i]) > .4142f * fabsf(gy[i]) ? (gx[i] > 0 ? 1 : -1) : 0, dy = fabsf(gy[i]) > .4142f * fabsf(gx[i]) ? (gy[i] > 0 ? 1 : -1) : 0;
        if (m < mag[i + dx + dy * W] || m <= mag[i - dx - dy * W]) continue;
        float an = atan2f(gy[i], gx[i]); if (an < 0) an += M_PI; int t = (int)lroundf(an * TB / M_PI) % TB;
        float wt = sqrtf(min(m, 25.f)); es.push_back({x, y, wt, t});
        for (int k = -4; k <= 4; k++) { int tt = t + k; if (tt < 0) tt += TB; if (tt >= TB) tt -= TB;
            int r = (int)lroundf(x * cs[tt] + y * sn[tt]) + R; acc[tt * RB + r] += wt * (1 - fabsf(k) * .12f); }
    }
    { F t(acc.size()); for (int i = 0; i < TB; i++) for (int r = 1; r < RB - 1; r++) t[i * RB + r] = acc[i * RB + r] + .6f * (acc[i * RB + r - 1] + acc[i * RB + r + 1]); acc.swap(t); }
    vector<Line> ls;
    for (int n = 0; n < 26; n++) {
        int bi = (int)(std::max_element(acc.begin(), acc.end()) - acc.begin()); float bv = acc[bi]; if (bv < 45) break;
        int t = bi / RB, r = bi % RB - R;
        // ضبط الخط بالمربعات الصغرى
        double sx = 0, sy = 0, sxx = 0, sxy = 0, syy = 0, sw = 0;
        for (auto& e : es) { int dt = abs(e.t - t); dt = min(dt, TB - dt); if (dt > 8) continue; if (fabsf(e.x * cs[t] + e.y * sn[t] - r) > 2.2f) continue;
            sx += e.w * e.x; sy += e.w * e.y; sxx += e.w * e.x * e.x; sxy += e.w * e.x * e.y; syy += e.w * e.y * e.y; sw += e.w; }
        Line l{cs[t], sn[t], (float)r, bv, false};
        if (sw > 0) { double mx = sx / sw, my = sy / sw, a = sxx / sw - mx * mx, b = sxy / sw - mx * my, c = syy / sw - my * my;
            double th = .5 * atan2(2 * b, a - c); double nx = -sin(th), ny = cos(th); if (nx * l.nx + ny * l.ny < 0) { nx = -nx; ny = -ny; }
            if (nx * l.nx + ny * l.ny > .985) { l.nx = nx; l.ny = ny; l.d = nx * mx + ny * my; } }
        ls.push_back(l);
        for (int k = -7; k <= 7; k++) { int tt = t + k, rr0 = r; if (tt < 0) { tt += TB; rr0 = -r; } if (tt >= TB) { tt -= TB; rr0 = -r; }
            for (int q = -5; q <= 5; q++) { int rr = rr0 + q + R; if (rr >= 0 && rr < RB) acc[tt * RB + rr] = 0; } }
    }
    ls.push_back({1, 0, 1, 0, true}); ls.push_back({1, 0, W - 2.f, 0, true}); ls.push_back({0, 1, 1, 0, true}); ls.push_back({0, 1, H - 2.f, 0, true});
    int n = ls.size();
    struct Pr { int a, b; float dx, dy; }; vector<Pr> ps;
    for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
        float dt = fabsf(ls[i].nx * ls[j].nx + ls[i].ny * ls[j].ny); if (dt < .80f) continue;
        float s = ls[i].nx * ls[j].nx + ls[i].ny * ls[j].ny > 0 ? 1 : -1;
        // المسافة عند وسط الصورة
        float di = ls[i].d - ls[i].nx * W / 2 - ls[i].ny * H / 2, dj = s * (ls[j].d - ls[j].nx * W / 2 - ls[j].ny * H / 2);
        if (fabsf(di - dj) < 40) continue;
        ps.push_back({i, j, ls[i].nx + s * ls[j].nx, ls[i].ny + s * ls[j].ny});
    }
    auto sideEv = [&](P2 a, P2 b, P2 c, float& sup, float& bri, float& ext) {
        float dx = b.x - a.x, dy = b.y - a.y, len = hypotf(dx, dy); dx /= len; dy /= len;
        float nx = -dy, ny = dx; if ((c.x - a.x) * nx + (c.y - a.y) * ny < 0) { nx = -nx; ny = -ny; }
        int N = clampi((int)(len / 5), 12, 40), hit = 0; bri = 0;
        auto probe = [&](float x, float y, float& lum) {
            float best = 0; lum = 0; for (auto& cc : ch) { float d = at(cc, W, H, x + nx * 3.5f, y + ny * 3.5f) - at(cc, W, H, x - nx * 3.5f, y - ny * 3.5f); lum += d / 3; if (fabsf(d) > fabsf(best)) best = d; }
            return best; };
        float ls2[41]; int k = 0;
        for (int i = 0; i < N; i++) { float t = .04f + .92f * i / (N - 1), lum; float d = probe(a.x + dx * len * t, a.y + dy * len * t, lum); ls2[k++] = d; bri += lum; }
        int pos = 0, neg = 0; for (int i = 0; i < k; i++) { if (ls2[i] > 5) pos++; if (ls2[i] < -5) neg++; }
        hit = max(pos, neg); sup = (float)hit / N; bri /= N;
        int eh = 0, en = 0; for (int s = 0; s < 2; s++) for (int i = 1; i <= 4; i++) { float o = (4 + len * .04f * i); float x = s ? b.x + dx * o : a.x - dx * o, y = s ? b.y + dy * o : a.y - dy * o;
            if (x < 3 || y < 3 || x > W - 4 || y > H - 4) continue; float lum, d = probe(x, y, lum); en++; if (pos >= neg ? d > 5 : d < -5) eh++; }
        ext = en ? (float)eh / en : 0;
    };
    float frameLum = 0; for (int i = 0; i < W * H; i++) frameLum += (raw[0][i] + raw[1][i] + raw[2][i]) / 3; frameLum /= W * H;
    float best = 0; Quad bq{};
    for (size_t i = 0; i < ps.size(); i++) for (size_t j = i + 1; j < ps.size(); j++) {
        const Pr &A = ps[i], &B = ps[j]; if (A.a == B.a || A.a == B.b || A.b == B.a || A.b == B.b) continue;
        float c = (A.dx * B.dx + A.dy * B.dy) / (hypotf(A.dx, A.dy) * hypotf(B.dx, B.dy)); if (fabsf(c) > .5f) continue;
        int nb = ls[A.a].border + ls[A.b].border + ls[B.a].border + ls[B.b].border; if (nb > 2) continue;
        Quad q; if (!cross(ls[A.a], ls[B.a], q.p[0]) || !cross(ls[A.a], ls[B.b], q.p[1]) || !cross(ls[A.b], ls[B.b], q.p[2]) || !cross(ls[A.b], ls[B.a], q.p[3])) continue;
        bool ok = true; for (auto& p : q.p) if (p.x < -W * .04f || p.y < -H * .04f || p.x > W * 1.04f || p.y > H * 1.04f) ok = false; if (!ok) continue;
        float ar = 0, sgn = 0; float len[4];
        for (int k = 0; k < 4 && ok; k++) { P2 a = q.p[k], b = q.p[(k + 1) % 4], d = q.p[(k + 2) % 4]; ar += a.x * b.y - b.x * a.y; len[k] = hypotf(b.x - a.x, b.y - a.y);
            float cr = (b.x - a.x) * (d.y - b.y) - (b.y - a.y) * (d.x - b.x); if (k && cr * sgn <= 0) ok = false; sgn = cr;
            float co = ((a.x - b.x) * (d.x - b.x) + (a.y - b.y) * (d.y - b.y)) / (hypotf(a.x - b.x, a.y - b.y) * hypotf(d.x - b.x, d.y - b.y) + 1e-3f); if (fabsf(co) > .68f) ok = false; }
        if (!ok) continue; ar = fabsf(ar) / 2 / (W * H); if (ar < .07f) continue;
        if (min(len[0], len[2]) < .42f * max(len[0], len[2]) || min(len[1], len[3]) < .42f * max(len[1], len[3])) continue;
        P2 ce{(q.p[0].x + q.p[1].x + q.p[2].x + q.p[3].x) / 4, (q.p[0].y + q.p[1].y + q.p[2].y + q.p[3].y) / 4};
        const Line* sl[4] = {&ls[A.a], &ls[B.b], &ls[A.b], &ls[B.a]};
        float sum = 0, mn = 1, br = 0, ex = 0; bool bad = false;
        for (int k = 0; k < 4; k++) { float s, b, e; if (sl[k]->border) { s = .45f; b = 0; e = 0; } else sideEv(q.p[k], q.p[(k + 1) % 4], ce, s, b, e);
            if (s < .35f) { bad = true; break; } sum += s / 4; mn = min(mn, s); br += min(max(b, -25.f), 25.f) / 100; ex += e / 4; }
        if (bad) continue;
        // الورقة ما تكونش أغمق من اللي حولها (شاشة، كتاب، مفاتيح، بلاط غامق)، ولا شريط رفيع (لوح خشب بين فاصلين)
        { // متوسط الإضاءة داخل الشكل مقارنة بالصورة كلها
            float in = 0; int ni = 0;
            for (int u = 1; u < 8; u++) for (int v = 1; v < 8; v++) { float s1 = u / 8.f, t1 = v / 8.f;
                P2 top{q.p[0].x + (q.p[1].x - q.p[0].x) * s1, q.p[0].y + (q.p[1].y - q.p[0].y) * s1}, bot{q.p[3].x + (q.p[2].x - q.p[3].x) * s1, q.p[3].y + (q.p[2].y - q.p[3].y) * s1};
                float x = top.x + (bot.x - top.x) * t1, y = top.y + (bot.y - top.y) * t1; in += (at(raw[0], W, H, x, y) + at(raw[1], W, H, x, y) + at(raw[2], W, H, x, y)) / 3; ni++; }
            if (in / ni < .75f * frameLum) continue; }
        { float a2 = (len[0] + len[2]) / 2, b2 = (len[1] + len[3]) / 2; if (min(a2, b2) < .25f * max(a2, b2)) continue; }
        float sc2 = (sum * .6f + mn * .4f) * (.62f + .38f * sqrtf(min(ar, .8f) / .8f)) + .16f * br - .16f * ex;
        if (sc2 > best) { best = sc2; bq = q; }
    }
    if (best < .55f) return 0;
    for (auto& p : bq.p) { p.x = (p.x + .5f) / W * w; p.y = (p.y + .5f) / H * h; }
    if (refine) {
        // ضبط دقيق على نسخة أكبر
        float s2 = min(1.f, 1200.f / max(w, h)); int W2 = (int)(w * s2), H2 = (int)(h * s2); F c2[3]; resizeArea(img, w, h, stride, W2, H2, c2); for (auto& c : c2) { closing(c, W2, H2, 3); blur5(c, W2, H2); }
        Line nl[4]; float cx = 0, cy = 0; for (auto& p : bq.p) { cx += p.x * s2 / 4; cy += p.y * s2 / 4; }
        for (int k = 0; k < 4; k++) { P2 a = bq.p[k], b = bq.p[(k + 1) % 4]; a.x *= s2; a.y *= s2; b.x *= s2; b.y *= s2; float dx = b.x - a.x, dy = b.y - a.y, len = hypotf(dx, dy); dx /= len; dy /= len; float nx = -dy, ny = dx;
            if ((cx - a.x) * nx + (cy - a.y) * ny < 0) { nx = -nx; ny = -ny; }
            vector<P2> pts; int N = 90; 
            for (int i = 0; i < N; i++) { float t = .03f + .94f * i / (N - 1), px = a.x + dx * len * t, py = a.y + dy * len * t; float bm = 0, bo = 0;
                for (float o = -11; o <= 11; o += .5f) { float x = px + nx * o, y = py + ny * o; if (x < 3 || y < 3 || x > W2 - 4 || y > H2 - 4) continue; float m = 0; for (auto& c : c2) m = max(m, fabsf(at(c, W2, H2, x + nx * 1.5f, y + ny * 1.5f) - at(c, W2, H2, x - nx * 1.5f, y - ny * 1.5f))); m *= 1 - fabsf(o) * .025f; if (m > bm) { bm = m; bo = o; } }
                if (bm > 3) pts.push_back({len * t, bo}); }
            float m = 0, q = 0; bool fit = false; int bc = 0;
            for (size_t i = 0; i < pts.size(); i += 2) for (size_t j = i + 8; j < pts.size(); j += 3) { float mm = (pts[j].y - pts[i].y) / (pts[j].x - pts[i].x), qq = pts[i].y - mm * pts[i].x; int c = 0; for (auto& p : pts) if (fabsf(p.y - mm * p.x - qq) < 1.2f) c++; if (c > bc) { bc = c; m = mm; q = qq; } }
            if (bc > N * .3f) { double sx = 0, sy = 0, sxx = 0, sxy = 0; int c = 0; for (auto& p : pts) if (fabsf(p.y - m * p.x - q) < 1.6f) { sx += p.x; sy += p.y; sxx += p.x * p.x; sxy += p.x * p.y; c++; } double D = c * sxx - sx * sx; if (fabs(D) > 1) { m = (c * sxy - sx * sy) / D; q = (sy - m * sx) / c; } fit = true; }
            P2 A{a.x, a.y}, B{b.x, b.y}; if (fit) { A = {a.x + nx * q, a.y + ny * q}; float o = m * len + q; B = {b.x + nx * o, b.y + ny * o}; }
            float ex = B.x - A.x, ey = B.y - A.y, el = hypotf(ex, ey); nl[k] = {-ey / el, ex / el, (-ey * A.x + ex * A.y) / el, 0, false}; }
        Quad r; bool ok = true; for (int k = 0; k < 4; k++) if (!cross(nl[(k + 3) % 4], nl[k], r.p[k])) ok = false;
        if (ok) for (int k = 0; k < 4; k++) { P2 p{r.p[k].x / s2, r.p[k].y / s2}; if (hypotf(p.x - bq.p[k].x, p.y - bq.p[k].y) < .05f * max(w, h)) bq.p[k] = p; }
    }
    for (auto& p : bq.p) { if (p.x < w * .009f) p.x = 0; if (p.y < h * .009f) p.y = 0; if (p.x > w * .991f) p.x = w; if (p.y > h * .991f) p.y = h; p.x = min(max(p.x, 0.f), w - 1.f); p.y = min(max(p.y, 0.f), h - 1.f); }
    out = order(bq); return best;
}

// ---------- التسوية ----------
void sc_outsize(const Quad& q, int w, int h, int maxLong, bool up, int& ow, int& oh) {
    // نسبة الأضلاع الحقيقية من هندسة الكاميرا (بعد بؤري تقريبي لكاميرات الهواتف)
    double f = .75 * max(w, h), u = w / 2., v = h / 2.; double M[4][3]; int id[4] = {0, 1, 3, 2};
    for (int i = 0; i < 4; i++) { M[i][0] = (q.p[id[i]].x - u) / f; M[i][1] = (q.p[id[i]].y - v) / f; M[i][2] = 1; }
    auto X = [](const double* a, const double* b, double* c) { c[0] = a[1] * b[2] - a[2] * b[1]; c[1] = a[2] * b[0] - a[0] * b[2]; c[2] = a[0] * b[1] - a[1] * b[0]; };
    auto D = [](const double* a, const double* b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; };
    double a[3], b[3], c[3]; X(M[0], M[3], a); X(M[1], M[3], b); X(M[2], M[3], c);
    double k2 = D(a, M[2]) / D(b, M[2]), k3 = D(a, M[1]) / D(c, M[1]); double n2[3], n3[3];
    for (int i = 0; i < 3; i++) { n2[i] = k2 * M[1][i] - M[0][i]; n3[i] = k3 * M[2][i] - M[0][i]; }
    double r = sqrt(D(n2, n2) / D(n3, n3));
    auto L = [&](int i, int j) { return hypot(q.p[i].x - q.p[j].x, q.p[i].y - q.p[j].y); };
    double ww = max(L(0, 1), L(3, 2)), hh = max(L(0, 3), L(1, 2)); double r0 = ww / hh;
    if (!(r > 0) || r > 1.8 * r0 || r < r0 / 1.8) r = r0;
    double lr = r < 1 ? 1 / r : r; if (lr > 1.33 && lr < 1.50) lr = 1.41421; else if (lr > 1.53 && lr < 1.65) lr = 1.5858; r = r < 1 ? 1 / lr : lr;
    double H = max(hh, ww / r); double lng = max(H, H * r); double s = up ? maxLong / lng : min(1., maxLong / lng);
    oh = max(16, (int)lround(H * s)); ow = max(16, (int)lround(H * r * s));
}
static void homography(const Quad& q, int W, int H, double* m) {
    // من المستطيل الموحّد للرباعي
    double x0 = q.p[0].x, y0 = q.p[0].y, x1 = q.p[1].x, y1 = q.p[1].y, x2 = q.p[2].x, y2 = q.p[2].y, x3 = q.p[3].x, y3 = q.p[3].y;
    double dx1 = x1 - x2, dx2 = x3 - x2, sx = x0 - x1 + x2 - x3, dy1 = y1 - y2, dy2 = y3 - y2, sy = y0 - y1 + y2 - y3, dn = dx1 * dy2 - dx2 * dy1;
    double g = (sx * dy2 - dx2 * sy) / dn, h = (dx1 * sy - sx * dy1) / dn;
    double t[9] = {x1 - x0 + g * x1, x3 - x0 + h * x3, x0, y1 - y0 + g * y1, y3 - y0 + h * y3, y0, g, h, 1};
    for (int i = 0; i < 3; i++) { m[i * 3] = t[i * 3] / W; m[i * 3 + 1] = t[i * 3 + 1] / H; m[i * 3 + 2] = t[i * 3 + 2]; }
}
bool sc_warp(const uint8_t* s, int w, int h, int st, const Quad& q0, uint8_t* out, int W, int H, int ost, bool cubic) {
    Quad q = q0; float cx = 0, cy = 0; for (auto& p : q.p) { cx += p.x / 4; cy += p.y / 4; } for (auto& p : q.p) { p.x += (cx - p.x) * .006f; p.y += (cy - p.y) * .006f; }
    double m[9]; homography(q, W, H, m);
    float area = 0; for (int i = 0; i < 4; i++) { P2 a = q.p[i], b = q.p[(i + 1) % 4]; area += a.x * b.y - b.x * a.y; }
    // زوايا متلمّة في نقطة وحدة أو على خط: ما فيش ورقة نسوّوها (كانت تطيّح التطبيق)
    bool fin = true; for (double v : m) if (!finiteBits(v)) fin = false;
    if (!fin || fabsf(area) / 2 < 64 * 64) { for (int y = 0; y < H; y++) memset(out + (size_t)y * ost, 255, (size_t)W * 4); return false; }
    float ratio = sqrtf(fabsf(area) / 2 / ((float)W * H)); int ss = ratio > 1.9f ? 3 : ratio > 1.25f ? 2 : 1;
    if (cubic && ss == 1) { // «ممسوح ضوئيا»: تكبير وتسوية بمرشّح مكعّب (Catmull-Rom) يحافظ على حدّة الحروف الصغيرة بدل التنعيم الخطّي
        auto wt = [](float t, float* k) { float t2 = t * t, t3 = t2 * t; k[0] = -.5f * t3 + t2 - .5f * t; k[1] = 1.5f * t3 - 2.5f * t2 + 1; k[2] = -1.5f * t3 + 2 * t2 + .5f * t; k[3] = .5f * t3 - .5f * t2; };
        for (int y = 0; y < H; y++) { uint8_t* o = out + (size_t)y * ost;
            for (int x = 0; x < W; x++, o += 4) { double X = x + .5, Y = y + .5; double d = 1 / (m[6] * X + m[7] * Y + m[8]);
                float u = (float)((m[0] * X + m[1] * Y + m[2]) * d) - .5f, v = (float)((m[3] * X + m[4] * Y + m[5]) * d) - .5f; if (!finiteBits(u) || !finiteBits(v)) { u = 0; v = 0; } u = min(max(u, 0.f), w - 1.01f); v = min(max(v, 0.f), h - 1.01f);
                int iu = (int)u, iv = (int)v; float ku[4], kv[4]; wt(u - iu, ku); wt(v - iv, kv); float acc[3] = {0, 0, 0};
                for (int j = 0; j < 4; j++) { const uint8_t* row = s + (size_t)clampi(iv - 1 + j, 0, h - 1) * st; float a[3] = {0, 0, 0};
                    for (int i = 0; i < 4; i++) { const uint8_t* p = row + clampi(iu - 1 + i, 0, w - 1) * 4; a[0] += p[0] * ku[i]; a[1] += p[1] * ku[i]; a[2] += p[2] * ku[i]; }
                    acc[0] += a[0] * kv[j]; acc[1] += a[1] * kv[j]; acc[2] += a[2] * kv[j]; }
                o[0] = (uint8_t)clampi((int)(acc[0] + .5f), 0, 255); o[1] = (uint8_t)clampi((int)(acc[1] + .5f), 0, 255); o[2] = (uint8_t)clampi((int)(acc[2] + .5f), 0, 255); o[3] = 255; } }
        return true;
    }
    for (int y = 0; y < H; y++) { uint8_t* o = out + (size_t)y * ost;
        for (int x = 0; x < W; x++, o += 4) { float r = 0, g = 0, b = 0;
            for (int j = 0; j < ss; j++) for (int i = 0; i < ss; i++) { double X = x + (i + .5) / ss, Y = y + (j + .5) / ss; double d = 1 / (m[6] * X + m[7] * Y + m[8]);
                float u = (float)((m[0] * X + m[1] * Y + m[2]) * d) - .5f, v = (float)((m[3] * X + m[4] * Y + m[5]) * d) - .5f; if (!finiteBits(u) || !finiteBits(v)) { u = 0; v = 0; } u = min(max(u, 0.f), w - 1.01f); v = min(max(v, 0.f), h - 1.01f);
                int iu = (int)u, iv = (int)v; float fu = u - iu, fv = v - iv; const uint8_t *p = s + (size_t)iv * st + iu * 4, *p2 = p + st; float a0 = (1 - fu) * (1 - fv), a1 = fu * (1 - fv), a2 = (1 - fu) * fv, a3 = fu * fv;
                r += p[0] * a0 + p[4] * a1 + p2[0] * a2 + p2[4] * a3; g += p[1] * a0 + p[5] * a1 + p2[1] * a2 + p2[5] * a3; b += p[2] * a0 + p[6] * a1 + p2[2] * a2 + p2[6] * a3; }
            float k = 1.f / (ss * ss); o[0] = (uint8_t)(r * k + .5f); o[1] = (uint8_t)(g * k + .5f); o[2] = (uint8_t)(b * k + .5f); o[3] = 255; } }
    return true;
}

// ---------- التنقية ----------
static void background(const uint8_t* im, int w, int h, int st, F bg[3], int& gw, int& gh) {
    int s = max(8, max(w, h) / 115); gw = (w + s - 1) / s; gh = (h + s - 1) / s; int n = gw * gh; F lum(n); vector<uint8_t> ok(n, 1); for (int c = 0; c < 3; c++) bg[c].assign(n, 0);
    for (int gy = 0; gy < gh; gy++) for (int gx = 0; gx < gw; gx++) { int hist[256] = {0}, cnt = 0; int x0 = gx * s, y0 = gy * s, x1 = min(w, x0 + s), y1 = min(h, y0 + s); int step = max(1, s / 16);
        for (int y = y0; y < y1; y += step) { const uint8_t* p = im + (size_t)y * st + x0 * 4; for (int x = x0; x < x1; x += step, p += 4 * step) { hist[(p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8]++; cnt++; } }
        int t = 255, a = 0; while (t > 0 && a < cnt * .28f) a += hist[t--]; double sr = 0, sg = 0, sb = 0; int k = 0;
        for (int y = y0; y < y1; y += step) { const uint8_t* p = im + (size_t)y * st + x0 * 4; for (int x = x0; x < x1; x += step, p += 4 * step) if (((p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8) >= t) { sr += p[0]; sg += p[1]; sb += p[2]; k++; } }
        int i = gy * gw + gx; k = max(k, 1); bg[0][i] = sr / k; bg[1][i] = sg / k; bg[2][i] = sb / k; lum[i] = (bg[0][i] * 77 + bg[1][i] * 150 + bg[2][i] * 29) / 256; }
    // لون الورق المرجعي من أفتح النصف
    F sl = lum; std::nth_element(sl.begin(), sl.begin() + n * 6 / 10, sl.end()); float P = sl[n * 6 / 10]; F rr, bb; for (int i = 0; i < n; i++) if (lum[i] >= P) { rr.push_back(bg[0][i] / (bg[1][i] + 1)); bb.push_back(bg[2][i] / (bg[1][i] + 1)); }
    std::nth_element(rr.begin(), rr.begin() + rr.size() / 2, rr.end()); std::nth_element(bb.begin(), bb.begin() + bb.size() / 2, bb.end()); float r0 = rr[rr.size() / 2], b0 = bb[bb.size() / 2];
    for (int i = 0; i < n; i++) { float dr = bg[0][i] / (bg[1][i] + 1) - r0, db = bg[2][i] / (bg[1][i] + 1) - b0; if (lum[i] < .2f * P || fabsf(dr) > .17f || fabsf(db) > .2f) ok[i] = 0; }
    // خلية أغمق بكثير من كل جيرانها القريبين = حبر أو صورة لا ورق
    { F d = lum; closing(d, gw, gh, 5); for (int i = 0; i < n; i++) if (lum[i] < .8f * d[i]) ok[i] = 0; }
    int good = 0; for (auto o : ok) good += o; if (good < n / 12) { for (int i = 0; i < n; i++) { ok[i] = lum[i] >= P; } }
    for (int c = 0; c < 3; c++) { // ملء الفراغات من الجيران ثم تنعيم
        F v = bg[c]; vector<uint8_t> o = ok; bool left = true; for (int it = 0; it < gw + gh && left; it++) { left = false; F nv = v; vector<uint8_t> no = o;
            for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) { int i = y * gw + x; if (o[i]) continue; float a = 0; int k = 0; for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) { int X = x + dx, Y = y + dy; if (X < 0 || Y < 0 || X >= gw || Y >= gh || !o[Y * gw + X]) continue; a += v[Y * gw + X]; k++; } if (k) { nv[i] = a / k; no[i] = 1; } else left = true; } v.swap(nv); o.swap(no); }
        for (int it = 0; it < 60; it++) for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) { int i = y * gw + x; if (ok[i]) continue; v[i] = (v[y * gw + max(x - 1, 0)] + v[y * gw + min(x + 1, gw - 1)] + v[max(y - 1, 0) * gw + x] + v[min(y + 1, gh - 1) * gw + x]) / 4; }
        blur5(v, gw, gh); bg[c].swap(v); }
    // الخانات والأشرطة الرمادية المطبوعة مش إضاءة: الإغلاق (أوسع من الشريط) يرجّع لون الورق فوقها،
    // فتقعد رمادية زي الأصل. نطبّقوه بس لما الفرق خفيف (رمادي مطبوع فاتح: 78% لـ97% من الورق)،
    // أما الظل الغامق فيقعد في الخلفية وينشال زي قبل، وما نعبّوش زوايا الظل بلون الورق.
    { F cl[3]; for (int c = 0; c < 3; c++) { cl[c] = bg[c]; closing(cl[c], gw, gh, 5); }
      F W(n, 0);
      for (int i = 0; i < n; i++) { float l0 = (bg[0][i] * 77 + bg[1][i] * 150 + bg[2][i] * 29) / 256, l1 = (cl[0][i] * 77 + cl[1][i] * 150 + cl[2][i] * 29) / 256;
          float r = l1 / max(l0, 1.f); W[i] = r < 1.01f ? 0 : r < 1.03f ? (r - 1.01f) / .02f : r < 1.24f ? 1 : r < 1.32f ? (1.32f - r) / .08f : 0; }
      // المطبوع مستطيلات على استقامة الورقة (أشرطة وخانات)؛ الظل وأطرافه مايلة ولا متعرّجة:
      // ناخذوا بس القطع اللي تملا 60% من المستطيل اللي يحيط بيها على الأقل
      { vector<int> lab(n, -1), q; q.reserve(n);
        for (int s0 = 0; s0 < n; s0++) { if (W[s0] <= 0 || lab[s0] >= 0) continue; q.clear(); q.push_back(s0); lab[s0] = s0; int x0 = gw, y0 = gh, x1 = -1, y1 = -1;
            for (size_t k = 0; k < q.size(); k++) { int i = q[k], x = i % gw, y = i / gw; x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y);
                const int nb[4] = {x > 0 ? i - 1 : -1, x < gw - 1 ? i + 1 : -1, y > 0 ? i - gw : -1, y < gh - 1 ? i + gw : -1};
                for (int j : nb) if (j >= 0 && W[j] > 0 && lab[j] < 0) { lab[j] = s0; q.push_back(j); } }
            long box = (long)(x1 - x0 + 1) * (y1 - y0 + 1); bool rect = q.size() >= 3 && q.size() * 10 >= box * 6;
            if (!rect) for (int i : q) W[i] = 0; } }
      for (int i = 0; i < n; i++) if (W[i] > 0) for (int c = 0; c < 3; c++) bg[c][i] += (cl[c][i] - bg[c][i]) * W[i];
      for (int c = 0; c < 3; c++) blur5(bg[c], gw, gh); }
}
static void cleanBorder(uint8_t* im, int w, int h, int st, int thr) {
    // بقايا الطاولة الملتصقة بحافة الورقة
    int m = min(max(4, (int)(max(w, h) * .012f)), min(w, h) / 2); if (m < 1) return; // صورة رفيعة جدا: ما فيش حافة، وكانت تكتب برا الذاكرة
    auto dark = [&](int x, int y) { uint8_t* p = im + (size_t)y * st + x * 4; return min(p[0], min(p[1], p[2])) < thr; }; auto wipe = [&](int x, int y) { uint8_t* p = im + (size_t)y * st + x * 4; p[0] = p[1] = p[2] = 255; };
    for (int side = 0; side < 4; side++) { int len = side < 2 ? w : h; vector<int> dep(len, 0);
        auto XY = [&](int i, int d, int& x, int& y) { if (side == 0) { x = i; y = d; } else if (side == 1) { x = i; y = h - 1 - d; } else if (side == 2) { x = d; y = i; } else { x = w - 1 - d; y = i; } };
        for (int i = 0; i < len; i++) { int d = 0, gap = 0, last = -1, x, y; while (d < m) { XY(i, d, x, y); if (dark(x, y)) { last = d; gap = 0; } else if (++gap > 3) break; d++; } dep[i] = last + 1 >= m ? -1 : last + 1; }
        for (int i = 0; i < len; i++) { int d = dep[i]; if (d < 0) { // أعمق من الهامش: نمسحه فقط إن كانت الحافة كلها داكنة حوله
                int c = 0, k = 0; for (int j = max(0, i - m * 2); j < min(len, i + m * 2); j += 2) { k++; if (dep[j] != 0) c++; } d = c > k * 8 / 10 ? m : 0; }
            for (int j = 0; j < min(d + 2, m) && d; j++) { int x, y; XY(i, j, x, y); wipe(x, y); } } }
}
/** «ممسوح ضوئيا»: كأن الورقة دخلت ماسحة ضوئية. إضاءة متساوية بلا ما نغيّر لون الورقة ولا الصورة ولا الحبر:
 *  نقدّروا الإضاءة (السطوع بس) على شبكة خشنة، ونقسموا عليها السطوع، ونفس النسبة للألوان الثلاثة (اللون يقعد زي ما هو).
 *  المناطق المطبوعة الكبيرة (صورة شخصية، خانة ملوّنة) تتعرف من حوافها الحادة وشكلها المستطيل، وما تتحسبش ظل. */
static void enhanceScan(uint8_t* im, int w, int h, int st) {
    int c = max(16, max(w, h) / 40), gw = (w + c - 1) / c, gh = (h + c - 1) / c, n = gw * gh; F Lb(n);
    for (int gy = 0; gy < gh; gy++) for (int gx = 0; gx < gw; gx++) { int hist[256] = {0}, k = 0;
        for (int y = gy * c; y < min(h, (gy + 1) * c); y += 2) { const uint8_t* p = im + (size_t)y * st + (size_t)gx * c * 4; for (int x = gx * c; x < min(w, (gx + 1) * c); x += 2, p += 8) { hist[max(p[0], max(p[1], p[2]))]++; k++; } }
        int t = k / 10, a = 0, v = 255; while (v > 0 && a + hist[v] <= t) a += hist[v--]; Lb[gy * gw + gx] = max(8, v); } // 90% من أقوى قناة: الورقة الملوّنة (صفراء، وردية) تقعد بلونها وما تتبيّضش
    F Cl = Lb; closing(Cl, gw, gh, 6); F Wc(n, 0);
    { F W(n, 0); vector<uint8_t> on(n, 0); vector<int> lab(n, -1), q;
      for (int i = 0; i < n; i++) on[i] = Cl[i] / Lb[i] > 1.10f; // أغمق من الورقة حواليه بأكثر من 10%
      for (int s0 = 0; s0 < n; s0++) { if (!on[s0] || lab[s0] >= 0) continue; q.clear(); q.push_back(s0); lab[s0] = s0; int x0 = gw, y0 = gh, x1 = -1, y1 = -1; int edges = 0, steep = 0;
          for (size_t h0 = 0; h0 < q.size(); h0++) { int i = q[h0], x = i % gw, y = i / gw; x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y);
              const int nb[4] = {x > 0 ? i - 1 : -1, x < gw - 1 ? i + 1 : -1, y > 0 ? i - gw : -1, y < gh - 1 ? i + gw : -1};
              for (int k = 0; k < 4; k++) { int j = nb[k]; if (j < 0) continue; if (on[j]) { if (lab[j] < 0) { lab[j] = s0; q.push_back(j); } } else { edges++;
                  // الخلية اللي على الحافة نصها ورق ونصها طباعة: نقارنوا كمان بالخلية اللي بعدها
                  int x2 = x + (k == 0 ? -2 : k == 1 ? 2 : 0), y2 = y + (k == 2 ? -2 : k == 3 ? 2 : 0); float o = Lb[j]; if (x2 >= 0 && x2 < gw && y2 >= 0 && y2 < gh) o = max(o, Lb[y2 * gw + x2]);
                  if ((o - Lb[i]) / max(o, 1.f) > .08f) steep++; } } }
          long box = (long)(x1 - x0 + 1) * (y1 - y0 + 1);
          // طباعة (صورة شخصية، خانة ملوّنة): شكلها مستطيل ولا حافتها حادة، ومش أكبر من ربع الصفحة. الظل ناعم وعريض
          // حافتها حادة من أغلب الجهات (صورة، خانة مطبوعة). الظل ولا لون الورقة اللي يتبدّل جنب شريط فاتح: حافته ناعمة من أغلب الجهات
          // ونزيد: ما تلمسش طرف الورقة (الظل يجي من برا، الصورة الشخصية داخل الورقة)
          bool inside = x0 > 0 && y0 > 0 && x1 < gw - 1 && y1 < gh - 1;
          bool content = inside && q.size() * 4 <= (size_t)n && q.size() * 3 >= (size_t)box && steep * 2 >= edges;
          if (content) for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) W[y * gw + x] = 1; } // داخل الصورة كله (الوجه الفاتح زادة)
      Wc.swap(W); }
    blur5(Wc, gw, gh); blur5(Cl, gw, gh);
    // الإضاءة الدقيقة: نفس خلفية «ملوّن» (تتبع ظل اليد وحافة ظل التلفون الحادة)، لكن نقسموا كل الألوان على أقوى قناة فيها، فلون الورقة يقعد
    F bg[3]; int bw, bh; background(im, w, h, st, bg, bw, bh); int s = max(8, max(w, h) / 115);
    F E((size_t)bw * bh, 0); bool edgy = false;
    { F G((size_t)bw * bh); for (int i = 0; i < bw * bh; i++) G[i] = (bg[0][i] * 77 + bg[1][i] * 150 + bg[2][i] * 29) / 256;
      for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) { int i = y * bw + x; float c0 = max(G[i], 12.f);
          float gx = fabsf(G[y * bw + min(x + 1, bw - 1)] - G[y * bw + max(x - 1, 0)]), gy = fabsf(G[min(y + 1, bh - 1) * bw + x] - G[max(y - 1, 0) * bw + x]);
          if ((gx + gy) / c0 > .14f) { E[i] = 1; edgy = true; } }
      if (edgy) { F t = E; for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) { float m = 0; for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) m = max(m, t[clampi(y + dy, 0, bh - 1) * bw + clampi(x + dx, 0, bw - 1)]); E[y * bw + x] = m; } blur5(E, bw, bh); } }
    int fw = (w + 1) / 2, fh = (h + 1) / 2; F fine;
    if (edgy) { fine.assign((size_t)fw * fh, 0);
        for (int y = 0; y < fh; y++) for (int x = 0; x < fw; x++) { int x0 = min(2 * x, w - 1), x1 = min(2 * x + 1, w - 1), y0 = min(2 * y, h - 1), y1 = min(2 * y + 1, h - 1);
            const uint8_t *a = im + (size_t)y0 * st, *b = im + (size_t)y1 * st; float m = 0; for (int c = 0; c < 3; c++) m = max(m, (a[x0 * 4 + c] + a[x1 * 4 + c] + b[x0 * 4 + c] + b[x1 * 4 + c]) / 4.f); fine[(size_t)y * fw + x] = m; }
        closing(fine, fw, fh, max(4, max(w, h) / 300)); blur5(fine, fw, fh); }
    F srt = Cl; std::sort(srt.begin(), srt.end()); float ref = srt[(size_t)(n * .97f)]; const float T = 240, Top = 248;
    // السطوع بعد الإضاءة، ونقطة السواد من الصفحة كلها (مش محلية)
    vector<uint8_t> L((size_t)w * h); int hist[256] = {0};
    for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; float fy = min(max((y + .5f) / c - .5f, 0.f), gh - 1.f); int j = min((int)fy, max(0, gh - 2)), j1 = min(j + 1, gh - 1); float v = fy - j;
        for (int x = 0; x < w; x++, p += 4) { float fx = min(max((x + .5f) / c - .5f, 0.f), gw - 1.f); int i = min((int)fx, max(0, gw - 2)), i1 = min(i + 1, gw - 1); float u = fx - i;
            auto lerp = [&](const F& A) { return (A[j * gw + i] * (1 - u) + A[j * gw + i1] * u) * (1 - v) + (A[j1 * gw + i] * (1 - u) + A[j1 * gw + i1] * u) * v; };
            float wc = lerp(Wc), B;
            { float by = min(max((y + .5f) / s - .5f, 0.f), bh - 1.f), bx = min(max((x + .5f) / s - .5f, 0.f), bw - 1.f); int bj = min((int)by, max(0, bh - 2)), bj1 = min(bj + 1, bh - 1), bi = min((int)bx, max(0, bw - 2)), bi1 = min(bi + 1, bw - 1); float bu = bx - bi, bv = by - bj;
              auto at2 = [&](const F& A) { return (A[bj * bw + bi] * (1 - bu) + A[bj * bw + bi1] * bu) * (1 - bv) + (A[bj1 * bw + bi] * (1 - bu) + A[bj1 * bw + bi1] * bu) * bv; };
              B = max(at2(bg[0]), max(at2(bg[1]), at2(bg[2])));
              if (edgy) { float e = at2(E); if (e > .01f) { float f = fine[(size_t)min(y / 2, fh - 1) * fw + min(x / 2, fw - 1)]; if (f > B * .5f && f < B * 1.8f) B += (f - B) * e; } } }
            if (wc > .01f) B += (lerp(Cl) - B) * min(1.f, wc); // داخل الصورة الشخصية والخانات الملوّنة: إضاءة الورق اللي حواليها، مش لونها هي
            float g = Top / max(B, ref * .25f);
            float r = p[0] * g, gg = p[1] * g, b = p[2] * g, mx = max(r, max(gg, b));
            if (mx > 244) { float k = (244 + (mx - 244) * 11 / (11 + (mx - 244))) / mx; r *= k; gg *= k; b *= k; } // ركبة ناعمة: الأبيض ما يحترقش واللون ما يتبدلش
            p[0] = (uint8_t)(r + .5f); p[1] = (uint8_t)(gg + .5f); p[2] = (uint8_t)(b + .5f); int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8; L[(size_t)y * w + x] = l; hist[l]++;
        } }
    int lo = 0; { long a = 0, t = (long)w * h / 500; while (lo < 120 && a + hist[lo] <= t) a += hist[lo++]; } // 0.2% الأغمق = حبر
    uint8_t lut[512]; for (int i = 0; i < 512; i++) { float v = (i - 128 - lo) / (float)(T - lo); v = v < 0 ? v * .3f : v; float o = 6 + v * (T - 6); lut[i] = (uint8_t)clampi((int)(o + .5f), 0, 255); }
    // حدّة: قناع حدّة دقيق (نص بكسل) وثاني أعرض شوية، يشتغلوا بس على الحواف الحقيقية (مش حبيبات الكاميرا)
    for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; const uint8_t *a = &L[(size_t)max(y - 1, 0) * w], *b = &L[(size_t)y * w], *cc = &L[(size_t)min(y + 1, h - 1) * w], *a2 = &L[(size_t)max(y - 2, 0) * w], *c2 = &L[(size_t)min(y + 2, h - 1) * w];
        for (int x = 0; x < w; x++, p += 4) { int l = max(x - 1, 0), r = min(x + 1, w - 1), l2 = max(x - 2, 0), r2 = min(x + 2, w - 1);
            int b1 = (a[l] + a[r] + cc[l] + cc[r] + 2 * (a[x] + cc[x] + b[l] + b[r]) + 4 * b[x]) >> 4;
            int b2 = (a2[x] + c2[x] + b[l2] + b[r2] + a[l] + a[r] + cc[l] + cc[r] + 2 * (a[x] + cc[x] + b[l] + b[r]) + 4 * b[x] + 10) / 20;
            int d1 = b[x] - b1, d2 = b[x] - b2; d1 = abs(d1) < 3 ? 0 : d1; d2 = abs(d2) < 4 ? 0 : d2; int d = d1 + d2 * 2 / 5;
            int y0 = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8;
            for (int k = 0; k < 3; k++) { int ch = p[k] - y0; int o = lut[clampi(y0 + d + 128, 0, 511)] + ch * 11 / 10; p[k] = (uint8_t)clampi(o, 0, 255); } } } // الألوان أحيى شوية (الكاميرا تبهّتها)
}
void sc_enhance(uint8_t* im, int w, int h, int st, int mode) {
    if (mode == RAW) return; if (mode == SCAN) { enhanceScan(im, w, h, st); return; } F bg[3]; int gw, gh; background(im, w, h, st, bg, gw, gh); int s = max(8, max(w, h) / 115);
    // حافة ظل حادة (ظل التلفون أو اليد): الخلفية الخشنة تنعّمها فيطلع خط على الورقة.
    // نلقوا الخلايا اللي الخلفية فيها تتغيّر بقوة، وفيها بس نستعملوا خلفية دقيقة تحافظ على حافة الظل (إغلاق مورفولوجي بنصف الدقة).
    F E((size_t)gw * gh, 0); bool edgy = false;
    { F G((size_t)gw * gh); for (int i = 0; i < gw * gh; i++) G[i] = (bg[0][i] * 77 + bg[1][i] * 150 + bg[2][i] * 29) / 256;
      for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) { int i = y * gw + x; float c = max(G[i], 12.f);
          float gx = fabsf(G[y * gw + min(x + 1, gw - 1)] - G[y * gw + max(x - 1, 0)]), gy = fabsf(G[min(y + 1, gh - 1) * gw + x] - G[max(y - 1, 0) * gw + x]);
          if ((gx + gy) / c > .14f) { E[i] = 1; edgy = true; } }
      if (edgy) { F t = E; for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) { float m = 0; for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) m = max(m, t[clampi(y + dy, 0, gh - 1) * gw + clampi(x + dx, 0, gw - 1)]); E[y * gw + x] = m; } blur5(E, gw, gh); } }
    int fw = (w + 1) / 2, fh = (h + 1) / 2; F fine[3];
    if (edgy) { for (int c = 0; c < 3; c++) fine[c].assign((size_t)fw * fh, 0);
        for (int y = 0; y < fh; y++) for (int x = 0; x < fw; x++) { int x0 = min(2 * x, w - 1), x1 = min(2 * x + 1, w - 1), y0 = min(2 * y, h - 1), y1 = min(2 * y + 1, h - 1);
            const uint8_t *a = im + (size_t)y0 * st, *b = im + (size_t)y1 * st; for (int c = 0; c < 3; c++) fine[c][(size_t)y * fw + x] = (a[x0 * 4 + c] + a[x1 * 4 + c] + b[x0 * 4 + c] + b[x1 * 4 + c]) / 4.f; }
        int rf = max(4, max(w, h) / 300); for (auto& f : fine) { closing(f, fw, fh, rf); blur5(f, fw, fh); } }
    vector<uint8_t> L((size_t)w * h); // إضاءة موحّدة
    vector<float> row[3]; for (auto& r : row) r.resize(w);
    uint8_t lut[512]; for (int i = 0; i < 512; i++) { float v = i / 255.f; float b = mode == COLOR ? .05f : .06f, wh = .975f; v = (v - b) / (wh - b); v = v < 0 ? 0 : v > 1 ? 1 : v; v = powf(v, mode == COLOR ? 1.2f : 1.15f); // الحبر والأختام بنفس غمقتهم في الأصل (الورق بس يتبيّض)
 lut[i] = (uint8_t)lroundf(v * 255); }
    for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; float fy = (y + .5f) / s - .5f; fy = min(max(fy, 0.f), gh - 1.f); int j = min((int)fy, max(0, gh - 2)), j1 = min(j + 1, gh - 1); float v = fy - j;
        for (int x = 0; x < w; x++, p += 4) { float fx = (x + .5f) / s - .5f; fx = min(max(fx, 0.f), gw - 1.f); int i = min((int)fx, max(0, gw - 2)), i1 = min(i + 1, gw - 1); float u = fx - i;
            float e = edgy ? (E[j * gw + i] * (1 - u) + E[j * gw + i1] * u) * (1 - v) + (E[j1 * gw + i] * (1 - u) + E[j1 * gw + i1] * u) * v : 0; size_t fi = (size_t)min(y / 2, fh - 1) * fw + min(x / 2, fw - 1);
            for (int c = 0; c < 3; c++) { const F& B = bg[c]; float g = (B[j * gw + i] * (1 - u) + B[j * gw + i1] * u) * (1 - v) + (B[j1 * gw + i] * (1 - u) + B[j1 * gw + i1] * u) * v;
                if (e > .01f) { float f = fine[c][fi]; if (f > g * .5f && f < g * 1.8f) g += (f - g) * e; }
                p[c] = (uint8_t)min(255.f, p[c] * 250.f / max(g, 12.f)); }
            L[(size_t)y * w + x] = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8; } }
    if (mode != BW) { // حدّة ثم منحنى
        // متوسط الإضاءة في مربع 11×11 حوالين كل بكسل: يفرّق بين الورق (فاتح بالمتوسط) والشريط الرمادي (متوسطه ثابت أغمق)
        vector<uint8_t> M((size_t)w * h); { const int R = 5; vector<uint32_t> I((size_t)(w + 1) * (h + 1), 0);
            for (int y = 0; y < h; y++) { uint32_t rs = 0; for (int x = 0; x < w; x++) { rs += L[(size_t)y * w + x]; I[(size_t)(y + 1) * (w + 1) + x + 1] = I[(size_t)y * (w + 1) + x + 1] + rs; } }
            for (int y = 0; y < h; y++) { int y0 = max(0, y - R), y1 = min(h, y + R + 1); for (int x = 0; x < w; x++) { int x0 = max(0, x - R), x1 = min(w, x + R + 1);
                uint32_t S = I[(size_t)y1 * (w + 1) + x1] - I[(size_t)y0 * (w + 1) + x1] - I[(size_t)y1 * (w + 1) + x0] + I[(size_t)y0 * (w + 1) + x0]; M[(size_t)y * w + x] = (uint8_t)(S / ((y1 - y0) * (x1 - x0))); } } }
        for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; const uint8_t *a = &L[(size_t)max(y - 1, 0) * w], *b = &L[(size_t)y * w], *c = &L[(size_t)min(y + 1, h - 1) * w];
            for (int x = 0; x < w; x++, p += 4) { int l = max(x - 1, 0), r = min(x + 1, w - 1); int bl = (a[l] + a[r] + c[l] + c[r] + 2 * (a[x] + c[x] + b[l] + b[r]) + 4 * b[x]) >> 4; int d = b[x] - bl; d = abs(d) < 6 ? 0 : d * 9 / 10; // حدّة للكتابة بس، مش لحبيبات الورق
                if (mode == GRAY) { int v = lut[clampi(b[x] + d, 0, 511)]; p[0] = p[1] = p[2] = v; } else for (int k = 0; k < 3; k++) p[k] = lut[clampi(p[k] + d, 0, 511)];
                // الورق يطلع أبيض صافي: لو المنطقة حوالين البكسل فوق 92% من الورق (حبيبات الكاميرا، ظل خفيف) تمشي للأبيض.
                // الشريط الرمادي المطبوع متوسطه تحت 92% (بعد توحيد الإضاءة) فيقعد زي ما هو، والكتابة متوسطها أغمق بكثير
                int mv = M[(size_t)y * w + x]; if (mv > 236) { float t = min(1.f, (mv - 236) / 8.f); t = t * t * (3 - 2 * t); for (int k = 0; k < 3; k++) p[k] = (uint8_t)(p[k] + (255 - p[k]) * t); }
                if (mode == COLOR) { int mx = max(p[0], max(p[1], p[2])), mn = min(p[0], min(p[1], p[2])); if (mx - mn < 18) { int g = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8; float k = max(0.f, (mx - mn - 8) / 10.f); for (int q = 0; q < 3; q++) p[q] = (uint8_t)(g + (p[q] - g) * k); } } } }
        cleanBorder(im, w, h, st, 200); return;
    }
    // أبيض وأسود: عتبة محلية بنافذة متحركة (ذاكرة سطرية)
    int r = max(8, max(w, h) / 110); vector<int> cs(w, 0); vector<int64_t> cq(w, 0); vector<uint8_t> o((size_t)w * h);
    auto add = [&](int y, int sg) { const uint8_t* q = &L[(size_t)y * w]; for (int x = 0; x < w; x++) { cs[x] += sg * q[x]; cq[x] += sg * (int)q[x] * q[x]; } };
    for (int y = 0; y < min(r, h); y++) add(y, 1);
    for (int y = 0; y < h; y++) { if (y + r < h) add(y + r, 1); if (y - r - 1 >= 0) add(y - r - 1, -1); int ny = min(h - 1, y + r) - max(0, y - r) + 1; int64_t S = 0, Q = 0; for (int x = 0; x < min(r, w); x++) { S += cs[x]; Q += cq[x]; }
        for (int x = 0; x < w; x++) { if (x + r < w) { S += cs[x + r]; Q += cq[x + r]; } if (x - r - 1 >= 0) { S -= cs[x - r - 1]; Q -= cq[x - r - 1]; } int nn = ny * (min(w - 1, x + r) - max(0, x - r) + 1); float m = (float)S / nn, sd = sqrtf(max(0.f, (float)Q / nn - m * m));
            float T = m * (1 + .30f * (sd / 110 - 1)); T = min(max(T, 95.f), 215.f); o[(size_t)y * w + x] = L[(size_t)y * w + x] < T ? 0 : 255; } }
    for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; for (int x = 0; x < w; x++, p += 4) { size_t i = (size_t)y * w + x; int v = o[i]; if (x && y && x < w - 1 && y < h - 1) { int k = 0; for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) if (dx || dy) k += o[i + dy * w + dx] == 0; if (!v && k <= 1) v = 255; else if (v && k >= 7) v = 0; } p[0] = p[1] = p[2] = v; } }
    cleanBorder(im, w, h, st, 128);
}
int sc_textdir(const uint8_t* im, int w, int h, int st) {
    float sc = 700.f / max(w, h); int W = w * sc, H = h * sc; F c[3]; resizeArea(im, w, h, st, W, H, c); F bin(W * H); for (int i = 0; i < W * H; i++) bin[i] = max(0.f, 255 - c[1][i]);
    double e[2] = {0, 0}; int B = 8; // تباين الأسقاط داخل شرائح
    for (int d = 0; d < 2; d++) { int n = d ? W : H, m = d ? H : W; for (int b = 0; b < B; b++) { double prev = -1; for (int i = n / 20; i < n - n / 20; i++) { double s = 0; for (int j = m * b / B; j < m * (b + 1) / B; j++) s += d ? bin[j * W + i] : bin[i * W + j]; s /= m / B; if (prev >= 0) e[d] += (s - prev) * (s - prev); prev = s; } } e[d] /= n; }
    return e[1] > e[0] * 1.15;
}

// ---------- ضغط G4 ----------
struct Bits { vector<uint8_t> b; uint32_t a = 0; int n = 0; void put(int code, int len) { for (int i = len - 1; i >= 0; i--) { a = a << 1 | (code >> i & 1); if (++n == 8) { b.push_back(a); a = 0; n = 0; } } } void flush() { while (n) put(0, 1); } };
static void run(Bits& o, int len, int col) { while (len >= 2560) { o.put(0x1F, 12); len -= 2560; } if (len >= 64) { const G4& g = len >= 1792 ? G4X[(len - 1792) / 64] : (col ? G4BM : G4WM)[len / 64 - 1]; o.put(g.c, g.n); len %= 64; } const G4& g = (col ? G4BT : G4WT)[len]; o.put(g.c, g.n); }
bool sc_g4(const uint8_t* im, int w, int h, int st, const char* path, int bpp) {
    Bits o; vector<int> ref, cur; // مواضع تغيّر اللون
    for (int y = 0; y < h; y++) { const uint8_t* p = im + (size_t)y * st; cur.clear(); int c = 0; for (int x = 0; x < w; x++) { int v = bpp == 4 ? p[x * 4] < 128 : p[x] != 0; if (v != c) { cur.push_back(x); c = v; } }
        int a0 = -1, col = 0; size_t ci = 0, ri = 0;
        while (a0 < w) { int a1 = ci < cur.size() ? cur[ci] : w; while (ri > 0 && (ri >= ref.size() || ref[ri - 1] > a0)) ri--; 
            size_t k = ri; while (k < ref.size() && (ref[k] <= a0 || (int)(k & 1) != col)) k++; int b1 = k < ref.size() ? ref[k] : w, b2 = k + 1 < ref.size() ? ref[k + 1] : w; ri = k;
            if (b2 < a1) { o.put(1, 4); a0 = b2; continue; }
            int d = a1 - b1; if (d >= -3 && d <= 3) { static const int vc[7] = {2, 2, 2, 1, 3, 3, 3}, vl[7] = {7, 6, 3, 1, 3, 6, 7}; o.put(vc[d + 3], vl[d + 3]); a0 = a1; col ^= 1; ci++; }
            else { int a2 = ci + 1 < cur.size() ? cur[ci + 1] : w; o.put(1, 3); run(o, a1 - max(a0, 0), col); run(o, a2 - a1, col ^ 1); a0 = a2; ci += 2; }
            if (a0 >= w) break; }
        ref = cur; }
    o.put(1, 12); o.put(1, 12); o.flush(); FILE* f = fopen(path, "wb"); if (!f) return false; bool ok = fwrite(o.b.data(), 1, o.b.size(), f) == o.b.size(); return fclose(f) == 0 && ok;
}

// ---------- PDF ----------
static void u16hex(FILE* f, const std::u16string& t) { fputs("<FEFF", f); for (auto c : t) fprintf(f, "%04X", (unsigned)c); fputs(">", f); }
// أبعاد صورة JPG من رأسها (SOF)
static bool jpgSize(const std::string& path, int& w, int& h) {
    FILE* g = fopen(path.c_str(), "rb"); if (!g) return false; unsigned char b[65536]; size_t n = fread(b, 1, sizeof b, g); fclose(g);
    for (size_t i = 2; i + 9 < n;) { if (b[i] != 0xFF) { i++; continue; } int m = b[i + 1]; if (m == 0xFF) { i++; continue; }
        if (m >= 0xC0 && m <= 0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) { h = b[i + 5] << 8 | b[i + 6]; w = b[i + 7] << 8 | b[i + 8]; return w > 0 && h > 0; }
        if (m == 0xD8 || (m >= 0xD0 && m <= 0xD7) || m == 0x01) { i += 2; continue; } i += 2 + (b[i + 2] << 8 | b[i + 3]); }
    return false;
}
static bool copyIn(FILE* f, const std::string& path) { FILE* g = fopen(path.c_str(), "rb"); if (!g) return false; char buf[16384]; size_t r; bool ok = true; while ((r = fread(buf, 1, sizeof buf, g)) > 0) if (fwrite(buf, 1, r, f) != r) ok = false; fclose(g); return ok; }
static long fsize(const std::string& path) { FILE* g = fopen(path.c_str(), "rb"); if (!g) return -1; fseek(g, 0, SEEK_END); long n = ftell(g); fclose(g); return n; }

// كل صورة على ورقة A4 بروحها: طولية ولا عرضية حسب الصورة، في الوسط، والباقي أبيض. الصورة نفسها ما تتلمسش (نفس البكسلات).
// ورقة ممسوحة شكلها قريب من A4 تملأ الصفحة (هوامشها فيها أصلا). أي شي ثاني (صورة ملونة، فاتورة) ياخذ هامش 12 ملم،
// وما يتكبرش فوق 130 نقطة في البوصة: هذا عرض شاشة الهاتف نفسها، فالصورة الصغيرة ما تطلعش مغبشة.
Sheet sc_sheet(int w, int h, int sheet) {
    const double A = 595.28, B = 841.89; bool wide = w > h; Sheet s{wide ? B : A, wide ? A : B, 0, 0, 0, 0};
    double m = 12 * 72 / 25.4, r = max(w, h) / (double)max(1, min(w, h)); bool full = sheet == 1 && fabs(r / 1.41421 - 1) < .08; if (full) m = 0;
    double k = min((s.W - 2 * m) / w, (s.H - 2 * m) / h); if (!full) k = min(k, 72 / 130.0);
    s.w = w * k; s.h = h * k; if (full && s.W - s.w < 3) s.w = s.W; if (full && s.H - s.h < 3) s.h = s.H; // فرق ملّيمتر: بلا خيط أبيض في الحافة
    s.x = (s.W - s.w) / 2; s.y = (s.H - s.h) / 2; return s;
}

// كل صفحة 4 كائنات: الصفحة، محتواها، صورتها، وصورة الخلفية لو الصفحة «طبقتين» (M):
// الكتابة السودة قناع أبيض وأسود بدقة عالية (G4)، والباقي (أختام، توقيع، ألوان) صورة JPG تحتها
bool sc_pdf(const vector<Page>& pg, const char* out, const std::u16string& title, const vector<Mark>& marks) {
    const size_t S = 4;
    FILE* f = fopen(out, "wb"); if (!f) return false; vector<long> off(3 + pg.size() * S + 1, 0); bool ok = true;
    size_t R = 4 + pg.size() * S; // فهرس الملف (Outlines) بعد الصفحات: جذر وبعده عنصر لكل مستند
    vector<Mark> mk; for (auto& m : marks) if (m.page >= 0 && (size_t)m.page < pg.size()) mk.push_back(m);
    fputs("%PDF-1.5\n%\xE2\xE3\xCF\xD3\n", f); off[1] = ftell(f);
    if (mk.empty()) fputs("1 0 obj\n<</Type/Catalog/Pages 2 0 R/ViewerPreferences<</DisplayDocTitle true>>>>\nendobj\n", f);
    else fprintf(f, "1 0 obj\n<</Type/Catalog/Pages 2 0 R/Outlines %zu 0 R/PageMode/UseOutlines/ViewerPreferences<</DisplayDocTitle true>>>>\nendobj\n", R);
    off[2] = ftell(f); fputs("2 0 obj\n<</Type/Pages/Kids[", f); for (size_t i = 0; i < pg.size(); i++) fprintf(f, "%zu 0 R ", 4 + i * S); fprintf(f, "]/Count %zu>>\nendobj\n", pg.size());
    off[3] = ftell(f); fputs("3 0 obj\n<</Producer(Nasikh)/Title<FEFF", f); for (auto c : title) fprintf(f, "%04X", (unsigned)c); fputs(">>>\nendobj\n", f); off.resize(4 + pg.size() * S, 0);
    for (size_t i = 0; i < pg.size() && ok; i++) { const Page& p = pg[i]; int o = 4 + i * S; double L = 841.89, W = p.w >= p.h ? L : L * p.w / p.h, H = p.w >= p.h ? L * p.h / p.w : L;
        if (p.w < p.h ? fabs(p.h / (double)p.w - 1.4142) < .005 : fabs(p.w / (double)p.h - 1.4142) < .005) { W = p.w < p.h ? 595.28 : 841.89; H = p.w < p.h ? 841.89 : 595.28; }
        if (p.mmw > 0 && p.mmh > 0) { double a = max(p.mmw, p.mmh) * 72 / 25.4, b = min(p.mmw, p.mmh) * 72 / 25.4; W = p.w >= p.h ? a : b; H = p.w >= p.h ? b : a; } // مقاس الوثيقة الحقيقي
        Sheet at{W, H, 0, 0, W, H}; if (p.sheet && !(p.mmw > 0 && p.mmh > 0)) { at = sc_sheet(p.w, p.h, p.sheet); W = at.W; H = at.H; }
        bool M = p.kind == 'M'; std::string mpath = M ? p.path + ".m.g4" : p.path, bpath = p.path + ".bg.jpg"; int bw = 0, bh = 0;
        if (M && !jpgSize(bpath, bw, bh)) { ok = false; break; }
        off[o] = ftell(f);
        if (M) fprintf(f, "%d 0 obj\n<</Type/Page/Parent 2 0 R/MediaBox[0 0 %.2f %.2f]/Resources<</XObject<</B %d 0 R/I %d 0 R>>>>/Contents %d 0 R>>\nendobj\n", o, W, H, o + 3, o + 2, o + 1);
        else fprintf(f, "%d 0 obj\n<</Type/Page/Parent 2 0 R/MediaBox[0 0 %.2f %.2f]/Resources<</XObject<</I %d 0 R>>>>/Contents %d 0 R>>\nendobj\n", o, W, H, o + 2, o + 1);
        char cs[220]; int n = M ? snprintf(cs, sizeof cs, "q %.2f 0 0 %.2f %.2f %.2f cm /B Do Q q 0 g %.2f 0 0 %.2f %.2f %.2f cm /I Do Q", at.w, at.h, at.x, at.y, at.w, at.h, at.x, at.y) : snprintf(cs, sizeof cs, "q %.2f 0 0 %.2f %.2f %.2f cm /I Do Q", at.w, at.h, at.x, at.y);
        off[o + 1] = ftell(f); fprintf(f, "%d 0 obj\n<</Length %d>>stream\n%s\nendstream\nendobj\n", o + 1, n, cs);
        long len = fsize(mpath); if (len < 0) { ok = false; break; } off[o + 2] = ftell(f);
        if (M) fprintf(f, "%d 0 obj\n<</Type/XObject/Subtype/Image/Width %d/Height %d/ImageMask true/BitsPerComponent 1/Filter/CCITTFaxDecode/DecodeParms<</K -1/Columns %d/Rows %d>>/Length %ld>>stream\n", o + 2, p.w, p.h, p.w, p.h, len);
        else if (p.kind == 'G') fprintf(f, "%d 0 obj\n<</Type/XObject/Subtype/Image/Width %d/Height %d/ColorSpace/DeviceGray/BitsPerComponent 1/Filter/CCITTFaxDecode/DecodeParms<</K -1/Columns %d/Rows %d>>/Length %ld>>stream\n", o + 2, p.w, p.h, p.w, p.h, len);
        else fprintf(f, "%d 0 obj\n<</Type/XObject/Subtype/Image/Width %d/Height %d/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length %ld>>stream\n", o + 2, p.w, p.h, len);
        if (!copyIn(f, mpath)) ok = false; fputs("\nendstream\nendobj\n", f);
        off[o + 3] = ftell(f);
        if (M) { long bl = fsize(bpath); fprintf(f, "%d 0 obj\n<</Type/XObject/Subtype/Image/Width %d/Height %d/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length %ld>>stream\n", o + 3, bw, bh, bl); if (!copyIn(f, bpath)) ok = false; fputs("\nendstream\nendobj\n", f); }
        else fprintf(f, "%d 0 obj\nnull\nendobj\n", o + 3); }
    if (ok && !mk.empty()) {
        off.resize(R + 1 + mk.size(), 0); off[R] = ftell(f);
        fprintf(f, "%zu 0 obj\n<</Type/Outlines/First %zu 0 R/Last %zu 0 R/Count %zu>>\nendobj\n", R, R + 1, R + mk.size(), mk.size());
        for (size_t i = 0; i < mk.size(); i++) { size_t o = R + 1 + i; off[o] = ftell(f);
            fprintf(f, "%zu 0 obj\n<</Title", o); u16hex(f, mk[i].title); fprintf(f, "/Parent %zu 0 R/Dest[%zu 0 R/Fit]", R, 4 + mk[i].page * S);
            if (i > 0) fprintf(f, "/Prev %zu 0 R", o - 1); if (i + 1 < mk.size()) fprintf(f, "/Next %zu 0 R", o + 1); fputs(">>\nendobj\n", f); }
    }
    long x = ftell(f); fprintf(f, "xref\n0 %zu\n0000000000 65535 f \n", off.size()); for (size_t i = 1; i < off.size(); i++) fprintf(f, "%010ld 00000 n \n", off[i]);
    fprintf(f, "trailer\n<</Size %zu/Root 1 0 R/Info 3 0 R>>\nstartxref\n%ld\n%%%%EOF\n", off.size(), x); if (ferror(f)) ok = false; return fclose(f) == 0 && ok;
}

// ---------- شدّ الحواف: يقصّ أي شي مش من الورقة (طاولة، أرضية، ظل) ملتصق بحافة الصفحة ----------
// يرجع لكل ضلع عمق القص عند بدايته ونهايته بالبكسل: أعلى (x=0,x=W)، يمين (y=0,y=H)، أسفل (x=0,x=W)، يسار (y=0,y=H)
bool sc_tighten(const uint8_t* im, int w, int h, int st, float out[8]) {
    // لون الورقة من وسط الصفحة
    int hist[256] = {0}, n = 0;
    for (int y = h / 5; y < h * 4 / 5; y += 3) for (int x = w / 5; x < w * 4 / 5; x += 3) { const uint8_t* p = im + (size_t)y * st + x * 4; hist[(p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8]++; n++; }
    int Lp = 255, a = 0; while (Lp > 0 && a < n / 4) a += hist[Lp--];
    double cr = 0, cb = 0; int k = 0;
    for (int y = h / 5; y < h * 4 / 5; y += 3) for (int x = w / 5; x < w * 4 / 5; x += 3) { const uint8_t* p = im + (size_t)y * st + x * 4; int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8; if (l >= Lp * 95 / 100) { cr += p[0] - p[1]; cb += p[2] - p[1]; k++; } }
    if (k < 50 || Lp < 60) return false; cr /= k; cb /= k;
    auto paper = [&](int x, int y) { const uint8_t* p = im + (size_t)y * st + x * 4; int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8;
        return l > Lp * .70f && fabsf(p[0] - p[1] - cr) < 24 && fabsf(p[2] - p[1] - cb) < 24; };
    bool any = false;
    for (int s = 0; s < 4; s++) {
        int len = (s & 1) ? h : w, across = (s & 1) ? w : h, maxD = max(4, (int)(across * .07f));
        vector<P2> pt; // (الموضع على الضلع، العمق)
        for (int i = len / 40; i < len - len / 40; i += max(1, len / 160)) {
            int bad = 0, depth = 0;
            for (int d = 0; d < maxD; d++) {
                int x, y; if (s == 0) { x = i; y = d; } else if (s == 1) { x = w - 1 - d; y = i; } else if (s == 2) { x = i; y = h - 1 - d; } else { x = d; y = i; }
                if (!paper(x, y)) { bad++; if (bad * 2 >= d + 1) depth = d + 1; }
            }
            pt.push_back({(float)i, (float)depth});
        }
        if (pt.size() < 10) { out[s * 2] = out[s * 2 + 1] = 0; continue; }
        // خط متين يمر بأغلب النقاط (عمق يتغيّر خطيا لأن الطاولة تكون مائلة شوية)
        float tol = max(2.f, across * .004f), bm = 0, bq = 0; int bc = 0;
        for (size_t i = 0; i < pt.size(); i += 2) for (size_t j = i + pt.size() / 4; j < pt.size(); j += 3) {
            float m = (pt[j].y - pt[i].y) / (pt[j].x - pt[i].x), q = pt[i].y - m * pt[i].x; int c = 0;
            for (auto& p : pt) if (fabsf(p.y - (m * p.x + q)) < tol) c++;
            if (c > bc || (c == bc && q + m * len / 2 < bq + bm * len / 2)) { bc = c; bm = m; bq = q; } }
        float d0 = bq, d1 = bm * len + bq;
        bool ok = bc >= (int)pt.size() * 55 / 100 && max(d0, d1) > max(2.f, across * .003f) && min(d0, d1) >= -tol && max(d0, d1) < maxD;
        out[s * 2] = ok ? max(0.f, d0) : 0; out[s * 2 + 1] = ok ? max(0.f, d1) : 0; any |= ok;
    }
    return any;
}

// يطبّق القص على الرباعي الأصلي في الصورة المصدر
bool sc_tighten_quad(const uint8_t* src, int w, int h, int st, Quad& q) {
    int W, H; sc_outsize(q, w, h, 1100, true, W, H);
    vector<uint8_t> o((size_t)W * H * 4); sc_warp(src, w, h, st, q, o.data(), W, H, W * 4);
    float d[8]; if (!sc_tighten(o.data(), W, H, W * 4, d)) return false;
    // الأضلاع الجديدة في فضاء الصفحة: كل ضلع خط يمرّ بنقطتين
    P2 L[4][2] = {{{0, d[0]}, {(float)W, d[1]}}, {{W - d[2], 0}, {W - d[3], (float)H}}, {{0, H - d[4]}, {(float)W, H - d[5]}}, {{d[6], 0}, {d[7], (float)H}}};
    auto X = [](P2 a, P2 b, P2 c, P2 e, P2& r) { float a1 = b.y - a.y, b1 = a.x - b.x, c1 = a1 * a.x + b1 * a.y, a2 = e.y - c.y, b2 = c.x - e.x, c2 = a2 * c.x + b2 * c.y, D = a1 * b2 - a2 * b1; if (fabsf(D) < 1e-6f) return false; r = {(c1 * b2 - c2 * b1) / D, (a1 * c2 - a2 * c1) / D}; return true; };
    P2 c[4]; if (!X(L[3][0], L[3][1], L[0][0], L[0][1], c[0]) || !X(L[0][0], L[0][1], L[1][0], L[1][1], c[1]) || !X(L[1][0], L[1][1], L[2][0], L[2][1], c[2]) || !X(L[2][0], L[2][1], L[3][0], L[3][1], c[3])) return false;
    double m[9]; homography(q, W, H, m); Quad r;
    for (int i = 0; i < 4; i++) { double x = c[i].x, y = c[i].y, z = m[6] * x + m[7] * y + m[8]; r.p[i] = {(float)((m[0] * x + m[1] * y + m[2]) / z), (float)((m[3] * x + m[4] * y + m[5]) / z)}; }
    q = r; return true;
}

// ---------- إزالة ما يغطي الورقة: صبع، يد، زاوية مطوية، أو منطقة يرسمها المستخدم بالممحاة ----------
// تملأ المنطقة بلون الورقة المحيط بها. mask (اختياري): 255 = امسح هنا.
static void paperField(const uint8_t* im, int w, int h, int st, const vector<uint8_t>& skip, int cell, vector<float> f[3], int& gw, int& gh, int Lp, float cr, float cb) {
    gw = (w + cell - 1) / cell; gh = (h + cell - 1) / cell; int n = gw * gh; for (int c = 0; c < 3; c++) f[c].assign(n, 0); vector<int> cnt(n, 0);
    for (int y = 0; y < h; y += 2) for (int x = 0; x < w; x += 2) { if (skip[(size_t)y * w + x]) continue; const uint8_t* p = im + (size_t)y * st + x * 4; int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8;
        if (l < Lp * .6f || fabsf(p[0] - p[1] - cr) > 30 || fabsf(p[2] - p[1] - cb) > 30) continue; int i = (y / cell) * gw + x / cell; for (int c = 0; c < 3; c++) f[c][i] += p[c]; cnt[i]++; }
    vector<uint8_t> ok(n); for (int i = 0; i < n; i++) if (cnt[i] > cell * cell / 16) { ok[i] = 1; for (int c = 0; c < 3; c++) f[c][i] /= cnt[i]; }
    for (bool left = true; left;) { left = false; vector<uint8_t> no = ok; for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) { int i = y * gw + x; if (ok[i]) continue; float s[3] = {0, 0, 0}; int k = 0;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) { int X = x + dx, Y = y + dy; if (X < 0 || Y < 0 || X >= gw || Y >= gh || !ok[Y * gw + X]) continue; for (int c = 0; c < 3; c++) s[c] += f[c][Y * gw + X]; k++; }
        if (k) { for (int c = 0; c < 3; c++) f[c][i] = s[c] / k; no[i] = 1; } else left = true; } if (no == ok) break; ok.swap(no); }
}
static void fillMask(uint8_t* im, int w, int h, int st, const vector<uint8_t>& m) {
    int hist[256] = {0}, n = 0; for (int y = 0; y < h; y += 3) for (int x = 0; x < w; x += 3) if (!m[(size_t)y * w + x]) { const uint8_t* p = im + (size_t)y * st + x * 4; hist[(p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8]++; n++; }
    int Lp = 255, a = 0; while (Lp > 0 && a < n / 4) a += hist[Lp--]; double cr = 0, cb = 0; int k = 0;
    for (int y = 0; y < h; y += 3) for (int x = 0; x < w; x += 3) if (!m[(size_t)y * w + x]) { const uint8_t* p = im + (size_t)y * st + x * 4; if (((p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8) >= Lp * 95 / 100) { cr += p[0] - p[1]; cb += p[2] - p[1]; k++; } }
    if (k) { cr /= k; cb /= k; }
    int cell = max(12, max(w, h) / 60), gw, gh; vector<float> f[3]; paperField(im, w, h, st, m, cell, f, gw, gh, Lp, cr, cb);
    for (int y = 0; y < h; y++) { uint8_t* p = im + (size_t)y * st; float fy = min(max((y + .5f) / cell - .5f, 0.f), gh - 1.f); int j = min((int)fy, max(0, gh - 2)), j1 = min(j + 1, gh - 1); float v = fy - j;
        for (int x = 0; x < w; x++, p += 4) { if (!m[(size_t)y * w + x]) continue; float fx = min(max((x + .5f) / cell - .5f, 0.f), gw - 1.f); int i = min((int)fx, max(0, gw - 2)), i1 = min(i + 1, gw - 1); float u = fx - i;
            for (int c = 0; c < 3; c++) { const vector<float>& F = f[c]; p[c] = (uint8_t)((F[j * gw + i] * (1 - u) + F[j * gw + i1] * u) * (1 - v) + (F[j1 * gw + i] * (1 - u) + F[j1 * gw + i1] * u) * v); } } }
}
// تلقائي: كتل عريضة مش من لون الورقة وملتصقة بالحافة (الحبر رفيع، فيتشال بالفتح قبل الفحص)
int sc_clean_edges(uint8_t* im, int w, int h, int st) {
    int hist[256] = {0}, n = 0; for (int y = h / 5; y < h * 4 / 5; y += 3) for (int x = w / 5; x < w * 4 / 5; x += 3) { const uint8_t* p = im + (size_t)y * st + x * 4; hist[(p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8]++; n++; }
    int Lp = 255, a = 0; while (Lp > 0 && a < n / 4) a += hist[Lp--]; double cr = 0, cb = 0; int k = 0;
    for (int y = h / 5; y < h * 4 / 5; y += 3) for (int x = w / 5; x < w * 4 / 5; x += 3) { const uint8_t* p = im + (size_t)y * st + x * 4; if (((p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8) >= Lp * 95 / 100) { cr += p[0] - p[1]; cb += p[2] - p[1]; k++; } }
    if (k < 50) return 0; cr /= k; cb /= k;
    // نشتغل على نسخة مصغّرة
    int s = max(1, max(w, h) / 600), W = w / s, H = h / s; vector<uint8_t> bad((size_t)W * H), sm((size_t)W * H);
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { const uint8_t* p = im + (size_t)(y * s) * st + (x * s) * 4; int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8;
        bool ink = l < 110 && max(p[0], max(p[1], p[2])) - min(p[0], min(p[1], p[2])) < 90; // الحبر الغامق والأزرق يبقى (لو كان رفيع يختفي بالفتح)
        bad[(size_t)y * W + x] = fabsf(p[0] - p[1] - cr) > 22 || fabsf(p[2] - p[1] - cb) > 22 || l < Lp * .16f; (void)ink; } // الظل على الورقة نادرا ما يوصل 16% من إضاءتها، فما نعتبروهش صبع
    int r = max(3, max(W, H) / 120); // فتح: يشيل الخطوط والكتابة ويخلي الكتل العريضة
    auto erode = [&](vector<uint8_t>& a, bool mx) { vector<uint8_t> t(a.size()); for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { uint8_t v = a[(size_t)y * W + x]; for (int d = -r; d <= r; d++) { uint8_t q = a[(size_t)y * W + clampi(x + d, 0, W - 1)]; v = mx ? max(v, q) : min(v, q); } t[(size_t)y * W + x] = v; }
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { uint8_t v = t[(size_t)y * W + x]; for (int d = -r; d <= r; d++) { uint8_t q = t[(size_t)clampi(y + d, 0, H - 1) * W + x]; v = mx ? max(v, q) : min(v, q); } a[(size_t)y * W + x] = v; } };
    sm = bad; erode(sm, false); erode(sm, true);
    // الكتل الملتصقة بالحافة فقط
    vector<int> lab((size_t)W * H, 0); vector<int> stk; int found = 0; vector<uint8_t> M((size_t)w * h, 0);
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { if (!(x == 0 || y == 0 || x == W - 1 || y == H - 1) || !sm[(size_t)y * W + x] || lab[(size_t)y * W + x]) continue;
        int id = ++found; vector<int> px; stk.push_back(y * W + x); lab[(size_t)y * W + x] = id; int maxIn = 0;
        while (!stk.empty()) { int i = stk.back(); stk.pop_back(); px.push_back(i); int X = i % W, Y = i / W; maxIn = max(maxIn, min(min(X, W - 1 - X), min(Y, H - 1 - Y)));
            const int dx[4] = {1, -1, 0, 0}, dy[4] = {0, 0, 1, -1}; for (int d = 0; d < 4; d++) { int nx = X + dx[d], ny = Y + dy[d]; if (nx < 0 || ny < 0 || nx >= W || ny >= H) continue; int j = ny * W + nx; if (sm[j] && !lab[j]) { lab[j] = id; stk.push_back(j); } } }
        if ((int)px.size() < W * H / 2000 || maxIn > max(W, H) * .35f || (int)px.size() > W * H * 15 / 100) continue; // كبيرة برشا: ظل مش صبع // صغيرة جدا أو داخلة لنص الصفحة: نخليها
        for (int i : px) { int X = i % W, Y = i / W; for (int yy = max(0, (Y - 2) * s); yy < min(h, (Y + 3) * s); yy++) for (int xx = max(0, (X - 2) * s); xx < min(w, (X + 3) * s); xx++) M[(size_t)yy * w + xx] = 255; }
    }
    // الحواف الناعمة: كل بكسل مش ورقة ملاصق للقناع يدخل معاه
    int filled = 0; for (auto v : M) filled += v != 0; if (!filled) return 0;
    for (int it = 0; it < r * s * 3; it++) { vector<uint8_t> M2 = M; for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { size_t i = (size_t)y * w + x; if (M[i]) continue; if (!(M[i - 1] | M[i + 1] | M[i - w] | M[i + w])) continue;
            const uint8_t* p = im + (size_t)y * st + x * 4; int l = (p[0] * 77 + p[1] * 150 + p[2] * 29) >> 8; if (fabsf(p[0] - p[1] - cr) > 14 || fabsf(p[2] - p[1] - cb) > 14) M2[i] = 255; } bool ch = M2 != M; M.swap(M2); if (!ch) break; }
    for (int it = 0; it < 3; it++) { vector<uint8_t> M2 = M; for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { size_t i = (size_t)y * w + x; if (!M[i] && (M[i - 1] | M[i + 1] | M[i - w] | M[i + w])) M2[i] = 255; } M.swap(M2); } // هامش ناعم حول الجسم
    fillMask(im, w, h, st, M); return filled;
}
void sc_erase(uint8_t* im, int w, int h, int st, const uint8_t* mask) { vector<uint8_t> m(mask, mask + (size_t)w * h); fillMask(im, w, h, st, m); }
