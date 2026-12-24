package ly.emad.khana

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * تعديل الكلمات عن طريق تطبيق جيمناي اللي في الهاتف (بحساب المستخدم وحدّه اليومي).
 * جيمناي ما يشوفش الورقة: نقصّوا شريط صغير لكل مكان فيه كلمات تتبدّل، ونرصّوهم في صورة وحدة مرقّمة، ونبعتوها مع الطلب.
 * لما يرجّع الصورة (مشاركة → خانة)، نقصّوا كل شريط ونرجّعوه لحجمه ومكانه في الصفحة، ونقروه ونتأكدوا إنه اللي طلبه.
 */
object Gemini {
    const val PKG = "com.google.android.apps.bard"
    private const val NUM = 70      // عمود الأرقام على اليسار
    private const val GAP = 36      // فراغ بين الشرائط
    private const val EDGE = 24     // هامش حوالين الصورة

    /** شريط واحد: مكانه في الصفحة، ومكانه في الصورة اللي تمشي، والطلب. */
    class Strip(val n: Int, val page: Int, val words: List<Long>, val old: String, val text: String, val rect: RectF, val inSheet: RectF) {
        fun json() = JSONObject().put("n", n).put("p", page).put("w", JSONArray(words)).put("o", old).put("t", text).put("r", arr(rect)).put("s", arr(inSheet))
        companion object {
            fun from(o: JSONObject) = Strip(o.getInt("n"), o.getInt("p"), (0 until o.getJSONArray("w").length()).map { o.getJSONArray("w").getLong(it) },
                o.getString("o"), o.getString("t"), rect(o.getJSONArray("r")), rect(o.getJSONArray("s")))
        }
    }
    class Job(val tpl: String, val at: Long, val w: Int, val h: Int, val strips: List<Strip>, val prompt: String, val sheet: File) {
        fun json() = JSONObject().put("tpl", tpl).put("at", at).put("w", w).put("h", h).put("strips", JSONArray(strips.map { it.json() })).put("prompt", prompt)
    }
    /** نتيجة شريط بعد الرجوع: الصورة، واش قريناه، وهل هو اللي طلبه. */
    class Back(val strip: Strip, val file: File, val read: String, val ok: Boolean)
    class Result(val job: Job, val backs: List<Back>, val sizeOff: Boolean) {
        val swaps get() = backs.map { Swap(it.strip.page, it.strip.words, it.strip.old, it.strip.text, it.file.path, it.strip.rect) }
    }

    private fun arr(r: RectF) = JSONArray().put(r.left.toDouble()).put(r.top.toDouble()).put(r.right.toDouble()).put(r.bottom.toDouble())
    private fun rect(a: JSONArray) = RectF(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())

    private fun dir(c: Context) = File(c.cacheDir, "share/gemini").apply { mkdirs() }
    private fun jobFile(c: Context) = File(c.filesDir, "khana/gemini-job.json")

    /** يجهّز الصورة والطلب. words(page) كلمات الصفحة بمكانها، src(page) صورتها. */
    fun prepare(c: Context, t: Template, swaps: List<Swap>, words: (Int) -> List<BWord>, src: (Int) -> Bitmap): Job {
        require(swaps.isNotEmpty()) { "لم تُحدَّد أي كلمات" }
        dir(c).listFiles()?.forEach { it.delete() }
        val crops = ArrayList<Pair<Swap, RectF>>()
        for (s in swaps) { val r = stripRect(t, s, words(s.page), src(s.page)) ?: continue; crops += s to r }
        require(crops.isNotEmpty()) { "تعذّر العثور على مكان الكلمات" }
        // الصورة اللي تمشي: الشرائط فوق بعض، وكل وحدة رقمها على اليسار
        val w = EDGE * 2 + NUM + crops.maxOf { it.second.width().toInt() }
        val h = EDGE * 2 + crops.sumOf { it.second.height().toInt() } + GAP * (crops.size - 1)
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = Canvas(sheet); cv.drawColor(0xFFFFFFFF.toInt())
        val np = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A8F99.toInt(); textSize = 30f; textAlign = Paint.Align.CENTER; typeface = Fonts.get("latin_b").tf }
        var y = EDGE; val strips = ArrayList<Strip>()
        crops.forEachIndexed { i, (s, r) ->
            val b = src(s.page)
            val inS = RectF((EDGE + NUM).toFloat(), y.toFloat(), (EDGE + NUM) + r.width(), y + r.height())
            cv.drawBitmap(b, android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()), inS, null)
            cv.drawText("${i + 1}", EDGE + NUM / 2f, inS.centerY() + 10f, np)
            strips += Strip(i + 1, s.page, s.words, s.old, s.text, r, inS)
            y += r.height().toInt() + GAP
        }
        val f = File(dir(c), "khana-${System.currentTimeMillis()}.png"); f.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }; sheet.recycle()
        val job = Job(t.id, System.currentTimeMillis(), w, h, strips, prompt(strips), f)
        jobFile(c).apply { parentFile?.mkdirs() }.writeText(job.json().put("sheet", f.path).toString())
        return job
    }

    /** مستطيل الشريط في الصفحة: الكلمات وحواليها شوية، ومكان زيادة في اتجاه الكتابة لو الجديد أطول (لين الكلمة اللي جنبها). */
    fun stripRect(t: Template, s: Swap, pageWords: List<BWord>, b: Bitmap): RectF? {
        val ws = pageWords.associateBy { Blank.key(it.item, it.idx) }
        val bs = s.words.mapNotNull { ws[it]?.box }; if (bs.isEmpty()) return null
        val u = RectF(bs[0]); bs.forEach { u.union(it) }
        val it = t.items.firstOrNull { x -> x.id.toLong() == s.words.first() / 1000 } ?: return null
        val h = max(8f, it.box.height())
        val need = if (s.text.isBlank()) 0f else Fonts.paint(Fonts.get(it.font), it.size).measureText(s.text) * 1.1f
        val room = Render.room(Px(b), u, it.rtl)
        val extra = (min(max(need, u.width()), room) - u.width()).coerceAtLeast(0f)
        val r = RectF(u.left - h * .25f - if (it.rtl) extra else 0f, u.top - h * .35f, u.right + h * .25f + if (it.rtl) 0f else extra, u.bottom + h * .35f)
        r.intersect(0f, 0f, b.width.toFloat(), b.height.toFloat())
        return RectF(r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), r.right.roundToInt().toFloat(), r.bottom.roundToInt().toFloat())
    }

    /** الطلب بالعربي، شريط شريط. */
    fun prompt(strips: List<Strip>): String = buildString {
        append("الصورة فيها شرائط مرقّمة على اليسار. عدّل الكتابة التي داخل الشرائط فقط:\n")
        for (s in strips) {
            val olds = s.old.split(" ").filter { it.isNotBlank() }
            val what = if (olds.size > 1) olds.joinToString(" و") { "«$it»" } else "«${s.old}»"
            append("${s.n}) ")
            append(if (s.text.isBlank()) "امسح $what واترك مكانها فارغًا بلون الورقة." else if (olds.size > 1) "احذف $what واكتب مكانها «${s.text}»." else "غيّر $what إلى «${s.text}».")
            append('\n')
        }
        append("اكتب بالخط والحجم واللون والسماكة نفسها، وفي مكان الكتابة نفسه بالضبط. لا تغيّر أي شيء آخر: تبقى الخلفية والخطوط والأرقام التي على اليسار ومقاس الصورة كما هي. أرجع صورة واحدة.")
    }

    fun pending(c: Context): Job? = runCatching {
        val f = jobFile(c); if (!f.exists()) return null
        val o = JSONObject(f.readText()); val sheet = File(o.getString("sheet"))
        if (System.currentTimeMillis() - o.getLong("at") > 24 * 3600_000L) return null
        val a = o.getJSONArray("strips")
        Job(o.getString("tpl"), o.getLong("at"), o.getInt("w"), o.getInt("h"), (0 until a.length()).map { Strip.from(a.getJSONObject(it)) }, o.getString("prompt"), sheet)
    }.getOrNull()

    fun clear(c: Context) { jobFile(c).delete() }

    /** يفتح جيمناي بالصورة، والطلب ينسخ (لو جيمناي ما حطّهش في الخانة، يلصقه). */
    fun intent(c: Context, job: Job): Intent {
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("طلب خانة", job.prompt))
        val u = FileProvider.getUriForFile(c, "ly.emad.khana.files", job.sheet)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TEXT, job.prompt)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri("", u)
        return if (installed(c)) i.setPackage(PKG) else Intent.createChooser(i, "إرسال الكلمات إلى").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(PKG, 0); true }.getOrDefault(false)

    /**
     * الصورة رجعت: نرجّعوها لمقاس الصورة اللي مشت، نقصّوا كل شريط بمكانه، نرجّعوه لحجمه في الصفحة،
     * ونقروه. sizeOff = المقاس رجع مختلف واجد (ممكن جيمناي قص ولا زاد).
     */
    fun receive(c: Context, job: Job, img: Bitmap): Result {
        val ratioA = job.w.toFloat() / job.h; val ratioB = img.width.toFloat() / img.height
        val off = abs(ratioA / ratioB - 1f) > .06f
        val sc = Bitmap.createScaledBitmap(img, job.w, job.h, true)
        val out = File(c.filesDir, "khana/gemini/${job.at}").apply { deleteRecursively(); mkdirs() }
        val backs = job.strips.map { s ->
            val r = s.inSheet
            val piece = Bitmap.createBitmap(sc, r.left.toInt().coerceIn(0, job.w - 1), r.top.toInt().coerceIn(0, job.h - 1),
                r.width().toInt().coerceIn(1, job.w - r.left.toInt()), r.height().toInt().coerceIn(1, job.h - r.top.toInt()))
            val back = Bitmap.createScaledBitmap(piece, s.rect.width().roundToInt().coerceAtLeast(1), s.rect.height().roundToInt().coerceAtLeast(1), true)
            val f = File(out, "s${s.n}.png"); f.outputStream().use { back.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val read = runCatching { Ocr.lineAll(c, back).map { it.first } }.getOrDefault(emptyList())
            val want = norm(s.text)
            val ok = if (want.isEmpty()) read.all { norm(it).count { ch -> ch.isLetterOrDigit() } <= 1 }
                else read.any { r0 -> val g = norm(r0); g.contains(want) || dist(g, want) <= max(1, want.length / 4) }
            if (piece !== sc) piece.recycle(); back.recycle()
            Back(s, f, read.firstOrNull { it.isNotBlank() } ?: "", ok)
        }
        if (sc !== img) sc.recycle()
        return Result(job, backs, off)
    }

    fun decode(c: Context, u: Uri): Bitmap? = runCatching { c.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
}
