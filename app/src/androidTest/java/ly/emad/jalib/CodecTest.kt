package ly.emad.jalib

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * جالب 1.7: كل فيديو من جالب يترفع لتيك توك وغيره. الملفات من خادم الاختبار (media.sh):
 * vp9.mp4 (VP9 داخل mp4 بـ 1080×1920، زي ريلات إنستغرام الجديدة اللي رفضها تيك توك)، opus.webm (VP9 وصوت Opus)،
 * hevc.mp4 (H.265: يبقى زي ما هو)، clip.mp4 (H.264: يبقى زي ما هو).
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class CodecTest : TestKit("codec") {
    private fun get(name: String): File = File(c.cacheDir, "t-$name").also { f ->
        java.net.URL("$srv/$name").openStream().use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun info(f: File) = Fix.probe(c, Uri.fromFile(f))!!

    @Test fun t01_probe() {
        val v = info(get("vp9.mp4")); note("vp9: $v ${v.tag()}"); assertFalse(v.ok); assertTrue(v.tag().startsWith("bad:VP9 · 1080×1920"))
        val w = info(get("opus.webm")); note("webm: $w ${w.tag()}"); assertFalse(w.videoOk); assertFalse(w.audioOk)
        val h = info(get("hevc.mp4")); note("hevc: $h"); assertTrue(h.ok)
        val a = info(get("clip.mp4")); note("h264: $a"); assertTrue(a.ok); assertEquals("ok:H.264 · 640×360", a.tag())
    }

    @Test fun t02_hardware() {
        val src = get("vp9.mp4"); val out = File(c.cacheDir, "t-hw.mp4")
        val t0 = System.currentTimeMillis()
        val e = Fix.convert(c, Uri.fromFile(src), out, info(src)) { }
        val ms = System.currentTimeMillis() - t0
        val o = info(out); note("hardware: err=$e way=${Fix.last} ${ms}ms -> $o size=${out.length()}")
        assertNull(e); assertEquals("hardware", Fix.last); assertTrue(o.ok)
        assertEquals("video/avc", o.video); assertEquals("audio/mp4a-latm", o.audio)
        assertEquals(1080, o.w); assertEquals(1920, o.h)
        assertTrue("المدة تغيّرت ${o.durUs}", kotlin.math.abs(o.durUs - 8_000_000) < 500_000)
    }

    @Test fun t03_software() {
        val src = get("opus.webm"); val out = File(c.cacheDir, "t-sw.mp4")
        Fix.forceSoftware = true
        try {
            val e = Fix.convert(c, Uri.fromFile(src), out, info(src)) { }
            val o = info(out); note("software: err=$e way=${Fix.last} -> $o")
            assertNull(e); assertEquals("software", Fix.last); assertEquals("video/avc", o.video); assertEquals("audio/mp4a-latm", o.audio)
        } finally { Fix.forceSoftware = false }
    }

    @Test fun t04_downloadConverts() {
        fresh()
        Queue.add(c, Job(url = "$srv/vp9.mp4", title = "ريل VP9", site = "web", kind = Kind.VIDEO)); waitLib(1)
        val r = Library.items.first(); note("downloaded: ${r.name} ${r.vc} ${r.mime}")
        until(5000, "ما تفحصش") { Library.items.first().vc.isNotBlank() }
        assertTrue("ما تحولش: ${Library.items.first().vc}", Library.items.first().vc.startsWith("ok:H.264"))
        val o = Fix.probe(c, Uri.parse(r.uri))!!; assertEquals("video/avc", o.video); assertEquals(1080, o.w)
        // H.265 يبقى زي ما هو (بلا تحويل)
        Queue.add(c, Job(url = "$srv/hevc.mp4", title = "H265", site = "web", kind = Kind.VIDEO)); waitLib(2)
        until(5000, "ما تفحصش") { Library.items.first().vc.isNotBlank() }
        val h = Library.items.first(); note("hevc: ${h.vc} size=${h.size}"); assertTrue(h.vc.startsWith("ok:H.265"))
        // webm بصوت Opus يطلع mp4 بـ H.264 وAAC
        Queue.add(c, Job(url = "$srv/opus.webm", title = "webm", site = "web", kind = Kind.VIDEO)); waitLib(3)
        until(5000, "ما تفحصش") { Library.items.first().vc.isNotBlank() }
        val w = Library.items.first(); note("webm: ${w.name} ${w.vc}"); assertTrue(w.vc.startsWith("ok:H.264")); assertTrue(w.name.endsWith(".mp4"))
        onMain { it.tab = 2 }; Thread.sleep(1500); shot("library-ok")
    }

    /** فيديو قديم VP9 في المكتبة (من 1.6): البنر فوق يعدّه، «إصلاح الكل» تحت يحوله، والأصلي ينمسح بعد ما الجديد يكمل. */
    @Test fun t05_repairLibrary() {
        fresh(); ins.runOnMainSync { Fix.state = Fix.St.Idle }
        val f = get("vp9.mp4"); val old = Library.publish(c, f, Job(url = "x", title = "ريل قديم", site = "instagram", kind = Kind.VIDEO))
        onMain { it.tab = 2 }
        see("قد لا يقبله تيك توك", 15000); shot("banner")
        see("قد لا يُرفع إلى تيك توك"); tap("إصلاح الكل (1)")
        see("تم إصلاح 1", 120000); shot("repaired")
        val r = Library.items.first { it.title == "ريل قديم" }; note("after: ${r.uri} ${r.vc}")
        assertTrue(r.vc.startsWith("ok:H.264 · 1080×1920")); assertNotEquals(old.uri, r.uri)
        assertNull("القديم مازال في المعرض", runCatching { c.contentResolver.openFileDescriptor(Uri.parse(old.uri), "r")?.use { } ; "still" }.getOrNull())
        assertEquals("video/avc", Fix.probe(c, Uri.parse(r.uri))!!.video)
        assertTrue(gone("قد لا يقبله تيك توك", 10000))
    }

    @Test fun t06_hiddenRepair() {
        fresh(); ins.runOnMainSync { Prefs.saveHideVideos(true) }
        try {
            val r0 = Library.publish(c, get("vp9.mp4"), Job(url = "x", title = "مخفي", site = "instagram", kind = Kind.VIDEO)); assertTrue(r0.hidden)
            Fix.scan(c).join(); until(5000, "ما تفحصش") { Library.items.first().vc.startsWith("bad:") }
            ins.runOnMainSync { Fix.repair(c, Fix.bad()) }
            until(120000, "ما كملش") { Fix.state is Fix.St.Done }
            val r = Library.items.first(); note("hidden after: ${r.uri} ${r.vc} ${Fix.state}")
            assertTrue(r.hidden); assertTrue(r.vc.startsWith("ok:H.264")); assertTrue(File(Uri.parse(r.uri).path!!).exists())
            assertEquals(1, Library.hiddenDir(c).listFiles()!!.count { it.extension == "mp4" })
        } finally { ins.runOnMainSync { Prefs.saveHideVideos(false) } }
    }

    @Test fun t07_cancelKeepsOriginal() {
        fresh()
        val old = Library.publish(c, get("vp9.mp4"), Job(url = "x", title = "يتلغى", site = "instagram", kind = Kind.VIDEO))
        Fix.scan(c).join(); until(5000, "ما تفحصش") { Library.items.first().vc.startsWith("bad:") }
        ins.runOnMainSync { Fix.repair(c, Fix.bad()) }
        until(20000, "ما بداش") { Fix.state is Fix.St.Busy }
        Fix.cancel(); until(30000, "ما وقفش") { Fix.state is Fix.St.Done }
        val st = Fix.state as Fix.St.Done; note("cancel: $st")
        assertEquals(Fix.CANCELLED, st.msg)
        val r = Library.items.first(); assertEquals(old.uri, r.uri); assertTrue(r.vc.startsWith("bad:"))
        c.contentResolver.openFileDescriptor(Uri.parse(old.uri), "r")!!.use { assertEquals(old.size, it.statSize) }
    }

    @Test fun t08_selection() {
        // اختيار الصيغة: H.264/H.265 أول لما الجودة فيها نسخة متوافقة، وبلاش لما ما فيهاش (يتحول بعد التحميل)
        val p = Engine.select(1080, true); val n = Engine.select(1440, false)
        note("pref: $p\nnone: $n")
        assertTrue(p.startsWith("bv*[height>=1000][height<1400][vcodec~='^(avc|h264|hev|hvc|h265)']+ba[acodec^=mp4a]"))
        assertTrue(p.contains("b[height>=?1000][height<?1400][vcodec^=?avc][acodec!=?none]"))
        assertFalse(n.contains("avc")); assertTrue(n.startsWith("bv*[height>=1400][height<2000]"))
        assertEquals("bv*+ba/b", Engine.select(0, false))
    }
}
