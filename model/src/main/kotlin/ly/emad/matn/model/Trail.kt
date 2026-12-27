package ly.emad.matn.model

import java.security.MessageDigest

/** نوع الصف في سجل التغييرات. الرمز وحده يُحفظ. */
enum class TrailKind(val code: String) {
    /** أول صف: مستند جديد، أو مستند أقدم من السجل، أو نسخة، أو مستند نظيف من ورقة. */
    BORN("new"), OLDER("old"), COPIED("copy"), FROM_PAPER("paper"),
    WRITE("w"), DELETE("d"), CHANGE("r"), FORMAT("f"), REPLACE("s"), RESTORE("v"), UNDO("u"), REDO("y"),
    /** تغييرات الورقة المصوّرة. */
    WORD("pw"), WORD_OFF("px"), WORD_BACK("pb"), TUNE("pt"), PAGE_ADD("pa"), PAGE_DROP("pd"), PAGE_NEW("pr"), PAGE_READ("pe"),
    /** رمز من إصدار أحدث. */
    OTHER("?");
    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: OTHER }
}

/** نص مركّب من قطع، كل قطعة بطولها قبلها، فلا يحتاج النص إلى علامات تفصل بينها ولا يختلط بها. */
object Pack {
    fun join(l: List<String>): String = buildString(l.sumOf { it.length + 6 }) { for (s in l) { val x = safe(s); append(x.length).append(':').append(x) } }
    /** null إن كان النص تالفًا. */
    fun split(t: String): List<String>? {
        val out = ArrayList<String>(); var i = 0
        while (i < t.length) { val c = t.indexOf(':', i); if (c < 0 || c - i > 9) return null; val n = t.substring(i, c).toIntOrNull() ?: return null; if (n < 0 || c + 1 + n > t.length) return null; out += plain(t.substring(c + 1, c + 1 + n)) ?: return null; i = c + 1 + n }
        return out
    }
    /** نصف رمز تعبيري لا تقبله قاعدة البيانات، فيُكتب برقمه. */
    private fun half(s: String, i: Int) = s[i].isHighSurrogate() && (i + 1 >= s.length || !s[i + 1].isLowSurrogate()) || s[i].isLowSurrogate() && (i == 0 || !s[i - 1].isHighSurrogate())
    private fun safe(s: String): String { if (s.indices.none { s[it] == '\\' || s[it] == '\u0000' || s[it].isSurrogate() && half(s, it) }) return s
        return buildString(s.length + 16) { for (i in s.indices) { val c = s[i]; if (c == '\\') append("\\\\") else if (c == '\u0000' || c.isSurrogate() && half(s, i)) append("\\").append(c.code.toString(16).padStart(4, '0')) else append(c) } } }
    private fun plain(s: String): String? { if ('\\' !in s) return s
        return buildString(s.length) { var i = 0; while (i < s.length) { if (s[i] != '\\') append(s[i++]) else if (i + 1 < s.length && s[i + 1] == '\\') { append('\\'); i += 2 } else { if (i + 5 > s.length) return null; append((s.substring(i + 1, i + 5).toIntOrNull(16) ?: return null).toChar()); i += 5 } } } }
}

/** صف جديد أو صف تغيّر منذ آخر حفظ. لا يحمل نصه المكتوب إلا عند الحفظ، خارج خيط الشاشة. */
class TrailEntry(val seq: Long, val kind: TrailKind, val began: Long, val ended: Long, val edits: List<Edit> = emptyList(), val from: Int = 0, val to: Int = 0,
    /** رقم الصف الذي تراجع عنه هذا الصف أو أعاده أو رجع إلى ما قبله. */
    val target: Long = 0, val about: String = "", val words: List<String> = emptyList()) {
    /** يمكن التراجع عنه وإعادته. */
    val step get() = when (kind) { TrailKind.WRITE, TrailKind.DELETE, TrailKind.CHANGE, TrailKind.FORMAT, TrailKind.REPLACE, TrailKind.RESTORE -> true; else -> false }
}

/** ما يظهر من الصف في القائمة. [old] و[new] مقطعان قصيران، و[tags] ما تغيّر من التنسيق. */
class TrailNote(val target: Long, val old: String, val new: String, val oldMore: Int, val newMore: Int, val tags: List<String>, val count: Int, val about: String, val words: List<String>)

object Trail {
    const val SHOWN = 120
    /** أكثر ما يُحفظ لمستند واحد. الأقدم يُحذف بعده، ويقول السجل ذلك. */
    const val ROWS = 5000; const val LETTERS = 12_000_000L

    private fun cut(s: String): String { val t = s.take(SHOWN); return if (t.isNotEmpty() && t.last().isHighSurrogate()) t.dropLast(1) else t }
    /** أسماء ما تغيّر بين تنسيقين، بترتيب ثابت. */
    fun tags(e: Edit.Look): List<String> {
        val out = LinkedHashSet<String>(); val o = e.oldRuns; val n = e.newRuns
        if (o != null && n != null) { var i = 0; while (i < o.length) { val a = o.at(i); val b = n.at(i)
            if (a.bold != b.bold) out += "bold"; if (a.italic != b.italic) out += "italic"; if (a.underline != b.underline) out += "underline"; if (a.ink != b.ink) out += "ink"; if (a.mark != b.mark) out += "mark"; if (a.face != b.face) out += "face"; if (a.latin != b.latin) out += "latin"; if (a.size != b.size) out += "size"
            i = minOf(edge(o, i), edge(n, i)) } }
        val s = e.oldStyles; val t = e.newStyles
        if (s != null && t != null) for (k in 0 until minOf(s.size, t.size)) { val a = s[k]; val b = t[k]; if (a == b) continue
            if (a.look != b.look) out += "look"; if (a.align != b.align) out += "align"; if (a.list != b.list) out += "list"; if (a.level != b.level) out += "level"; if (a.direction != b.direction) out += "direction"; if (a.line != b.line) out += "line" }
        return ORDER.filter { it in out }
    }
    private val ORDER = listOf("face", "latin", "size", "bold", "italic", "underline", "ink", "mark", "look", "align", "list", "level", "direction", "line")
    private fun edge(r: Runs, at: Int): Int { if (r.plain) return r.length; var lo = 0; var hi = r.count - 1; while (lo < hi) { val m = (lo + hi) / 2; if (r.endOf(m) > at) hi = m else lo = m + 1 }; return r.endOf(lo) }

    // ــ الملخص ــ
    fun note(e: TrailEntry): String {
        val t = e.edits.firstOrNull { it is Edit.Text } as Edit.Text?; val tags = LinkedHashSet<String>(); for (x in e.edits) if (x is Edit.Look) tags += tags(x)
        return Pack.join(listOf(e.target.toString(), cut(t?.old ?: ""), cut(t?.new ?: ""), "${maxOf(0, (t?.old?.length ?: 0) - SHOWN)}", "${maxOf(0, (t?.new?.length ?: 0) - SHOWN)}", ORDER.filter { it in tags }.joinToString(","), e.edits.size.toString(), cut(e.about)) + e.words.map(::cut))
    }
    fun note(s: String): TrailNote? { val l = Pack.split(s) ?: return null; if (l.size < 8) return null
        return TrailNote(l[0].toLongOrNull() ?: return null, l[1], l[2], l[3].toIntOrNull() ?: 0, l[4].toIntOrNull() ?: 0, l[5].split(',').filter { it.isNotEmpty() }, l[6].toIntOrNull() ?: 0, l[7], l.drop(8)) }

    // ــ التعديلات نفسها، ليُرجع بها إلى أي نسخة ــ
    private fun styles(l: List<ParaStyle>?): String { if (l == null) return "-"; val out = ArrayList<String>(); var i = 0; while (i < l.size) { var j = i; while (j < l.size && l[j] == l[i]) j++; out += "${j - i}"; out += Codec.style(l[i]); i = j }; return Pack.join(out) }
    private fun styles(s: String): List<ParaStyle>? { if (s == "-") return null; val l = Pack.split(s) ?: throw IllegalArgumentException(); val out = ArrayList<ParaStyle>(); for (k in 0 until l.size / 2) { val n = l[2 * k].toInt(); require(n in 0..3_000_001 - out.size); val y = Codec.style(l[2 * k + 1]); repeat(n) { out += y } }; return out }
    private fun runs(r: Runs?) = if (r == null) listOf("-", "") else listOf(r.length.toString(), Codec.runs(r))
    private fun runs(n: String, t: String): Runs? = if (n == "-") null else Codec.runs(t, n.toInt())
    fun body(e: TrailEntry): String { if (e.edits.isEmpty()) return ""
        return Pack.join(listOf(e.from.toString(), e.to.toString()) + e.edits.map { x -> Pack.join(when (x) {
            is Edit.Text -> listOf("T", x.at.toString(), x.old, x.new, Codec.runs(x.oldRuns), Codec.runs(x.newRuns), styles(x.oldStyles), styles(x.newStyles))
            is Edit.Look -> listOf("L", x.at.toString()) + runs(x.oldRuns) + runs(x.newRuns) + listOf(styles(x.oldStyles), styles(x.newStyles)) }) }) }
    /** null إن كان الصف تالفًا. */
    fun edits(body: String): List<Edit>? = try { if (body.isEmpty()) emptyList() else Pack.split(body)!!.drop(2).map { s -> val l = Pack.split(s)!!; val at = l[1].toInt()
        if (l[0] == "T") Edit.Text(at, l[2], l[3], Codec.runs(l[4], l[2].length), Codec.runs(l[5], l[3].length), styles(l[6])!!, styles(l[7])!!) else Edit.Look(at, runs(l[2], l[3]), runs(l[4], l[5]), styles(l[6]), styles(l[7])) } } catch (_: RuntimeException) { null }
    fun span(body: String): Pair<Int, Int> { val l = Pack.split(body); return (l?.getOrNull(0)?.toIntOrNull() ?: 0) to (l?.getOrNull(1)?.toIntOrNull() ?: 0) }
}

/** ختم السجل: كل صف يحمل ختمًا فيه ختم الصف الذي قبله، فلا يتغيّر صف ولا يُحذف ولا يُضاف بينها من غير أن يظهر ذلك. */
interface Seal {
    /** اسم المفتاح، ليُعرف الصف الذي ختمه مفتاح لم يعد موجودًا. */
    val id: String
    fun mac(data: ByteArray): ByteArray
    /** بمفتاح ثابت، للاختبارات وحدها. */
    class Key(key: ByteArray) : Seal { private val k = javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"); override val id = hex(MessageDigest.getInstance("SHA-256").digest(key + 1)).take(12); override fun mac(data: ByteArray): ByteArray = javax.crypto.Mac.getInstance("HmacSHA256").run { init(k); doFinal(data) } }
    companion object { fun hex(b: ByteArray) = buildString(b.size * 2) { for (x in b) { append("0123456789abcdef"[(x.toInt() shr 4) and 15]); append("0123456789abcdef"[x.toInt() and 15]) } }
        fun of(s: Seal, vararg parts: Any): String = hex(s.mac(Pack.join(parts.map { it.toString() }).toByteArray(Charsets.UTF_8))) }
}
/** نتيجة فحص السجل. UNKNOWN: ختمه مفتاح لم يعد على الهاتف، فلا يُعرف أتغيّر أم لا. */
enum class Proof { WHOLE, CHANGED, UNKNOWN }

/** نسخة من المستند في الذاكرة يُرجع بها إلى الوراء تعديلًا تعديلًا، خارج خيط الشاشة. */
class Replay(text: CharSequence, var runs: Runs, styles: List<ParaStyle>) {
    val text = StringBuilder(text); val styles = ArrayList(styles)
    private var hintAt = 0; private var hintPara = 0
    private fun para(at: Int): Int { while (hintAt < at) if (text[hintAt++] == '\n') hintPara++; while (hintAt > at) if (text[--hintAt] == '\n') hintPara--; return hintPara }
    /** false إن لم يكن المستند كما كان عند هذا التعديل، ولا يتغيّر شيء حينئذ. */
    fun apply(e: Edit, forward: Boolean): Boolean { when (e) {
        is Edit.Text -> { val o = if (forward) e.old else e.new; val n = if (forward) e.new else e.old; val y0 = if (forward) e.oldStyles else e.newStyles; val y1 = if (forward) e.newStyles else e.oldStyles; val r = if (forward) e.newRuns else e.oldRuns
            if (e.at < 0 || e.at + o.length > text.length || !same(e.at, o) || r.length != n.length) return false; val p = para(e.at); if (p + y0.size > styles.size) return false
            text.replace(e.at, e.at + o.length, n); runs = runs.replace(e.at, e.at + o.length, r); if (y0.size == y1.size) for (k in y1.indices) styles[p + k] = y1[k] else { styles.subList(p, p + y0.size).clear(); styles.addAll(p, y1) } }
        is Edit.Look -> { val r = if (forward) e.newRuns else e.oldRuns; val y = if (forward) e.newStyles else e.oldStyles; if (e.at < 0 || e.at > text.length || r != null && e.at + r.length > text.length) return false; val p = para(e.at); if (y != null && p + y.size > styles.size) return false
            if (r != null) runs = runs.replace(e.at, e.at + r.length, r); if (y != null) for (k in y.indices) styles[p + k] = y[k] }
    }; return true }
    private fun same(at: Int, s: String): Boolean { for (i in s.indices) if (!same(text[at + i], s[i])) return false; return true }
    companion object {
        /** نصف رمز تعبيري وحده لا تحفظه قاعدة البيانات، فيعود منها علامة بديلة. هو نفسه وليس تغييرًا. */
        fun same(a: Char, b: Char) = a == b || a == '\uFFFD' && b.isSurrogate() || b == '\uFFFD' && a.isSurrogate()
    }
}
