#include "core.h"
#include <algorithm>
#include <cmath>
#include <csetjmp>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
extern "C" {
#include "jpeglib.h"
#include "jerror.h"
}
namespace {
struct Err { jpeg_error_mgr m; jmp_buf j; char t[JMSG_LENGTH_MAX]; };
// writes into a vector that the caller owns: a jump out of the library in the middle of a broken file then leaves nothing to free twice
struct Sink { jpeg_destination_mgr m; std::vector<uint8_t>* v; };
static void sinkRoom(j_compress_ptr c, size_t used) { Sink* k = (Sink*)c->dest; const size_t to = std::max<size_t>(used + used / 2, 1 << 16); k->v->resize(to); k->m.next_output_byte = k->v->data() + used; k->m.free_in_buffer = to - used; }
static void into(j_compress_ptr c, Sink& k, std::vector<uint8_t>& v) { v.clear(); k.v = &v; c->dest = &k.m; k.m.init_destination = [](j_compress_ptr c) { sinkRoom(c, 0); }; k.m.empty_output_buffer = [](j_compress_ptr c) -> boolean { sinkRoom(c, ((Sink*)c->dest)->v->size()); return TRUE; }; k.m.term_destination = [](j_compress_ptr c) { Sink* k = (Sink*)c->dest; k->v->resize(k->v->size() - k->m.free_in_buffer); }; }
void onErr(j_common_ptr c) { Err* e = (Err*)c->err; c->err->format_message(c, e->t); longjmp(e->j, 1); }
void quiet(j_common_ptr, int) {}
void noMsg(j_common_ptr) {}
void setup(Err& e, j_common_ptr c) { c->err = jpeg_std_error(&e.m); e.m.error_exit = onErr; e.m.emit_message = quiet; e.m.output_message = noMsg; e.t[0] = 0; }
void keep(jpeg_decompress_struct& d) { jpeg_save_markers(&d, JPEG_COM, 0xFFFF); for (int i = 0; i < 16; i++) jpeg_save_markers(&d, JPEG_APP0 + i, 0xFFFF); }
uint32_t g32(const uint8_t* p, bool le) { return le ? p[0] | p[1] << 8 | p[2] << 16 | (uint32_t)p[3] << 24 : (uint32_t)p[0] << 24 | p[1] << 16 | p[2] << 8 | p[3]; }
uint16_t g16(const uint8_t* p, bool le) { return le ? p[0] | p[1] << 8 : p[0] << 8 | p[1]; }
void s32(uint8_t* p, uint32_t v, bool le) { for (int i = 0; i < 4; i++) p[le ? i : 3 - i] = v >> (8 * i) & 255; }
int exifOrient(const uint8_t* d, size_t n) { if (n < 14 || memcmp(d, "Exif\0\0", 6)) return 0; const uint8_t* t = d + 6; const size_t m = n - 6; const bool le = t[0] == 'I'; size_t o = g32(t + 4, le); if (o + 2 > m) return 0; const int k = g16(t + o, le); for (int i = 0; i < k && o + 2 + 12 * (i + 1) <= m; i++) { const uint8_t* e = t + o + 2 + 12 * i; if (g16(e, le) == 0x112) return g16(e + 8, le); } return 0; }
// the small preview inside EXIF would still show the old picture
void dropThumb(std::vector<uint8_t>& v) { if (v.size() < 14 || memcmp(v.data(), "Exif\0\0", 6)) return; uint8_t* t = v.data() + 6; const size_t m = v.size() - 6; const bool le = t[0] == 'I'; size_t o = g32(t + 4, le); if (o + 2 > m) return; const size_t nx = o + 2 + 12 * (size_t)g16(t + o, le); if (nx + 4 > m) return; const size_t a = g32(t + nx, le); s32(t + nx, 0, le); if (!a || a + 2 > m) return; const int k = g16(t + a, le); size_t off = 0, len = 0; for (int i = 0; i < k && a + 2 + 12 * (i + 1) <= m; i++) { const uint8_t* e = t + a + 2 + 12 * i; if (g16(e, le) == 0x201) off = g32(e + 8, le); if (g16(e, le) == 0x202) len = g32(e + 8, le); }
    if (off && off < m) { len = std::min(len, m - off); if (off + len == m) v.resize(6 + off); else memset(t + off, 0, len); } }
struct Extra { std::vector<uint8_t> b; size_t old; };
// further pictures stored after the first one (HDR gain map and the like), listed by the MPF marker
std::vector<Extra> extras(const uint8_t* s, size_t n, size_t* mpfAt) {
    std::vector<Extra> r; if (mpfAt) *mpfAt = 0; size_t p = 2; while (p + 4 < n && s[p] == 0xFF) { const int m = s[p + 1]; if (m == 0xDA || m == 0xD9) break; const size_t l = s[p + 2] << 8 | s[p + 3];
        if (m == 0xE2 && l > 30 && p + 2 + l <= n && !memcmp(s + p + 4, "MPF\0", 4)) { const size_t h = p + 8; const uint8_t* t = s + h; const size_t M = l - 6; const bool le = t[0] == 'I'; const size_t o = g32(t + 4, le); if (o + 2 > M) return r; if (mpfAt) *mpfAt = h; const int k = g16(t + o, le);
            for (int i = 0; i < k && o + 2 + 12 * (i + 1) <= M; i++) { const uint8_t* e = t + o + 2 + 12 * i; if (g16(e, le) != 0xB002) continue; const size_t len = g32(e + 4, le), at = g32(e + 8, le); if (at + len > M) return r; for (size_t q = 16; q + 16 <= len; q += 16) { const size_t sz = g32(t + at + q + 4, le), of = g32(t + at + q + 8, le) + h; if (of + sz > n || sz < 4 || s[of] != 0xFF || s[of + 1] != 0xD8) return std::vector<Extra>(); r.push_back({std::vector<uint8_t>(s + of, s + of + sz), sz}); } }
            return r; }
        p += 2 + l; }
    return r; }
bool begins(const uint8_t* d, size_t n, const char* k, size_t m) { return n >= m && !memcmp(d, k, m); }
void swapAll(std::string& s, const std::string& a, const std::string& b) { size_t p = 0; while ((p = s.find(a, p)) != std::string::npos) { s.replace(p, a.size(), b); p += b.size(); } }
long copyMarkers(jpeg_decompress_struct& d, jpeg_compress_struct& c, const std::vector<std::pair<std::string, std::string>>& xmp) { long k = 0; for (jpeg_saved_marker_ptr m = d.marker_list; m; m = m->next) {
        if (c.write_JFIF_header && m->marker == JPEG_APP0 && begins(m->data, m->data_length, "JFIF", 5)) continue;
        if (c.write_Adobe_marker && m->marker == JPEG_APP0 + 14 && begins(m->data, m->data_length, "Adobe", 5)) continue;
        std::vector<uint8_t> v(m->data, m->data + m->data_length); if (m->marker == JPEG_APP0 + 1) { dropThumb(v); if (begins(v.data(), v.size(), "http://ns.adobe.com/xap/1.0/", 28)) { std::string s(v.begin(), v.end()); for (auto& x : xmp) swapAll(s, x.first, x.second); v.assign(s.begin(), s.end()); } }
        jpeg_write_marker(&c, m->marker, v.data(), (unsigned)v.size()); k++; }
    return k; }
void finishExtras(std::vector<uint8_t>& out, std::vector<Extra>& ex) { if (ex.empty()) return; size_t h = 0; extras(out.data(), out.size(), &h); if (!h) return; const size_t first = out.size(); std::vector<size_t> at; for (auto& e : ex) { at.push_back(out.size()); out.insert(out.end(), e.b.begin(), e.b.end()); }
    uint8_t* t = out.data() + h; const bool le = t[0] == 'I'; const size_t o = g32(t + 4, le); const int k = g16(t + o, le); for (int i = 0; i < k; i++) { uint8_t* e = t + o + 2 + 12 * i; if (g16(e, le) != 0xB002) continue; const size_t a = g32(e + 8, le); s32(t + a + 4, (uint32_t)first, le); for (size_t j = 0; j < ex.size(); j++) { s32(t + a + 16 * (j + 1) + 4, (uint32_t)ex[j].b.size(), le); s32(t + a + 16 * (j + 1) + 8, (uint32_t)(at[j] - h), le); } } }
}
bool ms_jpeg_info(const uint8_t* s, size_t n, MsInfo& o) {
    jpeg_decompress_struct d; Err e; memset(&d, 0, sizeof d); setup(e, (j_common_ptr)&d); if (setjmp(e.j)) { jpeg_destroy_decompress(&d); return false; }
    jpeg_create_decompress(&d); keep(d); jpeg_mem_src(&d, s, (unsigned long)n); jpeg_read_header(&d, TRUE); o = {(int)d.image_width, (int)d.image_height, 1, d.num_components, d.comp_info[0].h_samp_factor, d.comp_info[0].v_samp_factor, d.progressive_mode, 0, false};
    for (jpeg_saved_marker_ptr m = d.marker_list; m; m = m->next) { if (m->marker == JPEG_APP0 + 1) { const int v = exifOrient(m->data, m->data_length); if (v >= 1 && v <= 8) o.orientation = v; } if (m->marker == JPEG_APP0 + 2 && begins(m->data, m->data_length, "ICC_PROFILE", 12)) o.icc = true; }
    jpeg_destroy_decompress(&d); o.gain = (int)extras(s, n, nullptr).size(); return true; }
bool ms_jpeg_region(const uint8_t* s, size_t n, int x, int y, int w, int h, uint8_t* out, int stride, std::string& err) {
    jpeg_decompress_struct d; Err e; memset(&d, 0, sizeof d); setup(e, (j_common_ptr)&d); uint8_t* volatile row = nullptr; if (setjmp(e.j)) { err = e.t; free(row); jpeg_destroy_decompress(&d); return false; }
    jpeg_create_decompress(&d); jpeg_mem_src(&d, s, (unsigned long)n); jpeg_read_header(&d, TRUE); if (x < 0 || y < 0 || w < 1 || h < 1 || x + w > (int)d.image_width || y + h > (int)d.image_height) { err = "outside the picture"; jpeg_destroy_decompress(&d); return false; }
    d.out_color_space = JCS_RGB; d.dct_method = JDCT_ISLOW; jpeg_start_decompress(&d);
    // whole rows are decoded and cut by hand: cropping inside the library changes a few border pixels
    row = (uint8_t*)malloc((size_t)d.output_width * 3); JSAMPROW rp = row; if (y > 16) jpeg_skip_scanlines(&d, (y - 16) & ~15); while ((int)d.output_scanline < y + h) { const int at = d.output_scanline; jpeg_read_scanlines(&d, &rp, 1); if (at < y) continue; uint8_t* o = out + (size_t)(at - y) * stride; const uint8_t* p = row + (size_t)x * 3; for (int i = 0; i < w; i++) { o[i * 4] = p[i * 3]; o[i * 4 + 1] = p[i * 3 + 1]; o[i * 4 + 2] = p[i * 3 + 2]; o[i * 4 + 3] = 255; } }
    free(row); jpeg_abort_decompress(&d); jpeg_destroy_decompress(&d); return true; }
static bool patchOne(const uint8_t* s, size_t n, const MsPatch* P, int np, std::vector<uint8_t>& out, long st[4], std::string& err, const std::vector<std::pair<std::string, std::string>>& xmp) {
    jpeg_decompress_struct d, r; jpeg_compress_struct c, z; Err e; memset(&d, 0, sizeof d); memset(&r, 0, sizeof r); memset(&c, 0, sizeof c); memset(&z, 0, sizeof z); setup(e, (j_common_ptr)&d); setup(e, (j_common_ptr)&r); setup(e, (j_common_ptr)&c); setup(e, (j_common_ptr)&z);
    std::vector<uint8_t> zv; Sink zk, ck; uint8_t* volatile reg = nullptr; uint8_t* volatile msk = nullptr;
    if (setjmp(e.j)) { err = e.t; jpeg_destroy_decompress(&d); jpeg_destroy_decompress(&r); jpeg_destroy_compress(&c); jpeg_destroy_compress(&z); free(reg); free(msk); return false; }
    jpeg_create_decompress(&d); keep(d); jpeg_mem_src(&d, s, (unsigned long)n); jpeg_read_header(&d, TRUE);
    if (d.data_precision != 8 || (d.jpeg_color_space != JCS_YCbCr && d.jpeg_color_space != JCS_GRAYSCALE && d.jpeg_color_space != JCS_RGB)) { err = "unsupported jpeg kind"; jpeg_destroy_decompress(&d); return false; }
    const int W = d.image_width, H = d.image_height; jvirt_barray_ptr* C = jpeg_read_coefficients(&d); for (int k = 0; k < d.num_components; k++) st[0] += (long)d.comp_info[k].width_in_blocks * d.comp_info[k].height_in_blocks;
    const int one = d.num_components == 1; const int mx = one ? 8 : d.max_h_samp_factor * 8, my = one ? 8 : d.max_v_samp_factor * 8;
    for (int i = 0; i < np; i++) { const MsPatch& p = P[i]; int x0 = W, y0 = H, x1 = -1, y1 = -1; for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) if (p.mask[(size_t)y * p.w + x]) { x0 = std::min(x0, x + p.x); x1 = std::max(x1, x + p.x); y0 = std::min(y0, y + p.y); y1 = std::max(y1, y + p.y); } if (x1 < 0 || x0 < 0 || y0 < 0 || x1 >= W || y1 >= H) continue;
        const int X0 = x0 / mx * mx, Y0 = y0 / my * my, X1 = std::min(W, (x1 / mx + 1) * mx), Y1 = std::min(H, (y1 / my + 1) * my), rw = X1 - X0, rh = Y1 - Y0;
        reg = (uint8_t*)malloc((size_t)rw * rh * 4); msk = (uint8_t*)calloc((size_t)rw * rh, 1); if (!ms_jpeg_region(s, n, X0, Y0, rw, rh, reg, rw * 4, err)) { strncpy(e.t, err.c_str(), sizeof e.t - 1); longjmp(e.j, 1); }
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) { const size_t q = (size_t)(y - p.y) * p.w + (x - p.x); if (!p.mask[q]) continue; const size_t t = (size_t)(y - Y0) * rw + (x - X0); memcpy(reg + t * 4, p.rgba + q * 4, 3); msk[t] = 1; }
        // the area alone, squeezed with the file's own tables and sampling
        jpeg_create_compress(&z); into(&z, zk, zv); z.image_width = rw; z.image_height = rh; z.input_components = 4; z.in_color_space = JCS_EXT_RGBX; jpeg_set_defaults(&z); jpeg_set_colorspace(&z, d.jpeg_color_space);
        for (int t = 0; t < NUM_QUANT_TBLS; t++) if (d.quant_tbl_ptrs[t]) { if (!z.quant_tbl_ptrs[t]) z.quant_tbl_ptrs[t] = jpeg_alloc_quant_table((j_common_ptr)&z); memcpy(z.quant_tbl_ptrs[t]->quantval, d.quant_tbl_ptrs[t]->quantval, sizeof d.quant_tbl_ptrs[t]->quantval); for (auto& q : z.quant_tbl_ptrs[t]->quantval) if (!q) q = 1; }
        for (int k = 0; k < z.num_components; k++) { z.comp_info[k].h_samp_factor = one ? 1 : d.comp_info[k].h_samp_factor; z.comp_info[k].v_samp_factor = one ? 1 : d.comp_info[k].v_samp_factor; z.comp_info[k].quant_tbl_no = d.comp_info[k].quant_tbl_no; }
        z.dct_method = JDCT_ISLOW; z.optimize_coding = TRUE; jpeg_start_compress(&z, TRUE); while (z.next_scanline < z.image_height) { JSAMPROW q = reg + (size_t)z.next_scanline * rw * 4; jpeg_write_scanlines(&z, &q, 1); } jpeg_finish_compress(&z); jpeg_destroy_compress(&z);
        jpeg_create_decompress(&r); jpeg_mem_src(&r, zv.data(), (unsigned long)zv.size()); jpeg_read_header(&r, TRUE); jvirt_barray_ptr* R = jpeg_read_coefficients(&r);
        for (int k = 0; k < d.num_components; k++) { jpeg_component_info* a = &d.comp_info[k]; jpeg_component_info* b = &r.comp_info[k]; const int hs = one ? 1 : a->h_samp_factor, vs = one ? 1 : a->v_samp_factor, bw = mx / hs, bh = my / vs, ox = X0 / bw, oy = Y0 / bh; const int nx = std::min<int>(b->width_in_blocks, a->width_in_blocks - ox), ny = std::min<int>(b->height_in_blocks, a->height_in_blocks - oy);
            for (int by = 0; by < ny; by++) { JBLOCKARRAY sa = r.mem->access_virt_barray((j_common_ptr)&r, R[k], by, 1, FALSE); JBLOCKARRAY da = d.mem->access_virt_barray((j_common_ptr)&d, C[k], oy + by, 1, TRUE);
                for (int bx = 0; bx < nx; bx++) { bool hit = false; const int gx0 = bx * bw, gy0 = by * bh, gx1 = std::min(rw, gx0 + bw), gy1 = std::min(rh, gy0 + bh); for (int y = gy0; y < gy1 && !hit; y++) for (int x = gx0; x < gx1; x++) if (msk[(size_t)y * rw + x]) { hit = true; break; } if (hit) { memcpy(da[0][ox + bx], sa[0][bx], sizeof(JBLOCK)); st[1]++; } } } }
        jpeg_destroy_decompress(&r); free(reg); reg = nullptr; free(msk); msk = nullptr; }
    jpeg_create_compress(&c); into(&c, ck, out); jpeg_copy_critical_parameters(&d, &c); c.optimize_coding = TRUE; if (d.progressive_mode) jpeg_simple_progression(&c); if (d.saw_JFIF_marker) { c.write_JFIF_header = TRUE; c.density_unit = d.density_unit; c.X_density = d.X_density; c.Y_density = d.Y_density; } else c.write_JFIF_header = FALSE;
    c.restart_interval = d.restart_interval; jpeg_write_coefficients(&c, C); st[2] = copyMarkers(d, c, xmp); jpeg_finish_compress(&c); jpeg_destroy_compress(&c); jpeg_finish_decompress(&d); jpeg_destroy_decompress(&d); return true; }
bool ms_jpeg_patch(const uint8_t* s, size_t n, const MsPatch* P, int np, std::vector<uint8_t>& out, long st[4], std::string& err) {
    memset(st, 0, 4 * sizeof(long)); MsInfo I; if (!ms_jpeg_info(s, n, I)) { err = "not a readable jpeg"; return false; } std::vector<Extra> ex = extras(s, n, nullptr); std::vector<std::pair<std::string, std::string>> xmp;
    // the brightness map that phones keep beside the picture must not remember the removed thing: its same area is smoothed too
    for (auto& g : ex) { MsInfo G; if (!ms_jpeg_info(g.b.data(), g.b.size(), G)) continue; std::vector<std::vector<uint8_t>> px, mk; std::vector<MsPatch> gp; const float kx = (float)G.w / I.w, ky = (float)G.h / I.h; if (std::fabs(kx / ky - 1) > .02f) continue;
        for (int i = 0; i < np; i++) { const MsPatch& p = P[i]; const int pad = 12, x0 = std::max(0, (int)(p.x * kx) - pad), y0 = std::max(0, (int)(p.y * ky) - pad), x1 = std::min(G.w, (int)std::ceil((p.x + p.w) * kx) + pad), y1 = std::min(G.h, (int)std::ceil((p.y + p.h) * ky) + pad), w = x1 - x0, h = y1 - y0; if (w < 2 || h < 2) continue; std::vector<uint8_t> a((size_t)w * h * 4), m((size_t)w * h, 0); std::string t; if (!ms_jpeg_region(g.b.data(), g.b.size(), x0, y0, w, h, a.data(), w * 4, t)) continue;
            for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) if (p.mask[(size_t)y * p.w + x]) { const int u = (int)((x + p.x) * kx) - x0, v = (int)((y + p.y) * ky) - y0; for (int j = -1; j <= 1; j++) for (int q = -1; q <= 1; q++) if (u + q >= 0 && u + q < w && v + j >= 0 && v + j < h) m[(size_t)(v + j) * w + u + q] = 1; }
            ms_membrane(a.data(), m.data(), w, h); px.push_back(std::move(a)); mk.push_back(std::move(m)); gp.push_back({x0, y0, w, h, nullptr, nullptr}); }
        for (size_t i = 0; i < gp.size(); i++) { gp[i].rgba = px[i].data(); gp[i].mask = mk[i].data(); } long q[4] = {0, 0, 0, 0}; std::vector<uint8_t> o; std::string t; if (!gp.empty() && patchOne(g.b.data(), g.b.size(), gp.data(), (int)gp.size(), o, q, t, {})) g.b.swap(o);
        xmp.push_back({"Item:Length=\"" + std::to_string(g.old) + "\"", "Item:Length=\"" + std::to_string(g.b.size()) + "\""}); }
    if (!patchOne(s, n, P, np, out, st, err, xmp)) return false; finishExtras(out, ex); st[3] = (long)ex.size(); return true; }
void ms_tone_row(uint8_t* p, int w, int step, const MsTone& t) { for (int i = 0; i < w; i++, p += step) { const float r = t.lut[0][p[0]], g = t.lut[1][p[1]], b = t.lut[2][p[2]]; const float y = .299f * r + .587f * g + .114f * b; p[0] = (uint8_t)std::clamp(y + (r - y) * t.sat + .5f, 0.f, 255.f); p[1] = (uint8_t)std::clamp(y + (g - y) * t.sat + .5f, 0.f, 255.f); p[2] = (uint8_t)std::clamp(y + (b - y) * t.sat + .5f, 0.f, 255.f); } }
bool ms_jpeg_tone(const uint8_t* s, size_t n, const MsTone& t, std::vector<uint8_t>& out, std::string& err) {
    jpeg_decompress_struct d; jpeg_compress_struct c; Err e; memset(&d, 0, sizeof d); memset(&c, 0, sizeof c); setup(e, (j_common_ptr)&d); setup(e, (j_common_ptr)&c); uint8_t* volatile row = nullptr; Sink ck; if (setjmp(e.j)) { err = e.t; jpeg_destroy_decompress(&d); jpeg_destroy_compress(&c); free(row); return false; }
    jpeg_create_decompress(&d); keep(d); jpeg_mem_src(&d, s, (unsigned long)n); jpeg_read_header(&d, TRUE); d.out_color_space = JCS_RGB; d.dct_method = JDCT_ISLOW; jpeg_start_decompress(&d);
    jpeg_create_compress(&c); into(&c, ck, out); c.image_width = d.image_width; c.image_height = d.image_height; c.input_components = 3; c.in_color_space = JCS_RGB; jpeg_set_defaults(&c); jpeg_set_colorspace(&c, d.num_components == 1 ? JCS_GRAYSCALE : JCS_YCbCr);
    for (int i = 0; i < NUM_QUANT_TBLS; i++) if (d.quant_tbl_ptrs[i]) { if (!c.quant_tbl_ptrs[i]) c.quant_tbl_ptrs[i] = jpeg_alloc_quant_table((j_common_ptr)&c); memcpy(c.quant_tbl_ptrs[i]->quantval, d.quant_tbl_ptrs[i]->quantval, sizeof d.quant_tbl_ptrs[i]->quantval); for (auto& q : c.quant_tbl_ptrs[i]->quantval) if (!q) q = 1; }
    for (int k = 0; k < c.num_components; k++) { c.comp_info[k].h_samp_factor = d.num_components == 1 ? 1 : d.comp_info[k].h_samp_factor; c.comp_info[k].v_samp_factor = d.num_components == 1 ? 1 : d.comp_info[k].v_samp_factor; c.comp_info[k].quant_tbl_no = d.comp_info[k].quant_tbl_no; }
    c.dct_method = JDCT_ISLOW; c.write_JFIF_header = d.saw_JFIF_marker; jpeg_start_compress(&c, TRUE);
    // a brightness map made for the old light no longer fits: the marker that lists it is left out with it
    for (jpeg_saved_marker_ptr* q = &d.marker_list; *q;) { if ((*q)->marker == JPEG_APP0 + 2 && begins((*q)->data, (*q)->data_length, "MPF\0", 4)) *q = (*q)->next; else if ((*q)->marker == JPEG_APP0 + 1 && begins((*q)->data, (*q)->data_length, "http://ns.adobe.com/xap/1.0/", 28) && std::string((char*)(*q)->data, (*q)->data_length).find("hdrgm") != std::string::npos) *q = (*q)->next; else q = &(*q)->next; }
    copyMarkers(d, c, {}); row = (uint8_t*)malloc((size_t)d.output_width * 3); JSAMPROW rp = row; while (d.output_scanline < d.output_height) { jpeg_read_scanlines(&d, &rp, 1); ms_tone_row(row, d.output_width, 3, t); jpeg_write_scanlines(&c, &rp, 1); }
    jpeg_finish_compress(&c); jpeg_finish_decompress(&d); jpeg_destroy_compress(&c); jpeg_destroy_decompress(&d); free(row); return true; }
