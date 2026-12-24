package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class What { TEXT, PICTURE, SHAPE }
/** One thing in a design. Sizes are in design points (the design is [Design.w] points wide). Everything about it can be changed, exactly. */
data class Layer(val id: String = UUID.randomUUID().toString().take(8), val what: What, val x: Float, val y: Float, val w: Float, val h: Float = 0f, val turn: Float = 0f, val alpha: Float = 1f, val hidden: Boolean = false, val locked: Boolean = false,
    val text: String = "", val font: String = "tajawal", val size: Float = 60f, val color: Int = Color.BLACK, val bold: Boolean = false, val align: Int = 1, val spread: Float = 1.25f, val track: Float = 0f,
    val round: Float = 0f, val file: String = "", val page: Boolean = false, val field: String = "")
data class Design(val id: String = UUID.randomUUID().toString().take(8), val name: String = "تصميم جديد", val w: Float = 1080f, val h: Float = 1080f, val ground: Int = Color.WHITE, val layers: List<Layer> = emptyList(), val at: Long = 0) {
    fun with(l: Layer) = copy(layers = layers.map { if (it.id == l.id) l else it })
    fun add(l: Layer) = copy(layers = layers + l)
    fun without(id: String) = copy(layers = layers.filter { it.id != id })
    fun move(id: String, by: Int): Design { val i = layers.indexOfFirst { it.id == id }; val j = (i + by).coerceIn(0, layers.size - 1); if (i < 0 || i == j) return this; val m = layers.toMutableList(); m.add(j, m.removeAt(i)); return copy(layers = m) }
    fun json(): String = JSONObject().put("id", id).put("name", name).put("w", w.toDouble()).put("h", h.toDouble()).put("ground", ground).put("at", at).put("layers", JSONArray(layers.map { l -> JSONObject().put("id", l.id).put("what", l.what.name).put("x", l.x.toDouble()).put("y", l.y.toDouble()).put("w", l.w.toDouble()).put("h", l.h.toDouble()).put("turn", l.turn.toDouble()).put("alpha", l.alpha.toDouble()).put("hidden", l.hidden).put("locked", l.locked).put("text", l.text).put("font", l.font).put("size", l.size.toDouble()).put("color", l.color).put("bold", l.bold).put("align", l.align).put("spread", l.spread.toDouble()).put("track", l.track.toDouble()).put("round", l.round.toDouble()).put("file", l.file).put("page", l.page).put("field", l.field) })).toString()
    companion object { fun of(s: String): Design { val j = JSONObject(s); fun JSONObject.f(k: String) = getDouble(k).toFloat()
        val a = j.getJSONArray("layers"); return Design(j.getString("id"), j.getString("name"), j.f("w"), j.f("h"), j.getInt("ground"), List(a.length()) { i -> a.getJSONObject(i).run { Layer(getString("id"), What.valueOf(getString("what")), f("x"), f("y"), f("w"), f("h"), f("turn"), f("alpha"), getBoolean("hidden"), getBoolean("locked"), getString("text"), getString("font"), f("size"), getInt("color"), getBoolean("bold"), getInt("align"), f("spread"), f("track"), f("round"), getString("file"), getBoolean("page"), getString("field")) } }, j.optLong("at")) } }
}

object Fonts {
    class Face(val id: String, val name: String)
    /** Free Arabic typefaces (SIL OFL), inside the app. */
    val all = listOf(Face("tajawal", "تجوّل"), Face("cairo", "القاهرة"), Face("almarai", "المراعي"), Face("alexandria", "الإسكندرية"), Face("plex", "بلكس"), Face("readex", "ريدكس"), Face("naskh", "نسخ"), Face("amiri", "أميري"), Face("scheherazade", "شهرزاد"), Face("markazi", "مركزي"), Face("kufi", "كوفي"), Face("reemkufi", "ريم كوفي"), Face("ruqaa", "رقعة"), Face("lemonada", "ليمونادا"), Face("changa", "تشانغا"), Face("messiri", "المسيري"))
    private val made = HashMap<String, Typeface>()
    @Synchronized fun of(c: Context, id: String, bold: Boolean): Typeface = made.getOrPut("$id$bold") { val own = File(c.filesDir, "fonts/$id"); if (own.exists()) return@getOrPut runCatching { Typeface.createFromFile(own) }.getOrDefault(Typeface.DEFAULT).let { if (bold) Typeface.create(it, Typeface.BOLD) else it }
        runCatching { Typeface.createFromAsset(c.assets, "fonts/${id}${if (bold) "_b" else ""}.ttf") }.getOrElse { runCatching { Typeface.create(Typeface.createFromAsset(c.assets, "fonts/$id.ttf"), if (bold) Typeface.BOLD else Typeface.NORMAL) }.getOrDefault(Typeface.DEFAULT) } }
    fun mine(c: Context): List<Face> = (File(c.filesDir, "fonts").listFiles() ?: emptyArray()).map { Face(it.name, it.nameWithoutExtension) }
    fun add(c: Context, name: String, from: java.io.InputStream): Face { val n = name.replace(Regex("[^\\p{L}0-9 ._-]"), "").take(40); if (!n.endsWith(".ttf", true) && !n.endsWith(".otf", true)) throw Say("اختر ملف خط بصيغة TTF أو OTF"); val f = File(c.filesDir, "fonts/$n"); f.parentFile?.mkdirs(); f.outputStream().use { from.copyTo(it) }; if (runCatching { Typeface.createFromFile(f) }.getOrNull().let { it == null || it == Typeface.DEFAULT }) { f.delete(); throw Say("ملف الخط تالف أو غير مدعوم") }; return Face(n, f.nameWithoutExtension) }
}

/** Draws a design at any size. The screen, the saved picture and the PDF all come from here, so they agree. */
class Drawer(val c: Context) {
    private val pics = object : android.util.LruCache<String, Bitmap>(6) {}
    fun picture(f: String, longest: Int): Bitmap? { val k = "$f@$longest"; pics.get(k)?.let { return it }; return runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(File(f))) { d, i, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; val s = max(i.size.width, i.size.height); if (s > longest) { val z = longest / s.toFloat(); d.setTargetSize(max(1, (i.size.width * z).roundToInt()), max(1, (i.size.height * z).roundToInt())) } } }.getOrNull()?.also { pics.put(k, it) } }
    fun words(l: Layer, k: Float = 1f): StaticLayout { val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Fonts.of(c, l.font, l.bold); textSize = l.size * k; color = l.color; letterSpacing = l.track }; val t = l.text.ifEmpty { " " }
        return StaticLayout.Builder.obtain(t, 0, t.length, p, max(1, (l.w * k).roundToInt())).setAlignment(when (l.align) { 0 -> Layout.Alignment.ALIGN_NORMAL; 1 -> Layout.Alignment.ALIGN_CENTER; else -> Layout.Alignment.ALIGN_OPPOSITE }).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL).setLineSpacing(0f, l.spread).setIncludePad(true).setUseLineSpacingFromFallbacks(true).build() }
    /** Some typefaces draw a hamza or a mark above the line they announce: that much room is added over the first line. */
    private fun over(w: StaticLayout): Float { val b = android.graphics.Rect(); val t = w.text.toString().substring(w.getLineStart(0), w.getLineEnd(0)); w.paint.getTextBounds(t, 0, t.length, b); return max(0f, -(w.getLineBaseline(0) + b.top).toFloat() + (if (w.getLineBaseline(0) + b.top < 0) 1f else 0f)) }
    fun size(l: Layer): Pair<Float, Float> = if (l.what == What.TEXT) words(l).let { l.w to it.height + over(it) } else l.w to l.h
    fun box(l: Layer): RectF { val (w, h) = size(l); return RectF(l.x, l.y, l.x + w, l.y + h) }
    fun draw(d: Design, cv: Canvas, k: Float, longest: Int) { cv.drawColor(d.ground); for (l in d.layers) if (!l.hidden) one(l, cv, k, longest) }
    private fun one(l: Layer, cv: Canvas, k: Float, longest: Int) { val (w, h) = size(l); cv.save(); cv.translate(l.x * k, l.y * k); cv.rotate(l.turn, w * k / 2, h * k / 2); val layer = l.alpha < 1f; if (layer) cv.saveLayerAlpha(-w * k * .1f, -h * k * .3f, w * k * 1.1f, h * k * 1.3f, (l.alpha * 255).roundToInt())
        when (l.what) { What.TEXT -> { val t = words(l, k); cv.translate(0f, over(t)); t.draw(cv) }; What.SHAPE -> cv.drawRoundRect(0f, 0f, w * k, h * k, l.round * k, l.round * k, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = l.color })
            What.PICTURE -> { val b = picture(l.file, longest); val r = RectF(0f, 0f, w * k, h * k); if (b == null) cv.drawRect(r, Paint().apply { color = Color.LTGRAY }) else { if (l.round > 0) cv.clipPath(android.graphics.Path().apply { addRoundRect(r, l.round * k, l.round * k, android.graphics.Path.Direction.CW) }); cv.drawBitmap(b, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) } } }
        if (layer) cv.restore(); cv.restore() }
    /** A photographed page inside a design, with anything lying over it, is a changed page. */
    fun marks(d: Design): List<RectF> { val out = ArrayList<RectF>(); val L = d.layers.filter { !it.hidden && it.alpha > .02f }; for ((i, l) in L.withIndex()) if (l.what == What.PICTURE && l.page) { val a = box(l); for (o in L.drop(i + 1)) { val b = box(o); val r = RectF(b); if (r.intersect(a) && r.width() * r.height() > .002f * a.width() * a.height()) out += r } }; return out }
    fun final(d: Design, k: Float): Bitmap { val W = (d.w * k).roundToInt(); val H = (d.h * k).roundToInt(); if (W.toLong() * H > 40_000_000L) throw Say("المقاس المطلوب أكبر من اللازم"); val b = Pic.blank(W, H); draw(d, Canvas(b), k, 4096); val m = marks(d); if (m.isNotEmpty()) Mark.draw(b, m.map { RectF(it.left * k, it.top * k, it.right * k, it.bottom * k) }); return b }
    fun save(d: Design, dir: File, kind: String, k: Float): File { dir.mkdirs(); val o = File(dir, "${d.name.replace(Regex("[\\\\/:*?\"<>|]"), " ").take(40)}-${java.text.SimpleDateFormat("HHmmss", java.util.Locale.US).format(java.util.Date())}.$kind")
        if (kind == "pdf" && marks(d).isEmpty()) { // the letters stay letters: sharp at any size
            val p = android.graphics.pdf.PdfDocument(); try { val z = 595f / d.w; val g = p.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, max(1, (d.h * z).roundToInt()), 1).create()); g.canvas.scale(z, z); draw(d, g.canvas, 1f, 2600); p.finishPage(g); o.outputStream().use { p.writeTo(it) } } finally { p.close() }; return o }
        val b = final(d, k); when (kind) { "pdf" -> Save.pdf(listOf(b), o); "png" -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; else -> o.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 97, it) } }; return o }
}

/** Designs on disk; every change is written to a side file first. */
object Shelf {
    private fun dir(c: Context) = File(c.filesDir, "designs").apply { mkdirs() }
    @Synchronized fun put(c: Context, d: Design) { val t = File(dir(c), d.id + ".tmp"); t.writeText(d.copy(at = System.currentTimeMillis()).json()); t.renameTo(File(dir(c), d.id + ".json")) }
    fun all(c: Context): List<Design> = (dir(c).listFiles() ?: emptyArray()).filter { it.extension == "json" }.mapNotNull { runCatching { Design.of(it.readText()) }.getOrNull() }.sortedByDescending { it.at }
    fun drop(c: Context, id: String) { File(dir(c), "$id.json").delete() }
    fun pictures(c: Context) = File(c.filesDir, "pictures").apply { mkdirs() }
}

/** Starting points made in the app. Every word in them is a field to fill. */
object Ready {
    private fun t(x: Float, y: Float, w: Float, s: String, size: Float, color: Int, font: String = "tajawal", bold: Boolean = false, align: Int = 1, field: String = "") = Layer(what = What.TEXT, x = x, y = y, w = w, text = s, size = size, color = color, font = font, bold = bold, align = align, field = field)
    private fun b(x: Float, y: Float, w: Float, h: Float, color: Int, round: Float = 0f, alpha: Float = 1f) = Layer(what = What.SHAPE, x = x, y = y, w = w, h = h, color = color, round = round, alpha = alpha)
    private fun c(s: String) = Color.parseColor(s)
    val all: List<Design> get() = listOf(
        Design(name = "عرض متجر", ground = c("#0F3D3E"), layers = listOf(b(70f, 70f, 940f, 940f, c("#E2B04A"), 60f, .16f), t(120f, 170f, 840f, "عرض نهاية الأسبوع", 88f, c("#F7EAD0"), "cairo", true, field = "العنوان"), t(120f, 390f, 840f, "خصم 25%", 200f, c("#E2B04A"), "cairo", true, field = "الخصم"), t(160f, 730f, 760f, "على جميع المنتجات المنزلية", 52f, c("#F7EAD0"), "tajawal", field = "التفاصيل"), b(290f, 850f, 500f, 96f, c("#E2B04A"), 48f), t(290f, 866f, 500f, "زوروا متجرنا", 46f, c("#0F3D3E"), "tajawal", true, field = "الدعوة"))),
        Design(name = "بطاقة سعر", w = 1000f, h = 640f, ground = c("#FFFDF8"), layers = listOf(b(0f, 0f, 1000f, 130f, c("#8C2F39")), t(60f, 30f, 880f, "اسم المنتج", 60f, Color.WHITE, "almarai", true, field = "المنتج"), t(60f, 190f, 880f, "45.500", 190f, c("#8C2F39"), "changa", true, field = "السعر"), t(60f, 440f, 880f, "دينار ليبي", 54f, c("#3A2B2D"), "almarai", field = "العملة"), t(60f, 540f, 880f, "رقم الصنف 1024", 34f, c("#8A7A7C"), "tajawal", field = "الرقم"))),
        Design(name = "أوقات العمل", w = 1080f, h = 1350f, ground = c("#F3EFE6"), layers = listOf(t(90f, 120f, 900f, "أوقات العمل", 120f, c("#22314A"), "reemkufi", true, field = "العنوان"), b(390f, 330f, 300f, 8f, c("#C9843B"), 4f), t(90f, 430f, 900f, "من السبت إلى الخميس", 62f, c("#22314A"), "readex", field = "الأيام"), t(90f, 540f, 900f, "9:00 صباحًا – 9:00 مساءً", 74f, c("#C9843B"), "readex", true, field = "الساعات"), t(90f, 780f, 900f, "الجمعة", 62f, c("#22314A"), "readex", field = "يوم خاص"), t(90f, 890f, 900f, "4:00 عصرًا – 10:00 مساءً", 74f, c("#C9843B"), "readex", true, field = "ساعاته"), t(90f, 1180f, 900f, "نسعد بخدمتكم", 52f, c("#6B7486"), "tajawal", field = "الختام"))),
        Design(name = "دعوة", w = 1080f, h = 1350f, ground = c("#1C1B2E"), layers = listOf(b(60f, 60f, 960f, 1230f, c("#D9B36C"), 40f, .12f), t(120f, 220f, 840f, "ندعوكم لحضور", 64f, c("#EADFC8"), "amiri", field = "المقدمة"), t(120f, 360f, 840f, "افتتاح المعرض", 130f, c("#D9B36C"), "amiri", true, field = "المناسبة"), t(120f, 640f, 840f, "يوم الخميس\nالساعة السادسة مساءً", 66f, c("#EADFC8"), "amiri", field = "الموعد"), t(120f, 960f, 840f, "المكان: قاعة المدينة", 56f, c("#EADFC8"), "amiri", field = "المكان"))))
    fun blank(w: Float, h: Float) = Design(w = w, h = h)
}
