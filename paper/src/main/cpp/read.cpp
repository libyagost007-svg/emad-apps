// القراءة: أين السطور، ثم حروف كل سطر، ثم حدود كل كلمة على الورقة.
#include "sheet.h"
#include <array>
static bool ar(char32_t c) { return (c >= 0x590 && c <= 0x8ff) || (c >= 0xfb50 && c <= 0xfeff); }
static bool dg(char32_t c) { return (c >= '0' && c <= '9') || (c >= 0x660 && c <= 0x669); }
static bool lt(char32_t c) { return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'); }
bool latin(const U& t) { for (char32_t c : t) if (c >= 0x600 && c <= 0x6ff) return false; return true; }
bool number(const U& t) { if (t.empty()) return false; bool any = false; for (char32_t c : t) { if (dg(c)) any = true; else if (!(c == '.' || c == ',' || c == ':' || c == '/' || c == '%' || c == '-' || c == 0x66b || c == 0x66c || c == 0x66a)) return false; } return any; }
std::string esc(const U& t) { std::string o; char b[16]; for (char32_t c : t) { if (c == '"' || c == '\\') { o += '\\'; o += (char)c; } else if (c >= 32 && c < 127) o += (char)c; else if (c < 0x10000) { snprintf(b, 16, "\\u%04x", (unsigned)c); o += b; } else { unsigned v = c - 0x10000; snprintf(b, 16, "\\u%04x\\u%04x", 0xd800 + (v >> 10), 0xdc00 + (v & 1023)); o += b; } } return o; }
U logical(const U& v) {
    bool any = false; for (char32_t c : v) any |= ar(c); if (!any) return v; U r(v.rbegin(), v.rend()); static const U A = U"()[]{}<>«»", B = U")(][}{><»«"; for (char32_t& c : r) { size_t k = A.find(c); if (k != U::npos) c = B[k]; }
    auto in = [](char32_t c) { return dg(c) || lt(c) || U(U".,:/@%_+-٫٬").find(c) != U::npos; }; size_t i = 0;
    while (i < r.size()) { if (!dg(r[i]) && !lt(r[i])) { i++; continue; } size_t e = i + 1, last = i; while (e < r.size() && in(r[e])) { if (dg(r[e]) || lt(r[e]) || r[e] == '%') last = e; e++; } std::reverse(r.begin() + i, r.begin() + last + 1); i = last + 1; } return r;
}
/** زلّات معروفة للقارئ في الأرقام: قوس بدل النقطتين أو الشرطة المائلة. */
static U mend(U t) {
    auto num = [&](size_t& i, int mx) { size_t s = i; while (i < t.size() && dg(t[i]) && (int)(i - s) < mx) i++; return (int)(i - s); };
    for (size_t s = 0; s < t.size(); s++) { if (!dg(t[s]) || (s && dg(t[s - 1]))) continue; size_t i = s; int a = num(i, 4); size_t p1 = i; if (i < t.size() && (t[i] == '[' || t[i] == '/')) { i++; int b = num(i, 2); size_t p2 = i; if (a && b && i < t.size() && (t[i] == '[' || t[i] == '/')) { i++; if (num(i, 4)) { t[p1] = t[p2] = '/'; s = i; continue; } } i = p1 + 1; if (a <= 2 && t[p1] == '[' && num(i, 2) == 2 && (i >= t.size() || (!dg(t[i]) && t[i] != '['))) t[p1] = ':'; } }
    return t;
}
struct Sign { U c; float x, p; };
struct Raw { U text; float x0, x1, p; };
static std::vector<Raw> wordsOf(const std::vector<Sign>& o) {
    std::vector<Raw> out; std::vector<Sign> cur;
    auto put = [&](size_t a, size_t b) { if (a >= b) return; Raw r{U(), cur[a].x, cur[b - 1].x, 0}; for (size_t k = a; k < b; k++) { r.text += cur[k].c; r.p += cur[k].p; } r.p /= (b - a); r.text = mend(logical(r.text));
        // رقم واحد لا يجمع بين «4» و«٤»: يُكتب بنوع واحد ويبقى مشكوكًا فيه
        { bool west = false, east = false; for (char32_t c : r.text) { west |= c >= '0' && c <= '9'; east |= c >= 0x660 && c <= 0x669; } if (west && east) { for (char32_t& c : r.text) { if (c >= 0x660 && c <= 0x669) c = '0' + (c - 0x660); else if (c == 0x66b) c = '.'; else if (c == 0x66a) c = '%'; } r.p = std::min(r.p, .9f); } }
        out.push_back(r); };
    auto flush = [&] { // رقم ملتصق بكلمة: يُفصلان
        size_t a = 0; const size_t n = cur.size(); auto kind = [&](size_t k) { char32_t c = cur[k].c[0]; return dg(c) || c == '%' ? 1 : ar(c) ? 2 : 0; };
        for (size_t k = 1; k < n; k++) { int p = kind(k - 1), q = kind(k); if ((p == 1 && q == 2 && k + 1 < n && kind(k + 1) == 2) || (p == 2 && q == 1 && k >= 2 && kind(k - 2) == 2)) { put(a, k); a = k; } } put(a, n); cur.clear(); };
    // فراغ قرأه داخل تاريخ أو ساعة، مثل «2027/01 /16»: ليس فاصلًا بين كلمتين
    auto is = [&](size_t k, int want) { if (k >= o.size() || o[k].c.size() != 1) return false; char32_t c = o[k].c[0]; return want == 1 ? dg(c) : c == '/' || c == ':' || c == '['; };
    for (size_t k = 0; k < o.size(); k++) { const Sign& s = o[k]; if (s.c.empty() || s.c == U" " || s.c == U"\u00a0") { if (k >= 1 && ((is(k - 1, 1) && is(k + 1, 0) && is(k + 2, 1)) || (k >= 2 && is(k - 2, 1) && is(k - 1, 0) && is(k + 1, 1)))) continue; if (!cur.empty()) flush(); } else cur.push_back(s); } if (!cur.empty()) flush(); return out;
}
void Line::set() { h = (q[3] - q[0]).len(); u = (q[1] - q[0]) * (1 / std::max(1e-6, (q[1] - q[0]).len())); for (Word& w : words) { w.mid = (w.i + w.j) * .5; w.w = (w.j - w.i).len(); } }

static std::vector<std::array<Pt, 4>> zones(const std::vector<float>& p, int w, int h, double kx, double ky) {
    Bits m(w, h); for (size_t i = 0; i < p.size(); i++) m.d[i] = p[i] > .3f; std::vector<int> lb; auto B = blobs(m, lb); std::vector<std::array<Pt, 4>> out;
    for (size_t k = 1; k < B.size(); k++) { const Blob& b = B[k]; if (b.n < 12) continue; double s = 0, xx = 0, yy = 0, xy = 0; for (int y = b.y; y < b.y + b.h; y++) for (int x = b.x; x < b.x + b.w; x++) if (lb[(size_t)y * w + x] == (int)k) { s += p[(size_t)y * w + x]; double dx = x - b.cx, dy = y - b.cy; xx += dx * dx; yy += dy * dy; xy += dx * dy; } if (s / b.n < .55) continue; xx /= b.n; yy /= b.n; xy /= b.n;
        double an = .5 * std::atan2(2 * xy, xx - yy); if (std::hypot(xx - yy, 2 * xy) < .55 * (xx + yy)) an = 0; double c = std::cos(an), n = std::sin(an), u0 = 1e9, u1 = -1e9, v0 = 1e9, v1 = -1e9; for (int y = b.y; y < b.y + b.h; y++) for (int x = b.x; x < b.x + b.w; x++) if (lb[(size_t)y * w + x] == (int)k) { double dx = x - b.cx, dy = y - b.cy, u = dx * c + dy * n, v = -dx * n + dy * c; u0 = std::min(u0, u); u1 = std::max(u1, u); v0 = std::min(v0, v); v1 = std::max(v1, v); }
        double L = u1 - u0 + 1, T = v1 - v0 + 1, d = L * T * 1.6 / (2 * (L + T)); u0 -= d; u1 += d + 1; v0 -= d; v1 += d + 1; auto P = [&](double a, double b_) { return Pt{(b.cx + a * c - b_ * n) * kx, (b.cy + a * n + b_ * c) * ky}; }; std::array<Pt, 4> q{P(u0, v0), P(u1, v0), P(u1, v1), P(u0, v1)}; if (std::min((q[1] - q[0]).len(), (q[3] - q[0]).len()) >= 5) out.push_back(q); }
    return out;
}
/** سطر قصير: ميله لا يُعرف من شكله، فيُؤخذ الميل الذي يجعل حروفه أوضح ما تكون على سطر واحد. */
static void level(std::array<Pt, 4>& q, const std::vector<uint8_t>& im, int w, int h) {
    const double L = (q[1] - q[0]).len(), T = (q[3] - q[0]).len(); if (L < T * .6 || L > T * 9 || T < 6) return; const Pt c = (q[0] + q[1] + q[2] + q[3]) * .25, u = (q[1] - q[0]) * (1 / L); const double a0 = std::atan2(u.y, u.x); if (std::fabs(a0) > .2) return; const double st = std::max(.5, T / 56);
    struct S { float x, y, v; }; std::vector<S> p; std::vector<float> all; for (double y = -T * .62; y <= T * .62; y += st) for (double x = -L * .5; x <= L * .5; x += st) { const int X = (int)(c.x + x * u.x - y * u.y), Y = (int)(c.y + x * u.y + y * u.x); if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const uint8_t* z = &im[((size_t)Y * w + X) * 3]; const float g = z[0] * .3f + z[1] * .59f + z[2] * .11f; p.push_back({(float)(X - c.x), (float)(Y - c.y), g}); all.push_back(g); } if (p.size() < 200) return;
    const float lo = pct(all, 3), hi = pct(all, 97), md = mid(all); if (hi - lo < 25) return; const bool inv = hi - md > md - lo; std::vector<S> k; for (auto& s : p) { const float d = inv ? (s.v - md) / (hi - md + 1) : (md - s.v) / (md - lo + 1); if (d > .45f) k.push_back({s.x, s.y, 1}); } if (k.size() < 40) return;
    double best = -1, at = a0; const int n = 240; for (double d = -.09; d <= .0901; d += .003) { const double t = a0 + d, cs = std::cos(t), sn = std::sin(t); std::vector<double> r(n, 0); for (auto& s : k) { double y = (-s.x * sn + s.y * cs) / st + n / 2.; int i = (int)std::floor(y); if (i < 0 || i + 1 >= n) continue; r[i] += 1 - (y - i); r[i + 1] += y - i; } double e = 0; for (double v : r) e += v * v; e *= 1 - std::fabs(t) * 1.6; if (e > best) { best = e; at = t; } }
    const Pt U{std::cos(at), std::sin(at)}, V{-U.y, U.x}; const Pt a = U * (L / 2), b = V * (T / 2); q = {c - a - b, c + a - b, c + a + b, c - a + b};
}
static Im toGrey(const std::vector<uint8_t>& im, int w, int h, bool cv) { Im g(w, h); const float r = cv ? .299f : .3f, e = cv ? .587f : .59f, b = cv ? .114f : .11f; for (size_t i = 0; i < g.d.size(); i++) g.d[i] = im[i * 3] * r + im[i * 3 + 1] * e + im[i * 3 + 2] * b; return g; }

Sheet::Sheet(const uint8_t* p, int w, int h, int st) : w(w), h(h) { im.resize((size_t)w * h * 3); for (int y = 0; y < h; y++) { const uint8_t* s = p + (size_t)y * st; uint8_t* z = &im[(size_t)y * w * 3]; for (int x = 0; x < w; x++) { z[x * 3] = s[x * 4]; z[x * 3 + 1] = s[x * 4 + 1]; z[x * 3 + 2] = s[x * 4 + 2]; } } }
Sheet::~Sheet() {}
static void needLook(Sheet& s) { if (!s.look.empty()) return; std::vector<uint8_t> t((size_t)s.w * s.h * 4, 255); for (size_t i = 0; i < (size_t)s.w * s.h; i++) memcpy(&t[i * 4], &s.im[i * 3], 3); sc_enhance(t.data(), s.w, s.h, s.w * 4, COLOR); s.look.resize(s.im.size()); for (size_t i = 0; i < (size_t)s.w * s.h; i++) memcpy(&s.look[i * 3], &t[i * 4], 3); }
const std::vector<uint8_t>& lookOf(Sheet& s) { needLook(s); return s.look; }

bool Sheet::read() {
    needLook(*this); lines.clear(); kept.clear(); fits.clear(); fam.clear(); tries.clear(); wide.clear(); for (int k : {0, 1}) { vote[k].clear(); cast[k] = false; }
    double r = std::min(1., 1280. / std::max(w, h)); int W = std::max(32, (int)std::lrint(w * r / 32) * 32), H = std::max(32, (int)std::lrint(h * r / 32) * 32); std::vector<float> in((size_t)3 * W * H), map; const float mean[3] = {.485f, .456f, .406f}, sd[3] = {.229f, .224f, .225f};
    for (int k = 0; k < 3; k++) { Im c(w, h); for (size_t i = 0; i < c.d.size(); i++) c.d[i] = look[i * 3 + 2 - k]; Im s = resize(c, W, H); for (size_t i = 0; i < s.d.size(); i++) in[(size_t)k * W * H + i] = (s.d[i] / 255 - mean[k]) / sd[k]; }
    if (!host->lines(in, W, H, map) || map.size() < (size_t)W * H) return false; auto Z = zones(map, W, H, (double)w / W, (double)h / H);
    // قصاصة فيها كلمة أو كلمتان بحجم الصورة كلها: القارئ تعلّم على صفحات، فتُصغَّر وتوضع في ورقة خالية ثم يُبحث عن سطورها من جديد
    { std::vector<float> t; for (auto& q : Z) if ((q[1] - q[0]).len() > (q[3] - q[0]).len() * .8) t.push_back((float)((q[3] - q[0]).len() * H / h)); const float tall = t.empty() ? 0 : *std::max_element(t.begin(), t.end());
      if (tall > 80) { const double sc = 40. / (tall * h / H); const int iw = std::max(8, (int)std::lrint(w * sc)), ih = std::max(8, (int)std::lrint(h * sc)), cw = std::max(320, (iw + 160 + 31) / 32 * 32), ch = std::max(320, (ih + 160 + 31) / 32 * 32), ox = (cw - iw) / 2, oy = (ch - ih) / 2; in.assign((size_t)3 * cw * ch, 0);
        for (int k = 0; k < 3; k++) { Im c(w, h); for (size_t i = 0; i < c.d.size(); i++) c.d[i] = look[i * 3 + 2 - k]; Im q = resize(c, iw, ih); std::vector<float> rim; for (int x = 0; x < iw; x++) { rim.push_back(q.at(x, 0)); rim.push_back(q.at(x, ih - 1)); } for (int y = 0; y < ih; y++) { rim.push_back(q.at(0, y)); rim.push_back(q.at(iw - 1, y)); } const float fill = pct(rim, 70); for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) { const bool on = x >= ox && y >= oy && x < ox + iw && y < oy + ih; in[(size_t)(k * ch + y) * cw + x] = ((on ? q.at(x - ox, y - oy) : fill) / 255 - mean[k]) / sd[k]; } }
        if (!host->lines(in, cw, ch, map) || map.size() < (size_t)cw * ch) return false; auto N = zones(map, cw, ch, 1 / sc, 1 / sc); for (auto& q : N) for (Pt& p : q) p = p - Pt{ox / sc, oy / sc}; if (!N.empty()) Z = N; } }
    for (auto& q : Z) level(q, look, w, h);
    int at = 0; for (auto& q : Z) { if (host->stop()) return false; host->step(at++, (int)Z.size());
        double lw = (q[1] - q[0]).len(), lh = (q[3] - q[0]).len(); Pt u = (q[1] - q[0]) * (1 / lw), v = (q[3] - q[0]) * (1 / lh); double A = .25, B = .08, LW = lw + 2 * A * lh, LH = lh + 2 * B * lh, k = std::min(1., 128 / LH); int ow = std::max(8, (int)std::lrint(LW * k)), oh = std::max(8, (int)std::lrint(LH * k)); Pt o = q[0] - u * (A * lh) - v * (B * lh); double T[6] = {u.x * LW / ow, v.x * LH / oh, o.x, u.y * LW / ow, v.y * LH / oh, o.y};
        auto P = [&](double x, double y) { return Pt{T[0] * x + T[1] * y + T[2], T[3] * x + T[4] * y + T[5]}; };
        Im g(ow, oh); for (int y = 0; y < oh; y++) for (int x = 0; x < ow; x++) { Pt s = P(x, y); double sx = std::clamp(s.x, 0., w - 1.), sy = std::clamp(s.y, 0., h - 1.); int X = (int)sx, Y = (int)sy, X1 = std::min(w - 1, X + 1), Y1 = std::min(h - 1, Y + 1); float a = sx - X, b = sy - Y; auto L = [&](int i, int j) { const uint8_t* p = &look[((size_t)j * w + i) * 3]; return p[0] * .299f + p[1] * .587f + p[2] * .114f; }; g.at(x, y) = std::round((L(X, Y) * (1 - a) + L(X1, Y) * a) * (1 - b) + (L(X, Y1) * (1 - a) + L(X1, Y1) * a) * b); }
        // إلى ما ينتظره القارئ: داكن على فاتح، بضوء واحد، وارتفاع 64
        float lo = pct(g.d, 1), hi = pct(g.d, 99); bool inv = false; { size_t n = 0; for (float x : g.d) n += x > (lo + hi) / 2; if (hi - lo > 12 && n < g.d.size() * .5) { inv = true; for (float& x : g.d) x = 255 - x; float t = lo; lo = 255 - hi; hi = 255 - t; } }
        int LWp = std::clamp((int)std::lrint(ow * 64. / oh), 8, 2048); Im s = oh > 64 ? resize(g, LWp, 64) : resizeCubic(g, LWp, 64); for (float& x : s.d) x = std::clamp(std::round(x), 0.f, 255.f);
        Im cols(LWp, 1); for (int x = 0; x < LWp; x++) { float m = 0; for (int y = 0; y < 64; y++) m = std::max(m, s.at(x, y)); cols.d[x] = m; } cols = dilate(cols, 81, 1); float pmx = *std::max_element(cols.d.begin(), cols.d.end()), pmn = *std::min_element(cols.d.begin(), cols.d.end());
        if (pmx - pmn > 40) { for (int y = 0; y < 64; y++) for (int x = 0; x < LWp; x++) s.at(x, y) = std::min(255.f, s.at(x, y) * 255 / std::max(1.f, cols.d[x])); lo = pct(s.d, 1); hi = pct(s.d, 99); } if (hi - lo >= 3 && hi - lo < 100) for (float& x : s.d) x = std::clamp((x - lo) * 255 / (hi - lo), 0.f, 255.f);
        int X = (LWp + 19) / 4 * 4; std::vector<float> z((size_t)64 * X, 0), lp; for (int y = 0; y < 64; y++) for (int x = 0; x < LWp; x++) z[(size_t)y * X + x] = 1 - s.at(x, y) / 255; int K = 0; int n = host->read(z, X, LWp, lp, K); if (n < 0) return false;
        std::vector<Sign> S; int prev = 0; for (int t = 0; t < n; t++) { const float* a = &lp[(size_t)t * K]; int b = (int)(std::max_element(a, a + K) - a); if (b && b != prev && b <= (int)abc.size()) S.push_back({abc[b - 1], (float)((t + .5) * ow / n), std::exp(a[b])}); prev = b; }
        auto R = wordsOf(S); if (R.empty()) continue;
        // حدود الكلمات: أوسع فراغ بلا حبر بين كل كلمتين
        Im g2 = g; Im pap = boxBlur(dilate(g2, 25, 25), 25); float dk = pct(g2.d, 2); int y0 = (int)(oh * .05), y1 = (int)(oh * .95); std::vector<float> col(ow, 0); for (int y = y0; y < y1; y++) { int over = 0; std::vector<float> row(ow); for (int x = 0; x < ow; x++) { row[x] = std::clamp((pap.at(x, y) - g2.at(x, y)) / std::max(40.f, pap.at(x, y) - dk), 0.f, 1.f); over += row[x] > .4f; } if (over > .75 * ow) continue; for (int x = 0; x < ow; x++) if (row[x] > .28f) col[x] += row[x]; }
        std::vector<double> cut{0}; for (size_t i = 0; i + 1 < R.size(); i++) { int a = (int)R[i].x1, b = std::min(ow - 1, std::max(a + 1, (int)std::ceil(R[i + 1].x0))); a = std::min(a, b); float mn = 1e9; for (int x = a; x <= b; x++) mn = std::min(mn, col[x]); float lim = std::max(.6f, mn + .3f); double best = 0, pos = (a + b) / 2.; for (int x = a; x <= b;) { if (col[x] <= lim) { int e = x; while (e <= b && col[e] <= lim) e++; if (e - x >= best) { best = e - x; pos = (x + e - 1) / 2.; } x = e; } else x++; } cut.push_back(pos); } cut.push_back(ow - 1);
        Line L; for (int c = 0; c < 4; c++) L.q[c] = q[c]; L.inv = inv;
        for (size_t i = 0; i < R.size(); i++) { int a = (int)cut[i], b = (int)cut[i + 1], f = -1, e = -1; for (int x = a; x <= b && x < ow; x++) if (col[x] > .5f) { if (f < 0) f = x; e = x; } if (f < 0) continue; Word W_; W_.text = R[i].text; W_.sure = R[i].p; W_.a = P(cut[i], oh / 2.); W_.b = P(cut[i + 1], oh / 2.); W_.i = P(f, oh / 2.); W_.j = P(e + 1, oh / 2.); L.words.push_back(W_); }
        if (!L.words.empty()) { L.set(); lines.push_back(L); } }
    /* the page is kept with two decimals, so it is used with two decimals from the start: a page opened again then gives the very same picture */
    auto keep = [](auto& v, const char* f) { char b[48]; snprintf(b, 48, f, (double)v); v = strtof(b, nullptr); };
    for (Line& L : lines) { for (Pt& p : L.q) { keep(p.x, "%.2f"); keep(p.y, "%.2f"); } for (Word& w : L.words) { for (Pt* p : {&w.a, &w.b, &w.i, &w.j}) { keep(p->x, "%.2f"); keep(p->y, "%.2f"); } keep(w.sure, "%.3f"); } L.set(); }
    return true;
}
std::string Sheet::wordsJson() const {
    std::string o = "["; char b[400]; auto pt = [&](Pt p) { snprintf(b, 80, "%.2f,%.2f", p.x, p.y); return std::string(b); };
    for (size_t l = 0; l < lines.size(); l++) { const Line& L = lines[l]; o += l ? ",{" : "{"; o += "\"q\":[" + pt(L.q[0]) + "," + pt(L.q[1]) + "," + pt(L.q[2]) + "," + pt(L.q[3]) + "],\"inv\":" + (L.inv ? "true" : "false") + ",\"w\":["; for (size_t i = 0; i < L.words.size(); i++) { const Word& w = L.words[i]; snprintf(b, 60, "\",\"s\":%.3f,\"p\":[", w.sure); std::string s = b; o += (i ? ",{\"t\":\"" : "{\"t\":\"") + esc(w.text) + s + pt(w.a) + "," + pt(w.b) + "," + pt(w.i) + "," + pt(w.j) + "]}"; } o += "]}"; } return o + "]";
}
