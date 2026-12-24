package ly.emad.khana

/**
 * صفحة مفكوكة لعناصرها، بالنقاط (1/72 بوصة) من الزاوية العليا اليسرى. تطلع من صورة أو من PDF، وDocxOut يكتبها ملف Word.
 * ما فيه شي من أندرويد هنا، باش يتجرّب على الكمبيوتر كذلك.
 */

/**
 * قطعة نص بتنسيق واحد، بترتيب القراءة. font: اسم الخط اللي ينكتب في Word. face: مفتاح الخط المرفق اللي يندمج في الملف (null = ما يندمجش).
 * scale: عرض الحروف بالمئة (w:w) باش السطر ياخذ نفس عرضه في الأصل. unsure: كلمة قراءتها مش أكيدة، تتعلّم بالأصفر.
 * rise: مرفوع عن خط الكتابة بالنقاط (م²)، سالب = منزّل. spacing: فراغ زايد بين الحروف بالنقاط.
 * ltr: اتجاه القطعة معروف (true من اليسار)، null = DocxOut يعرفه من الحروف.
 */
data class TRun(val text: String, val font: String, val face: String?, val size: Float, val bold: Boolean = false, val italic: Boolean = false,
               val underline: Boolean = false, val color: Int = 0, val scale: Int = 100, val unsure: Boolean = false, val rise: Float = 0f,
               val spacing: Float = 0f, val ltr: Boolean? = null)

/** نص في سطر واحد: من x0 إلى x1 وخط كتابته baseline. */
class TLine(val x0: Float, val x1: Float, val baseline: Float, val size: Float, val runs: List<TRun>, val rtl: Boolean) {
    val top get() = baseline - size * .75f
    val bottom get() = baseline + size * .25f
    val text get() = runs.joinToString("") { it.text }
}

enum class Dash { SOLID, DASH, DOT, DOUBLE }
/** حد خانة أو سطر مرسوم. DOUBLE: خطين، وwidth سمك الواحد منهم. */
data class Pen(val width: Float, val color: Int, val dash: Dash = Dash.SOLID) {
    /** السمك اللي ياخذه الحد كامل. */
    val full get() = if (dash == Dash.DOUBLE) width * 3 else width
}
/** سطر مرسوم أفقي أو عمودي أو مايل (برّا الجداول). */
class Rule(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val stroke: Pen)
/** مستطيل ملوّن ورا الكلام. */
class FillBox(val x: Float, val y: Float, val w: Float, val h: Float, val color: Int)
/** صورة في مكانها (شعار، ختم، توقيع)، ورا الكلام. ext: png ولا jpeg. */
class Pic(val x: Float, val y: Float, val w: Float, val h: Float, val bytes: ByteArray, val ext: String = "png")

/** خانة جدول: col يتحسب من اليسار. الحدود null = ما فيش خط. */
class TCell(val row: Int, val col: Int, val rowSpan: Int = 1, val colSpan: Int = 1, val lines: List<TLine> = emptyList(), val fill: Int? = null,
           val top: Pen? = null, val left: Pen? = null, val bottom: Pen? = null, val right: Pen? = null)
/** جدول: xs حدود الأعمدة من اليسار، ys حدود الصفوف. كل مكان في الشبكة لازم تغطيه خانة وحدة. rtl: العمود الأول على اليمين. */
class TTable(val xs: FloatArray, val ys: FloatArray, val cells: List<TCell>, val rtl: Boolean)

class DPage(val w: Float, val h: Float, val lines: List<TLine>, val tables: List<TTable> = emptyList(), val rules: List<Rule> = emptyList(),
            val fills: List<FillBox> = emptyList(), val pics: List<Pic> = emptyList())
