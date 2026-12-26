// محرّك الورقة المصوّرة: يقرأ الكلام ومكان كل كلمة، ويبدّل الكلمة بنفس خط الورقة وحبرها وضوئها.
#pragma once
#include <list>
#include <map>
#include <memory>
#include <set>
#include <string>
#include "img.h"
#include "scan.h"
typedef std::u32string U;
struct Pt { double x = 0, y = 0; Pt operator+(Pt o) const { return {x + o.x, y + o.y}; } Pt operator-(Pt o) const { return {x - o.x, y - o.y}; } Pt operator*(double k) const { return {x * k, y * k}; } double dot(Pt o) const { return x * o.x + y * o.y; } double len() const { return std::sqrt(x * x + y * y); } };
/** كلمة مرسومة: نقاطها من 0 إلى 1، ونهايتها اليمنى وسطرها وعرضها. */
struct Glyph { int w = 0, h = 0; std::vector<float> a; float rx = 0, by = 0, adv = 0; bool ok = false; };
/** ما يحتاجه المحرّك من الهاتف: شبكتا القراءة، ورسم كلمة بخط معيّن. */
struct Host { virtual ~Host() {} virtual bool lines(const std::vector<float>& chw, int w, int h, std::vector<float>& map) = 0; virtual int read(const std::vector<float>& img, int X, int W, std::vector<float>& lp, int& K) = 0; virtual void glyph(const U& t, int face, int size, Glyph& g) = 0; virtual bool stop() { return false; } virtual void step(int, int) {} };
static const int CORE = 26;   // خطوط المستند النظيف. رقم الخط = ترتيبه × 2، ويُزاد 1 للغامق
struct Edit { U text; int weight = 0, ink = 0, size = 0, up = 0; bool operator==(const Edit& o) const { return text == o.text && weight == o.weight && ink == o.ink && size == o.size && up == o.up; } };
struct Word { U text; float sure = 0; Pt a, b, i, j, mid; double w = 0; };
struct Try { float score; int face; float size; float wide = 1; };   // wide: مطّ الحروف عرضًا، وهو من التصوير لا من الخط
struct Region; struct Fit;
struct Line { Pt q[4]; bool inv = false; double h = 0; Pt u; std::vector<Word> words; void set(); };
enum Why { OK = 0, UNCLEAR = 1, NO_ROOM = 2, NO_LETTER = 3 };
/** سطر بعد التبديل: نقاطه الجديدة فوق الصورة، وأين صارت كل كلمة. */
struct Patch { int x = 0, y = 0, w = 0, h = 0; std::vector<uint8_t> rgba; std::vector<double> shift; struct Done { int word; Box box; int face; float fit; bool own; }; std::vector<Done> done; };
struct Sheet {
    int w = 0, h = 0; std::vector<uint8_t> im, look; std::vector<Line> lines; Host* host = nullptr; std::vector<U> abc; std::set<int> skip; std::string trace;   // سبب الرفض بالأرقام وحدها، بلا أي كلمة من الورقة
    Sheet(const uint8_t* rgba, int w, int h, int stride); ~Sheet();
    bool read(); Why change(int line, const std::map<int, Edit>& todo, Patch& out); Why put(int line, const std::map<int, Edit>& todo, Patch& out, float fitIn); std::string wordsJson() const; std::string structure(const std::map<std::pair<int, int>, U>& now, int family); std::string faults();
    std::vector<int> spots(const uint8_t* rgba, int stride, const std::vector<Box>& changed, int tw, int th);
    int family();
    // الداخلي
    std::list<std::pair<int, std::shared_ptr<Region>>> kept; std::map<std::pair<int, int>, std::shared_ptr<Fit>> fits; std::vector<std::pair<float, int>> fam; std::map<int, std::vector<Try>> tries; std::map<std::pair<int, bool>, std::vector<Try>> wide; std::vector<std::pair<float, int>> vote[2]; bool cast[2] = {false, false};
    std::vector<uint8_t> arabic = std::vector<uint8_t>(CORE, 1);   // عائلة لكل رقم: 1 إن كانت فيها حروف عربية
    int faceCount() const { return (int)arabic.size(); }
    const std::vector<Try>& ranked(int l, bool lat); const std::vector<std::pair<float, int>>& pageFaces(bool lat); std::vector<std::pair<int, float>> near(int l, int i, int n);
    std::shared_ptr<Region> region(int l); const std::vector<std::pair<float, int>>& voted(); const std::vector<Try>& lineFaces(int l); std::vector<Try> faces(Region& r, const std::vector<int>& ws, bool lat = false, int from = 0, int to = CORE); std::shared_ptr<Fit> fit(int l, int i);
};
bool latin(const U& t); bool number(const U& t); U logical(const U& visual); std::string esc(const U& t);
