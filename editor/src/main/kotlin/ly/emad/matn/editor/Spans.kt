package ly.emad.matn.editor

import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import ly.emad.matn.model.Face
import ly.emad.matn.model.Fmt
import ly.emad.matn.model.Look
import ly.emad.matn.model.ParaStyle
import ly.emad.matn.model.Runs
import ly.emad.matn.model.Scripts

/** خطوط المستند. [key] يتغيّر إذا تغيّرت الخطوط، فيُعاد التخطيط. الملفات تُفتح عند أول استعمال. */
class EditorFonts(val key: Any?, val get: (Face?, Boolean) -> Typeface?) {
    constructor(one: Typeface?) : this(one, { _, _ -> one })
    override fun equals(other: Any?) = other is EditorFonts && other.key == key
    override fun hashCode() = key.hashCode()
}

/** اللون والخط السفلي لا يغيّران القياس. واللون يُقرأ وقت الرسم، فيتبدل مع الوضع الداكن بلا تخطيط جديد. */
internal class InkSpan(private val e: EditorEngine, private val f: Fmt) : CharacterStyle() {
    override fun updateDrawState(p: TextPaint) { f.ink?.let { p.color = if (e.dark) it.dark else it.light }; if (f.underline) p.isUnderlineText = true }
}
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
/** يرسم الحرف بشكله داخل الكلمة: أولها أو وسطها أو آخرها. */
internal class FormSpan(private val form: String) : MetricAffectingSpan() {
    override fun updateMeasureState(p: TextPaint) { p.fontFeatureSettings = form }
    override fun updateDrawState(p: TextPaint) { p.fontFeatureSettings = form }
}
/** ما يغيّر القياس من التنسيق. */
private fun Fmt.metric() = copy(underline = false, ink = null, mark = null)

/**
 * يضع التنسيق على نص الفقرة. أندرويد يشكّل كل مقطع مختلف التنسيق وحده، ولو كان الاختلاف في اللون فقط، فلو نُسّق نصف كلمة عربية انقطعت حروفها عند الحد.
 * لذلك تأخذ حروف تلك الكلمة وحدها أشكالها المتصلة صراحة.
 */
internal fun dress(own: SpannableString, runs: Runs, e: EditorEngine, look: Look) {
    val n = own.length; var last: Fmt? = null; var scripts: Scripts? = null
    runs.forEach { a, b, f ->
        val z = minOf(b, n); val m = f.metric()
        if (z > a) {
            if (m.latin == null || m.latin == m.face) { if (!m.copy(latin = null).plain) own.setSpan(RunSpan(e, m, look), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            else { val s = scripts ?: Scripts.of(own).also { scripts = it }; val l = m.copy(face = m.latin, latin = null); val r = m.copy(latin = null)
                s.forEach(a, z) { u, v, latin -> val x = if (latin) l else r; if (!x.plain) own.setSpan(RunSpan(e, x, look), u, v, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } }
            if (f.ink != null || f.underline) own.setSpan(InkSpan(e, f), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val shown = f.copy(mark = null); if (last != null && last != shown && a > 0 && joins(own, a)) join(own, a)
            last = shown
        }
    }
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
    val headings: Boolean, val rtl: Boolean, val canIndent: Boolean, val canOutdent: Boolean, val sameLatin: Boolean = true,
)
