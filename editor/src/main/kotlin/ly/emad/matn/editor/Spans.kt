package ly.emad.matn.editor

import android.graphics.Paint
import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import ly.emad.matn.model.Face
import ly.emad.matn.model.Fmt
import ly.emad.matn.model.Ink
import ly.emad.matn.model.Look
import ly.emad.matn.model.ParaStyle
import ly.emad.matn.model.Runs
import ly.emad.matn.model.Scripts
import kotlin.math.max
import kotlin.math.min

/** خطوط المستند. [key] يتغيّر إذا تغيّرت الخطوط، فيُعاد التخطيط. الملفات تُفتح عند أول استعمال. */
class EditorFonts(val key: Any?, val get: (Face?, Boolean) -> Typeface?) {
    constructor(one: Typeface?) : this(one, { _, _ -> one })
    override fun equals(other: Any?) = other is EditorFonts && other.key == key
    override fun hashCode() = key.hashCode()
}

/** اللون لا يغيّر القياس، ويُقرأ وقت الرسم، فيتبدل مع الوضع الداكن بلا تخطيط جديد. */
internal class InkSpan(private val e: EditorEngine, private val ink: Ink) : CharacterStyle() {
    override fun updateDrawState(p: TextPaint) { p.color = e.shade(ink) }
}
/** جزء من كلمة له لون غير لون باقيها. لا يصير مقطعًا وحده، بل يُلوَّن وقت الرسم، فتبقى الكلمة بشكلها كاملة. */
internal class Tint(val from: Int, val to: Int, val ink: Ink, /** يبدأ مع أول الكلمة أو ينتهي مع آخرها، فيتبعه ما يخرج من الحرف عن مكانه. */ val first: Boolean, val last: Boolean)
/** خط تحت الكلام في سطر واحد: ارتفاعه وسماكته واحدة ولو اختلفت الخطوط واللغات فوقه. [ink] فارغ يعني لون الفقرة. */
internal class Rule(val from: Int, val to: Int, val line: Int, val y: Float, val thick: Float, val ink: Ink?)
/** الخط والحجم والغامق والمائل. */
internal class RunSpan(private val e: EditorEngine, private val f: Fmt, private val look: Look) : MetricAffectingSpan() {
    override fun updateMeasureState(p: TextPaint) {
        val bold = f.bold || look != Look.BODY
        if (f.face != null || f.bold) p.typeface = e.fonts.get(f.face, bold)
        if (f.size > 0) p.textSize = e.size * f.size / Look.BODY.size
        if (f.italic) p.textSkewX = -.2f
    }
    override fun updateDrawState(p: TextPaint) = updateMeasureState(p)
}
/** يقرأ ارتفاع كل سطر كما يحسبه النظام ولا يغيّره. */
internal class LineSizes : android.text.style.LineHeightSpan {
    val at = HashMap<Int, IntArray>()
    override fun chooseHeight(t: CharSequence?, start: Int, end: Int, from: Int, v: Int, f: Paint.FontMetricsInt) { at[start] = intArrayOf(-f.ascent, f.descent) }
}
/** يضع لكل سطر ما فوق خطه وما تحته. أعلى أول سطر وأسفل آخر سطر يبقيان على الأقل كما كانا، فلا يُقص حرف. */
internal class LineFit(private val lines: Map<Int, Int>, private val top: IntArray, private val low: IntArray, /** ما يُضاف تحت آخر سطر، فتتباعد الفقرات القصيرة أيضًا. */ private val more: Int) : android.text.style.LineHeightSpan {
    override fun chooseHeight(t: CharSequence?, start: Int, end: Int, from: Int, v: Int, f: Paint.FontMetricsInt) { val k = lines[start] ?: return; f.ascent = -top[k]; f.descent = low[k]; f.top = min(f.top, f.ascent); if (k == low.lastIndex) f.bottom += more; f.bottom = max(f.bottom, f.descent) }
}
/** يرسم الحرف بشكله داخل الكلمة: أولها أو وسطها أو آخرها. */
internal class FormSpan(private val form: String) : MetricAffectingSpan() {
    override fun updateMeasureState(p: TextPaint) { p.fontFeatureSettings = form }
    override fun updateDrawState(p: TextPaint) { p.fontFeatureSettings = form }
}
/** ما يغيّر القياس من التنسيق. */
private fun Fmt.metric() = copy(underline = false, ink = null, mark = null)

/**
 * يضع التنسيق على نص الفقرة. أندرويد يشكّل كل مقطع مختلف التنسيق وحده، ولو كان الاختلاف في اللون فقط، فتنقطع حروف الكلمة العربية ويضيع تقارب الحروف اللاتينية.
 * لذلك لا يُقسم النص إلا حيث يتغيّر القياس: الخط والحجم والغامق والمائل. وهناك وحده تأخذ حروف الكلمة أشكالها المتصلة صراحة. واللون الذي ينتهي وسط كلمة يُعاد في القائمة ليُرسم فوقها.
 */
internal fun dress(own: SpannableString, runs: Runs, e: EditorEngine, look: Look): List<Tint> {
    val n = own.length; var scripts: Scripts? = null; val cuts = java.util.BitSet()
    fun put(a: Int, z: Int, m: Fmt) {
        if (a > 0) { cuts.set(a); if (joins(own, a)) join(own, a) }
        if (m.latin == null || m.latin == m.face) { if (!m.copy(latin = null).plain) own.setSpan(RunSpan(e, m, look), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        else { val s = scripts ?: Scripts.of(own).also { scripts = it }; val l = m.copy(face = m.latin, latin = null); val r = m.copy(latin = null)
            s.forEach(a, z) { u, v, latin -> val x = if (latin) l else r; if (!x.plain) own.setSpan(RunSpan(e, x, look), u, v, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } }
    }
    var from = 0; var last: Fmt? = null
    runs.forEach { a, _, f -> if (a < n) { val m = f.metric(); if (last != null && m != last) { put(from, a, last!!); from = a }; last = m } }
    last?.let { if (n > from) put(from, n, it) }
    // الألوان
    val out = ArrayList<Tint>(); fun solid(i: Int) = !own[i].isWhitespace()
    fun inside(at: Int) = at in 1 until n && !cuts[at] && solid(at - 1) && solid(at)
    var i = 0
    while (i < runs.count) {
        val a = runs.startOf(i); val ink = runs.fmtOf(i).ink; while (i + 1 < runs.count && runs.fmtOf(i + 1).ink == ink) i++
        val z = minOf(runs.endOf(i), n); i++; if (ink == null || a >= z) continue
        var x = a; var y = z
        if (inside(a)) while (x < z && solid(x) && (x == a || !cuts[x])) x++
        if (inside(z)) while (y > x && solid(y - 1) && (y == z || !cuts[y])) y--
        if (x > a) out += Tint(a, x, ink, !inside(a), !inside(x)); if (y > x) own.setSpan(InkSpan(e, ink), x, y, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (z > y) out += Tint(y, z, ink, !inside(y), !inside(z))
    }
    return out
}
/** خطوط ما تحته خط، سطرًا سطرًا. المكان والسماكة من أعمق خط بين ما فوقها، فلا ينكسر الخط بين العربي والإنجليزي. */
internal fun rules(l: Layout, runs: Runs): List<Rule> {
    val out = ArrayList<Rule>(); val t = l.text as? Spanned ?: return out; val n = t.length; val p = TextPaint(); var i = 0
    while (i < runs.count) {
        if (!runs.fmtOf(i).underline) { i++; continue }
        val first = i; while (i + 1 < runs.count && runs.fmtOf(i + 1).underline) i++
        val a = runs.startOf(first); val z = minOf(runs.endOf(i), n); val until = i; i++; if (a >= z) continue
        for (k in l.getLineForOffset(a)..l.getLineForOffset(z - 1)) {
            val x = maxOf(a, l.getLineStart(k)); val y = minOf(z, l.getLineVisibleEnd(k)); if (y <= x) continue
            var deep = 0f; var thick = 1f; var s = x
            while (s < y) { val next = t.nextSpanTransition(s, y, MetricAffectingSpan::class.java); p.set(l.paint); for (q in t.getSpans(s, next, MetricAffectingSpan::class.java)) q.updateMeasureState(p); deep = maxOf(deep, p.underlinePosition); thick = maxOf(thick, (p as Paint).underlineThickness)   /* في TextPaint حقل بالاسم نفسه قيمته صفر */; s = next }
            val at = Math.round(l.getLineBaseline(k) + deep).toFloat(); val h = Math.round(thick).toFloat(); var r = first
            while (r <= until) { val ink = runs.fmtOf(r).ink; val u = maxOf(x, runs.startOf(r)); while (r < until && runs.fmtOf(r + 1).ink == ink) r++; val v = minOf(y, runs.endOf(r)); if (v > u) out += Rule(u, v, k, at, h, ink); r++ }
        }
    }
    return out
}
private fun type(c: Char) = UCharacter.getIntPropertyValue(c.code, UProperty.JOINING_TYPE)
private fun mark(c: Char) = type(c) == UCharacter.JoiningType.TRANSPARENT
private fun forward(t: Int) = t == UCharacter.JoiningType.DUAL_JOINING || t == UCharacter.JoiningType.JOIN_CAUSING || t == UCharacter.JoiningType.LEFT_JOINING
private fun backward(t: Int) = t == UCharacter.JoiningType.DUAL_JOINING || t == UCharacter.JoiningType.JOIN_CAUSING || t == UCharacter.JoiningType.RIGHT_JOINING
/** هل يتصل ما قبل [at] بما بعده؟ */
private fun joins(t: CharSequence, at: Int): Boolean { var a = at - 1; while (a > 0 && mark(t[a])) a--; var b = at; while (b < t.length - 1 && mark(t[b])) b++; return forward(type(t[a])) && backward(type(t[b])) }
private fun join(own: SpannableString, at: Int) {
    var a = at; while (a > 0 && at - a < 60 && (mark(own[a]) || joins(own, a))) a--
    var z = at; while (z < own.length && z - at < 60 && (mark(own[z]) || joins(own, z))) z++
    var i = a
    while (i < z) {
        var k = i + 1; while (k < z && mark(own[k])) k++
        // «لا» حرف واحد مركّب، فلا يُفصل
        if (own[i] == 'ل' && k < z && own[k] in "اأإآٱ") { k++; while (k < z && mark(own[k])) k++ }
        val before = i > a; val after = k < z; val lam = own[i] == 'ل' && k - i > 1 && (i + 1 until k).any { own[it] in "اأإآٱ" }
        val form = if (lam) (if (before) "medi" else null) else if (before && after) "medi" else if (before) "fina" else if (after) "init" else null
        if (form != null && own.getSpans(i, i + 1, FormSpan::class.java).isEmpty()) own.setSpan(FormSpan("'isol' 0, '$form' 1"), i, k, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        i = k
    }
}
/** مسافة زائدة بين كلمات سطر واحد حتى يمتلئ. القياس نفسه يتغيّر، فيبقى المؤشر والتحديد في مكانهما الصحيح. */
internal class WordGap(private val px: Float) : MetricAffectingSpan() {
    override fun updateMeasureState(p: TextPaint) { p.wordSpacing = px }
    override fun updateDrawState(p: TextPaint) { p.wordSpacing = px }
}

/** تنسيق ما عند المؤشر أو داخل التحديد. القيم المختلفة داخل التحديد تُعرف من حقول same. */
data class Current(
    val fmt: Fmt, val bold: Boolean, val italic: Boolean, val underline: Boolean, val sameInk: Boolean, val sameMark: Boolean, val sameFace: Boolean, val sameSize: Boolean,
    /** الحجم الظاهر بالنقاط، بعد نمط الفقرة. */
    val size: Int,
    val style: ParaStyle, val sameLook: Boolean, val sameAlign: Boolean, val sameList: Boolean, val sameDirection: Boolean,
    /** التحديد كله عناوين، والعنوان غامق دائمًا. */
    val headings: Boolean, val rtl: Boolean, val canIndent: Boolean, val canOutdent: Boolean, val sameLatin: Boolean = true, val sameLine: Boolean = true,
)
