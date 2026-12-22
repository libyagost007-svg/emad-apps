package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** تشخيص: نفس قطع السطور بإعدادات مختلفة للقارئ، باش نعرفوا علاش يرجع فاضي. ما يطيحش أبداً. */
@RunWith(AndroidJUnit4::class)
class DiagTest {
    @Test fun diag() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val tc = InstrumentationRegistry.getInstrumentation().context
        val out = File(c.getExternalFilesDir(null), "diag").apply { deleteRecursively(); mkdirs() }
        val log = StringBuilder()
        fun note(s: String) { log.append(s).append('\n'); File(out, "diag.txt").writeText(log.toString()) }
        val td = File(c.filesDir, "diagocr/tessdata").apply { mkdirs() }
        for (l in listOf("ara", "eng")) c.assets.open("tessdata/$l.traineddata").use { i -> File(td, "$l.traineddata").outputStream().use { i.copyTo(it) } }
        fun api(lang: String, dpi: Boolean) = TessBaseAPI().also { a -> a.init(td.parentFile!!.path, lang, TessBaseAPI.OEM_LSTM_ONLY); a.setVariable("preserve_interword_spaces", "1"); if (dpi) a.setVariable("user_defined_dpi", "300") }
        val ae = api("ara+eng", true); val ar = api("ara", true); val nd = api("ara+eng", false)
        note("abi=" + android.os.Build.SUPPORTED_ABIS.joinToString())
        fun grey(b: Bitmap): ByteArray { val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); return ByteArray(w * h) { val p = px[it]; (((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000).toByte() } }
        fun bin(b: Bitmap): Bitmap { val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); for (i in px.indices) { val v = ((px[i] shr 16 and 255) + (px[i] shr 8 and 255) + (px[i] and 255)) / 3; px[i] = if (v < 150) 0xFF000000.toInt() else -1 }; return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888) }
        fun run(a: TessBaseAPI, psm: Int, set: (TessBaseAPI) -> Unit): String { a.pageSegMode = psm; set(a); val t = a.utF8Text?.replace('\n', ' ')?.trim() ?: "∅"; val m = a.meanConfidence(); a.clear(); return "$t ($m)" }
        val names = tc.assets.list("diag")!!.sorted()
        val bands = names.map { n -> n to tc.assets.open("diag/$n").use { BitmapFactory.decodeStream(it) }.copy(Bitmap.Config.ARGB_8888, false) }
        val L = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
        fun words(a: TessBaseAPI, b: Bitmap) = runCatching { val (w, _) = Ocr.pass(a, b, 1f, L); w.joinToString(" ") { "${it.text}(${it.conf.toInt()})" } + "  ‖raw: " + Ocr.lastRaw.replace('\n', ' ').trim() }.getOrElse { "! $it" }
        note("--- A: قارئ جديد، نفس طريقة التطبيق (كلمات بالمؤشر)")
        for ((n, b) in bands) note("  $n: " + words(ae, b))
        note("--- B: القارئ المشترك بعد قراية صفحة كاملة")
        val page = tc.assets.open("form_naskh.png").use { BitmapFactory.decodeStream(it) }.copy(Bitmap.Config.ARGB_8888, false)
        runCatching { Ocr.read(c, page) }.onFailure { note("read ! $it") }
        val sh = Ocr.shared(c)
        for ((n, b) in bands) note("  $n: " + words(sh, b))
        note("--- C: utF8Text بس على القارئ المشترك")
        for ((n, b) in bands) { sh.pageSegMode = L; sh.setImage(b); note("  $n: " + (sh.utF8Text ?: "∅").replace('\n', ' ')); sh.clear() }
        ae.recycle(); ar.recycle(); nd.recycle()
    }
}
