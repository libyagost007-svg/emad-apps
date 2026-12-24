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
