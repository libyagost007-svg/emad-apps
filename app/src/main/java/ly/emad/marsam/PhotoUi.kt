package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a picture sits on the screen. */
class Spot(val k: Float, val x: Float, val y: Float) { fun to(p: Offset) = Offset(p.x * k + x, p.y * k + y)
    fun back(p: Offset) = Offset((p.x - x) / k, (p.y - y) / k)
    fun rect(r: RectF) = RectF(r.left * k + x, r.top * k + y, r.right * k + x, r.bottom * k + y) }

/** A picture that two fingers move and enlarge; one finger is given to the tool. */
@Composable fun Board(im: ImageBitmap, m: Modifier = Modifier, name: String = "الصورة", tap: (Offset) -> Unit = {}, start: ((Offset, Float) -> Unit)? = null, drag: (Offset, Offset) -> Unit = { _, _ -> }, end: () -> Unit = {}, over: DrawScope.(Spot) -> Unit = {}) {
    var zoom by remember { mutableFloatStateOf(1f) }; var pan by remember { mutableStateOf(Offset.Zero) }; var box by remember { mutableStateOf(IntSize.Zero) }
    fun spot(): Spot { val f = min(box.width / im.width.toFloat(), box.height / im.height.toFloat()); val k = f * zoom; return Spot(k, (box.width - im.width * k) / 2 + pan.x, (box.height - im.height * k) / 2 + pan.y) }
    val T by rememberUpdatedState(tap); val S by rememberUpdatedState(start); val D by rememberUpdatedState(drag); val E by rememberUpdatedState(end); val W by rememberUpdatedState(im)
    Canvas(m.clipToBounds().testTag("board").semantics { contentDescription = name }.pointerInput(Unit) { box = size; awaitEachGesture { val a = awaitFirstDown(); box = size; var many = false; var moved = 0f; var on = false; var last = a.position
        while (true) { val e = awaitPointerEvent(); val n = e.changes.count { it.pressed }
            if (n >= 2) { if (on) { E(); on = false }; many = true; val z = e.calculateZoom(); val c = e.calculateCentroid() - Offset(size.width / 2f, size.height / 2f); val nz = (zoom * z).coerceIn(1f, 12f); val q = nz / zoom; pan = (pan - c) * q + c + e.calculatePan(); zoom = nz; val lim = Offset(size.width * (zoom - .4f).coerceAtLeast(0f) / 2 + 1, size.height * (zoom - .4f).coerceAtLeast(0f) / 2 + 1); pan = if (zoom <= 1.01f) Offset.Zero else Offset(pan.x.coerceIn(-lim.x, lim.x), pan.y.coerceIn(-lim.y, lim.y)); e.changes.forEach { it.consume() } }
            else if (!many && n == 1) { val p = e.changes.first { it.pressed }; if (p.positionChanged()) { moved += (p.position - last).getDistance(); val s = spot(); if (moved > 14f && S != null) { if (!on) { on = true; S!!(s.back(a.position), s.k) }; D(s.back(last), s.back(p.position)) }; last = p.position; p.consume() } }
            if (n == 0) { if (on) E() else if (!many && moved <= 14f) { val s = spot(); val q = s.back(a.position); if (q.x >= 0 && q.y >= 0 && q.x < W.width && q.y < W.height) T(q) }; break } } } }) {
        box = IntSize(size.width.roundToInt(), size.height.roundToInt()); val s = spot(); drawImage(im, dstOffset = IntOffset(s.x.roundToInt(), s.y.roundToInt()), dstSize = IntSize((im.width * s.k).roundToInt(), (im.height * s.k).roundToInt()), filterQuality = if (s.k > 2.5f) FilterQuality.None else FilterQuality.Medium); over(s) }
}
/** Before and after, with a line the finger slides. */
@Composable fun Compare(a: ImageBitmap, b: ImageBitmap, na: String, nb: String, m: Modifier = Modifier) { var x by remember { mutableFloatStateOf(.5f) }
    Box(m.clipToBounds()) { Canvas(Modifier.fillMaxSize().semantics { contentDescription = "مقارنة" }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); x = (d.position.x / size.width).coerceIn(0f, 1f); while (true) { val e = awaitPointerEvent(); val p = e.changes.firstOrNull { it.pressed } ?: break; x = (p.position.x / size.width).coerceIn(0f, 1f); p.consume() } } }) {
        val k = min(size.width / a.width, size.height / a.height); val w = (a.width * k).roundToInt(); val h = (a.height * k).roundToInt(); val o = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()); drawImage(b, dstOffset = o, dstSize = IntSize(w, h)); val cut = size.width * x; drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, cut, size.height); drawImage(a, dstOffset = o, dstSize = IntSize(w, h)); drawContext.canvas.restore(); drawRect(C.gold, Offset(cut - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height)); drawCircle(C.gold, 13.dp.toPx(), Offset(cut, size.height * .8f)) }
        Tag(na, Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft)); Tag(nb, Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopRight)) } }
@Composable fun Tag(s: String, m: Modifier = Modifier) = Box(m.padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xC0142027)).padding(horizontal = 10.dp, vertical = 5.dp)) { T(s, size = 12, color = C.gold, bold = true) }

private enum class Tool(val say: String, val icon: String) { PICK("عنصر", "find"), BRUSH("فرشاة", "brush"), LIGHT("إضاءة", "sun"), CROP("اقتصاص", "crop") }
private class Float2(val pic: Bitmap, val home: Rect, val back: Patch) { var dx by mutableFloatStateOf(0f); var dy by mutableFloatStateOf(0f); var k by mutableFloatStateOf(1f); fun at(s: Float) = RectF(home).let { val w = it.width() * k; val h = it.height() * k; val cx = it.centerX() + dx; val cy = it.centerY() + dy; RectF((cx - w / 2) * s, (cy - h / 2) * s, (cx + w / 2) * s, (cy + h / 2) * s) } }
private class Rival(val mine: Patch, val other: Patch, val mineBy: Mode, val before: Step)

@Composable fun PhotoScreen(vm: Vm, p: Photo) {
    var turn by remember { mutableIntStateOf(0) }; var pic by remember { mutableStateOf(p.src.view.asImageBitmap()) }; var tool by remember { mutableStateOf(Tool.PICK) }; var mask by remember { mutableStateOf<Bitmap?>(null) }; var red by remember { mutableStateOf<ImageBitmap?>(null) }; var cuts by remember { mutableStateOf<Things.Outlines?>(null) }; var cutAt by remember { mutableIntStateOf(0) }
    var things by remember { mutableStateOf<List<Thing>>(emptyList()) }; var mine by remember { mutableStateOf<List<Thing>>(emptyList()) }; val seen = remember { arrayOfNulls<Things.Seen>(1) }; var size by remember { mutableFloatStateOf(.35f) }; var rub by remember { mutableStateOf(false) }; var look by remember { mutableStateOf(p.now.look) }; var crop by remember { mutableStateOf<RectF?>(null) }
    var lift by remember { mutableStateOf<Float2?>(null) }; var liftIm by remember { mutableStateOf<ImageBitmap?>(null) }; var before by remember { mutableStateOf(false) }; var compare by remember { mutableStateOf(false) }; var rival by remember { mutableStateOf<Rival?>(null) }; var last by remember { mutableStateOf<Pair<Bitmap, Mode>?>(null) }; var saving by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf<Photo.Saved?>(null) }; var leave by remember { mutableStateOf(false) }; var info by remember { mutableStateOf<String?>(null) }; var ask by remember { mutableStateOf<(() -> Unit)?>(null) }
    /** A thing whose place was rebuilt is no longer there to pick. */
    fun gone(b: RectF, q: Patch, k: Float): Boolean { val r = RectF(q.at.left * k, q.at.top * k, q.at.right * k, q.at.bottom * k); if (q.what != "إزالة" || !r.contains(b.centerX(), b.centerY())) return false; var hit = 0; for (i in 1..5) for (j in 1..5) { val x = ((b.left + b.width() * i / 6f) / k).toInt() - q.at.left; val y = ((b.top + b.height() * j / 6f) / k).toInt() - q.at.top; if (x in 0 until q.cut.width && y in 0 until q.cut.height && q.cut.getPixel(x, y) ushr 24 > 0) hit++ }; return hit >= 13 }
    fun paint(b: Bitmap?) { mask = b; if (b == null) cuts = null; red = b?.let { m -> val o = Pic.blank(m.width, m.height); Canvas(o).drawBitmap(m, 0f, 0f, Paint().apply { colorFilter = PorterDuffColorFilter(0x90FF4D6D.toInt(), PorterDuff.Mode.SRC_IN) }); o.asImageBitmap() } }
    fun fresh() { pic = p.shown().asImageBitmap(); look = p.now.look; turn++; Draft.put(vm.c, p) }
    fun cropFull(): RectF? = p.now.crop?.let { RectF(it.left * p.src.k, it.top * p.src.k, it.right * p.src.k, it.bottom * p.src.k) }
    /** Gemini sees a part of the picture: said once, before the first time. */
    fun may(f: () -> Unit) { if (vm.mode == Mode.GEMINI && !vm.agreed) ask = f else f() }
    LaunchedEffect(p) { if (p.changed) fresh(); vm.quiet(); vm.run("فحص الصورة") { mine = Things.find(vm.c, p.src.view); things = mine } }
    BackHandler { when { lift != null -> { lift = null; p.undo(); fresh() }; mask != null -> paint(null); p.changed -> leave = true; else -> vm.scr = Scr.Home } }
    fun rebuild(m: Bitmap, by: Mode) = vm.run(if (by == Mode.GEMINI) "Gemini يعيد بناء الخلفية" else "إعادة بناء الخلفية على الهاتف") { val b = p.now; val g = vm.work.rebuild(p, m, by); p.push(Step(b.patches + g.value, b.look, b.crop, b.pasted)); last = m to g.by; paint(null); fresh(); info = g.note ?: "أُزيل العنصر ${if (g.by == Mode.GEMINI) "بـGemini" else "على الهاتف"}. لم يتغير أي جزء خارج المنطقة" }
    Column(Modifier.fillMaxSize()) {
        val n = turn; val left = remember(things, n) { things.filter { t -> p.now.patches.none { q -> gone(t.box, q, p.src.k) } } }; Top("صورة", "\u2066${p.src.w} × ${p.src.h}\u2069" + (if (n >= 0 && p.now.patches.isNotEmpty()) " · تعديلات ${p.now.patches.size}" else ""), warn = vm.note ?: info)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (compare) Compare(p.src.view.asImageBitmap(), pic, "قبل", "بعد", Modifier.fillMaxSize())
            else Board(if (before) p.src.view.asImageBitmap() else pic, Modifier.fillMaxSize(), tap = { q -> if (lift != null) return@Board; if (tool == Tool.PICK) vm.run("تحديد العنصر") { info = null; val e = seen[0] ?: Things.look(vm.c, p.src.view).also { seen[0] = it }; val t = things.filter { it.box.contains(q.x, q.y) }.minByOrNull { it.box.width() * it.box.height() }
                    val u = Things.outlines(vm.c, e, if (t != null) listOf(PointF(q.x, q.y) to 1, PointF(t.box.left, t.box.top) to 2, PointF(t.box.right, t.box.bottom) to 3) else listOf(PointF(q.x, q.y) to 1)); val o = u.mask(); if (Mask.bounds(o) == null) throw Say("لم يظهر عنصر واضح هنا. جرّب الفرشاة"); paint(o); cuts = u; cutAt = u.at } },
                start = if (lift != null || tool == Tool.BRUSH || tool == Tool.CROP) { q, _ -> if (lift == null && tool == Tool.BRUSH && mask == null) paint(Pic.blank(p.src.view.width, p.src.view.height)); if (tool == Tool.CROP && lift == null) crop = RectF(q.x, q.y, q.x, q.y) } else null,
                drag = { a, b -> val f = lift; when { f != null -> { f.dx += (b.x - a.x) / p.src.k; f.dy += (b.y - a.y) / p.src.k }; tool == Tool.BRUSH -> mask?.let { m -> Canvas(m).drawLine(a.x, a.y, b.x, b.y, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; strokeWidth = (8 + size * size * 200) * max(m.width, m.height) / 1000f; strokeCap = Paint.Cap.ROUND; if (rub) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }); paint(m) }; tool == Tool.CROP -> crop = crop?.let { RectF(it.left, it.top, b.x.coerceIn(0f, pic.width.toFloat()), b.y.coerceIn(0f, pic.height.toFloat())) } } },
                end = { crop = crop?.let { RectF(min(it.left, it.right).coerceAtLeast(0f), min(it.top, it.bottom).coerceAtLeast(0f), max(it.left, it.right), max(it.top, it.bottom)) }?.takeIf { it.width() > 24 && it.height() > 24 } }) { s ->
                if (!before) { red?.let { drawImage(it, dstOffset = IntOffset(s.x.roundToInt(), s.y.roundToInt()), dstSize = IntSize((it.width * s.k).roundToInt(), (it.height * s.k).roundToInt())) }
                    if (tool == Tool.PICK && mask == null && lift == null) for (t in left) { val r = s.rect(t.box); drawRoundRect(C.gold.copy(alpha = .75f), Offset(r.left, r.top), Size(r.width(), r.height()), androidx.compose.ui.geometry.CornerRadius(10f), Stroke(3f)) }
                    (if (tool == Tool.CROP) crop ?: cropFull() else cropFull())?.let { val r = s.rect(it); val sh = Color(0x990C1318); drawRect(sh, Offset.Zero, Size(this.size.width, r.top.coerceAtLeast(0f))); drawRect(sh, Offset(0f, r.bottom), Size(this.size.width, (this.size.height - r.bottom).coerceAtLeast(0f))); drawRect(sh, Offset(0f, r.top), Size(r.left.coerceAtLeast(0f), r.height())); drawRect(sh, Offset(r.right, r.top), Size((this.size.width - r.right).coerceAtLeast(0f), r.height())); drawRect(C.gold, Offset(r.left, r.top), Size(r.width(), r.height()), style = Stroke(3f)) }
                    lift?.let { f -> liftIm?.let { i -> val r = s.rect(f.at(p.src.k)); drawImage(i, dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()), dstSize = IntSize(max(1, r.width().roundToInt()), max(1, r.height().roundToInt()))); drawRect(C.jade, Offset(r.left, r.top), Size(r.width(), r.height()), style = Stroke(3f)) } } } }
            if (left.isNotEmpty() && tool == Tool.PICK && mask == null && lift == null && !compare) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) { for (t in left.take(8)) Soft(t.name, h = 40.dp) { vm.run("تحديد ${t.name}") { val e = seen[0] ?: Things.look(vm.c, p.src.view).also { seen[0] = it }; paint(Things.outline(vm.c, e, listOf(PointF(t.box.left, t.box.top) to 2, PointF(t.box.right, t.box.bottom) to 3))) } } }
        }
        Column(Modifier.fillMaxWidth().background(C.panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
            val f = lift
            if (f != null) { Slide("حجم العنصر", f.k, .3f..2.5f) { f.k = it }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("إلغاء", Modifier.weight(1f)) { lift = null; p.undo(); fresh() }; Go("ثبّت هنا", Modifier.weight(1.5f), "check") { vm.run("تثبيت العنصر") { val r = f.at(1f); val R = Rect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt()); val I = Rect(R); if (!I.intersect(0, 0, p.src.w, p.src.h) || I.width() < 4 || I.height() < 4) throw Say("العنصر خارج الصورة")
                    val b = p.full(I); val m = Pic.blank(I.width(), I.height()); val at = RectF((R.left - I.left).toFloat(), (R.top - I.top).toFloat(), (R.right - I.left).toFloat(), (R.bottom - I.top).toFloat()); f.pic.setColorSpace(b.colorSpace!!); val q = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); Canvas(b).drawBitmap(f.pic, null, at, q); Canvas(m).drawBitmap(f.pic, null, at, q)
                    val s = p.now; val vr = RectF(r.left * p.src.k, r.top * p.src.k, r.right * p.src.k, r.bottom * p.src.k); p.push(Step(s.patches + Patch.of(I, b, m, "الهاتف", "نقل"), s.look, s.crop, s.pasted + if (Gate.covers(vr, p.text)) listOf(vr) else emptyList())); lift = null; fresh(); info = if (p.now.pasted.size > s.pasted.size) "غطّى العنصر كتابة في الصورة، فستُحفظ وعليها «${Mark.TEXT}»" else "ثُبّت العنصر في مكانه الجديد" } } } }
            else { when {
                mask != null -> { if (tool == Tool.BRUSH) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Slide("سماكة الفرشاة", size, 0f..1f, Modifier.weight(1f)) { size = it }; Round(if (rub) "brush" else "erase", if (rub) "إضافة إلى التحديد" else "حذف من التحديد", main = rub) { rub = !rub } }
                    cuts?.takeIf { tool == Tool.PICK && it.low.size > 1 }?.let { u -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("جزء أصغر", Modifier.weight(1f), h = 44.dp, on = cutAt > 0) { cutAt--; val i = cutAt; vm.run("تحديد جزء أصغر") { paint(u.mask(i)); cuts = u } }; Soft("العنصر كاملًا", Modifier.weight(1f), h = 44.dp, on = cutAt < u.low.size - 1) { cutAt++; val i = cutAt; vm.run("تحديد العنصر كاملًا") { paint(u.mask(i)); cuts = u } } } }
                    Seg(Mode.entries.map { it to it.say }, vm.mode) { vm.mode(it) }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("إلغاء", Modifier.weight(.8f)) { paint(null) }; if (tool == Tool.PICK) Soft("نقل", Modifier.weight(.8f), "move") { val m = mask!!; vm.run("فصل العنصر عن خلفيته") { val b = Mask.bounds(m) ?: throw Say("حدّد العنصر أولًا"); val B = RectF(b); if (mine.any { t -> t.person && RectF(t.box).run { intersect(B) && width() * height() > .35f * min(B.width() * B.height(), t.box.width() * t.box.height()) } }) throw Say("يمكن إزالة الأشخاص من الصورة، ولا يمكن تغيير أماكنهم فيها")
                            val g = vm.work.rebuild(p, m, Mode.PHONE).value; val k = p.src.k; val h = Rect((b.left / k).toInt(), (b.top / k).toInt(), min(p.src.w, (b.right / k).roundToInt()), min(p.src.h, (b.bottom / k).roundToInt())); val cut = Patch.of(h, p.full(h), Rebuild.part(m, h, k, h.width(), h.height()), "الهاتف").cut; val s = p.now; p.push(Step(s.patches + g, s.look, s.crop, s.pasted)); liftIm = cut.asImageBitmap(); lift = Float2(cut, h, g); paint(null); fresh(); info = "اسحب العنصر إلى مكانه الجديد" } }
                        Go("إزالة وبناء الخلفية", Modifier.weight(1.7f), "wand") { val m = mask!!; may { rebuild(m, vm.mode) } } } }
                tool == Tool.BRUSH -> T("مرّر إصبعك على ما تريد إزالته. حرّك الصورة وكبّرها بإصبعين", size = 13, color = C.soft, lines = 2)
                tool == Tool.LIGHT -> { fun set(l: Look) { look = l; pic = p.shown(Step(p.now.patches, l, p.now.crop, p.now.pasted)).asImageBitmap() }; fun keep() { if (look != p.now.look) { val s = p.now; p.push(Step(s.patches, look, s.crop, s.pasted)); turn++; Draft.put(vm.c, p) } }; val pct = { v: Float -> "${(v * 100).roundToInt()}" }
                    Slide("الإضاءة", look.light, -1f..1f, show = pct, done = { keep() }) { set(look.copy(light = it)) }; Slide("التباين", look.contrast, -1f..1f, show = pct, done = { keep() }) { set(look.copy(contrast = it)) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Slide("الدفء", look.warm, -1f..1f, Modifier.weight(1f), show = pct, done = { keep() }) { set(look.copy(warm = it)) }; Slide("التشبّع", look.sat, -1f..1f, Modifier.weight(1f), show = pct, done = { keep() }) { set(look.copy(sat = it)) } }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("تصفير", Modifier.weight(1f)) { set(Look()); keep() }; Go("ضبط تلقائي · ${vm.mode.say}", Modifier.weight(1.6f), "wand") { may { vm.run("ضبط الإضاءة والألوان") { val g = vm.work.tune(p, vm.mode); val s = p.now; p.push(Step(s.patches, g.value, s.crop, s.pasted)); fresh(); info = g.note } } } } }
                tool == Tool.CROP -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("الصورة كاملة", Modifier.weight(1f)) { val s = p.now; crop = null; if (s.crop != null) { p.push(Step(s.patches, s.look, null, s.pasted)); fresh() } }; Go("اقتصاص", Modifier.weight(1f), "crop", crop != null) { val k = p.src.k; val r = crop!!; val s = p.now; p.push(Step(s.patches, s.look, Rect((r.left / k).toInt(), (r.top / k).toInt(), min(p.src.w, (r.right / k).toInt()), min(p.src.h, (r.bottom / k).toInt())), s.pasted)); crop = null; fresh() } }
                last != null && n >= 0 && p.now.patches.isNotEmpty() -> { val (m, by) = last!!; val o = if (by == Mode.PHONE) Mode.GEMINI else Mode.PHONE; Soft("قارن بنتيجة ${if (o == Mode.PHONE) "الهاتف" else "Gemini"}", Modifier.fillMaxWidth(), "split") { val go = { vm.run("تجهيز النتيجة الثانية") { val mine0 = p.now.patches.last(); val s0 = p.now; p.undo(); try { val g = vm.work.rebuild(p, m, o); if (g.by != o) throw Say(g.note ?: "تعذّرت النتيجة الثانية"); rival = Rival(mine0, g.value, by, p.now) } finally { p.redo() }; if (p.now !== s0) p.push(s0) } }; if (o == Mode.GEMINI && !vm.agreed) ask = go else go() } }
                else -> T(if (left.isEmpty()) "المس عنصرًا في الصورة لتحديده" else "وجد التطبيق ${left.size} من العناصر. المس أي شيء في الصورة لتحديده", size = 13, color = C.soft, lines = 2) }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for (t in Tool.entries) Column(Modifier.weight(1f).clip(round).background(if (t == tool) C.high else Color.Transparent).semantics { contentDescription = t.say }.clickable { if (tool != t) { tool = t; paint(null); crop = null; info = null; compare = false } }.padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { Icon(t.icon, color = if (t == tool) C.jade else C.soft); T(t.say, size = 12, color = if (t == tool) C.ink else C.soft) } }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Round("undo", "تراجع", on = n >= 0 && p.canUndo) { p.undo(); last = null; fresh() }; Round("redo", "إعادة", on = n >= 0 && p.canRedo) { p.redo(); fresh() }; Round("split", "قبل وبعد", on = n >= 0 && p.changed, main = compare) { compare = !compare }; if (tool == Tool.PICK) Round("wand", "تحليل العناصر") { may { vm.run("تحليل العناصر · ${vm.mode.say}") { val g = vm.work.things(p, vm.mode); things = g.value; info = g.note ?: "العناصر: ${g.value.size}" } } }; Go("حفظ", Modifier.weight(1f), "out", n >= 0) { saving = true } } }
        }
    }
    if (saving) Sheet({ saving = false }) { T("حفظ الصورة", size = 18, bold = true); T(if (p.src.jpeg != null && p.now.crop == null) "صيغة JPEG تُبقي كل جزء لم تلمسه كما كان في الملف الأصلي، مع بيانات الكاميرا والألوان" else "PNG تحفظ الصورة بلا أي فقد", size = 13, color = C.soft, lines = 3); if (p.now.pasted.isNotEmpty()) Note("غُطّيت كتابة في هذه الصورة، فستحمل عبارة «${Mark.TEXT}»")
        for ((png, s) in listOf(false to "JPEG بجودة الأصل", true to "PNG بلا فقد")) Go(s, Modifier.fillMaxWidth()) { saving = false; vm.run("حفظ الصورة كاملة الدقة") { val o = p.save(File(vm.c.cacheDir, "out"), png); Save.keep(vm.c, o.file); saved = o } } }
    saved?.let { o -> Sheet({ saved = null }) { T("حُفظت الصورة", size = 18, bold = true); T("\u2066${o.w} × ${o.h}\u2069 · ${"%.1f".format(java.util.Locale.US, o.file.length() / 1e6)} م.ب", size = 14, color = C.gold); if (o.exact && o.blocks > 0) T("بقي ${"%.2f".format(java.util.Locale.US, 100.0 * (o.blocks - o.touched) / o.blocks)}٪ من أجزاء الصورة كما كان في الملف الأصلي تمامًا", size = 13, color = C.soft, lines = 3); if (o.marked) T("تحمل الصورة عبارة «${Mark.TEXT}»", size = 13, color = C.bad)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("متابعة التحرير", Modifier.weight(1f)) { saved = null }; Go("مشاركة", Modifier.weight(1f), "share") { Save.share(vm.c, o.file) } } } }
    rival?.let { r -> val a = remember(r) { p.shown(Step(r.before.patches + r.mine, r.before.look, r.before.crop, r.before.pasted)).asImageBitmap() }; val b = remember(r) { p.shown(Step(r.before.patches + r.other, r.before.look, r.before.crop, r.before.pasted)).asImageBitmap() }; val A = if (r.mineBy == Mode.PHONE) "الهاتف" else "Gemini"; val B = if (r.mineBy == Mode.PHONE) "Gemini" else "الهاتف"
        Sheet({ rival = null }) { T("اختر النتيجة الأفضل", size = 18, bold = true); Compare(a, b, A, B, Modifier.fillMaxWidth().height(380.dp)); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("نتيجة $B", Modifier.weight(1f)) { p.undo(); p.push(Step(r.before.patches + r.other, r.before.look, r.before.crop, r.before.pasted)); rival = null; fresh() }; Soft("نتيجة $A", Modifier.weight(1f)) { rival = null } } } }
    ask?.let { f -> Sheet({ ask = null }) { Agree(vm, { ask = null }) { ask = null; f() } } }
    if (leave) Sheet({ leave = false }) { T("الخروج من غير حفظ؟", size = 18, bold = true); T("يبقى عملك محفوظًا في التطبيق، وتجده في الشاشة الرئيسية", size = 13, color = C.soft, lines = 2); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("حذف التعديلات", Modifier.weight(1f), "bin", warn = true) { Draft.drop(vm.c); vm.scr = Scr.Home }; Go("خروج", Modifier.weight(1f)) { vm.scr = Scr.Home } } }
}
@Composable fun ColumnScope.Agree(vm: Vm, no: () -> Unit, yes: () -> Unit) { T("إرسال الصورة إلى Google", size = 18, bold = true); T("في وضع Gemini يُرسل الجزء المطلوب من الصورة إلى خوادم Google بمفتاحك. في الحد المجاني قد تستعمله Google لتحسين خدماتها. اختر وضع الهاتف للصور الخاصة، فهو يعمل بلا إنترنت.", size = 14, color = C.soft, lines = 7); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("إلغاء", Modifier.weight(1f), click = no); Go("موافق", Modifier.weight(1f)) { vm.agree(); yes() } } }
