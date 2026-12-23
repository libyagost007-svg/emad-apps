package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/** كلمة وحدة من نص في النموذج: box = حبرها، seg = حدودها لين نص الفراغ اللي جنبها (المسح ما يعدّيهاش). */
class BWord(val item: Int, val idx: Int, val text: String, val box: RectF?, val seg: RectF?)

/** التفريغ كلمة كلمة: نحددوا كل كلمة، اللي تقعد تقعد، واللي تتمسح تتمسح من غير ما نلمسوا الخطوط والنقاط. */
object Blank {
    fun tokens(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun key(item: Int, idx: Int): Long = item.toLong() * 1000 + idx

    /** من الأول: العناوين (لين النقطتين) والنصوص الثابتة تقعد، والقيم المعبّية تتمسح. */
    fun keepByDefault(it: Item, toks: List<String>, i: Int): Boolean {
        val ci = toks.indexOfFirst { t -> t.endsWith(":") || t.endsWith("：") }
        if (ci >= 0) return i <= ci
        return it.role != Role.VALUE
    }

    /** يقسم مستطيل النص على كلماته: أعرض فراغات بين الحبر. بالعربي الكلمة الأولى هي اللي على اليمين. */
    fun split(p: Px, it: Item, n: Int): List<Pair<RectF, RectF>> {
        val b = it.box
        if (n <= 1 || b.width() < 4) return listOf(RectF(b) to RectF(b))
        val l = max(0, b.left.toInt()); val r = min(p.w - 1, b.right.toInt()); val t = max(0, b.top.toInt()); val bt = min(p.h - 1, b.bottom.toInt())
        if (r - l < n * 2) return prop(it, n)
        val bg = lum(Ink.ringColor(p, b, 1, 6)); val th = bg - max(40, (bg - lum(it.ink)) / 3)
        val col = BooleanArray(r - l + 1) { i -> var ink = false; for (y in t..bt) if (p.lumAt(l + i, y) < th) { ink = true; break }; ink }
        val first = col.indexOfFirst { it }; val last = col.indexOfLast { it }
        if (first < 0) return prop(it, n)
        // فراغات بين أول حبر وآخر حبر
        val gaps = ArrayList<IntArray>(); var i = first
        while (i <= last) { if (!col[i]) { var e = i; while (e + 1 <= last && !col[e + 1]) e++; gaps += intArrayOf(i, e); i = e + 1 } else i++ }
        if (gaps.size < n - 1) return prop(it, n)
        val cut = gaps.sortedByDescending { it[1] - it[0] }.take(n - 1).sortedBy { it[0] }
        val segs = ArrayList<Pair<RectF, RectF>>(); var s0 = l
        for (k in 0..cut.size) {
            val s1 = if (k < cut.size) l + (cut[k][0] + cut[k][1]) / 2 else r
            val segL = if (k == 0) b.left else s0.toFloat(); val segR = if (k == cut.size) b.right else s1.toFloat()
            // حبر الكلمة جوّا القطعة
            var a = -1; var z = -1
            for (x in max(segL.toInt(), l)..min(segR.toInt(), r)) if (col[x - l]) { if (a < 0) a = x; z = x }
            val box = if (a < 0) RectF(segL, b.top, segR, b.bottom) else RectF(a.toFloat(), b.top, z + 1f, b.bottom)
            segs += box to RectF(segL, b.top - 4, segR, b.bottom + 4)
            s0 = s1
        }
        return if (it.rtl) segs.reversed() else segs
    }

    /** لو ما لقيناش فراغات كفاية: نقسموا على طول كل كلمة. */
    private fun prop(it: Item, n: Int): List<Pair<RectF, RectF>> {
        val toks = tokens(it.text); val lens = toks.map { it.length + 1f }; val tot = lens.sum().coerceAtLeast(1f)
        val out = ArrayList<Pair<RectF, RectF>>(); var x = if (it.rtl) it.box.right else it.box.left
        for (k in 0 until n) {
            val w = it.box.width() * (lens.getOrElse(k) { 1f } / tot)
            val rr = if (it.rtl) RectF(x - w, it.box.top, x, it.box.bottom) else RectF(x, it.box.top, x + w, it.box.bottom)
            out += RectF(rr) to RectF(rr); x = if (it.rtl) x - w else x + w
        }
        return out
    }

    /** كلمات صفحة (صورة ولا PDF). */
    fun words(items: List<Item>, p: Px): List<BWord> = items.flatMap { it ->
        val toks = tokens(it.text); if (toks.isEmpty()) return@flatMap emptyList<BWord>()
        val sp = split(p, it, toks.size)
        toks.mapIndexed { i, s -> BWord(it.id, i, s, sp.getOrNull(i)?.first, sp.getOrNull(i)?.second) }
    }

    /** يمسح الكلمات المختارة من الصفحة. كلمات النص كلها تتمسح → نمسحوا النص كامل مرة وحدة. */
    fun apply(orig: Px, items: List<Item>, words: List<BWord>, erased: (Int, Int) -> Boolean): Px {
        val out = orig.copy()
        for (it in items) {
            if (it.added) continue
            val ws = words.filter { w -> w.item == it.id }; if (ws.isEmpty()) continue
            val er = ws.filter { w -> erased(it.id, w.idx) }
            if (er.isEmpty()) continue
            if (er.size == ws.size) Render.erase(out, orig, it.box, it.ink)
            else for (w in er) if (w.box != null) Render.erase(out, orig, w.box, it.ink, w.seg, it.box)
        }
        return out
    }

    fun bitmap(src: Bitmap, items: List<Item>, words: List<BWord>, erased: (Int, Int) -> Boolean): Bitmap = apply(Px(src), items, words, erased).bitmap()

    /** النصوص اللي تقعد بعد التفريغ: اللي تمسح كامل يطيح، واللي تمسح نصّه يقعد بالكلمات الباقية ومكانها. */
    fun keptItems(items: List<Item>, words: List<BWord>, erased: (Int, Int) -> Boolean): List<Item> = items.mapNotNull { it ->
        val ws = words.filter { w -> w.item == it.id }.sortedBy { w -> w.idx }
        if (ws.isEmpty()) return@mapNotNull it
        val keep = ws.filter { w -> !erased(it.id, w.idx) }
        when {
            keep.isEmpty() -> null
            keep.size == ws.size -> it
            else -> {
                val bx = keep.mapNotNull { w -> w.box }.fold(null as RectF?) { a, r -> if (a == null) RectF(r) else a.apply { union(r) } } ?: it.box
                it.copy(text = keep.joinToString(" ") { w -> w.text }, box = bx)
            }
        }
    }

    /** نص Word بعد التفريغ: الكلمات اللي تقعد بس، ولو آخرها نقطتين نخلّوا فراغ بعدها للكتابة. */
    fun docxText(it: Item, erased: (Int, Int) -> Boolean): String? {
        val toks = tokens(it.text); val keep = toks.filterIndexed { i, _ -> !erased(it.id, i) }
        if (keep.size == toks.size) return null
        val s = keep.joinToString(" ")
        return if (s.endsWith(":")) "$s " else s
    }
}
