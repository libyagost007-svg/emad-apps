package ly.emad.matn.edit

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.emad.matn.AppScope
import ly.emad.matn.Closing
import ly.emad.matn.EditRoute
import ly.emad.matn.Messages
import ly.emad.matn.Prefs
import ly.emad.matn.R
import ly.emad.matn.data.AutoSaver
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.editor.EditorSource
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentChange
import ly.emad.matn.model.Finder
import ly.emad.matn.model.Fmt
import ly.emad.matn.model.SaveState
import java.io.File
import javax.inject.Inject

sealed interface EditState {
    data object Loading : EditState
    data object Missing : EditState
    /** [code] نوع العطل من غير أي نص، ليظهر في صورة الشاشة. */
    class Broken(val code: String) : EditState
    class Ready(val engine: EditorEngine) : EditState
}

/** البحث داخل المستند: [at] رقم النتيجة الحالية من صفر، أو -1. */
data class FindState(val query: String, val count: Int = 0, val at: Int = -1, val more: Boolean = false, val searched: Boolean = false,
    /** مطابقة الحروف كما كُتبت، وكلمة كاملة، وصف الاستبدال مفتوح، وآخر عدد استُبدل. */
    val exact: Boolean = false, val whole: Boolean = false, val replacing: Boolean = false, val replaced: Int = 0)

@HiltViewModel class EditorViewModel @Inject constructor(saved: SavedStateHandle, val repo: DocumentRepository, private val closing: Closing, private val messages: Messages, val prefs: Prefs, @AppScope private val app: CoroutineScope) : ViewModel() {
    private val route = saved.toRoute<EditRoute>(); val id = route.id
    private val _state = MutableStateFlow<EditState>(EditState.Loading); val state: StateFlow<EditState> = _state
    val document: StateFlow<Document?> = repo.watch(id).catch { emit(null) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _counts = MutableStateFlow(EditorEngine.Counts(0, 0)); val counts: StateFlow<EditorEngine.Counts> = _counts
    private var engine: EditorEngine? = null; private var written = 0L; private var create = false; private var counting: Job? = null

    private val saver = AutoSaver<DocumentChange>(app, SystemClock::elapsedRealtime, { engine?.changes(id, written, create) }, { try { repo.save(it) } catch (x: Exception) { repo.note(x); throw x } }, { written = it.revision; create = false; engine?.saved(it) }, DocumentRepository::reason)
    val saving: StateFlow<SaveState> = saver.state

    init { open() }
    /** قاعدة مشغولة لحظة تُعاد قراءتها قبل أن يُقال إن المستند لا يُفتح. */
    private suspend fun <T> patiently(f: suspend () -> T): T { repeat(2) { n -> try { return f() } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); delay(250L * (n + 1)) } }; return f() }
    fun open() { _state.value = EditState.Loading; viewModelScope.launch {
        closing.wait(id)
        try {
            val c = patiently { repo.load(id) }
            if (c == null && !route.isNew) { _state.value = EditState.Missing; return@launch }
            val source = withContext(Dispatchers.Default) { EditorSource(c?.blocks ?: emptyList(), repo::newBlockId) }
            // حالة Compose داخل المحرك لا تُنشأ إلا في خيط الشاشة: غير ذلك يفشل فتح المستند أحيانًا
            val e = EditorEngine(source, repo::newBlockId, prefs.arabic); e.openKeyboard = c == null; create = c == null; written = if (c == null) 0 else e.revision
            e.trailFrom(c?.trail ?: 1); c?.document?.cursor?.let { e.select(it) }
            e.onEdit = ::edited; e.onFind = ::openFind; e.onLimit = { messages.show(R.string.limit_reached) }
            engine = e; _counts.value = e.counts(); closing.opened(id, ::flush); _state.value = EditState.Ready(e)
            // التراجع يعود إلى ما قبل إغلاق المستند. يُقرأ بعد ظهور المستند، فلا يؤخر فتحه
            if (c != null && c.trail > 1) try { val l = repo.steps(id, c.trail); if (engine === e) e.remember(l) } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x) }
        } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); _state.value = EditState.Broken(DocumentRepository.code(x)) }
    } }
    private fun edited() {
        saver.changed()
        if (_find.value != null) search(_find.value!!.query, 300, keep = true)
        if (counting?.isActive != true) counting = viewModelScope.launch { delay(250); engine?.let { _counts.value = it.counts() } }
    }

    private val _find = MutableStateFlow<FindState?>(null); val find: StateFlow<FindState?> = _find
    private var finding: Job? = null; private var from = 0
    fun openFind() { val e = engine ?: return; if (_find.value != null) return; from = e.selectionStart; val picked = if (e.hasSelection && e.selectionEnd - e.selectionStart <= 60) e.text.substring(e.selectionStart, e.selectionEnd).takeIf { '\n' !in it } else null; _find.value = FindState(picked ?: "", exact = how.exact, whole = how.whole); if (picked != null) search(picked, 0) }
    private var how = FindState("")
    /** يغيّر طريقة البحث، وتبقى كما اختيرت ما دام المستند مفتوحًا. */
    fun findHow(exact: Boolean? = null, whole: Boolean? = null, replacing: Boolean? = null) { val s = _find.value ?: return; val n = s.copy(exact = exact ?: s.exact, whole = whole ?: s.whole, replacing = replacing ?: s.replacing, replaced = 0); how = n; _find.value = n; from = engine?.found?.let { f -> f.at.getOrNull(engine!!.foundAt) } ?: from; search(n.query, 0) }
    /** البحث على نسخة من النص خارج خيط الشاشة. إن تغيّر النص أثناءه أُعيد. */
    fun search(q: String, wait: Long = 150, keep: Boolean = false) {
        val s = _find.value ?: return; _find.value = s.copy(query = q, replaced = if (q == s.query) s.replaced else 0); finding?.cancel()
        finding = viewModelScope.launch {
            delay(wait); val e = engine ?: return@launch
            while (true) {
                val rev = e.revision; val t = e.text.toString(); val f = withContext(Dispatchers.Default) { Finder.find(t, q, s.exact, s.whole, across = !s.replacing) }; if (e.revision != rev) continue
                val start = if (keep) e.selectionStart else from; val at = if (f.size == 0) -1 else f.at.indexOfFirst { it >= start }.let { if (it < 0) 0 else it }
                if (keep) e.markFound(f, at) else e.showFound(f, at); _find.value = _find.value?.copy(query = q, count = f.size, at = at, more = f.more, searched = q.isNotBlank()); break
            }
        }
    }
    fun step(by: Int) { val e = engine ?: return; val f = e.found ?: return; if (f.size == 0) return; val at = ((e.foundAt + by) % f.size + f.size) % f.size; from = f.at[at]; e.showFound(f, at); _find.value = _find.value?.copy(at = at) }
    /** يستبدل النتيجة الحالية وينتقل إلى التي بعدها. ما وُضع الآن لا يُبحث فيه. */
    fun replaceOne(with: String) { val e = engine ?: return; val f = e.found ?: return; val at = e.foundAt; val s = _find.value ?: return; if (at !in 0 until f.size) return; val was = e.text.length; val n = e.replace(f, with, s.query + "\n" + with, at)
        if (n < 0) { messages.show(R.string.limit_reached); return }
        if (n == 0) { step(1); return }; from = f.end[at] + e.text.length - was; _find.value = _find.value?.copy(replaced = s.replaced + n); search(s.query, 0) }
    /** يستبدل كل النتائج في المستند، ولو زادت عما يُعرض. خطوة تراجع واحدة. */
    fun replaceAll(with: String) { val s = _find.value ?: return; if (s.query.isBlank()) return; finding?.cancel(); finding = viewModelScope.launch {
        val e = engine ?: return@launch
        while (true) { val rev = e.revision; val t = e.text.toString(); val f = withContext(Dispatchers.Default) { Finder.find(t, s.query, s.exact, s.whole, across = false, max = Int.MAX_VALUE) }; if (e.revision != rev) continue
            val n = e.replace(f, with, s.query + "\n" + with); if (n < 0) messages.show(R.string.limit_reached) else { _find.value = _find.value?.copy(replaced = n); messages.show(if (n == 0) R.string.replaced_none else R.string.replaced_all) }; from = e.selectionStart; search(s.query, 0, keep = true); break } } }

    // ــ نسخ التنسيق ــ
    /** التنسيق المنسوخ، ما دام المستخدم يطبّقه. */
    private val _brush = MutableStateFlow<Fmt?>(null); val brush: StateFlow<Fmt?> = _brush
    fun copyFormat() { val e = engine ?: return; _brush.value = e.formatHere() }
    fun applyFormat() { val f = _brush.value ?: return; if (engine?.paint(f) == false) messages.show(R.string.brush_no_word) }
    fun endBrush() { _brush.value = null }

    // ــ سجل التغييرات ــ
    /** يعيد المستند كما كان بعد هذا الصف. الرجوع نفسه خطوة في السجل ويمكن التراجع عنها. */
    fun restoreTo(seq: Long, done: () -> Unit) { val e = engine ?: return; viewModelScope.launch {
        try { if (!flush()) { messages.show(R.string.save_failed); return@launch }; val rev = e.revision; val r = repo.back(id, seq)
            if (r == null || e.revision != rev) { messages.show(R.string.trail_cannot); return@launch }
            done(); messages.show(if (e.restore(r, seq)) R.string.trail_restored else R.string.trail_same)
        } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); messages.show(R.string.action_failed) } } }

    /** النتيجة الحالية تبقى محددة بعد إغلاق البحث، فتُنسّق أو يُكتب فوقها مباشرة. */
    fun closeFind() { finding?.cancel(); _find.value = null; val e = engine ?: return; val f = e.found; val at = e.foundAt; e.showFound(null); if (f != null && at in 0 until f.size) e.select(f.at[at], f.end[at]) }
    /** كم مستندًا يستعمل هذا الخط، بعد حفظ ما كُتب الآن. */
    suspend fun countWithFont(f: ly.emad.matn.model.Face): Int { flush(); return try { repo.countWithFont(f) } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); 1 } }
    fun retry() = saver.retry()
    suspend fun flush(): Boolean = saver.flush()
    /** أول لحظة من الخروج: يُحفظ ما كُتب قبل أن تختفي الشاشة، فقد يتأخر اختفاؤها على جهاز مشغول. */
    fun leaving() { if (saver.pending) app.launch { flush() } }
    /** التطبيق لم يعد ظاهرًا. */
    fun hidden() { app.launch { saver.sleep(); keepCursor(); repo.settle() } }
    fun visible() = saver.wake()
    private suspend fun keepCursor() { val e = engine ?: return; if (!saver.pending && !create) try { repo.saveCursor(id, e.caret.coerceAtLeast(0)) } catch (x: CancellationException) { throw x } catch (_: Exception) { } }

    private fun act(done: Int? = null, f: suspend () -> Unit) { app.launch { try { ensure(); f(); if (done != null) messages.show(done) } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); messages.show(R.string.action_failed) } } }
    /** تسمية مستند جديد أو تمييزه بنجمة قبل كتابة أي حرف: يُحفظ أولًا. */
    private suspend fun ensure() { if (create) saver.changed(); flush() }
    fun rename(name: String) = act(R.string.renamed) { repo.rename(id, name) }
    fun favorite(on: Boolean) = act { repo.favorite(id, on) }
    fun duplicate(title: String) = act(R.string.duplicated) { repo.duplicate(id, title) }
    /** الشاشة تُغلق وحدها حين ترى أن المستند صار في المحذوفات. */
    fun trash() = act { repo.trash(id); messages.show(R.string.moved_trash, R.string.undo) { app.launch { try { repo.restore(id) } catch (_: Exception) { messages.show(R.string.action_failed) } } } }
    /** من النص المفتوح نفسه، فتعمل المشاركة ولو تعذّر الحفظ. */
    fun share(fallback: String, send: (File) -> Unit) { val e = engine ?: return; viewModelScope.launch {
        val f = try { repo.exportText(document.value?.title ?: e.changes(id, Long.MAX_VALUE, false).title, e.plainText(), fallback) } catch (x: CancellationException) { throw x } catch (_: Exception) { null }
        if (f == null) messages.show(R.string.share_failed) else send(f)
    } }
    fun say(m: Int) = messages.show(m)

    /** يغادر بعد نجاح الحفظ فقط. */
    fun leave(ok: () -> Unit, failed: () -> Unit) { viewModelScope.launch { if (flush()) ok() else failed() } }
    override fun onCleared() {
        val e = engine ?: return
        e.onEdit = null
        closing.closed(id, app.launch {
            saver.sleep(); keepCursor()
            // مستند جديد خرج منه المستخدم فارغًا وبلا اسم لا يبقى في القائمة
            val d = try { repo.get(id) } catch (x: Exception) { repo.note(x); null }
            if (d != null && d.autoTitle && !d.favorite && d.trashedAt == null && route.isNew && e.isBlank) try { repo.erase(listOf(id)) } catch (x: Exception) { repo.note(x) }
        })
    }
}
