package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import org.json.JSONObject
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** صورة حرف لاتيني ولا رقم موجود في الصفحة الأصلية: ننسخوه بدل ما نرسموه بخط قريب. */
class Glyph(val page: Int, val ch: String, val box: RectF, val item: Int, val conf: Float) {
    fun json() = JSONObject().put("p", page).put("c", ch).put("b", org.json.JSONArray().put(box.left.toDouble()).put(box.top.toDouble()).put(box.right.toDouble()).put(box.bottom.toDouble()))
        .put("i", item).put("k", conf.toDouble())
    companion object {
        fun from(o: JSONObject): Glyph { val b = o.getJSONArray("b"); return Glyph(o.getInt("p"), o.getString("c"), RectF(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()), o.getInt("i"), o.optDouble("k", 80.0).toFloat()) }
    }
}

/** كيف انكتب نص جديد: «نسخ» من حروف الصفحة نفسها، ولا «خط» بأقرب خط. */
enum class How { COPY, FONT, ERASE }

object Render {
    /**
     * يطلّع نسخة جديدة من الصفحة: يمسح النصوص المعدّلة من مكانها، ويكتب الجديد في نفس المكان
     * بنفس الحجم واللون والخط (أو ينسخ نفس الأرقام من الصفحة). الأصل ما يتغيرش.
     */
    fun page(src: Bitmap, items: List<Item>, edits: Map<Int, Edit>, glyphs: List<Glyph>, report: MutableMap<Int, How>? = null, swaps: List<Swap> = emptyList()): Bitmap {
        val orig = Px(src); val out = orig.copy()
        if (swaps.isNotEmpty()) swap(out, orig, items, swaps)
        val todo = items.filter { edits.containsKey(it.id) && (it.added || norm(edits[it.id]!!.text) != norm(it.text) || edits[it.id]!!.font != null || edits[it.id]!!.scale != 1f) }
        for (it in todo) if (!it.added) erase(out, orig, it.box, it.ink)
        for (it in todo) {
            val e = edits[it.id]!!; val t = e.text.trim()
            if (t.isEmpty()) { report?.put(it.id, How.ERASE); continue }
            val how = if (e.font == null && e.scale == 1f && copy(out, orig, it, t, items, glyphs)) How.COPY else { write(out, orig, it, t, e); How.FONT }
            report?.put(it.id, how)
        }
        return out.bitmap()
    }

    /** يمسح الحبر من مستطيل ويرجّع لون الورقة، ويخلّي خطوط النموذج (السطور وحدود الجداول) زي ما هي. */
    fun erase(p: Px, orig: Px, box: RectF, ink: Int, clamp: RectF? = null, outer: RectF? = null) {
        val h = max(4f, box.height()); val pad = max(2, (h * .12f).roundToInt())
        // clamp: ما نعدّوش حدود الكلمة (لما نمسحوا كلمة وحدة والكلمة اللي جنبها تقعد)
        val l = max(max(0, box.left.toInt() - pad), clamp?.left?.toInt() ?: 0); val t = max(0, box.top.toInt() - pad)
        val r = min(min(p.w - 1, box.right.roundToInt() + pad), clamp?.right?.roundToInt() ?: (p.w - 1)); val b = min(p.h - 1, box.bottom.roundToInt() + pad)
        if (r <= l || b <= t) return
        val paper = Ink.ringColor(orig, RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()), 1, 5)
        val pl = lum(paper); val il = lum(ink); val span = max(30, pl - il)
        fun isInk(x: Int, y: Int) = orig.lumAt(x, y) < pl - span * .45f
        // لون الورقة على اليمين واليسار لكل سطر بكسلات (لو الإضاءة مش متساوية)
        fun side(x0: Int, x1: Int, y: Int): Int? {
            val cs = ArrayList<Int>()
            for (yy in max(0, y - 2)..min(orig.h - 1, y + 2)) for (xx in x0..x1) if (xx in 0 until orig.w) { val c = orig.at(xx, yy); if (lum(c) >= pl - span * .25f) cs.add(c) }
            if (cs.isEmpty()) return null; cs.sortBy { lum(it) }; return cs[cs.size / 2]
        }
        // حماية خطوط النموذج: أي خط حبر يطلع برّا المستطيل بمسافة طويلة (سطر الكتابة، حدود جدول)
        val prot = BooleanArray((r - l + 1) * (b - t + 1))
        val ext = (h * .8f).roundToInt().coerceAtLeast(6)
        for (y in t..b) {
            var x = l
            while (x <= r) {
                if (!isInk(x, y)) { x++; continue }
                var a = x; while (a > 0 && isInk(a - 1, y) && l - a < ext * 4) a--
                var e = x; while (e < orig.w - 1 && isInk(e + 1, y) && e - r < ext * 4) e++
                if (l - a >= ext || e - r >= ext) for (xx in max(l, a)..min(r, e)) prot[(y - t) * (r - l + 1) + xx - l] = true
                x = e + 1
            }
        }
        for (x in l..r) {
            var y = t
            while (y <= b) {
                if (!isInk(x, y)) { y++; continue }
                var a = y; while (a > 0 && isInk(x, a - 1) && t - a < ext * 4) a--
                var e = y; while (e < orig.h - 1 && isInk(x, e + 1) && e - b < ext * 4) e++
                if (t - a >= ext || e - b >= ext) for (yy in max(t, a)..min(b, e)) prot[(yy - t) * (r - l + 1) + x - l] = true
                y = e + 1
            }
        }
        // سطر منقّط ولا متقطّع يعدّي تحت/فوق النص: صفوف رقيقة فيها حبر برّا المستطيل على جنب، نخلّوها
        val win = ext * 3
        for (side in 0..1) {
            val dens = FloatArray(b - t + 1)
            for (y in t..b) {
                var n = 0; var m = 0
                // outer: النص كامل (لما نمسحوا كلمة منه): نقيسوا برّا النص، باش الكلمة اللي جنبها ما تبانش سطر منقّط
                val ol = outer?.left?.toInt() ?: l; val orr = outer?.right?.roundToInt() ?: r
                val xs = if (side == 0) (ol - win until ol) else (orr + 1..orr + win)
                for (x in xs) if (x in 0 until orig.w) { m++; if (isInk(x, y)) n++ }
                dens[y - t] = if (m == 0) 0f else n.toFloat() / m
            }
            var y = 0
            while (y < dens.size) {
                if (dens[y] < .2f) { y++; continue }
                var e = y; while (e + 1 < dens.size && dens[e + 1] >= .2f) e++
                if (e - y + 1 <= max(3f, h * .2f)) for (yy in y..e) for (x in l..r) if (isInk(x, t + yy)) prot[yy * (r - l + 1) + x - l] = true
                y = e + 1
            }
        }
        val sigma = Ink.noise(orig, box, pad); val rnd = Random((box.left * 31 + box.top).toLong())
        for (y in t..b) {
            val lc = side(l - 6, l - 1, y) ?: paper; val rc = side(r + 1, r + 6, y) ?: paper
            for (x in l..r) {
                if (prot[(y - t) * (r - l + 1) + x - l]) continue
                val c = orig.at(x, y); val bgAt = mix(lc, rc, (x - l).toFloat() / max(1, r - l))
                val inkness = (lum(bgAt) - lum(c)).toFloat() / span
                if (inkness > .06f || abs(lum(c) - lum(bgAt)) > 18) {
                    val n = if (sigma > .6f) (rnd.nextGaussian() * sigma).toInt() else 0
                    p.px[y * p.w + x] = shift(bgAt, n)
                }
            }
        }
    }

    /** يكتب النص الجديد بأقرب خط، بنفس الحجم واللون وخط الكتابة، ونفس نعومة الحواف. */
    fun write(p: Px, orig: Px, it: Item, text: String, e: Edit, maxW: Float? = null) {
        val face = Fonts.get(e.font ?: it.font)
        val size = it.size * e.scale
        var d = Fonts.draw(text, face, size, it.rtl)
        // خانة زدناها (ولا كلمة تبدّلت): لو الكلام أطول من مكانه، يصغر لين يدخل (لين نص الحجم)
        val lim = maxW ?: if (it.added) it.box.width() else null
        if (lim != null && lim > 4f && d.inkRect.width() > lim) d = Fonts.draw(text, face, size * max(.5f, lim / d.inkRect.width()), it.rtl)
        var m = d.mask
        if (!it.added) {
            val bg = Ink.ringColor(orig, it.box, 1, 4)
            val om = Ink.mask(orig, it.box, bg, it.ink)
            var i = 0
            while (i < 2 && m.crop(d.inkRect).soft() + .35f < om.soft()) { m = m.blur(); i++ }
        }
        val dx = if (it.rtl) it.box.right - d.inkRect.right else it.box.left - d.inkRect.left
        val dy = it.baseline - d.baseline
        paste(p, m, dx, dy, it.ink)
    }

    private fun paste(p: Px, m: Mask, dx: Float, dy: Float, ink: Int) {
        val ox = dx.roundToInt(); val oy = dy.roundToInt()
        for (y in 0 until m.h) for (x in 0 until m.w) {
            val a = m.at(x, y); if (a < .02f) continue
            val px = x + ox; val py = y + oy; if (px !in 0 until p.w || py !in 0 until p.h) continue
            val i = py * p.w + px; p.px[i] = mix(p.px[i], ink, a.coerceAtMost(1f))
        }
    }

    /**
     * ينسخ الأرقام/الحروف اللاتينية من نفس الصفحة: لو كل حرف في النص الجديد موجود مقري بثقة في الورقة،
     * نلصقوا صورته الحقيقية بنفس الحجم والمسافات. النتيجة مطابقة للأصل، مش خط يشبهه.
     */
    fun copy(p: Px, orig: Px, it: Item, text: String, items: List<Item>, glyphs: List<Glyph>): Boolean {
        if (text.any { !(it == ' ' || it.code < 0x0600) } || hasArabic(text)) return false
        val byId = items.associateBy { x -> x.id }
        val pool = glyphs.filter { g -> g.page == it.page && byId[g.item]?.added == false }
        if (pool.isEmpty()) return false
        fun pick(ch: Char): Pair<Glyph, Item>? {
            val c = pool.filter { g -> g.ch == ch.toString() }.mapNotNull { g -> byId[g.item]?.let { o -> g to o } }
                .filter { (_, o) -> (it.size / max(1f, o.size)) in .7f..1.4f }
            return c.minByOrNull { (g, o) -> (if (o.id == it.id) 0 else if (o.line == it.line) 1 else if (o.role == it.role) 2 else 3) * 1000 + abs(o.size - it.size) * 10 - g.conf / 10 }
        }
        val parts = ArrayList<Pair<Glyph, Item>?>()
        for (ch in text) { if (ch == ' ') { parts += null; continue }; parts += pick(ch) ?: return false }
        // المسافة بين الحروف: من نفس النص الأصلي لو فيه حرفين ولا أكثر
        val own = pool.filter { g -> g.item == it.id }.sortedBy { g -> g.box.left }
        val gaps = own.zipWithNext { a, b -> b.box.left - a.box.right }.filter { g -> g > -2 }
        val gap = if (gaps.isNotEmpty()) gaps.sorted()[gaps.size / 2] else it.size * .06f
        val space = it.size * .28f
        // نرصّوا الحروف من اليسار لليمين (الأرقام تنكتب هكي)
        class Placed(val m: Mask, val x: Float, val y: Float)
        val placed = ArrayList<Placed>(); var x = 0f
        for (pt in parts) {
            if (pt == null) { x += space; continue }
            val (g, o) = pt; val s = it.size / max(1f, o.size)
            val bg = Ink.ringColor(orig, o.box, 1, 4)
            var m = Ink.mask(orig, RectF(g.box).apply { inset(-1f, -1f) }, bg, o.ink)
            if (abs(s - 1f) > .04f) m = m.resize(max(1, (m.w * s).roundToInt()), max(1, (m.h * s).roundToInt()))
            val bottomFromBase = (g.box.bottom + 1 - o.baseline) * s
            placed += Placed(m, x, it.baseline + bottomFromBase - m.h)
            x += m.w + gap
        }
        val width = x - gap
        val left = if (it.rtl) it.box.right - width else it.box.left
        for (pl in placed) paste(p, pl.m, left + pl.x - 1, pl.y, it.ink)
        return true
    }

    /**
     * تبديل الكلمات: الشرائط اللي رجعت من جيمناي تتركّب في مكانها، والباقي نمسحوا كلماته ونكتبوا الجديد في مكانها
     * بخط الكلام وحجمه ولونه. الكلمات اللي جنبها ما تتلمسش.
     */
    fun swap(out: Px, orig: Px, items: List<Item>, swaps: List<Swap>) {
        val byId = items.associateBy { it.id }
        val ws = Blank.words(items.filter { !it.added && swaps.any { s -> s.words.any { k -> k / 1000 == it.id.toLong() } } }, orig).associateBy { Blank.key(it.item, it.idx) }
        for (s in swaps) if (s.patch != null && s.rect != null) runCatching { patch(out, s.patch, s.rect) }
        val plain = swaps.filter { it.patch == null }
        // المسح: لو كل كلمات النص تتمسح، نمسحوه كامل مرة وحدة (أنظف)
        val gone = plain.flatMap { it.words }.toSet()
        for ((id, keys) in gone.groupBy { (it / 1000).toInt() }) {
            val it = byId[id] ?: continue
            if (keys.size >= Blank.tokens(it.text).size) erase(out, orig, it.box, it.ink)
            else for (k in keys) { val w = ws[k] ?: continue; if (w.box != null) erase(out, orig, w.box, it.ink, w.seg, it.box) }
        }
        for (s in plain) {
            val t = s.text.trim(); if (t.isEmpty()) continue
            val boxes = s.words.mapNotNull { ws[it]?.box }; if (boxes.isEmpty()) continue
            val parent = byId[(s.words.first() / 1000).toInt()] ?: continue
            val u = RectF(boxes[0]); boxes.forEach { u.union(it) }
            val it = Item(parent.id, parent.page, t, RectF(u), parent.conf, parent.role, s.font ?: parent.font, parent.size * s.scale, parent.baseline, s.ink ?: parent.ink, parent.rtl, parent.line)
            write(out, orig, it, t, Edit(t), room(out, u, parent.rtl))
        }
    }

    /** المكان الفاضي للكتابة: من مكان الكلمة لين أول حبر في اتجاه الكتابة (الكلمة اللي بعدها) ولا حد معقول. */
    fun room(p: Px, u: RectF, rtl: Boolean): Float {
        val h = max(6f, u.height()); val t = u.top.toInt().coerceIn(0, p.h - 1); val b = u.bottom.toInt().coerceIn(0, p.h - 1)
        val paper = Ink.ringColor(p, u, 1, 4); val pl = lum(paper)
        fun dark(x: Int): Boolean { if (x !in 0 until p.w) return true; for (y in t..b) if (p.lumAt(x, y) < pl - 60) return true; return false }
        val max = (h * 8).toInt(); var n = 0
        if (rtl) { var x = u.left.toInt() - 1; while (n < max && !dark(x)) { x--; n++ } } else { var x = u.right.toInt() + 1; while (n < max && !dark(x)) { x++; n++ } }
        return u.width() + max(0f, n - h * .35f)
    }

    /** يركّب صورة شريط (رجعت من جيمناي) في مستطيلها في الصفحة، بالبكسل. */
    fun patch(out: Px, file: String, r: RectF) {
        val b = android.graphics.BitmapFactory.decodeFile(file) ?: return
        val w = r.width().roundToInt().coerceAtLeast(1); val h = r.height().roundToInt().coerceAtLeast(1)
        val s = Bitmap.createScaledBitmap(b, w, h, true); if (s !== b) b.recycle()
        val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h); s.recycle()
        val l = r.left.roundToInt(); val t = r.top.roundToInt()
        for (y in 0 until h) for (x in 0 until w) { val X = l + x; val Y = t + y; if (X in 0 until out.w && Y in 0 until out.h) out.px[Y * out.w + X] = px[y * w + x] or (0xFF shl 24) }
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        val u = 1 - t
        return Color.rgb(((a shr 16 and 255) * u + (b shr 16 and 255) * t).roundToInt().coerceIn(0, 255),
            ((a shr 8 and 255) * u + (b shr 8 and 255) * t).roundToInt().coerceIn(0, 255),
            ((a and 255) * u + (b and 255) * t).roundToInt().coerceIn(0, 255))
    }

    private fun shift(c: Int, n: Int) = if (n == 0) c else Color.rgb(((c shr 16 and 255) + n).coerceIn(0, 255), ((c shr 8 and 255) + n).coerceIn(0, 255), ((c and 255) + n).coerceIn(0, 255))
}
