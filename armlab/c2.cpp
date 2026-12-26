#include "sheet.h"
#include <cstdio>
typedef int (*Flines)(const float*, int, int, float*); typedef int (*Fread)(const float*, int, int, float*, int*); typedef int (*Fgl)(const uint32_t*, int, int, int, int*, float*);
struct H : Host { Flines a; Fread b; Fgl c; std::vector<float> buf = std::vector<float>(4000000); std::vector<uint8_t> g = std::vector<uint8_t>(8000000);
 bool lines(const std::vector<float>& c_, int w, int h, std::vector<float>& m) override { m.resize((size_t)w * h); return a(c_.data(), w, h, m.data()); }
 int read(const std::vector<float>& i, int X, int W, std::vector<float>& lp, int& K) override { int n = b(i.data(), X, W, buf.data(), &K); if (n > 0) lp.assign(buf.begin(), buf.begin() + (size_t)n * K); return n; }
 void glyph(const U& t, int f, int s, Glyph& o) override { int wh[2]; float m[3]; std::vector<uint32_t> u(t.begin(), t.end()); static thread_local std::vector<float> z; extern float* GB; int ok = c(u.data(), (int)u.size(), f, s, wh, m); if (!ok) return; o.w = wh[0]; o.h = wh[1]; o.a.assign(GB, GB + (size_t)wh[0] * wh[1]); o.rx = m[0]; o.by = m[1]; o.adv = m[2]; o.ok = true; } };
float* GB = new float[8000000]; static std::string R; static U u32(const char* s) { U o; while (*s) { unsigned char c = *s; int n = c < 128 ? 0 : c < 224 ? 1 : c < 240 ? 2 : 3; char32_t v = n == 0 ? c : c & (63 >> n); s++; while (n--) v = v << 6 | (*s++ & 63); o += v; } return o; }
extern "C" { float* s_buf() { return GB; }
Sheet* s_new(const uint8_t* p, int w, int h, Flines a, Fread b, Fgl c, const char** abc, int n) { auto* s = new Sheet(p, w, h, w * 4); auto* x = new H; x->a = a; x->b = b; x->c = c; s->host = x; for (int i = 0; i < n; i++) s->abc.push_back(u32(abc[i])); return s; }
void s_free(Sheet* s) { delete s->host; delete s; } void s_skip(Sheet* s, int f) { s->skip.insert(f); }
const char* s_read(Sheet* s) { if (!s->read()) return ""; R = s->wordsJson(); return R.c_str(); }
const char* s_struct(Sheet* s, int f) { R = s->structure({}, f); return R.c_str(); } int s_family(Sheet* s) { return s->family(); }
static Patch P; int s_change(Sheet* s, int l, int n, const int* w, const char** t, const int* tw, int* o) { std::map<int, Edit> m; for (int i = 0; i < n; i++) m[w[i]] = {u32(t[i]), tw[i * 4], tw[i * 4 + 1], tw[i * 4 + 2], tw[i * 4 + 3]}; P = Patch(); int r = s->change(l, m, P); if (!r) { o[0] = P.x; o[1] = P.y; o[2] = P.w; o[3] = P.h; o[4] = (int)P.done.size(); int k = 5; for (auto& d : P.done) { o[k++] = d.word; o[k++] = d.box.x0; o[k++] = d.box.y0; o[k++] = d.box.x1; o[k++] = d.box.y1; o[k++] = d.face; o[k++] = (int)(d.fit * 1000); o[k++] = d.own; } } return r; }
int s_cause() { return 0; } const char* s_trace(Sheet* s) { return s->trace.c_str(); }
const uint8_t* s_px() { return P.rgba.data(); }
int s_spots(Sheet* s, const uint8_t* p, const int* b, int n, int tw, int th, int* o) { std::vector<Box> B; for (int i = 0; i < n; i++) B.push_back({b[i * 4], b[i * 4 + 1], b[i * 4 + 2], b[i * 4 + 3]}); auto v = s->spots(p, s->w * 4, B, tw, th); std::copy(v.begin(), v.end(), o); return (int)v.size(); } }
#include "region.h"
extern "C" void s_reg(Sheet* s, int l) { auto r = s->region(l); double b = 0, g[3] = {0}, a = 0; for (size_t i = 0; i < r->a.d.size(); i++) { b += r->blank.d[i]; a += r->a.d[i]; for (int c = 0; c < 3; c++) g[c] += r->bg[c].d[i]; } double n = r->a.d.size(); printf("c++ dn %g full %g n %g th %g sga %g sg %g grain %g ink %g %g %g blank %g bg %g %g %g a %g box %d %d %d %d\n", r->dn, r->full, r->n, r->th, r->sga, r->sg, r->grain, r->ink[0], r->ink[1], r->ink[2], b / n, g[0] / n, g[1] / n, g[2] / n, a / n, r->x0, r->y0, r->x1, r->y1); fflush(stdout); }
