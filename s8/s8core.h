// صدى 8: قلب المعالجة والضغط (نفس الكود في التطبيق وفي مختبر المقارنة، بدون JNI).
#ifndef S8CORE_H
#define S8CORE_H
#include <stddef.h>

typedef struct { unsigned char *d; size_t n, cap; } S8Buf;

// معالجة الصوت قبل الضغط (أعلام)
#define S8_LEVEL   1   // موازنة مستوى الكلام: الطرف الواطي يطلع لنفس مستوى القريب، بدون ما نكبّروا الضجة
#define S8_EQ      2   // تنظيف تحت 80 هرتز + إبراز الحروف (2.8 كيلو) بلطف
#define S8_LIMIT   4   // سقف ناعم يمنع التشوه بعد الرفع
#define S8_DENOISE 8   // إزالة ضجة خفيفة (مختبر بس لو ما فيش RNNoise)
#define S8_SOFTGATE 16 // السكوت يتخفّض ×0.15 بدل ×0.08 (أطبع)
#define S8_AUTOBW  32  // النطاق يتبدل كل جملة: صوتك بنطاق عريض، وصوت الخط الضيق بنطاق ضيق (البتات ما تضيعش)
#define S8_LEVELOLD 64 // الموازنة القديمة (نافذة متحركة) للمقارنة بس
#define S8_DNSOFT 128  // إزالة الضجة أخف (أرضية -8 بدل -12 ديسيبل)
#define S8_DNAFTER 256 // إزالة الضجة بعد الموازنة

// عرض النطاق الأقصى
#define S8_NB 0
#define S8_MB 1
#define S8_WB 2
#define S8_SWB 3

typedef struct {
    int rate;        // 16000 أو 24000
    int fms;         // طول الإطار بالملي ثانية (20/40/60)
    int maxbw;       // S8_NB..S8_SWB
    int flags;       // S8_LEVEL | S8_EQ | ...
    int complexity;  // 0..10
    const unsigned char *nm; int nnm; // خريطة المقاطع الضيقة (S8_AUTOBW)، من s8_narrow قبل البوابة
} S8Opts;

// كاشف الكلام لكل 20 مل (نفس قاعدة التطبيق: فوق أرضية الضجة بـ9 ديسيبل، 60 مل قبل و200 بعد).
int s8_speech(const short *s, int n, int rate, unsigned char *out, int maxn);
// لكل 20 مل: 1 = المقطع صوت خط ضيق (ما فيهش شي فوق 4 كيلو). على الصوت قبل البوابة. يرجع العدد، والمصفوفة على المتصل يحررها.
unsigned char *s8_narrow(const short *pcm, int n, int rate, int *outn);
// السكوت بس يتخفّض بانتقال ناعم
void s8_gate(short *s, int n, int rate, const unsigned char *sp, int nsp, float g);
// المعالجة قبل الضغط (موازنة/تنظيف/سقف) على نفس المكان
void s8_dsp(short *s, int n, int rate, int flags);
// ضغط كامل: يلقى أعلى معدل للكلام يخلي الملف تحت الهدف. يرجع معدل الكلام أو -1.
// pk (اختياري): الحزم الخام [طول 2 بايت + بيانات] للمختبر.
int s8_encode(const short *pcm, int n, const unsigned char *sp, int nsp, const S8Opts *o, int target_bps, S8Buf *ogg, S8Buf *pk);

#endif
