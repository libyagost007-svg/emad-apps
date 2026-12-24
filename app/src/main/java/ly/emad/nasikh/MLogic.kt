package ly.emad.nasikh

import java.util.Calendar

/** منطق مِرسال الصافي: خانات القوالب، الأيام، البحث في الجهات. بلا أندرويد، باش يتختبر على طول. */
object MLogic {
    /** خانة في القالب: كلمة بين قوسين مربعين، مثل [التاريخ]. */
    private val rx = Regex("\\[([^\\[\\]\\n]{1,30})]")

    enum class Kind { DATE, DAYNAME, TIME, DAYS, SIGN, TEXT }

    fun fields(vararg texts: String): List<String> =
        texts.flatMap { t -> rx.findAll(t).map { it.groupValues[1].trim() }.toList() }.filter { it.isNotEmpty() }.distinct()

    fun fill(t: String, v: Map<String, String>): String = rx.replace(t) { m -> v[m.groupValues[1].trim()]?.takeIf { it.isNotBlank() } ?: m.value }

    /** خانات ما زالت فاضية بعد التعبئة. */
    fun missing(t: String, v: Map<String, String>): List<String> = fields(t).filter { v[it].isNullOrBlank() }

    fun kind(n: String): Kind {
        val s = n.trim()
        return when {
            s.contains("اسم اليوم") -> Kind.DAYNAME
            s.contains("عدد") && (s.contains("أيام") || s.contains("ايام") || s.contains("الأيام") || s.contains("الايام")) -> Kind.DAYS
            s.contains("توقيع") -> Kind.SIGN
            s.contains("تاريخ") || s.contains("يوم") -> Kind.DATE
            s == "من" || s == "إلى" || s == "الى" || s == "لين" || s.contains("ساعة") || s.contains("وقت") -> Kind.TIME
            else -> Kind.TEXT
        }
    }

    // ---------- التاريخ والوقت ----------
    private val dayNames = arrayOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
    fun cal(y: Int, m: Int, d: Int): Calendar = Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }
    fun date(c: Calendar) = String.format(java.util.Locale.US, "%02d/%02d/%04d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
    fun dayName(c: Calendar) = dayNames[c.get(Calendar.DAY_OF_WEEK) - 1]
    fun parseDate(s: String): Calendar? {
        val p = s.trim().split('/', '-', '.').mapNotNull { it.trim().toIntOrNull() }
        if (p.size != 3) return null
        val (d, m, y) = p
        if (m !in 1..12 || d !in 1..31 || y !in 1900..2200) return null
        val c = cal(y, m, d); return if (c.get(Calendar.DAY_OF_MONTH) == d) c else null
    }
    /** 13:30 → «1:30 م». */
    fun time(h: Int, m: Int): String { val hh = if (h % 12 == 0) 12 else h % 12; return String.format(java.util.Locale.US, "%d:%02d", hh, m) + " " + (if (h < 12) "ص" else "م") }

    /** أيام الشغل بين تاريخين (من الأحد للخميس، بلا جمعة وسبت)، والحدين محسوبين. */
    fun workDays(a: Calendar, b: Calendar): Int {
        if (b.before(a)) return 0
        val c = a.clone() as Calendar; var n = 0
        while (!c.after(b)) { val w = c.get(Calendar.DAY_OF_WEEK); if (w != Calendar.FRIDAY && w != Calendar.SATURDAY) n++; c.add(Calendar.DAY_OF_MONTH, 1) }
        return n
    }
    fun daysWord(n: Int) = when { n == 1 -> "يوم واحد"; n == 2 -> "يومين"; n in 3..10 -> "$n أيام"; else -> "$n يوم" }

    /** عدد الأيام من خانتي «من يوم» و«إلى يوم»، ولا من أول تاريخين في القالب. */
    fun autoDays(names: List<String>, v: Map<String, String>): String? {
        val dates = names.filter { kind(it) == Kind.DATE }
        val from = dates.firstOrNull { it.contains("من") } ?: dates.getOrNull(0) ?: return null
        val to = dates.firstOrNull { it.contains("إلى") || it.contains("الى") || it.contains("لين") } ?: dates.getOrNull(1) ?: return null
        if (from == to) return null
        val a = parseDate(v[from] ?: "") ?: return null; val b = parseDate(v[to] ?: "") ?: return null
        if (b.before(a)) return null
        return daysWord(workDays(a, b))
    }

    /** اسم اليوم من أول تاريخ معبّي. */
    fun autoDayName(names: List<String>, v: Map<String, String>): String? =
        names.filter { kind(it) == Kind.DATE }.firstNotNullOfOrNull { parseDate(v[it] ?: "") }?.let { dayName(it) }

    // ---------- الإيميلات والجهات ----------
    private val mailRx = Regex("^[^@\\s,;<>\"]+@[^@\\s,;<>\"]+\\.[^@\\s,;<>\".]{2,}$")
    fun isMail(s: String) = mailRx.matches(s.trim())

    /** يوحّد الحروف للبحث: أ إ آ ٱ = ا، ة = ه، ى = ي، بلا تشكيل ولا تطويل. */
    fun norm(s: String): String {
        val b = StringBuilder()
        for (ch in s.lowercase()) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> b.append('ا')
                'ة' -> b.append('ه')
                'ى' -> b.append('ي')
                'ؤ' -> b.append('و')
                'ئ' -> b.append('ي')
                '\u0640' -> {}
                in '\u064B'..'\u0652' -> {}
                else -> b.append(ch)
            }
        }
        return b.toString()
    }

    data class Person(val name: String, val email: String, val count: Int = 0, val fromPhone: Boolean = false)

    /** يطابق لو أي كلمة في الاسم، ولا الاسم كامل، ولا الإيميل (أو جزء منه) يبدا بالحروف المكتوبة. يبدا من حرفين. */
    fun matches(p: Person, q: String): Boolean {
        val qn = norm(q).trim(); if (qn.length < 2) return false
        val n = norm(p.name)
        if (n.startsWith(qn)) return true
        if (n.split(' ', '-', '_', '.', '/').any { it.startsWith(qn) }) return true
        // «ال» في أول الكلمة: «شؤ» تلقى «الشؤون»
        if (n.split(' ').any { it.startsWith("ال") && it.removePrefix("ال").startsWith(qn) }) return true
        val e = p.email.lowercase()
        if (e.startsWith(qn)) return true
        return e.substringBefore('@').split('.', '_', '-').any { it.startsWith(qn) }
    }

    /** الجهات من كل المصادر، إيميل واحد مرة وحدة، والأكثر إرسال فوق. */
    fun merge(vararg lists: List<Person>): List<Person> {
        val m = LinkedHashMap<String, Person>()
        for (l in lists) for (p in l) {
            val k = p.email.trim().lowercase(); if (!isMail(k)) continue
            val o = m[k]
            m[k] = if (o == null) p.copy(email = k) else o.copy(name = if (o.name.isBlank() || o.name == o.email) p.name else o.name, count = o.count + p.count, fromPhone = o.fromPhone || p.fromPhone)
        }
        return m.values.sortedWith(compareByDescending<Person> { it.count }.thenBy { norm(it.name.ifBlank { it.email }) })
    }

    fun search(all: List<Person>, q: String, limit: Int = 40): List<Person> = all.filter { matches(it, q) }.take(limit)

    /** «شؤون الموظفين» → «ش»؛ للإيميل بلا اسم أول حرف. */
    fun initial(p: Person): String = (p.name.trim().split(' ').firstOrNull { it.isNotBlank() && it != "ال" }?.removePrefix("ال")?.firstOrNull() ?: p.email.firstOrNull() ?: '؟').toString()

    /** الإيميلات من نص فيه فواصل ولا مسافات. */
    fun splitMails(s: String): List<String> = s.split(',', ';', '،', ' ', '\n').map { it.trim().trim('<', '>') }.filter { it.isNotEmpty() }

    // ---------- قراءة شاشات أوتلوك ----------
    /** سطر في قايمة الرسايل كيف ما قريناه من أوتلوك. */
    data class Row(val sender: String, val subject: String, val preview: String, val time: String, val unread: Boolean, val attach: Boolean = false) {
        val key get() = norm(sender) + "|" + norm(subject) + "|" + time
    }

    private val timeRx = Regex("^(\\d{1,2}[:٫.]\\d{2}\\s?([صمAaPp]\\.?[Mm]?\\.?)?|([صم])\\s?\\d{1,2}:\\d{2}|\\d{1,2}/\\d{1,2}(/\\d{2,4})?|\\d{1,2}\\s?\\S{3,9}|أمس|البارحة|Yesterday|Today|اليوم|السبت|الأحد|الاثنين|الإثنين|الثلاثاء|الأربعاء|الخميس|الجمعة|Mon|Tue|Wed|Thu|Fri|Sat|Sun)$")
    private val unreadWords = listOf("غير مقروء", "غير مقروءة", "unread", "لم تتم قراءته", "لم تتم قراءتها")
    private val attachWords = listOf("مرفق", "attachment", "has attachment", "يحتوي على مرفقات")
    // أوتلوك 5.2649 يحط حالة السطر أجزاء في نصه («رسالة غير مقروءة»، «يحتوي على مرفق»): علامات، مش موضوع
    private val unreadRx = Regex("^(رسالة )?غير مقروء(ة)?$|^unread( message)?$|^لم تتم قراءت(ه|ها)$", RegexOption.IGNORE_CASE)
    private val attachRx = Regex("^(يحتوي|تحتوي) على مرفق(ات)?$|^مرفق(ات)?$|^(has )?attachments?$", RegexOption.IGNORE_CASE)
    /** عدد رسايل المحادثة اللي يحطّه أوتلوك («4 من الرسائل في المحادثة»): مش موضوع ولا معاينة. */
    private val countRx = Regex("(^|[\\s،,])([0-9٠-٩]+)\\s*(من\\s+)?(الرسائل|رسائل|رسالة)\\s+في\\s+(هذه\\s+)?المحادثة|(^|[\\s,])[0-9]+\\s+messages?\\s+in\\s+(this\\s+|the\\s+)?conversation", RegexOption.IGNORE_CASE)
    /** نشيلوا عدد رسايل المحادثة من النص. */
    fun noCount(s: String): String = countRx.replace(s, " ").replace(Regex("\\s+"), " ").trim(' ', '،', ',', '-', '·')
    private val stateRx = Regex("^(تم وضع علامة|عليها علامة|مُعلَّمة|معلّمة|معلمة|مثبتة|مثبّتة|flagged|pinned|أهمية عالية|high importance)$", RegexOption.IGNORE_CASE)
    /** «هناك تفاعل like في هذه المحادثة» قبل المقتطف: حالة، مش نص. */
    private val reactRx = Regex("^(هناك تفاعل(ات)?\\s+.{0,20}?\\s*في هذه المحادثة|there('s| is| are) (a )?reactions? .{0,20}?in this conversation)[\\s.،,:]*", RegexOption.IGNORE_CASE)
    fun stripReact(s: String) = s.replace(reactRx, "").trim()
    private val noise = setOf("flagged", "مُعلَّمة", "معلمة", "مثبتة", "pinned", "تعليم", "علامة")

    fun isTime(s: String) = timeRx.matches(s.trim())

    /** يفكّ نصوص السطر الواحد (بالترتيب اللي في الشاشة) لمرسل وموضوع ومعاينة ووقت.
     *  أوتلوك ساعات يعطي السطر كله في وصف واحد مفصول بفواصل، وساعات كل جزء وحده. */
    /** الفواصل اللي ممكن أوتلوك يفصل بيها أجزاء السطر لما يجيبه نص واحد، بالترتيب. */
    val SEPS = listOf("\n", "، ", ", ", "،", " · ", " | ", ". ", " - ")
    fun splitBy(s: String, sep: String) = s.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
    /** نص سطر واحد مدموج: أول فاصل يقسمه لثلاث أجزاء ولا أكثر (السطر الجديد يكفيه جزئين). */
    fun splitMerged(s: String): List<String> {
        splitBy(s, "\n").let { if (it.size >= 2) return it }
        for (sep in SEPS.drop(1)) splitBy(s, sep).let { if (it.size >= 3) return it }
        return listOf(s.trim())
    }
    /** الفاصل اللي يقسم أغلب الأسطر الظاهرة لثلاث أجزاء ولا أكثر: الفاصلة اللي في نص الرسالة نفسها ما تجيش في كل سطر. */
    fun bestSep(merged: List<String>): String? {
        if (merged.isEmpty()) return null
        val score = SEPS.map { sep -> sep to merged.count { splitBy(it, sep).size >= (if (sep == "\n") 2 else 3) } }
        val top = score.maxByOrNull { it.second } ?: return null
        return top.first.takeIf { top.second * 2 >= merged.size }
    }
    private val timeTail = Regex("(\\d{1,2}[:٫]\\d{2}\\s?([صمAaPp]\\.?[Mm]?\\.?)?|([صم])\\s?\\d{1,2}:\\d{2}|\\d{1,2}/\\d{1,2}(/\\d{2,4})?|أمس|البارحة|Yesterday)\\s*$")
    private val labels = listOf("من:", "المرسل:", "From:", "الموضوع:", "Subject:")

    /** يفكّ نصوص السطر الواحد (بالترتيب اللي في الشاشة) لمرسل وموضوع ومعاينة ووقت.
     *  أوتلوك ساعات يعطي السطر كله في نص واحد مفصول بفواصل، وساعات كل جزء وحده. */
    fun parseRow(raw: List<String>, sep: String? = null): Row? {
        var parts = raw.map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size == 1) parts = if (sep != null) splitBy(parts[0], sep).let { if (it.size >= 2) it else splitMerged(parts[0]) } else splitMerged(parts[0])
        if (parts.isEmpty()) return null
        parts = parts.map { p -> noCount(labels.fold(p) { a, l -> if (a.startsWith(l, true)) a.substring(l.length).trim() else a }) }.filter { it.isNotEmpty() }
        val low = parts.map { it.lowercase() }
        val unread = low.any { l -> unreadRx.matches(l) || unreadWords.any { l == it || l.startsWith("$it ") } }
        val attach = low.any { l -> attachRx.matches(l) || attachWords.any { l == it } }
        var rest = parts.filterIndexed { i, _ -> val l = low[i]; !unreadRx.matches(l) && !attachRx.matches(l) && !stateRx.matches(l) && unreadWords.none { l == it } && attachWords.none { l == it } && l !in noise && !(l.all { c -> c.isDigit() } && l.length <= 3) }
            .map { stripReact(it) }.filter { it.isNotEmpty() }
        var time = rest.firstOrNull { isTime(it) } ?: ""
        if (time.isEmpty() && rest.isNotEmpty()) {
            // الوقت لاصق في آخر جزء («… 10:42 ص»)
            val i = rest.indices.reversed().firstOrNull { timeTail.containsMatchIn(rest[it]) }
            if (i != null) { val m = timeTail.find(rest[i])!!; time = m.value.trim(); rest = rest.toMutableList().also { l -> l[i] = rest[i].substring(0, m.range.first).trim() }.filter { it.isNotEmpty() } }
        }
        val text = rest.filter { it != time }.map { t -> unreadWords.fold(t) { a, w -> if (a.lowercase().startsWith("$w ")) a.substring(w.length + 1) else a } }.filter { it.isNotEmpty() }
        if (text.isEmpty()) return null
        if (text.size == 1 && text[0].length > 40) {
            // ما لقيناش فاصل: أول كلمات مرسل والباقي معاينة، باش النص كامل يبان
            val w = text[0].split(' '); val k = minOf(3, w.size - 1)
            return Row(w.take(k).joinToString(" "), "", w.drop(k).joinToString(" "), time, unread, attach)
        }
        val sender = text[0]; val subject = text.getOrElse(1) { "" }
        val preview = text.drop(2).joinToString(if (sep != null && sep.trim() in listOf("،", ",")) sep else " ")
        return Row(sender, subject, preview, time, unread, attach)
    }

    /** اقتراح مستلم من قايمة أوتلوك: اسم وإيميل (الإيميل لازم يكون موجود). */
    fun parseSuggestion(raw: List<String>): Person? {
        val parts = raw.flatMap { it.split("\n", ", ", "، ") }.map { it.trim().trim('<', '>', '(', ')') }.filter { it.isNotEmpty() }
        val mail = parts.firstOrNull { isMail(it) } ?: parts.flatMap { it.split(' ') }.firstOrNull { isMail(it.trim('<', '>', '(', ')')) }?.trim('<', '>', '(', ')') ?: return null
        val name = parts.firstOrNull { !isMail(it) && it.length > 1 && it.any { c -> c.isLetter() } && !it.contains(mail) } ?: mail
        return Person(name, mail.lowercase())
    }

    /** أسماء المجلدات اللي نعرفوها، بالعربي والإنجليزي، باش نلقوها في قايمة أوتلوك. */
    val folderNames = listOf("الوارد", "البريد الوارد", "Inbox", "المرسل", "العناصر المرسلة", "Sent", "Sent Items", "المسودات", "Drafts", "المؤرشف", "الأرشيف", "Archive",
        "العناصر المحذوفة", "Deleted Items", "Deleted", "بريد غير هام", "البريد غير الهام", "Junk", "Junk Email", "صندوق الصادر", "Outbox", "المجدولة", "Scheduled")

    /** سطر في قايمة المجلدات: اسم وعدد (لو فيه). */
    fun parseFolder(raw: List<String>): Pair<String, Int>? {
        val parts = raw.map { it.trim() }.filter { it.isNotEmpty() }
        val name = parts.firstOrNull { p -> p.any { it.isLetter() } && !isMail(p) && p.length <= 40 } ?: return null
        val n = parts.firstNotNullOfOrNull { p -> p.filter { it.isDigit() }.takeIf { d -> d.isNotEmpty() && d.length == p.trim().length }?.toIntOrNull() } ?: 0
        return name to n
    }

    /** نص الرسالة: نشيلوا الأزرار والأسطر اللي عندنا من القايمة، ونقعدوا الباقي بالترتيب. */
    /** رأس الرسالة المفتوحة: إيميل المرسل، «إلى»، «نسخة». نشيلوهم من النص ونحطوهم في بطاقة فوق. */
    data class Head(val from: String = "", val to: String = "", val cc: String = "")
    private val headMailRx = Regex("[^\\s<>(),;:]+@[^\\s<>(),;:]+\\.[A-Za-z]{2,}")
    private val reactLineRx = Regex("^\\d+\\s*(من )?تفاعل(ات)?(\\s+\\S+){0,3}$|^\\d+\\s+reactions?\\b.*$|^هناك تفاعل.*في هذه المحادثة\\.?$", RegexOption.IGNORE_CASE)
    /**
     * أول النص في الرسالة المفتوحة ممكن يكون رأس: «من/إلى/نسخة»، أو (أوتلوك 5.2649) المستلم «اسم، إيميل» واسمه وحده،
     * و«1 من تفاعل إعجاب» ورقم وحده. نطلعوهم للبطاقة ونشيلوا التفاعلات، لين أول سطر من نص الرسالة.
     */
    fun splitHead(lines: List<String>, sender: String): Pair<Head, List<String>> {
        var h = Head(); val body = ArrayList<String>(); val names = HashSet<String>()
        fun after(l: String, ws: List<String>) = ws.firstOrNull { l.startsWith(it, true) }?.let { l.substring(it.length).trim().trimStart(':').trim() }
        fun addTo(n: String) { if (n.isNotBlank()) { names.add(norm(n)); h = h.copy(to = if (h.to.isBlank()) n else if (norm(h.to).contains(norm(n))) h.to else h.to + "، " + n) } }
        var inHead = true
        lines.forEachIndexed { i, l0 ->
            val l = l0.trim()
            if (inHead && i < 10) {
                after(l, listOf("إلى:", "إلى ", "To:", "To "))?.let { h = h.copy(to = it); names.addAll(it.split(',', '،').map { x -> norm(x.trim()) }); return@forEachIndexed }
                after(l, listOf("نسخة:", "نسخة ", "Cc:", "Cc "))?.let { h = h.copy(cc = it); return@forEachIndexed }
                after(l, listOf("من:", "From:"))?.let { h = h.copy(from = headMailRx.find(it)?.value ?: it); return@forEachIndexed }
                headMailRx.find(l)?.let { m ->
                    val name = l.replace(m.value, "").trim(' ', ',', '،', '<', '>', '(', ')', ';')
                    if (h.from.isEmpty() && (sender.isNotBlank() && norm(l).contains(norm(sender)) || name.isEmpty() && l.trim('<', '>') == m.value && h.to.isEmpty())) h = h.copy(from = m.value)
                    else addTo(name.ifEmpty { m.value })
                    return@forEachIndexed
                }
                if (norm(l) in names || (sender.isNotBlank() && norm(l) == norm(sender))) return@forEachIndexed
                if (reactLineRx.matches(l) || (l.length <= 3 && l.all { it.isDigit() })) return@forEachIndexed
                inHead = false
            }
            if (reactLineRx.matches(l)) return@forEachIndexed
            body.add(l0)
        }
        return h to body
    }

    fun bodyLines(all: List<String>, drop: Collection<String>): List<String> {
        val d = drop.map { norm(it.trim()) }.filter { it.isNotEmpty() }.toSet()
        val out = ArrayList<String>()
        for (s in all) { val t = s.trim(); if (t.isEmpty() || norm(t) in d || noCount(t).isEmpty()) continue; if (out.lastOrNull() == t) continue; out.add(t) }
        return out
    }
}
