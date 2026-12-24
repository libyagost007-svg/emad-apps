package ly.emad.jalib

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 1.6: إنستغرام ما يعطيش موسيقى منشور الصورة بدون دخول (154 منشور)، فجالب يركّب الصورة مع صوت يختاره المستخدم.
 * هنا من الشاشة نفسها: زر العارض، صوت من المكتبة، مدة، بداية، صوت أقصر من المدة، الصوت فقط، منشور فيه عدة صور، صورة كبيرة.
 */
@RunWith(AndroidJUnit4::class)
class MusicTest : MusicKit("music") {
    @Test fun ui() {
        fresh()
        val a = photo("صورة المنشور", 1440, 1800)
        val b = photo("صورة مربعة", 1000, 1000, png = true, col = android.graphics.Color.rgb(31, 138, 91))
        val big = photo("صورة كبيرة", 4000, 3000)
        val long = tone("نغمة أربعين", 40)
        val short = tone("نغمة عشر", 10, 660.0)
        addToLibrary(a, b, big, long, short)

        // 1) العارض: زر «إضافة موسيقى» تحت الصورة يفتح الشاشة
        // الشاشة ممكن تتعاود تنفتح بعد fresh(): نفتحوا العارض لين يبان
        for (i in 0 until 3) { onMain { it.playing = a; it.page = "player" }; if (find("منشور فيه موسيقى؟", 6000) != null) break; note("viewer retry $i") }
        see("منشور فيه موسيقى؟"); shot("viewer")
        tapExact("إضافة موسيقى"); see("إضافة موسيقى إلى الصورة"); see("صورة واحدة"); see("لم يُختر صوت بعد"); shot("mix-empty")
        assertFalse("الزر معطّل بلا صوت", Mix.busy)

        // 2) صوت من المكتبة، 15 ثانية → فيديو بمقاس الصورة وفيه صوت
        pickLib("نغمة أربعين"); see("0:40")
        tapExact("15 ث"); see("الفيديو: 15 ثانية"); shot("mix-ready")
        val v1 = make("إنشاء الفيديو")
        val m1 = meta(v1); note("v1 $m1 ${v1.name} ${v1.uri}")
        assertTrue("فيه صورة", m1.video); assertTrue("فيه صوت", m1.audio)
        assertEquals(1440, m1.w); assertEquals(1800, m1.h); near("مدة 15", 15_000, m1.ms)
        assertFalse(v1.audio); assertFalse(v1.image); assertEquals("instagram", v1.site)
        see("حُفظ الفيديو في ألبوم جالب"); shot("made-video")

        // 3) الصوت فقط
        val s1 = make("الصوت فقط")
        val ms1 = meta(s1); note("s1 $ms1 ${s1.name}")
        assertTrue(s1.audio); assertTrue(s1.name.endsWith(".m4a")); assertTrue(ms1.audio); assertFalse(ms1.video); near("صوت 15", 15_000, ms1.ms)

        // 4) البداية: الشريط في آخره تقريبًا → المدة = الباقي من الصوت
        val sl = see("بداية المقطع"); val bb = sl.visibleBounds
        tapExact("60 ث"); Thread.sleep(300)
        dev.click(bb.left + bb.width() / 8, bb.centerY()); Thread.sleep(600)   // الشريط مقلوب (من اليمين لليسار)
        val startTxt = Regex("يبدأ المقطع من (\\d+):(\\d+)").find(screenText())
        assertNotNull("نص البداية: ${screenText()}", startTxt)
        val st = startTxt!!.groupValues[1].toInt() * 60 + startTxt.groupValues[2].toInt()
        note("start=$st"); assertTrue("البداية قريبة من الآخر: $st", st in 25..39)
        see("(بطول الصوت)"); shot("start-near-end")
        val v2 = make("إنشاء الفيديو"); val m2 = meta(v2); note("v2 $m2")
        near("الباقي من الصوت", (40 - st) * 1000L, m2.ms)

        // 5) صوت أقصر من المدة: الفيديو يوقف مع آخره
        pickLib("نغمة عشر"); tapExact("30 ث"); see("الفيديو: 10 ثانية (بطول الصوت)"); shot("short-sound")
        val v3 = make("إنشاء الفيديو"); val m3 = meta(v3); note("v3 $m3"); near("بطول الصوت", 10_000, m3.ms)

        // 6) منشور فيه عدة صور: صورتين زيادة بمقاسات مختلفة → مقاس الأولى، والمدة كاملة
        tapExact("منشور فيه عدة صور؟"); see("صور المنشور")
        tapExact("صورة مربعة"); tapExact("صورة كبيرة"); shot("carousel-pick"); tapExact("تم")
        see("3 صور")
        pickLib("نغمة أربعين"); tapExact("15 ث")
        val v4 = make("إنشاء الفيديو"); val m4 = meta(v4); note("v4 $m4")
        assertEquals(1440, m4.w); assertEquals(1800, m4.h); near("3 صور 15", 15_000, m4.ms)
        shot("carousel-made")

        // 7) صورة كبيرة وحدها: تتصغر لين 1920 على الجنب الطويل
        openMix(big); pickLib("نغمة أربعين"); tapExact("15 ث")
        val v5 = make("إنشاء الفيديو"); val m5 = meta(v5); note("v5 $m5")
        assertEquals(1920, m5.w); assertEquals(1440, m5.h)

        // 8) زر المكتبة نفسه (أيقونة الموسيقى جنب الصورة)
        onMain { it.page = null; it.tab = 2 }; Thread.sleep(1200)
        onMain { it.page = null }
        see("المكتبة"); shot("library")
        assertTrue("أيقونة إضافة موسيقى في صف الصورة", find("إضافة موسيقى", 5000) != null)
    }
}
