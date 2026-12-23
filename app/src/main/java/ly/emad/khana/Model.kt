package ly.emad.khana

import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject

/** نوع الملف الأصلي، والنسخة الجديدة ترجع بنفس النوع. */
enum class Kind { IMAGE, PDF, DOCX }

/** دور النص في النموذج: عنوان ثابت (الاسم:) ولا قيمة معبّية ولا غيره. */
enum class Role { LABEL, VALUE, OTHER }

/**
 * نص واحد في النموذج يتعدّل (كلمة ولا مجموعة كلمات متلاصقة في نفس السطر).
 * box: حدود الحبر الحقيقي بالبكسل في صورة الصفحة. baseline: خط الكتابة. size: حجم الخط بالبكسل.
 * في ملفات Word: page = رقم الفقرة، والحدود فاضية.
 */
class Item(
    val id: Int,
    val page: Int,
    val text: String,
    val box: RectF,
    val conf: Float,
    val role: Role,
    val font: String,
    val size: Float,
    val baseline: Float,
    val ink: Int,
    val rtl: Boolean,
    val line: Int,
    val added: Boolean = false,
) {
    fun json() = JSONObject().put("id", id).put("p", page).put("t", text)
        .put("b", JSONArray().put(box.left.toDouble()).put(box.top.toDouble()).put(box.right.toDouble()).put(box.bottom.toDouble()))
        .put("c", conf.toDouble()).put("r", role.name).put("f", font).put("s", size.toDouble()).put("bl", baseline.toDouble())
        .put("i", ink).put("rtl", rtl).put("l", line).put("a", added)

    fun copy(text: String = this.text, box: RectF = this.box, font: String = this.font, size: Float = this.size, baseline: Float = this.baseline, role: Role = this.role, added: Boolean = this.added, id: Int = this.id) =
        Item(id, page, text, RectF(box), conf, role, font, size, baseline, ink, rtl, line, added)

    companion object {
        fun from(o: JSONObject): Item {
            val b = o.getJSONArray("b")
            return Item(o.getInt("id"), o.getInt("p"), o.getString("t"), RectF(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()),
                o.optDouble("c", 0.0).toFloat(), runCatching { Role.valueOf(o.optString("r")) }.getOrDefault(Role.OTHER), o.optString("f", "naskh"),
                o.optDouble("s", 20.0).toFloat(), o.optDouble("bl", 0.0).toFloat(), o.optInt("i", 0xFF202020.toInt()), o.optBoolean("rtl", true), o.optInt("l", 0), o.optBoolean("a", false))
        }
    }
}

/** تعديل واحد: النص الجديد ("" = يتمسح)، والخط لو المستخدم اختاره بإيده، وتكبير/تصغير. */
data class Edit(val text: String, val font: String? = null, val scale: Float = 1f) {
    fun json() = JSONObject().put("t", text).put("f", font ?: "").put("k", scale.toDouble())
    companion object { fun from(o: JSONObject) = Edit(o.optString("t"), o.optString("f").ifBlank { null }, o.optDouble("k", 1.0).toFloat()) }
}

/**
 * تبديل كلمات: الكلمات (مفاتيح Blank.key) تتمسح، والنص الجديد ينكتب في مكانها بخط الكلام نفسه ("" = تتمسح بس).
 * patch/rect: لو رجع الشريط من جيمناي، الصورة اللي رجعت تتركّب في المستطيل هذا بدل الكتابة.
 * font/scale/ink: اللي حدده جيمناي (ببلاش) للخط والحجم واللون؛ فاضية = من الكلام نفسه.
 */
data class Swap(val page: Int, val words: List<Long>, val old: String, val text: String, val patch: String? = null, val rect: RectF? = null,
                val font: String? = null, val scale: Float = 1f, val ink: Int? = null)

/** معلومات صفحة: مقاسها بالبكسل في صورة العمل، ومقاسها الأصلي بالنقاط (للـ PDF). */
data class PageInfo(val w: Int, val h: Int, val ptW: Float, val ptH: Float) {
    fun json() = JSONObject().put("w", w).put("h", h).put("pw", ptW.toDouble()).put("ph", ptH.toDouble())
    companion object { fun from(o: JSONObject) = PageInfo(o.getInt("w"), o.getInt("h"), o.optDouble("pw", 595.0).toFloat(), o.optDouble("ph", 842.0).toFloat()) }
}

fun RectF.cx() = (left + right) / 2f
fun RectF.cy() = (top + bottom) / 2f

private val arabic = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")
fun hasArabic(s: String) = arabic.containsMatchIn(s)

/** نشيلوا التشكيل والمدّ ونوحّدوا الأرقام، باش المقارنة بين النصوص ما تتأثرش بيهم. */
fun norm(s: String): String {
    val b = StringBuilder()
    for (ch in s) {
        val c = when (ch) {
            in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
            in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
            'أ', 'إ', 'آ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            else -> ch
        }
        if (c in '\u064B'..'\u0652' || c == 'ـ' || c == '\u200f' || c == '\u200e') continue
        b.append(c)
    }
    return b.toString().replace(Regex("\\s+"), " ").trim()
}

/** فرق الحروف بين نصين (Levenshtein). */
fun dist(a: String, b: String): Int {
    val d = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = d[0]; d[0] = i
        for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t }
    }
    return d[b.length]
}
