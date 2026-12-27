package ly.emad.qabas

import java.text.Normalizer

/** Which language a text is in, how it is cut for translating, and whether the translation kept every number and address. Pure logic, no phone needed. */
object Tongue {
    enum class To { ARABIC, ENGLISH }
    private fun latin(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '\u00c0'..'\u024f'
    /** Without its links and addresses: those say nothing about the language. */
    private fun bare(s: String): String { val b = StringBuilder(s); for (f in Kind.all(s)) if (f.k == Kind.K.LINK || f.k == Kind.K.EMAIL) for (i in f.at) b[i] = ' '; return b.toString() }
    /** English and Arabic share the page with other languages that use the same letters: a few small words tell them apart. */
    private val foreign = setOf("le", "la", "les", "des", "du", "une", "est", "et", "vous", "votre", "nous", "pour", "avec", "dans", "sur", "que", "qui", "pas", "il", "elle", "je", "au", "aux", "ce", "cette", "el", "los", "las", "una", "es", "para", "con", "por", "su", "del", "y", "der", "die", "das", "und", "ist", "nicht", "ein", "eine", "mit", "für", "auf", "di", "che", "non", "per", "sono", "della", "gli", "ve", "bir", "bu", "için", "ile", "da", "de", "do", "não", "em", "um", "uma", "os", "são", "het", "een", "van", "en", "votre", "merci", "bonjour")
    private val english = setOf("the", "of", "and", "to", "is", "in", "for", "you", "your", "a", "with", "on", "this", "that", "are", "be", "we", "our", "it", "at", "by", "or", "from", "not", "will", "has", "have", "please", "can", "an", "was", "if", "as", "but", "all", "now", "new", "no")
    enum class Why { OK, NOTHING, OTHER }
    /** What can be translated here, and into which language: the other one of the two that most of it is written in. */
    fun aim(raw: String): Pair<Why, To> { val s = bare(raw); val ar = s.count { Order.rtl(it) && it.isLetter() }; val en = s.count(::latin); val other = s.count { it.isLetter() && !Order.rtl(it) && !latin(it) || it in '\u0590'..'\u05ff' }
        if (ar + en + other < 2) return Why.NOTHING to To.ARABIC; if (other > ar + en) return Why.OTHER to To.ARABIC
        if (ar * 1.3f >= en) return Why.OK to To.ENGLISH
        val w = Regex("[\\p{L}']+").findAll(s.lowercase()).map { it.value }.filter { it.all { c -> latin(c) || c == '\'' } }.toList(); val f = w.count { it in foreign }; val e = w.count { it in english }; val marks = s.count { it in '\u00c0'..'\u024f' }
        return (if (f >= 2 && f > e || marks >= 2 && marks * 25 > en && f >= e) Why.OTHER else Why.OK) to To.ARABIC }

    /** One line of what he chose: [w] how long it is on the screen, [h] how high, [gap] how far under the line before it. */
    class Line(val text: String, val w: Float = 0f, val h: Float = 1f, val gap: Float = 0f)
    private val bullet = Regex("^\\s*(?:[-–•●▪◦*✓✔☑▢□■]|\\d{1,2}[.)\\-])\\s+"); private val ends = Regex("[.!?؟:؛…]['\"»)\\]]*\\s*$")
    /** A sentence that ran on into the next line is one sentence again: the line was full, had no end, and the next one goes on in the same letters. */
    fun flow(l: List<Line>): List<String> { val o = ArrayList<StringBuilder>(); val full = l.maxOfOrNull { it.w } ?: 0f; var p: Line? = null
        for (x in l) { val t = x.text.trim(); if (t.isEmpty()) { p = null; continue }; val q = p; val room = if (t.isEmpty()) 0f else x.w * (t.substringBefore(' ').length + 1.5f) / t.length; val low = t[0] in 'a'..'z'; val same = q != null && full > 0 && q.w > full * .6f && q.w + room * 1.3f > full && !ends.containsMatchIn(q.text) && !bullet.containsMatchIn(t) && kotlin.math.abs(q.h - x.h) < maxOf(q.h, x.h) * .3f && x.gap < x.h * (if (low) 2f else 1.1f) && words(q.text) >= (if (low) 3 else 4) && ar(q.text) == ar(t)
            if (same) o.last().append(' ').append(t) else o += StringBuilder(t); p = x }
        return o.map { it.toString() } }
    private fun words(s: String) = s.trim().split(Regex("\\s+")).size
    private fun ar(s: String): Boolean { val a = s.count { Order.rtl(it) }; return a * 1.3f >= s.count(::latin) }

    /** A piece of the text: either left as it is, or a sentence to be translated. [new]: it begins a line. */
    class Piece(val text: String, val go: Boolean, val new: Boolean)
    /** Sentence by sentence. What has no words, or is already in the language that is asked for, stays word for word. */
    fun pieces(l: List<String>, to: To): List<Piece> { val o = ArrayList<Piece>()
        for (line in l) { val s = bare(line); val a = s.count { Order.rtl(it) && it.isLetter() }; val e = s.count(::latin); val mine = if (to == To.ENGLISH) a else e
            if (mine < 2 || mine * 4 < (if (to == To.ENGLISH) e else a)) { o += Piece(line, false, true); continue }
            var first = true; bullet.find(line)?.let { o += Piece(it.value.trim(), false, true); first = false }; val rest = line.substring(bullet.find(line)?.value?.length ?: 0)
            for (z in split(rest)) { o += Piece(z, z.any { it.isLetter() }, first); first = false } }
        return o }
    private val stop = Regex("(?<=[.!?؟…])['\"»)\\]]*\\s+(?=[\\p{L}\\p{N}\"«(])|(?<=[؛;])\\s+")
    private val short = Regex("(?:^|\\s)(?:\\p{L}|Mr|Mrs|Ms|Dr|St|No|vs|etc|e\\.g|i\\.e|د|م|ص|ت|أ)\\.$")
    fun split(s: String): List<String> { val o = ArrayList<String>(); var at = 0; for (m in stop.findAll(s)) { val a = s.substring(at, m.range.first); if (short.containsMatchIn(a)) continue; o += a.trim(); at = m.range.last + 1 }; o += s.substring(at).trim()
        // a sentence as long as a page is cut at a comma, or where it can be
        return o.filter { it.isNotEmpty() }.flatMap { z -> if (z.length <= MOST) listOf(z) else chop(z) } }
    private const val MOST = 320
    private fun chop(z: String): List<String> { val o = ArrayList<String>(); var r = z; while (r.length > MOST) { val c = r.take(MOST); val k = maxOf(c.lastIndexOf("، "), c.lastIndexOf(", ")).takeIf { it > MOST / 3 } ?: c.lastIndexOf(' ').takeIf { it > MOST / 3 } ?: (MOST - 1); o += r.substring(0, k + 1).trim(); r = r.substring(k + 1).trim() }; if (r.isNotEmpty()) o += r; return o }

    // ---- what must not change
    private val num = Regex("\\d+(?:[.,:/\\-]\\d+)*")
    private fun nums(s: String) = num.findAll(Kind.west(s)).map { it.value.replace(",", "").replace(Regex("[/\\-]"), "-") }.toList()
    /** The numbers and addresses of [src] that [out] doesn't have, and those it has made up. A date may turn its order. */
    fun lost(src: String, out: String): List<String> { val o = ArrayList<String>(); val b = nums(out).toMutableList(); for (n in nums(src)) if (!b.remove(n)) { val t = b.firstOrNull { it.contains('-') && it.split('-').sorted() == n.split('-').sorted() } ?: b.firstOrNull { it.none { c -> c == '.' } && n.none { c -> c == '.' } && it.filter(Char::isDigit) == n.filter(Char::isDigit) }; if (t != null) b.remove(t) else o += n }; o += b
        for (f in Kind.all(src)) if ((f.k == Kind.K.LINK || f.k == Kind.K.EMAIL) && f.clean !in out) o += f.clean; return o }
    private val coin = Regex("\\b(?:LYD|LBD|LD|JD|KD|BD|TD|JOD|KWD|BHD|TND|DZD|IQD|ID|DA|DT)s?\\b\\s?")
    /** The word is only "dinar": whose dinar, the text doesn't say, so the translation may not say it either. */
    fun mend(src: String, out: String, to: To): String { var t = out.trim()
        // the same digits with another point or comma are another amount: the number is written as it was
        val own = num.findAll(Kind.west(src)).map { it.value }.filter { it.any { c -> c == '.' || c == ',' } }.toList(); if (own.isNotEmpty()) t = num.replace(Kind.west(t)) { m -> own.firstOrNull { it.filter(Char::isDigit) == m.value.filter(Char::isDigit) && it != m.value } ?: m.value }
        if (to == To.ENGLISH && Regex("دينار|دنانير|د\\.ل").containsMatchIn(src) && !Regex("أردني|اردني|كويتي|بحريني|تونسي|جزائري|عراقي").containsMatchIn(src)) { val w = if (Regex("ليبي|د\\.ل").containsMatchIn(src)) "LYD" else "dinars"; t = t.replace(Regex(coin.pattern + "(\\d[\\d.,]*\\d|\\d)"), "$1 $w").replace(Regex("(\\d)\\s?" + coin.pattern.trimEnd('?', 's', '\\')), "$1 $w") }
        return t }
    private val dinar = Regex("([\\d\u0660-\u0669])\\s?د\\.\\s?ل(?![\u0621-\u064a])\\.?")
    /** Words of Libya that the model doesn't know, in words that it does. */
    private val local = mapOf("شن" to "ماذا", "شنو" to "ما", "شني" to "ما", "نبي" to "أريد", "نبوا" to "نريد", "تبي" to "تريد", "تبوا" to "تريدون", "يبي" to "يريد", "يبوا" to "يريدون", "نبيك" to "أريدك أن", "توا" to "الآن", "تو" to "الآن", "باش" to "لكي", "هلبا" to "كثيرًا", "واجد" to "كثيرًا", "مش" to "ليس", "موش" to "ليس", "وين" to "أين", "علاش" to "لماذا", "ليش" to "لماذا", "كيفاش" to "كيف", "قداش" to "كم", "هني" to "هنا", "غدوة" to "غدًا", "معش" to "لم يعد", "هكي" to "هكذا", "باهي" to "حسنًا", "إيه" to "نعم", "خوي" to "أخي", "فيسع" to "بسرعة", "امتى" to "متى", "بكري" to "سابقًا", "حني" to "نحن", "نتوا" to "أنتم", "ماعنديش" to "ليس عندي", "ماعندناش" to "ليس عندنا", "لاباس" to "كيف الحال")
    private val holy = Regex("الله|محمد|رسول|صلى|النبي|سورة"); private val word = Regex("[\\u0621-\\u0652]+")
    fun plain(s: String): String { val sure = !holy.containsMatchIn(s); return word.replace(s.replace(dinar, "$1 دينار ليبي")) { m -> if (!sure && m.value == "نبي") m.value else local[m.value] ?: m.value } }
    /** The pieces and their translations, laid out in lines as the text was. */
    fun join(p: List<Piece>, t: List<String?>): String { val b = StringBuilder(); p.forEachIndexed { i, x -> val s = t.getOrNull(i) ?: return b.toString(); if (b.isNotEmpty()) b.append(if (x.new) "\n" else " "); b.append(s) }; return b.toString() }
}

/** Cuts words into the pieces that the translator knows (a unigram model), and puts them together again. */
class Pieces(lines: Sequence<String>) {
    private val at = HashMap<String, Int>(70_000); private val score = ArrayList<Float>(); private val name = ArrayList<String>(); private val byte = IntArray(256) { -1 }; private var most = 1; private var low = 0f
    init { for (l in lines) { val k = l.indexOf('\t'); if (k < 0) continue; val i = name.size; val h = l.substring(0, k); val w = l.substring(k + 1); name += w; when (h) { "u", "c" -> score += 0f; "b" -> { byte[w.substring(3, 5).toInt(16)] = i; score += 0f }; else -> { val v = h.toFloat(); score += v; at[w] = i; most = maxOf(most, w.length); low = minOf(low, v) } } } }
    fun clean(s: String): String { val b = StringBuilder(); for (c in Normalizer.normalize(s, Normalizer.Form.NFKC)) { if (c.isWhitespace() || c == '\u00a0' || c == '\u200b' || c == '\ufeff' || c in '\u200c'..'\u200f' && false) b.append(' ') else if (c.isISOControl() || c == '\u00ad') continue else b.append(c) }; return b.toString().trim().replace(Regex(" +"), " ") }
    fun ids(raw: String): List<Int> { val s = "\u2581" + clean(raw).replace(' ', '\u2581'); val n = s.length; val best = FloatArray(n + 1) { -1e9f }; val from = IntArray(n + 1); val id = IntArray(n + 1); best[0] = 0f
        for (i in 0 until n) { if (best[i] < -1e8f) continue; val u = Character.charCount(s.codePointAt(i)); var one = false
            for (k in 1..minOf(most, n - i)) { val v = at[s.substring(i, i + k)] ?: continue; if (k == u) one = true; val z = best[i] + score[v]; if (z > best[i + k]) { best[i + k] = z; from[i + k] = i; id[i + k] = v } }
            if (!one) { val z = best[i] + low - 10f; if (z > best[i + u]) { best[i + u] = z; from[i + u] = i; id[i + u] = -1 } } }
        val o = ArrayList<Int>(); var i = n; while (i > 0) { val a = from[i]; if (id[i] >= 0) o += id[i] else for (x in s.substring(a, i).toByteArray(Charsets.UTF_8).reversed()) o += byte[x.toInt() and 255]; i = a }
        return o.reversed() }
    fun text(l: List<Int>): String { val o = java.io.ByteArrayOutputStream(); for (i in l) { val w = name[i]; if (w.length == 6 && w.startsWith("<0x")) o.write(w.substring(3, 5).toInt(16)) else o.write(w.replace('\u2581', ' ').toByteArray(Charsets.UTF_8)) }; return String(o.toByteArray(), Charsets.UTF_8).trim() }
}
