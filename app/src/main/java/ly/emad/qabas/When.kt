package ly.emad.qabas

import java.time.LocalDate
import java.time.LocalTime

/** Finds the day, and the hour beside it, in what he chose. Pure logic; nothing is written into a calendar here. */
object When {
    /** [at]: where the date stands. [day] is null when there is no such day (31/2). */
    class Found(val at: IntRange, val day: LocalDate?, val time: LocalTime?, val guessed: Boolean)
    private val names = listOf(
        listOf("يناير", "كانون الثاني", "جانفي", "أي النار", "january", "jan"), listOf("فبراير", "شباط", "فيفري", "النوار", "february", "feb"), listOf("مارس", "آذار", "اذار", "الربيع", "march", "mar"), listOf("أبريل", "ابريل", "إبريل", "نيسان", "أفريل", "افريل", "الطير", "april", "apr"),
        listOf("مايو", "أيار", "ايار", "ماي", "الماء", "may"), listOf("يونيو", "يونيه", "حزيران", "جوان", "الصيف", "june", "jun"), listOf("يوليو", "يوليه", "تموز", "جويلية", "ناصر", "july", "jul"), listOf("أغسطس", "اغسطس", "آب", "أوت", "هانيبال", "august", "aug"),
        listOf("سبتمبر", "أيلول", "ايلول", "الفاتح", "september", "sept", "sep"), listOf("أكتوبر", "اكتوبر", "تشرين الأول", "تشرين الاول", "التمور", "october", "oct"), listOf("نوفمبر", "تشرين الثاني", "الحرث", "november", "nov"), listOf("ديسمبر", "كانون الأول", "كانون الاول", "الكانون", "december", "dec"))
    /** Names that are plain words too: only a year after them makes them a month. */
    private val loose = setOf("الربيع", "الطير", "الماء", "الصيف", "ناصر", "الفاتح", "الحرث", "التمور", "النوار", "هانيبال", "may", "mar", "آب")
    private val month = names.flatMapIndexed { i, l -> l.map { it to i + 1 } }.toMap()
    private val M = month.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private const val NB = "(?<![\\p{L}\\d])"; private const val NA = "(?![\\p{L}\\d])"
    private val dayFirst = Regex("$NB(\\d{1,2})(?:st|nd|rd|th)?[ \\u00a0]*(?:من|of|[-/])?[ \\u00a0]*(?:شهر[ \\u00a0]+)?($M)\\.?(?:[ \\u00a0]*[/(][ \\u00a0]*(?:$M)\\)?)?(?:[ \\u00a0]*[,،\\-/]?[ \\u00a0]*(?:سنة|عام|لسنة|لعام)?[ \\u00a0]*(\\d{4}))?$NA", RegexOption.IGNORE_CASE)
    private val monthFirst = Regex("$NB($M)\\.?[ \\u00a0]+(\\d{1,2})(?:st|nd|rd|th)?(?:[ \\u00a0]*[,،]?[ \\u00a0]*(\\d{4}))?$NA", RegexOption.IGNORE_CASE)
    private val yearFirst = Regex("(?<![\\d./\\-])(\\d{4})([/.\\-])(\\d{1,2})\\2(\\d{1,2})(?![\\d/\\-]|\\.\\d)"); private val numbers = Regex("(?<![\\d./\\-])(\\d{1,2})([/.\\-])(\\d{1,2})\\2(\\d{4}|\\d{2})(?![\\d/\\-]|\\.\\d)")
    /** Without a year two numbers and a stroke may be anything: only after a word that speaks of a day. */
    private val bare = Regex("(?<=(?:يوم|بتاريخ|تاريخ|الموافق|موعد|موعدك|السبت|الأحد|الاحد|الاثنين|الإثنين|الثلاثاء|الأربعاء|الاربعاء|الخميس|الجمعة|date|on)[ :\\u00a0]{1,3})(\\d{1,2})/(\\d{1,2})(?![\\d/])", RegexOption.IGNORE_CASE)
    private val week = listOf("الاثنين|الإثنين|monday|mon", "الثلاثاء|tuesday|tue", "الأربعاء|الاربعاء|wednesday|wed", "الخميس|thursday|thu", "الجمعة|friday|fri", "السبت|saturday|sat", "الأحد|الاحد|sunday|sun").map { Regex("(?<![\\p{L}])(?:$it)(?![\\p{L}])", RegexOption.IGNORE_CASE) }
    private const val HALF = "صباحًا|صباحا|صباحاً|مساءً|مساءا|مساء|ظهرًا|ظهرا|ظهراً|عصرًا|عصرا|ليلًا|ليلا|ص|م|a\\.?m\\.?|p\\.?m\\.?"
    private val clock = Regex("(?<![\\d./:])(\\d{1,2}):(\\d{2})(?::\\d{2})?(?![\\d:])[ \\u00a0]*(?:($HALF)(?![\\p{L}]))?|(?:الساعة|الساعه|at)[ \\u00a0]*(\\d{1,2})(?![\\d:./])[ \\u00a0]*(?:($HALF)(?![\\p{L}]))?|(?<![\\d./:])(\\d{1,2})[ \\u00a0]*(a\\.?m\\.?|p\\.?m\\.?|صباحًا|صباحا|مساءً|مساء|ص|م)(?![\\p{L}])", RegexOption.IGNORE_CASE)

    private fun make(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d) }.getOrNull()
    /** The nearest such day that is still to come; the name of a weekday beside it chooses among the next years. */
    private fun next(m: Int, d: Int, today: LocalDate, wd: Int?): LocalDate? { val l = (0..8).mapNotNull { make(today.year + it, m, d) }.filter { !it.isBefore(today) }; return (if (wd != null) l.take(3).firstOrNull { it.dayOfWeek.value == wd } else null) ?: l.firstOrNull() }
    fun all(raw: String, today: LocalDate = LocalDate.now()): List<Found> { val s = Kind.west(raw); val o = ArrayList<Found>(); val wd = week.indexOfFirst { it.containsMatchIn(s) }.takeIf { it >= 0 && week.count { w -> w.containsMatchIn(s) } == 1 }?.plus(1)
        fun add(r: IntRange, y: Int?, m: Int, d: Int) { if (o.any { it.at.first <= r.last && r.first <= it.at.last }) return; val day = if (y == null) next(m, d, today, wd) else make(if (y < 100) 2000 + y else y, m, d); o += Found(r, day, if (day == null) null else hour(s, r), y == null) }
        for (m in yearFirst.findAll(s)) { val (y, _, a, b) = m.destructured; add(m.range, y.toInt(), a.toInt(), b.toInt()) }
        // the day comes first here; where that can't be, the month does
        for (m in numbers.findAll(s)) { val (a, sep, b, y) = m.destructured; if (sep == "." && y.length == 2) continue; if (sep == "-" && y.length == 2 && a.length == 2 && b.length == 2 && a.toInt() > 31) continue; if (b.toInt() > 12 && a.toInt() <= 12) add(m.range, y.toInt(), a.toInt(), b.toInt()) else add(m.range, y.toInt(), b.toInt(), a.toInt()) }
        for (m in dayFirst.findAll(s)) { val n = m.groupValues[2].lowercase(); if (n in loose && !(n == "may" && m.groupValues[2][0] == 'M') && m.groupValues[3].isEmpty()) continue; add(m.range, m.groupValues[3].toIntOrNull(), month[n] ?: month[m.groupValues[2]] ?: continue, m.groupValues[1].toInt()) }
        for (m in monthFirst.findAll(s)) { val n = m.groupValues[1].lowercase(); if (n in loose && m.groupValues[3].isEmpty() && !(n == "may" && m.groupValues[1][0] == 'M') || n.any { Order.rtl(it) } && m.groupValues[3].isEmpty()) continue; add(m.range, m.groupValues[3].toIntOrNull(), month[n] ?: continue, m.groupValues[2].toInt()) }
        for (m in bare.findAll(s)) { val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); if (b > 12 && a <= 12) add(m.range, null, a, b) else add(m.range, null, b, a) }
        return o.sortedBy { it.at.first } }
    /** The hour nearest to the day, after it or before it. Without a word for morning or evening, one to six are taken for the afternoon: he sees it before anything is kept. */
    private fun hour(s: String, r: IntRange): LocalTime? { val m = clock.findAll(s).filter { it.range.first > r.last && it.range.first - r.last <= 40 || it.range.last < r.first && r.first - it.range.last <= 40 }.minByOrNull { if (it.range.first > r.last) it.range.first - r.last else r.first - it.range.last + 5 } ?: return null; val g = m.groupValues
        val h0 = (g[1] + g[4] + g[6]).toIntOrNull() ?: return null; val min = g[2].toIntOrNull() ?: 0; val z = (g[3] + g[5] + g[7]).lowercase().replace(".", ""); if (h0 > 24 || min > 59) return null; val h = if (h0 == 24) 0 else h0
        val x = when { h > 12 -> h; z.isEmpty() -> if (h in 1..6) h + 12 else h; z.startsWith("ص") || z == "am" -> if (h == 12) 0 else h; z.startsWith("ظ") -> if (h in 1..4) h + 12 else h; z.startsWith("ل") -> if (h == 12) 0 else if (h >= 6) h + 12 else h; else -> if (h == 12) 12 else h + 12 }
        return runCatching { LocalTime.of(x, min) }.getOrNull() }
    private val days = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
    fun say(d: LocalDate) = "${days[d.dayOfWeek.value - 1]} ${d.dayOfMonth} ${names[d.monthValue - 1][0]} ${d.year}"
    fun say(t: LocalTime): String { val h = if (t.hour % 12 == 0) 12 else t.hour % 12; return "$h:%02d ".format(java.util.Locale.ROOT, t.minute) + if (t.hour < 12) "صباحًا" else "مساءً" }
}
