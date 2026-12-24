package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.max

@Composable fun PaperScreen(vm: Vm, first: Paper, kind: Kind) {
    var p by remember { mutableStateOf(first) }; var tone by remember { mutableStateOf(Paper.Tone.COLOR) }; var pic by remember { mutableStateOf<Bitmap?>(null) }; var lines by remember { mutableStateOf<List<Line>>(emptyList()) }; var odd by remember { mutableStateOf<List<Int>>(emptyList()) }; val fixes = remember { mutableStateListOf<Fix>() }
    var edit by remember { mutableStateOf<Line?>(null) }; var text by remember { mutableStateOf<String?>(null) }; var saving by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf<File?>(null) }; var guard by remember { mutableStateOf<String?>(null) }; var info by remember { mutableStateOf(if (kind.page) "فُتحت الصورة كمستند: ${kind.why}" else null) }; var ask by remember { mutableStateOf<(() -> Unit)?>(null) }; var compare by remember { mutableStateOf(false) }
    fun show() { pic = p.final(tone, fixes) }
    LaunchedEffect(p) { vm.quiet(); vm.run("تجهيز المستند") { tone = p.best; show() } }; LaunchedEffect(tone) { if (pic != null) { vm.quiet(); vm.run("تجهيز المستند") { show() } } }
    BackHandler { vm.scr = Scr.Home }
    fun read(then: () -> Unit) { val go = { vm.run("قراءة النص · ${vm.mode.say}") { val g = vm.work.read(p.forReading(), vm.mode, p.src.name); lines = g.value.lines; odd = g.value.doubtful; guard = Guard.say(g.value.orders); info = g.note ?: if (lines.isEmpty()) "لم يظهر نص مقروء في هذه الصورة" else null; if (lines.isNotEmpty()) then() } }; if (vm.mode == Mode.GEMINI && !vm.agreed) ask = go else go() }
    Column(Modifier.fillMaxSize()) {
        Top("مستند", pic?.let { "\u2066${it.width} × ${it.height}\u2069" + if (fixes.isNotEmpty()) " · تصحيحات ${fixes.size}" else "" } ?: "", warn = vm.note ?: guard ?: info ?: if (fixes.isNotEmpty()) "تُحفظ هذه الصفحة وعليها عبارة «${Mark.TEXT}»" else null)
        Box(Modifier.weight(1f).fillMaxWidth()) { pic?.let { b -> if (compare) Compare(remember(p) { p.src.view.asImageBitmap() }, b.asImageBitmap(), "الأصل", "بعد", Modifier.fillMaxSize()) else Board(b.asImageBitmap(), Modifier.fillMaxSize(), "المستند", tap = { q -> lines.firstOrNull { val r = RectF(it.box); r.inset(-8f, -8f); r.contains(q.x, q.y) }?.let { edit = it } }) { s -> for ((i, l) in lines.withIndex()) { val r = s.rect(l.box); drawRoundRect(if (i in odd) C.bad else C.jade, Offset(r.left, r.top), Size(r.width(), r.height()), androidx.compose.ui.geometry.CornerRadius(6f), Stroke(2.5f)) } } } }
        Column(Modifier.fillMaxWidth().background(C.panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
            T(if (lines.isEmpty()) "اقرأ النص لتنسخه أو تصحّح سطرًا" else "المس سطرًا لتصحيحه. قُرئت ${lines.size} من الأسطر", size = 13, color = C.soft)
            Seg(Mode.entries.map { it to it.say }, vm.mode) { vm.mode(it) }; Seg(Paper.Tone.entries.map { it to it.say }, tone) { tone = it }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Round("undo", "تراجع", on = fixes.isNotEmpty()) { fixes.removeAt(fixes.size - 1); vm.run("تحديث الصفحة") { show() } }; Round("split", "قبل وبعد", main = compare) { compare = !compare }; if (p.quad != null) Round("crop", "الصورة من غير قص الورقة") { p = Paper(p.src, null); lines = emptyList(); fixes.clear() }; Soft("قراءة النص", Modifier.weight(1f), "text") { if (lines.isEmpty()) read { text = Reader.text(lines) } else text = Reader.text(lines) }; Go("حفظ", Modifier.weight(.9f), "out", pic != null) { saving = true } }
        }
    }
    text?.let { t -> Sheet({ text = null }) { T("النص المقروء", size = 18, bold = true); guard?.let { Note(it) }; if (odd.isNotEmpty()) Note("اختلفت قراءة Gemini عن قراءة الهاتف في ${odd.size} من الأسطر، فبقيت قراءة الهاتف. راجع الأسطر المحاطة بالأحمر"); SelectionContainer(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState())) { T(t, Modifier.fillMaxWidth(), size = 16, lines = 400) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("إعادة القراءة", Modifier.weight(1f)) { text = null; lines = emptyList(); read { text = Reader.text(lines) } }; Soft("مشاركة", Modifier.weight(.8f), "share") { Save.words(vm.c, t) }; Go("نسخ", Modifier.weight(1f), "copy") { Save.copy(vm.c, t); info = "نُسخ النص"; text = null } } } }
    edit?.let { l -> var v by remember(l) { mutableStateOf(l.text) }; Sheet({ edit = null }) { T("تصحيح سطر", size = 18, bold = true); T("يظهر التصحيح في إطار واضح فوق السطر، وتُحفظ الصفحة وعليها «${Mark.TEXT}» لأن محتواها تغيّر", size = 13, color = C.soft, lines = 3); Field(v, "النص الجديد", lines = 3) { v = it }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("نسخ السطر", Modifier.weight(1f), "copy") { Save.copy(vm.c, l.text); edit = null; info = "نُسخ السطر" }; Go("تصحيح", Modifier.weight(1f), on = v.isNotBlank() && v != l.text) { fixes.removeAll { RectF.intersects(it.at, l.box) && it.before == l.text }; fixes += Fix(l.box, l.text, v.trim()); edit = null; vm.run("تحديث الصفحة") { show() } } } } }
    if (saving) Sheet({ saving = false }) { T("حفظ المستند", size = 18, bold = true); if (fixes.isNotEmpty()) Note("ستحمل النسخة المحفوظة عبارة «${Mark.TEXT}» في كل الصيغ"); for ((k, s) in listOf("pdf" to "ملف PDF", "jpg" to "صورة JPEG", "png" to "صورة PNG بلا فقد")) Go(s, Modifier.fillMaxWidth()) { saving = false; vm.run("حفظ المستند") { val f = p.save(File(vm.c.cacheDir, "out"), tone, fixes.toList(), k); Save.keep(vm.c, f); saved = f } } }
    saved?.let { f -> Sheet({ saved = null }) { T("حُفظ المستند", size = 18, bold = true); T(f.name, size = 13, color = C.gold, lines = 2); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("متابعة", Modifier.weight(1f)) { saved = null }; Go("مشاركة", Modifier.weight(1f), "share") { Save.share(vm.c, f) } } } }
    ask?.let { f -> Sheet({ ask = null }) { Agree(vm, { ask = null }) { ask = null; f() } } }
}
