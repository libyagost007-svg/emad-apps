package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSBoolean
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.fontbox.FontBoxFont
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.fontbox.ttf.TrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.CIDFontMapping
import com.tom_roush.pdfbox.pdmodel.font.FontMapper
import com.tom_roush.pdfbox.pdmodel.font.FontMappers
import com.tom_roush.pdfbox.pdmodel.font.FontMapping
import com.tom_roush.pdfbox.pdmodel.font.PDCIDSystemInfo
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.font.PDVectorFont
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentMembershipDictionary
import com.tom_roush.pdfbox.pdmodel.graphics.pattern.PDShadingPattern
import com.tom_roush.pdfbox.pdmodel.graphics.shading.PDShading
import com.tom_roush.pdfbox.pdmodel.graphics.shading.PDShadingType2
import com.tom_roush.pdfbox.pdmodel.graphics.shading.PDShadingType3
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.util.Matrix as PMatrix
import com.tom_roush.pdfbox.util.Vector
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** ملف PDF فيه نص حقيقي: كل صفحة تتفك لعناصرها بالضبط (DPage) من غير قراءة صورة. */
object PdfPages {
    /** الملف مقفول. wrong: كلمة السر اللي انعطت غلط. */
    class NeedPassword(val wrong: Boolean) : Exception("الملف محمي بكلمة مرور")
    /** صاحب الملف مانع نسخ النص منه. */
    class Forbidden : Exception("لا يسمح صاحب هذا الملف باستخراج النص منه")
    class Broken : Exception("تعذّر فتح الملف، فقد يكون تالفًا")

    /** كلمة السر تنفتح بيها الملف بس، ما تنحفظش وما تنكتبش في أي سجل. */
    fun open(c: Context, f: File, password: String? = null, kit: FaceKit = Kit(c)): Doc {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(c.applicationContext ?: c)
        FontMappers.set(Mapper(c.applicationContext ?: c))
        val pd = try {
            PDDocument.load(f, password ?: "", MemoryUsageSetting.setupMixed(16L shl 20).setTempDir(c.cacheDir))
        } catch (e: InvalidPasswordException) { throw NeedPassword(!password.isNullOrEmpty()) }
        catch (e: Exception) { throw Broken() } catch (e: OutOfMemoryError) { throw Broken() }
        try {
            if (pd.isEncrypted) pd.currentAccessPermission.let { if (!it.isOwnerPermission && !it.canExtractContent()) throw Forbidden() }
            if (pd.numberOfPages < 1) throw Broken()
        } catch (e: Throwable) { pd.close(); throw if (e is Forbidden) e else Broken() }
        return Doc(pd, kit)
    }

    class Doc internal constructor(private val pd: PDDocument, kit: FaceKit) : Closeable {
        val count = pd.numberOfPages
        private val layout = PdfLayout(kit, runCatching { pd.documentInformation.let { "${it.producer} ${it.creator}" } }.getOrDefault("").let { p -> Regex("(?i)libreoffice|openoffice|skia|chrom|cairo|pango|weasy|typst|qt |webkit|quartz|mpdf|prince").containsMatchIn(p) })
        /** خط الأصل ← الخط اللي حل مكانه. يكمل بعد قراءة كل الصفحات. */
        val fonts: List<Pair<String, String>> get() = layout.swapped.toList()

        fun size(i: Int): Pair<Float, Float> = runCatching { val p = pd.getPage(i); val b = p.cropBox; val u = unit(p); if (p.rotation % 180 != 0) b.height * u to b.width * u else b.width * u to b.height * u }.getOrDefault(595.3f to 841.9f)

        /** null = الصفحة ما فيهاش نص ينفع (صورة ممسوحة، ولا خطوط بلا جدول حروف): تنرسم وتنقرا كصورة. */
        fun page(i: Int): DPage? {
            val (w, h) = size(i)
            return try {
                val p = pd.getPage(i); var e = Engine(pd, p, w, h, 0); e.run(); e.turn()?.let { t -> val s = t % 180 != 0; e = Engine(pd, p, if (s) h else w, if (s) w else h, t); e.run() }
                val v = e.verdict(); if (v != null) { why = v; null } else { why = null; layout.page(e.w, e.h, e.glyphs, e.segs, e.fills, e.diagonals, e.pictures()) }
            } catch (e: Exception) { why = e.javaClass.simpleName; null } catch (e: OutOfMemoryError) { why = "memory"; null } catch (e: StackOverflowError) { why = "deep"; null }
        }
        /** سبب آخر صفحة رجعت null، للتجارب. */
        var why: String? = null; private set
        override fun close() { runCatching { pd.close() } }
    }

    /** خط مش موجود داخل الملف: أشكاله من خطنا اللاتيني. من غيره المكتبة تفتّش كل خطوط الهاتف وتتأخر ثواني. */
    private class Mapper(private val c: Context) : FontMapper {
        private val ttf by lazy { c.assets.open("fonts/latin.ttf").use { TTFParser(true).parse(it) } }
        override fun getTrueTypeFont(n: String?, d: PDFontDescriptor?) = FontMapping<TrueTypeFont>(ttf, true)
        override fun getFontBoxFont(n: String?, d: PDFontDescriptor?) = FontMapping<FontBoxFont>(ttf, true)
        override fun getCIDFont(n: String?, d: PDFontDescriptor?, i: PDCIDSystemInfo?) = CIDFontMapping(null, ttf, true)
    }

    private fun unit(p: PDPage) = p.userUnit.let { if (it > 0f) it else 1f }

    /** الخطوط المرفقة في التطبيق. */
    class Kit(private val c: Context) : FaceKit {
        private val paints = HashMap<String, Paint>(); private val maps = HashMap<String, java.util.BitSet>(); private val widths = HashMap<String, Float>()
        init { Fonts.init(c) }
        private fun find(k: String) = Fonts.bundled.firstOrNull { it.key == k }
        override fun exists(face: String) = find(face) != null
        // القياس بحجم كبير ثابت باش ما يدخلش تقريب الشاشة
        override fun measure(text: String, face: String, size: Float) = widths.getOrPut("$face|$text") { if (widths.size > 20000) widths.clear(); paints.getOrPut(face) { Fonts.paint(find(face) ?: Fonts.bundled[0], 200f).apply { isLinearText = true } }.measureText(text) } * size / 200f
        override fun has(face: String, cp: Int) = maps.getOrPut(face) { runCatching { c.assets.open("fonts/" + find(face)!!.file).use { cmap(it.readBytes()) } }.getOrDefault(java.util.BitSet()) }.get(cp)
    }

    /** الحروف الموجودة فعلًا في ملف الخط (Paint.hasGlyph يحسب خطوط النظام كذلك). */
    fun cmap(b: ByteArray): java.util.BitSet {
        val d = java.nio.ByteBuffer.wrap(b); val r = java.util.BitSet(); fun u16(p: Int) = d.getShort(p).toInt() and 0xFFFF
        val n = u16(4); val rec = (0 until n).map { 12 + it * 16 }.first { d.getInt(it) == 0x636D6170 }; val base = d.getInt(rec + 8)
        for (i in 0 until u16(base + 2)) {
            val t = base + d.getInt(base + 4 + i * 8 + 4)
            when (u16(t)) {
                4 -> { val sc = u16(t + 6) / 2; for (s in 0 until sc) { val e = u16(t + 14 + s * 2); val a = u16(t + 16 + sc * 2 + s * 2); if (a <= e && a != 0xFFFF) r.set(a, min(e, 0xFFFE) + 1) } }
                12 -> for (g in 0 until d.getInt(t + 12)) { val a = d.getInt(t + 16 + g * 12); val e = d.getInt(t + 20 + g * 12); if (a in 0..e && e < 0x110000) r.set(a, e + 1) }
            }
        }
        return r
    }

    // ---------- قراءة محتوى الصفحة ----------

    /** رسمة ما هيش خط مستقيم ولا مستطيل: تنرسم صورة. */
    private class Art(val box: RectF, val order: Int, val quiet: Boolean = false, val draw: (Canvas) -> Unit)
    private class Placed(val box: RectF, val order: Int, val make: () -> Pic?)

    private val COLOR = setOf("g", "G", "rg", "RG", "k", "K", "cs", "CS", "sc", "SC", "scn", "SCN")

    private class Engine(private val pd: PDDocument, private val pg: PDPage, val w: Float, val h: Float, turn: Int) : PDFGraphicsStreamEngine(pg) {
        val glyphs = ArrayList<Glyph>(); val segs = ArrayList<Seg>(); val fills = ArrayList<FillBox>(); val diagonals = ArrayList<Rule>()
        private val art = ArrayList<Art>(); private val images = ArrayList<Placed>()
        private var order = 0; private var hidden = 0; private val marks = ArrayList<Boolean>()
        private var invisible = 0; private var good = 0; private var bad = 0; private var odd = 0; private var shown = 0
        private val base: Matrix; private val pbase: PMatrix; private val k = unit(pg)
        private val fontInfo = HashMap<PDFont, PdfFont>(); private val slanted = HashMap<PdfFont, PdfFont>()

        init {
            val b = pg.cropBox; val l = b.lowerLeftX; val t = b.upperRightY; val r = b.upperRightX; val o = b.lowerLeftY
            // من إحداثيات PDF للنقاط من أعلى اليسار، مع دوران الصفحة. (a c e / b d f)
            val m = when (((pg.rotation + turn) % 360 + 360) % 360) { 90 -> floatArrayOf(0f, 1f, 1f, 0f, -o, -l); 180 -> floatArrayOf(-1f, 0f, 0f, 1f, r, -o); 270 -> floatArrayOf(0f, -1f, -1f, 0f, t, r); else -> floatArrayOf(1f, 0f, 0f, -1f, -l, t) }
            for (i in m.indices) m[i] *= k
            pbase = PMatrix(m[0], m[1], m[2], m[3], m[4], m[5])
            base = Matrix().apply { setValues(floatArrayOf(m[0], m[2], m[4], m[1], m[3], m[5], 0f, 0f, 1f)) }
        }

        fun run() {
            processPage(pg)
            for (a in runCatching { pg.annotations }.getOrDefault(emptyList())) {
                if (a is PDAnnotationPopup || a is PDAnnotationLink || a.isHidden || a.isNoView) continue
                runCatching { showAnnotation(a) }
            }
            flush()
        }

        private val dirs = IntArray(4)
        /** الصفحة مقلوبة على جنبها (أغلب الكلام عمودي): كم ندوّروها باش الكلام يصير مستقيم. */
        fun turn(): Int? { val m = dirs.indices.maxByOrNull { dirs[it] }!!; return if (m != 0 && dirs[m] > 20 && dirs[m] > dirs.sum() * .7) m * 90 else null }

        /** null = الصفحة نافعة، وإلا السبب. */
        fun verdict(): String? {
            val cover = images.maxOfOrNull { b -> max(0f, min(b.box.right, w) - max(b.box.left, 0f)) * max(0f, min(b.box.bottom, h) - max(b.box.top, 0f)) } ?: 0f
            val area = w * h
            if (good == 0) return if (invisible == 0 && bad == 0 && images.isEmpty() && art.isEmpty() && segs.isEmpty()) null else "no text"
            if (cover > area * .7f && (invisible > good || good < 40)) return "scan"
            if (bad > max(3f, (good + bad) * .05f)) return "bad map"
            val t = glyphs.joinToString("") { it.text }; val ar = t.count { PdfLayout.isAr(it) }; val la = t.count { it.isLetter() && !PdfLayout.isAr(it) }
            // خرائط حروف غلط: عربي مكتوب بحروف لاتينية معلّمة (ÇáÓáÇã)، ولا عربي ما يشبهش كلام
            if (odd > 12 && odd > la * .35f && ar < la) return "mojibake"
            if (ar > 80 && t.count { it in "اليمنوأإةه" } < ar * .22f) return "odd letters"
            return null
        }

        // ---------- النص ----------

        private var actual: String? = null; private var actualBox = RectF(); private var actualFirst: Glyph? = null; private var actualDepth = 0; private var actualRows = 0

        override fun beginMarkedContentSequence(tag: COSName?, properties: COSDictionary?) {
            var hide = false
            if (tag != null && tag.name == "OC" && properties != null) hide = runCatching { off(PDPropertyList.create(properties)) }.getOrDefault(false)
            marks += hide; if (hide) hidden++
            val t = properties?.getString("ActualText")
            if (t != null && actual == null) { actual = t; actualFirst = null; actualRows = 0; actualDepth = marks.size }
        }

        override fun endMarkedContentSequence() {
            if (marks.isEmpty()) return
            if (actual != null && marks.size == actualDepth) endActual()
            if (marks.removeAt(marks.size - 1)) hidden--
        }

        /** مجموعة حروف لها نص حقيقي واحد مكتوب في الملف: حرف واحد عريض بهالنص. */
        private fun endActual() {
            val t = PdfLayout.clean(actual!!); val f = actualFirst; actual = null; actualFirst = null
            if (f == null || held.isEmpty()) return
            val own = held.joinToString("") { it.text }; val n = t.count { !it.isWhitespace() }
            // نص بديل لسطر كامل ولا أكثر من كلمة: الحروف نفسها أدق لو معروفة
            if (t.isBlank() && held.any { !it.blank } || actualRows > 0 || t.trim().contains(' ') && own.none { it == '\uFFFD' }) { glyphs += held; good += held.count { !it.blank }; held.clear(); return }
            if (n == 0) { glyphs += held; held.clear(); return }
            val m = held.maxByOrNull { it.x1 - it.x0 }!!; val wide = held.filter { it.x1 - it.x0 > m.size * .03f }.ifEmpty { held }; val x0 = wide.minOf { it.x0 }; val x1 = wide.maxOf { it.x1 } // الحركة مرفوعة عن السطر، الحرف العريض هو الأساس
            glyphs += Glyph(x0, x1, m.y, m.size, t.trim(), m.font, m.color, m.bold); good += n; held.clear()
        }
        private val held = ArrayList<Glyph>()

        private fun off(p: PDPropertyList?): Boolean {
            val oc = pd.documentCatalog.ocProperties ?: return false
            return when (p) { is PDOptionalContentGroup -> !oc.isGroupEnabled(p); is PDOptionalContentMembershipDictionary -> p.ocGs.let { g -> g.isNotEmpty() && g.all { off(it) } }; else -> false }
        }

        override fun showForm(form: PDFormXObject) { if (runCatching { off(form.optionalContent) }.getOrDefault(false)) return; super.showForm(form) }
        override fun showTransparencyGroup(form: PDTransparencyGroup) { if (runCatching { off(form.optionalContent) }.getOrDefault(false)) return; super.showTransparencyGroup(form) }

        private fun info(f: PDFont) = fontInfo.getOrPut(f) {
            val d = f.fontDescriptor; val n = f.name ?: d?.fontName ?: "Arial"
            PdfLayout.font(n, d != null && (d.isForceBold || d.fontWeight >= 600), d?.isItalic == true || (d?.italicAngle ?: 0f) != 0f && d!!.italicAngle > -40, d?.isSerif == true)
        }

        override fun showType3Glyph(m: PMatrix, font: PDType3Font, code: Int, d: Vector) { if (!text(m, font, code, d)) super.showType3Glyph(m, font, code, d) }
        override fun showFontGlyph(m: PMatrix, font: PDFont, code: Int, d: Vector) { text(m, font, code, d) }

        /** يرجّع false لو الحرف ما تسجّلش كنص. */
        private fun text(m: PMatrix, font: PDFont, code: Int, d: Vector): Boolean {
            if (hidden > 0) return true
            val gs = graphicsState; val mode = gs.textState.renderingMode
            val t = m.multiply(pbase); val p = t.transformPoint(0f, 0f); val q = t.transformPoint(d.x, d.y)
            var size = hypot(t.shearX, t.scaleY); if (font is PDType3Font) size *= abs(font.fontMatrix.scaleY) * 1000f / 1f * .001f * max(1f, font.boundingBox?.height ?: 1f)
            var raw = runCatching { font.toUnicode(code) }.getOrNull()
            var clean = raw?.let { PdfLayout.clean(it) }
            if (raw != null && raw.isNotEmpty() && clean!!.isEmpty()) return true // رمز مخفي
            if (p.x.isNaN() || q.x.isNaN() || size < .6f) return true
            if (max(p.x, q.x) < -1 || min(p.x, q.x) > w + 1 || p.y < -size * .3f || p.y > h + size) return true
            if (mode == RenderingMode.NEITHER || mode == RenderingMode.NEITHER_CLIP || gs.nonStrokeAlphaConstant < .02) { if (!clean.isNullOrBlank()) invisible++; return true }
            val angle = atan2(q.y - p.y, q.x - p.x); val slant = atan2(t.shearY, t.scaleX)
            val a = if (hypot(q.x - p.x, q.y - p.y) > .01f) angle else slant
            val cx = (p.x + q.x) / 2; val cy = p.y - size * .3f
            if (clip().let { cx < it.left - 1 || cx > it.right + 1 || cy < it.top - size * .3f || cy > it.bottom + size * .3f }) return true
            if (!clean.isNullOrBlank()) { val z = Math.round(-a / (Math.PI.toFloat() / 2)); dirs[(z + 4) % 4]++ }
            val col = if (mode == RenderingMode.STROKE) color(gs.strokingColor, gs.alphaConstant) else color(gs.nonStrokingColor, gs.nonStrokeAlphaConstant)
            val unusable = clean == null || clean.any { it in '\uE000'..'\uF8FF' || it == '\uFFFD' }
            if (abs(a) > .03f && !clean.isNullOrBlank() || mirrored(t)) { // نص مايل ولا عمودي: Word ما يقدرش يحطه في سطر، ينرسم صورة
                good++; if (!shape(m, font, code, col, size, p, q)) drawn(t, clean!!, info(font), col, q.x - p.x, q.y - p.y); return true
            }
            // خط عادي مرسوم مايل = مائل
            val lean = !info(font).italic && abs(a) <= .03f && abs(t.shearX) > abs(t.scaleY) * .12f; val face = if (lean) slanted.getOrPut(info(font)) { info(font).let { PdfFont(it.name, it.bold, true, it.serif) } } else info(font)
            if (actual != null) {
                val f = actualFirst; if (f == null) actualFirst = Glyph(p.x, q.x, p.y, size, "", face, col) else if (abs(f.y - p.y) > size * .9f) actualRows++
                held += Glyph(min(p.x, q.x), max(p.x, q.x), p.y, size, if (unusable) "\uFFFD" else clean!!, face, col, mode == RenderingMode.FILL_STROKE); return true
            }
            if (unusable && path(m, font, code)?.first?.let { it.height() < size * .17f && abs(it.centerY() - p.y) < size * .16f && it.width() > it.height() * 1.2f } == true && glyphs.lastOrNull()?.font == face ) {
                // تطويلة زادها البرنامج باش يعبّي السطر، ما لهاش حرف: تمدّد الكلمة بس
                glyphs += Glyph(min(p.x, q.x), max(p.x, q.x), p.y, size, "", face, col); return true
            }
            if (unusable) { if (shape(m, font, code, col, size, p, q)) bad++; return font !is PDType3Font }
            if (clean!!.any { it in 'À'..'ÿ' && it != '×' && it != '÷' }) odd++
            // حركة لوحدها، ولا شكل حركة مكتوب معاه حرفه كذلك (الحرف نفسه جاي في شكل ثاني)
            if (clean.length > 1 && clean.any { PdfLayout.isMark(it) } && (abs(q.x - p.x) < size * .03f || path(m, font, code)?.first?.let { it.height() < size * .42f && (it.bottom < p.y - size * .28f || it.top > p.y + size * .03f) } == true)) clean = clean.filter { PdfLayout.isMark(it) }
            val mark = clean.isNotEmpty() && clean.all { PdfLayout.isMark(it) }
            var mx = cx; if (mark) path(m, font, code)?.let { mx = it.first.centerX() }
            val g = Glyph(min(p.x, q.x), max(p.x, q.x), p.y, size, clean, face, col, mode == RenderingMode.FILL_STROKE && gs.lineWidth > 0, mark, mx)
            glyphs += g; if (!g.blank) good++
            return true
        }

        private fun mirrored(t: PMatrix) = t.scaleX * t.scaleY - t.shearX * t.shearY > 0

        private fun path(m: PMatrix, font: PDFont, code: Int): Pair<RectF, Path>? = runCatching {
            val pa = Path(when (font) { is PDVectorFont -> font.getPath(code); is PDSimpleFont -> font.getPath(font.encoding.getName(code)); else -> return null }); if (pa.isEmpty) return null
            val t = font.fontMatrix.multiply(m).multiply(pbase)
            pa.transform(Matrix().apply { setValues(floatArrayOf(t.scaleX, t.shearX, t.translateX, t.shearY, t.scaleY, t.translateY, 0f, 0f, 1f)) })
            RectF().also { pa.computeBounds(it, true) } to pa
        }.getOrNull()

        /** يرسم شكل الحرف نفسه في مكانه. */
        private fun shape(m: PMatrix, font: PDFont, code: Int, col: Int, size: Float, p: PointF, q: PointF): Boolean {
            val (b, pa) = path(m, font, code) ?: return false; if (b.width() < .01f && b.height() < .01f) return false
            val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col or (0xFF shl 24) }
            art += Art(b, order++, true) { it.drawPath(pa, pt) }; return true
        }

        /** حرف مايل خطه مش داخل الملف: بخط الهاتف. */
        private fun drawn(t: PMatrix, s: String, f: PdfFont, col: Int, dx: Float, dy: Float) {
            val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col or (0xFF shl 24); textSize = 100f; typeface = Typeface.create(if (f.serif) Typeface.SERIF else Typeface.SANS_SERIF, if (f.bold) Typeface.BOLD else Typeface.NORMAL) }
            val m = Matrix().apply { setValues(floatArrayOf(t.scaleX, t.shearX, t.translateX, t.shearY, t.scaleY, t.translateY, 0f, 0f, 1f)) }
            val w = pt.measureText(s) / 100; val b = RectF(0f, -.25f, max(.1f, w), .9f); m.mapRect(b); val adv = hypot(dx, dy) / max(.01f, hypot(t.scaleX, t.shearY)); val fit = if (w > .01f) adv / w else 1f
            art += Art(b, order++, true) { c -> c.concat(m); c.scale(.01f * fit, -.01f); c.drawText(s, 0f, 0f, pt) }
        }

        // ---------- الألوان والقص ----------

        /** أوامر اللون نقروها نحن: المكتبة ما تعرفش إلا RGB والرمادي. اللون يتحفظ RGB جاهز في حالة الرسم. */
        override fun processOperator(op: Operator, args: MutableList<COSBase>) {
            val o = op.name; val gs = if (o in COLOR) graphicsState else null
            if (gs == null) { super.processOperator(op, args); return }
            runCatching {
                val stroke = o[0].isUpperCase(); val v = FloatArray(args.count { it is COSNumber }).also { a -> var i = 0; for (x in args) if (x is COSNumber) a[i++] = x.floatValue() }
                fun set(c: PDColor) { if (stroke) gs.strokingColor = c else gs.nonStrokingColor = c }
                fun space(c: PdfColor) { val h = PdfColor.Holder(c); if (stroke) gs.strokingColorSpace = h else gs.nonStrokingColorSpace = h }
                when (o.lowercase()) {
                    "g" -> { space(PdfColor.Gray); set(PdfColor.solid(PdfColor.Gray.rgb(v))) }
                    "rg" -> { space(PdfColor.Rgb); set(PdfColor.solid(PdfColor.Rgb.rgb(v))) }
                    "k" -> { space(PdfColor.Cmyk); set(PdfColor.solid(PdfColor.Cmyk.rgb(v))) }
                    "cs" -> { val c = PdfColor.of(args.lastOrNull(), resources); space(c); set(PdfColor.solid(c.rgb(c.first))) }
                    else -> { val h = (if (stroke) gs.strokingColorSpace else gs.nonStrokingColorSpace) as? PdfColor.Holder; val c = h?.c ?: PdfColor.Gray; val p = args.lastOrNull() as? COSName
                        set(if (p != null) PDColor(v, p, h ?: PdfColor.Holder(PdfColor.Pattern(null))) else PdfColor.solid(c.rgb(v))) }
                }
            }
        }

        private fun rgb(c: PDColor?): Int? = runCatching { if (c == null || c.isPattern) null else c.toRGB() and 0xFFFFFF }.getOrNull()
        /** اللون فوق أبيض لو فيه شفافية. */
        private fun color(c: PDColor?, alpha: Double): Int { val v = rgb(c) ?: 0; val a = alpha.toFloat().coerceIn(0f, 1f); if (a > .995f) return v
            fun m(s: Int) = (255 - (255 - (v shr s and 255)) * a).toInt()
            return m(16) shl 16 or (m(8) shl 8) or m(0) }

        private var clipFor: Any? = null; private var clipBox = RectF(); private var clipOdd = false
        /** حدود القص الحالي. */
        private fun clip(): RectF {
            val l = graphicsState.currentClippingPaths; if (clipFor === l || clipFor == l) return clipBox
            val r = RectF(0f, 0f, w, h); val b = RectF()
            for (p in l) { p.computeBounds(b, true); base.mapRect(b); r.left = max(r.left, b.left); r.top = max(r.top, b.top); r.right = min(r.right, b.right); r.bottom = min(r.bottom, b.bottom) }
            clipFor = ArrayList(l); clipBox = r; clipOdd = l.any { odd(it) }; return r
        }
        /** قص بشكل ما هوش مستطيل (زوايا مدوّرة، خط متقطع مرسوم بالقص). */
        private fun odd(p: Path): Boolean {
            val a = p.approximate(.5f); val n = a.size / 3; if (n < 4) return false; if (n > 6) return true
            for (i in 1 until n) if (abs(a[i * 3 + 1] - a[i * 3 - 2]) > .05f && abs(a[i * 3 + 2] - a[i * 3 - 1]) > .05f) return true
            return false
        }
        private fun oddClip(): Boolean { clip(); return clipOdd }
        private fun clipPaths(): List<Path> = graphicsState.currentClippingPaths.map { p -> Path(p).apply { transform(base) } }

        // ---------- الخطوط والأشكال ----------

        private var cur = Path(); private var subs = ArrayList<Sub>(); private var at = PointF(); private var rule: Path.FillType? = null
        private class Sub { val p = ArrayList<PointF>(); var curve = false; var closed = false }

        private fun pt(x: Float, y: Float): PointF { val f = floatArrayOf(x, y); base.mapPoints(f); return PointF(f[0], f[1]) }
        private fun sub() = subs.lastOrNull()?.takeIf { !it.closed } ?: Sub().also { it.p += pt(at.x, at.y); subs += it }

        override fun appendRectangle(a: PointF, b: PointF, c: PointF, d: PointF) {
            cur.moveTo(a.x, a.y); cur.lineTo(b.x, b.y); cur.lineTo(c.x, c.y); cur.lineTo(d.x, d.y); cur.close(); at = PointF(a.x, a.y)
            subs += Sub().apply { for (q in listOf(a, b, c, d)) p += pt(q.x, q.y); closed = true }
        }
        override fun moveTo(x: Float, y: Float) { cur.moveTo(x, y); at = PointF(x, y); subs += Sub().apply { p += pt(x, y) } }
        override fun lineTo(x: Float, y: Float) { if (cur.isEmpty) { moveTo(x, y); return }; sub().p += pt(x, y); cur.lineTo(x, y); at = PointF(x, y) }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { if (cur.isEmpty) moveTo(x1, y1); sub().apply { curve = true; p += pt(x1, y1); p += pt(x2, y2); p += pt(x3, y3) }; cur.cubicTo(x1, y1, x2, y2, x3, y3); at = PointF(x3, y3) }
        override fun getCurrentPoint(): PointF? = if (cur.isEmpty) null else at
        override fun closePath() { if (cur.isEmpty) return; cur.close(); subs.lastOrNull()?.let { it.closed = true; it.p.firstOrNull()?.let { f -> val i = Matrix(); base.invert(i); val a = floatArrayOf(f.x, f.y); i.mapPoints(a); at = PointF(a[0], a[1]) } } }
        override fun clip(r: Path.FillType) { rule = r }
        override fun endPath() { rule?.let { cur.fillType = it; graphicsState.intersectClippingPath(Path(cur)); clipFor = null }; rule = null; cur = Path(); subs = ArrayList() }

        /** مستطيل مستقيم الحواف ولا null. */
        private fun rect(s: Sub): RectF? {
            if (s.curve) return null; var p: List<PointF> = s.p; if (p.size == 5 && near(p[0], p[4])) p = p.subList(0, 4); if (p.size != 4) return null
            val ok = near1(p[0].x, p[1].x) && near1(p[1].y, p[2].y) && near1(p[2].x, p[3].x) && near1(p[3].y, p[0].y) || near1(p[0].y, p[1].y) && near1(p[1].x, p[2].x) && near1(p[2].y, p[3].y) && near1(p[3].x, p[0].x)
            return if (ok) RectF(p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y }) else null
        }
        private fun near1(a: Float, b: Float) = abs(a - b) < .12f
        private fun near(a: PointF, b: PointF) = near1(a.x, b.x) && near1(a.y, b.y)

        private fun cut(r: RectF): RectF? { val c = clip(); val o = RectF(max(r.left, c.left), max(r.top, c.top), min(r.right, c.right), min(r.bottom, c.bottom)); return if (o.right < o.left || o.bottom < o.top) null else o }

        private fun line(a: PointF, b: PointF, pen: Pen) {
            val x0 = min(a.x, b.x); val x1 = max(a.x, b.x); val y0 = min(a.y, b.y); val y1 = max(a.y, b.y); order++
            val flat = y1 - y0 < .25f; val up = x1 - x0 < .25f
            if (flat && up) return
            val r = cut(if (flat) RectF(x0, y0 - pen.width / 2, x1, y1 + pen.width / 2) else if (up) RectF(x0 - pen.width / 2, y0, x1 + pen.width / 2, y1) else RectF(x0, y0, x1, y1)) ?: return
            if (flat) segs += Seg(true, (y0 + y1) / 2, r.left, r.right, pen) else if (up) segs += Seg(false, (x0 + x1) / 2, r.top, r.bottom, pen) else diagonals += Rule(a.x, a.y, b.x, b.y, pen)
        }

        private fun strokeWidth(): Float { val m = graphicsState.currentTransformationMatrix; return max(.2f, graphicsState.lineWidth * sqrt(abs(m.scaleX * m.scaleY - m.shearX * m.shearY)) * k) }

        override fun strokePath() {
            if (hidden == 0 && graphicsState.alphaConstant > .02 && graphicsState.softMask == null && !graphicsState.strokingColor.isPattern) {
                val wd = strokeWidth(); val c = color(graphicsState.strokingColor, graphicsState.alphaConstant)
                val da = graphicsState.lineDashPattern?.dashArray?.filter { it > 0 } ?: emptyList()
                val sc = if (graphicsState.lineWidth > 0) wd / graphicsState.lineWidth else k
                val pen = Pen(wd, c, if (da.isEmpty()) Dash.SOLID else if (da[0] * sc < wd * 2.2f && da[0] * sc < 3.5f) Dash.DOT else Dash.DASH)
                val straight = subs.all { s -> !s.curve && (s.p.size <= 2 || s.p.zipWithNext().all { (a, b) -> near1(a.x, b.x) || near1(a.y, b.y) }) }
                val slanted = subs.count { it.p.size == 2 && !near1(it.p[0].x, it.p[1].x) && !near1(it.p[0].y, it.p[1].y) }
                if (straight && slanted <= 2 && !oddClip()) for (s in subs) { val p = if (s.closed && s.p.size > 2 && !near(s.p[0], s.p.last())) s.p + s.p[0] else s.p; p.zipWithNext().forEach { (a, b) -> line(a, b, pen) } }
                else {
                    val cap = graphicsState.lineCap; val join = graphicsState.lineJoin; val pts = da.map { it * sc }
                    paint(Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = wd; color = c or (0xFF shl 24); strokeCap = cap; strokeJoin = join; if (pts.isNotEmpty()) pathEffect = DashPathEffect((if (pts.size % 2 == 1) pts + pts else pts).toFloatArray(), 0f) }, wd / 2)
                }
            }
            endPath()
        }

        override fun fillPath(r: Path.FillType) { fill(r); endPath() }
        override fun fillAndStrokePath(r: Path.FillType) { fill(r); strokePath() }

        private fun fill(r: Path.FillType) {
            if (hidden > 0 || graphicsState.nonStrokeAlphaConstant < .02 || graphicsState.softMask != null || cur.isEmpty) return
            val pat = graphicsState.nonStrokingColor; cur.fillType = r
            if (pat != null && pat.isPattern) {
                val sh = runCatching { (resources.getPattern(pat.patternName) as? PDShadingPattern) }.getOrNull() ?: return
                val s = runCatching { shader(sh.shading, sh.matrix.multiply(PMatrix())) }.getOrNull() ?: return
                paint(Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = s.first; alpha = (graphicsState.nonStrokeAlphaConstant * 255).toInt() }, 0f, s.second); return
            }
            val c = color(pat, graphicsState.nonStrokeAlphaConstant)
            val rs = subs.filter { it.p.size > 1 }.map { rect(it) }
            if (rs.all { it != null } && rs.size <= 60 && !oddClip()) for (q in rs) box(q!!, c)
            else paint(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c or (0xFF shl 24) }, 0f)
        }

        private fun box(q: RectF, c: Int) {
            val b = cut(q) ?: return; val bw = b.width(); val bh = b.height(); order++
            if (bw < 16 && bh < 16 && bw > .2f && bh > .2f) { if (tiny.isEmpty()) tinyAt = order; tiny += b to c }
            // مستطيل رقيق = خط (حدود الجداول في Word وLibreOffice)
            if (bh <= 3.2f && bw > bh * 1.8f) segs += Seg(true, b.centerY(), b.left, b.right, Pen(max(.2f, bh), c))
            else if (bw <= 3.2f && bh > bw * 1.8f) segs += Seg(false, b.centerX(), b.top, b.bottom, Pen(max(.2f, bw), c))
            else if (bw <= 3.2f && bh <= 3.2f) { if (bw > .05f && bh > .05f) dotsAt += b to c }
            else {
                // أبيض على صفحة بيضا ما ينشافش
                if (c == 0xFFFFFF && fills.none { it.x < b.right && it.x + it.w > b.left && it.y < b.bottom && it.y + it.h > b.top } && images.none { RectF.intersects(it.box, b) } && art.none { RectF.intersects(it.box, b) }) return
                fills += FillBox(b.left, b.top, bw, bh, c)
            }
        }
        /** مربعات صغيرة: زوايا حدود ولا نقاط خط منقّط. */
        private val dotsAt = ArrayList<Pair<RectF, Int>>(); private val tiny = ArrayList<Pair<RectF, Int>>(); private var tinyAt = 0

        private fun flush() {
            // نقاط على نفس الصف أو العمود = خط منقّط؛ البقية زوايا تتجاهل
            val used = HashSet<Int>()
            for (hz in listOf(true, false)) dotsAt.indices.filter { it !in used }.groupBy { i -> val b = dotsAt[i].first; Math.round((if (hz) b.centerY() else b.centerX()) * 4) }.values.forEach { g ->
                val s = g.sortedBy { if (hz) dotsAt[it].first.left else dotsAt[it].first.top }; var i = 0
                while (i < s.size) { var j = i
                    fun lo(x: Int) = dotsAt[s[x]].first.let { if (hz) it.left else it.top }
                    fun hi(x: Int) = dotsAt[s[x]].first.let { if (hz) it.right else it.bottom }
                    while (j + 1 < s.size && lo(j + 1) - hi(j) in .2f..4.5f) j++
                    if (j - i >= 5) { val b = dotsAt[s[i]].first; segs += Seg(hz, if (hz) b.centerY() else b.centerX(), lo(i), hi(j), Pen(min(b.width(), b.height()), dotsAt[s[i]].second, Dash.DOT)); for (x in i..j) used += s[x] }
                    i = j + 1 } }
            codes()
        }

        /** باركود أو رمز مربّع مرسوم بمستطيلات كثيرة متلاصقة: صورة وحدة، مش جدول. */
        private fun codes() {
            if (tiny.size > 60) {
                val bx = RectF(tiny.minOf { it.first.left }, tiny.minOf { it.first.top }, tiny.maxOf { it.first.right }, tiny.maxOf { it.first.bottom }); val ink = tiny.sumOf { (it.first.width() * it.first.height()).toDouble() }
                if (ink > bx.width() * bx.height() * .2) {
                    val all = tiny.toList(); fun inside(x0: Float, y0: Float, x1: Float, y1: Float) = all.any { (r, _) -> x0 > r.left - .1f && x1 < r.right + .1f && y0 > r.top - .1f && y1 < r.bottom + .1f }
                    fills.removeAll { inside(it.x, it.y, it.x + it.w, it.y + it.h) }; segs.removeAll { g -> if (g.horiz) inside(g.a, g.pos, g.b, g.pos) else inside(g.pos, g.a, g.pos, g.b) }
                    art += Art(bx, tinyAt) { c -> val p = Paint(); for ((r, k) in all) { p.color = k or (0xFF shl 24); c.drawRect(r, p) } }
                }
            }
            val v = segs.filter { !it.horiz && it.b - it.a in 8f..140f }.groupBy { Math.round(it.a) to Math.round(it.b) }.values.filter { it.size >= 14 }
            for (g in v) { val s = g.sortedBy { it.pos }; if (s.zipWithNext().any { (a, b) -> b.pos - a.pos > 12 }) continue
                val bars = s.map { RectF(it.pos - it.pen.width / 2, it.a, it.pos + it.pen.width / 2, it.b) to it.pen.color } + fills.filter { it.h < 141 && it.w < 14 && abs(it.y - s[0].a) < 1.5f }.map { RectF(it.x, it.y, it.x + it.w, it.y + it.h) to it.color }
                segs.removeAll(s.toSet()); fills.removeAll { it.h < 141 && it.w < 14 && abs(it.y - s[0].a) < 1.5f }
                val bx = RectF(bars.minOf { it.first.left }, bars.minOf { it.first.top }, bars.maxOf { it.first.right }, bars.maxOf { it.first.bottom })
                art += Art(bx, order++) { c -> val p = Paint(); for ((r, k) in bars) { p.color = k or (0xFF shl 24); c.drawRect(r, p) } } }
        }

        /** يحفظ الشكل الحالي للرسم في صورة. */
        private fun paint(p: Paint, grow: Float, band: Path? = null) {
            val pa = Path(cur); pa.transform(base); val b = RectF(); pa.computeBounds(b, true); b.inset(-grow, -grow); val r = cut(b) ?: return
            if (r.width() < .05f && r.height() < .05f) return
            // أبيض بالكامل تحت الكلام: ما يزيدش شي
            if (p.style == Paint.Style.FILL && p.shader == null && p.color == -1 && art.none { RectF.intersects(it.box, r) } && images.none { RectF.intersects(it.box, r) } && fills.none { it.x < r.right && it.x + it.w > r.left && it.y < r.bottom && it.y + it.h > r.top }) return
            val cl = clipPaths() + listOfNotNull(band); art += Art(r, order++) { c -> c.save(); for (q in cl) c.clipPath(q); c.drawPath(pa, p); c.restore() }
        }

        override fun shadingFill(name: COSName) {
            if (hidden > 0 || graphicsState.softMask != null) return
            val s = runCatching { shader(resources.getShading(name), graphicsState.currentTransformationMatrix) }.getOrNull() ?: return
            val r = RectF(clip()); if (r.width() <= 0 || r.height() <= 0) return; val cl = clipPaths() + listOfNotNull(s.second)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = s.first; alpha = (graphicsState.nonStrokeAlphaConstant * 255).toInt() }
            art += Art(r, order++) { c -> c.save(); for (q in cl) c.clipPath(q); c.drawRect(r, p); c.restore() }
        }

        /** التدرّج، وحدوده لو ما يمتدش برّا نقاطه. */
        private fun shader(s: PDShading, m: PMatrix): Pair<Shader, Path?>? {
            if (s !is PDShadingType2) return null
            val co = s.coords.toFloatArray(); val dm = s.domain?.toFloatArray() ?: floatArrayOf(0f, 1f); val n = 32; val cs = PdfColor.of(s.cosObject.let { (it as? COSDictionary)?.getDictionaryObject(COSName.COLORSPACE) }, resources)
            val cols = IntArray(n + 1) { i -> val v = s.evalFunction(dm[0] + (dm[1] - dm[0]) * i / n); cs.rgb(v) or (0xFF shl 24) }; val pos = FloatArray(n + 1) { it.toFloat() / n }
            val t = m.multiply(pbase); val lm = Matrix().apply { setValues(floatArrayOf(t.scaleX, t.shearX, t.translateX, t.shearY, t.scaleY, t.translateY, 0f, 0f, 1f)) }
            val g = if (s is PDShadingType3) { val r = max(co[5], co[2]); if (r <= 0) return null
                val inv = co[2] > co[5]; val c2 = if (inv) IntArray(n + 1) { cols[n - it] } else cols; val cx = if (inv) co[0] else co[3]; val cy = if (inv) co[1] else co[4]; val r0 = min(co[2], co[5]) / r
                RadialGradient(cx, cy, r, c2, FloatArray(n + 1) { r0 + (1 - r0) * pos[it] }, Shader.TileMode.CLAMP) }
            else LinearGradient(co[0], co[1], co[2], co[3], cols, pos, Shader.TileMode.CLAMP)
            g.setLocalMatrix(lm); val ex = s.extend?.let { a -> (0 until a.size()).map { (a.getObject(it) as? COSBoolean)?.value == true } } ?: listOf(false, false); var band: Path? = null
            if (ex.size == 2 && !(ex[0] && ex[1])) {
                band = Path(); if (s is PDShadingType3) { if (!ex[1] || co[2] > co[5]) band.addCircle(if (co[2] > co[5]) co[0] else co[3], if (co[2] > co[5]) co[1] else co[4], max(co[2], co[5]), Path.Direction.CW) else band = null }
                else { val dx = co[2] - co[0]; val dy = co[3] - co[1]; val l = max(.001f, hypot(dx, dy)); val f = 5000f / l; val a0 = if (ex[0]) -f else 0f; val a1 = if (ex[1]) 1 + f else 1f; val nx = -dy * f; val ny = dx * f
                    band.moveTo(co[0] + dx * a0 + nx, co[1] + dy * a0 + ny); band.lineTo(co[0] + dx * a1 + nx, co[1] + dy * a1 + ny); band.lineTo(co[0] + dx * a1 - nx, co[1] + dy * a1 - ny); band.lineTo(co[0] + dx * a0 - nx, co[1] + dy * a0 - ny); band.close() }
                band?.transform(lm)
            }
            return g to band
        }

        // ---------- الصور ----------

        override fun drawImage(im: PDImage) {
            if (hidden > 0 || graphicsState.nonStrokeAlphaConstant < .02) return
            val t = graphicsState.currentTransformationMatrix.multiply(pbase); val c = listOf(t.transformPoint(0f, 0f), t.transformPoint(1f, 0f), t.transformPoint(0f, 1f), t.transformPoint(1f, 1f))
            val full = RectF(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }); val vis = cut(full) ?: return
            if (vis.width() < .3f || vis.height() < .3f) return
            // صورة ممطوطة رقيقة = خط
            if (im.width <= 2 && im.height <= 2 && !im.isStencil && im is PDImageXObject && im.softMask == null) { val px = runCatching { PdfImage.bitmap(im, 0, 1, resources)?.getPixel(0, 0)?.and(0xFFFFFF) }.getOrNull(); if (px != null) { box(full, px); return } }
            val upright = abs(t.shearX) < .02f * abs(t.scaleY) && abs(t.shearY) < .02f * abs(t.scaleX) && t.scaleX > 0 && t.scaleY < 0
            val whole = abs(vis.width() - full.width()) < 1f && abs(vis.height() - full.height()) < 1f
            val al = graphicsState.nonStrokeAlphaConstant; val stencil = color(graphicsState.nonStrokingColor, 1.0); val cl = clipPaths().takeIf { l -> l.any { odd(it) } }
            val rs = resources; images += Placed(vis, order++) {
                val x = im as? PDImageXObject; val dct = x != null && jpeg(x) && !im.isStencil && x.softMask == null && x.mask == null && x.colorKeyMask == null && im.decode == null
                val need = max(im.width / full.width(), im.height / full.height()) // بكسل لكل نقطة
                if (upright && whole && al > .98 && dct && cl == null && need < 7f && PdfImage.space(im, rs).n.let { it == 1 || it == 3 }) {
                    val raw = im.createInputStream(listOf("DCTDecode", "DCT")).use { it.readBytes() }
                    if (raw.size > 100 && raw[0] == 0xFF.toByte()) return@Placed Pic(full.left, full.top, full.width(), full.height(), raw, "jpeg")
                }
                val s = min(4.2f, need).coerceAtLeast(1f) // إلى 300 نقطة في البوصة
                val bm = PdfImage.bitmap(im, stencil, max(1, (need / s).toInt()), rs) ?: return@Placed null
                if (upright && whole && al > .98 && cl == null && need <= s * 1.4f) return@Placed Pic(full.left, full.top, full.width(), full.height(), encode(bm, dct), if (dct) "jpeg" else "png")
                val ow = ceil(vis.width() * s).toInt().coerceIn(1, 4000); val oh = ceil(vis.height() * s).toInt().coerceIn(1, 4000)
                val o = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888); val cv = Canvas(o); cv.scale(ow / vis.width(), oh / vis.height()); cv.translate(-vis.left, -vis.top); cl?.forEach { cv.clipPath(it) }
                cv.concat(Matrix().apply { setValues(floatArrayOf(t.scaleX, t.shearX, t.translateX, t.shearY, t.scaleY, t.translateY, 0f, 0f, 1f)) }); cv.concat(Matrix().apply { setValues(floatArrayOf(1f / bm.width, 0f, 0f, 0f, -1f / bm.height, 1f, 0f, 0f, 1f)) })
                cv.drawBitmap(bm, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = (al * 255).toInt() }); bm.recycle()
                val jpg = dct && upright && cl == null && al > .98
                Pic(vis.left, vis.top, vis.width(), vis.height(), encode(o, jpg), if (jpg) "jpeg" else "png")
            }
        }

        private fun jpeg(x: PDImageXObject) = x.stream.filters?.lastOrNull()?.name.let { it == "DCTDecode" || it == "DCT" }

        private fun encode(b: Bitmap, jpg: Boolean) = ByteArrayOutputStream().also { b.compress(if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, if (jpg) 90 else 100, it) }.toByteArray().also { b.recycle() }

        /** الصور، والرسومات المتقاربة كل مجموعة في صورة شفافة. */
        fun pictures(): List<Pic> {
            val out = ArrayList<Pair<Int, Pic>>()
            for (i in images) runCatching { i.make() }.getOrNull()?.let { out += i.order to it }
            val par = IntArray(art.size) { it }; fun f(x: Int): Int { var y = x; while (par[y] != y) y = par[y]; par[x] = y; return y }
            val ix = art.indices.sortedBy { art[it].box.left }
            for (a in ix.indices) for (b in a + 1 until ix.size) { val p = art[ix[a]].box; val q = art[ix[b]].box; if (q.left > p.right + 4) break; if (q.top < p.bottom + 4 && q.bottom > p.top - 4) par[f(ix[a])] = f(ix[b]) }
            for (g in art.indices.groupBy { f(it) }.values) {
                val r = RectF(art[g[0]].box); for (i in g) r.union(art[i].box); r.inset(-.6f, -.6f); r.left = max(0f, r.left); r.top = max(0f, r.top); r.right = min(w, r.right); r.bottom = min(h, r.bottom)
                if (r.width() < .5f || r.height() < .5f) continue
                // الشعار: مستطيلاته وخطوطه اللي داخله تنرسم معاه بترتيبها، لو ما فيهاش كلام
                val s = min(200f / 72, 2400f / max(r.width(), r.height())).coerceAtLeast(1.2f)
                val bm = Bitmap.createBitmap(ceil(r.width() * s).toInt(), ceil(r.height() * s).toInt(), Bitmap.Config.ARGB_8888)
                val c = Canvas(bm); c.scale(bm.width / r.width(), bm.height / r.height()); c.translate(-r.left, -r.top)
                for (i in g.sortedBy { art[it].order }) { c.save(); art[i].draw(c); c.restore() }
                out += art[g.minByOrNull { art[it].order }!!].order to Pic(r.left, r.top, r.width(), r.height(), encode(bm, false), "png")
            }
            return out.sortedBy { it.first }.map { it.second }
        }
    }
}
