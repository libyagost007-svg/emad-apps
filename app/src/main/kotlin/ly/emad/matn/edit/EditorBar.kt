package ly.emad.matn.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ly.emad.matn.FontFiles
import ly.emad.matn.Prefs
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.Format
import ly.emad.matn.R
import ly.emad.matn.editor.Current
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.model.Align
import ly.emad.matn.model.Direction
import ly.emad.matn.model.Document
import ly.emad.matn.model.Face
import ly.emad.matn.model.Ink
import ly.emad.matn.model.ListKind
import ly.emad.matn.model.Look
import ly.emad.matn.model.Mark
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.Label
import ly.emad.matn.ui.Sheet
import ly.emad.matn.ui.SheetRow
import ly.emad.matn.ui.SheetTitle
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.tones

enum class Panel { FONT, COLOUR, PARA }

/**
 * شريط واحد أسفل المستند. وهو يكتب: تراجع وإعادة وخط وفقرة وبحث وخيارات. ومع التحديد: أدوات التنسيق.
 * على الشاشة الواسعة تظهر كلها معًا. [slim] أيقونات بلا أسماء للهاتف بالعرض.
 */
@Composable fun EditorBar(e: EditorEngine, panel: Panel?, wide: Boolean, slim: Boolean, open: (Panel) -> Unit, find: () -> Unit, options: () -> Unit, lead: @Composable () -> Unit = {}) {
    val now by remember(e) { derivedStateOf { e.version.intValue; e.current() } }; val undo by remember(e) { derivedStateOf { e.version.intValue; e.canUndo } }; val redo by remember(e) { derivedStateOf { e.version.intValue; e.canRedo } }
    val picked by remember(e) { derivedStateOf { e.version.intValue; e.hasSelection } }
    Column { Rule()
        Row(Modifier.fillMaxWidth().background(tones.surface).padding(horizontal = 4.dp, vertical = if (slim) 0.dp else 3.dp), Arrangement.Center, Alignment.CenterVertically) {
            lead()
            Act(Icons.undo, R.string.undo, slim, undo) { e.undo() }
            if (wide || !picked) Act(Icons.redo, R.string.redo, slim, redo) { e.redo() }
            if (wide || picked) {
                Toggle(R.string.bold, now.bold, slim, !now.headings, Modifier.weight(1f), TextStyle(fontWeight = FontWeight.Bold)) { e.bold(it) }
                Toggle(R.string.italic, now.italic, slim, true, Modifier.weight(1f), TextStyle(fontStyle = FontStyle.Italic)) { e.italic(it) }
                Toggle(R.string.underline, now.underline, slim, true, Modifier.weight(1f), TextStyle(textDecoration = TextDecoration.Underline)) { e.underline(it) }
                Act(Icons.drop, R.string.colour, slim, on = panel == Panel.COLOUR) { open(Panel.COLOUR) }
            }
            Act(Icons.font, R.string.font, slim, on = panel == Panel.FONT) { open(Panel.FONT) }; Act(Icons.lines, R.string.para, slim, on = panel == Panel.PARA) { open(Panel.PARA) }
            if (wide || !picked) { Act(Icons.search, R.string.find, slim, click = find); Act(Icons.more, R.string.options, slim, click = options) }
        }
    }
}
@Composable private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
@Composable private fun RowScope.Act(icon: ImageVector, text: Int, slim: Boolean, enabled: Boolean = true, on: Boolean = false, click: () -> Unit) = Column(
    Modifier.weight(1f).widthIn(max = 96.dp).heightIn(min = if (slim) 48.dp else 54.dp).clip(RoundedCornerShape(14.dp)).background(if (on) tones.soft else Color.Transparent).clickable(enabled, role = Role.Button, onClick = click).alpha(if (enabled) 1f else .38f).padding(vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    val c = if (on) tones.primary else tones.ink; Icon(icon, if (slim) stringResource(text) else null, Modifier.size(22.dp), c); if (!slim) Label(stringResource(text), if (on) tones.primary else tones.mute, Type.tiny)
}
/** زر يحمل حرفًا بالشكل الذي يصنعه. */
@Composable private fun Toggle(text: Int, on: Boolean, slim: Boolean, enabled: Boolean, modifier: Modifier, shape: TextStyle, change: (Boolean) -> Unit) = Column(
    modifier.widthIn(max = 96.dp).heightIn(min = if (slim) 48.dp else 54.dp).clip(RoundedCornerShape(14.dp)).background(if (on) tones.soft else Color.Transparent).toggleable(on, enabled, Role.Checkbox) { change(it) }.alpha(if (enabled) 1f else .5f).padding(vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    val name = stringResource(text); val c = if (on) tones.primary else tones.ink
    val fixed = LocalDensity.current.density
    Box(Modifier.height(if (slim) 30.dp else 24.dp).then(if (slim) Modifier.semantics { contentDescription = name } else Modifier), Alignment.Center) { CompositionLocalProvider(LocalDensity provides Density(fixed, 1f)) { Text(stringResource(R.string.glyph), Modifier.wrapContentHeight(unbounded = true).offset(y = (-3).dp).clearAndSetSemantics { }, color = c, style = Type.item.merge(TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 30.sp)).merge(shape), maxLines = 1, overflow = TextOverflow.Visible) } }
    if (!slim) Label(name, if (on) tones.primary else tones.mute, Type.tiny)
}

/** اللوحة تحل محل لوحة المفاتيح ولا تغطي المستند، فيُرى التغيير فيه مباشرة. [max] أعلى ارتفاع، وما زاد يُمرَّر داخلها. */
@Composable fun PanelView(e: EditorEngine, panel: Panel, two: Boolean, max: Dp, prefs: Prefs, brush: () -> Unit, fonts: (FontTab) -> Unit) {
    val now by remember(e) { derivedStateOf { e.version.intValue; e.current() } }; val name = stringResource(when (panel) { Panel.FONT -> R.string.font; Panel.COLOUR -> R.string.colour; Panel.PARA -> R.string.para })
    Column(Modifier.fillMaxWidth().heightIn(max = max).background(tones.back).semantics { paneTitle = name }) { Rule()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = if (gap < 8.dp) 4.dp else 8.dp, bottom = if (gap < 8.dp) 4.dp else 10.dp), Arrangement.spacedBy(gap)) {
            when (panel) {
                Panel.FONT -> { Pair(two, { Faces(e, now, prefs, fonts) }, { Sizes(e, now) }); Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(3f)) { Letters(e, now) }; Tool(Icons.brush, R.string.copy_format, Modifier.weight(1.7f), brush); Tool(Icons.clear, R.string.clear_format, Modifier.weight(1.7f)) { e.clearFormat() } } }
                Panel.COLOUR -> Pair(two, { Inks(e, now) }, { Marks(e, now) })
                Panel.PARA -> { Pair(two, { Looks(e, now) }, { Aligns(e, now) }); Pair(two, { Pair(true, { Lists(e, now) }, { Indents(e, now) }) }, { Spacing(e, now) }); Directions(e, now) }
            }
        }
    }
}
@Composable private fun Pair(two: Boolean, a: @Composable () -> Unit, b: @Composable () -> Unit, always: Boolean = false) = if (two || always) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) { Box(Modifier.weight(1f)) { a() }; Box(Modifier.weight(1f)) { b() } } else Column(verticalArrangement = Arrangement.spacedBy(gap)) { a(); b() }
/** الشاشة القصيرة تضم الصفوف قليلًا، فتظهر اللوحة كلها دون تمرير. */
private val gap: Dp @Composable get() = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700) 4.dp else 8.dp
@Composable private fun Group(title: Int, extra: String = "", content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(stringResource(title) + extra, Modifier.semantics { heading() }, color = tones.mute, style = Type.tiny, maxLines = 1); content() }

private class Pick(val on: Boolean, val label: String, val icon: ImageVector? = null, val enabled: Boolean = true, val font: FontFamily? = null, val click: () -> Unit)
/** صف خيارات. [one] واحد منها فقط، وإلا فكل زر وحده. */
@Composable private fun Picks(items: List<Pick>, one: Boolean = true, toggles: Boolean = false) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tones.surface).border(1.dp, tones.line, RoundedCornerShape(14.dp)).padding(2.dp).then(if (one) Modifier.selectableGroup() else Modifier), Arrangement.spacedBy(2.dp)) {
    for (i in items) { val m = Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (i.on) tones.primary else Color.Transparent)
        Box((if (one) m.selectable(i.on, i.enabled, Role.RadioButton, onClick = i.click) else if (toggles) m.toggleable(i.on, i.enabled, Role.Checkbox) { i.click() } else m.clickable(i.enabled, role = Role.Button, onClick = i.click)).alpha(if (i.enabled) 1f else .38f).padding(horizontal = 2.dp), Alignment.Center) {
            val c = if (i.on) tones.onPrimary else tones.ink
            if (i.icon != null) Icon(i.icon, i.label, Modifier.size(22.dp), c) else Label(i.label, c, Type.small.copy(fontWeight = if (i.on) FontWeight.Bold else FontWeight.Normal, fontFamily = i.font ?: Type.small.fontFamily))
        } }
}

/** خط للعربي وخط للإنجليزي. في كل صف آخر ما استُعمل، وزر يفتح القائمة كلها. خط الكلام المحدد ظاهر دائمًا في صفه. */
@Composable private fun Faces(e: EditorEngine, now: Current, prefs: Prefs, all: (FontTab) -> Unit) {
    val c = LocalContext.current; val files = remember { OwnFontFiles.of(c) }; val own by files.all.collectAsStateWithLifecycle(); val recent by prefs.recent.collectAsStateWithLifecycle(); val ui = c.resources.configuration.locales[0].language == "ar"
    fun known(f: Face) = f in Face.entries || Catalog.of(f) != null || own.any { it.face === f && !it.gone }
    fun quick(used: List<Face>, first: List<Face>, n: Int, current: Face?): List<Face> { val l = (used + first).distinct().filter(::known).take(n); return if (current == null || current in l) l else l.dropLast(1) + current }
    @Composable fun pick(f: Face, on: Boolean, click: () -> Unit): Pick { val t = remember(f, own) { FontFamily(FontFiles.face(c, f, false)) }; return Pick(on, files.label(f, ui).removePrefix("IBM ").removeSuffix(" Arabic"), font = t, click = click) }
    val arabic = now.fmt.face ?: Face.AMIRI; val latin = now.fmt.latin
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        // «أميري» خط المستند نفسه، فاختياره يزيل ما غيّره
        Group(R.string.font_arabic) { Picks(quick(recent.first, listOf(Face.AMIRI, Face.PLEX, Face.CAIRO), 3, arabic.takeIf { now.sameFace }).map { f -> pick(f, now.sameFace && arabic === f) { prefs.used(f, false); e.format { it.copy(face = f.takeIf { x -> x !== Face.AMIRI }) } } } + Pick(false, stringResource(R.string.fonts_all)) { all(FontTab.ARABIC) }) }
        Group(R.string.font_latin) { Picks(listOf(Pick(now.sameLatin && latin == null, stringResource(R.string.font_auto)) { e.format { it.copy(latin = null) } }) + quick(recent.second, LATIN, 2, latin.takeIf { now.sameLatin }).map { f -> pick(f, now.sameLatin && latin === f) { prefs.used(f, true); e.format { it.copy(latin = f) } } } + Pick(false, stringResource(R.string.fonts_all)) { all(FontTab.LATIN) }) }
    }
}
private val LATIN = listOf("tinos", "arimo").map { Face.of(it)!! }
private val SIZES = listOf(10, 12, 14, 16, 18, 22, 28, 36)
@Composable private fun Sizes(e: EditorEngine, now: Current) = Group(R.string.font_size, if (now.sameSize && now.size !in SIZES) " · ${Format.number(now.size)}" else "") {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (row in SIZES.chunked(4)) Picks(row.map { n -> Pick(now.sameSize && now.size == n, Format.number(n)) { e.format { it.copy(size = n) } } }) }
}
@Composable private fun Letters(e: EditorEngine, now: Current) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
    Toggle(R.string.bold, now.bold, false, !now.headings, Modifier.weight(1f), TextStyle(fontWeight = FontWeight.Bold)) { e.bold(it) }
    Toggle(R.string.italic, now.italic, false, true, Modifier.weight(1f), TextStyle(fontStyle = FontStyle.Italic)) { e.italic(it) }
    Toggle(R.string.underline, now.underline, false, true, Modifier.weight(1f), TextStyle(textDecoration = TextDecoration.Underline)) { e.underline(it) }
}
@Composable private fun Tool(icon: ImageVector, text: Int, modifier: Modifier, click: () -> Unit) = Column(modifier.heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = click).padding(vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) { Box(Modifier.height(24.dp), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tones.primary) }; Label(stringResource(text), tones.ink, Type.tiny) }
/** السطور متساوية مع كل رقم. «تلقائي» كما كان: كل سطر بارتفاع حروفه. */
@Composable private fun Spacing(e: EditorEngine, now: Current) = Group(R.string.line_spacing) { Picks(ly.emad.matn.model.ParaStyle.LINES.map { n -> Pick(now.sameLine && now.style.line == n, if (n == 0) stringResource(R.string.dir_auto) else String.format(java.util.Locale.US, "%.2f", n / 100f).trimEnd('0').trimEnd('.')) { e.paragraph { it.copy(line = n) } } }) }

/** التنسيق المنسوخ وزراه، فوق شريط الأدوات ما دام المستخدم يطبّقه على كلمات. */
@Composable fun BrushStrip(f: ly.emad.matn.model.Fmt, apply: () -> Unit, end: () -> Unit) { val c = LocalContext.current; val dark = tones.dark; val name = stringResource(R.string.copy_format)
    Column(Modifier.semantics { paneTitle = name }) { Rule()
        Row(Modifier.fillMaxWidth().background(tones.soft).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val face = remember(f) { FontFamily(FontFiles.face(c, f.face ?: Face.AMIRI, f.bold)) }; val sample = stringResource(R.string.glyph)
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(f.mark?.let { Color(if (dark) it.dark else it.light) } ?: tones.surface).clearAndSetSemantics { }, Alignment.Center) { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) { Text(sample, Modifier.wrapContentHeight(unbounded = true), color = f.ink?.let { Color(if (dark) it.dark else it.light) } ?: tones.ink, style = TextStyle(fontFamily = face, fontSize = f.size.coerceIn(13, 26).sp, fontStyle = if (f.italic) FontStyle.Italic else FontStyle.Normal, textDecoration = if (f.underline) TextDecoration.Underline else TextDecoration.None), maxLines = 1, overflow = TextOverflow.Visible) } }
            Text(stringResource(R.string.brush_hint), Modifier.weight(1f), color = tones.ink, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Small(stringResource(R.string.brush_apply), true, true, apply); Small(stringResource(R.string.brush_end), false, true, end)
        }
    }
}
@Composable private fun Small(text: String, main: Boolean, enabled: Boolean, click: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).widthIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).then(if (main) Modifier.background(if (enabled) tones.primary else tones.line) else Modifier.background(tones.surface).border(1.dp, tones.line, RoundedCornerShape(14.dp))).clickable(enabled, role = Role.Button, onClick = click).padding(horizontal = 12.dp), Alignment.Center) { Label(text, if (!enabled) tones.mute else if (main) tones.onPrimary else tones.ink, Type.small.copy(fontWeight = FontWeight.Bold)) }

/** أربعة ألوان في الصف حتى يبقى كل زر بعرض الإصبع على أصغر هاتف. */
@Composable private fun Dots(items: List<Triple<Color?, Int, Boolean>>, pick: (Int) -> Unit) = Column(Modifier.fillMaxWidth().selectableGroup()) { val across = if (items.size > 6) 4 else items.size
    items.withIndex().chunked(across).forEach { row -> Row(Modifier.fillMaxWidth()) { row.forEach { (i, item) -> val (c, name, on) = item; val t = stringResource(name)
        Box(Modifier.weight(1f).height(48.dp).selectable(on, role = Role.RadioButton) { pick(i) }.semantics { contentDescription = t }, Alignment.Center) {
            Box(Modifier.size(38.dp).clip(CircleShape).border(2.dp, if (on) tones.primary else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).then(if (c != null) Modifier.background(c).border(1.dp, tones.line, CircleShape) else Modifier), Alignment.Center) { if (c == null) Icon(Icons.none, null, Modifier.size(26.dp), tones.mute) }
        } } } }
}
@Composable private fun Inks(e: EditorEngine, now: Current) = Group(R.string.text_colour) {
    val names = listOf(R.string.colour_red, R.string.colour_orange, R.string.colour_green, R.string.colour_teal, R.string.colour_blue, R.string.colour_purple, R.string.colour_pink); val dark = tones.dark
    Dots(listOf(Triple<Color?, Int, Boolean>(tones.ink, R.string.colour_auto, now.sameInk && now.fmt.ink == null)) + Ink.entries.map { Triple(Color(if (dark) it.dark else it.light), names[it.ordinal], now.sameInk && now.fmt.ink == it) }) { i -> e.format { it.copy(ink = if (i == 0) null else Ink.entries[i - 1]) } }
}
@Composable private fun Marks(e: EditorEngine, now: Current) = Group(R.string.highlight) {
    val names = listOf(R.string.colour_yellow, R.string.colour_green, R.string.colour_blue, R.string.colour_pink, R.string.colour_purple); val dark = tones.dark
    Dots(listOf(Triple<Color?, Int, Boolean>(null, R.string.mark_none, now.sameMark && now.fmt.mark == null)) + Mark.entries.map { Triple(Color(if (dark) it.dark else it.light), names[it.ordinal], now.sameMark && now.fmt.mark == it) }) { i -> e.format { it.copy(mark = if (i == 0) null else Mark.entries[i - 1]) } }
}
@Composable private fun Looks(e: EditorEngine, now: Current) = Group(R.string.look) { Picks(listOf(Look.BODY to R.string.look_body, Look.HEADING to R.string.look_heading, Look.TITLE to R.string.look_title).map { (l, t) -> Pick(now.sameLook && now.style.look == l, stringResource(t)) { e.paragraph { it.copy(look = l) } } }) }
/** ترتيب الأزرار ثابت كمكانها في الصفحة: اليمين يمينًا واليسار يسارًا في اللغتين. */
@Composable private fun Aligns(e: EditorEngine, now: Current) = Group(R.string.align) {
    val at = when (now.style.align) { Align.START -> if (now.rtl) Align.RIGHT else Align.LEFT; else -> now.style.align }; val all = listOf(Triple(Align.RIGHT, R.string.align_right, Icons.alignRight), Triple(Align.CENTER, R.string.align_center, Icons.alignCenter), Triple(Align.LEFT, R.string.align_left, Icons.alignLeft))
    Picks((if (LocalLayoutDirection.current == LayoutDirection.Rtl) all else all.reversed()).plus(Triple(Align.JUSTIFY, R.string.align_justify, Icons.justify)).map { (a, t, i) -> Pick(now.sameAlign && at == a, stringResource(t), i) { e.align(a) } })
}
@Composable private fun Lists(e: EditorEngine, now: Current) = Group(R.string.list) { val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Picks(listOf(Triple(ListKind.BULLET, R.string.list_bullet, Icons.bullets), Triple(ListKind.NUMBER, R.string.list_number, if (rtl) Icons.numbersRtl else Icons.numbersLtr)).map { (k, t, i) -> Pick(now.sameList && now.style.list == k, stringResource(t), i) { e.list(k) } }, one = false, toggles = true) }
@Composable private fun Indents(e: EditorEngine, now: Current) = Group(R.string.indent) { Picks(listOf(Pick(false, stringResource(R.string.indent_less), Icons.outdent, now.canOutdent) { e.indent(-1) }, Pick(false, stringResource(R.string.indent_more), Icons.indent, now.canIndent) { e.indent(1) }), one = false) }
@Composable private fun Directions(e: EditorEngine, now: Current) = Group(R.string.direction) { Picks(listOf(Direction.AUTO to R.string.dir_auto, Direction.RTL to R.string.dir_rtl, Direction.LTR to R.string.dir_ltr).map { (d, t) -> Pick(now.sameDirection && now.style.direction == d, stringResource(t)) { e.paragraph { it.copy(direction = d) } } }) }

/** شريط البحث داخل المستند، مكان شريط الأدوات. */
@Composable fun FindBar(s: FindState, slim: Boolean, search: (String) -> Unit, step: (Int) -> Unit, how: (Boolean?, Boolean?, Boolean?) -> Unit, one: (String) -> Unit, all: (String) -> Unit, close: () -> Unit) = Column { Rule()
    val focus = remember { FocusRequester() }; var v by remember { mutableStateOf(TextFieldValue(s.query, TextRange(0, s.query.length))) }
    Row(Modifier.fillMaxWidth().background(tones.surface).padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(tones.back).border(1.dp, tones.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val hint = stringResource(R.string.find_hint)
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (v.text.isEmpty()) Text(hint, Modifier.clearAndSetSemantics { }, color = tones.mute, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(v, { if (it.text.length <= 200) { val was = v.text; v = it.copy(text = it.text.replace('\n', ' ')); if (v.text != was) search(v.text) } }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint }, textStyle = Type.body.copy(color = tones.ink, textDirection = TextDirection.Content, textAlign = TextAlign.Start), singleLine = true,
                    cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { step(1) }))
            }
            if (s.searched) Text(if (s.count == 0) stringResource(R.string.find_none) else stringResource(R.string.find_of, Format.number(s.at + 1), Format.number(s.count) + if (s.more) "+" else ""), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (s.count == 0) tones.error else tones.mute, style = Type.tiny, maxLines = 1)
        }
        IconBtn(Icons.up, stringResource(R.string.find_prev), if (s.count > 0) tones.ink else tones.line, enabled = s.count > 0) { step(-1) }; IconBtn(Icons.down, stringResource(R.string.find_next), if (s.count > 0) tones.ink else tones.line, enabled = s.count > 0) { step(1) }; IconBtn(Icons.close, stringResource(R.string.find_close), tones.ink, click = close)
        if (slim) IconBtn(Icons.swap, stringResource(R.string.replace), if (s.replacing) tones.primary else tones.ink) { how(null, null, !s.replacing) }
    }
    if (!slim) Row(Modifier.fillMaxWidth().background(tones.surface).padding(start = 12.dp, end = 12.dp, bottom = 5.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Chip(stringResource(R.string.replace), s.replacing, Modifier.weight(1f)) { how(null, null, !s.replacing) }; Chip(stringResource(R.string.find_whole), s.whole, Modifier.weight(1f)) { how(null, !s.whole, null) }; Chip(stringResource(R.string.find_exact), s.exact, Modifier.weight(1f)) { how(!s.exact, null, null) }
    }
    if (s.replacing) { var with by rememberSaveable { mutableStateOf("") }; val hint = stringResource(R.string.replace_hint)
        Row(Modifier.fillMaxWidth().background(tones.surface).padding(start = 12.dp, end = 12.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(tones.back).border(1.dp, tones.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), Alignment.CenterStart) {
                if (with.isEmpty()) Text(hint, Modifier.clearAndSetSemantics { }, color = tones.mute, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(with, { if (it.length <= 500) with = it.replace('\n', ' ') }, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = Type.body.copy(color = tones.ink, textDirection = TextDirection.Content, textAlign = TextAlign.Start), singleLine = true, cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { one(with) }))
            }
            Small(stringResource(R.string.replace_one), true, s.count > 0) { one(with) }; Small(stringResource(R.string.replace_all), false, s.count > 0) { all(with) }
        }
        if (s.replaced > 0) Text(Format.plural(LocalContext.current, R.plurals.replaced_places, s.replaced), Modifier.fillMaxWidth().background(tones.surface).padding(start = 16.dp, end = 16.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = tones.ok, style = Type.small)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable private fun Chip(text: String, on: Boolean, modifier: Modifier, click: () -> Unit) = Box(modifier.heightIn(min = 48.dp).padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(if (on) tones.primary else tones.back).border(1.dp, if (on) tones.primary else tones.line, RoundedCornerShape(12.dp)).toggleable(on, role = Role.Checkbox) { click() }.padding(horizontal = 6.dp, vertical = 8.dp), Alignment.Center) { Label(text, if (on) tones.onPrimary else tones.ink, Type.small) }

/** ما يخص المستند كله. */
@Composable fun OptionsSheet(doc: Document?, close: () -> Unit, name: () -> Unit, favorite: (Boolean) -> Unit, share: () -> Unit, copy: () -> Unit, trail: () -> Unit, delete: () -> Unit) = Sheet(close) {
    val on = doc?.favorite == true; fun go(f: () -> Unit) { close(); f() }
    SheetTitle(stringResource(R.string.more)); SheetRow(Icons.pen, stringResource(R.string.rename)) { go(name) }; SheetRow(if (on) Icons.starFull else Icons.star, stringResource(if (on) R.string.fav_remove else R.string.fav_add)) { go { favorite(!on) } }
    SheetRow(Icons.share, stringResource(R.string.share)) { go(share) }; SheetRow(Icons.copy, stringResource(R.string.duplicate)) { go(copy) }; SheetRow(Icons.history, stringResource(R.string.trail)) { go(trail) }; SheetRow(Icons.trash, stringResource(R.string.delete), danger = true) { go(delete) }
}
