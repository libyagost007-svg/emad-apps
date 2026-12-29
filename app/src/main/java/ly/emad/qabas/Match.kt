package ly.emad.qabas

/** A piece of text the app on the screen handed over itself, with the box it stands in. */
class Node(val text: String, val l: Float, val t: Float, val r: Float, val b: Float, val size: Float = 0f) { val area get() = (r - l) * (b - t); fun has(x: Float, y: Float) = x in l..r && y in t..b }

/** Puts what was read from the picture beside what the app itself says, and prefers the app's own words when both speak of the same thing. */
object Match {
    class Word(var text: String, val x0: Float, val x1: Float, val p: Float, var bad: Set<Int> = emptySet(), var alt: String? = null, var own: Boolean = false, val hand: Boolean = false)
    class Fit(val from: Int, val to: Int, val like: Float, val spot: IntArray)

    /** The places of [a] where [b], laid beside it, has something else, or something more just there. */
    fun apart(a: String, b: String): Set<Int> { if (a == b) return emptySet(); val n = a.length; val m = b.length; if (n == 0) return emptySet(); val d = Array(n + 1) { IntArray(m + 1) }; for (i in 0..n) d[i][0] = i; for (j in 0..m) d[0][j] = j; for (i in 1..n) for (j in 1..m) d[i][j] = minOf(d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1, d[i - 1][j] + 1, d[i][j - 1] + 1)
        val o = HashSet<Int>(); var i = n; var j = m; while (i > 0 || j > 0) { if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + (if (a[i - 1] == b[j - 1]) 0 else 1)) { if (a[i - 1] != b[j - 1]) o += i - 1; i--; j-- } else if (i > 0 && d[i][j] == d[i - 1][j] + 1) { o += i - 1; i-- } else { o += (i - 1).coerceIn(0, n - 1); if (i < n) o += i; j-- } }; return o }

    /** ".0910000123" as a line of Arabic means it: "0910000123.", or null when nothing is to be moved. */
    fun tail(s: String, arabic: Boolean): String? { if (s.length < 3 || s[0] !in ".,:") return null; val n = s.substring(1); return if (n.any { it !in '0'..'9' && it !in "+-" } || !arabic && n.count { it in '0'..'9' } < 7) null else n + s[0] }

    /** The old Arabic zero is a dot, so a point between two numbers may be read as one. Such a zero alone between two western numbers is that point, and so is any lone zero beside a whole phone number; a zero in a row of a table stays what it is. */
    fun dots(l: List<Word>): List<Word> { fun num(w: Word?) = w != null && Order.digits(w.text).length >= 3 && w.text.none { it.isLetter() }
        fun west(w: Word) = w.text.none { it in '٠'..'٩' || it in '۰'..'۹' }
        fun phone(i: Int, d: Int): Boolean { var k = i + d; var t = ""; while (num(l.getOrNull(k))) { val x = Order.digits(l[k].text); t = if (d > 0) t + x else x + t; k += d }; return Kind.phone(t) != null }
        return l.mapIndexed { i, w -> val a = l.getOrNull(i - 1); val b = l.getOrNull(i + 1); val old = w.text == "٠" || w.text == "۰"; if ((old || w.text == "0") && num(a) && num(b) && (old && west(a!!) && west(b!!) || phone(i, -1) || phone(i, 1))) Word("·", w.x0, w.x1, w.p, own = w.own, hand = w.hand) else w } }

    /** Finds [seen] inside [full]; gaps at both ends of [full] cost nothing. */
    fun find(seen: String, full: String): Fit? {
        val a = StringBuilder(); val ai = ArrayList<Int>(); seen.forEachIndexed { i, c -> val p = Order.plain(c); if (p != '\u0000' && !(p == ' ' && (a.isEmpty() || a.last() == ' '))) { a.append(p); ai += i } }
        val b = StringBuilder(); val bi = ArrayList<Int>(); full.forEachIndexed { i, c -> val p = Order.plain(c); if (p != '\u0000' && !(p == ' ' && (b.isEmpty() || b.last() == ' '))) { b.append(p); bi += i } }
        val n = a.length; val m = b.length; if (n == 0 || m == 0 || n.toLong() * m > 1_500_000) return null
        val d = Array(n + 1) { IntArray(m + 1) }; for (i in 1..n) d[i][0] = i
        for (i in 1..n) for (j in 1..m) d[i][j] = minOf(d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1, d[i - 1][j] + 1, d[i][j - 1] + 1)
        var e = 0; for (j in 1..m) if (d[n][j] < d[n][e] || d[n][j] == d[n][e] && j > e && b[j - 1] != ' ' && a[n - 1] == b[j - 1]) e = j
        val spot = IntArray(seen.length) { -1 }; var i = n; var j = e; var first = -1; var last = -1
        while (i > 0 && j > 0) { val c = if (a[i - 1] == b[j - 1]) 0 else 1
            if (d[i][j] == d[i - 1][j - 1] + c) { spot[ai[i - 1]] = bi[j - 1]; if (last < 0) last = bi[j - 1]; first = bi[j - 1]; i--; j-- } else if (d[i][j] == d[i][j - 1] + 1) j-- else i-- }
        return if (first < 0) null else Fit(first, last + 1, 1f - d[n][e] / n.toFloat(), spot)
    }

    /** The same line in the app's own words, or null when the app says nothing that fits. */
    fun own(line: List<Word>, nodes: List<Node>, cx: Float, cy: Float): List<Word>? = same(line, nodes, cx, cy) ?: turned(line)?.let { same(it, nodes, cx, cy) }
    /** Beside Arabic, "0910000123 Sahel" and "Sahel 0910000123" look the very same on the screen. The other way to say it, for the app's own words to choose from; null when there is only one. */
    fun turned(l: List<Word>): List<Word>? { fun latin(w: Word) = w.text.any { it in 'A'..'Z' || it in 'a'..'z' }
        val o = ArrayList<Word>(); var i = 0; var other = false
        while (i < l.size) { if (l[i].text.any { Order.rtl(it) }) { o += l[i++]; continue }; var j = i; while (j < l.size && l[j].text.none { Order.rtl(it) }) j++
            val run = l.subList(i, j); i = j; if (run.none(::latin) || run.none { !latin(it) && Order.digits(it.text).length >= 3 }) { o += run; continue }
            val parts = ArrayList<MutableList<Word>>(); for (w in run) if (latin(w) && parts.isNotEmpty() && latin(parts.last().last())) parts.last() += w else parts += mutableListOf(w)
            if (parts.size > 1) { other = true; parts.reversed().forEach { o += it } } else o += run }
        return if (other) o else null }
    private fun same(line: List<Word>, nodes: List<Node>, cx: Float, cy: Float): List<Word>? {
        if (line.isEmpty() || nodes.isEmpty()) return null
        val seen = line.joinToString(" ") { it.text }; val here = nodes.filter { it.has(cx, cy) }.sortedBy { it.area }.take(6)
        var best: Pair<Node, Fit>? = null
        for (n in here) { val f = find(seen, n.text) ?: continue; if (f.like >= .6f && (best == null || f.like > best.second.like + .02f)) best = n to f }
        // a page inside a browser gives its boxes in other units, so its words are looked for by what they say, and numbers must be the very same
        if (best == null) { val g = Order.plain(seen).length; if (g >= 3) for (n in nodes) { if (n in here) continue; val f = find(seen, n.text) ?: continue; if (f.like < .8f) continue; if (Order.digits(seen) != Order.digits(words(n.text, f).joinToString(" ") { it.first })) continue; if (best == null || f.like > best.second.like) best = n to f } }
        val (n, f) = best ?: return null; val w = words(n.text, f); if (w.isEmpty()) return null
        // where each of the app's words stands: from the letters that were matched to it
        val idx = IntArray(seen.length) { -1 }; var q = 0; line.forEachIndexed { i, x -> for (c in x.text.indices) idx[q++] = i; q++ }
        val out = ArrayList<Word>()
        for ((t, r) in w) {
            val hit = f.spot.indices.filter { f.spot[it] in r && idx[it] >= 0 }; if (hit.isEmpty()) { out += Word(t, Float.NaN, Float.NaN, 1f, own = true); continue }
            val g = hit.groupBy { idx[it] }; var x0 = 1e9f; var x1 = -1e9f; var alt: String? = null
            for ((i, h) in g) { val o = line[i]; val st = starts(line, i); val len = o.text.length; val rtl = o.text.any { Order.rtl(it) }
                // a part of a seen word belongs to this one: split its box by letters
                val a = (h.min() - st) / len.toFloat(); val b = (h.max() + 1 - st) / len.toFloat(); val wd = o.x1 - o.x0
                val l = if (g.size == 1 && h.size >= len * .7f || a <= .15f && b >= .85f) o.x0 else if (rtl) o.x1 - b * wd else o.x0 + a * wd; val e = if (g.size == 1 && h.size >= len * .7f || a <= .15f && b >= .85f) o.x1 else if (rtl) o.x1 - a * wd else o.x0 + b * wd
                x0 = minOf(x0, l); x1 = maxOf(x1, e) }
            val i = g.maxByOrNull { it.value.size }!!.key; val sd = Order.digits(line[i].text); val od = Order.digits(t)
            // the picture has this very number in another place of the line: the two run in different orders, and a touch on one would give the other
            if (od.length >= 7) { val spots = seen.indices.filter { Order.plain(seen[it]) in '0'..'9' }; val at = String(CharArray(spots.size) { Order.plain(seen[spots[it]]) }).indexOf(od); if (at >= 0 && hit.count { it in spots[at]..spots[at + od.length - 1] } * 2 < od.length) return null }
            if (od.length >= 7) { val near = hit.map { idx[it] }.distinct().minOf { Order.distance(Order.digits(line[it].text), od) }; if (line.indices.any { it !in g.keys && Order.digits(line[it].text).length >= 7 && Order.distance(Order.digits(line[it].text), od) < near }) return null }
            // the picture is sure of other digits: one of the two is wrong, so say so
            if (od.length >= 3 && sd != od && line[i].bad.isEmpty() && g.size == 1) { if (Order.distance(sd, od) > 2) return null; alt = line[i].text }
            out += Word(t, x0, x1, 1f, if (alt == null) emptySet() else differ(t, alt), alt, true)
        }
        fill(out, line); return out
    }
    private fun starts(l: List<Word>, i: Int): Int { var s = 0; for (k in 0 until i) s += l[k].text.length + 1; return s }
    fun differ(a: String, b: String): Set<Int> = if (a.length == b.length) a.indices.filter { Order.plain(a[it]) != Order.plain(b[it]) }.toSet() else a.indices.toSet()
    /** Whole words of [full] that the found stretch covers by half or more. */
    fun words(full: String, f: Fit): List<Pair<String, IntRange>> = Regex("[^\\s\\u00a0]+").findAll(full).filter { m -> val a = maxOf(m.range.first, f.from); val b = minOf(m.range.last + 1, f.to); b - a >= (m.value.length + 1) / 2 }.map { it.value to it.range }.toList()
    private fun fill(o: MutableList<Word>, line: List<Word>) { for (i in o.indices) if (o[i].x0.isNaN()) { val a = o.take(i).lastOrNull { !it.x0.isNaN() }; val b = o.drop(i + 1).firstOrNull { !it.x0.isNaN() }; val x0: Float; val x1: Float
        if (a != null && b != null) { x0 = minOf(a.x1, b.x1).coerceAtMost(maxOf(a.x0, b.x0)); x1 = maxOf(minOf(a.x1, b.x1), maxOf(a.x0, b.x0)) } else { val c = a ?: b; x0 = c?.x0 ?: line[0].x0; x1 = c?.x1 ?: line[0].x1 }
        o[i] = Word(o[i].text, x0, x1, 1f, own = true) } }
}
