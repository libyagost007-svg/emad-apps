package ly.emad.jalib

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * صور إنستغرام (1.4): ردود المحرك الحقيقية لمنشورات عامة (مأخوذة من المختبر على إنستغرام نفسه) تتفهم صح،
 * الصورة تتحمل بحجمها الكامل لألبوم جالب، المنشور المخلوط تختار منه، الرابط المنتهي يتجدد، والأخطاء بالعربي.
 */
@RunWith(AndroidJUnit4::class)
class InstaTest : TestKit("insta") {
    private fun asset(n: String) = JSONObject(ins.context.assets.open(n).use { it.readBytes().decodeToString() })
    private fun relPath(uri: String): String? = c.contentResolver.query(Uri.parse(uri), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    private fun dims(uri: String): Pair<Int, Int> { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(Uri.parse(uri))!!.use { BitmapFactory.decodeStream(it, null, o) }; return o.outWidth to o.outHeight }
    // الضغطة الأولى بعد قفل الكيبورد أحياناً ما توصلش: لو الشاشة لسه على البداية (بطاقة حالات واتساب) نعاودوا
    private fun enter(u: String) { val f = see("رابط الفيديو"); f.click(); Thread.sleep(300); f.text = u; dev.pressBack(); Thread.sleep(500)
        // الضغطة بعد قفل الكيبورد أحياناً ما توصلش: نتأكدوا إن الجلب بدا فعلاً (عدّاد في التطبيق) ونعاودوا
        for (i in 0 until 4) { val n = TestHooks.fetches; tap("جلب الفيديو"); val e = System.currentTimeMillis() + 3000
            while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150)
            if (TestHooks.fetches != n) return; note("fetch tap retry $i"); Thread.sleep(500) }
        fail("زر الجلب ما اشتغلش") }

    @Test fun images() {
        try {
            // 1) رد المحرك الحقيقي: منشور صورة وحدة
            val img = Engine.parse("https://www.instagram.com/p/DP861NijuwE/", asset("ig-image.json"))
            note("image: title=${img.title} image=${img.image} url=${img.imageUrl?.substringAfter("stp=")?.substringBefore("&")}")
            assertTrue("المنشور صورة", img.image); assertFalse(img.hasVideo)
            assertTrue("لازم الأصلية (بلا حجم ولا قص)", img.imageUrl!!.contains("stp=dst-jpg_e35_tt6"))
            // منشور فيه أكثر من حاجة (صورة، فيديو، صورة)
            val car = Engine.parse("https://www.instagram.com/p/Cuf4s0MNqNr/", asset("ig-carousel.json"))
            note("carousel: ${car.title} " + car.entries.joinToString { "${it.index}:${if (it.image) "img" else "vid"}" })
            assertTrue(car.playlist); assertEquals(3, car.entries.size)
            assertEquals(listOf(true, false, true), car.entries.map { it.image }); assertEquals(listOf(1, 2, 3), car.entries.map { it.index })
            assertTrue(car.entries[0].imageUrl!!.contains("stp=dst-jpg_e35_tt6")); assertTrue(car.hasVideo)
            // القاعدة: الأصلية > الأكبر حجم > المقصوصة مربع
            assertTrue(Engine.thumbScore("https://x.cdninstagram.com/a.jpg?stp=dst-jpg_e35_tt6&x") > Engine.thumbScore("https://x.cdninstagram.com/a.jpg?stp=dst-jpg_e35_p1080x1080_tt6"))
            assertTrue(Engine.thumbScore("https://x.cdninstagram.com/a.jpg?stp=dst-jpg_e35_p1080x1080_tt6") > Engine.thumbScore("https://x.cdninstagram.com/a.jpg?stp=c0.240.1440.1440a_dst-jpg_e35_s1080x1080_tt6"))

            // 2) الأخطاء بالعربي، ما فيش سطر إنجليزي
            for (m in listOf("ERROR: [Instagram] DP861NijuwE: There is no video in this post", "ERROR: [Instagram] X: No video formats found!; please report this issue on https://github.com",
                    "ERROR: [generic] Unable to extract data", "ERROR: HTTP Error 404: Not Found", "ERROR: [youtube] abc: Video unavailable", "ERROR: [Weird] something strange happened here",
                    "ERROR: [Instagram] X: This content is only available for registered users who follow this account")) {
                val f = Engine.friendly(m); note("friendly: $f")
                assertFalse("فيه إنجليزي: $f", Regex("[A-Za-z]{3,}").containsMatchIn(f))
            }

            fresh()
            // 3) الشاشة: منشور صورة → «تحميل الصورة» → ألبوم جالب في المعرض بحجمها الكامل
            TestHooks.info = img.copy(imageUrl = "$srv/photo.jpg", thumb = "$srv/photo.jpg")
            enter("https://www.instagram.com/p/DP861NijuwE/")
            see("هذا المنشور صورة", 30000); shot("image-preview"); assertTrue(gone("تحميل الفيديو", 1500))
            seek("تحميل الصورة").click(); TestHooks.info = null
            waitLib(1); val r = Library.items.first(); val (w, h) = dims(r.uri)
            note("image saved: ${r.name} ${r.mime} ${r.size}B ${w}x$h path=${relPath(r.uri)}")
            assertTrue(r.image); assertEquals("Pictures/جالب/", relPath(r.uri)); assertEquals(1440, w); assertEquals(1800, h)
            onMain { it.tab = 2 }; Thread.sleep(1500); see("صور"); shot("library-images")
            onMain { it.playing = r; it.page = "player" }; see("الصورة"); Thread.sleep(1200); shot("viewer"); onMain { it.page = null; it.tab = 0 }; Thread.sleep(800)

            // 4) منشور مخلوط: تختار، الصور صور والفيديو فيديو (الفيديو هني من الخادم المحلي)
            TestHooks.info = car.copy(entries = listOf(car.entries[0].copy(imageUrl = "$srv/photo.jpg", thumb = "$srv/photo.jpg"),
                Entry(clipUrl, "فيديو 2 · tinybaki"), car.entries[2].copy(imageUrl = "$srv/photo.jpg?n=3", thumb = "$srv/photo.jpg")))
            enter("https://www.instagram.com/p/Cuf4s0MNqNr/")
            seek("اخترت 3 من 3"); shot("mixed"); seek("الفيديوهات الموجودة في المنشور")
            seek("مقطع 3").click(); Thread.sleep(400); seek("اخترت 2 من 3"); seek("زر التحميل").click(); TestHooks.info = null
            until(120000, "المنشور المخلوط ما كملش") { Queue.jobs.count { it.state == St.DONE } >= 3 }
            val kinds = Queue.jobs.filter { it.state == St.DONE }.map { it.kind }; note("mixed done: $kinds")
            assertEquals(2, kinds.count { it == Kind.IMAGE }); assertEquals(1, kinds.count { it == Kind.VIDEO })

            // 5) رابط الصورة انتهى (إنستغرام يوقّعها لساعات): يجيب رابط جديد من المنشور ويكمل
            TestHooks.refresh = Info("https://www.instagram.com/p/X/", "صورة", null, 0, "instagram", emptyList(), 0, false, image = true, imageUrl = "$srv/photo.jpg?fresh=1")
            val ex = Job(url = "https://www.instagram.com/p/X/", title = "صورة رابطها انتهى", site = "instagram", kind = Kind.IMAGE, imageUrl = "$srv/forbidden")
            Queue.add(c, ex); until(60000, "ما تجددش الرابط") { Queue.get(ex.id)?.state == St.DONE }
            note("expired link refreshed → ${Queue.get(ex.id)?.imageUrl}"); TestHooks.refresh = null

            // 6) الشاشة تقول بالعربي لو ما فيش شي يتحمل
            TestHooks.err = "ERROR: [Instagram] DP861NijuwE: There is no video in this post"
            onMain { it.tab = 0 }; Thread.sleep(500); find("مسح", 1500)?.click(); Thread.sleep(300); enter("https://www.instagram.com/p/DP861NijuwE/")
            see("تعذّر جلب الفيديو"); see("هذا الرابط لا يحتوي على فيديو أو صور"); assertTrue(gone("There is no video", 1000)); shot("arabic-error")
            TestHooks.err = null

            // 7) إخفاء الفيديوهات ما يخبيش الصور
            Library.moveVideos(c, true); assertFalse(Library.items.first { it.image }.hidden); Library.moveVideos(c, false)
            note("images stay in the gallery when videos are hidden ok")
        } finally { TestHooks.info = null; TestHooks.err = null; TestHooks.refresh = null; shot("end") }
    }
}
