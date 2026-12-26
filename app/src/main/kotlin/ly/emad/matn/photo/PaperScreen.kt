package ly.emad.matn.photo

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ly.emad.matn.Format
import ly.emad.matn.Messages
import ly.emad.matn.BuildConfig
import ly.emad.matn.R
import ly.emad.matn.edit.RenameSheet
import ly.emad.matn.model.Face
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.edit.label
import ly.emad.matn.paper.PaperFont
import ly.emad.matn.paper.Change
import ly.emad.matn.paper.CleanDoc
import ly.emad.matn.paper.Flaw
import ly.emad.matn.paper.Guard
import ly.emad.matn.paper.Letters
import ly.emad.matn.paper.PageState
import ly.emad.matn.paper.Refusal
import ly.emad.matn.shareFile
import ly.emad.matn.ui.Amiri
import ly.emad.matn.ui.Card
import ly.emad.matn.ui.Confirm
import ly.emad.matn.ui.Empty
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.Label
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

/** ورقة مصوّرة من وصولها إلى تصديرها. البيانات في الأعلى، والأزرار تحت الإبهام. */
@Composable fun PaperScreen(vm: PaperViewModel, messages: Messages, open: (Long) -> Unit, leave: () -> Unit) {
    val context = LocalContext.current; val add = rememberPaperSources(messages) { vm.add(it) }; val retake = rememberPaperSources(messages) { vm.retake(it) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u -> if (u != null) vm.export(ExportKind.PDF, u) { _, _ -> } }
    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { u -> if (u != null) vm.export(ExportKind.IMAGE, u) { _, _ -> } }
    var exporting by rememberSaveable { mutableStateOf(false) }; var options by rememberSaveable { mutableStateOf(false) }; var naming by rememberSaveable { mutableStateOf(false) }; var deleting by rememberSaveable { mutableStateOf(false) }; var edges by rememberSaveable { mutableStateOf(false) }
    val doc by vm.document.collectAsStateWithLifecycle()
    LaunchedEffect(vm.gone) { if (vm.gone) leave() }
    BackHandler { when { vm.picked != null -> vm.picked = null; vm.step == Step.REVIEW -> vm.leaveReview(); vm.step == Step.READING -> vm.halt(); else -> leave() } }
    val p = vm.page
    Column(Modifier.fillMaxSize().background(tones.back)) {
        when (vm.step) {
            Step.LOADING -> Waiting(stringResource(R.string.paper_new), "", 0f, leave, null)
            Step.IMPORTING -> Waiting(stringResource(R.string.paper_importing), if (vm.of > 0) stringResource(R.string.paper_of, Format.number(vm.at), Format.number(vm.of)) else "", if (vm.of > 0) vm.at.toFloat() / vm.of else 0f, leave, null)
            Step.READING -> Waiting(stringResource(R.string.paper_reading), if (vm.of > 0) stringResource(R.string.paper_of, Format.number(vm.at), Format.number(vm.of)) else "", if (vm.of > 0) vm.at.toFloat() / vm.of else 0f, leave) { vm.halt() }
            Step.CORNERS -> if (p != null) vm.source?.let { Corners(vm, p, it, leave) }
            Step.WAY -> if (p != null) Way(vm, p, leave, { retake.ask() }, { options = true })
            Step.EDIT -> if (p != null) Edit(vm, p, doc?.title.orEmpty(), leave, { exporting = true }) { options = true }
            Step.REVIEW -> Review(vm) { vm.create(open) }
        }
    }
    vm.refused?.let { r -> Refused(r, vm.reason, vm.page?.guard, { vm.refused = null }) { vm.refused = null; vm.picked = null; vm.clean() } }
    if (vm.tables) Sheet({ vm.tables = false }) { SheetTitle(stringResource(R.string.table_title)); Text(stringResource(R.string.table_text), color = tones.mute, style = Type.body); Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.understood), Modifier.weight(1f)) { vm.tables = false }; if (p?.guard == null && vm.step != Step.EDIT) MainButton(stringResource(R.string.way_photo), Modifier.weight(1f)) { vm.tables = false; vm.edit() } } }
    if (exporting && p != null) Export(vm, p, { exporting = false }, { k -> exporting = false; vm.export(k, null) { f, m -> shareFile(context, f, m) } }) { k -> exporting = false; try { if (k == ExportKind.PDF) savePdf.launch(vm.fileName(k)) else saveImage.launch(vm.fileName(k)) } catch (_: android.content.ActivityNotFoundException) { messages.show(R.string.action_failed) } }
    if (options) Sheet({ options = false }) { fun pick(f: () -> Unit) { options = false; f() }
        UserText(doc?.title?.ifBlank { null } ?: stringResource(R.string.paper_untitled), Type.title, tones.ink, Modifier.fillMaxWidth().padding(bottom = 6.dp), 2)
        if (vm.step == Step.EDIT) SheetRow(Icons.docs, stringResource(R.string.other_way)) { pick { vm.ways() } }
        SheetRow(Icons.plus, stringResource(R.string.page_add)) { pick { add.ask() } }
        SheetRow(Icons.whole, stringResource(R.string.edges_again)) { pick { if (p != null && p.changed > 0) edges = true else vm.again() } }
        SheetRow(Icons.pen, stringResource(R.string.rename)) { pick { naming = true } }
        if (vm.state.order.size > 1) SheetRow(Icons.trash, stringResource(R.string.page_delete), true) { pick { deleting = true } }
    }
    if (edges) Confirm(stringResource(R.string.edges_again), stringResource(R.string.edges_again_text), stringResource(R.string.cancel), stringResource(R.string.edges_again_go), { edges = false }) { edges = false; vm.again() }
    if (deleting) Confirm(stringResource(R.string.page_delete), stringResource(R.string.page_delete_text), stringResource(R.string.keep), stringResource(R.string.delete), { deleting = false }) { deleting = false; vm.deletePage() }
    if (naming) RenameSheet(if (doc?.autoTitle != false) "" else doc?.title.orEmpty(), doc?.title.orEmpty(), { naming = false }) { vm.rename(it); naming = false }
}

@Composable private fun ColumnScope.Waiting(title: String, count: String, part: Float, back: () -> Unit, stop: (() -> Unit)?) {
    ScreenHead(title, count, back = back, backLabel = stringResource(R.string.back)); Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { if (part > 0f) LinearProgressIndicator({ part }, Modifier.width(220.dp), color = tones.primary, trackColor = tones.line) else CircularProgressIndicator(color = tones.primary) }
    if (stop != null) QuietButton(stringResource(R.string.paper_stop), Modifier.fillMaxWidth().padding(16.dp), Icons.close, click = stop)
}

@Composable private fun ColumnScope.Corners(vm: PaperViewModel, p: PageState, src: android.graphics.Bitmap, back: () -> Unit) {
    ScreenHead(stringResource(R.string.corners), stringResource(if (p.found) R.string.corners_found else R.string.corners_lost), pages(vm), back = back, backLabel = stringResource(R.string.back))
    CornersView(src, p.quad, p.turn, vm::corners, Modifier.weight(1f).fillMaxWidth())
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.turn), Modifier.weight(1f), Icons.turn, click = vm::turn); QuietButton(stringResource(R.string.whole), Modifier.weight(1f), Icons.whole, click = vm::whole); MainButton(stringResource(R.string.next), Modifier.weight(1.2f), enabled = !vm.busy, click = vm::placed) }
}
@Composable private fun pages(vm: PaperViewModel) = if (vm.state.order.size > 1) stringResource(R.string.page_of, Format.number(vm.state.order.indexOf(vm.page?.n) + 1), Format.number(vm.state.order.size)) else ""

/** ينتقل بين الصفحات. يظهر إذا كانت أكثر من واحدة. */
@Composable private fun Pager(vm: PaperViewModel) { val l = vm.state.order; if (l.size < 2) return; val i = l.indexOf(vm.page?.n)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconBtn(Icons.back, stringResource(R.string.page_prev), if (i > 0) tones.primary else tones.line, enabled = i > 0 && !vm.busy) { vm.go(l[i - 1]) }; Text(pages(vm), color = tones.ink, style = Type.small); IconBtn(Icons.ahead, stringResource(R.string.page_next), if (i < l.lastIndex) tones.primary else tones.line, enabled = i < l.lastIndex && !vm.busy) { vm.go(l[i + 1]) } } }

@Composable private fun ColumnScope.Way(vm: PaperViewModel, p: PageState, back: () -> Unit, retake: () -> Unit, options: () -> Unit) {
    val c = LocalContext.current; val bad = p.flaws.firstOrNull(); val warn = bad != null && !vm.accepted && p.words() > 0
    ScreenHead(stringResource(R.string.way), stringResource(when (bad) { Flaw.DARK -> R.string.dark_picture; Flaw.BLURRED -> R.string.blurred_picture; Flaw.FAR -> R.string.far_picture; null -> R.string.clear_picture }), Format.plural(c, R.plurals.words_count, p.words()), if (p.words() > 0) Format.plural(c, R.plurals.doubts_count, p.doubts().size) else "", back = back, backLabel = stringResource(R.string.back))
    val low = LocalConfiguration.current.screenHeightDp < 480
    // الهاتف بالعرض: الورقة بجانب الاختيار لا فوقه
    if (low) Row(Modifier.weight(1f).fillMaxWidth()) { Box(Modifier.weight(.8f).fillMaxHeight()) { vm.flat?.let { PaperView(it, p, vm.images, null, false, null, Modifier.fillMaxSize()) } }; Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.Bottom) { Pager(vm); WayChoice(vm, p, warn, retake, options) } }
    else { Box(Modifier.weight(1f).fillMaxWidth()) { vm.flat?.let { PaperView(it, p, vm.images, null, false, null, Modifier.fillMaxSize()) } }; Pager(vm); WayChoice(vm, p, warn, retake, options) }
}
@Composable private fun WayChoice(vm: PaperViewModel, p: PageState, warn: Boolean, retake: () -> Unit, options: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        when {
            p.words() == 0 -> { Text(stringResource(R.string.paper_no_words), color = tones.ink, style = Type.item); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.edges_again), Modifier.weight(1f), Icons.whole) { vm.again() }; MainButton(stringResource(R.string.retake), Modifier.weight(1f), Icons.camera, click = retake) } }
            warn -> { Text(stringResource(R.string.retake_better), color = tones.error, style = Type.item); Text(stringResource(R.string.retake_text), color = tones.mute, style = Type.small); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.go_on), Modifier.weight(1f)) { vm.accepted = true }; MainButton(stringResource(R.string.retake), Modifier.weight(1f), Icons.camera, click = retake) } }
            else -> { val g = p.guard?.let { Guard.Kind.valueOf(it) }; val table = CleanDoc.hasTable(p.structure)
                Choice(Icons.pen, stringResource(R.string.way_photo), stringResource(when (g) { null -> R.string.way_photo_text; Guard.Kind.IDENTITY -> R.string.guard_identity; Guard.Kind.CERTIFICATE -> R.string.guard_certificate; Guard.Kind.CHEQUE -> R.string.guard_cheque }), g == null && !vm.busy) { vm.edit() }
                Choice(Icons.docs, stringResource(R.string.way_clean), stringResource(if (table) R.string.way_clean_table else R.string.way_clean_text), !table && !vm.busy) { vm.clean() }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = options), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Icons.dots, null, Modifier.size(20.dp), tones.primary); Text(stringResource(R.string.options), color = tones.primary, style = Type.item) } }
        }
    }
}
@Composable private fun Choice(icon: ImageVector, title: String, text: String, on: Boolean, click: () -> Unit) = Card(Modifier.fillMaxWidth()) { Row(Modifier.clickable(on, role = Role.Button, onClick = click).padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(if (on) tones.primary else tones.line), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), if (on) tones.onPrimary else tones.mute) }; Column(Modifier.weight(1f)) { Text(title, color = if (on) tones.ink else tones.mute, style = Type.item); Text(text, color = tones.mute, style = Type.small) } } }

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ColumnScope.Edit(vm: PaperViewModel, p: PageState, title: String, back: () -> Unit, export: () -> Unit, options: () -> Unit) {
    val c = LocalContext.current; val at = vm.picked; var tuning by rememberSaveable { mutableStateOf(false) }; val typing = WindowInsets.isImeVisible; val changed = at != null && p.changes[at.first]?.containsKey(at.second) == true; LaunchedEffect(at, changed) { if (!changed) tuning = false }
    val done = at?.let { (l, w) -> p.patches[l]?.done?.firstOrNull { it.word == w } }; val files = OwnFontFiles.of(c); val ui = LocalConfiguration.current.locales[0].language == "ar"
    fun name(code: String, face: Int = 0) = "\u2068" + (Face.of(code)?.let { files.label(it, ui) } ?: Letters.faces[face / 2]) + "\u2069"
    LaunchedEffect(at, p.n, done == null) { vm.recognise(if (done == null) at else null) }
    val face = when { at == null -> ""; done?.own == true -> stringResource(R.string.font_own); done != null -> stringResource(if (done.fit < PaperFont.MATCH) R.string.font_match else R.string.font_near, name(done.font, done.face)); vm.seeking -> stringResource(R.string.font_seek); else -> vm.font?.let { stringResource(if (it.matched) R.string.font_match else R.string.font_near, name(it.font)) } ?: "" }
    val low = LocalConfiguration.current.screenHeightDp < 480
    if (!low || !typing) ScreenHead(title.ifBlank { stringResource(R.string.paper_untitled) }, if (p.changed == 0) stringResource(R.string.tap_word) else Format.plural(c, R.plurals.changes_count, p.changed), face, if (vm.unsaved) stringResource(R.string.not_saved) else "", back = back, backLabel = stringResource(R.string.back))
    Box(Modifier.weight(1f).fillMaxWidth()) { vm.flat?.let { PaperView(it, p, vm.images, at, vm.original, { s -> if (!vm.busy && !vm.original) vm.picked = s }, Modifier.fillMaxSize()) }; if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = tones.primary, trackColor = Color.Transparent)
        if (vm.busy && vm.of > 0) Text(stringResource(R.string.exporting) + " · " + stringResource(R.string.paper_of, Format.number(vm.at), Format.number(vm.of)), Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(14.dp)).background(tones.ink).padding(horizontal = 14.dp, vertical = 8.dp), color = tones.back, style = Type.small) }
    if (at != null) { if (tuning && changed) Tune(vm, p, at) { tuning = false } else WordRow(vm, p, at) } else if (!typing) Pager(vm)
    if (!typing) Column { Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
        Row(Modifier.fillMaxWidth().background(tones.surface).padding(horizontal = 4.dp, vertical = 3.dp), Arrangement.Center, Alignment.CenterVertically) {
            Act(Icons.undo, R.string.undo, vm.canUndo && !vm.busy) { vm.undo() }; Act(Icons.redo, R.string.redo, vm.canRedo && !vm.busy) { vm.redo() }; Act(Icons.eye, R.string.original, p.changed > 0, vm.original) { vm.original = !vm.original; if (vm.original) vm.picked = null }
            Act(Icons.tune, R.string.tune, changed && !vm.busy, tuning) { tuning = !tuning }; Act(Icons.export, R.string.export, !vm.busy, click = export); Act(Icons.more, R.string.options, !vm.busy, click = options) } }
}
@Composable private fun RowScope.Act(icon: ImageVector, text: Int, enabled: Boolean = true, on: Boolean = false, click: () -> Unit) = Column(Modifier.weight(1f).widthIn(max = 96.dp).heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).background(if (on) tones.soft else Color.Transparent).clickable(enabled, role = Role.Button, onClick = click).alpha(if (enabled) 1f else .38f).padding(vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) { Icon(icon, null, Modifier.size(22.dp), if (on) tones.primary else tones.ink); Label(stringResource(text), if (on) tones.primary else tones.mute, Type.tiny) }

/** الكلمة القديمة مشطوبة، وبجانبها الجديدة. */
@Composable private fun WordRow(vm: PaperViewModel, p: PageState, at: Pair<Int, Int>) {
    val (l, w) = at; val old = p.lines!![l].words[w].text; val now = p.textOf(l, w); var v by remember(at, now) { mutableStateOf(TextFieldValue(now, TextRange(0, now.length))) }; val focus = remember { FocusRequester() }; val keys = LocalFocusManager.current; val hint = stringResource(R.string.new_word)
    fun go() { if (vm.busy) return; val t = v.text.trim(); keys.clearFocus(); if (t != now) vm.change(l, w, (p.changes[l]?.get(w) ?: Change(t)).copy(text = t)) }
    // كلمة تغيّرت من قبل: قد يريد ضبطها، فلا تقفز لوحة المفاتيح فوق الأزرار
    val changed = p.changes[l]?.containsKey(w) == true; LaunchedEffect(at) { if (!changed) runCatching { focus.requestFocus() } }
    // رُفض الكلام: يعود المؤشر إلى الحقل ليختصره
    var was by remember(at) { mutableStateOf(false) }; LaunchedEffect(vm.refused) { if (vm.refused != null) was = true else if (was) { was = false; runCatching { focus.requestFocus() } } }
    Row(Modifier.fillMaxWidth().background(tones.surface).padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconBtn(Icons.close, stringResource(R.string.close_word), size = 18.dp) { vm.picked = null }
        Row(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, tones.primary, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(old, Modifier.widthIn(max = 96.dp), color = tones.mute, style = Type.small.copy(textDecoration = TextDecoration.LineThrough), maxLines = 1)
            BasicTextField(v, { if (it.text.length <= 80) v = it.copy(text = it.text.replace('\n', ' ')) }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint }, singleLine = true, textStyle = Type.item.copy(color = tones.ink, textDirection = TextDirection.Content, fontSize = 17.sp), cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() })) }
        MainButton(stringResource(if (v.text.isBlank()) R.string.remove_word else R.string.change), enabled = !vm.busy && v.text.trim() != now, danger = v.text.isBlank()) { go() }
    }
}
@Composable private fun Tune(vm: PaperViewModel, p: PageState, at: Pair<Int, Int>, close: () -> Unit) { val (l, w) = at; val c = p.changes[l]?.get(w) ?: return; fun set(n: Change) = vm.change(l, w, n)
    Column(Modifier.fillMaxWidth().background(tones.surface).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Knob(R.string.tune_weight, c.weight, 5, vm.busy) { set(c.copy(weight = it)) }; Knob(R.string.tune_ink, c.ink, 5, vm.busy) { set(c.copy(ink = it)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Knob(R.string.tune_size, c.size, 5, vm.busy) { set(c.copy(size = it)) }; Knob(R.string.tune_up, c.up, 8, vm.busy) { set(c.copy(up = it)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.tune_reset), Modifier.weight(1f), Icons.restore) { if (!vm.busy) { vm.change(l, w, null); close() } }; MainButton(stringResource(R.string.understood), click = close) } } }
@Composable private fun RowScope.Knob(name: Int, v: Int, top: Int, busy: Boolean, set: (Int) -> Unit) { val t = stringResource(name)
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).border(1.dp, tones.line, RoundedCornerShape(14.dp)), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconBtn(Icons.minus, t + " " + stringResource(R.string.tune_less), if (v > -top) tones.primary else tones.line, enabled = v > -top && !busy) { set(v - 1) }; Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Label(t, tones.mute, Type.tiny); Label(if (v > 0) "\u200E+$v" else "\u200E$v", tones.ink, Type.item) }; IconBtn(Icons.plus, t + " " + stringResource(R.string.tune_more), if (v < top) tones.primary else tones.line, enabled = v < top && !busy) { set(v + 1) } } }

@Composable private fun Refused(r: Refusal, reason: String, guard: String?, close: () -> Unit, clean: () -> Unit) = Sheet(close) {
    SheetTitle(stringResource(when (r) { Refusal.NO_ROOM -> R.string.no_place; Refusal.UNCLEAR -> R.string.not_clear; Refusal.NO_LETTER -> R.string.no_letter; Refusal.LOCKED -> R.string.photo_locked })); Text(stringResource(when (r) { Refusal.NO_ROOM -> R.string.no_place_text; Refusal.UNCLEAR -> R.string.not_clear_text; Refusal.NO_LETTER -> R.string.no_letter_text; Refusal.LOCKED -> when (guard) { "IDENTITY" -> R.string.guard_identity; "CHEQUE" -> R.string.guard_cheque; else -> R.string.guard_certificate } }), color = tones.mute, style = Type.body)
    if (r != Refusal.LOCKED && reason.isNotEmpty()) Reason("${BuildConfig.VERSION_NAME} A${android.os.Build.VERSION.SDK_INT} $reason")
    Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) { if (r != Refusal.NO_LETTER) QuietButton(stringResource(R.string.way_clean), Modifier.weight(1f), click = clean); MainButton(stringResource(if (r == Refusal.NO_ROOM) R.string.shorten else R.string.understood), Modifier.weight(1f), click = close) } }

/** رمز السبب، يُنسخ بلمسة. لا يحمل أي كلمة من الورقة. */
@Composable private fun Reason(code: String) { val c = LocalContext.current; var done by remember { mutableStateOf(false) }; val say = stringResource(R.string.reason_copy)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, tones.line, RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = say) { c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("matn", code)); done = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Label(stringResource(if (done) R.string.reason_done else R.string.reason), tones.mute, Type.tiny); Text("\u200E$code", color = tones.ink, style = Type.small) }; Text(stringResource(R.string.copy), color = tones.primary, style = Type.item) } }

@Composable private fun Export(vm: PaperViewModel, p: PageState, close: () -> Unit, share: (ExportKind) -> Unit, save: (ExportKind) -> Unit) = Sheet(close) { var kind by rememberSaveable { mutableStateOf(ExportKind.PDF) }; val many = vm.state.order.size > 1
    SheetTitle(stringResource(R.string.export_as)); Segments(listOf(ExportKind.PDF to stringResource(R.string.as_pdf), ExportKind.IMAGE to stringResource(R.string.as_image)), kind) { kind = it }
    Text(stringResource(if (p.marked || many) R.string.export_marked else R.string.export_plain) + if (many && kind == ExportKind.IMAGE) " " + stringResource(R.string.export_one) else "", Modifier.padding(top = 12.dp), color = tones.mute, style = Type.small)
    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.share), Modifier.weight(1f), Icons.share) { share(kind) }; MainButton(stringResource(R.string.save_phone), Modifier.weight(1f), Icons.export) { save(kind) } } }

private val YELLOW = Color(0xFFFFE27A)
@Composable private fun ColumnScope.Review(vm: PaperViewModel, create: () -> Unit) {
    val c = LocalContext.current; val left = vm.doubts.size - vm.now; val d = vm.doubts.getOrNull(vm.now); val p = d?.let { vm.ready[it.page] }; var fixing by remember(d) { mutableStateOf(false) }
    ScreenHead(stringResource(R.string.review), if (d != null) stringResource(R.string.paper_of, Format.number(vm.now + 1), Format.number(vm.doubts.size)) else Format.plural(c, R.plurals.doubts_count, vm.ready.values.sumOf { it.doubts().size }), if (d != null) stringResource(R.string.review_hint) else "", back = { vm.leaveReview() }, backLabel = stringResource(R.string.back))
    if (d == null || p == null) { Empty(stringResource(if (vm.doubts.isEmpty()) R.string.review_none else R.string.review_done), stringResource(R.string.review_done_text), Modifier.weight(1f)); MainButton(stringResource(R.string.create_doc), Modifier.fillMaxWidth().padding(16.dp), Icons.docs, enabled = !vm.busy, click = create); return }
    val line = p.lines!![d.line]
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.review_strip), color = tones.mute, style = Type.small)
        vm.strip?.let { Image(it.asImageBitmap(), stringResource(R.string.review_strip), Modifier.fillMaxWidth().heightIn(max = 130.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, tones.line, RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) }
        Card(Modifier.fillMaxWidth()) { Text(buildAnnotatedString { line.order.forEachIndexed { n, w -> if (n > 0) append(' '); val t = p.cleanText(d.line, w); if (w == d.word) withStyle(androidx.compose.ui.text.SpanStyle(background = YELLOW, color = Color(0xFF231A26))) { append(t) } else append(t) } }, Modifier.padding(16.dp).fillMaxWidth(), color = tones.ink, style = Type.body.copy(fontFamily = Amiri, fontSize = 21.sp, lineHeight = 40.sp, textDirection = TextDirection.Content, textAlign = TextAlign.Center)) }
    }
    if (fixing) { val now = p.cleanText(d.line, d.word); var v by remember(d) { mutableStateOf(TextFieldValue(now, TextRange(0, now.length))) }; val focus = remember { FocusRequester() }; LaunchedEffect(d) { runCatching { focus.requestFocus() } }; val hint = stringResource(R.string.new_word)
        Row(Modifier.fillMaxWidth().background(tones.surface).padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { IconBtn(Icons.close, stringResource(R.string.close_word), size = 18.dp) { fixing = false }
            BasicTextField(v, { if (it.text.length <= 200) v = it.copy(text = it.text.replace('\n', ' ')) }, Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, tones.primary, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 14.dp).focusRequester(focus).semantics { contentDescription = hint }, singleLine = true, textStyle = Type.item.copy(color = tones.ink, textDirection = TextDirection.Content, fontSize = 17.sp), cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { vm.settle(v.text) }))
            MainButton(stringResource(R.string.save), enabled = !vm.busy) { vm.settle(v.text) } } }
    else Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) { val big = LocalDensity.current.fontScale > 1.3f   // ثلاثة أزرار بخط كبير لا يسعها سطر
        QuietButton(stringResource(R.string.create_doc), Modifier.fillMaxWidth(), Icons.docs) { if (!vm.busy) create() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.review_next), Modifier.weight(1f)) { if (!vm.busy) vm.move(1) }; QuietButton(stringResource(R.string.review_fix), Modifier.weight(1f), Icons.pen) { fixing = true }; if (!big) MainButton(stringResource(R.string.review_ok), Modifier.weight(1f), Icons.check, enabled = !vm.busy) { vm.settle(null) } }
        if (big) MainButton(stringResource(R.string.review_ok), Modifier.fillMaxWidth(), Icons.check, enabled = !vm.busy) { vm.settle(null) } }
}
