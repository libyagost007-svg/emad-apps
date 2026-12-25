package ly.emad.matn.model

/** تعديل واحد ومعه ما يعكسه. [Text] غيّر الحروف، و[Look] غيّر التنسيق وحده. الأنماط واحد لكل فقرة تبدأ من الفقرة التي فيها [at]. */
sealed interface Edit {
    val at: Int
    class Text(override val at: Int, val old: String, val new: String, val oldRuns: Runs, val newRuns: Runs, val oldStyles: List<ParaStyle>, val newStyles: List<ParaStyle>) : Edit
    class Look(override val at: Int, val oldRuns: Runs?, val newRuns: Runs?, val oldStyles: List<ParaStyle>?, val newStyles: List<ParaStyle>?) : Edit
}

/** خطوات التراجع في الذاكرة ما دام المستند مفتوحًا. الكتابة المتصلة خطوة واحدة. */
class History(private val steps: Int = 200, private val letters: Long = 6_000_000) {
    class Step(internal val edits: ArrayList<Edit>, val from: Int, val to: Int, internal var typing: Boolean, internal var time: Long) {
        val forward: List<Edit> get() = edits; val backward: List<Edit> get() = edits.asReversed()
        /** نهاية آخر تعديل، حيث يقف المؤشر بعد الإعادة. */
        val end: Int get() = edits.last().let { when (it) { is Edit.Text -> it.at + it.new.length; is Edit.Look -> -1 } }
        internal val cost get() = edits.sumOf { e -> when (e) { is Edit.Text -> 64L + e.old.length + e.new.length + 16L * (e.oldRuns.count + e.newRuns.count + e.oldStyles.size + e.newStyles.size); is Edit.Look -> 64L + 16L * ((e.oldRuns?.count ?: 0) + (e.newRuns?.count ?: 0) + (e.oldStyles?.size ?: 0) + (e.newStyles?.size ?: 0)) } }
    }
    private val done = ArrayDeque<Step>(); private val undone = ArrayDeque<Step>(); private var sealed = true; private var depth = 0; private var fresh = false
    val canUndo get() = done.isNotEmpty(); val canRedo get() = undone.isNotEmpty(); val size get() = done.size

    /** ما بعد هذه النقطة خطوة جديدة: انتقل المؤشر، أو تغيّر التنسيق. */
    fun seal() { sealed = true }
    /** كل ما داخلها خطوة واحدة، مثل القص ثم اللصق مكانه. */
    fun <T> group(f: () -> T): T { if (depth++ == 0) { fresh = true; sealed = true }; try { return f() } finally { if (--depth == 0) { fresh = false; sealed = true } } }

    fun record(e: Edit, typing: Boolean, from: Int, to: Int, now: Long) {
        undone.clear(); val last = done.lastOrNull()
        if (depth > 0) { if (fresh || last == null) { done.addLast(Step(arrayListOf(e), from, to, false, now)); fresh = false } else last.edits += e; trim(); return }
        if (typing && !sealed && last != null && last.typing && now - last.time in 0..PAUSE && e is Edit.Text) {
            val m = join(last.edits.last() as Edit.Text, e)
            if (m != null && !(m.new.length > WORDS && e.new.isNotEmpty() && e.new.last() == ' ')) {
                last.time = now
                if (m.old == m.new && m.oldRuns == m.newRuns) done.removeLast() else last.edits[last.edits.lastIndex] = m
                return
            }
        }
        done.addLast(Step(arrayListOf(e), from, to, typing, now)); sealed = false; trim()
    }
    private fun trim() { while (done.size > steps) done.removeFirst(); var sum = done.sumOf { it.cost }; while (sum > letters && done.size > 1) sum -= done.removeFirst().cost }
    fun undo(): Step? { val s = done.removeLastOrNull() ?: return null; undone.addLast(s); sealed = true; return s }
    fun redo(): Step? { val s = undone.removeLastOrNull() ?: return null; done.addLast(s); sealed = true; return s }

    companion object {
        const val PAUSE = 3000L; const val WORDS = 80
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
