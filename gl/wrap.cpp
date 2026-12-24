#include "scan.h"
#include <cstring>
extern "C" float g_page(const uint8_t* a, int w, int h, float* q) { Quad z{}; float s = sc_detect(a, w, h, w * 4, z, true); memcpy(q, z.p, 32); return s; }
extern "C" void g_clean(uint8_t* a, int w, int h, int m) { sc_enhance(a, w, h, w * 4, m); }
