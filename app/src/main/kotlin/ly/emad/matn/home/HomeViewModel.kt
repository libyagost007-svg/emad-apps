package ly.emad.matn.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ly.emad.matn.AppScope
import ly.emad.matn.Closing
import ly.emad.matn.Messages
import ly.emad.matn.Prefs
import ly.emad.matn.R
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.model.Arabic
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentList
import ly.emad.matn.model.Snippet
import ly.emad.matn.model.Sort
import java.io.File
import javax.inject.Inject

enum class Shelf { ALL, FAVORITES, TRASH }
data class Row(val document: Document, val snippet: Snippet? = null)
sealed interface ListState {
    data object Loading : ListState
    data object Broken : ListState
    data class Ready(val shelf: Shelf, val rows: List<Row>, val total: Int, val favorites: Int, val trashed: Int, val searching: Boolean, val latest: Long?) : ListState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel class HomeViewModel @Inject constructor(private val repo: DocumentRepository, private val prefs: Prefs, private val messages: Messages, private val closing: Closing, private val incoming: ly.emad.matn.Incoming, @AppScope private val app: CoroutineScope) : ViewModel() {
    val query = MutableStateFlow(""); val shelf = MutableStateFlow(Shelf.ALL); val sort: StateFlow<Sort> = prefs.sort
    private val attempt = MutableStateFlow(0)
    var firstRow = 0; var firstOffset = 0

    /** null يعني أنه لا يوجد بحث. */
    private fun hits(docs: List<Document>): Flow<Pair<List<Document>, Map<Long, Snippet?>?>> = query.flatMapLatest { q ->
        flow { if (Arabic.words(q).isEmpty()) emit(docs to null) else { delay(120); emit(docs to repo.search(q).associate { it.docId to it.snippet }) } }
    }
    val state: StateFlow<ListState> = attempt.flatMapLatest {
        combine(repo.documents.flatMapLatest { hits(it) }, shelf, prefs.sort) { (docs, found), shelf, sort ->
            val on = docs.filter { d -> when (shelf) { Shelf.ALL -> d.trashedAt == null; Shelf.FAVORITES -> d.trashedAt == null && d.favorite; Shelf.TRASH -> d.trashedAt != null } }
            val list = if (shelf == Shelf.TRASH) on.sortedByDescending { it.trashedAt } else DocumentList.sorted(on, sort)
            val rows = if (found == null) list.map { Row(it) } else list.filter { it.id in found }.map { Row(it, found[it.id]) }
            val live = docs.filter { it.trashedAt == null }
            ListState.Ready(shelf, rows, live.size, live.count { it.favorite }, docs.size - live.size, found != null, live.maxOfOrNull { it.updatedAt }) as ListState
        }.flowOn(Dispatchers.Default).retryWhen { e, n -> repo.note(e); if (n < 2) delay(300 * (n + 1)); n < 2 }.catch { emit(ListState.Broken) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), ListState.Loading)

    fun show(s: Shelf) { shelf.value = s; firstRow = 0; firstOffset = 0 }
    fun sort(s: Sort) = prefs.sort(s)
    fun newId() = repo.newDocumentId()
    fun newPaper(from: List<android.net.Uri>): Long = repo.newDocumentId().also { incoming.put(it, from) }
    private fun act(f: suspend () -> Unit) { app.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { repo.note(e); messages.show(R.string.action_failed) } } }

    fun favorite(d: Document) = act { repo.favorite(d.id, !d.favorite) }
    fun rename(id: Long, name: String) = act { repo.rename(id, name); messages.show(R.string.renamed) }
    fun trash(id: Long) = act { repo.trash(id); messages.show(R.string.moved_trash, R.string.undo) { act { repo.restore(id) } } }
    fun restore(id: Long) = act { repo.restore(id); messages.show(R.string.restored) }
    fun erase(id: Long) = act { repo.erase(listOf(id)); messages.show(R.string.erased) }
    fun emptyTrash() = act { repo.purge(Long.MAX_VALUE); messages.show(R.string.trash_emptied) }
    fun duplicate(id: Long, title: String) = act { closing.wait(id); if (repo.duplicate(id, title) != null) messages.show(R.string.duplicated) }
    fun share(id: Long, fallback: String, send: (File) -> Unit) { viewModelScope.launch {
        val f = try { closing.wait(id); repo.exportText(id, fallback) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (f == null) messages.show(R.string.share_failed) else send(f)
    } }
    fun retry() { repo.retryOpen(); attempt.value++ }
    fun startFresh() = act { repo.startFresh(); attempt.value++ }
    fun say(m: Int) = messages.show(m)
}
