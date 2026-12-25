package ly.emad.matn.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ly.emad.matn.Format
import ly.emad.matn.R
import ly.emad.matn.edit.RenameSheet
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentList
import ly.emad.matn.model.Snippet
import ly.emad.matn.model.Sort
import ly.emad.matn.model.SortBy
import ly.emad.matn.shareText
import ly.emad.matn.ui.Card
import ly.emad.matn.ui.Confirm
import ly.emad.matn.ui.Empty
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.Leaf
import ly.emad.matn.ui.PhotoLeaf
import ly.emad.matn.ui.MainButton
import ly.emad.matn.ui.QuietButton
import ly.emad.matn.ui.ScreenHead
import ly.emad.matn.ui.Segments
import ly.emad.matn.ui.Sheet
import ly.emad.matn.ui.SheetRow
import ly.emad.matn.ui.SheetTitle
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.UserText
import ly.emad.matn.ui.tones

/** القائمة: البيانات في الأعلى، والبحث وزر الإنشاء في الأسفل. [current] المستند المفتوح بجانبها على الشاشة العريضة. */
@Composable fun ListPane(vm: HomeViewModel, wide: Boolean, current: Long?, open: (Document) -> Unit, paper: () -> Unit, create: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle(); val query by vm.query.collectAsStateWithLifecycle(); val sort by vm.sort.collectAsStateWithLifecycle(); val context = LocalContext.current
    var menu by remember { mutableStateOf<Document?>(null) }; var naming by remember { mutableStateOf<Document?>(null) }; var erasing by remember { mutableStateOf<Document?>(null) }; var sorting by rememberSaveable { mutableStateOf(false) }; var emptying by rememberSaveable { mutableStateOf(false) }
    val untitled = stringResource(R.string.untitled); fun name(d: Document) = d.title.ifBlank { untitled }
    if (query.isNotEmpty()) BackHandler { vm.query.value = "" }
    Column(Modifier.fillMaxSize().background(tones.back)) {
        when (val s = state) {
            ListState.Loading -> { ScreenHead(stringResource(R.string.app_name)); Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = tones.primary) } }
            ListState.Broken -> {
                ScreenHead(stringResource(R.string.app_name)); Empty(stringResource(R.string.broken_title), stringResource(R.string.broken_text), Modifier.weight(1f), picture = false)
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) { MainButton(stringResource(R.string.retry), Modifier.fillMaxWidth()) { vm.retry() }; QuietButton(stringResource(R.string.broken_new), Modifier.fillMaxWidth()) { vm.startFresh() } }
            }
            is ListState.Ready -> {
                val first = s.total == 0 && s.shelf == Shelf.ALL
                val banner = when {
                    s.searching -> arrayOf(Format.plural(context, R.plurals.results_count, s.rows.size))
                    s.shelf == Shelf.TRASH -> if (s.trashed == 0) emptyArray() else arrayOf(Format.plural(context, R.plurals.docs_count, s.trashed), stringResource(R.string.erased_after))
                    first -> emptyArray()
                    else -> arrayOf(Format.plural(context, R.plurals.docs_count, s.total), Format.plural(context, R.plurals.favs_count, s.favorites), s.latest?.let { stringResource(R.string.newest_doc, Format.date(context, it)) } ?: "")
                }
                ScreenHead(stringResource(when (s.shelf) { Shelf.ALL -> R.string.app_name; Shelf.FAVORITES -> R.string.tab_fav; Shelf.TRASH -> R.string.tab_trash }), *banner)
                if (s.shelf != Shelf.TRASH && s.rows.size > 1) SortLine(sort) { sorting = true }
                if (s.rows.isEmpty()) when {
                    s.searching -> Empty(stringResource(R.string.no_results), stringResource(R.string.no_results_text), Modifier.weight(1f), picture = false)
                    s.shelf == Shelf.TRASH -> Empty(stringResource(R.string.empty_trash), stringResource(R.string.empty_trash_text), Modifier.weight(1f))
                    s.shelf == Shelf.FAVORITES -> Empty(stringResource(R.string.empty_fav), stringResource(R.string.empty_fav_text), Modifier.weight(1f))
                    else -> Empty(stringResource(R.string.empty_title), stringResource(R.string.empty_text), Modifier.weight(1f))
                } else {
                    val list = rememberLazyListState(vm.firstRow, vm.firstOffset); DisposableEffect(list) { onDispose { vm.firstRow = list.firstVisibleItemIndex; vm.firstOffset = list.firstVisibleItemScrollOffset } }
                    LaunchedEffect(sort, s.shelf) { if (list.firstVisibleItemIndex != vm.firstRow) list.scrollToItem(0) }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(s.rows, { it.document.id }) { r -> val d = r.document
                            if (d.trashedAt != null) TrashItem(d, name(d), { vm.restore(d.id) }) { menu = d }
                            else Item(d, name(d), r.snippet, d.id == current, if (sort.by == SortBy.CREATED) stringResource(R.string.created_on, Format.date(context, d.createdAt)) else Format.date(context, d.updatedAt), { open(d) }, { vm.favorite(d) }) { menu = d }
                        }
                    }
                }
                if (s.shelf == Shelf.TRASH) { if (s.trashed > 0) QuietButton(stringResource(R.string.empty_trash_go), Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Icons.trash, danger = true) { emptying = true } }
                else if (first) Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.paper_new), Modifier.fillMaxWidth(), Icons.camera, click = paper); if (!wide) MainButton(stringResource(R.string.new_doc), Modifier.fillMaxWidth(), Icons.plus, click = create) }
                else Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    SearchField(query, { vm.query.value = it }, Modifier.weight(1f)); Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(tones.soft).clickable(role = Role.Button, onClick = paper), Alignment.Center) { Icon(Icons.camera, stringResource(R.string.paper_new), Modifier.size(24.dp), tones.primary) }; if (!wide) MainButton(stringResource(R.string.new_doc), icon = Icons.plus, click = create)
                }
            }
        }
    }
    menu?.let { d -> val gone = d.trashedAt != null; val copy = stringResource(R.string.copy_of, name(d)); fun pick(f: () -> Unit) { menu = null; f() }
        Sheet({ menu = null }) {
            UserText(name(d), Type.title, tones.ink, Modifier.fillMaxWidth().padding(bottom = 6.dp), 2)
            if (gone) { SheetRow(Icons.restore, stringResource(R.string.restore)) { pick { vm.restore(d.id) } }; SheetRow(Icons.trash, stringResource(R.string.erase_go), true) { pick { erasing = d } } }
            else {
                SheetRow(Icons.pen, stringResource(R.string.rename)) { pick { naming = d } }
                SheetRow(if (d.favorite) Icons.starFull else Icons.star, stringResource(if (d.favorite) R.string.fav_remove else R.string.fav_add)) { pick { vm.favorite(d) } }
                SheetRow(Icons.copy, stringResource(R.string.duplicate)) { pick { vm.duplicate(d.id, copy) } }
                if (!d.paper) SheetRow(Icons.share, stringResource(R.string.share)) { pick { vm.share(d.id, untitled) { shareText(context, it) } } }
                SheetRow(Icons.trash, stringResource(R.string.delete), true) { pick { vm.trash(d.id) } }
            }
        } }
    naming?.let { d -> RenameSheet(if (d.autoTitle) "" else d.title, d.title, { naming = null }) { vm.rename(d.id, it); naming = null } }
    erasing?.let { d -> Confirm(stringResource(R.string.erase_title, name(d)), stringResource(R.string.erase_text), stringResource(R.string.erase_keep), stringResource(R.string.erase_go), { erasing = null }) { vm.erase(d.id); erasing = null } }
    if (emptying) Confirm(stringResource(R.string.empty_trash_title), stringResource(R.string.empty_trash_warn), stringResource(R.string.keep), stringResource(R.string.empty_trash_go), { emptying = false }) { vm.emptyTrash(); emptying = false }
    if (sorting) SortSheet(sort, { sorting = false }) { vm.sort(it) }
}

@Composable private fun SortLine(s: Sort, click: () -> Unit) = Row(Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.sort), role = Role.Button, onClick = click).padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(Icons.sort, null, Modifier.size(19.dp), tones.primary); Text(stringResource(by(s.by)), color = tones.primary, style = Type.item); Text(stringResource(order(s)), Modifier.weight(1f), color = tones.mute, style = Type.small)
}
private fun by(b: SortBy) = when (b) { SortBy.UPDATED -> R.string.sort_updated; SortBy.CREATED -> R.string.sort_created; SortBy.NAME -> R.string.sort_name }
private fun order(s: Sort) = if (s.by == SortBy.NAME) (if (s.descending) R.string.za else R.string.az) else if (s.descending) R.string.newest else R.string.oldest
@Composable private fun SortSheet(s: Sort, close: () -> Unit, pick: (Sort) -> Unit) = Sheet(close) {
    SheetTitle(stringResource(R.string.sort))
    Segments(SortBy.entries.map { it to stringResource(by(it)) }, s.by) { pick(Sort(it, it != SortBy.NAME)) }
    Segments(listOf(true, false).let { if (s.by == SortBy.NAME) it.reversed() else it }.map { it to stringResource(order(s.copy(descending = it))) }, s.descending, Modifier.padding(top = 10.dp)) { pick(s.copy(descending = it)) }
}

@Composable private fun Item(d: Document, title: String, found: Snippet?, on: Boolean, date: String, open: () -> Unit, star: () -> Unit, more: () -> Unit) = Card(Modifier.fillMaxWidth(), on) {
    Row(Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.more), onLongClick = more, role = Role.Button, onClick = open).padding(start = 12.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (d.paper) PhotoLeaf(d.id) else Leaf(d.id)
        Column(Modifier.weight(1f)) {
            UserText(title, Type.item, tones.ink, Modifier.fillMaxWidth())
            if (found != null && found.marks.isNotEmpty()) UserText(marked(found), Type.small, tones.mute, Modifier.fillMaxWidth(), 2) else if (d.preview.isNotEmpty()) UserText(d.preview, Type.small, tones.mute, Modifier.fillMaxWidth())
            Text((if (d.paper) stringResource(R.string.paper_new) + " · " else "") + "$date · ${ly.emad.matn.bold(Format.plural(LocalContext.current, R.plurals.words_count, d.words))}", color = tones.mute, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row { IconBtn(if (d.favorite) Icons.starFull else Icons.star, stringResource(if (d.favorite) R.string.fav_remove else R.string.fav_add), if (d.favorite) tones.gold else tones.mute, click = star); Box(Modifier.padding(end = 2.dp)) { IconBtn(Icons.more, stringResource(R.string.more), click = more) } }
    }
}
@Composable private fun marked(s: Snippet): AnnotatedString = AnnotatedString(s.text, s.marks.filter { it.first >= 0 && it.last < s.text.length }.map { AnnotatedString.Range(SpanStyle(color = tones.ink, background = tones.selection), it.first, it.last + 1) })

@Composable private fun TrashItem(d: Document, title: String, restore: () -> Unit, more: () -> Unit) = Card(Modifier.fillMaxWidth()) {
    val now = System.currentTimeMillis(); val at = d.trashedAt ?: now; val c = LocalContext.current; val ago = ((now - at).coerceAtLeast(0) / DocumentList.DAY).toInt(); val left = DocumentList.daysLeft(at, now)
    Row(Modifier.combinedClickable(onLongClick = more, onClick = more, role = Role.Button).padding(start = 12.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (d.paper) PhotoLeaf(d.id) else Leaf(d.id)
        Column(Modifier.weight(1f)) { UserText(title, Type.item, tones.ink, Modifier.fillMaxWidth())
            Text((if (ago == 0) stringResource(R.string.trashed_today) else Format.plural(c, R.plurals.days_ago, ago)) + " · " + (if (left == 0) stringResource(R.string.last_day) else Format.plural(c, R.plurals.days_left, left)), color = tones.mute, style = Type.tiny, maxLines = 2) }
        Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = restore).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) { Icon(Icons.restore, null, Modifier.size(22.dp), tones.primary); Text(stringResource(R.string.restore), color = tones.primary, style = Type.tiny.copy(fontWeight = Type.button.fontWeight)) }
    }
}

@Composable private fun SearchField(v: String, change: (String) -> Unit, modifier: Modifier) { val hint = stringResource(R.string.search_hint); val focus = LocalFocusManager.current
    // النص هنا مباشرة لا عبر ViewModel، وإلا ضاعت حروف مع الكتابة السريعة
    var text by rememberSaveable { mutableStateOf(v) }; LaunchedEffect(v) { if (v.isEmpty()) text = "" }
    Row(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(tones.surface).border(1.dp, tones.line, RoundedCornerShape(16.dp)).padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.search, hint, Modifier.size(20.dp), tones.mute)
        BasicTextField(text, { if (it.length <= 100) { text = it; change(it) } }, Modifier.weight(1f), singleLine = true, textStyle = Type.body.copy(color = tones.ink, textDirection = TextDirection.Content, textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left), cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { inner -> Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), Alignment.CenterStart) { if (text.isEmpty()) Text(hint, color = tones.mute, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() } })
        if (text.isNotEmpty()) IconBtn(Icons.close, stringResource(R.string.clear), size = 18.dp) { text = ""; change("") }
    }
}
