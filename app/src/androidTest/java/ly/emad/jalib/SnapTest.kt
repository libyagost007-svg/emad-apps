package ly.emad.jalib

import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * قصص سناب شات (1.5): روابط سناب تروح للمتصفح المخفي (Snap.kt) بدل المحرك اللي سناب يرفضه.
 * real: حسابات علامات تجارية عامة حقيقية (نفس المختبر): رابط المشاركة /add/<حساب>/<رقم> يجيب نفس اللقطة ويتحمل ملفها،
 * والرقم المنتهي يقول «انتهت»، والحساب الغلط يقول «مش موجود»، وبلا نت بس يقول «انقطع الاتصال».
 * flow: الشاشة والتحميل بردود جاهزة (فيديو، صورة، قصة فيها أكثر من لقطة، قصة منتهية). ما فيش دخول لأي حساب.
 */
@RunWith(AndroidJUnit4::class)
class SnapTest : TestKit("snap") {
    private val brands = listOf("nba", "nfl", "espn", "bleacherreport", "nickelodeon", "mtv", "complex", "ladbible", "dailymail", "foodnetwork")
    private fun relPath(uri: String): String? = c.contentResolver.query(Uri.parse(uri), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    private fun enter(u: String) { val f = see("رابط الفيديو"); f.click(); Thread.sleep(300); f.text = u; dev.pressBack(); Thread.sleep(500)
        // الضغطة بعد قفل الكيبورد أحياناً ما توصلش: نتأكدوا إن الجلب بدا فعلاً (عدّاد في التطبيق) ونعاودوا
        for (i in 0 until 4) { val n = TestHooks.fetches; tap("جلب الفيديو"); val e = System.currentTimeMillis() + 3000
            while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150)
            if (TestHooks.fetches != n) return; note("fetch tap retry $i"); Thread.sleep(500) }
        fail("زر الجلب ما اشتغلش") }
    private fun airplane(on: Boolean) = sh("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
    private fun errOf(u: String): String = runCatching { Engine.forget(); Engine.info(c, u); "" }.exceptionOrNull()?.message ?: ""

    @Test fun real() {
        try {
            fresh()
            // 1) أشكال الروابط اللي تروح للمتصفح المخفي
            for (u in listOf("https://www.snapchat.com/add/nba/2wzhbo4SSiWIG-fd9lWR2wAAgZnFpeXhka2p0AaKgebeUAaKgeYM-AAAAAA?share_id=x&locale=ar-LY",
                    "https://www.snapchat.com/@nba", "https://snapchat.com/add/nba", "https://t.snapchat.com/abcdEFGH", "https://story.snapchat.com/@nba",
                    "https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAYYXpwaXp5bWpsAZ_PjPNV")) assertTrue(u, Snap.handles(u))
            assertFalse(Snap.handles("https://accounts.snapchat.com/accounts/v2/login")); assertFalse(Snap.handles("https://www.youtube.com/watch?v=x"))
            assertEquals("nba", Snap.userOf("https://www.snapchat.com/add/nba/2wzhbo4SSiWIG-fd9lWR2wAAgZnFpeXhka2p0AaKgebeUAaKgeYM-AAAAAA?share_id=x"))

            // 2) حساب عام فيه قصة توا: نجيبوا لقطاته
            var user = ""; var story: Info? = null
            for (b in brands) {
                val t0 = System.currentTimeMillis()
                val r = runCatching { Engine.info(c, "https://www.snapchat.com/add/$b") }
                note("@$b: ${r.getOrNull()?.let { "ok ${it.title} entries=${it.entries.size} image=${it.image}" } ?: Engine.friendly(r.exceptionOrNull()?.message)} in ${System.currentTimeMillis() - t0}ms")
                note("   ${Snap.last}")
                if (r.isSuccess) { user = b; story = r.getOrNull(); break }
            }
            assertNotNull("ولا حساب من الحسابات العامة عنده قصة توا", story)
            val s = story!!
            val first = if (s.playlist) s.entries.first() else null
            val snapPage = first?.url ?: s.url
            note("story: ${s.title} playlist=${s.playlist} entries=${s.entries.map { (if (it.image) "img" else "vid") }} first=..${snapPage.takeLast(12)}")
            val id = Regex("""/@[^/]+/([A-Za-z0-9_-]{20,})""").find(snapPage)?.groupValues?.get(1)
                ?: Snap.wantedId(snapPage)
            assertNotNull("ما لقيناش رقم اللقطة", id)

            // 3) رابط المشاركة زي اللي يطلع من تطبيق سناب: نفس اللقطة، وملفها المباشر
            val share = "https://www.snapchat.com/add/$user/$id?share_id=AbCdEf123&locale=ar-LY"
            val one = Engine.info(c, share)
            val direct = one.imageUrl
            note("share link: ${one.title} image=${one.image} direct=${direct?.take(60)}")
            assertFalse(one.playlist); assertNotNull(direct); assertTrue(direct!!.contains("sc-cdn"))
            assertEquals("الطريق السريع (قائمة القصة من الصفحة): ${Speed.last} ${Snap.last}", 1L, Speed.last["fast"])

            // 3ب) 1.6: القائمة من بيانات الصفحة لازم تحتوي كل اللي يلقاه التنقل لقطة لقطة (الطريقة القديمة)، وآخر لقطة تنجاب على طول
            val fastIds = (if (s.playlist) s.entries.map { it.url.substringAfterLast('/') } else listOf(id)) + Snap.lastAllIds
            Snap.forceWalk = true; Engine.forget()
            val walk = try { runCatching { Engine.info(c, "https://www.snapchat.com/@$user") }.getOrNull() } finally { Snap.forceWalk = false }
            val walkIds = walk?.let { w -> if (w.playlist) w.entries.map { it.url.substringAfterLast('/') } else emptyList() } ?: emptyList()
            note("fast=${fastIds.size} walk=${walkIds.size} missing=${walkIds.filter { it !in fastIds }.size} walkSpeed=${Speed.last}")
            assertTrue("لقطات التنقل كلها في القائمة: ${walkIds.filter { it !in fastIds }}", walkIds.isEmpty() || walkIds.all { it in fastIds })
            // لقطة من آخر القائمة، ولقطة لقاها التنقل بس (قصة مثبتة) لو فيه: الاثنين ينجابوا بالطريق السريع
            val walkOnly = walkIds.lastOrNull()
            for (sid in listOfNotNull(fastIds.lastOrNull().takeIf { fastIds.size > 1 }, walkOnly)) {
                Engine.forget()
                val lastOne = Engine.info(c, "https://www.snapchat.com/add/$user/$sid?share_id=x")
                note("last snap (${fastIds.size}): ${Speed.last}"); assertFalse(lastOne.playlist); assertEquals(1L, Speed.last["fast"])
            }

            // 4) التحميل من الشاشة نفسها: لصق رابط المشاركة ← تحميل ← المكتبة
            ins.runOnMainSync { Queue.jobs.clear(); Library.items.clear() }
            enter(share)
            seek("زر التحميل", 12).click()
            waitLib(1, 240000); val rec = Library.items.first()
            note("downloaded: ${rec.name} ${rec.mime} ${rec.size}B path=${relPath(rec.uri)}")
            assertTrue("الملف صغير: ${rec.size}", rec.size > 30_000)
            if (one.image) assertEquals("Pictures/جالب/", relPath(rec.uri)) else { assertEquals("video/mp4", rec.mime); assertEquals("Movies/جالب/", relPath(rec.uri)) }
            shot("downloaded")

            // 5) لقطة انتهت (رقم ما عادش موجود): سناب يعرض غيرها، وجالب يقول انتهت بدل ما يحمل الغلط
            val ended = errOf("https://www.snapchat.com/add/$user/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA?share_id=x")
            note("ended: $ended → ${Engine.friendly(ended)}"); assertTrue(ended, ended.contains("SNAP:ended"))
            // 6) حساب مش موجود
            val nouser = errOf("https://www.snapchat.com/add/this-user-should-not-exist-xq81")
            note("no user: $nouser → ${Engine.friendly(nouser)}"); assertTrue(nouser, nouser.contains("SNAP:nouser") || nouser.contains("SNAP:nostory"))
            // 7) بلا نت بس: «انقطع الاتصال»
            airplane(true); Thread.sleep(4000)
            val off = errOf(share); note("offline: $off → ${Engine.friendly(off)}")
            assertEquals("انقطع الاتصال بالإنترنت", Engine.friendly(off))
        } finally { runCatching { airplane(false) }; shot("end") }
    }

    @Test fun flow() {
        try {
            // الرفض مش انقطاع نت (هذا اللي كان يطلع في سناب)، ورسائل سناب بالعربي
            assertEquals("رفض الموقع الطلب مؤقتًا. حاول بعد قليل", Engine.friendly("ERROR: [generic] Unable to download webpage: HTTP Error 403: Forbidden (caused by <HTTPError 403>)"))
            assertNotEquals("انقطع الاتصال بالإنترنت", Engine.friendly("ERROR: [generic] Unable to download webpage: HTTP Error 404: Not Found"))
            assertEquals("انقطع الاتصال بالإنترنت", Engine.friendly("ERROR: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"))
            assertEquals("انقطع الاتصال بالإنترنت", Engine.friendly("Snapchat: net::ERR_INTERNET_DISCONNECTED"))
            for (code in listOf("SNAP:ended", "SNAP:nostory", "SNAP:nouser", "SNAP:timeout")) {
                val f = Engine.friendly(code); note("$code → $f"); assertFalse(f, Regex("[A-Za-z]{3,}").containsMatchIn(f))
            }
            fresh()
            val share = "https://www.snapchat.com/add/brand/2wzhbo4SSiWIG-fd9lWR2wAAgZnFpeXhka2p0AaKgebeUAaKgeYM-AAAAAA?share_id=x"
            // 1) لقطة فيديو: تتحمل ملفها المباشر (هني من الخادم المحلي) فيديو في ألبوم جالب
            Snap.hook = { u -> Info(u, "قصة brand", null, 0, "snapchat", listOf(Quality(1280, 0)), 0, false, imageUrl = "$srv/clip.mp4?snap=1") }
            enter(share); seek("زر التحميل").click(); shot("video-preview")
            waitLib(1); val v = Library.items.first(); note("video: ${v.name} ${v.mime} ${v.size}B ${relPath(v.uri)}")
            assertEquals("video/mp4", v.mime); assertTrue(v.name.startsWith("قصة brand"))
            // 2) لقطة صورة: ألبوم الصور
            Snap.hook = { u -> Info(u, "قصة brand", "$srv/photo.jpg", 0, "snapchat", emptyList(), 0, false, image = true, imageUrl = "$srv/photo.jpg?snap=2", imageW = 1440, imageH = 1800) }
            onMain { it.tab = 0 }; Thread.sleep(500); find("مسح", 1500)?.click(); enter(share)
            see("هذا المنشور صورة", 30000); seek("تحميل الصورة").click()
            waitLib(2); val p = Library.items.first(); note("photo: ${p.name} ${p.mime} ${relPath(p.uri)}"); assertTrue(p.image); assertEquals("Pictures/جالب/", relPath(p.uri))
            // 3) رابط حساب: القصة فيها أكثر من لقطة، تختار منها
            Snap.hook = { u -> Info(u, "قصة brand (3)", null, 0, "snapchat", emptyList(), 0, false, playlist = true, entries = listOf(
                Entry("https://www.snapchat.com/@brand/AAAAAAAAAAAAAAAAAAAAAAAAA1", "فيديو 1 · brand", 0, imageUrl = "$srv/clip.mp4?s=1"),
                Entry("https://www.snapchat.com/@brand/AAAAAAAAAAAAAAAAAAAAAAAAA2", "صورة 2 · brand", 0, image = true, thumb = "$srv/photo.jpg", imageUrl = "$srv/photo.jpg?s=2"),
                Entry("https://www.snapchat.com/@brand/AAAAAAAAAAAAAAAAAAAAAAAAA3", "فيديو 3 · brand", 0, imageUrl = "$srv/clip.mp4?s=3"))) }
            onMain { it.tab = 0 }; Thread.sleep(500); find("مسح", 1500)?.click(); enter("https://www.snapchat.com/add/brand")
            seek("اخترت 3 من 3"); shot("story-picker")
            seek("مقطع 3").click(); Thread.sleep(400); seek("اخترت 2 من 3"); seek("زر التحميل").click()
            until(120000, "القصة ما كملتش") { Queue.jobs.count { it.state == St.DONE } >= 4 }
            val kinds = Queue.jobs.filter { it.state == St.DONE }.map { it.kind }; note("done kinds: $kinds")
            // 4) قصة انتهت: رسالة عربية واضحة
            Snap.hook = { throw RuntimeException("SNAP:ended") }
            onMain { it.tab = 0 }; Thread.sleep(500); find("مسح", 1500)?.click(); enter(share)
            see("انتهت هذه القصة", 30000); assertTrue(gone("انقطع الاتصال", 1000)); shot("ended")
        } finally { Snap.hook = null; shot("end") }
    }
}
