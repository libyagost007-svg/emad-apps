package ly.emad.jalib

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import org.junit.Assert.*
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** أدوات اختبار «إضافة موسيقى إلى الصورة» (1.6): صور وأصوات تتولد في الاختبار نفسه، من غير أي حساب. */
open class MusicKit(dirName: String) : TestKit(dirName) {
    val files = File(c.getExternalFilesDir(null), "mix-test").apply { deleteRecursively(); mkdirs() }

    fun photo(name: String, w: Int, h: Int, png: Boolean = false, col: Int = Color.rgb(26, 71, 160)): Rec {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val cv = Canvas(b)
        cv.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), col, Color.WHITE, Shader.TileMode.CLAMP) })
        cv.drawCircle(w / 2f, h / 2f, minOf(w, h) / 4f, Paint().apply { color = Color.rgb(15, 37, 71) })
        val f = File(files, name + if (png) ".png" else ".jpg")
        f.outputStream().use { b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }
        b.recycle()
        return Rec(title = name, site = "instagram", audio = false, uri = Uri.fromFile(f).toString(), size = f.length(), duration = 0,
            mime = if (png) "image/png" else "image/jpeg", name = f.name)
    }

    /** ملف صوت WAV بنغمة ثابتة (يقراه المحرك وأندرويد زي أي أغنية). */
    fun tone(name: String, seconds: Int, hz: Double = 440.0): Rec {
        val rate = 22050; val n = rate * seconds
        val f = File(files, "$name.wav")
        java.io.DataOutputStream(f.outputStream().buffered()).use { o ->
            fun i32(v: Int) { o.write(v and 255); o.write(v shr 8 and 255); o.write(v shr 16 and 255); o.write(v shr 24 and 255) }
            fun i16(v: Int) { o.write(v and 255); o.write(v shr 8 and 255) }
            o.writeBytes("RIFF"); i32(36 + n * 2); o.writeBytes("WAVE"); o.writeBytes("fmt "); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
            o.writeBytes("data"); i32(n * 2)
            for (k in 0 until n) i16((sin(2 * PI * hz * k / rate) * 9000).toInt())
        }
        return Rec(title = name, site = "local", audio = true, uri = Uri.fromFile(f).toString(), size = f.length(), duration = seconds, mime = "audio/wav", name = f.name)
    }

    fun junk(name: String): Rec {
        val f = File(files, "$name.mp3"); f.writeBytes(ByteArray(40_000) { (it * 31 % 251).toByte() })
        return Rec(title = name, site = "local", audio = true, uri = Uri.fromFile(f).toString(), size = f.length(), duration = 0, mime = "audio/mpeg", name = f.name)
    }

    fun addToLibrary(vararg r: Rec) = ins.runOnMainSync { r.reversed().forEach { Library.items.add(0, it) }; Library.save() }

    data class Meta(val w: Int, val h: Int, val ms: Long, val video: Boolean, val audio: Boolean)
    fun meta(r: Rec): Meta {
        val m = MediaMetadataRetriever()
        try {
            m.setDataSource(c, Uri.parse(r.uri))
            fun k(x: Int) = m.extractMetadata(x)
            return Meta(k(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0, k(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0,
                k(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0, k(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes", k(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        } finally { m.release() }
    }

    fun openMix(vararg p: Rec) { onMain { it.mixPhotos = p.toList(); it.page = null }; Thread.sleep(300); onMain { it.page = "mix" }; see("إضافة موسيقى إلى الصورة"); Thread.sleep(700) }

    /** يضغط زرًا ويستنى النتيجة، ويرجع السجل الجديد في المكتبة. */
    fun make(button: String, ms: Long = 120_000): Rec {
        val before = Library.items.map { it.id }.toSet()
        ins.runOnMainSync { Mix.state = Mix.St.Idle }
        tapExact(button)
        until(ms, "ما خلصش «$button»: ${Mix.state}") { Mix.state is Mix.St.Done || Mix.state is Mix.St.Failed }
        val s = Mix.state
        if (s is Mix.St.Failed) { shot("failed"); fail("«$button» فشل: ${s.msg}") }
        val r = (s as Mix.St.Done).rec
        assertFalse("سجل جديد", r.id in before)
        assertEquals("أول المكتبة", r.id, Library.items.first().id)
        return r
    }

    fun near(what: String, wantMs: Long, gotMs: Long, tol: Long = 700) = assertTrue("$what: المتوقع $wantMs م.ث، الناتج $gotMs", kotlin.math.abs(wantMs - gotMs) <= tol)

    /** ضغطة على نص مطابق بالضبط («15 ث» مش «الفيديو: 15 ثانية»). */
    fun tapExact(t: String, ms: Long = 15_000) {
        val e = System.currentTimeMillis() + ms
        while (true) {
            val o = (dev.findObjects(androidx.test.uiautomator.By.text(t)) + dev.findObjects(androidx.test.uiautomator.By.desc(t))).firstOrNull { onScreen(it) }
            if (o != null) { runCatching { o.click() }.onFailure { Thread.sleep(400); return tapExact(t, 3000) }; return }
            if (System.currentTimeMillis() > e) { shot("missing-exact"); note("SCREEN: " + screenText()); fail("لم يظهر بالضبط: $t") }
            Thread.sleep(250)
        }
    }

    fun pickLib(title: String) { tapExact("من مكتبة جالب"); Thread.sleep(400); tapExact(title); until(15_000, "ما انقراش الصوت $title") { find("الصوت: $title", 300) != null || find(Mix.BAD_FILE, 300) != null } }
}
