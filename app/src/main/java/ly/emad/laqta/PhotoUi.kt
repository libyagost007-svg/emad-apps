package ly.emad.laqta

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PTool(val icon: String, val ar: String) { FILTER("fx", "الفلاتر"), TUNE("tune", "الضبط"), CROP("crop", "القص"), ERASE("wand", "مسح عنصر"), CUT("bg", "الخلفية") }

/** Where the picture lies inside the view. */
private fun place(w: Float, h: Float, bw: Int, bh: Int): Rect { val k = min(w / bw, h / bh); val a = bw * k; val b = bh * k; return Rect(Offset((w - a) / 2, (h - b) / 2), Size(a, b)) }

@Composable fun PhotoScreen(vm: Vm) {
    val ph = vm.photo; val s = ph.step ?: return; val shown = ph.shown; val c = LocalContext.current
    var tool by remember { mutableStateOf(if (vm.cardMode) PTool.CUT else PTool.FILTER) }; var before by remember { mutableStateOf(false) }; var leave by remember { mutableStateOf(false) }
    var brush by remember { mutableFloatStateOf(.35f) }; var adding by remember { mutableStateOf(false) }; var ratio by remember { mutableStateOf<Float?>(null) }
    var crop by remember(s.base, s.turn) { mutableStateOf(Rect(0f, 0f, 1f, 1f)) }; var box by remember(s.base) { mutableStateOf<Rect?>(null) }
    val paint = remember(s.base, tool) { val k = min(1f, 1600f / max(s.base.width, s.base.height)); if (tool == PTool.ERASE) Bitmap.createBitmap(max(1, (s.base.width * k).toInt()), max(1, (s.base.height * k).toInt()), Bitmap.Config.ARGB_8888) else null }; var tick by remember(paint) { mutableIntStateOf(0) }
    // painting works on the picture as it lies, so turning is baked in first
    LaunchedEffect(tool) { if (tool != PTool.FILTER && tool != PTool.TUNE && s.turn != 0) { val n = ph.bake(); ph.edit { n } }; if (tool != PTool.CUT) ph.dropCut() }
    val mask = ph.cutMask
    BackHandler { when { mask != null -> ph.dropCut(); ph.dirty -> leave = true; else -> ph.close() } }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        val (w, h) = if (s.turn % 180 != 0) s.base.height to s.base.width else s.base.width to s.base.height
        Top(if (vm.cardMode) "بطاقة بضاعة" else "تعديل صورة", if (mask != null) "الخطوة 2 من 3" else if (vm.cardMode) "الخطوة 1 من 3" else "$w×$h")
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "الصورة" }.pointerInput(tool, s.base, s.turn, mask != null, adding, ratio) { awaitEachGesture {
                val d = awaitFirstDown(); val r = place(size.width.toFloat(), size.height.toFloat(), w, h)
                fun n(o: Offset): Offset { return Offset(((o.x - r.left) / r.width).coerceIn(0f, 1f), ((o.y - r.top) / r.height).coerceIn(0f, 1f)) }
                val a = n(d.position); d.consume()
                when {
                    mask != null -> { ph.maskMark(); val b = ph.cutBase ?: return@awaitEachGesture; val m = ph.cutMask ?: return@awaitEachGesture; val rad = (.012f + brush * .09f) * max(m.width, m.height); val cv = android.graphics.Canvas(m); val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = rad * 2; color = -1; if (!adding) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                        var o = a; cv.drawLine(o.x * m.width, o.y * m.height, o.x * m.width + .1f, o.y * m.height, pt); ph.maskTick++; drag(d.id) { it.consume(); val q = n(it.position); cv.drawLine(o.x * m.width, o.y * m.height, q.x * m.width, q.y * m.height, pt); o = q; ph.maskTick++ }; b.hashCode() }
                    tool == PTool.ERASE && paint != null -> { val rad = (.008f + brush * .07f) * max(paint.width, paint.height); val cv = android.graphics.Canvas(paint); val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = rad * 2; color = 0xFFFF6A3D.toInt() }
                        var o = a; cv.drawLine(o.x * paint.width, o.y * paint.height, o.x * paint.width + .1f, o.y * paint.height, pt); tick++; drag(d.id) { it.consume(); val q = n(it.position); cv.drawLine(o.x * paint.width, o.y * paint.height, q.x * paint.width, q.y * paint.height, pt); o = q; tick++ } }
                    tool == PTool.CUT -> { box = Rect(a, a); drag(d.id) { it.consume(); val q = n(it.position); box = Rect(min(a.x, q.x), min(a.y, q.y), max(a.x, q.x), max(a.y, q.y)) }; box?.let { if (it.width < .05f || it.height < .05f) box = null } }
                    tool == PTool.CROP -> { val cr = crop; val near = .12f; val L = abs(a.x - cr.left) < near; val R = abs(a.x - cr.right) < near && !L; val T0 = abs(a.y - cr.top) < near; val B = abs(a.y - cr.bottom) < near && !T0; val move = !(L || R || T0 || B)
                        drag(d.id) { it.consume(); val q = n(it.position); val dx = q.x - a.x; val dy = q.y - a.y
                            crop = if (move || ratio != null) { val x = (cr.left + dx).coerceIn(0f, 1f - cr.width); val y = (cr.top + dy).coerceIn(0f, 1f - cr.height); Rect(x, y, x + cr.width, y + cr.height) }
                            else Rect(if (L) (cr.left + dx).coerceIn(0f, cr.right - .1f) else cr.left, if (T0) (cr.top + dy).coerceIn(0f, cr.bottom - .1f) else cr.top, if (R) (cr.right + dx).coerceIn(cr.left + .1f, 1f) else cr.right, if (B) (cr.bottom + dy).coerceIn(cr.top + .1f, 1f) else cr.bottom) } }
                    else -> { before = true; drag(d.id) { it.consume() }; before = false }
                }
            } }) {
                val r = place(size.width, size.height, w, h); val at = IntOffset(r.left.toInt(), r.top.toInt()); val sz = IntSize(r.width.toInt(), r.height.toInt())
                if (mask != null) { ph.maskTick; val b = ph.cutBase
                    if (b != null) drawContext.canvas.nativeCanvas.let { cv -> val f = RectF(r.left, r.top, r.right, r.bottom); val sq = 10.dp.toPx(); var y = 0; while (y * sq < r.height) { var x = 0; while (x * sq < r.width) { drawRect(if ((x + y) % 2 == 0) Color(0xFF3A2A2A) else Color(0xFF2A1E1F), Offset(r.left + x * sq, r.top + y * sq), Size(min(sq, r.width - x * sq), min(sq, r.height - y * sq))); x++ }; y++ }
                        val l = cv.saveLayer(f, null); cv.drawBitmap(b, null, f, Paint(Paint.FILTER_BITMAP_FLAG)); cv.drawBitmap(mask, null, f, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); cv.restoreToCount(l) } }
                else {
                    val o = if (before) ph.original else shown; if (o != null) { val q = if (before) place(size.width, size.height, o.width, o.height) else r; drawImage(o.asImageBitmap(), dstOffset = IntOffset(q.left.toInt(), q.top.toInt()), dstSize = IntSize(q.width.toInt(), q.height.toInt())) }
                    if (tool == PTool.ERASE && paint != null && tick >= 0) drawImage(paint.asImageBitmap(), dstOffset = at, dstSize = sz, alpha = .6f)
                    if (tool == PTool.CROP && !before) { val q = Rect(r.left + crop.left * r.width, r.top + crop.top * r.height, r.left + crop.right * r.width, r.top + crop.bottom * r.height); val dim = Color(0xAA170E11); drawRect(dim, r.topLeft, Size(r.width, q.top - r.top)); drawRect(dim, Offset(r.left, q.bottom), Size(r.width, r.bottom - q.bottom)); drawRect(dim, Offset(r.left, q.top), Size(q.left - r.left, q.height)); drawRect(dim, Offset(q.right, q.top), Size(r.right - q.right, q.height)); drawRect(C.gold, q.topLeft, q.size, style = Stroke(2.dp.toPx())); for (i in 1..2) { drawLine(Color(0x55FFFFFF), Offset(q.left + q.width * i / 3, q.top), Offset(q.left + q.width * i / 3, q.bottom)); drawLine(Color(0x55FFFFFF), Offset(q.left, q.top + q.height * i / 3), Offset(q.right, q.top + q.height * i / 3)) } }
                    if (tool == PTool.CUT) box?.let { drawRect(C.gold, Offset(r.left + it.left * r.width, r.top + it.top * r.height), Size(it.width * r.width, it.height * r.height), style = Stroke(3.dp.toPx())) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(158.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (mask != null) Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { Seg(listOf(false to "مسح الزائد", true to "إعادة الناقص"), adding) { adding = it }; Slide("حجم الفرشاة", brush, 0f..1f) { brush = it }; T("مرّر إصبعك على الحواف إن احتاجت إلى تعديل", size = 12, color = C.soft) }
            else when (tool) {
                PTool.FILTER -> Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { Tiles(vm, "filter", s.filter, "بلا") { x -> ph.edit { it.copy(filter = x) } }; Slide("القوة", s.k, 0f..1f, Modifier.height(40.dp), on = s.filter != null, start = { ph.mark() }) { v -> ph.set { it.copy(k = v) } } }
                PTool.TUNE -> { var what by remember { mutableIntStateOf(0) }; val a = s.adjust; val v = listOf(a.light, a.contrast, a.color, a.warm)[what]; val names = listOf("الإضاءة", "التباين", "التشبّع", "الدفء")
                    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { Seg(names.mapIndexed { i, n -> i to n }, what) { what = it }; Slide(names[what], v, -1f..1f, show = { (it * 100).toInt().toString() }, start = { ph.mark() }) { x -> ph.set { val j = it.adjust; it.copy(adjust = when (what) { 0 -> j.copy(light = x); 1 -> j.copy(contrast = x); 2 -> j.copy(color = x); else -> j.copy(warm = x) }) } }; Soft("إعادة الضبط", Modifier.fillMaxWidth(), on = !a.none, h = 36.dp) { ph.edit { it.copy(adjust = Adjust()) } } } }
                PTool.CROP -> Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { Seg(listOf(null to "حر", 1f to "1:1", 9 / 16f to "9:16", 4 / 5f to "4:5", 16 / 9f to "16:9"), ratio) { v -> ratio = v; crop = if (v == null) Rect(0f, 0f, 1f, 1f) else { val q = v * h / w; val cw = min(1f, q); val chh = min(1f, 1 / q); Rect((1 - cw) / 2, (1 - chh) / 2, (1 + cw) / 2, (1 + chh) / 2) } }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("تدوير", Modifier.weight(1f), "turn") { ph.edit { it.copy(turn = (it.turn + 90) % 360) } }; Go("قص", Modifier.weight(1.4f), "crop", crop.width < .995f || crop.height < .995f) { ph.crop(crop.left, crop.top, crop.right, crop.bottom) } }; T("اسحب الحواف، أو اسحب من الوسط لتحريك الإطار", size = 11, color = C.soft) }
                PTool.ERASE -> Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { T("مرّر إصبعك على العنصر حتى تغطيه كله، ثم اضغط «مسح»", size = 12, color = C.soft); Slide("حجم الفرشاة", brush, 0f..1f) { brush = it }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("إلغاء التحديد", Modifier.weight(1f), on = tick > 0) { paint?.eraseColor(0); tick = 0 }; Go("مسح", Modifier.weight(1.4f), "wand", tick > 0) { paint?.let { ph.erase(it); tick = 0 } } } }
                PTool.CUT -> Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { T("ارسم مربعًا حول البضاعة", size = 14, bold = true); T("اترك هامشًا صغيرًا حولها. خلفية هادئة تعطي نتيجة أنظف.", size = 12, color = C.soft); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Soft("بلا مربع", Modifier.weight(1f)) { ph.cut(null) }; Go("إزالة الخلفية", Modifier.weight(1.6f), "bg", box != null) { box?.let { b -> ph.cut(RectF(b.left * s.base.width, b.top * s.base.height, b.right * s.base.width, b.bottom * s.base.height)) } } } }
            }
        }
        if (mask != null) Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Round("undo", "تراجع", on = ph.canUnmask) { ph.maskUndo() }; Soft("حفظ بلا خلفية", Modifier.weight(1f)) { ph.savePng() }; Go("إنشاء بطاقة", Modifier.weight(1f), "tag") { ph.lift { vm.screen = Screen.Card } } }
        else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceEvenly) { for (t in PTool.entries) { val on = t == tool; Column(Modifier.weight(1f).height(54.dp).clip(round).background(if (on) C.high else Color.Transparent).clickable { tool = t }.semantics { if (on) stateDescription = "محدّد" }, Arrangement.Center, Alignment.CenterHorizontally) { Icon(t.icon, Modifier.size(21.dp), if (on) C.gold else C.soft); Spacer(Modifier.height(3.dp)); T(t.ar, size = 11, color = if (on) C.ink else C.soft, bold = on) } } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Round("undo", "تراجع", on = ph.canUndo) { ph.undo() }; Round("share", "حفظ ومشاركة") { ph.save { u -> send(c, Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u), true) } }; Go("حفظ صورة جديدة", Modifier.weight(1f), "check") { ph.save() } }
        }
    }
    if (leave) { BackHandler { leave = false }; Sheet({ leave = false }) { T("تعديلاتك لم تُحفظ", size = 16, bold = true); T("صورتك الأصلية لم تتغير.", color = C.soft); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("خروج بلا حفظ", Modifier.weight(1f), warn = true) { leave = false; ph.close() }; Go("متابعة", Modifier.weight(1f)) { leave = false } } } }
}

/** Draws the shop card. One drawing serves the preview, the saved picture and the video's still. */
object ShopCard {
    class Style(val ar: String, val a: Int, val b: Int, val ink: Int, val tag: Int, val onTag: Int)
    val STYLES = listOf(Style("رملي", 0xFFF1E4CE.toInt(), 0xFFDCC5A0.toInt(), 0xFF3B2A1D.toInt(), 0xFF8A3F28.toInt(), -1), Style("ليلي", 0xFF2C1E2E.toInt(), 0xFF120C16.toInt(), 0xFFF3E7D6.toInt(), 0xFFECD3AA.toInt(), 0xFF2A1512.toInt()), Style("وردي", 0xFFFBE3E1.toInt(), 0xFFEFB9B8.toInt(), 0xFF4A1F2A.toInt(), 0xFFB23A55.toInt(), -1), Style("أبيض", -1, 0xFFEDEDEF.toInt(), 0xFF1D1B20.toInt(), 0xFF1D1B20.toInt(), -1))
    val SIZES = listOf("مربع" to (1080 to 1080), "ستوري" to (1080 to 1920), "عريض" to (1920 to 1080))
    fun draw(c: android.content.Context, item: Bitmap, style: Int, size: Int, title: String, price: String, shop: String, scale: Float = 1f): Bitmap {
        val st = STYLES[style]; val (w0, h0) = SIZES[size].second; val w = (w0 * scale).toInt(); val h = (h0 * scale).toInt(); val o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(o); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), st.a, st.b, android.graphics.Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        val u = min(w, h) / 100f; val wide = w > h; val bold = face(c, R.font.alexandria); val reem = face(c, R.font.reemkufi)
        val tx = if (wide) w * .73f else w / 2f; val tw = if (wide) w * .44f else w * .86f
        fun text(s: String, y: Float, sz: Float, f: android.graphics.Typeface?, col: Int, max: Float): Float { p.typeface = f; p.textSize = sz
            val ws = s.split(" "); if (ws.size > 2 && p.measureText(s) > max * 1.25f) { // a long name takes two rows and stays readable
                val i = (1 until ws.size).minBy { kotlin.math.abs(p.measureText(ws.take(it).joinToString(" ")) - p.measureText(ws.drop(it).joinToString(" "))) }; val q = sz * .8f; text(ws.take(i).joinToString(" "), y - q * .95f, q, f, col, max); return text(ws.drop(i).joinToString(" "), y + q * .35f, q, f, col, max) }; p.textSize = sz; p.textAlign = Paint.Align.CENTER; while (p.measureText(s) > max && p.textSize > 6) p.textSize *= .95f; p.color = col; cv.drawText(s, tx, y, p); return p.textSize }
        val area = if (wide) RectF(w * .04f, h * .1f, w * .5f, h * .9f) else RectF(w * .08f, h * (if (h > w) .2f else .17f), w * .92f, h * (if (h > w) .7f else .69f))
        val k = min(area.width() / item.width, area.height() / item.height); val iw = item.width * k; val ih = item.height * k; val r = RectF(area.centerX() - iw / 2, area.centerY() - ih / 2, area.centerX() + iw / 2, area.centerY() + ih / 2)
        // it stands on something: a soft shade under it
        p.shader = android.graphics.RadialGradient(0f, 0f, 1f, 0x55000000, 0, android.graphics.Shader.TileMode.CLAMP); cv.save(); cv.translate(r.centerX(), r.bottom - u * .5f); cv.scale(iw * .52f, u * 4.5f); cv.drawCircle(0f, 0f, 1f, p); cv.restore(); p.shader = null; p.color = -1; cv.drawBitmap(item, null, r, p)
        if (shop.isNotBlank()) text(shop.trim(), if (wide) h * .2f else h * (if (h > w) .12f else .11f), u * 7f, reem, st.ink, tw)
        if (title.isNotBlank()) text(title.trim(), if (wide) h * .47f else h * (if (h > w) .78f else .79f), u * 6.2f, bold, st.ink, tw)
        if (price.isNotBlank()) { val s = price.trim().let { if (it.any { q -> q.isLetter() }) it else "$it د.ل" }; p.typeface = bold; p.textSize = u * 7.5f; while (p.measureText(s) > tw * .8f) p.textSize *= .95f; val m = p.measureText(s); val y = if (wide) h * .68f else h * (if (h > w) .865f else .905f); p.color = st.tag; cv.drawRoundRect(RectF(tx - m / 2 - u * 5, y - u * 5.8f, tx + m / 2 + u * 5, y + u * 5.8f), u * 5.8f, u * 5.8f, p); p.color = st.onTag; cv.drawText(s, tx, y - (p.ascent() + p.descent()) / 2, p) }
        return o
    }
}

@Composable fun CardScreen(vm: Vm) {
    val ph = vm.photo; val item = ph.lifted ?: return; val c = LocalContext.current; val pf = remember { c.getSharedPreferences("laqta", 0) }
    var style by remember { mutableIntStateOf(0) }; var size by remember { mutableIntStateOf(1) }; var title by remember { mutableStateOf("") }; var price by remember { mutableStateOf("") }; var shop by remember { mutableStateOf(pf.getString("shop", "")!!) }; var edit by remember { mutableStateOf(false) }
    val card by produceState<Bitmap?>(null, item, style, size, title, price, shop) { value = withContext(Dispatchers.Default) { ShopCard.draw(c, item, style, size, title, price, shop, .5f) } }
    BackHandler { if (edit) edit = false else vm.screen = Screen.Photo }
    suspend fun full() = withContext(Dispatchers.Default) { ShopCard.draw(c, item, style, size, title, price, shop) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Top("بطاقة بضاعة", "الخطوة 3 من 3")
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable { edit = true }.semantics { contentDescription = "البطاقة" }) { card?.let { b -> val r = place(this.size.width, this.size.height, b.width, b.height); drawImage(b.asImageBitmap(), dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt())) } }
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Soft(if (title.isBlank() && price.isBlank()) "اكتب الاسم والسعر واسم المتجر" else listOf(title, price, shop).filter { it.isNotBlank() }.joinToString(" · "), Modifier.fillMaxWidth(), "text", h = 46.dp) { edit = true }
            Seg(ShopCard.STYLES.mapIndexed { i, s -> i to s.ar }, style) { style = it }; Seg(ShopCard.SIZES.mapIndexed { i, s -> i to s.first }, size) { size = it }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Round("share", "حفظ ومشاركة") { vm.work("جارٍ حفظ البطاقة") { val b = full(); val u = withContext(Dispatchers.IO) { Media.savePhoto(c, b, false) }; vm.tell("حُفظت البطاقة في المعرض"); send(c, Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u), true) } }
                Soft("تحويل إلى فيديو", Modifier.weight(1f), "video") { vm.work("جارٍ تجهيز الفيديو") { val b = full(); val f = File(c.cacheDir, "card-${Media.id()}.jpg"); withContext(Dispatchers.IO) { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) } }; vm.cardVideo(Uri.fromFile(f), title.ifBlank { "بطاقة بضاعة" }, listOf(Shape.SQUARE, Shape.TALL, Shape.WIDE)[size]) } }
                Go("حفظ", Modifier.weight(1f), "check") { vm.work("جارٍ حفظ البطاقة") { val b = full(); withContext(Dispatchers.IO) { Media.savePhoto(c, b, false) }; vm.tell("حُفظت البطاقة في المعرض، ألبوم «${Media.ALBUM}»") } }
            }
        }
    }
    if (edit) Sheet({ edit = false }) { T("نص البطاقة", size = 16, bold = true); Field(title, "اسم البضاعة") { title = it.take(40) }; Field(price, "السعر، مثال: 120") { price = it.take(20) }; Field(shop, "اسم المتجر") { shop = it.take(30) }; Go("تم", Modifier.fillMaxWidth()) { pf.edit().putString("shop", shop).apply(); edit = false } }
}
