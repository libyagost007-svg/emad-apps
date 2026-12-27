package ly.emad.matn.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room3.Room
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ly.emad.matn.model.*
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class DocumentContent(val document: Document, val blocks: List<Block>, /** آخر رقم في سجل تغييراته، و1 إن لم يبدأ بعد. */ val trail: Long = 1)
/** سجل مستند كما يُعرض، من الأحدث. */
class TrailBook(val lines: List<TrailLine>, val origin: TrailKind, val born: Long, /** أول ما بقي منه. أكبر من 1 إن حُذف الأقدم لطول السجل. */ val first: Long, val last: Long, val letters: Long)
data class Hit(val docId: Long, val snippet: Snippet?)

/** ملفات الأوراق المصوّرة، تُحذف وتُنسخ مع مستنداتها. */
interface PaperFiles { fun erase(ids: List<Long>); fun eraseAll(); fun copy(from: Long, to: Long); fun bytes(): Long
    object None : PaperFiles { override fun erase(ids: List<Long>) = Unit; override fun eraseAll() = Unit; override fun copy(from: Long, to: Long) = Unit; override fun bytes() = 0L } }

/** كل ما تفعله الشاشات بالمستندات يمر من هنا. لا يخرج نص أي مستند إلى سجل ولا إلى ملف إلا بطلب المستخدم. */
@OptIn(ExperimentalCoroutinesApi::class)
class DocumentRepository(private val context: Context, private val name: String = "matn.db", private val files: PaperFiles = PaperFiles.None, makeSeal: () -> Seal = { Seal.Key("matn-test".toByteArray()) }, private val clock: () -> Long = System::currentTimeMillis) {
    /** يُفتح مفتاحه عند أول حفظ، مرة واحدة ما دام التطبيق يعمل. */
    private val seal by lazy(makeSeal)
    private val db = MutableStateFlow(open())
    private val dao get() = db.value.documents()
    private fun open(): MatnDatabase = Room.databaseBuilder<MatnDatabase>(context, name).addMigrations(PAPERS, TRAIL).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()

    val documents: Flow<List<Document>> = db.flatMapLatest { it.documents().all() }.map { l -> l.map { it.toModel() } }
    val usage: Flow<Usage> = db.flatMapLatest { it.documents().usage() }
    fun watch(id: Long): Flow<Document?> = db.flatMapLatest { it.documents().watch(id) }.map { it?.toModel() }

    // أرقام المستندات من الوقت حتى لا يتكرر رقم مستند جديد أُغلق التطبيق قبل حفظه، وأرقام الفقرات متتابعة
    private val lastDoc = AtomicLong(); private val lastBlock = AtomicLong(-1); private val seed = Mutex()
    fun newDocumentId(): Long = lastDoc.updateAndGet { maxOf(it + 1, clock()) }
    fun newBlockId(): Long = lastBlock.incrementAndGet().also { check(it > 0) { "load first" } }
    private suspend fun seedBlocks() { if (lastBlock.get() < 0) seed.withLock { if (lastBlock.get() < 0) lastBlock.set(dao.lastBlockId()) } }

    /** null إذا لم يعد المستند موجودًا. */
    suspend fun load(id: Long): DocumentContent? = withContext(Dispatchers.IO) {
        seedBlocks()
        val d = dao.get(id) ?: return@withContext null
        DocumentContent(d.toModel(), dao.blocks(id).map { Block(it.id, it.position, it.text, it.type == "c", Codec.style(it.style), Codec.runs(it.spans, it.text.length + 1)) }, dao.head(id)?.last ?: 1)
    }
    suspend fun get(id: Long): Document? = dao.get(id)?.toModel()
    suspend fun save(c: DocumentChange) = withContext(Dispatchers.IO) { dao.save(c, clock(), seal) }

    // ــ سجل التغييرات ــ
    /** تغيير في ورقة مصوّرة، يُسجَّل قبل أن تُحفظ صورتها. [earlier] كم تغييرًا كان فيها قبل أن يبدأ السجل. */
    suspend fun record(id: Long, kind: TrailKind, words: List<String> = emptyList(), earlier: Int = 0) = withContext(Dispatchers.IO) {
        if (dao.get(id) == null) return@withContext; val now = clock()
        dao.note(id, TrailEntry(1, TrailKind.OLDER, now, now, about = if (earlier > 0) "$earlier" else ""), listOf(TrailEntry((dao.head(id)?.last ?: 1) + 1, kind, now, now, words = words)), seal)
    }
    /** null إن لم يُسجَّل فيه شيء بعد: مستند من قبل السجل لم يُعدَّل منذ التحديث. */
    suspend fun trail(id: Long): TrailBook? = withContext(Dispatchers.IO) { val h = dao.head(id) ?: return@withContext if (dao.trailRows(id) > 0) TrailBook(dao.lines(id), TrailKind.OTHER, 0, 1, 1, 0) else null; TrailBook(dao.lines(id), TrailKind.of(h.origin), h.born, h.first, h.last, h.letters) }
    private fun TrailRow.toModel(): TrailEntry? { val n = Trail.note(note) ?: return null; val s = Trail.span(body); return TrailEntry(seq, TrailKind.of(kind), began, ended, Trail.edits(body) ?: return null, s.first, s.second, n.target, n.about, n.words) }
    /** آخر الخطوات حتى [upTo]، من الأقدم، ليعود التراجع بعد إغلاق المستند. */
    suspend fun steps(id: Long, upTo: Long, rows: Int = 400, letters: Long = 4_000_000): List<TrailEntry> = withContext(Dispatchers.IO) {
        var from = Long.MAX_VALUE; var sum = 0L; for (s in dao.sizes(id, upTo, rows)) { sum += s.size; if (sum > letters) break; from = s.seq }
        if (from == Long.MAX_VALUE) return@withContext emptyList()
        // صف تالف: ما قبله لا يُبنى عليه
        val out = ArrayList<TrailEntry>(); for (r in dao.trail(id, from, rows)) { if (r.seq > upTo) break; val e = r.toModel(); if (e == null) out.clear() else out += e }; out
    }
    suspend fun hasTrail(id: Long): Boolean = dao.head(id) != null
    suspend fun entry(id: Long, seq: Long): TrailEntry? = withContext(Dispatchers.IO) { dao.trailRow(id, seq)?.toModel() }
    /** يفحص ختم كل صف، ثم إن كان النص المحفوظ هو الذي وصل إليه السجل. */
    suspend fun proof(id: Long, text: Boolean = true): Proof = withContext(Dispatchers.IO) {
        val h = dao.head(id) ?: return@withContext if (dao.trailRows(id) > 0) Proof.CHANGED else Proof.WHOLE
        if (h.broken) return@withContext Proof.CHANGED
        var unknown = h.key != seal.id; if (!unknown && h.seal != Seal.head(seal, h)) return@withContext Proof.CHANGED
        var prev = h.base; var next = h.first; var n = 0
        while (true) { val part = dao.trail(id, next, 100); if (part.isEmpty()) break
            for (r in part) { if (r.key == seal.id) { if (r.mac != Seal.row(seal, id, r.seq, r.kind, r.began, r.ended, r.note, r.body, prev)) return@withContext Proof.CHANGED } else unknown = true; prev = r.mac; n++ }; next = part.last().seq + 1 }
        if (next - 1 != h.last || prev != h.mac || n != h.rows) return@withContext Proof.CHANGED
        if (text && !unknown && dao.get(id)?.paper == false && replay(id, h.first).let { it.first == null && !it.second }) return@withContext Proof.CHANGED
        if (unknown) Proof.UNKNOWN else Proof.WHOLE
    }
    /** المستند كما كان بعد الصف [seq]، بالرجوع من نصه المحفوظ صفًا صفًا. null إن لم يطابق النص السجل، أو حُذف ما يلزم. */
    suspend fun back(id: Long, seq: Long): Replay? = replay(id, seq).first
    /** ومعه هل كان السبب صفًا حُذف لطول السجل، لا نصًا مختلفًا. */
    private suspend fun replay(id: Long, seq: Long): Pair<Replay?, Boolean> = withContext(Dispatchers.IO) {
        val c = load(id) ?: return@withContext null to true; val b = StringBuilder(); val runs = Runs.Builder(); val styles = ArrayList<ParaStyle>()
        c.blocks.forEachIndexed { i, x -> val line = x.text.replace('\n', ' '); val end = i < c.blocks.lastIndex && !c.blocks[i + 1].joined; b.append(line); if (end) b.append('\n'); val n = line.length + if (end) 1 else 0; val r = x.runs.slice(0, minOf(n, x.runs.length)); runs.add(r).add(n - r.length, Fmt.PLAIN); if (!x.joined || i == 0) styles += x.style }
        if (styles.isEmpty()) styles += ParaStyle.PLAIN
        val r = Replay(b, runs.build(), styles); val h = dao.head(id) ?: return@withContext null to true; if (seq < h.first || seq > h.last) return@withContext null to true
        val sizes = dao.sizes(id, h.last, Int.MAX_VALUE); var i = 0
        while (i < sizes.size && sizes[i].seq > seq) {
            val e = dao.trailRow(id, sizes[i++].seq)?.toModel() ?: return@withContext null to false
            val ok = when { e.step -> e.edits.asReversed().all { r.apply(it, false) }
                e.kind == TrailKind.UNDO || e.kind == TrailKind.REDO -> { if (e.target < h.first) return@withContext null to true; val t = dao.trailRow(id, e.target)?.toModel() ?: return@withContext null to false; if (e.kind == TrailKind.UNDO) t.edits.all { r.apply(it, true) } else t.edits.asReversed().all { r.apply(it, false) } }
                else -> true }
            if (!ok) return@withContext null to false
        }
        r to false
    }
    suspend fun saveCursor(id: Long, at: Int) = dao.cursor(id, at)

    /** اسم فارغ يعيد العنوان إلى أول سطر في المستند. */
    suspend fun rename(id: Long, typed: String) {
        val t = Titles.typed(typed)
        val shown = t.ifEmpty { dao.blocks(id).firstOrNull { it.text.isNotBlank() }?.let { Titles.from(it.text) } ?: "" }
        dao.rename(id, shown, Arabic.key(shown), t.isEmpty())
    }
    suspend fun favorite(id: Long, on: Boolean) = dao.favorite(id, on)
    suspend fun trash(id: Long) = dao.trash(id, clock())
    suspend fun restore(id: Long) = dao.trash(id, null)
    suspend fun erase(ids: List<Long>) { dao.erase(ids); files.erase(ids); scrub() }
    suspend fun purge(before: Long): Int { val old = dao.expired(before); if (old.isNotEmpty()) erase(old); return old.size }
    suspend fun eraseAll() { dao.eraseAll(); files.eraseAll(); scrub(); sharedDir().deleteRecursively() }

    suspend fun duplicate(id: Long, title: String): Long? = withContext(Dispatchers.IO) {
        val c = load(id) ?: return@withContext null; val now = clock(); val new = newDocumentId(); val t = Titles.typed(title)
        val row = dao.get(id)!!.copy(id = new, title = t, titleKey = Arabic.key(t), autoTitle = false, createdAt = now, updatedAt = now, favorite = false, trashedAt = null)
        if (row.paper) files.copy(id, new)   // الصور أولًا: نسخة بلا صورها لا تظهر في القائمة
        val whole = proof(id, text = false) != Proof.CHANGED; dao.copy(row, c.blocks.map { it.copy(id = newBlockId()) }, id, c.document.title.take(Trail.SHOWN), whole, now, seal); new
    }

    /** كل كلمات البحث يجب أن توجد في المستند، في نصه أو عنوانه وبأي ترتيب. */
    suspend fun search(query: String): List<Hit> = withContext(Dispatchers.IO) {
        val words = Arabic.words(query); if (words.isEmpty()) return@withContext emptyList()
        var docs: Set<Long>? = null; val where = HashMap<Long, Long>()
        for (w in words.sortedByDescending { it.length }) {
            val like = "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            // الفهرس يحتاج ثلاثة حروف، والأقصر يُبحث عنه بالمرور على النص الموحّد
            val hits = if (w.codePointCount(0, w.length) >= 3) dao.match("norm : \"" + w.replace("\"", "\"\"") + "\"") else dao.like(like)
            val found = HashSet(dao.titles(like)); for (h in hits) { found += h.docId; if (h.docId !in where) where[h.docId] = h.id }
            docs = docs?.intersect(found) ?: found
            if (docs.isEmpty()) return@withContext emptyList()
        }
        val ids = docs!!.toList(); val texts = HashMap<Long, String>()
        ids.mapNotNull { where[it] }.take(400).chunked(200).forEach { p -> dao.blocksById(p).forEach { texts[it.docId] = it.text } }
        ids.map { id -> Hit(id, texts[id]?.let { Snippet.of(it, words) }) }
    }

    /** يحفظ نص الورقة المصوّرة للبحث والقائمة. الصور عند [files]. */
    suspend fun putPaper(id: Long, lines: List<String>, title: String? = null) = withContext(Dispatchers.IO) {
        seedBlocks(); val old = dao.blockIds(id); val text = lines.filter { it.isNotBlank() }; val blocks = text.mapIndexed { i, t -> Block(newBlockId(), (i + 1) * Positions.GAP, t) }
        dao.save(DocumentChange(id, 0, blocks, old, Titles.from(text.firstOrNull() ?: ""), text.getOrNull(1)?.take(200) ?: "", text.sumOf { Counter.words(it) }, text.sumOf { it.length }, 0, true, true), clock(), seal)
        if (title != null) dao.rename(id, title, Arabic.key(title), true)
    }
    /** مستند جديد كامل، مثل المستند النظيف من ورقة. */
    suspend fun create(blocks: List<Block>, title: String?, paper: String? = null): Long = withContext(Dispatchers.IO) {
        seedBlocks(); val id = newDocumentId(); val text = blocks.map { it.text }.filter { it.isNotBlank() }
        dao.save(DocumentChange(id, 1, blocks, emptyList(), Titles.from(text.firstOrNull() ?: ""), text.getOrNull(1)?.take(200) ?: "", text.sumOf { Counter.words(it) }, text.sumOf { it.length }, 0, true), clock(), seal, paper?.let { clock().let { t -> TrailEntry(1, TrailKind.FROM_PAPER, t, t, about = it) } })
        if (!title.isNullOrBlank()) rename(id, title); id
    }
    suspend fun ready() = seedBlocks()
    /** عدد المستندات التي تستعمل هذا الخط. الرمز حروف وأرقام فقط، فلا يحتاج إلى معالجة. */
    suspend fun countWithFont(f: Face): Int = dao.withFont("%\"${f.code}\"%")
    suspend fun ids(): List<Long> = dao.ids()

    fun sharedDir() = File(context.cacheDir, "share")
    /** نسخة نصية من المستند للمشاركة. النسخ السابقة تُمسح أولًا، فلا يتراكم شيء خارج قاعدة البيانات. */
    suspend fun exportText(id: Long, fallbackName: String): File? = withContext(Dispatchers.IO) {
        val c = load(id) ?: return@withContext null
        writeText(c.document.title, fallbackName) { w -> 
            val n = Markers.Counter(); var rtl = true
            c.blocks.forEachIndexed { i, b ->
                if (i > 0 && !b.joined) w.append('\n')
                if (!b.joined) { rtl = when (b.style.direction) { Direction.RTL -> true; Direction.LTR -> false; Direction.AUTO -> Arabic.rtl(b.text) ?: rtl }; w.append(Rich.lead(b.style, n.next(b.style), rtl)) }
                w.append(b.text)
            }
         }
    }
    suspend fun exportText(title: String, text: CharSequence, fallbackName: String): File = withContext(Dispatchers.IO) { writeText(title, fallbackName) { it.append(text) } }
    private fun writeText(title: String, fallback: String, body: (Appendable) -> Unit): File {
        val dir = sharedDir(); dir.deleteRecursively(); dir.mkdirs()
        val f = File(dir, Titles.fileName(title, fallback) + ".txt"); f.bufferedWriter(Charsets.UTF_8).use(body); return f
    }

    /** حجم قاعدة البيانات على الهاتف. */
    fun bytes(): Long = dbFiles().sumOf { it.length() } + files.bytes()
    private fun dbFiles(): List<File> { val f = context.getDatabasePath(name); return listOf(f, File(f.path + "-wal"), File(f.path + "-shm")).filter { it.exists() } }

    /** بعد الحذف النهائي يُعاد بناء الملف حتى لا تبقى بقايا النص داخله. فشل ذلك لا يلغي الحذف نفسه. */
    private suspend fun scrub() = quietly { db.value.useWriterConnection { c -> c.executeSQL("INSERT INTO find(find) VALUES('optimize')"); c.executeSQL("VACUUM") }; settle() }
    /** ينقل ما في السجل المؤقت إلى الملف الأصلي، حتى لا يضيع شيء لو انقطعت البطارية. يُستدعى عند مغادرة التطبيق. */
    suspend fun settle() = quietly { db.value.useWriterConnection { c -> c.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() } } }
    private suspend fun quietly(f: suspend () -> Unit) { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { note(e) } }

    /** قاعدة تالفة: يُحفظ ملفها باسم آخر ولا يُمسح، ويبدأ التطبيق بقاعدة جديدة. */
    suspend fun startFresh(): String = withContext(Dispatchers.IO) {
        quietly { db.value.close() }
        val mark = ".damaged-" + clock(); for (f in dbFiles()) f.renameTo(File(f.path + mark))
        lastBlock.set(-1); db.value = open(); context.getDatabasePath(name).name + mark
    }
    fun retryOpen() { val old = db.value; db.value = open(); runCatching { old.close() } }

    /** آخر الأعطال بنوعها ورقمها فقط، في الذاكرة. لا يدخلها نص ولا عنوان. */
    val faults = java.util.concurrent.ConcurrentLinkedDeque<String>()
    fun note(e: Throwable) { faults.addFirst(code(e)); while (faults.size > 20) faults.pollLast() }

    /** للاختبارات فقط: ملء المساحة عمدًا. */
    @VisibleForTesting suspend fun raw(sql: String) { db.value.useWriterConnection { c -> c.usePrepared(sql) { while (it.step()) Unit } } }
    @VisibleForTesting fun close() = db.value.close()

    companion object {
        /** مثل «SQLiteException 13»: يكفي لمعرفة السبب من صورة الشاشة، ولا يحمل شيئًا من المستند. */
        fun code(e: Throwable): String = e.javaClass.simpleName + (Regex("code:? (\\d+)").find(e.message.orEmpty())?.let { " " + it.groupValues[1] } ?: "") + (e.cause?.takeIf { it !== e }?.let { " / " + it.javaClass.simpleName } ?: "")
        fun reason(e: Throwable): SaveError = generateSequence(e) { it.cause }.any { t -> val m = t.message.orEmpty(); "code: 13" in m || "code 13" in m || "is full" in m || "ENOSPC" in m }.let { if (it) SaveError.NO_SPACE else SaveError.OTHER }
    }
}
