package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** كلمة مقروية من الصفحة، والحروف (للأرقام واللاتيني) بحدود كل حرف. */
class OWord(val text: String, val box: RectF, val conf: Float)
class OSym(val ch: String, val box: RectF, val conf: Float)
class OLine(val box: RectF, val words: MutableList<OWord> = ArrayList())
class OPage(val lines: List<OLine>, val syms: List<OSym>)

/** قراية نصوص الصفحة داخل التلفون (Tesseract بالعربي والإنجليزي). */
object Ocr {
    private var api: TessBaseAPI? = null

    @Synchronized private fun api(c: Context): TessBaseAPI = api ?: TessBaseAPI().also { a ->
        val dir = File(c.filesDir, "ocr/tessdata").apply { mkdirs() }
        for (l in listOf("ara", "eng")) {
            val f = File(dir, "$l.traineddata")
            if (!f.exists() || f.length() < 1000) { val t = File(dir, "$l.tmp"); c.assets.open("tessdata/$l.traineddata").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) }
        }
        check(a.init(dir.parentFile!!.path, "ara+eng", TessBaseAPI.OEM_LSTM_ONLY)) { "ما قدرناش نشغّلوا قارئ النصوص" }
        a.setVariable("preserve_interword_spaces", "1")
        api = a
    }

    private fun rf(r: Rect, k: Float) = RectF(r.left / k, r.top / k, r.right / k, r.bottom / k)

    /** يقرا الصفحة. الصور الصغيرة نكبّروها قبل القراية باش الحروف تطلع واضحة. */
    @Synchronized fun read(c: Context, page: Bitmap, sparse: Boolean = false): OPage {
        val a = api(c)
        val k = if (page.width < 1400) 1400f / page.width else 1f
        val img = if (k > 1f) Bitmap.createScaledBitmap(page, (page.width * k).toInt(), (page.height * k).toInt(), true) else page
        a.pageSegMode = if (sparse) TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT else TessBaseAPI.PageSegMode.PSM_AUTO
        a.setImage(img); a.utF8Text
        val lines = ArrayList<OLine>(); val words = ArrayList<OWord>(); val syms = ArrayList<OSym>()
        a.resultIterator?.let { it ->
            val lv = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE; it.begin()
            do { val r = it.getBoundingRect(lv); if (r.width() > 0) lines.add(OLine(rf(r, k))) } while (it.next(lv))
            it.delete()
        }
        a.resultIterator?.let { it ->
            val lv = TessBaseAPI.PageIteratorLevel.RIL_WORD; it.begin()
            do { val s = it.getUTF8Text(lv)?.trim(); if (!s.isNullOrEmpty()) words.add(OWord(s, rf(it.getBoundingRect(lv), k), it.confidence(lv))) } while (it.next(lv))
            it.delete()
        }
        a.resultIterator?.let { it ->
            val lv = TessBaseAPI.PageIteratorLevel.RIL_SYMBOL; it.begin()
            do {
                val s = it.getUTF8Text(lv)?.trim()
                if (!s.isNullOrEmpty() && s.length == 1 && s[0].code < 0x0600) syms.add(OSym(s, rf(it.getBoundingRect(lv), k), it.confidence(lv)))
            } while (it.next(lv))
            it.delete()
        }
        a.clear(); if (img !== page) img.recycle()
        // كل كلمة لسطرها: السطر اللي فيه نص الكلمة، ولو ما فيش نديروا سطر جديد
        for (w in words) {
            val l = lines.filter { w.box.cy() >= it.box.top && w.box.cy() <= it.box.bottom && w.box.cx() >= it.box.left - 2 && w.box.cx() <= it.box.right + 2 }
                .minByOrNull { it.box.height() } ?: OLine(RectF(w.box)).also { lines.add(it) }
            l.words.add(w)
        }
        return OPage(lines.filter { it.words.isNotEmpty() }.sortedBy { it.box.top }, syms)
    }

    /** قراية سريعة لنص مستطيل واحد (للتأكد بعد الكتابة، وفي الاختبارات). */
    @Synchronized fun line(c: Context, b: Bitmap): Pair<String, Float> {
        val a = api(c); val k = if (b.height < 60) 60f / b.height else 1f
        val img = if (k > 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
        a.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
        a.setImage(img); val t = a.utF8Text?.trim() ?: ""; val conf = a.meanConfidence().toFloat()
        a.clear(); if (img !== b) img.recycle()
        return t to conf
    }
}
