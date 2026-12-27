package ly.emad.matn.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.clearAndSetSemantics
import ly.emad.matn.FontFiles
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.model.Face
import ly.emad.matn.Format
import ly.emad.matn.R
import ly.emad.matn.WritingSize
import ly.emad.matn.editor.ClipResult
import ly.emad.matn.editor.EditorColors
import ly.emad.matn.editor.EditorLabels
import ly.emad.matn.editor.EditorTouch
import ly.emad.matn.editor.EditorView
import ly.emad.matn.model.Limits
import ly.emad.matn.model.SaveError
import ly.emad.matn.model.SaveState
import ly.emad.matn.shareText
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

@OptIn(ExperimentalLayoutApi::class)
@Composable fun EditorScreen(vm: EditorViewModel, size: WritingSize, wide: Boolean, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle(); val doc by vm.document.collectAsStateWithLifecycle(); val saving by vm.saving.collectAsStateWithLifecycle(); val counts by vm.counts.collectAsStateWithLifecycle()
    val context = LocalContext.current; var naming by rememberSaveable { mutableStateOf(false) }; var leaving by rememberSaveable { mutableStateOf(false) }; var gone by remember { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }; var fromKeys by rememberSaveable { mutableStateOf(false) }; var options by rememberSaveable { mutableStateOf(false) }; val find by vm.find.collectAsStateWithLifecycle(); var fontList by rememberSaveable { mutableStateOf<FontTab?>(null) }; var trail by rememberSaveable { mutableStateOf(false) }; val brush by vm.brush.collectAsStateWithLifecycle()
    val keys = WindowInsets.isImeVisible; val keyboard = LocalSoftwareKeyboardController.current; val screen = LocalConfiguration.current; val slim = screen.screenHeightDp < 480 && (keys || panel != null || find != null)
    val touch = remember(vm) { EditorTouch() }; val untitled = stringResource(R.string.untitled); val title = doc?.title?.ifBlank { untitled } ?: untitled
    fun exit() { if (!gone) { gone = true; back() } }
    fun leave() { touch.close(); vm.leave({ exit() }, { leaving = true }) }
    fun share() = vm.share(untitled) { shareText(context, it) }
    fun openPanel(p: Panel) { touch.close(); if (panel == null) fromKeys = keys; if (panel != p) { panel = p; keyboard?.hide() } else { panel = null; if (fromKeys) (state as? EditState.Ready)?.engine?.keyboard() } }
    // الرجوع من الهاتف يغلق أقرب شيء مفتوح: القائمة العائمة، ثم اللوحة، ثم البحث، ثم المستند
    BackHandler { if (touch.close()) Unit else if (panel != null) panel = null else if (brush != null) vm.endBrush() else if (find != null) vm.closeFind() else leave() }
    // النظام يفتح لوحة المفاتيح بنفسه عند عودة النافذة، فتغطي لوحة الخط بعد إضافة خط: تُترك كما هي ما دامت لوحة مفتوحة
    val window = androidx.activity.compose.LocalActivity.current?.window; val quiet = panel != null || fontList != null || trail
    androidx.compose.runtime.SideEffect { (state as? EditState.Ready)?.engine?.quiet = quiet }
    androidx.compose.runtime.DisposableEffect(window, quiet) { fun state(s: Int) = window?.setSoftInputMode(window.attributes.softInputMode and android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv() or s)
        if (quiet) state(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED); onDispose { if (quiet) state(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED) } }
    var asks by remember { mutableIntStateOf(0) }; LaunchedEffect(quiet) { asks = (state as? EditState.Ready)?.engine?.asks ?: 0 }
    LaunchedEffect(keys) { if (keys && panel != null && fontList == null && !trail) { if (((state as? EditState.Ready)?.engine?.asks ?: 0) == asks) keyboard?.hide() else panel = null } }   // لمس النص يعيد لوحة المفاتيح مكان اللوحة
    LaunchedEffect(find != null) { if (find != null) { panel = null; vm.endBrush(); touch.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.hidden() }; LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { (state as? EditState.Ready)?.engine?.paused(panel == null && find == null); vm.leaving() }; LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.visible() }
    LaunchedEffect(doc?.trashedAt) { if (doc?.trashedAt != null) exit() }

    Box(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().background(tones.surface).then(if (fontList != null || trail) Modifier.clearAndSetSemantics { } else Modifier)) {
        // الهاتف بالعرض ومعه لوحة المفاتيح: السطور القليلة الباقية للكتابة، وحالة الحفظ تنتقل إلى الشريط
        if (!slim || state !is EditState.Ready) Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconBtn(Icons.back, stringResource(R.string.back), tones.ink) { leave() }
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(state is EditState.Ready, onClickLabel = stringResource(R.string.rename), role = Role.Button) { naming = true }.padding(horizontal = 4.dp), Alignment.CenterStart) { UserText(title, Type.item, tones.ink, Modifier.fillMaxWidth()) }
                if (state is EditState.Ready) SaveChip(saving)
            }
            if (state is EditState.Ready) Banner(Format.plural(context, R.plurals.words_count, counts.words), Format.plural(context, R.plurals.chars_count, counts.chars), plain = true, modifier = Modifier.padding(horizontal = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
        when (val s = state) {
            EditState.Loading -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Text(stringResource(R.string.loading), color = tones.mute, style = Type.body) }
            EditState.Missing -> Empty(stringResource(R.string.missing_title), stringResource(R.string.missing_text), Modifier.weight(1f))
            is EditState.Broken -> { Empty(stringResource(R.string.broken_title), stringResource(R.string.action_failed) + "\n" + s.code, Modifier.weight(1f)); MainButton(stringResource(R.string.retry), Modifier.fillMaxWidth().padding(16.dp)) { vm.open() } }
            is EditState.Ready -> {
                val own = remember { OwnFontFiles.of(context) }; val revision by own.revision.collectAsStateWithLifecycle(); val fonts = remember(revision) { FontFiles.forDocument(context, revision) }
                var lost by remember(s.engine, revision) { mutableStateOf(s.engine.ownFaces().filter { own.file(it) == null }) }; val addFont = rememberFontAdder(vm::say) { }
                (saving as? SaveState.Failed)?.let { Failure(it.reason, { vm.retry() }, { share() }) }
                Box(Modifier.weight(1f).fillMaxWidth().background(if (wide) tones.back else tones.surface), Alignment.TopCenter) {
                    EditorView(s.engine, fonts, size.sp.sp, EditorColors(tones.ink, tones.mute, tones.primary, tones.selection, tones.ink, tones.back, tones.found, tones.foundNow, tones.dark),
                        EditorLabels(stringResource(R.string.doc_label), stringResource(R.string.write_here), stringResource(R.string.cut), stringResource(R.string.copy), stringResource(R.string.paste), stringResource(R.string.select_all)), Type.small.copy(fontWeight = Type.button.fontWeight),
                        Modifier.widthIn(max = 760.dp).fillMaxSize().background(tones.surface), touch, if (wide) 36.dp else 20.dp, onClip = { id, r -> when {
                            r == ClipResult.TOO_BIG -> vm.say(R.string.clip_big)
                            r == ClipResult.EMPTY && id == android.R.id.paste -> vm.say(R.string.clip_empty)
                        } })
                }
                // خط حُذف ملفه: النص باقٍ بخط المستند، واسم الخط محفوظ حتى يعود ملفه
                if (lost.isNotEmpty() && !keys && panel == null && find == null) LostFont(lost.joinToString("، ") { own.of(it)?.name ?: it.code }, { lost = emptyList() }, addFont)
                val f = find; val width = LocalWindowInfo.current.containerDpSize.width
                brush?.let { b -> if (f == null) BrushStrip(b, { vm.applyFormat() }) { vm.endBrush() } }
                if (f != null) FindBar(f, slim || f.replacing && screen.screenHeightDp < 700, { vm.search(it) }, { vm.step(it) }, vm::findHow, { vm.replaceOne(it) }, { vm.replaceAll(it) }, { vm.closeFind() })
                else EditorBar(s.engine, panel, wide || width >= 600.dp, slim, ::openPanel, { vm.openFind() }, { options = true }) { if (slim) Box(Modifier.padding(horizontal = 4.dp)) { SaveChip(saving) } }
                panel?.let { PanelView(s.engine, it, wide || width >= 560.dp, (screen.screenHeightDp * .55f).dp, vm.prefs, { vm.copyFormat(); panel = null }) { t -> fontList = t } }
            }
        }
    }
    val e = (state as? EditState.Ready)?.engine; val tab = fontList
    if (e != null && tab != null) { val now by remember(e) { derivedStateOf { e.version.intValue; e.current() } }
        FontsScreen(tab, now.fmt.face, now.fmt.latin, vm.prefs, vm::countWithFont, vm::say, { f, latin -> e.format { if (latin) it.copy(latin = f) else it.copy(face = f.takeIf { x -> x !== Face.AMIRI }) } }) { keyboard?.hide(); fontList = null } }
    if (e != null && trail) ly.emad.matn.trail.TrailScreen(vm.id, title, vm.repo, { vm.flush() }, { vm.restoreTo(it) { trail = false } }) { trail = false }
    }
    if (options) OptionsSheet(doc, { options = false }, { naming = true }, { vm.favorite(it) }, { share() }, context.getString(R.string.copy_of, title).let { t -> { vm.duplicate(t) } }, { touch.close(); panel = null; keyboard?.hide(); trail = true }, { vm.trash() })
    if (naming) RenameSheet(doc?.takeIf { !it.autoTitle }?.title ?: "", doc?.title.orEmpty(), { naming = false }) { vm.rename(it); naming = false }
    if (leaving) Confirm(stringResource(R.string.leave_title), stringResource(R.string.leave_text), stringResource(R.string.leave_stay), stringResource(R.string.leave_go), { leaving = false }) { leaving = false; exit() }
}

@Composable private fun LostFont(names: String, stay: () -> Unit, add: () -> Unit) = Column(Modifier.fillMaxWidth().background(tones.soft).padding(horizontal = 16.dp, vertical = 10.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.warn, null, Modifier.size(22.dp), tones.gold); Column { Text(stringResource(R.string.font_lost, names), color = tones.ink, style = Type.item); Text(stringResource(R.string.font_lost_text), color = tones.mute, style = Type.small) } }
    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { QuietButton(stringResource(R.string.font_lost_stay), Modifier.weight(1f), click = stay); MainButton(stringResource(R.string.font_lost_add), Modifier.weight(1f), click = add) }
}
/** حالة الحفظ بكلمة وأيقونة، لا بلون فقط. */
@Composable private fun SaveChip(s: SaveState) {
    val (text, ink, back) = when (s) { SaveState.Saved -> Triple(R.string.saved, tones.ok, tones.okSoft); SaveState.Saving -> Triple(R.string.saving, tones.mute, tones.soft); is SaveState.Failed -> Triple(R.string.not_saved, tones.error, tones.errorSoft) }
    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(back).padding(horizontal = 10.dp, vertical = 4.dp).semantics { if (s is SaveState.Failed) liveRegion = LiveRegionMode.Assertive }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Icon(if (s == SaveState.Saved) Icons.check else if (s == SaveState.Saving) Icons.dots else Icons.warn, null, Modifier.size(16.dp), ink); Text(stringResource(text), color = ink, style = Type.tiny, maxLines = 1)
    }
}
@Composable private fun Failure(r: SaveError, retry: () -> Unit, share: () -> Unit) = Column(Modifier.fillMaxWidth().background(tones.errorSoft).padding(horizontal = 16.dp, vertical = 12.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.warn, null, Modifier.size(22.dp), tones.error)
        Column { Text(stringResource(if (r == SaveError.NO_SPACE) R.string.no_space else R.string.save_failed), color = tones.ink, style = Type.item); Text(stringResource(if (r == SaveError.NO_SPACE) R.string.no_space_text else R.string.save_failed_text), color = tones.ink, style = Type.small) } }
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { MainButton(stringResource(R.string.retry), Modifier.weight(1f), click = retry); QuietButton(stringResource(R.string.share_copy), Modifier.weight(1f), click = share) }
}

@Composable fun RenameSheet(current: String, auto: String, close: () -> Unit, save: (String) -> Unit) = Sheet(close) {
    var v by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }; val focus = remember { FocusRequester() }
    SheetTitle(stringResource(R.string.rename_title))
    OutlinedTextField(v, { if (it.text.length <= Limits.TITLE_CHARS) v = it.copy(text = it.text.replace('\n', ' ')) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, textStyle = Type.body.copy(textDirection = TextDirection.Content),
        placeholder = { UserText(auto.ifBlank { stringResource(R.string.untitled) }, Type.body, tones.mute) }, supportingText = { Text(stringResource(R.string.rename_hint), style = Type.tiny) }, shape = RoundedCornerShape(14.dp),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save(v.text) }), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = tones.primary, unfocusedBorderColor = tones.line, cursorColor = tones.primary, focusedTextColor = tones.ink, unfocusedTextColor = tones.ink, focusedSupportingTextColor = tones.mute, unfocusedSupportingTextColor = tones.mute))
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.cancel), Modifier.weight(1f), click = close); MainButton(stringResource(R.string.save), Modifier.weight(1f)) { save(v.text) } }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
