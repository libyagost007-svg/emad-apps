package ly.emad.laqta

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One piece of footage (or a still) on the timeline. Times inside it are source milliseconds. */
data class Clip(
    val id: String, val uri: String, val photo: Boolean = false,
    val srcMs: Long, val inMs: Long = 0, val outMs: Long = srcMs,
    val speed: Float = 1f, val volume: Float = 1f, val hasAudio: Boolean = true, val hdr: Boolean = false,
    val turn: Int = 0, val crop: Boolean = true,
    val filter: String? = null, val filterK: Float = .85f, val effect: String? = null, val effectK: Float = .75f,
    /** the transition that opens this clip (null = plain cut) */
    val trans: String? = null, val transMs: Long = 800
) {
    val playMs: Long get() = max(1L, ((outMs - inMs) / speed).toLong())
}

data class Word(val t: String, val a: Long, val b: Long, val sure: Boolean = true)

/** A line of text. With a clip it lives in that clip's own source time, so it follows the clip when it moves. */
data class Cue(val id: String, val clip: String?, val a: Long, val b: Long, val words: List<Word>, val auto: Boolean = false) {
    val text: String get() = words.joinToString(" ") { it.t }
    fun withText(s: String): Cue {
        val ws = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (ws.size == words.size) return copy(words = words.mapIndexed { i, w -> w.copy(t = ws[i], sure = w.sure || w.t != ws[i]) })
        val step = (b - a) / max(1, ws.size)
        return copy(words = ws.mapIndexed { i, w -> Word(w, a + i * step, if (i == ws.lastIndex) b else a + (i + 1) * step) })
    }
}

data class Music(val uri: String, val name: String, val durMs: Long, val volume: Float = .5f, val beats: List<Int> = emptyList())

data class Look(val style: String = "lit", val place: Int = 0, val color: Int = 0)

enum class Shape(val key: String, val w: Int, val h: Int, val ar: String) {
    TALL("tall", 9, 16, "تيك توك"), SQUARE("square", 1, 1, "مربع"), WIDE("wide", 16, 9, "عريض");
    fun size(short: Int): Pair<Int, Int> = if (w <= h) Pair(short, short * h / w) else Pair(short * w / h, short)
    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } ?: TALL }
}

data class Project(
    val id: String, val name: String, val shape: Shape = Shape.TALL, val clips: List<Clip> = emptyList(),
    val cues: List<Cue> = emptyList(), val music: Music? = null, val look: Look = Look(), val savedAt: Long = 0
) {
    fun clip(id: String) = clips.firstOrNull { it.id == id }
}

/** Where everything lands once the clips overlap for their transitions. */
class Timeline(val p: Project) {
    class Slot(val clip: Clip, val i: Int, val start: Long, val transMs: Long) { val end get() = start + clip.playMs }
    class Line(val cue: Cue, val a: Long, val b: Long, val words: List<Word>)
    val slots: List<Slot>
    init {
        var at = 0L
        slots = p.clips.mapIndexed { i, c ->
            val tr = if (i == 0) 0L else overlap(p.clips[i - 1], c, if (i >= 2) overlap(p.clips[i - 2], p.clips[i - 1], 0) else 0)
            at -= tr
            Slot(c, i, at, tr).also { at += c.playMs }
        }
    }
    val total: Long = slots.lastOrNull()?.end ?: 0L
    fun at(ms: Long): Slot? = slots.lastOrNull { ms >= it.start } ?: slots.firstOrNull()
    fun slot(id: String) = slots.firstOrNull { it.clip.id == id }
    /** timeline time -> time inside the clip's source */
    fun source(s: Slot, ms: Long): Long = s.clip.inMs + ((ms - s.start).coerceIn(0, s.clip.playMs) * s.clip.speed).toLong()

    val lines: List<Line> = p.cues.mapNotNull { q ->
        if (q.clip == null) return@mapNotNull if (q.a >= total) null else Line(q, q.a, min(q.b, total), q.words)
        val s = slot(q.clip) ?: return@mapNotNull null; val c = s.clip
        if (q.b <= c.inMs || q.a >= c.outMs) return@mapNotNull null
        fun m(x: Long) = s.start + ((x.coerceIn(c.inMs, c.outMs) - c.inMs) / c.speed).toLong()
        Line(q, m(q.a), m(q.b), q.words.filter { it.b > c.inMs && it.a < c.outMs }.map { it.copy(a = m(it.a), b = m(it.b)) })
    }.filter { it.b > it.a && it.words.isNotEmpty() }.sortedBy { it.a }
    fun line(ms: Long): Line? = lines.lastOrNull { ms >= it.a && ms < it.b }

    companion object {
        /** A transition never eats more than 40% of either clip, and never reaches into the one before it. */
        fun overlap(a: Clip, b: Clip, used: Long): Long {
            if (b.trans == null) return 0
            val room = min((a.playMs * .4).toLong(), min((b.playMs * .4).toLong(), a.playMs - used - 100))
            val v = min(b.transMs, room); return if (v < 100) 0 else v / 10 * 10
        }
    }
}

object Edit {
    fun split(p: Project, ms: Long, newId: String): Project? {
        val t = Timeline(p); val s = t.at(ms) ?: return null; val x = t.source(s, ms); val c = s.clip
        if (x - c.inMs < 200 || c.outMs - x < 200) return null
        val a = c.copy(outMs = x); val b = c.copy(id = newId, inMs = x, trans = null)
        val cues = p.cues.map { if (it.clip == c.id && (it.a + it.b) / 2 >= x) it.copy(clip = newId) else it }
        return p.copy(clips = p.clips.flatMap { if (it.id == c.id) listOf(a, b) else listOf(it) }, cues = cues)
    }
    fun delete(p: Project, id: String) = p.copy(clips = p.clips.filter { it.id != id }, cues = p.cues.filter { it.clip != id })
    fun move(p: Project, id: String, by: Int): Project {
        val i = p.clips.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in p.clips.indices) return p
        return p.copy(clips = p.clips.toMutableList().also { it.add(j, it.removeAt(i)) })
    }
    fun put(p: Project, c: Clip) = p.copy(clips = p.clips.map { if (it.id == c.id) c else it })
    fun trim(c: Clip, a: Long, b: Long): Clip { val x = a.coerceIn(0, c.srcMs - 200); return c.copy(inMs = x, outMs = b.coerceIn(x + 200, c.srcMs)) }
}

/** Space, size and names: plain sums, so they can be tested without a phone. */
object Sums {
    fun videoBitrate(short: Int) = when { short >= 2160 -> 45_000_000; short >= 1080 -> 12_000_000; else -> 6_000_000 }
    fun bytes(totalMs: Long, short: Int): Long = (videoBitrate(short) + 160_000L) / 8 * totalMs / 1000
    /** The finished file is copied into the gallery, so both copies must fit for a moment. */
    fun need(totalMs: Long, short: Int): Long = bytes(totalMs, short) * 2 + 60L * 1024 * 1024
    fun mb(b: Long): String { val m = b / 1048576.0; return if (m >= 1024) String.format(java.util.Locale.US, "%.1f غ.ب", m / 1024) else String.format(java.util.Locale.US, "%d م.ب", Math.round(m)) }
    fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60) }
    /** 0..1 right after a beat, fading before the next. Without music it follows an even 120 beats a minute. */
    fun beat(beats: List<Int>, loopMs: Long, ms: Long): Float {
        if (beats.size < 4) return Math.exp(-6.0 * ((ms % 500) / 1000.0)).toFloat()
        val x = (if (loopMs > 0) ms % loopMs else ms).toInt()
        val i = beats.binarySearch(x).let { if (it >= 0) it else -it - 2 }
        return if (i < 0) 0f else Math.exp(-6.0 * (x - beats[i]) / 1000.0).toFloat()
    }
}

object Json {
    fun write(p: Project): String = JSONObject().apply {
        put("v", 1); put("id", p.id); put("name", p.name); put("shape", p.shape.key); put("saved", p.savedAt)
        put("clips", JSONArray(p.clips.map { c -> JSONObject().apply {
            put("id", c.id); put("uri", c.uri); put("photo", c.photo); put("src", c.srcMs); put("in", c.inMs); put("out", c.outMs); put("speed", c.speed.toDouble()); put("vol", c.volume.toDouble())
            put("audio", c.hasAudio); put("hdr", c.hdr); put("turn", c.turn); put("crop", c.crop); put("filter", c.filter); put("filterK", c.filterK.toDouble()); put("effect", c.effect); put("effectK", c.effectK.toDouble())
            put("trans", c.trans); put("transMs", c.transMs) } }))
        put("cues", JSONArray(p.cues.map { q -> JSONObject().apply {
            put("id", q.id); put("clip", q.clip); put("a", q.a); put("b", q.b); put("auto", q.auto)
            put("w", JSONArray(q.words.map { w -> JSONArray(listOf(w.t, w.a, w.b, if (w.sure) 1 else 0)) })) } }))
        p.music?.let { m -> put("music", JSONObject().apply { put("uri", m.uri); put("name", m.name); put("dur", m.durMs); put("vol", m.volume.toDouble()); put("beats", JSONArray(m.beats)) }) }
        put("look", JSONObject().apply { put("style", p.look.style); put("place", p.look.place); put("color", p.look.color) })
    }.toString()
    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }
    private fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> = if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }
    fun read(s: String): Project {
        val o = JSONObject(s); val m = o.optJSONObject("music"); val l = o.optJSONObject("look")
        return Project(o.getString("id"), o.optString("name"), Shape.of(o.optString("shape")),
            o.optJSONArray("clips").map { c -> Clip(c.getString("id"), c.getString("uri"), c.optBoolean("photo"), c.getLong("src"), c.optLong("in"), c.getLong("out"), c.optDouble("speed", 1.0).toFloat(), c.optDouble("vol", 1.0).toFloat(),
                c.optBoolean("audio", true), c.optBoolean("hdr"), c.optInt("turn"), c.optBoolean("crop", true), c.str("filter"), c.optDouble("filterK", .85).toFloat(), c.str("effect"), c.optDouble("effectK", .75).toFloat(), c.str("trans"), c.optLong("transMs", 800)) },
            o.optJSONArray("cues").map { q -> val w = q.getJSONArray("w"); Cue(q.getString("id"), q.str("clip"), q.getLong("a"), q.getLong("b"), (0 until w.length()).map { i -> val x = w.getJSONArray(i); Word(x.getString(0), x.getLong(1), x.getLong(2), x.optInt(3, 1) == 1) }, q.optBoolean("auto")) },
            m?.let { Music(it.getString("uri"), it.optString("name"), it.optLong("dur"), it.optDouble("vol", .5).toFloat(), it.optJSONArray("beats")?.let { b -> (0 until b.length()).map { i -> b.getInt(i) } } ?: emptyList()) },
            l?.let { Look(it.optString("style", "lit"), it.optInt("place"), it.optInt("color")) } ?: Look(), o.optLong("saved"))
    }
}

/** Finds the beat of a piece of music from its sound (22 050 samples a second, one channel). */
object Beats {
    const val RATE = 22050
    fun find(x: FloatArray): List<Int> {
        val n = 1024; val h = 256; val frames = (x.size - n) / h; if (frames < 200) return emptyList()
        val win = FloatArray(n) { (.5 - .5 * Math.cos(2 * Math.PI * it / (n - 1))).toFloat() }
        val re = FloatArray(n); val im = FloatArray(n); var prev = FloatArray(199); val d = DoubleArray(frames - 1); val drum = DoubleArray(frames - 1)
        for (f in 0 until frames) {
            for (i in 0 until n) { re[i] = x[f * h + i] * win[i]; im[i] = 0f }
            fft(re, im); val cur = FloatArray(199); var up = 0.0
            var low = 0.0
            for (k in 1 until 200) { // the drum's low end leads; the rest helps
                val v = (Math.log1p(5.0 * Math.sqrt((re[k] * re[k] + im[k] * im[k]).toDouble())) * if (k <= 6) 12 else 1).toFloat(); cur[k - 1] = v
                if (f > 0) { val j = max(0f, v - prev[k - 1]); up += j; if (k <= 6) low += j }
            }
            if (f > 0) { d[f - 1] = up + 2 * low; drum[f - 1] = low }; prev = cur
        }
        val m = d.size; val pre = DoubleArray(m + 1); for (i in 0 until m) pre[i + 1] = pre[i] + d[i]
        val e = DoubleArray(m) { i -> val a = max(0, i - 21); val b = min(m, i + 22); max(0.0, d[i] - (pre[b] - pre[a]) / (b - a)) }
        val sd = Math.sqrt(e.sumOf { it * it } / m); if (sd < 1e-6) return emptyList()
        val fr = RATE / h.toDouble(); val lo = (fr * 60 / 180).toInt(); val hi = (fr * 60 / 70).toInt()
        fun ac(l: Int): Double { var s = 0.0; for (i in 0 until m - l) s += e[i] * e[i + l]; return s }
        var best = -1.0; var per = lo
        for (l in lo until hi) { val g = Math.log(60 * fr / l / 115) / Math.log(2.0) / .7; val v = (ac(l) + .5 * (if (2 * l < m) ac(2 * l) else 0.0)) * Math.exp(-.5 * g * g); if (v > best) { best = v; per = l } }
        val c = DoubleArray(m) { i -> var s = 0.0; val w = doubleArrayOf(.25, .5, 1.0, .5, .25); for (j in -2..2) if (i + j in 0 until m) s += e[i + j] * w[j + 2]; s }
        fun at(q: Double): Double { val i = q.toInt(); if (i >= m - 1) return 0.0; val f = q - i; return c[i] * (1 - f) + c[i + 1] * f }
        var bv = -1.0; var bt = per.toDouble(); var bp = 0.0
        for (k in 0..60) { val t = per * (.97 + .001 * k); val cnt = ((m - 1) / t).toInt(); var ph = 0.0
            while (ph < t) { var s = 0.0; for (i in 0 until cnt) s += at(ph + t * i); s /= cnt; if (s > bv) { bv = s; bt = t; bp = ph }; ph += 1.0 } }
        // the deep drum has the last word: light hits between the beats neither double the tempo nor take its place
        fun deep(from: Double, step: Double): Double { var t = 0.0; var n = 0; var q = from; while (q < m) { val r = q.toInt(); t += (max(0, r - 3) until min(m, r + 5)).maxOf { drum[it] }; n++; q += step }; return t / max(1, n) }
        if (60 * fr / bt > 135) { val a = deep(bp, 2 * bt); val b = deep(bp + bt, 2 * bt); if (min(a, b) < .5 * max(a, b)) { if (b > a) bp += bt; bt *= 2 } }
        if (deep(bp + bt / 2, bt) > 1.6 * deep(bp, bt)) bp = if (bp >= bt / 2) bp - bt / 2 else bp + bt / 2
        val out = ArrayList<Int>(); var q = bp
        while (q < m) { var i = q.toInt(); var top = -1.0; for (r in max(0, q.toInt() - 3) until min(m, q.toInt() + 5)) if (e[r] > top) { top = e[r]; i = r }
            if (top <= sd) i = q.toInt(); out += (((i + 1) * h + n / 2) * 1000.0 / RATE + 10).toInt(); q += bt }
        return out.distinct()
    }
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size; var j = 0
        for (i in 1 until n) { var bit = n shr 1; while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }; j = j xor bit; if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val b = im[i]; im[i] = im[j]; im[j] = b } }
        var len = 2
        while (len <= n) { val ang = -2 * Math.PI / len; val wr = Math.cos(ang); val wi = Math.sin(ang); var i = 0
            while (i < n) { var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) { val a = i + k; val b = a + len / 2; val xr = (re[b] * cr - im[b] * ci).toFloat(); val xi = (re[b] * ci + im[b] * cr).toFloat(); re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi; val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t }
                i += len }
            len = len shl 1 }
    }
}

/** Turns heard words into short lines that fit a phone screen. */
object Lines {
    fun group(ws: List<Word>, clip: String?, id: () -> String): List<Cue> {
        val out = ArrayList<Cue>(); var cur = ArrayList<Word>()
        fun close() { if (cur.isNotEmpty()) { out += Cue(id(), clip, cur.first().a, cur.last().b, cur, true); cur = ArrayList() } }
        for (w in ws) {
            val last = cur.lastOrNull()
            if (last != null && (w.a - last.b > 600 || cur.size >= 4 || cur.sumOf { it.t.length } + w.t.length > 24 || last.t.last() in ".؟!،")) close()
            cur += w
        }
        close()
        // a line stays up until the next one, for half a second at most
        return out.mapIndexed { i, q -> val next = out.getOrNull(i + 1)?.a ?: (q.b + 500); q.copy(b = min(next, q.b + 500)) }
    }
    fun near(a: Float, b: Float) = abs(a - b) < .001f
}
