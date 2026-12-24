package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import kotlin.math.max

/**
 * التعديل بجيمناي من داخل خانة، مكان واحد في المرة.
 * ببلاش: جيمناي يحدد خط الكلمة وسماكتها، خانة تكتب الجديد، وجيمناي يراجع المخرج مرة ونصلّحوا الحجم والسماكة.
 * مدفوع: جيمناي يرسم الشريط بنفسه، وخانة تركّبه في مكانه وتقراه تتأكد إنه اللي طلبته.
 */
object AiEdit {
    class Done(val swap: Swap, val note: String, val ok: Boolean)

    private fun parent(t: Template, s: Swap) = t.items.first { it.id.toLong() == s.words.first() / 1000 }

    /** الحجم اللي يخلّي الكلام القديم بالخط الجديد ياخذ نفس طول الحروف في الورقة. */
    private fun scaleFor(it: Item, word: android.graphics.RectF?, face: Face): Float {
        val box = word ?: it.box
        val d = Fonts.draw(it.text.split(" ").first(), face, 100f, it.rtl)
        val size = 100f * box.height() / max(1f, d.inkRect.height())
        return (size / max(1f, it.size)).coerceIn(.6f, 1.6f)
    }

    fun free(t: Template, s: Swap, words: List<BWord>, src: Bitmap, key: String?): Done {
        if (s.text.isBlank()) return Done(s, "ستُمسح، ولا حاجة إلى جيمناي", true)
        val r = Gemini.stripRect(t, s, words, src) ?: throw GeminiApi.Fail.Garbled
        val strip = crop(src, r)
        val look = GeminiApi.look(key, strip, s.old)
        val it = parent(t, s); val wbox = words.firstOrNull { Blank.key(it.item, it.idx) == s.words.first() }?.box
        fun face(fam: String, bold: Boolean) = Fonts.all.firstOrNull { f -> f.family == fam && f.bold == bold } ?: Fonts.all.first { f -> f.family == fam }
        var f = face(look.family, look.bold)
        var sw = s.copy(font = f.key, scale = scaleFor(it, wbox, f))
        // المراجعة: جيمناي يقارن الشريط قبل وبعد، ونصلّحوا مرة وحدة
        fun render(x: Swap) = crop(Render.page(src, t.items.filter { i -> i.page == s.page }, emptyMap(), emptyList(), swaps = listOf(x)), r)
        val rev = runCatching { GeminiApi.review(key, strip, render(sw), s.old, s.text) }.getOrNull()
        var note = "حدد جيمناي الخط: ${f.label.substringBefore(" ·")}"
        if (rev != null) {
            var sc = sw.scale
            if (rev.size == "bigger") sc *= 1.07f else if (rev.size == "smaller") sc *= .94f
            if (rev.weight == "bolder" && !f.bold) f = face(look.family, true) else if (rev.weight == "lighter" && f.bold) f = face(look.family, false)
            val fixed = rev.size != "ok" || rev.weight != "ok"
            sw = sw.copy(font = f.key, scale = sc.coerceIn(.6f, 1.6f))
            note += if (rev.match >= 0) " · مطابق ${rev.match}%" else ""
            if (fixed) note += " · صُحّح ${listOfNotNull(if (rev.size != "ok") "الحجم" else null, if (rev.weight != "ok") "السماكة" else null).joinToString(" و")}"
        }
        return Done(sw, note, true)
    }

    fun paid(c: Context, t: Template, s: Swap, words: List<BWord>, src: Bitmap, key: String?): Done {
        val r = Gemini.stripRect(t, s, words, src) ?: throw GeminiApi.Fail.Garbled
        val strip = crop(src, r)
        val img = GeminiApi.paint(key, strip, s.old, s.text)
        val back = Bitmap.createScaledBitmap(img, r.width().toInt().coerceAtLeast(1), r.height().toInt().coerceAtLeast(1), true)
        val f = File(c.filesDir, "khana/painted/${System.currentTimeMillis()}-${s.words.first()}.png").apply { parentFile?.mkdirs() }
        f.outputStream().use { back.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val read = runCatching { Ocr.lineAll(c, back).map { it.first } }.getOrDefault(emptyList())
        val want = norm(s.text)
        val ok = if (want.isEmpty()) read.all { norm(it).count { ch -> ch.isLetterOrDigit() } <= 1 }
            else read.any { x -> val g = norm(x); g.contains(want) || dist(g, want) <= max(1, want.length / 4) }
        return Done(s.copy(patch = f.path, rect = r), if (ok) "رسمها جيمناي، وقُرئت: «${s.text}»" else "رسمها جيمناي، لكنها قُرئت: «${read.firstOrNull { it.isNotBlank() } ?: "فارغة"}». راجعها قبل التطبيق", ok)
    }
}
