package ly.emad.matn.editor

import android.graphics.Typeface
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import ly.emad.matn.model.Face
import ly.emad.matn.model.Fmt
import ly.emad.matn.model.Look
import ly.emad.matn.model.ParaStyle

/** خطوط المستند. [key] يتغيّر إذا تغيّرت الخطوط، فيُعاد التخطيط. الملفات تُفتح عند أول استعمال. */
class EditorFonts(val key: Any?, val get: (Face?, Boolean) -> Typeface?) {
    constructor(one: Typeface?) : this(one, { _, _ -> one })
    override fun equals(other: Any?) = other is EditorFonts && other.key == key
    override fun hashCode() = key.hashCode()
}

/** تنسيق مقطع على الشاشة. القياس يتبع الخط والحجم، واللون يُقرأ وقت الرسم فيتبدل مع الوضع الداكن بلا تخطيط جديد. */
internal class RunSpan(private val e: EditorEngine, private val f: Fmt, private val look: Look) : MetricAffectingSpan() {
    override fun updateMeasureState(p: TextPaint) {
        val bold = f.bold || look != Look.BODY
        if (f.face != null || f.bold) p.typeface = e.fonts.get(f.face, bold)
        if (f.size > 0) p.textSize = e.size * f.size / Look.BODY.size
        if (f.italic) p.textSkewX = -.2f
    }
    override fun updateDrawState(p: TextPaint) { updateMeasureState(p); f.ink?.let { p.color = if (e.dark) it.dark else it.light }; if (f.underline) p.isUnderlineText = true }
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
    val headings: Boolean, val rtl: Boolean, val canIndent: Boolean, val canOutdent: Boolean,
)
