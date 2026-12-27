package ly.emad.matn.model

/** ألوان النص والتمييز بأسمائها لا بدرجاتها: لكل اسم درجة نهارية وأخرى ليلية، والملف المصدَّر يأخذ النهارية. */
enum class Ink(val code: String, val light: Int, val dark: Int) {
    RED("red", 0xFFA3261D.toInt(), 0xFFFF9A8F.toInt()), ORANGE("orange", 0xFF8F4400.toInt(), 0xFFF0B070.toInt()), GREEN("green", 0xFF1F6A42.toInt(), 0xFF8FDCAE.toInt()), TEAL("teal", 0xFF0B6473.toInt(), 0xFF7FD5E2.toInt()),
    BLUE("blue", 0xFF1F4FA3.toInt(), 0xFF9DC0FF.toInt()), PURPLE("purple", 0xFF6A3AA0.toInt(), 0xFFCDAAF5.toInt()), PINK("pink", 0xFFA01F63.toInt(), 0xFFF7A3CC.toInt());
    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } }
}
enum class Mark(val code: String, val light: Int, val dark: Int) {
    YELLOW("yellow", 0xFFFFE9A6.toInt(), 0xFF54460C.toInt()), GREEN("green", 0xFFCDEFD8.toInt(), 0xFF1C4A2D.toInt()), BLUE("blue", 0xFFCFE8F9.toInt(), 0xFF173F54.toInt()), PINK("pink", 0xFFFBD9E6.toInt(), 0xFF55203A.toInt()), PURPLE("purple", 0xFFE9DDF9.toInt(), 0xFF3D2A58.toInt());
    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } }
}
/**
 * خط من خطوط التطبيق أو ملف أضافه المستخدم (رمزه يبدأ بـ u-). الرمز وحده يُحفظ مع النص، فلا يضيع اسم خط حُذف ملفه أو جاء من إصدار أحدث.
 * لكل رمز كائن واحد، فالمقارنة سريعة.
 */
class Face private constructor(val code: String) {
    val own get() = code.startsWith(OWN)
    override fun toString() = code
    companion object {
        const val OWN = "u-"; const val MAX = 40
        private val pool = java.util.concurrent.ConcurrentHashMap<String, Face>()
        /** null إن كان الرمز فارغًا أو فيه ما لا نكتبه نحن، فلا يدخل شيء غريب من ملف أو حافظة. */
        fun of(code: String?): Face? = if (code.isNullOrEmpty() || code.length > MAX || !code.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) null else pool.getOrPut(code) { Face(code) }
        val AMIRI = of("amiri")!!; val PLEX = of("plex")!!; val CAIRO = of("cairo")!!; val ALMARAI = of("almarai")!!; val MARKAZI = of("markazi")!!; val RUQAA = of("ruqaa")!!
        /** الخطوط الستة الأولى، بترتيبها القديم. */
        val entries = listOf(AMIRI, PLEX, CAIRO, ALMARAI, MARKAZI, RUQAA)
    }
}

/** تنسيق الحرف. القيم الفارغة تتبع نمط الفقرة. [latin] خط الحروف اللاتينية وأرقامها، وإن كان فارغًا أخذت خط [face]. */
data class Fmt(val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val ink: Ink? = null, val mark: Mark? = null, val face: Face? = null, val size: Int = 0, val latin: Face? = null) {
    val plain get() = this == PLAIN
    companion object { val PLAIN = Fmt() }
}

enum class Look(val code: String, val size: Int) { BODY("", 14), TITLE("title", 22), HEADING("head", 17); companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: BODY } }
/** START مع بداية الفقرة حسب اتجاهها. الباقي ثابت كما اختاره المستخدم. */
enum class Align(val code: String) { START(""), RIGHT("r"), CENTER("c"), LEFT("l"), JUSTIFY("j"); companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: START } }
enum class ListKind(val code: String) { NONE(""), BULLET("b"), NUMBER("n"); companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: NONE } }
enum class Direction(val code: String) { AUTO(""), RTL("r"), LTR("l"); companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: AUTO } }

data class ParaStyle(val look: Look = Look.BODY, val align: Align = Align.START, val list: ListKind = ListKind.NONE, val level: Int = 0, val direction: Direction = Direction.AUTO,
    /** تباعد السطور بالمئة من ارتفاع سطر الفقرة، والسطور متساوية. صفر يعني تلقائي: كل سطر بارتفاع حروفه. */
    val line: Int = 0) {
    val plain get() = this == PLAIN
    /** نمط السطر الجديد بعد هذه الفقرة: بعد العنوان نص عادي، وما سواه يستمر. */
    fun next() = if (look == Look.BODY) this else copy(look = Look.BODY)
    companion object { val PLAIN = ParaStyle(); const val MAX_LEVEL = 8; val LINES = listOf(0, 100, 115, 150, 200) }
}

object Sizes { val all = listOf(8, 9, 10, 11, 12, 14, 16, 18, 20, 22, 24, 28, 32, 36, 48, 72)
    fun up(s: Int) = all.firstOrNull { it > s } ?: all.last()
    fun down(s: Int) = all.lastOrNull { it < s } ?: all.first() }

/**
 * تنسيق مقطع من النص: أطوال متتابعة، ولكل طول تنسيقه. المقطع العادي كله قائمة فارغة، فلا تكلّف المستندات بلا تنسيق شيئًا.
 * القيمة لا تتغيّر بعد إنشائها، فتُحفظ في خطوات التراجع كما هي.
 */
class Runs private constructor(val length: Int, private val ends: IntArray, private val fmts: Array<Fmt>) {
    val plain get() = ends.isEmpty()
    val count get() = if (plain) (if (length == 0) 0 else 1) else ends.size
    fun fmtOf(i: Int) = if (plain) Fmt.PLAIN else fmts[i]
    fun startOf(i: Int) = if (i == 0) 0 else ends[i - 1]
    fun endOf(i: Int) = if (plain) length else ends[i]
    private fun indexAt(at: Int): Int { var lo = 0; var hi = ends.size - 1; while (lo < hi) { val m = (lo + hi) / 2; if (ends[m] > at) hi = m else lo = m + 1 }; return lo }
    fun at(at: Int): Fmt = if (plain || length == 0) Fmt.PLAIN else fmts[indexAt(at.coerceIn(0, length - 1))]
    fun forEach(f: (Int, Int, Fmt) -> Unit) { if (plain) { if (length > 0) f(0, length, Fmt.PLAIN) } else for (i in ends.indices) f(startOf(i), ends[i], fmts[i]) }
    fun slice(a: Int, b: Int): Runs {
        require(a in 0..b && b <= length) { "$a $b of $length" }
        if (plain || a == b) return of(b - a); if (a == 0 && b == length) return this
        val out = Builder(); var i = indexAt(a); var s = a
        while (s < b) { val e = minOf(b, ends[i]); out.add(e - s, fmts[i]); s = e; i++ }
        return out.build()
    }
    fun map(a: Int, b: Int, f: (Fmt) -> Fmt): Runs {
        if (a >= b) return this
        val out = Builder(); forEach { s, e, x -> val m = maxOf(s, a); val n = minOf(e, b); if (m >= n) out.add(e - s, x) else { out.add(m - s, x); out.add(n - m, f(x)); out.add(e - n, x) } }
        return out.build()
    }
    fun replace(a: Int, b: Int, with: Runs): Runs = if (plain && with.plain) of(length - (b - a) + with.length) else Builder().add(slice(0, a)).add(with).add(slice(b, length)).build()
    override fun equals(other: Any?) = other is Runs && other.length == length && other.ends.contentEquals(ends) && other.fmts.contentEquals(fmts)
    override fun hashCode() = 31 * length + fmts.contentHashCode()
    override fun toString() = buildString { this@Runs.forEach { a, b, f -> append("[$a,$b $f]") } }

    class Builder {
        private var ends = IntArray(8); private val fmts = ArrayList<Fmt>(); private var at = 0
        fun add(n: Int, f: Fmt): Builder {
            if (n <= 0) return this; at += n; val k = fmts.size
            if (k > 0 && fmts[k - 1] == f) { ends[k - 1] = at; return this }
            if (k == ends.size) ends = ends.copyOf(k * 2)
            ends[k] = at; fmts += f; return this
        }
        fun add(r: Runs): Builder { r.forEach { a, b, f -> add(b - a, f) }; return this }
        fun build(): Runs = if (fmts.isEmpty() || fmts.size == 1 && fmts[0].plain) of(at) else Runs(at, ends.copyOf(fmts.size), fmts.toTypedArray())
    }
    companion object {
        private val NO_ENDS = IntArray(0); private val NO_FMTS = emptyArray<Fmt>(); private val short = Array(256) { Runs(it, NO_ENDS, NO_FMTS) }
        /** مقطع عادي بهذا الطول. */
        fun of(n: Int) = if (n < 256) short[n] else Runs(n, NO_ENDS, NO_FMTS)
        fun of(n: Int, f: Fmt) = if (f.plain) of(n) else Builder().add(n, f).build()
    }
}

/** أرقام القوائم ونقاطها. */
object Markers {
    private const val ABJAD = "أبجدهوزحطيكلمنسعفصقرشتثخذضظغ"
    /** المستوى الأول 1. ثم أ. ثم 1) ويتكرر. */
    fun number(n: Int, level: Int, rtl: Boolean): String = when (level % 3) {
        0 -> "$n."
        1 -> if (rtl) (if (n <= ABJAD.length) "${ABJAD[n - 1]}." else "$n.") else (if (n <= 26) "${'a' + (n - 1)}." else "$n.")
        else -> "$n)"
    }
    fun bullet(level: Int) = when (level % 3) { 0 -> "•"; 1 -> "◦"; else -> "▪" }
    /** يعدّ البنود بالترتيب: القائمة تُقطع بفقرة عادية، والمستوى الأعمق يبدأ من 1 تحت كل بند. */
    class Counter { private val n = IntArray(ParaStyle.MAX_LEVEL + 1)
        fun next(s: ParaStyle): Int {
            if (s.list == ListKind.NONE) { n.fill(0); return 0 }
            val l = s.level.coerceIn(0, ParaStyle.MAX_LEVEL); for (k in l + 1 until n.size) n[k] = 0
            if (s.list == ListKind.BULLET) { n[l] = 0; return 0 }
            return ++n[l]
        }
    }
}
