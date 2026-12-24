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
    internal fun shared(c: Context) = api(c)
    /** آخر قراية كاملة (للاختبارات والتشخيص). */
    @Volatile var last = ""

    @Synchronized private fun api(c: Context): TessBaseAPI = api ?: TessBaseAPI().also { a ->
        val dir = File(c.filesDir, "ocr/tessdata").apply { mkdirs() }
        for (l in listOf("ara", "eng")) {
            val f = File(dir, "$l.traineddata")
            if (!f.exists() || f.length() < 1000) { val t = File(dir, "$l.tmp"); c.assets.open("tessdata/$l.traineddata").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) }
        }
        check(a.init(dir.parentFile!!.path, "ara+eng", TessBaseAPI.OEM_LSTM_ONLY)) { "تعذّر تشغيل قارئ النصوص" }
        a.setVariable("preserve_interword_spaces", "1")
        a.setVariable("user_defined_dpi", "300")
        api = a
    }

    private fun rf(r: Rect, k: Float) = RectF(r.left / k, r.top / k, r.right / k, r.bottom / k)

    /**
     * نجهزوا الصفحة للقراية: نسوّوا الإضاءة، ونخففوا التشويش، ونشيلوا السطور (المنقطة والمتصلة وحدود الجداول)
     * لأنها تلخبط القارئ وتخليه يدمج سطرين ويضيّع خانات. الصورة الأصلية ما تتلمسش، هذي بس للقراية.
     */
    fun prepare(page: Bitmap): Bitmap {
        val p = Px(page); val w = p.w; val h = p.h; val n = w * h
        val g = IntArray(n) { lum(p.px[it]) }
        // الورقة: أفتح لون في مربعات 32، وبعدين كل بكسل نقسموه عليها
        val B = 32; val gw = (w + B - 1) / B; val gh = (h + B - 1) / B; val bg = IntArray(gw * gh)
        for (by in 0 until gh) for (bx in 0 until gw) {
            val hist = IntArray(256); var cnt = 0
            for (y in by * B until minOf(h, by * B + B) step 2) for (x in bx * B until minOf(w, bx * B + B) step 2) { hist[g[y * w + x]]++; cnt++ }
            var acc = 0; var v = 255; while (v > 0) { acc += hist[v]; if (acc > cnt / 10) break; v-- } // أفتح 10%
            bg[by * gw + bx] = maxOf(v, 60)
        }
        val o = IntArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val fx = (x.toFloat() / B - .5f).coerceIn(0f, gw - 1f); val fy = (y.toFloat() / B - .5f).coerceIn(0f, gh - 1f)
            val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = minOf(gw - 1, x0 + 1); val y1 = minOf(gh - 1, y0 + 1); val ax = fx - x0; val ay = fy - y0
            val b = (bg[y0 * gw + x0] * (1 - ax) + bg[y0 * gw + x1] * ax) * (1 - ay) + (bg[y1 * gw + x0] * (1 - ax) + bg[y1 * gw + x1] * ax) * ay
            o[y * w + x] = (g[y * w + x] * 255f / b).toInt().coerceIn(0, 255)
        }
        // تشويش (ورقة متصوّرة): متوسط 3×3
        var nsum = 0.0; var nn = 0
        for (y in 1 until h - 1 step 7) for (x in 1 until w - 1 step 7) { val v = o[y * w + x]; val v2 = o[y * w + x + 1]; if (v > 200 && v2 > 200) { val d = v - v2; nsum += d * d; nn++ } }
        if (nn > 0 && Math.sqrt(nsum / nn) > 6) {
            val t = o.copyOf()
            for (y in 1 until h - 1) for (x in 1 until w - 1) { var sum = 0; for (dy in -1..1) for (dx in -1..1) sum += t[(y + dy) * w + x + dx]; o[y * w + x] = sum / 9 }
        }
        val ink = BooleanArray(n) { o[it] < 170 }
        val kill = BooleanArray(n)
        fun dens(r: Int, x0: Int, x1: Int): Float { if (r < 0 || r >= h) return 0f; var c = 0; for (x in x0..x1) if (ink[r * w + x]) c++; return c.toFloat() / (x1 - x0 + 1) }
        // شريط رقيق: صفوف فيها حبر كثيف على طول المدى، وفوقه وتحته فاضي (الحروف أطول من هكي)
        fun band(y: Int, x0: Int, x1: Int): IntArray? {
            if (dens(y, x0, x1) < .2f) return null
            var t = y; var bt = y
            while (t - 1 >= 0 && dens(t - 1, x0, x1) >= .2f && y - t < 8) t--
            while (bt + 1 < h && dens(bt + 1, x0, x1) >= .2f && bt - y < 8) bt++
            if (bt - t + 1 > 6) return null
            if (dens(t - 2, x0, x1) > .08f || dens(bt + 2, x0, x1) > .08f) return null
            return intArrayOf(t, bt)
        }
        fun wipe(r: IntArray, x0: Int, x1: Int) { for (yy in r[0] - 2..r[1] + 2) if (yy in 0 until h) for (xx in maxOf(0, x0 - 1)..minOf(w - 1, x1 + 1)) kill[yy * w + xx] = true }
        val longH = maxOf(120, w / 6); val longV = maxOf(80, h / 14)
        val done = HashSet<Long>()
        for (y in 0 until h) {
            val chain = ArrayList<IntArray>(); var last = -100
            fun flush() {
                if (chain.size >= 6 && chain.last()[1] - chain.first()[0] > 120 && !done.contains(y.toLong() * 100000 + chain.first()[0])) {
                    val x0 = chain.first()[0]; val x1 = chain.last()[1]
                    band(y, x0, x1)?.let { r -> wipe(r, x0, x1); for (yy in r[0]..r[1]) done.add(yy.toLong() * 100000 + x0) }
                }
                chain.clear()
            }
            var x = 0
            while (x < w) {
                if (!ink[y * w + x]) { x++; continue }
                var e = x; while (e + 1 < w && ink[y * w + e + 1]) e++
                val len = e - x + 1
                if (len >= longH) band(y, x, e)?.let { r -> wipe(r, x, e) }
                if (len <= 30) { if (x - last > 30 || chain.isEmpty()) flush(); chain.add(intArrayOf(x, e)); last = e } else flush()
                x = e + 1
            }
            flush()
        }
        // حدود جداول عمودية
        for (x in 0 until w) { var y = 0; while (y < h) { if (!ink[y * w + x]) { y++; continue }; var e = y; while (e + 1 < h && ink[(e + 1) * w + x]) e++
            if (e - y + 1 >= longV) for (yy in maxOf(0, y - 1)..minOf(h - 1, e + 1)) for (xx in maxOf(0, x - 1)..minOf(w - 1, x + 1)) kill[yy * w + xx] = true
            y = e + 1 } }
        val px = IntArray(n) { val v = if (kill[it] || o[it] > 215) 255 else o[it]; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** آخر نص خام رجّعه القارئ (للتشخيص). */
    @Volatile var lastRaw = ""

    private fun iterate(a: TessBaseAPI, k: Float, words: MutableList<OWord>, syms: MutableList<OSym>) {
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
    }

    internal fun pass(a: TessBaseAPI, img: Bitmap, k: Float, mode: Int): Pair<List<OWord>, List<OSym>> {
        a.pageSegMode = mode
        a.setImage(img); val raw = a.utF8Text ?: ""; lastRaw = raw
        val words = ArrayList<OWord>(); val syms = ArrayList<OSym>()
        iterate(a, k, words, syms)
        // لو النص الخام فيه كلام والكلمات طلعت فاضية: نعاودوا مرة ثانية من الأول
        if (words.isEmpty() && raw.any { it.isLetterOrDigit() }) {
            a.clear(); a.pageSegMode = mode; a.setImage(img); a.utF8Text
            iterate(a, k, words, syms)
        }
        a.clear()
        return words to syms
    }

    /** قطعة من الصورة بحاشية بيضاء حواليها (القارئ يقرا أحسن لما الكلام ما يلمسش الحافة). */
    private const val PAD = 24
    private fun padded(img: Bitmap, l: Int, t: Int, r: Int, b: Int): Bitmap {
        val o = Bitmap.createBitmap(r - l + PAD * 2, b - t + PAD * 2, Bitmap.Config.ARGB_8888); o.eraseColor(android.graphics.Color.WHITE)
        android.graphics.Canvas(o).drawBitmap(img, android.graphics.Rect(l, t, r, b), android.graphics.Rect(PAD, PAD, PAD + r - l, PAD + b - t), null); return o
    }
    @Volatile var dumpDir: java.io.File? = null

    /** صفوف الحبر (من مجموع الحبر في كل صف بكسلات)، وكل صف يتقرا سطر واحد. */
    private fun rows(a: TessBaseAPI, img: Bitmap, k: Float): Pair<List<OWord>, List<OSym>> {
        val w = img.width; val h = img.height; val px = IntArray(w * h); img.getPixels(px, 0, w, 0, 0, w, h)
        val cnt = IntArray(h); val minX = IntArray(h) { w }; val maxX = IntArray(h)
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] and 0xFF) < 140) { cnt[y]++; if (x < minX[y]) minX[y] = x; if (x > maxX[y]) maxX[y] = x }
        val bands = ArrayList<IntArray>(); var y = 0
        while (y < h) {
            if (cnt[y] < 2) { y++; continue }
            var e = y; var gap = 0
            while (e + 1 < h && (cnt[e + 1] >= 2 || gap < 3)) { e++; if (cnt[e] < 2) gap++ else gap = 0 }
            e -= gap
            if (e - y + 1 in 10..170) { var l = w; var r = 0; for (yy in y..e) { l = minOf(l, minX[yy]); r = maxOf(r, maxX[yy]) }; if (r > l) bands += intArrayOf(maxOf(0, l - 8), maxOf(0, y - 6), minOf(w, r + 9), minOf(h, e + 7)) }
            y = e + 1
        }
        val ws = ArrayList<OWord>(); val ss = ArrayList<OSym>()
        for ((bi, b) in bands.take(80).withIndex()) {
            val crop = padded(img, b[0], b[1], b[2], b[3])
            var (cw, cs) = pass(a, crop, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            if (cw.none { it.conf >= 45 }) { val (bw, bs) = pass(a, crop, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK); if (bw.sumOf { it.conf.toDouble() } > cw.sumOf { it.conf.toDouble() }) { cw = bw; cs = bs } }
            // لو لسه فاضي: نجربوا نفس القطعة أكبر ومحوّلة أبيض وأسود
            if (cw.none { it.conf >= 45 }) {
                val big = Bitmap.createScaledBitmap(crop, crop.width * 3 / 2, crop.height * 3 / 2, true)
                val bp = IntArray(big.width * big.height); big.getPixels(bp, 0, big.width, 0, 0, big.width, big.height)
                for (i in bp.indices) bp[i] = if ((bp[i] and 0xFF) < 160) 0xFF000000.toInt() else -1
                big.setPixels(bp, 0, big.width, 0, 0, big.width, big.height)
                val (gw, gs) = pass(a, big, 1.5f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE); big.recycle()
                if (gw.sumOf { it.conf.toDouble() } > cw.sumOf { it.conf.toDouble() }) { cw = gw; cs = gs }
            }
            dumpDir?.let { d -> runCatching { java.io.File(d, "band_$bi.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }; java.io.File(d, "band_$bi.txt").writeText(b.joinToString(",") + " " + cw.joinToString(" ") { "${it.text}(${it.conf.toInt()})" } + "\nraw: " + lastRaw) } }
            crop.recycle()
            fun off(r: RectF) = RectF((r.left - PAD + b[0]) / k, (r.top - PAD + b[1]) / k, (r.right - PAD + b[0]) / k, (r.bottom - PAD + b[1]) / k)
            cw.filter { it.text.any { ch -> ch.isLetterOrDigit() } }.forEach { ws += OWord(it.text, off(it.box), it.conf) }
            cs.forEach { ss += OSym(it.ch, off(it.box), it.conf) }
        }
        return ws to ss
    }

    /** كتل الحبر اللي ما عليهاش أي كلمة مقروية: نقصّوها ونقروها سطر سطر. */
    private fun rescue(a: TessBaseAPI, img: Bitmap, k: Float, words: List<OWord>): Pair<List<OWord>, List<OSym>> {
        val w = img.width; val h = img.height; val C = 8; val gw = (w + C - 1) / C; val gh = (h + C - 1) / C
        val px = IntArray(w * h); img.getPixels(px, 0, w, 0, 0, w, h)
        val cell = BooleanArray(gw * gh)
        for (y in 0 until h step 2) for (x in 0 until w step 2) if ((px[y * w + x] and 0xFF) < 140) cell[(y / C) * gw + x / C] = true
        // نشيلوا اللي مغطّى بكلمات مقروية
        for (wd in words) { val l = ((wd.box.left * k - 4) / C).toInt().coerceAtLeast(0); val r = ((wd.box.right * k + 4) / C).toInt().coerceAtMost(gw - 1)
            val t = ((wd.box.top * k - 4) / C).toInt().coerceAtLeast(0); val b = ((wd.box.bottom * k + 4) / C).toInt().coerceAtMost(gh - 1)
            for (yy in t..b) for (xx in l..r) cell[yy * gw + xx] = false }
        // كتل متصلة (مع وصل الفراغات الصغيرة بين الحروف أفقيًا)
        val seen = BooleanArray(gw * gh); val boxes = ArrayList<android.graphics.Rect>()
        for (i in cell.indices) {
            if (!cell[i] || seen[i]) continue
            val st = ArrayDeque<Int>(); st.add(i); seen[i] = true
            var l = gw; var t = gh; var r = 0; var b = 0
            while (st.isNotEmpty()) {
                val c = st.removeLast(); val cx = c % gw; val cy = c / gw
                l = minOf(l, cx); r = maxOf(r, cx); t = minOf(t, cy); b = maxOf(b, cy)
                for (dy in -1..1) for (dx in -2..2) { val nx = cx + dx; val ny = cy + dy; if (nx in 0 until gw && ny in 0 until gh) { val j = ny * gw + nx; if (cell[j] && !seen[j]) { seen[j] = true; st.add(j) } } }
            }
            val bw = (r - l + 1) * C; val bh = (b - t + 1) * C
            if (bh in 12..160 && bw >= 12 && bw < w * .9f) boxes += android.graphics.Rect(maxOf(0, l * C - 6), maxOf(0, t * C - 6), minOf(w, (r + 1) * C + 6), minOf(h, (b + 1) * C + 6))
        }
        val ws = ArrayList<OWord>(); val ss = ArrayList<OSym>()
        for (bx in boxes.sortedByDescending { it.width() * it.height() }.take(40)) {
            val crop = padded(img, bx.left, bx.top, bx.right, bx.bottom)
            val (cw, cs) = pass(a, crop, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE); crop.recycle()
            fun off(r: RectF) = RectF((r.left - PAD + bx.left) / k, (r.top - PAD + bx.top) / k, (r.right - PAD + bx.left) / k, (r.bottom - PAD + bx.top) / k)
            cw.filter { it.text.any { ch -> ch.isLetterOrDigit() } }.forEach { ws += OWord(it.text, off(it.box), it.conf) }
            cs.forEach { ss += OSym(it.ch, off(it.box), it.conf) }
        }
        return ws to ss
    }

    private fun overlap(a: RectF, b: RectF): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left); val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0 || h <= 0) return 0f
        return w * h / minOf(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1f)
    }

    /** يقرا الصفحة مرتين (قراية عادية وقراية متفرّقة للخانات البعيدة) ويجمع أحسن الكلمات. */
    @Synchronized fun read(c: Context, page: Bitmap, sparse: Boolean = false): OPage {
        val a = api(c)
        val prep = prepare(page)
        val k = if (page.width < 1400) 1400f / page.width else 1f
        val img = if (k > 1f) Bitmap.createScaledBitmap(prep, (page.width * k).toInt(), (page.height * k).toInt(), true) else prep
        val (w1, s1) = pass(a, img, k, TessBaseAPI.PageSegMode.PSM_AUTO)
        val (w2, s2) = pass(a, img, k, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
        // الكلمات من القرايتين: الأوثق أول، واللي تتداخل مع كلمة مقبولة تنرمى
        // الأوثق أول؛ الضعيفة (تحت 30) تدخل بس لو مكانها فاضي
        val words = ArrayList<OWord>()
        val all = (w1 + w2).filter { it.box.width() >= 2 && it.box.height() >= 4 && it.text.any { ch -> ch.isLetterOrDigit() } }
        for (w in all.filter { it.conf >= 30 }.sortedByDescending { it.conf }) if (words.none { overlap(it.box, w.box) > .35f }) words += w
        for (w in all.filter { it.conf in 12f..29.99f }.sortedByDescending { it.conf }) if (words.none { overlap(it.box, w.box) > .1f }) words += w
        last = "قراءة عادية: " + w1.joinToString(" | ") { "${it.text}(${it.conf.toInt()})" } + "\nقراءة متفرقة: " + w2.joinToString(" | ") { "${it.text}(${it.conf.toInt()})" }
        // قراية سطر سطر: نلقوا صفوف الحبر من الصورة نفسها ونقروا كل صف وحده (ما تفوتش سطور الخانات)
        val (w4, s4) = rows(a, img, k)
        for (w in w4.sortedByDescending { it.conf }) if (w.conf >= 45 && words.none { overlap(it.box, w.box) > .35f }) words += w
        last += "\nقراءة الصفوف: " + w4.joinToString(" | ") { "${it.text}(${it.conf.toInt()})" }
        // نصوص باقية ما انقرتش: كل كتلة حبر ما عليهاش كلمة نقروها وحدها
        val (w3, s3) = rescue(a, img, k, words)
        if (img !== prep) img.recycle(); prep.recycle()
        for (w in w3.sortedByDescending { it.conf }) if (w.conf >= 40 && words.none { overlap(it.box, w.box) > .35f }) words += w
        last += "\nقراءة الكتل الباقية: " + w3.joinToString(" | ") { "${it.text}(${it.conf.toInt()})${it.box.toShortString()}" } +
            "\nالكلمات: " + words.joinToString(" | ") { "${it.text}${it.box.toShortString()}" }
        val syms = ArrayList<OSym>()
        for (s in (s1 + s2 + s4 + s3).sortedByDescending { it.conf }) if (syms.none { overlap(it.box, s.box) > .5f }) syms += s
        return OPage(words.map { OLine(RectF(it.box), mutableListOf(it)) }, syms)
    }

    /** كلمات سطر واحد بترتيب القراءة (زي ما يرتبهم القارئ: العربي من اليمين واللاتيني داخله من اليسار). */
    @Synchronized internal fun words(c: Context, line: Bitmap): List<OWord> = pass(api(c), line, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE).first
    /** نفس القارئ بطريقة تقسيم ثانية: أحيانًا يرجّع سطر واضح فاضي بالطريقة الأولى. */
    @Synchronized internal fun raw(c: Context, line: Bitmap): List<OWord> = pass(api(c), line, 1f, 13).first // 13 = سطر خام من غير تحليل

    // قرّاء بلغة وحدة: العربي بروحه ما يحوّلش كلمة عربية لحروف لاتينية، والأرقام بروحها ما تضيعش
    private var arOnly: TessBaseAPI? = null; private var enOnly: TessBaseAPI? = null
    private fun one(c: Context, l: String): TessBaseAPI { api(c); return TessBaseAPI().also { a -> check(a.init(File(c.filesDir, "ocr").path, l, TessBaseAPI.OEM_LSTM_ONLY)) { "تعذّر تشغيل قارئ النصوص" }; a.setVariable("preserve_interword_spaces", "1"); a.setVariable("user_defined_dpi", "300") } }
    @Synchronized internal fun arabic(c: Context, line: Bitmap): List<OWord> = pass(arOnly ?: one(c, "ara").also { arOnly = it }, line, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE).first
    /** قارئ عربي ثاني بنموذج مختلف: صوت مستقل لما القرّاء يختلفوا. */
    @Synchronized internal fun arabic2(c: Context, line: Bitmap): List<OWord> = pass(ar2 ?: run { val f = File(c.filesDir, "ocr/tessdata/ara2.traineddata"); if (!f.exists() || f.length() < 1000) { api(c); val t = File(f.path + ".tmp"); c.assets.open("tessdata/ara2.traineddata").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) }; one(c, "ara2") }.also { ar2 = it }, line, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE).first
    private var ar2: TessBaseAPI? = null

    /** digits: أرقام وعلاماتها بس. */
    @Synchronized internal fun latin(c: Context, line: Bitmap, digits: Boolean): List<OWord> {
        val a = enOnly ?: one(c, "eng").also { enOnly = it }; a.setVariable("tessedit_char_whitelist", if (digits) "0123456789.,/-:%+()#" else "")
        return pass(a, line, 1f, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE).first
    }
    /** نرجّعوا الذاكرة بعد التحويل. */
    @Synchronized internal fun release() { arOnly?.recycle(); enOnly?.recycle(); ar2?.recycle(); arOnly = null; enOnly = null; ar2 = null }

    /** كل القرايات لنص مستطيل واحد: الرمادي أول، وبعده أبيض وأسود بثلاث حدود (للاختبارات والاختيار). */
    @Synchronized internal fun lineAll(c: Context, b: Bitmap, all: Boolean = true): List<Pair<String, Float>> {
        val a = api(c); val k = if (b.height < 60) 60f / b.height else 1f
        val clean0 = prepare(b); val clean = padded(clean0, 0, 0, clean0.width, clean0.height); clean0.recycle()
        val img = if (k > 1f) Bitmap.createScaledBitmap(clean, (clean.width * k).toInt().coerceAtLeast(1), (clean.height * k).toInt().coerceAtLeast(1), true).also { clean.recycle() } else clean
        // النقاط الفاتحة تحت الكلام تلخبط القارئ، فنجربوه كمان أبيض وأسود
        fun once(bm: Bitmap): Pair<String, Float> { a.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE; a.setImage(bm); val t = a.utF8Text?.trim() ?: ""; val cf = if (t.any { it.isLetterOrDigit() }) a.meanConfidence().toFloat() else 0f; a.clear(); return t to cf }
        val res = arrayListOf(once(img))
        if (all || res[0].second < 80f) {
            val w = img.width; val h = img.height; val src = IntArray(w * h); img.getPixels(src, 0, w, 0, 0, w, h)
            for (th in intArrayOf(160, 130, 100)) {
                val px = IntArray(w * h) { if ((src[it] and 0xFF) < th) 0xFF000000.toInt() else -1 }
                val bm = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888); res += once(bm); bm.recycle()
            }
        }
        img.recycle()
        return res
    }

    /** قراية سريعة لنص مستطيل واحد (لمسك الكلام اللي فوّته القارئ). */
    fun line(c: Context, b: Bitmap): Pair<String, Float> {
        val r = lineAll(c, b, false); val grey = r[0]
        // الأبيض والأسود ياخذ مكان الرمادي بس لو أوضح منه بفرق واضح
        return r.drop(1).filter { it.second >= grey.second + 15f }.maxByOrNull { it.second } ?: grey
    }
}
