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

@HiltViewModel class EditorViewModel @Inject constructor(saved: SavedStateHandle, private val repo: DocumentRepository, private val closing: Closing, private val messages: Messages, private val prefs: Prefs, @AppScope private val app: CoroutineScope) : ViewModel() {
    private val route = saved.toRoute<EditRoute>(); val id = route.id
    private val _state = MutableStateFlow<EditState>(EditState.Loading); val state: StateFlow<EditState> = _state
    val document: StateFlow<Document?> = repo.watch(id).catch { emit(null) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _counts = MutableStateFlow(EditorEngine.Counts(0, 0)); val counts: StateFlow<EditorEngine.Counts> = _counts
    private var engine: EditorEngine? = null; private var written = 0L; private var create = false; private var counting: Job? = null

    private val saver = AutoSaver<DocumentChange>(app, SystemClock::elapsedRealtime, { engine?.changes(id, written, create) }, { try { repo.save(it) } catch (x: Exception) { repo.note(x); throw x } }, { written = it.revision; create = false; engine?.saved(it.revision) }, DocumentRepository::reason)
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
            c?.document?.cursor?.let { e.select(it) }
            e.onEdit = ::edited; e.onLimit = { messages.show(R.string.limit_reached) }
            engine = e; _counts.value = e.counts(); closing.opened(id, ::flush); _state.value = EditState.Ready(e)
        } catch (x: CancellationException) { throw x } catch (x: Exception) { repo.note(x); _state.value = EditState.Broken(DocumentRepository.code(x)) }
    } }
    private fun edited() {
        saver.changed()
        if (counting?.isActive != true) counting = viewModelScope.launch { delay(250); engine?.let { _counts.value = it.counts() } }
    }
    fun retry() = saver.retry()
    suspend fun flush(): Boolean = saver.flush()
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
        val f = try { repo.exportText(document.value?.title ?: e.changes(id, Long.MAX_VALUE, false).title, e.text.toString(), fallback) } catch (x: CancellationException) { throw x } catch (_: Exception) { null }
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
