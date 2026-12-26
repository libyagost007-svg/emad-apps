// محرّك «ناسخ»: كشف المستند وتسويته وتنقيته وكتابة PDF. بلا مكتبات خارجية.
#pragma once
#include <cstdint>
#include <string>
#include <vector>
struct P2 { float x, y; };
struct Quad { P2 p[4]; };           // أعلى يسار، أعلى يمين، أسفل يمين، أسفل يسار (بالبكسل)
enum Mode { COLOR = 0, GRAY = 1, BW = 2, RAW = 3, SCAN = 4 };
// img: RGBA
float sc_detect(const uint8_t* img, int w, int h, int stride, Quad& out, bool refine);
void sc_outsize(const Quad& q, int w, int h, int maxLong, bool allowUp, int& ow, int& oh);
bool sc_warp(const uint8_t* img, int w, int h, int stride, const Quad& q, uint8_t* out, int ow, int oh, int ostride, bool cubic = false);
void sc_enhance(uint8_t* img, int w, int h, int stride, int mode);
int sc_textdir(const uint8_t* img, int w, int h, int stride); // 0 أفقي، 1 عمودي
bool sc_tighten(const uint8_t* img, int w, int h, int stride, float out[8]);
bool sc_tighten_quad(const uint8_t* img, int w, int h, int stride, Quad& q);
int sc_clean_edges(uint8_t* img, int w, int h, int stride);
void sc_erase(uint8_t* img, int w, int h, int stride, const uint8_t* mask);
bool sc_g4(const uint8_t* img, int w, int h, int stride, const char* path, int bpp = 4);
struct Page { char kind; std::string path; int w, h; float mmw = 0, mmh = 0; };
struct Mark { int page; std::u16string title; };
bool sc_pdf(const std::vector<Page>& pages, const char* out, const std::u16string& title, const std::vector<Mark>& marks = {});
