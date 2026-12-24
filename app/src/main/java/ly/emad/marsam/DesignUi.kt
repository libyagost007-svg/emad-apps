package ly.emad.marsam

import android.graphics.Canvas
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable private fun Mini(d: Design, dr: Drawer, s: String, click: () -> Unit) { val im = remember(d) { val k = 240f / max(d.w, d.h); Pic.blank((d.w * k).roundToInt(), (d.h * k).roundToInt()).also { dr.draw(d, Canvas(it), k, 400) }.asImageBitmap() }; Column(Modifier.width(128.dp).clip(RoundedCornerShape(16.dp)).background(C.high).clickable(onClick = click).padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Image(im, s, Modifier.height(112.dp)); T(s, size = 12) } }
@Composable fun DesignPicker(vm: Vm, mine: List<Design>, close: () -> Unit) { val dr = remember { Drawer(vm.c) }; Sheet(close) { if (mine.isNotEmpty()) { T("تصاميمي", size = 15, bold = true); Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { for (d in mine.take(20)) Mini(d, dr, d.name) { vm.scr = Scr.OnDesign(d); close() } } }
    T("القوالب", size = 15, bold = true); Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { for (d in remember { Ready.all }) Mini(d, dr, d.name) { vm.scr = Scr.OnDesign(d); close() } }
    T("تصميم فارغ", size = 15, bold = true); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { for ((s, w, h) in listOf(Triple("مربّع", 1080f, 1080f), Triple("طولي", 1080f, 1350f), Triple("قصة", 1080f, 1920f), Triple("ورقة A4", 1240f, 1754f))) Soft(s, Modifier.weight(1f)) { vm.scr = Scr.OnDesign(Ready.blank(w, h)); close() } } } }

private enum class Part { NONE, WORDS, FONT, COLOR, PLACE, LAYERS, FILL }
private val INKS = listOf("#000000", "#FFFFFF", "#22314A", "#0F3D3E", "#8C2F39", "#C9843B", "#E2B04A", "#3CC9A3", "#2F6FDE", "#6B3FA0", "#D6457A", "#6B7486").map { android.graphics.Color.parseColor(it) }

@Composable fun DesignScreen(vm: Vm, first: Design) {
    val dr = remember { Drawer(vm.c) }; val past = remember { mutableStateListOf(first) }; var at by remember { mutableIntStateOf(0) }; var d by remember { mutableStateOf(first) }; var sel by remember { mutableStateOf<String?>(null) }; var part by remember { mutableStateOf(Part.NONE) }; var saving by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf<File?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    val l = d.layers.firstOrNull { it.id == sel }; val VK = 1080f / max(d.w, d.h)
    fun keep(n: Design) { while (past.size > at + 1) past.removeAt(past.size - 1); past.add(n); at = past.size - 1; if (past.size > 80) { past.removeAt(0); at-- }; d = n; Shelf.put(vm.c, n) }
    fun set(n: Layer, done: Boolean = true) { val x = d.with(n); if (done) keep(x) else d = x }
    val im = remember(d) { Pic.blank((d.w * VK).roundToInt(), (d.h * VK).roundToInt()).also { b -> dr.draw(d, Canvas(b), VK, 1080); val m = dr.marks(d); if (m.isNotEmpty()) Mark.draw(b, m.map { RectF(it.left * VK, it.top * VK, it.right * VK, it.bottom * VK) }) }.asImageBitmap() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) vm.run("إضافة الصورة") { val f = Save.take(vm.c, u); val s = Source.open(f, "صورة"); val k = Gate.look(vm.c, s.view); val o = File(Shelf.pictures(vm.c), "${System.nanoTime()}"); f.copyTo(o); val w = d.w * .6f; val n = Layer(what = What.PICTURE, x = d.w * .2f, y = d.h * .2f, w = w, h = w * s.h / s.w, file = o.path, page = k.page); keep(d.add(n)); sel = n.id; part = Part.PLACE; if (k.page) said = "هذه الصورة مستند. إذا وُضع فوقها شيء حُفظ التصميم وعليه «${Mark.TEXT}»" } }
    val font = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.run("إضافة الخط") { val f = Fonts.add(vm.c, Save.name(vm.c, u), vm.c.contentResolver.openInputStream(u) ?: throw Say("تعذّر فتح الملف")); d.layers.firstOrNull { it.id == sel }?.let { set(it.copy(font = f.id)) } } }
    LaunchedEffect(sel, part, saving) { if (d !== past[at]) keep(d) }; DisposableEffect(Unit) { onDispose { if (d.layers.isNotEmpty()) Shelf.put(vm.c, d) } }
    BackHandler { if (part != Part.NONE) part = Part.NONE else if (sel != null) sel = null else vm.scr = Scr.Home }
    Column(Modifier.fillMaxSize()) {
        Top(d.name, "\u2066${d.w.roundToInt()} × ${d.h.roundToInt()}\u2069 · طبقات ${d.layers.size}", warn = vm.note ?: said)
        Box(Modifier.weight(1f).fillMaxWidth()) { Board(im, Modifier.fillMaxSize(), "التصميم", tap = { q -> val x = q.x / VK; val y = q.y / VK; val hit = d.layers.lastOrNull { !it.hidden && !it.locked && dr.box(it).contains(x, y) && !(it.what == What.SHAPE && it.w >= d.w * .85f && it.h >= d.h * .85f) }; if (hit?.id != sel) part = if (hit == null) Part.NONE else if (hit.what == What.TEXT) Part.WORDS else Part.PLACE; sel = hit?.id },
            start = if (l != null && !l.locked) { _, _ -> } else null, drag = { a, b -> d.layers.firstOrNull { it.id == sel }?.let { set(it.copy(x = it.x + (b.x - a.x) / VK, y = it.y + (b.y - a.y) / VK), false) } }, end = { d.layers.firstOrNull { it.id == sel }?.let { x -> // settles on the middle when it is almost there
                val (w, _) = dr.size(x); set(if (kotlin.math.abs(x.x + w / 2 - d.w / 2) < d.w * .012f) x.copy(x = (d.w - w) / 2) else x) } }) { s -> l?.let { val b = dr.box(it); val r = s.rect(RectF(b.left * VK, b.top * VK, b.right * VK, b.bottom * VK)); drawRect(C.jade, Offset(r.left, r.top), Size(r.width(), r.height()), style = Stroke(4f)); if (kotlin.math.abs(b.centerX() - d.w / 2) < 2f) { val c = s.rect(RectF(0f, 0f, d.w * VK, d.h * VK)); drawLine(C.gold, Offset(c.centerX(), c.top), Offset(c.centerX(), c.bottom), 2f) } } } }
        Column(Modifier.fillMaxWidth().background(C.panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(14.dp), Arrangement.spacedBy(9.dp)) {
            if (l != null) { when (part) {
                Part.WORDS -> if (l.what == What.TEXT) { Field(l.text, l.field.ifBlank { "النص" }, lines = 3) { set(l.copy(text = it), false) }; Slide("الحجم", l.size, 12f..400f, show = { "${it.roundToInt()}" }, done = { keep(d) }) { set(l.copy(size = it.roundToInt().toFloat()), false) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Seg(listOf(0 to "يمين", 1 to "وسط", 2 to "يسار"), l.align, Modifier.weight(1.6f)) { set(l.copy(align = it)) }; Soft(if (l.bold) "عريض ✓" else "عريض", Modifier.weight(1f), h = 40.dp) { set(l.copy(bold = !l.bold)) } } }
                Part.FONT -> if (l.what == What.TEXT) { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Soft("خط من هاتفك", h = 58.dp, icon = "plus") { font.launch(arrayOf("*/*")) }; for (f in Fonts.mine(vm.c) + Fonts.all) { val on = f.id == l.font; Box(Modifier.height(58.dp).clip(round).background(if (on) C.gold else C.high).clickable { set(l.copy(font = f.id)) }.padding(horizontal = 16.dp), Alignment.Center) { androidx.compose.material3.Text(f.name, color = if (on) C.onJade else C.ink, fontSize = 18.sp, fontFamily = remember(f.id) { FontFamily(Fonts.of(vm.c, f.id, false)) }) } } }; Slide("تباعد الأسطر", l.spread, .8f..2.2f, show = { "%.2f".format(java.util.Locale.US, it) }, done = { keep(d) }) { set(l.copy(spread = it), false) }; Slide("تباعد الأحرف اللاتينية", l.track, -.05f..0.3f, show = { "%.2f".format(java.util.Locale.US, it) }, done = { keep(d) }) { set(l.copy(track = it), false) } }
                Part.COLOR -> { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { for (k in INKS) Box(Modifier.size(44.dp).clip(CircleShape).background(Color(k)).border(if (k == l.color) 3.dp else 1.dp, if (k == l.color) C.jade else C.line, CircleShape).clickable { set(l.copy(color = k)) }.semantics { contentDescription = "لون" }) }; val hsv = remember(l.color) { FloatArray(3).also { android.graphics.Color.colorToHSV(l.color, it) } }; Slide("درجة اللون", hsv[0], 0f..360f, show = { "${it.roundToInt()}°" }, done = { keep(d) }) { set(l.copy(color = android.graphics.Color.HSVToColor(floatArrayOf(it, max(.35f, hsv[1]), max(.35f, hsv[2])))), false) }; Slide("الشفافية", 1 - l.alpha, 0f..0.95f, done = { keep(d) }) { set(l.copy(alpha = 1 - it), false) } }
                Part.PLACE -> { val (w, h) = dr.size(l); Slide("العرض", w, 20f..d.w * 1.5f, show = { "${it.roundToInt()}" }, done = { keep(d) }) { val nw = it.roundToInt().toFloat(); set(if (l.what == What.PICTURE) l.copy(w = nw, h = nw * l.h / l.w) else l.copy(w = nw), false) }; if (l.what == What.SHAPE) Slide("الارتفاع", h, 4f..d.h, show = { "${it.roundToInt()}" }, done = { keep(d) }) { set(l.copy(h = it.roundToInt().toFloat()), false) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Slide("الدوران", l.turn, -180f..180f, Modifier.weight(1f), show = { "${it.roundToInt()}°" }, done = { keep(d) }) { set(l.copy(turn = it.roundToInt().toFloat()), false) }; if (l.what != What.TEXT) Slide("الزوايا", l.round, 0f..300f, Modifier.weight(1f), show = { "${it.roundToInt()}" }, done = { keep(d) }) { set(l.copy(round = it), false) } }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { for ((i, dx, dy) in listOf(Triple("later", 1f, 0f), Triple("earlier", -1f, 0f), Triple("up", 0f, -1f), Triple("down", 0f, 1f))) Round(i, "تحريك نقطة", size = 42.dp) { set(l.copy(x = l.x + dx, y = l.y + dy)) }; T("س ${l.x.roundToInt()}  ص ${l.y.roundToInt()}", Modifier.weight(1f), size = 13, color = C.gold, align = androidx.compose.ui.text.style.TextAlign.Center); Round("up", "طبقة أعلى", size = 42.dp, main = true) { keep(d.move(l.id, 1)) }; Round("down", "طبقة أدنى", size = 42.dp, main = true) { keep(d.move(l.id, -1)) } } }
                else -> {} }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { for ((q, s) in (if (l.what == What.TEXT) listOf(Part.WORDS to "النص", Part.FONT to "الخط") else emptyList()) + listOf(Part.COLOR to "اللون", Part.PLACE to "المكان")) Soft(if (part == q) "$s ✓" else s, Modifier.weight(1f), h = 44.dp) { part = q }; Round("copy", "نسخة", size = 44.dp) { val n = l.copy(id = java.util.UUID.randomUUID().toString().take(8), x = l.x + 30, y = l.y + 30); keep(d.add(n)); sel = n.id }; Round("bin", "حذف", size = 44.dp) { keep(d.without(l.id)); sel = null } } }
            else if (part == Part.LAYERS) { Column(Modifier.heightIn(max = 210.dp).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { for (x in d.layers.reversed()) Row(Modifier.fillMaxWidth().height(44.dp).clip(round).background(C.high).clickable { sel = x.id; part = if (x.what == What.TEXT) Part.WORDS else Part.PLACE }.padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(when (x.what) { What.TEXT -> "text"; What.PICTURE -> "pic"; else -> "shape" }, Modifier.size(18.dp), C.gold); T(when (x.what) { What.TEXT -> x.text.replace('\n', ' '); What.PICTURE -> "صورة"; else -> "شكل" }, Modifier.weight(1f)); Round("eye", if (x.hidden) "إظهار" else "إخفاء", size = 34.dp, main = !x.hidden) { keep(d.with(x.copy(hidden = !x.hidden))) }; Round("lock", if (x.locked) "فتح القفل" else "قفل", size = 34.dp, main = x.locked) { keep(d.with(x.copy(locked = !x.locked))) } } } }
            else if (part == Part.FILL) Column(Modifier.heightIn(max = 260.dp).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for (x in d.layers.filter { it.field.isNotBlank() }) { T(x.field, size = 12, color = C.gold); Field(x.text, x.field, lines = 3) { keep(d.with(x.copy(text = it))) } } }
            else T("المس أي عنصر لتعديله، واسحبه لتغيير مكانه", size = 13, color = C.soft)
            if (l == null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { Soft("نص", Modifier.weight(1f), "text", h = 46.dp) { val n = Layer(what = What.TEXT, x = d.w * .1f, y = d.h * .4f, w = d.w * .8f, text = "نص جديد", size = d.w * .08f, color = if (android.graphics.Color.luminance(d.ground) > .4f) INKS[2] else -1); keep(d.add(n)); sel = n.id; part = Part.WORDS }; Soft("صورة", Modifier.weight(1f), "pic", h = 46.dp) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; Soft("شكل", Modifier.weight(1f), "shape", h = 46.dp) { val n = Layer(what = What.SHAPE, x = d.w * .3f, y = d.h * .4f, w = d.w * .4f, h = d.w * .2f, color = INKS[7], round = 24f); keep(d.add(n)); sel = n.id; part = Part.COLOR }; Round("layers", "الطبقات", main = part == Part.LAYERS, size = 46.dp) { part = if (part == Part.LAYERS) Part.NONE else Part.LAYERS }; if (d.layers.any { it.field.isNotBlank() }) Round("check", "تعبئة القالب", main = part == Part.FILL, size = 46.dp) { part = if (part == Part.FILL) Part.NONE else Part.FILL } }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Round("undo", "تراجع", on = at > 0) { at--; d = past[at]; Shelf.put(vm.c, d) }; Round("redo", "إعادة", on = at < past.size - 1) { at++; d = past[at]; Shelf.put(vm.c, d) }; if (l != null) Soft("تم", Modifier.weight(1f), "check") { sel = null; part = Part.NONE } else Soft("لون الخلفية", Modifier.weight(1f)) { val i = INKS.indexOf(d.ground); keep(d.copy(ground = INKS[(i + 1) % INKS.size])) }; Go("تصدير", Modifier.weight(1f), "out") { saving = true } }
        }
    }
    if (saving) Sheet({ saving = false }) { var name by remember { mutableStateOf(d.name) }; T("تصدير التصميم", size = 18, bold = true); Field(name, "اسم التصميم") { name = it }; if (dr.marks(d).isNotEmpty()) Note("في هذا التصميم مستند مصوَّر وُضع فوقه شيء، فسيحمل عبارة «${Mark.TEXT}»"); for ((k, s) in listOf("png" to "PNG بضعف الدقة", "jpg" to "JPEG بضعف الدقة", "pdf" to "PDF للطباعة، والنص فيه حاد")) Go(s, Modifier.fillMaxWidth()) { saving = false; if (name.isNotBlank() && name != d.name) keep(d.copy(name = name.trim())); vm.run("تصدير التصميم") { val f = dr.save(d, File(vm.c.cacheDir, "out"), k, 2f); Save.keep(vm.c, f); saved = f } } }
    saved?.let { f -> Sheet({ saved = null }) { T("حُفظ التصميم", size = 18, bold = true); T(f.name, size = 13, color = C.gold, lines = 2); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("متابعة", Modifier.weight(1f)) { saved = null }; Go("مشاركة", Modifier.weight(1f), "share") { Save.share(vm.c, f) } } } }
}
