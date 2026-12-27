package ly.emad.matn.trail

import android.content.Context
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.emad.matn.Format
import ly.emad.matn.R
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.data.TrailBook
import ly.emad.matn.model.Edit
import ly.emad.matn.model.Proof
import ly.emad.matn.model.Trail
import ly.emad.matn.model.TrailEntry
import ly.emad.matn.model.TrailKind
import ly.emad.matn.model.TrailNote
import ly.emad.matn.ui.Banner
import ly.emad.matn.ui.Confirm
import ly.emad.matn.ui.Empty
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.MainButton
import ly.emad.matn.ui.QuietButton
import ly.emad.matn.ui.Sheet
import ly.emad.matn.ui.SheetTitle
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.UserText
import ly.emad.matn.ui.tones
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** صف كما يظهر في القائمة. */
class TrailItem(val seq: Long, val kind: TrailKind, val began: Long, val ended: Long, val note: TrailNote, /** تراجع المستخدم عنه بعد ذلك. */ val undone: Boolean, /** الصف الذي تراجع عنه هذا أو أعاده. */ val of: TrailItem?)
class TrailDay(val day: LocalDate, val items: List<TrailItem>)

/** يحوّل صفوف السجل إلى ما يُعرض: من الأحدث، يومًا يومًا، بلا الخطوات التي كُتبت ثم مُحيت قبل أن تنتهي. */
object TrailList {
    fun of(b: TrailBook, zone: ZoneId = ZoneId.systemDefault()): List<TrailDay> {
        val undone = HashSet<Long>(); val lines = b.lines.asReversed(); val notes = lines.associate { it.seq to Trail.note(it.note) }; val made = LinkedHashMap<Long, TrailItem>()
        for (l in lines) { val t = notes[l.seq]?.target ?: 0; when (TrailKind.of(l.kind)) { TrailKind.UNDO -> if (t > 0) undone += t; TrailKind.REDO -> undone -= t; else -> Unit } }
        for (l in lines) { val n = notes[l.seq] ?: TrailNote(0, "", "", 0, 0, emptyList(), 0, "", emptyList()); val k = TrailKind.of(l.kind); made[l.seq] = TrailItem(l.seq, k, l.began, l.ended, n, l.seq in undone, made[n.target]) }
        val shown = made.values.filter { i -> i.note.count > 0 || when (i.kind) { TrailKind.WRITE, TrailKind.DELETE, TrailKind.CHANGE, TrailKind.FORMAT, TrailKind.REPLACE, TrailKind.RESTORE -> false; else -> true } }
        return shown.asReversed().groupBy { Instant.ofEpochMilli(it.ended).atZone(zone).toLocalDate() }.map { (d, l) -> TrailDay(d, l) }
    }
    private val TAGS = mapOf("face" to R.string.tag_face, "latin" to R.string.tag_latin, "size" to R.string.tag_size, "bold" to R.string.bold, "italic" to R.string.italic, "underline" to R.string.underline, "ink" to R.string.text_colour, "mark" to R.string.highlight, "look" to R.string.look, "align" to R.string.align, "list" to R.string.list, "level" to R.string.indent, "direction" to R.string.direction, "line" to R.string.line_spacing)
    fun tags(r: Resources, i: TrailItem) = i.note.tags.mapNotNull { TAGS[it] }.joinToString("، ") { r.getString(it) }
    fun title(r: Resources, i: TrailItem): String = when (i.kind) {
        TrailKind.BORN -> r.getString(R.string.trail_born); TrailKind.OLDER -> r.getString(R.string.trail_older); TrailKind.COPIED -> r.getString(R.string.trail_copied); TrailKind.FROM_PAPER -> r.getString(R.string.trail_from_paper)
        TrailKind.WRITE -> r.getString(R.string.trail_write); TrailKind.DELETE -> r.getString(R.string.trail_delete); TrailKind.CHANGE -> r.getString(R.string.trail_change); TrailKind.FORMAT -> r.getString(R.string.trail_format)
        TrailKind.REPLACE -> r.getString(R.string.trail_replace); TrailKind.RESTORE -> r.getString(R.string.trail_restore)
        TrailKind.UNDO, TrailKind.REDO -> r.getString(if (i.kind == TrailKind.UNDO) R.string.trail_undo else R.string.trail_redo) + (i.of?.let { ": " + title(r, it) } ?: "")
        TrailKind.WORD -> r.getString(R.string.trail_word, page(i)); TrailKind.WORD_OFF -> r.getString(R.string.trail_word_off, page(i)); TrailKind.WORD_BACK -> r.getString(R.string.trail_word_back, page(i)); TrailKind.TUNE -> r.getString(R.string.trail_tune, page(i))
        TrailKind.PAGE_ADD -> r.getString(R.string.trail_page_add); TrailKind.PAGE_DROP -> r.getString(R.string.trail_page_drop, page(i)); TrailKind.PAGE_NEW -> r.getString(R.string.trail_page_new, page(i)); TrailKind.PAGE_READ -> r.getString(R.string.trail_page_read, page(i)); TrailKind.OTHER -> r.getString(R.string.trail_other)
    }
    private fun page(i: TrailItem) = i.note.words.getOrElse(0) { "" }
    /** سطر تحت العنوان لما لا نص له. */
    fun about(c: Context, i: TrailItem): String = when (i.kind) {
        TrailKind.OLDER -> i.note.about.toIntOrNull()?.let { Format.plural(c, R.plurals.trail_earlier, it).replace("<b>", "").replace("</b>", "") } ?: c.getString(R.string.trail_older_text)
        TrailKind.COPIED -> i.note.about.ifBlank { c.getString(R.string.untitled) }; TrailKind.FROM_PAPER -> i.note.about.ifBlank { c.getString(R.string.paper_untitled) }
        TrailKind.FORMAT -> tags(c.resources, i); TrailKind.REPLACE -> Format.plural(c, R.plurals.replaced_places, i.note.about.substringBefore('\n').toIntOrNull() ?: i.note.count)
        else -> ""
    }
    /** ما كان وما صار، أو null لما لا نص له. */
    fun pair(i: TrailItem): Pair<String, String>? { val w = i.note.words
        return when (i.kind) { TrailKind.WORD, TrailKind.WORD_OFF, TrailKind.WORD_BACK -> if (w.size >= 4) w[2] to w[3] else null
            TrailKind.TUNE -> if (w.size >= 4) "" to w[3] else null
            TrailKind.REPLACE -> i.note.about.split('\n').let { if (it.size == 3) it[1] to it[2] else null }
            TrailKind.UNDO, TrailKind.REDO -> if (w.size >= 4) w[2] to w[3] else i.of?.let { pair(it) }?.let { if (i.kind == TrailKind.UNDO) it.second to it.first else it }
            TrailKind.WRITE, TrailKind.DELETE, TrailKind.CHANGE, TrailKind.RESTORE -> i.note.old to i.note.new; else -> null } }
    fun icon(k: TrailKind): ImageVector = when (k) { TrailKind.WRITE, TrailKind.CHANGE, TrailKind.WORD, TrailKind.WORD_BACK -> Icons.pen; TrailKind.DELETE, TrailKind.WORD_OFF, TrailKind.PAGE_DROP -> Icons.trash; TrailKind.FORMAT -> Icons.font; TrailKind.REPLACE -> Icons.search; TrailKind.RESTORE -> Icons.restore; TrailKind.UNDO -> Icons.undo; TrailKind.REDO -> Icons.redo
        TrailKind.COPIED -> Icons.copy; TrailKind.TUNE -> Icons.tune; TrailKind.PAGE_ADD -> Icons.plus; TrailKind.PAGE_NEW -> Icons.camera; TrailKind.PAGE_READ -> Icons.whole; else -> Icons.docs }
    fun time(c: Context, at: Long): String = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(c)) "H:mm" else "h:mm a", c.resources.configuration.locales[0]).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    fun day(c: Context, d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) { today -> c.getString(R.string.today); today.minusDays(1) -> c.getString(R.string.yesterday); else -> DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", c.resources.configuration.locales[0]).format(d) }
}

/**
 * سجل التغييرات. يُقرأ ولا يُعدَّل: لا زر هنا يمحو صفًا أو يغيّره. البيانات في الأعلى، والرجوع إلى نسخة أقدم في ورقة أسفل الشاشة.
 * [restore] فارغ للورقة المصوّرة.
 */
@Composable fun TrailScreen(id: Long, title: String, repo: DocumentRepository, before: suspend () -> Unit, restore: ((Long) -> Unit)?, close: () -> Unit) {
    val c = LocalContext.current; val name = stringResource(R.string.trail); var failed by remember { mutableStateOf(false) }; var ready by remember { mutableStateOf(false) }; var book by remember { mutableStateOf<TrailBook?>(null) }; var days by remember { mutableStateOf<List<TrailDay>>(emptyList()) }; var proof by remember { mutableStateOf<Proof?>(null) }
    var open by remember { mutableStateOf<TrailItem?>(null) }; var asked by remember { mutableStateOf<TrailItem?>(null) }
    LaunchedEffect(id) { try { before(); val b = repo.trail(id); days = withContext(Dispatchers.Default) { b?.let { TrailList.of(it) } ?: emptyList() }; book = b; ready = true; proof = repo.proof(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { repo.note(e); failed = !ready; ready = true } }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().background(tones.back).semantics { paneTitle = name }) {
        Column(Modifier.fillMaxWidth().background(tones.surface).padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Icons.back, stringResource(R.string.back), tones.ink, click = close); Column(Modifier.padding(horizontal = 4.dp)) { Text(name, Modifier.semantics { heading() }, color = tones.ink, style = Type.title); UserText(title, Type.tiny, tones.mute) } }
            val b = book; if (b != null) Column(Modifier.padding(start = 10.dp, top = 6.dp), Arrangement.spacedBy(8.dp)) {
                Banner(Format.plural(c, R.plurals.changes_count, days.sumOf { d -> d.items.count { it.seq > 1 } }), if (b.born > 0) stringResource(R.string.trail_since, TrailList.day(c, Instant.ofEpochMilli(b.born).atZone(ZoneId.systemDefault()).toLocalDate())) else "")
                State(proof); if (b.first > 1) Text(stringResource(R.string.trail_trimmed), Modifier.padding(horizontal = 4.dp), color = tones.mute, style = Type.tiny)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
        if (!ready) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Text(stringResource(R.string.loading), color = tones.mute, style = Type.body) }
        else if (failed) Empty(stringResource(R.string.action_failed), "", Modifier.weight(1f))
        else if (book == null) Empty(stringResource(R.string.trail_none), stringResource(R.string.trail_none_text), Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f).widthIn(max = 720.dp).fillMaxWidth().align(Alignment.CenterHorizontally), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in days) {
                item("d-" + d.day, "day") { Text(TrailList.day(c, d.day), Modifier.padding(start = 6.dp, top = 6.dp).semantics { heading() }, color = tones.primary, style = Type.small.copy(fontWeight = Type.button.fontWeight)) }
                items(d.items, { it.seq }, { "row" }) { i -> TrailRow(c, i) { open = i } }
            }
            item("note", "note") { Text(stringResource(R.string.trail_here), Modifier.padding(horizontal = 6.dp, vertical = 10.dp), color = tones.mute, style = Type.tiny) }
        }
    }
    open?.let { i -> Detail(c, id, repo, i, if (restore != null && i.kind != TrailKind.OTHER && i.seq < (book?.last ?: 0) && i.seq >= (book?.first ?: 0)) ({ open = null; asked = i }) else null) { open = null } }
    asked?.let { i -> Confirm(stringResource(R.string.trail_restore_title), stringResource(R.string.trail_restore_text, TrailList.day(c, Instant.ofEpochMilli(i.ended).atZone(ZoneId.systemDefault()).toLocalDate()), TrailList.time(c, i.ended)), stringResource(R.string.cancel), stringResource(R.string.trail_restore_go), { asked = null }) { asked = null; restore?.invoke(i.seq) } }
}
@Composable private fun State(p: Proof?) { val (icon, text, ink) = when (p) { null -> Triple(Icons.dots, R.string.trail_checking, tones.mute); Proof.WHOLE -> Triple(Icons.check, R.string.trail_whole, tones.ok); Proof.CHANGED -> Triple(Icons.warn, R.string.trail_changed, tones.error); Proof.UNKNOWN -> Triple(Icons.warn, R.string.trail_unknown, tones.gold) }
    Row(Modifier.padding(horizontal = 4.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(18.dp), ink); Text(stringResource(text), color = if (p == Proof.CHANGED) tones.error else tones.ink, style = Type.small) } }
@Composable private fun TrailRow(c: Context, i: TrailItem, click: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tones.surface).border(1.dp, tones.line, RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = click).heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(tones.soft), Alignment.Center) { Icon(TrailList.icon(i.kind), null, Modifier.size(18.dp), tones.primary) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(TrailList.title(c.resources, i), Modifier.weight(1f), color = tones.ink, style = Type.item, maxLines = 2); Text(TrailList.time(c, i.ended), Modifier.padding(start = 8.dp), color = tones.mute, style = Type.tiny) }
        TrailList.about(c, i).takeIf { it.isNotEmpty() }?.let { UserText(it, Type.small, tones.mute, Modifier.fillMaxWidth(), 2) }
        TrailList.pair(i)?.let { (o, n) -> if (o.isNotBlank()) UserText(line(o), Type.small.copy(textDecoration = TextDecoration.LineThrough), tones.error, Modifier.fillMaxWidth()); if (n.isNotBlank()) UserText(line(n), Type.small, tones.ok, Modifier.fillMaxWidth()) }
        if (i.undone) Text(stringResource(R.string.trail_undone), color = tones.gold, style = Type.tiny)
    }
}
/** السطر الجديد يظهر علامة، فيُعرف أن التغيير أضاف سطرًا. */
private fun line(s: String) = s.replace('\n', '↵').trim()
private const val LONG = 1500
@Composable private fun Detail(c: Context, id: Long, repo: DocumentRepository, i: TrailItem, back: (() -> Unit)?, close: () -> Unit) = Sheet(close) {
    val whole by produceState<TrailEntry?>(null, i.seq) { value = try { repo.entry(id, if (i.kind == TrailKind.UNDO || i.kind == TrailKind.REDO) i.of?.seq ?: i.seq else i.seq) } catch (e: CancellationException) { throw e } catch (e: Exception) { repo.note(e); null } }
    SheetTitle(TrailList.title(c.resources, i)); val a = TrailList.time(c, i.began); val z = TrailList.time(c, i.ended); Text(TrailList.day(c, Instant.ofEpochMilli(i.ended).atZone(ZoneId.systemDefault()).toLocalDate()) + " · " + if (a == z || i.began <= 0) z else stringResource(R.string.trail_between, a, z), color = tones.mute, style = Type.small)
    TrailList.about(c, i).takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(top = 8.dp), color = tones.ink, style = Type.body) }
    // النص كاملًا من السجل، والمقطع القصير إلى أن يصل
    val one = whole?.edits?.singleOrNull { it is Edit.Text } as Edit.Text?; val pair = TrailList.pair(i)?.let { p -> if (one == null || i.kind == TrailKind.REPLACE) p else if (i.kind == TrailKind.UNDO) one.new to one.old else one.old to one.new }
    if (pair != null) { Piece(R.string.trail_was, pair.first, true); Piece(R.string.trail_now, pair.second, false) }
    if (i.undone) Text(stringResource(R.string.trail_undone), Modifier.padding(top = 10.dp), color = tones.gold, style = Type.small)
    Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.trail_close), Modifier.weight(1f), click = close); if (back != null) MainButton(stringResource(R.string.trail_back), Modifier.weight(1.4f), Icons.restore, click = back) }
}
@Composable private fun Piece(label: Int, text: String, old: Boolean) { if (text.isEmpty()) return
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (old) tones.errorSoft else tones.okSoft).padding(horizontal = 12.dp, vertical = 10.dp)) { Text(stringResource(label), color = if (old) tones.error else tones.ok, style = Type.tiny); UserText(if (text.length > LONG) text.take(LONG) + "…" else text, Type.body, tones.ink, Modifier.fillMaxWidth(), Int.MAX_VALUE) }
}
