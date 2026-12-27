package ly.emad.matn.photo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.emad.matn.AppScope
import ly.emad.matn.FontFiles
import ly.emad.matn.Format
import ly.emad.matn.Incoming
import ly.emad.matn.Messages
import ly.emad.matn.PaperRoute
import ly.emad.matn.Prefs
import ly.emad.matn.R
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.model.Document
import ly.emad.matn.model.Face
import ly.emad.matn.model.Titles
import ly.emad.matn.model.TrailKind
import ly.emad.matn.paper.Change
import ly.emad.matn.paper.ChangeResult
import ly.emad.matn.paper.CleanDoc
import ly.emad.matn.paper.Exporter
import ly.emad.matn.paper.Flaw
import ly.emad.matn.paper.Guard
import ly.emad.matn.paper.LinePatch
import ly.emad.matn.paper.LockedPdf
import ly.emad.matn.paper.NotAPicture
import ly.emad.matn.paper.PageState
import ly.emad.matn.paper.PaperEngine
import ly.emad.matn.paper.PaperState
import ly.emad.matn.paper.PaperStore
import ly.emad.matn.paper.Refusal
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.hypot
import kotlin.math.max

enum class Step { LOADING, IMPORTING, CORNERS, READING, WAY, EDIT, REVIEW }
enum class ExportKind { PDF, IMAGE }
/** كلمة تحتاج مراجعة: الصفحة والسطر والكلمة. */
data class Doubt(val page: Int, val line: Int, val word: Int)

@HiltViewModel class PaperViewModel @Inject constructor(saved: SavedStateHandle, val repo: DocumentRepository, private val store: PaperStore, private val messages: Messages, private val incoming: Incoming, @AppScope private val app: CoroutineScope, @ApplicationContext private val context: Context) : ViewModel() {
    val id = saved.toRoute<PaperRoute>().id
    val document: StateFlow<Document?> = repo.watch(id).catch { emit(null) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val work = Dispatchers.Default.limitedParallelism(1)

    var step by mutableStateOf(Step.LOADING); private set
    /** لا توجد ورقة: تُغلق الشاشة. */ var gone by mutableStateOf(false); private set
    var state by mutableStateOf(PaperState()); private set
    var page by mutableStateOf<PageState?>(null); private set
    var source by mutableStateOf<Bitmap?>(null); private set
    var flat by mutableStateOf<Bitmap?>(null); private set
    val images = mutableStateMapOf<Int, Bitmap>()
    var at by mutableIntStateOf(0); private set
    var of by mutableIntStateOf(0); private set
    var busy by mutableStateOf(false); private set
    var refused by mutableStateOf<Refusal?>(null)
    /** رمز سبب الرفض: أرقام المحرّك بلا أي كلمة من الورقة. */ var reason = ""; private set
    var tables by mutableStateOf(false)
    var unsaved by mutableStateOf(false); private set
    var picked by mutableStateOf<Pair<Int, Int>?>(null)
    var original by mutableStateOf(false)
    var accepted by mutableStateOf(false)
    private class Snap(val page: PageState, val images: Map<Int, Bitmap>, val picked: Pair<Int, Int>?)
    private val undo = ArrayDeque<Snap>(); private val redo = ArrayDeque<Snap>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    private var engine: PaperEngine? = null; private var rev = 0; private val stop = AtomicBoolean(false); private var job: Job? = null

    init { open = java.lang.ref.WeakReference(this); run { begin() } }
    /** عمل واحد في كل مرة. ما يتعطل يُقال في سطر ولا يُغلق الشاشة. */
    private fun run(f: suspend () -> Unit) { val before = job; job = viewModelScope.launch { before?.join(); busy = true; try { f() } catch (e: CancellationException) { throw e } catch (e: OutOfMemoryError) { messages.show(R.string.paper_big) } catch (e: Exception) { repo.note(e); messages.show(R.string.action_failed) } finally { busy = false } } }

    private suspend fun begin() {
        val uris = incoming.peek(id); val first = withContext(Dispatchers.IO) { store.state(id).order.isEmpty() }
        if (uris != null && first) { repo.ready(); if (take(uris).isEmpty()) { withContext(NonCancellable + Dispatchers.IO) { store.erase(id) }; incoming.done(id); gone = true; return }; repo.putPaper(id, emptyList(), Prefs.localized(context).getString(R.string.paper_untitled)); incoming.done(id) }
        state = withContext(Dispatchers.IO) { store.state(id) }; val n = state.at.takeIf { it in state.order } ?: state.order.firstOrNull(); if (n == null) gone = true else show(n)
    }
    private suspend fun take(uris: List<Uri>): List<Int> {
        step = Step.IMPORTING; val made = ArrayList<Int>(); of = uris.size; at = 0
        for ((k, u) in uris.withIndex()) { at = k + 1; of = uris.size
            try { made += withContext(work) { store.add(id, u) { a, b -> at = a; of = b } }; if (withContext(Dispatchers.IO) { store.state(id).pages } >= PaperStore.MAX_PAGES && k < uris.lastIndex) { messages.show(R.string.paper_limit); break } }
            catch (e: LockedPdf) { messages.show(R.string.paper_locked) } catch (e: NotAPicture) { messages.show(R.string.paper_not_picture) } catch (e: IOException) { repo.note(e); messages.show(R.string.paper_full); break } }
        withContext(Dispatchers.IO) { store.shots.deleteRecursively() }; return made
    }
    fun add(uris: List<Uri>) { if (uris.isEmpty()) return; if (state.pages >= PaperStore.MAX_PAGES) { messages.show(R.string.paper_limit); return }; run { val back = step; val made = take(uris); state = withContext(Dispatchers.IO) { store.state(id) }; if (made.isEmpty()) step = back else { log(TrailKind.PAGE_ADD, listOf(Format.number(state.order.indexOf(made.first()) + 1), "${made.size}")); show(made.first()) } } }
    /** صورة جديدة مكان هذه الصفحة. القديمة تُحذف بعد وصول الجديدة لا قبلها. */
    fun retake(uris: List<Uri>) { val old = page?.n ?: return; if (uris.isEmpty()) return; run { val back = step; val made = take(uris.take(1)); if (made.isEmpty()) { step = back; return@run }; log(TrailKind.PAGE_NEW, listOf(number(old))); close(); withContext(Dispatchers.IO) { val s = store.state(id); store.save(id, s.copy(order = s.order.filter { it !in made }.flatMap { if (it == old) made else listOf(it) }.let { o -> o + made.filter { it !in o } }, pages = s.pages - 1)); store.removeFiles(id, old) }; state = withContext(Dispatchers.IO) { store.state(id) }; show(made.first()) } }

    fun go(n: Int) { if (n != page?.n && n in state.order) run { show(n) } }
    private suspend fun close() { withContext(work) { engine?.close(); engine = null }; undo.clear(); redo.clear(); marks(); images.clear(); picked = null; original = false; refused = null; accepted = false }
    private suspend fun show(n: Int) {
        step = Step.LOADING; close(); flat = null; source = null; var p = withContext(Dispatchers.IO) { store.load(id, n).also { store.tidy(id, it) }.let { q -> q.lines?.let { l -> q.copy(guard = Guard.of(l)?.name ?: q.guard) } ?: q } }; state = state.copy(at = n); quietly { store.save(id, state) }
        if (!p.placed) { val b = withContext(work) { store.source(id, n) }; if (!p.found) { val (q, sure) = withContext(work) { PaperEngine.corners(b) }; p = p.copy(quad = if (sure > .3f) q else PageState.FULL, found = sure > .3f, srcW = b.width, srcH = b.height) }; page = p; source = b; step = Step.CORNERS; return }
        page = p; if (p.lines == null) return read()
        val (f, m) = withContext(work) { val f = store.flat(id, n) ?: throw NotAPicture("missing"); f to p.patches.mapNotNull { (l, q) -> store.patch(id, n, l, q)?.let { l to it } }.toMap() }
        // صورة تغيير ضائعة تُرسم من جديد من وصفها
        rev = p.patches.values.maxOfOrNull { it.rev } ?: 0; flat = f; images.putAll(m); for (l in p.patches.keys - m.keys) redraw(l)
        step = if (state.editing && p.guard == null) Step.EDIT else Step.WAY
    }
    /** حفظ لا يوقف العمل إذا امتلأ الهاتف: يبقى كل شيء على الشاشة ويظهر «لم يُحفظ». */
    private suspend fun quietly(f: () -> Unit): Boolean = withContext(NonCancellable + Dispatchers.IO) { try { f(); true } catch (e: IOException) { false } }.also { unsaved = !it }

    fun corners(q: List<Float>) { page = page?.copy(quad = q) }
    fun turn() { page = page?.let { it.copy(turn = (it.turn + 1) % 4) } }
    fun whole() = corners(PageState.FULL)
    fun placed() = run { page?.let { if (it.lines != null) log(TrailKind.PAGE_READ, listOf(number(it.n))); page = it.copy(placed = true, found = true, lines = null, structure = null, guard = null, changes = emptyMap(), patches = emptyMap(), fixes = emptyMap(), reviewed = emptySet()); val fresh = page!!.copy(placed = false); quietly { store.save(id, fresh) } }; read() }
    /** العودة إلى الحدود تبدأ الصفحة من جديد، فتُسأل عنها أولًا إذا كان فيها تغييرات. */
    fun again() = run { val p = page ?: return@run; close(); flat = null; val b = withContext(work) { store.source(id, p.n) }; page = p.copy(placed = false, found = true); source = b; step = Step.CORNERS }

    private suspend fun read() { val p = page ?: return; step = Step.READING; at = 0; of = 0; stop.set(false); val r = withContext(work) { prepare(p, true) }
        if (r == null) { if (p.placed && withContext(Dispatchers.IO) { !store.load(id, p.n).placed }) { source = withContext(work) { store.source(id, p.n) }; page = p.copy(placed = false); step = Step.CORNERS } else gone = true; return }
        source = null; page = r; flat = withContext(work) { store.flat(id, r.n) }; quietly { store.save(id, r) }; note(); if (r.lines!!.isEmpty()) messages.show(R.string.paper_no_words); step = Step.WAY }
    /** فرد الورقة وقراءتها ومعرفة شكلها. null إذا أوقفها المستخدم. */
    private fun prepare(p: PageState, here: Boolean): PageState? {
        val src = if (here) source ?: store.source(id, p.n) else store.source(id, p.n); val f = store.putFlat(id, p.n, PaperEngine.flatten(src, p.quad, p.turn)); val e = PaperEngine(context, fonts, f); var keep = false
        try { val lines = e.read({ stop.get() }) { a, b -> if (here) { at = a; of = b } } ?: return null; val s = e.structure { stop.get() } ?: return null
            // ارتفاع السطر في الصورة الأصلية يقول هل التُقطت من بعيد
            val q = p.quad
            fun side(a: Int, b: Int) = hypot((q[a * 2] - q[b * 2]) * src.width, (q[a * 2 + 1] - q[b * 2 + 1]) * src.height)
            val tall = max(max(side(0, 1), side(2, 3)), max(side(1, 2), side(3, 0))); val h = lines.map { it.height }.sorted().let { if (it.isEmpty()) 99f else it[it.size / 2] } * tall / max(f.width, f.height)
            val words = lines.sumOf { it.words.size }; val out = p.copy(srcW = src.width, srcH = src.height, lines = lines, structure = s); val weak = words >= 8 && out.doubts().size > words * .3f; val dark = Flaw.DARK in PaperEngine.flaws(f)
            keep = here; return out.copy(guard = Guard.of(lines)?.name, flaws = buildList { if (dark) add(Flaw.DARK); if (h < 22f) add(Flaw.FAR); if (weak && !dark && h >= 22f) add(Flaw.BLURRED) }) }
        finally { if (keep) { engine?.close(); engine = e } else e.close() }
    }
    fun halt() { stop.set(true) }
    private val fonts = FontFiles.forPaper(context)
    private fun engine(): PaperEngine = engine ?: PaperEngine(context, fonts, flat!!).also { it.load(page!!.lines!!); engine = it }
    /** نص الورقة كلها للبحث والقائمة. */
    private fun note() { val s = state; val now = page; app.launch { try { val t = withContext(Dispatchers.IO) { s.order.flatMap { n -> CleanDoc.plain(if (n == now?.n) now else store.load(id, n)) } }; if (repo.ids().contains(id)) repo.putPaper(id, t) } catch (e: CancellationException) { throw e } catch (e: Exception) { repo.note(e) } } }

    fun edit() { if (page?.guard != null) return; state = state.copy(editing = true); step = Step.EDIT; viewModelScope.launch { quietly { store.save(id, state) } } }
    fun ways() { picked = null; original = false; state = state.copy(editing = false); step = Step.WAY; viewModelScope.launch { quietly { store.save(id, state) } } }

    /** يغيّر كلمة، أو يعيدها إلى أصلها إذا كان [c] فارغًا. */
    fun change(line: Int, word: Int, c: Change?) { if (busy) return; run {
        val p = page ?: return@run; if (p.guard != null && c != null) { reason = p.guard!!; refused = Refusal.LOCKED; return@run }; val before = Snap(p, images.toMap(), picked); val same = c != null && c.text == p.lines!![line].words[word].text && !c.tuned; val m = p.changes[line].orEmpty().let { if (c == null || same) it - word else it + (word to c) }
        if (m == p.changes[line].orEmpty()) return@run
        // يُسجَّل التغيير قبل أن يُحفظ: إن تعذّر تسجيله لم يحدث
        val was = p.changes[line]?.get(word); val kind = if (c == null || same) TrailKind.WORD_BACK else if (c.text.isEmpty()) TrailKind.WORD_OFF else if (c.tuned && c.text == p.textOf(line, word)) TrailKind.TUNE else TrailKind.WORD; val words = listOf(number(p.n), p.lines!![line].words[word].text, was?.text ?: p.lines!![line].words[word].text, m[word]?.text ?: p.lines!![line].words[word].text)
        if (m.isEmpty()) { log(kind, words); images.remove(line); page = p.copy(changes = p.changes - line, patches = p.patches - line) }
        else when (val r = withContext(work) { engine().change(line, m) }) {
            is ChangeResult.Refused -> { reason = r.detail; refused = r.why; return@run }
            is ChangeResult.Done -> { log(kind, words); val q = r.patch.copy(rev = ++rev); quietly { store.putPatch(id, p.n, line, q, r.image) }; images[line] = r.image; page = p.copy(changes = p.changes + (line to m), patches = p.patches + (line to q)); if (c != null && c.text.isNotEmpty() && p.changes[line]?.get(word) == null && q.done.any { it.word == word && it.fit > .5f }) messages.show(R.string.near_font) }
        }
        undo.addLast(before); if (undo.size > 60) undo.removeFirst(); redo.clear(); marks(); keep() } }
    private suspend fun redraw(l: Int) { val p = page ?: return; when (val r = withContext(work) { engine().change(l, p.changes[l]!!) }) { is ChangeResult.Done -> { val q = r.patch.copy(rev = ++rev); quietly { store.putPatch(id, p.n, l, q, r.image); }; images[l] = r.image; page = p.copy(patches = p.patches + (l to q)); keep() }; is ChangeResult.Refused -> { for ((w, x) in p.changes[l]!!) log(TrailKind.WORD_BACK, listOf(number(p.n), p.lines!![l].words[w].text, x.text, p.lines!![l].words[w].text)); page = p.copy(changes = p.changes - l, patches = p.patches - l); keep() } } }
    private suspend fun keep() { val p = page ?: return; quietly { for ((l, q) in p.patches) if (!store.hasPatch(id, p.n, l, q)) images[l]?.let { store.putPatch(id, p.n, l, q, it) }; store.save(id, p) }; note() }
    private fun marks() { canUndo = undo.isNotEmpty(); canRedo = redo.isNotEmpty() }
    fun undo() = step(undo, redo, TrailKind.UNDO); fun redo() = step(redo, undo, TrailKind.REDO)
    private fun number(n: Int) = Format.number(state.order.indexOf(n) + 1)
    /** يكتب التغيير في سجل الورقة. ورقة من قبل السجل يُكتب في أوله كم تغييرًا كان فيها. */
    private suspend fun log(k: TrailKind, words: List<String>) { val earlier = if (repo.hasTrail(id)) 0 else withContext(Dispatchers.IO) { state.order.sumOf { n -> page?.takeIf { it.n == n }?.changed ?: store.load(id, n).changed } }; repo.record(id, k, words, earlier) }
    /** أول كلمة اختلفت بين حالتين للصفحة، لسطر التراجع في السجل. */
    private fun between(a: PageState, b: PageState): List<String> { for (l in (a.changes.keys + b.changes.keys).sorted()) { val x = a.changes[l].orEmpty(); val y = b.changes[l].orEmpty(); for (w in (x.keys + y.keys).sorted()) if (x[w] != y[w]) return listOf(number(a.n), a.lines!![l].words[w].text, a.textOf(l, w), b.textOf(l, w)) }; return listOf(number(a.n)) }
    private fun step(from: ArrayDeque<Snap>, to: ArrayDeque<Snap>, k: TrailKind) { if (busy) return; run { val s = from.lastOrNull() ?: return@run; log(k, between(page!!, s.page)); from.removeLast(); to.addLast(Snap(page!!, images.toMap(), picked)); page = s.page; images.clear(); images.putAll(s.images); picked = null; marks(); keep() } }

    fun deletePage() = run { val n = page?.n ?: return@run; if (state.order.size < 2) return@run; val i = state.order.indexOf(n); log(TrailKind.PAGE_DROP, listOf(number(n))); close(); withContext(Dispatchers.IO) { store.removePage(id, n) }; state = withContext(Dispatchers.IO) { store.state(id) }; note(); show(state.order[minOf(i, state.order.lastIndex)]) }
    fun rename(name: String) { app.launch { try { repo.rename(id, name); messages.show(R.string.renamed) } catch (e: CancellationException) { throw e } catch (e: Exception) { repo.note(e); messages.show(R.string.action_failed) } } }

    // المستند النظيف
    var doubts by mutableStateOf<List<Doubt>>(emptyList()); private set
    var now by mutableIntStateOf(0); private set
    var strip by mutableStateOf<Bitmap?>(null); private set
    var ready by mutableStateOf<Map<Int, PageState>>(emptyMap()); private set
    fun clean() = run { val p = page ?: return@run; if (CleanDoc.hasTable(p.structure)) { tables = true; return@run }
        step = Step.READING; stop.set(false); val all = LinkedHashMap<Int, PageState>()
        for ((k, n) in state.order.withIndex()) { at = k + 1; of = state.order.size; val q = if (n == p.n) p else withContext(work) { val s = store.load(id, n); if (s.lines != null) s else { val src = store.source(id, n); val (c, sure) = if (s.placed) s.quad to 0f else PaperEngine.corners(src); prepare(s.copy(placed = true, found = true, quad = if (sure > .3f) c else s.quad), false)?.also { try { store.save(id, it) } catch (_: IOException) { } } } }; if (q == null) { step = Step.WAY; return@run }; all[n] = q }
        if (all.values.any { CleanDoc.hasTable(it.structure) }) { tables = true; step = Step.WAY; return@run }
        ready = all; doubts = all.flatMap { (n, q) -> q.doubts().map { Doubt(n, it.first, it.second) } }; now = 0; look(); step = Step.REVIEW }
    private suspend fun look() { val d = doubts.getOrNull(now); strip = if (d == null) null else withContext(Dispatchers.IO) { val l = ready[d.page]!!.lines!![d.line]; val q = l.q; val h = l.height * .35f; try { store.crop(id, d.page, (minOf(q[0], q[6]) - h).toInt(), (minOf(q[1], q[3]) - h).toInt(), (maxOf(q[2], q[4]) + h).toInt(), (maxOf(q[5], q[7]) + h).toInt()) } catch (_: Exception) { null } } }
    fun move(by: Int) = run { now = (now + by).coerceIn(0, doubts.size); look() }
    /** الكلمة صحيحة كما هي، أو كما كتبها المستخدم. */
    fun settle(text: String?) = run { val d = doubts.getOrNull(now) ?: return@run; val k = "${d.line}:${d.word}"; val q = ready[d.page]!!.let { it.copy(reviewed = it.reviewed + k, fixes = if (text == null) it.fixes else it.fixes + (k to text.trim())) }; ready = ready + (d.page to q); if (page?.n == d.page) page = page!!.copy(reviewed = q.reviewed, fixes = q.fixes); quietly { store.save(id, if (page?.n == d.page) page!! else q) }; now++; look() }
    fun leaveReview() { strip = null; step = Step.WAY }
    fun create(open: (Long) -> Unit) = run { val pages = state.order.mapNotNull { ready[it] }; val blocks = withContext(Dispatchers.Default) { var last = 0L; pages.flatMap { p -> CleanDoc.blocks(p, repo::newBlockId, last).also { b -> last = b.lastOrNull()?.position ?: last } } }
        if (blocks.isEmpty()) { messages.show(R.string.paper_no_words); return@run }; val title = document.value?.takeIf { !it.autoTitle }?.title; open(repo.create(blocks, title, document.value?.title.orEmpty())); step = Step.WAY }

    /** يجهّز الملف. كل صفحة تمر من [Exporter] الذي يكتب العلامة على ما تغيّر. */
    fun export(kind: ExportKind, to: Uri?, share: (File, String) -> Unit) = run {
        val p = page ?: return@run; val fallback = Prefs.localized(context).getString(R.string.paper_untitled); at = 0; of = if (kind == ExportKind.PDF) state.order.size else 1
        try { val f = withContext(work) {
            val dir = repo.sharedDir(); dir.deleteRecursively(); dir.mkdirs(); val list = if (kind == ExportKind.PDF) state.order.map { if (it == p.n) p else store.load(id, it) } else listOf(p); val edited = list.any { it.marked }
            val out = File(dir, Titles.fileName(document.value?.title.orEmpty(), fallback) + (if (edited) " - نسخة معدلة" else "") + if (kind == ExportKind.PDF) ".pdf" else ".jpg"); val bold = FontFiles.face(context, Face.PLEX, true)
            fun draw(q: PageState): Bitmap { val b = if (q.n == p.n) flat!! else store.flat(id, q.n) ?: if (q.placed) PaperEngine.flatten(store.source(id, q.n), q.quad, q.turn) else store.source(id, q.n); if (!q.marked) return b
                return if (q.n == p.n) Exporter.page(store, id, q, b, engine(), bold) else PaperEngine(context, fonts, b).use { e -> e.load(q.lines!!); Exporter.page(store, id, q, b, e, bold) } }
            if (kind == ExportKind.IMAGE) draw(p).let { b -> Exporter.jpeg(b, out); if (b !== flat) b.recycle() } else Exporter.Pdf(out).use { d -> for ((k, q) in list.withIndex()) { at = k + 1; val b = draw(q); d.add(b); if (b !== flat) b.recycle() }; d.finish() }
            if (to != null) (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("target")).use { o -> out.inputStream().use { it.copyTo(o) } }; out }
            if (to == null) share(f, if (kind == ExportKind.PDF) "application/pdf" else "image/jpeg") else { withContext(Dispatchers.IO) { f.delete() }; messages.show(R.string.paper_exported) }
        } catch (e: IOException) { repo.note(e); if (to != null) withContext(Dispatchers.IO) { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, to) } }; messages.show(R.string.paper_full) } catch (e: SecurityException) { messages.show(R.string.share_failed) } }
    fun fileName(kind: ExportKind) = Titles.fileName(document.value?.title.orEmpty(), Prefs.localized(context).getString(R.string.paper_untitled)) + (if (if (kind == ExportKind.PDF) state.order.any { it == page?.n && page!!.marked || it != page?.n && store.load(id, it).marked } else page?.marked == true) " - نسخة معدلة" else "") + if (kind == ExportKind.PDF) ".pdf" else ".jpg"

    companion object { /** الشاشة المفتوحة، لاختبارات الجهاز وحدها. */ internal var open: java.lang.ref.WeakReference<PaperViewModel>? = null; private set }
    override fun onCleared() { stop.set(true); val e = engine; engine = null; if (e != null) app.launch(work) { e.close() } }
    /** لوصف سطر على الشاشة. */ fun patch(l: Int): LinePatch? = page?.patches?.get(l)
}
