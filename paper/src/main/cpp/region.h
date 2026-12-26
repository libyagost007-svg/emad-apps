// قطعة من الورقة حول سطر: ورقتها بلا كتابة، ومقدار الحبر في كل نقطة، ولون الحبر.
#pragma once
#include "sheet.h"
struct Own { Bits k, other; Box b; int n = 0; bool faint = false; };
struct Region {
    int x0, y0, x1, y1, w, h; const Line* l; Im px[3], bg[3], a0, a; Bits blank, rule; float ink[3], dn = 0, full = 60, n = 0, th = .16f, sga = 1.2f, sg = 1, grain = 1; std::vector<int> lb; std::vector<Blob> bl; std::vector<float> top; std::set<int> dots; bool dotted = false; std::map<int, std::shared_ptr<Own>> own; int id;
    Region(const Sheet& s, int li);
    const std::set<int>& leader(); const Own& comps(int i); Box box(int i) const; void part(int i, const std::function<bool(int, int)>& mine, double letter, bool big, Own& c) const;
};
float thick(const Im& a, const Box& b);
const std::vector<uint8_t>& lookOf(Sheet& s);
