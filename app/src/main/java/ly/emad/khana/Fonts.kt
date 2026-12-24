package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.max
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * خط من الخطوط اللي معانا، وأقرب خط معروف في Word يشبهه (باش ملف Word يطلع قريب).
 * file: مكانه في assets/fonts، ولا مسار ملف كامل لو هو خط زاده المستخدم. wght: وزن الخط المتغيّر.
 */
class Face(val key: String, val label: String, val file: String, val bold: Boolean, var arabic: Boolean, val word: String,
           val wght: Int? = null, val user: Boolean = false) {
    val family get() = key.removeSuffix("_b")
    val tf: Typeface by lazy { Fonts.load(this) }
}

/** نص مرسوم في قناع: inkRect حدود الحبر، وbaseline خط الكتابة داخل القناع. */
class Drawn(val mask: Mask, val inkRect: RectF, val baseline: Float)

object Fonts {
    private fun s(key: String, label: String, word: String, bold: Boolean = false, arabic: Boolean = true) = Face(key, label, "g/$key.ttf", bold, arabic, word)
    /** خط متغيّر: ملف واحد يطلع منه العادي والعريض. */
    private fun v(key: String, label: String, word: String) = listOf(Face(key, label, "g/$key.ttf", false, true, word, 400), Face(key + "_b", "$label عريض", "g/$key.ttf", true, true, word, 700))
    private fun pair(key: String, label: String, word: String) = listOf(s(key, label, word), s(key + "_b", "$label عريض", word, true))

    /** الأساسية (أول 13، مفاتيحها ثابتة في النماذج المحفوظة)، وبعدها كل الخطوط العربية المجانية (رخصة OFL). */
    val core = listOf(
        Face("naskh", "نسخ · شبيه Simplified Arabic", "naskh.ttf", false, true, "Simplified Arabic"),
        Face("naskh_b", "نسخ عريض", "naskh_b.ttf", true, true, "Simplified Arabic"),
        Face("amiri", "أميري · شبيه Traditional Arabic", "amiri.ttf", false, true, "Traditional Arabic"),
        Face("sans", "عادي · شبيه Arial", "sans.ttf", false, true, "Arial"),
        Face("sans_b", "عادي عريض", "sans_b.ttf", true, true, "Arial"),
        Face("tajawal", "تجوال", "tajawal.ttf", false, true, "Tajawal"),
        Face("tajawal_b", "تجوال عريض", "tajawal_b.ttf", true, true, "Tajawal"),
        Face("kufi", "كوفي", "kufi.ttf", false, true, "Noto Kufi Arabic"),
        Face("kufi_b", "كوفي عريض", "kufi_b.ttf", true, true, "Noto Kufi Arabic"),
        Face("latin", "لاتيني", "latin.ttf", false, false, "Arial"),
        Face("latin_b", "لاتيني عريض", "latin_b.ttf", true, false, "Arial"),
        Face("serif", "لاتيني رسمي", "serif.ttf", false, false, "Times New Roman"),
        Face("serif_b", "لاتيني رسمي عريض", "serif_b.ttf", true, false, "Times New Roman"),
    )
    val bundled: List<Face> = core + listOf(s("amiri_b", "أميري عريض", "Traditional Arabic", true)) +
        pair("scheherazade", "شهرزاد · شبيه Traditional Arabic", "Traditional Arabic") +
        v("markazi", "مركزي · شبيه Times New Roman", "Times New Roman") +
        v("vazir", "وزير · شبيه Tahoma", "Tahoma") +
        pair("lateef", "لطيف · شبيه Sakkal Majalla", "Sakkal Majalla") +
        pair("harmattan", "هرمتان", "Harmattan") + pair("plex", "آي بي إم بلكس", "IBM Plex Sans Arabic") +
        v("cairo", "القاهرة", "Cairo") + pair("almarai", "المراعي", "Almarai") + v("changa", "تشانغا", "Changa") +
        v("messiri", "المسيري", "El Messiri") + v("readex", "ريدكس", "Readex Pro") + v("rubik", "روبيك", "Rubik") +
        v("mada", "مدى", "Mada") + v("alexandria", "الإسكندرية", "Alexandria") + v("estedad", "استعداد", "Estedad") +
        v("reemkufi", "ريم كوفي", "Reem Kufi") + v("kufam", "كوفام", "Kufam") + pair("zain", "زين", "Zain") +
        pair("mirza", "ميرزا", "Mirza") + pair("ruqaa", "رقعة", "Aref Ruqaa") + v("lemonada", "ليمونادة", "Lemonada") +
        v("baloo", "بالو بهيجان", "Baloo Bhaijaan 2") + v("playpen", "بلاي بن", "Playpen Sans Arabic") + v("marhey", "مرحى", "Marhey") +
        listOf(s("lalezar", "لاله زار", "Lalezar"), s("jomhuria", "جمهورية", "Jomhuria"), s("katibeh", "كاتبة", "Katibeh"),
            s("rakkas", "ركاس", "Rakkas"), s("qahiri", "قاهري", "Qahiri"), s("blaka", "بلاكا", "Blaka"), s("vibes", "فايبز", "Vibes"))

    /** كل الخطوط: المرفقة، وخطوط المستخدم اللي زادها من ملفاته (مثل خطوط وورد). */
    val all = java.util.concurrent.CopyOnWriteArrayList(bundled)
    /** يتغيّر كل ما يزيد خط، باش الشاشات تعاود ترسم القائمة. */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
    private lateinit var ctx: Context
    private var ready = false

    @Synchronized fun init(c: Context) {
        if (ready) return
        ctx = c.applicationContext
        ctx.filesDir.listFiles()?.filter { it.name.startsWith("fonts-") && it.name != "fonts-${BuildConfig.VERSION_CODE}" }?.forEach { it.deleteRecursively() }
        userDir().listFiles()?.filter { !it.name.startsWith(".") }?.sortedBy { it.name }?.forEach { f -> runCatching { userFace(f) }.getOrNull()?.let { all += it } }
        ready = true
    }

    fun userDir() = java.io.File(ctx.filesDir, "userfonts").apply { mkdirs() }

    /** يفتح ملف الخط: المرفق ينسخ مرة وحدة من داخل التطبيق لملف (الملفات مضغوطة في التطبيق باش حجمه يصغر). */
    internal fun load(f: Face): Typeface {
        val file = if (f.user) java.io.File(f.file) else {
            val out = java.io.File(ctx.filesDir, "fonts-${BuildConfig.VERSION_CODE}/${f.file}")
            synchronized(this) {
                if (!out.exists()) {
                    out.parentFile?.mkdirs(); val tmp = java.io.File(out.path + ".tmp")
                    ctx.assets.open("fonts/${f.file}").use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }; tmp.renameTo(out)
                }
            }
            out
        }
        val b = Typeface.Builder(file); if (f.wght != null) b.setFontVariationSettings("'wght' ${f.wght}")
        return b.build() ?: Typeface.DEFAULT
    }

    /** خط من ملف المستخدم: اسمه ونوعه (عريض ولا لا) من داخل الملف نفسه. */
    private fun userFace(f: java.io.File): Face? {
        val (fam, sub) = FontName.read(f) ?: (f.nameWithoutExtension to "")
        val bold = sub.contains("bold", true) || fam.contains("bold", true)
        val face = Face("u_" + f.name, "$fam${if (bold && !fam.contains("bold", true)) " عريض" else ""} · خطك", f.path, bold, false, fam, user = true)
        val tf = Typeface.Builder(f).build() ?: return null
        if (tf == Typeface.DEFAULT) return null
        face.arabic = Paint().apply { typeface = tf }.hasGlyph("ب")
        return face
    }

    sealed class Added { class Ok(val faces: List<Face>) : Added(); class Bad(val why: String) : Added() }

    /** يزيد خط من ملف في الهاتف (ttf أو otf أو ttc). يتحفظ داخل التطبيق ويقعد، ما يمشيش لأي مكان. */
    fun addUser(c: Context, uri: android.net.Uri): Added {
        init(c)
        val name = runCatching { c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "font.ttf"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("ttf", "otf", "ttc")) return Added.Bad("هذا ليس ملف خط. اختر ملفًا ينتهي بـ ttf أو otf")
        val safe = name.replace(Regex("[^A-Za-z0-9._\\u0600-\\u06FF-]"), "_")
        val dst = java.io.File(userDir(), safe)
        if (all.any { it.user && it.file == dst.path }) return Added.Ok(all.filter { it.user && it.file == dst.path })
        val tmp = java.io.File(userDir(), ".$safe.tmp")
        runCatching { c.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } } }.onFailure { tmp.delete(); return Added.Bad("تعذّرت قراءة الملف") }
        if (tmp.length() < 1000) { tmp.delete(); return Added.Bad("الملف فارغ أو ناقص") }
        tmp.renameTo(dst)
        val f = runCatching { userFace(dst) }.getOrNull() ?: run { dst.delete(); return Added.Bad("هذا الملف تالف أو ليس خطًا") }
        all += f; version++
        return Added.Ok(listOf(f))
    }

    fun removeUser(f: Face) { if (!f.user) return; all.remove(f); java.io.File(f.file).delete(); version++ }

    fun get(key: String) = all.firstOrNull { it.key == key } ?: all[0]

    /** الخطوط اللي تنفع لنص معيّن: العربي ياخذ خطوط عربية، والأرقام واللاتيني ياخذوا الكل. */
    fun candidates(text: String) = if (hasArabic(text)) all.filter { it.arabic } else all

    fun paint(f: Face, size: Float, color: Int = 0xFF000000.toInt()) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = f.tf; textSize = size; this.color = color
    }

    /** يرسم سطر نص (عربي ولا مخلوط) في قناع، مع اتجاه الكتابة الصحيح. */
    fun draw(text: String, f: Face, size: Float, rtl: Boolean): Drawn {
        val p = paint(f, size)
        val width = max(1, ceil(Layout.getDesiredWidth(text, p)).toInt() + 2)
        val dir = if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width).setTextDirection(dir).setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).setMaxLines(1).build()
        val pad = ceil(size * .6f).toInt()
        val w = width + pad * 2; val h = ceil(size * 2.4f).toInt() + pad
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val c = Canvas(b); val base = pad + size * 1.3f
        c.translate(pad.toFloat(), base - layout.getLineBaseline(0)); layout.draw(c)
        val bytes = java.nio.ByteBuffer.allocate(b.byteCount); b.copyPixelsToBuffer(bytes); b.recycle()
        val arr = bytes.array(); val rowBytes = arr.size / h
        val a = FloatArray(w * h); for (y in 0 until h) for (x in 0 until w) a[y * w + x] = (arr[y * rowBytes + x].toInt() and 255) / 255f
        val m = Mask(w, h, a)
        return Drawn(m, m.ink(.3f) ?: RectF(pad.toFloat(), base - size * .7f, pad + 1f, base), base)
    }
}
