package ly.emad.matn.edit

import android.content.ActivityNotFoundException
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.emad.matn.FontFiles
import ly.emad.matn.Format
import ly.emad.matn.Prefs
import ly.emad.matn.R
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.fonts.OwnFont
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.fonts.Picked
import ly.emad.matn.model.Arabic
import ly.emad.matn.model.Face
import ly.emad.matn.ui.Banner
import ly.emad.matn.ui.Confirm
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.MainButton
import ly.emad.matn.ui.QuietButton
import ly.emad.matn.ui.Segments
import ly.emad.matn.ui.Sheet
import ly.emad.matn.ui.SheetTitle
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.tones

enum class FontTab { ARABIC, LATIN, OWN }

/** اسم الخط كما يظهر في اللوحة والقائمة. خط لا نعرف اسمه يظهر رمزه. */
fun OwnFontFiles.label(f: Face, arabicUi: Boolean): String = Catalog.of(f)?.let { if (arabicUi && !it.latin) it.arabicName else it.englishName } ?: of(f)?.name ?: f.code

/** اسم بلغة أخرى وسط السطر يبقى قطعة واحدة، فلا تختلط أجزاؤه بما بعده. */
private fun apart(s: String) = "\u2068$s\u2069"
private class Line(val face: Face?, val name: String, val note: String, val own: OwnFont? = null, val keys: String = name)
private class Part(val title: String, val lines: List<Line>)

/** كل الخطوط، وكل اسم مكتوب بخطه. البيانات فوق والتحكم تحت. اختيار خط يطبّقه ويرجع إلى المستند. */
@Composable fun FontsScreen(start: FontTab, arabic: Face?, latin: Face?, prefs: Prefs, count: suspend (Face) -> Int, say: (Int) -> Unit, pick: (Face?, Boolean) -> Unit, close: () -> Unit) {
    val c = LocalContext.current; val files = remember { OwnFontFiles.of(c) }; val all by files.all.collectAsStateWithLifecycle(); val stars by prefs.stars.collectAsStateWithLifecycle(); val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(start) }; var query by rememberSaveable { mutableStateOf("") }; var asked by remember { mutableStateOf<OwnFont?>(null) }; var uses by remember { mutableIntStateOf(0) }; val adder = rememberFontAdder(say) { f -> prefs.used(f.face, !f.arabic); pick(f.face, !f.arabic); close() }
    val own = all.filter { !it.gone }; val r = c.resources; val ui = r.configuration.locales[0].language == "ar"; val name = stringResource(R.string.fonts)
    fun leave() { if (query.isNotEmpty()) query = "" else close() }
    BackHandler { leave() }
    val kinds = remember(ui) { r.getStringArray(R.array.fonts_arabic_kinds) to r.getStringArray(R.array.fonts_latin_kinds) }
    fun ownLine(o: OwnFont) = Line(o.face, o.name, listOf(r.getString(if (o.arabic && o.latin) R.string.font_both else if (o.arabic) R.string.font_only_arabic else R.string.font_only_latin), Format.bytes(c, o.size)).joinToString(" · "), o)
    val parts = remember(tab, query, stars, all, ui) {
        val key = Arabic.key(query.trim()); fun hit(l: Line) = key.isEmpty() || key in Arabic.key(l.keys)
        val base = if (tab == FontTab.OWN) listOf(Part("", own.map(::ownLine))) else { val lat = tab == FontTab.LATIN; val list = if (lat) Catalog.latin else Catalog.arabic; val names = if (lat) kinds.second else kinds.first
            fun line(f: ly.emad.matn.fonts.Family) = Line(f.face, if (lat) f.englishName else f.arabicName, f.twin?.let { r.getString(R.string.font_twin, it) } ?: (if (lat) "" else apart(f.englishName) + " · ") + r.getString(if (f.bold) R.string.font_weights else R.string.font_weight), null, f.arabicName + " " + f.englishName + " " + f.twin.orEmpty())
            val mine = own.filter { if (lat) it.latin else it.arabic }.map(::ownLine); val lines = list.map(::line); val auto = if (lat) listOf(Part("", listOf(Line(null, r.getString(R.string.font_auto), r.getString(R.string.font_auto_note))))) else emptyList()
            auto + Part(r.getString(R.string.tab_fav), (mine + lines).filter { it.face in stars }) + Part(r.getString(R.string.fonts_own), mine.filter { it.face !in stars }) + names.mapIndexed { g, t -> Part(t, list.filter { it.group == g }.map(::line).filter { it.face !in stars }) } }
        base.map { p -> Part(p.title, p.lines.filter(::hit)) }.filter { it.lines.isNotEmpty() }
    }
    Column(Modifier.fillMaxSize().background(tones.back).semantics { paneTitle = name }) {
        Column(Modifier.fillMaxWidth().background(tones.surface).padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Icons.back, stringResource(R.string.back), tones.ink) { leave() }; Text(name, Modifier.padding(horizontal = 4.dp).semantics { heading() }, color = tones.ink, style = Type.title) }
            Banner(stringResource(R.string.fonts_count_arabic, Format.number(Catalog.arabic.size)), stringResource(R.string.fonts_count_latin, Format.number(Catalog.latin.size)), stringResource(R.string.fonts_count_own, Format.number(own.size)), plain = true, modifier = Modifier.padding(horizontal = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
        val at = rememberLazyListState(); LaunchedEffect(tab, query) { at.scrollToItem(0) }
        if (parts.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(stringResource(if (query.isNotBlank()) R.string.fonts_none else R.string.fonts_own_empty), color = tones.ink, style = Type.title, textAlign = TextAlign.Center); Text(stringResource(if (query.isNotBlank()) R.string.fonts_none_text else R.string.fonts_own_empty_text), Modifier.padding(top = 6.dp), color = tones.mute, style = Type.body, textAlign = TextAlign.Center)
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth().widthIn(max = 720.dp).align(Alignment.CenterHorizontally), at, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (p in parts) {
                if (p.title.isNotEmpty()) item("h-" + p.title, "head") { Text(p.title, Modifier.padding(start = 6.dp, top = 6.dp).semantics { heading() }, color = tones.primary, style = Type.small.copy(fontWeight = Type.button.fontWeight)) }
                items(p.lines, { it.face?.code ?: "auto" }, { "font" }) { l ->
                    val on = when (tab) { FontTab.LATIN -> l.face === latin; FontTab.ARABIC -> l.face === (arabic ?: Face.AMIRI); FontTab.OWN -> l.face != null && (l.face === arabic || l.face === latin) }
                    FontRow(l, on, l.face != null && l.face in stars, { f, s -> prefs.star(f, s) }, if (tab == FontTab.OWN && l.own != null) ({ scope.launch { uses = count(l.own.face); asked = l.own } }) else null) { val lat = tab == FontTab.LATIN || l.own != null && !l.own.arabic; if (l.face != null) prefs.used(l.face, lat); pick(l.face, lat); close() }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(tones.surface)) { Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
            Column(Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                Segments(listOf(FontTab.ARABIC to stringResource(R.string.fonts_arabic), FontTab.LATIN to stringResource(R.string.fonts_latin), FontTab.OWN to stringResource(R.string.fonts_own)), tab) { tab = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val hint = stringResource(R.string.fonts_find)
                    Row(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(tones.back).border(1.dp, tones.line, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.search, null, Modifier.size(20.dp), tones.mute)
                        Box(Modifier.weight(1f), Alignment.CenterStart) { if (query.isEmpty()) Text(hint, Modifier.clearAndSetSemantics { }, color = tones.mute, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicTextField(query, { query = it.take(60).replace('\n', ' ') }, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = Type.body.copy(color = tones.ink, textDirection = TextDirection.Content, textAlign = TextAlign.Start), singleLine = true, cursorBrush = SolidColor(tones.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)) } }
                    MainButton(stringResource(R.string.font_file), icon = Icons.plus) { adder() }
                }
            }
        }
    }
    asked?.let { o -> Confirm(stringResource(R.string.font_drop_title, o.name), if (uses == 0) stringResource(R.string.font_drop_unused) else Format.plural(c, R.plurals.font_drop_used, uses), stringResource(R.string.keep), stringResource(R.string.font_drop), { asked = null }) { asked = null; scope.launch { files.remove(o.face); say(R.string.font_dropped) } } }
}

@Composable private fun FontRow(l: Line, on: Boolean, star: Boolean, mark: (Face, Boolean) -> Unit, drop: (() -> Unit)?, pick: () -> Unit) {
    val c = LocalContext.current; val face by produceState<Typeface?>(null, l.face) { value = l.face?.let { withContext(Dispatchers.Default) { FontFiles.shown(c, it) } } }; val family = remember(face) { face?.let { FontFamily(it) } }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) tones.soft else tones.surface).border(1.dp, if (on) tones.primary else tones.line, RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            // «نستعليق» أعلى من غيره، فالارتفاع يتسع له ولا يُقص
            Text(l.name, color = tones.ink, style = if (family == null) Type.item else Type.item.copy(fontFamily = family, fontSize = 20.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.note, color = tones.mute, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (on) Icon(Icons.check, null, Modifier.padding(horizontal = 6.dp).size(20.dp), tones.primary)
        if (drop != null) IconBtn(Icons.trash, stringResource(R.string.font_drop) + ": " + l.name, tones.error, click = drop)
        if (l.face != null) IconBtn(if (star) Icons.starFull else Icons.star, stringResource(if (star) R.string.font_unstar else R.string.font_star) + ": " + l.name, if (star) tones.gold else tones.mute) { mark(l.face, !star) }
    }
}

/** يختار ملف خط من الهاتف ويفحصه، ثم يعرض شكله قبل أن يضيفه. يعمل من القائمة ومن تنبيه الخط الناقص. */
@Composable fun rememberFontAdder(say: (Int) -> Unit, added: (OwnFont) -> Unit): () -> Unit {
    val c = LocalContext.current; val files = remember { OwnFontFiles.of(c) }; val scope = rememberCoroutineScope(); var got by remember { mutableStateOf<Picked?>(null) }; var busy by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null && !busy) { busy = true; scope.launch { got = files.read(u); busy = false } } }
    // كثير من الهواتف لا تعرف نوع ملفات الخطوط، فتُعرض كل الملفات ويحكم الفحص
    fun ask() { try { open.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { say(R.string.action_failed) } }
    when (val g = got) {
        null -> Unit
        is Picked.Ready -> Sheet({ files.drop(g); got = null }) { val o = g.font; val family = remember(g) { FontFiles.trial(c, g.file)?.let { FontFamily(it) } }
            SheetTitle(stringResource(R.string.font_add_title)); Text(apart(o.name) + " · " + Format.bytes(c, o.size), color = tones.mute, style = Type.small)
            Column(Modifier.padding(vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tones.back).border(1.dp, tones.line, RoundedCornerShape(16.dp)).padding(14.dp)) {
                val s = Type.body.copy(fontFamily = family, fontSize = 22.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)
                if (o.arabic) Text(stringResource(R.string.font_sample_ar), Modifier.fillMaxWidth(), color = tones.ink, style = s.copy(textDirection = TextDirection.Rtl)); if (o.latin) Text(stringResource(R.string.font_sample_en), Modifier.fillMaxWidth(), color = tones.ink, style = s.copy(textDirection = TextDirection.Ltr, fontSize = 19.sp))
            }
            Mark(Icons.check, stringResource(if (o.arabic && o.latin) R.string.font_ok_both else if (o.arabic) R.string.font_ok_arabic else R.string.font_ok_latin), false)
            Mark(Icons.warn, stringResource(if (o.bold) R.string.font_is_bold else R.string.font_no_bold), true); Text(stringResource(R.string.font_stays), Modifier.padding(top = 4.dp), color = tones.mute, style = Type.small)
            Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.cancel), Modifier.weight(1f)) { files.drop(g); got = null }; MainButton(stringResource(R.string.font_add), Modifier.weight(1f), enabled = !busy) { if (!busy) { busy = true; scope.launch { if (files.keep(g)) { got = null; say(R.string.font_added); added(o) } else got = Picked.No(Picked.Why.SPACE, g.fileName, o.size, o.size); busy = false } } } }
        }
        is Picked.No -> Sheet({ got = null }) {
            SheetTitle(stringResource(if (g.why == Picked.Why.SAME) R.string.font_same_title else R.string.font_not_added)); if (g.fileName.isNotEmpty()) Text(apart(g.fileName) + " · " + Format.bytes(c, g.size), color = tones.mute, style = Type.small)
            Text(when (g.why) { Picked.Why.SAME -> stringResource(R.string.font_bad_same, g.name); Picked.Why.SPACE -> stringResource(R.string.font_bad_space, Format.bytes(c, maxOf(g.missing, 1024))); Picked.Why.BIG -> stringResource(R.string.font_bad_big); Picked.Why.TYPE -> stringResource(R.string.font_bad_type)
                Picked.Why.NO_LETTERS -> stringResource(R.string.font_bad_letters); Picked.Why.READ -> stringResource(R.string.font_bad_read); Picked.Why.DAMAGED, Picked.Why.EMPTY -> stringResource(R.string.font_bad_damaged) }, Modifier.padding(top = 10.dp), color = tones.ink, style = Type.body)
            Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) { QuietButton(stringResource(R.string.font_close), Modifier.weight(1f)) { got = null }; MainButton(stringResource(R.string.font_other), Modifier.weight(1f)) { got = null; ask() } }
        }
    }
    return ::ask
}
@Composable private fun Mark(icon: ImageVector, t: String, warn: Boolean) = Row(Modifier.padding(vertical = 3.dp), Arrangement.spacedBy(8.dp)) { Icon(icon, null, Modifier.size(20.dp), if (warn) tones.gold else tones.ok); Text(t, color = tones.ink, style = Type.small) }
