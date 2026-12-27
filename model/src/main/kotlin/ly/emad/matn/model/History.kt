package ly.emad.matn.model

/** تعديل واحد ومعه ما يعكسه. [Text] غيّر الحروف، و[Look] غيّر التنسيق وحده. الأنماط واحد لكل فقرة تبدأ من الفقرة التي فيها [at]. */
sealed interface Edit {
    val at: Int
    class Text(override val at: Int, val old: String, val new: String, val oldRuns: Runs, val newRuns: Runs, val oldStyles: List<ParaStyle>, val newStyles: List<ParaStyle>) : Edit
    class Look(override val at: Int, val oldRuns: Runs?, val newRuns: Runs?, val oldStyles: List<ParaStyle>?, val newStyles: List<ParaStyle>?) : Edit
}

/** خطوات التراجع في الذاكرة ما دام المستند مفتوحًا. الكتابة المتصلة خطوة واحدة. */
class History(private val steps: Int = 200, private val letters: Long = 6_000_000) {
    class Step(internal val edits: ArrayList<Edit>, val from: Int, val to: Int, internal var typing: Boolean, internal var time: Long,
        /** رقم صفه في سجل التغييرات، ونوعه إن لم يُعرف من تعديلاته، ومتى بدأ ومتى انتهى. */
        val seq: Long = 0, internal val kind: TrailKind? = null, internal val target: Long = 0, internal val about: String = "", internal val began: Long = 0, internal var ended: Long = 0) {
        val forward: List<Edit> get() = edits; val backward: List<Edit> get() = edits.asReversed()
        /** نهاية آخر تعديل، حيث يقف المؤشر بعد الإعادة. */
        val end: Int get() = edits.last().let { when (it) { is Edit.Text -> it.at + it.new.length; is Edit.Look -> -1 } }
        internal val cost get() = edits.sumOf { e -> when (e) { is Edit.Text -> 64L + e.old.length + e.new.length + 16L * (e.oldRuns.count + e.newRuns.count + e.oldStyles.size + e.newStyles.size); is Edit.Look -> 64L + 16L * ((e.oldRuns?.count ?: 0) + (e.newRuns?.count ?: 0) + (e.oldStyles?.size ?: 0) + (e.newStyles?.size ?: 0)) } }
    }
    private val done = ArrayDeque<Step>(); private val undone = ArrayDeque<Step>(); private var sealed = true; private var depth = 0; private var fresh = false

    // ــ ما لم يُحفظ من سجل التغييرات ــ
    private class Item(val seq: Long, val step: Step?, val kind: TrailKind, val target: Long, val at: Long, var tick: Long)
    private val journal = ArrayList<Item>(); private var tick = 0L; private var saved = 0L; private var seq = 1L; private var groupKind: TrailKind? = null; private var groupTarget = 0L; private var groupAbout = ""
    /** آخر رقم محفوظ في السجل. الرقم 1 لبدايته. */
    fun after(last: Long) { seq = maxOf(seq, last) }
    private fun add(edits: ArrayList<Edit>, from: Int, to: Int, typing: Boolean, now: Long, wall: Long) { val s = Step(edits, from, to, typing, now, ++seq, groupKind, groupTarget, groupAbout, wall, wall); done.addLast(s); journal += Item(s.seq, s, TrailKind.OTHER, 0, wall, ++tick) }
    private fun touch(s: Step, wall: Long) { s.ended = wall; journal.lastOrNull { it.step === s }?.tick = ++tick }
    /** يُكتب في السجل أن هذه الخطوة تراجع عنها المستخدم أو أعادها. */
    fun mark(s: Step, undo: Boolean, wall: Long) { journal += Item(++seq, null, if (undo) TrailKind.UNDO else TrailKind.REDO, s.seq, wall, ++tick) }
    val at get() = tick
    fun entries(): List<TrailEntry> = journal.filter { it.tick > saved }.map { i -> val s = i.step
        if (s == null) TrailEntry(i.seq, i.kind, i.at, i.at, target = i.target) else { val l = ArrayList(s.edits); TrailEntry(i.seq, s.kind ?: kindOf(l), s.began, s.ended, l, s.from, s.to, s.target, s.about) } }
    fun saved(upTo: Long) { saved = maxOf(saved, upTo); val last = journal.lastOrNull(); journal.removeAll { it.tick <= saved && it !== last } }
    /** خطوات محفوظة من فتح سابق للمستند، تحت ما كُتب الآن. */
    fun older(l: List<Step>, back: List<Step>) { val untouched = done.isEmpty() && undone.isEmpty() && journal.isEmpty(); done.addAll(0, l); if (untouched) undone.addAll(back); trim() }
    fun forget() { done.clear(); undone.clear(); sealed = true }
    val canUndo get() = done.isNotEmpty(); val canRedo get() = undone.isNotEmpty(); val size get() = done.size

    /** ما بعد هذه النقطة خطوة جديدة: انتقل المؤشر، أو تغيّر التنسيق. */
    fun seal() { sealed = true }
    /** كل ما داخلها خطوة واحدة، مثل القص ثم اللصق مكانه. */
    fun <T> group(kind: TrailKind? = null, target: Long = 0, about: String = "", f: () -> T): T { if (depth++ == 0) { fresh = true; sealed = true; groupKind = kind; groupTarget = target; groupAbout = about }; try { return f() } finally { if (--depth == 0) { fresh = false; sealed = true; groupKind = null; groupTarget = 0; groupAbout = "" } } }

    fun record(e: Edit, typing: Boolean, from: Int, to: Int, now: Long, wall: Long = now) {
        undone.clear(); val last = done.lastOrNull()
        if (depth > 0) { if (fresh || last == null) { add(arrayListOf(e), from, to, false, now, wall); fresh = false } else { last.edits += e; touch(last, wall) }; trim(); return }
        if (typing && !sealed && last != null && last.typing && now - last.time in 0..PAUSE && e is Edit.Text) {
            val m = join(last.edits.last() as Edit.Text, e)
            if (m != null && !(m.new.length > WORDS && e.new.isNotEmpty() && e.new.last() == ' ')) {
                last.time = now
                // كُتب ثم مُحي قبل أن ينتهي: لا تبقى خطوة، ويبقى صفها في السجل بلا تعديل
                if (m.old == m.new && m.oldRuns == m.newRuns) { done.removeLast(); last.edits.clear(); sealed = true } else last.edits[last.edits.lastIndex] = m
                touch(last, wall)
                return
            }
        }
        add(arrayListOf(e), from, to, typing, now, wall); sealed = false; trim()
    }
    private fun trim() { while (done.size > steps) done.removeFirst(); var sum = done.sumOf { it.cost }; while (sum > letters && done.size > 1) sum -= done.removeFirst().cost }
    fun undo(): Step? { val s = done.removeLastOrNull() ?: return null; undone.addLast(s); sealed = true; return s }
    fun redo(): Step? { val s = undone.removeLastOrNull() ?: return null; done.addLast(s); sealed = true; return s }

    companion object {
        const val PAUSE = 3000L; const val WORDS = 80
        private fun kindOf(l: List<Edit>): TrailKind { val t = l.filterIsInstance<Edit.Text>(); return if (t.isEmpty() && l.isNotEmpty()) TrailKind.FORMAT else if (t.all { it.old.isEmpty() }) TrailKind.WRITE else if (t.all { it.new.isEmpty() }) TrailKind.DELETE else TrailKind.CHANGE }
        /** يعيد خطوات التراجع والإعادة من صفوف السجل المحفوظة، من الأقدم. ما كان قبل أول صف منها لا يُعرف، فلا يُتراجع عنه. */
        fun rebuild(l: List<TrailEntry>): Pair<List<Step>, List<Step>> {
            val done = ArrayDeque<Step>(); val undone = ArrayDeque<Step>()
            for (e in l) when {
                e.step -> { undone.clear(); if (e.edits.isNotEmpty()) done.addLast(Step(ArrayList(e.edits), e.from, e.to, false, 0, e.seq, e.kind, e.target, e.about, e.began, e.ended)) }
                e.kind == TrailKind.UNDO -> if (done.lastOrNull()?.seq == e.target) undone.addLast(done.removeLast()) else { done.clear(); undone.clear() }
                e.kind == TrailKind.REDO -> if (undone.lastOrNull()?.seq == e.target) done.addLast(undone.removeLast()) else { done.clear(); undone.clear() }
            }
            return done to undone
        }
        /** تعديلان متلاصقان داخل فقرة واحدة يصيران تعديلًا واحدًا، أو null. */
        fun join(a: Edit.Text, b: Edit.Text): Edit.Text? {
            if ('\n' in a.old || '\n' in a.new || '\n' in b.old || '\n' in b.new || a.newStyles != b.oldStyles) return null
            val aEnd = a.at + a.new.length; val bEnd = b.at + b.old.length
            if (b.at > aEnd || bEnd < a.at) return null
            val pre = maxOf(0, a.at - b.at); val post = maxOf(0, bEnd - aEnd); val s = maxOf(0, b.at - a.at); val e = minOf(a.new.length, bEnd - a.at).coerceAtLeast(s); val n = b.old.length
            return Edit.Text(minOf(a.at, b.at), b.old.substring(0, pre) + a.old + b.old.substring(n - post), a.new.substring(0, s) + b.new + a.new.substring(e),
                Runs.Builder().add(b.oldRuns.slice(0, pre)).add(a.oldRuns).add(b.oldRuns.slice(n - post, n)).build(), a.newRuns.replace(s, e, b.newRuns), a.oldStyles, b.newStyles)
        }
    }
}

/** قواعد التنسيق حين يتغيّر النص. */
object Rules {
    /**
     * أنماط الفقرات بعد التعديل. [old] أنماط الفقرات التي مسّها التعديل، و[inserted] النص الداخل.
     * [headEmpty] لا شيء قبل التعديل في فقرته الأولى، و[tailEmpty] لا شيء بعده في فقرته الأخيرة. [pasted] أنماط النص الملصوق إن كان منسّقًا.
     */
    fun styles(old: List<ParaStyle>, headEmpty: Boolean, tailEmpty: Boolean, inserted: CharSequence, pasted: List<ParaStyle>? = null): List<ParaStyle> {
        val n = inserted.count { it == '\n' }; val first = old.first(); val last = old.last()
        if (pasted != null && pasted.size == n + 1) {
            if (n == 0) return listOf(if (headEmpty && tailEmpty && !pasted[0].plain) pasted[0] else first)
            return List(n + 1) { k -> if (k == 0 && !headEmpty) first else if (k == n && !tailEmpty) last else if (k == n && inserted.last() == '\n') first.next() else pasted[k] }
        }
        // حُذفت الفقرة الأولى كلها: يبقى نمط الفقرة التي بقي نصها
        if (n == 0) return listOf(if (inserted.isEmpty() && headEmpty && !tailEmpty && old.size > 1) last else first)
        return List(n + 1) { k -> if (k == 0) first else if (k == n && !tailEmpty) (if (old.size > 1) last else first) else first.next() }
    }
    /** تنسيق النص الداخل مكان [old]: الحروف التي لم تتغيّر في أوله وآخره تبقى كما كانت، وما بينها يأخذ [base]، أو تنسيق جاره إن كان [base] فارغًا. */
    fun runs(old: CharSequence, oldRuns: Runs, new: CharSequence, near: Fmt, base: Fmt?, typed: Boolean = true): Runs {
        if (oldRuns.plain && (base ?: near).plain && (old.isEmpty() || base == null)) return Runs.of(new.length)
        if (old.isEmpty()) return Runs.of(new.length, base ?: near)
        // نص ملصوق فوق نص آخر يأخذ تنسيق أوله كله، والكتابة والتصحيح يبقيان ما لم يتغيّر
        if (!typed) return Runs.of(new.length, base ?: oldRuns.at(0))
        val m = minOf(old.length, new.length); var p = 0; while (p < m && old[p] == new[p]) p++; var q = 0; while (q < m - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
        val f = base ?: oldRuns.at(if (p > 0) p - 1 else 0)
        return Runs.Builder().add(oldRuns.slice(0, p)).add(new.length - p - q, f).add(oldRuns.slice(old.length - q, old.length)).build()
    }
}
