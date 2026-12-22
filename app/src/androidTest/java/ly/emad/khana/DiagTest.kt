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
        for (n in names) {
            val b = tc.assets.open("diag/$n").use { BitmapFactory.decodeStream(it) }.copy(Bitmap.Config.ARGB_8888, false)
            val f = File(c.cacheDir, n); tc.assets.open("diag/$n").use { i -> f.outputStream().use { i.copyTo(it) } }
            val g = grey(b); val bb = bin(b)
            note("== $n ${b.width}x${b.height}")
            val L = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE; val B = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            runCatching { note("  bmp      : " + run(ae, L) { it.setImage(b) }) }.onFailure { note("  bmp ! $it") }
            runCatching { note("  grey8    : " + run(ae, L) { it.setImage(g, b.width, b.height, 1, b.width) }) }.onFailure { note("  grey8 ! $it") }
            runCatching { note("  binary   : " + run(ae, L) { it.setImage(bb) }) }.onFailure { note("  binary ! $it") }
            runCatching { note("  file     : " + run(ae, L) { it.setImage(f) }) }.onFailure { note("  file ! $it") }
            runCatching { note("  ara only : " + run(ar, L) { it.setImage(b) }) }.onFailure { note("  ara ! $it") }
            runCatching { note("  ara grey8: " + run(ar, L) { it.setImage(g, b.width, b.height, 1, b.width) }) }.onFailure { note("  arag ! $it") }
            runCatching { note("  no dpi   : " + run(nd, L) { it.setImage(b) }) }.onFailure { note("  nodpi ! $it") }
            runCatching { note("  block    : " + run(ae, B) { it.setImage(b) }) }.onFailure { note("  block ! $it") }
        }
        ae.recycle(); ar.recycle(); nd.recycle()
    }
}
