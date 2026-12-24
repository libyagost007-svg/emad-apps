// محرّك «مَرسم» المحلي. دوال C بسيطة تُستعمل من JNI ومن اختبارات سطح المكتب، بلا أي اتصال.
#pragma once
#include <cstdint>
#include <cstddef>
extern "C" {
// rebuilds texture inside a hole at full resolution. img: RGBA picture; coarse: RGBA of the same size (the network's enlarged guess, read only
// where mask>0); mask: 255 = hole. scale: how many real pixels one pixel of the network covered. The result is written into img, inside the mask only.
void ms_refine(uint8_t* img, const uint8_t* coarse, const uint8_t* mask, int w, int h, float scale, int threads, uint32_t seed);
// smooth fill for flat areas, membrane interpolation (no network): used when nothing but colour is needed
void ms_membrane(uint8_t* img, const uint8_t* mask, int w, int h);
}
#include <string>
#include <vector>
// a changed area of a JPEG, in the file's own (stored) orientation. mask: nonzero = this pixel changed. rgba and mask are w*h.
struct MsPatch { int x, y, w, h; const uint8_t* rgba; const uint8_t* mask; };
struct MsInfo { int w, h, orientation, comps, hs, vs, progressive, gain; bool icc; };
struct MsTone { uint8_t lut[3][256]; float sat; };
bool ms_jpeg_info(const uint8_t* src, size_t n, MsInfo& o);
// decodes a rectangle with the file's raw colour values (no colour management). out: RGBA w*h
bool ms_jpeg_region(const uint8_t* src, size_t n, int x, int y, int w, int h, uint8_t* out, int stride, std::string& err);
// writes a new JPEG in which only the 8x8 blocks touched by a mask differ; every other block keeps its exact coefficients.
// stats: [blocks total, blocks replaced, markers kept, extra images kept]
bool ms_jpeg_patch(const uint8_t* src, size_t n, const MsPatch* p, int np, std::vector<uint8_t>& out, long stats[4], std::string& err);
// same tables and sampling as the source, row by row (constant memory)
bool ms_jpeg_tone(const uint8_t* src, size_t n, const MsTone& t, std::vector<uint8_t>& out, std::string& err);
void ms_tone_row(uint8_t* rgb, int w, int step, const MsTone& t);
// softens the seam: within r pixels of the edge, inside the mask, the new picture melts into the old one
void ms_rim(uint8_t* img, const uint8_t* before, const uint8_t* mask, int w, int h, int r);
