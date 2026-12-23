package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Mode { VIEW, LIST, BLANK }

/** حالة شاشة التعديل لنموذج واحد (تقعد لو رحنا للنتيجة ورجعنا). */
class EditorState(val tpl: Template, blank: Boolean) {
    var page by mutableIntStateOf(0)
    val edits = mutableStateMapOf<Int, Edit>()
    var mode by mutableStateOf(if (blank) Mode.BLANK else if (tpl.kind == Kind.DOCX) Mode.LIST else Mode.VIEW)
    var sel by mutableStateOf<Item?>(null)
    var adding by mutableStateOf(false)
    val erase = mutableStateMapOf<Int, Boolean>().apply { tpl.items.filter { it.role == Role.VALUE }.forEach { put(it.id, true) } }
    var items by mutableStateOf(tpl.items)
    var busy by mutableStateOf(false)
    var leaving by mutableStateOf(false)
    private val srcs = HashMap<Int, Bitmap>(); private val pxs = HashMap<Int, Px>()
    fun src(i: Int): Bitmap = srcs.getOrPut(i) { Store.pageBitmap(tpl, i) }
    fun px(i: Int): Px = pxs.getOrPut(i) { Px(src(i)) }
    fun pageItems() = items.filter { it.page == page }
    fun current(it: Item) = edits[it.id]?.text ?: it.text
    fun changed() = edits.count { (k, e) -> val it = items.firstOrNull { x -> x.id == k }; it != null && (e.text != it.text || e.font != null || e.scale != 1f) }

    fun apply(it: Item, text: String, font: String?, scale: Float) {
        if (text == it.text && font == null && scale == 1f && !it.added) edits.remove(it.id) else edits[it.id] = Edit(text, font, scale)
        if (it.added && text.isBlank()) { edits.remove(it.id); removeField(it) }
    }
    fun removeField(it: Item) { Store.removeField(tpl, it.id); items = tpl.items; edits.remove(it.id) }

    /**
     * كلام في الصفحة ما عليهش إطار (القارئ فوّته): نلقوا كتلة الحبر حوالين الضغطة، نقروها،
     * ونطابقوا خطها، ونردّوها نص يتعدّل زي الباقي. لو المكان فاضي ترجع null.
     */
    fun grabAt(x: Float, y: Float): Item? {
        val p = px(page); val xi = x.roundToInt().coerceIn(0, p.w - 1); val yi = y.roundToInt().coerceIn(0, p.h - 1)
        val bgc = Ink.ringColor(p, RectF(x - 30, y - 30, x + 30, y + 30), 1, 10); val bl = lum(bgc)
        fun ink(xx: Int, yy: Int) = xx in 0 until p.w && yy in 0 until p.h && p.lumAt(xx, yy) < bl - 70
        val R = (p.h / 40).coerceAtLeast(20)
        // في حبر قريب من الضغطة؟
        var hit = false; for (dy in -R / 2..R / 2) for (dx in -R / 2..R / 2) if (ink(xi + dx, yi + dy)) { hit = true }
        if (!hit) return null
        // الشريط: صفوف فيها حبر حوالين الضغطة (عرض محدود)، وبعدين نوسّعوا يمين ويسار لين فراغ كبير
        fun rowHas(yy: Int, x0: Int, x1: Int): Boolean { for (xx in x0..x1) if (ink(xx, yy)) return true; return false }
        var t = yi; var b = yi; val wx0 = xi - R * 3; val wx1 = xi + R * 3
        while (t > 0 && rowHas(t - 1, wx0, wx1) && yi - t < R * 3) t--
        while (b < p.h - 1 && rowHas(b + 1, wx0, wx1) && b - yi < R * 3) b++
        val bh = (b - t + 1).coerceAtLeast(8)
        fun colHas(xx: Int): Boolean { for (yy in t..b) if (ink(xx, yy)) return true; return false }
        var l = xi; var r = xi; var gap = 0
        while (l > 0 && gap < bh * .9f) { l--; if (colHas(l)) gap = 0 else gap++ }; l += gap
        gap = 0; while (r < p.w - 1 && gap < bh * .9f) { r++; if (colHas(r)) gap = 0 else gap++ }; r -= gap
        val box = Ink.tight(p, RectF(l.toFloat(), t.toFloat(), r + 1f, b + 1f), bgc) ?: return null
        if (box.width() < 3 || box.height() < 5) return null
        val crop = android.graphics.Bitmap.createBitmap(src(page), box.left.toInt(), box.top.toInt(), box.width().toInt().coerceAtLeast(1), box.height().toInt().coerceAtLeast(1))
        val (text, conf) = Ocr.line(Store.app, crop); crop.recycle()
        val ink = Ink.inkColor(p, box, bgc)
        val rtl = hasArabic(text) || items.count { it.rtl } * 2 >= items.size
        val shown = text.trim()
        val fit = if (shown.isNotEmpty()) Analyze.fit(p, box, bgc, ink, shown, rtl) else null
        val id = (items.maxOfOrNull { it.id } ?: 0) + 1 + 500000
        val it = Item(id, page, shown, box, conf, Role.VALUE, fit?.face?.key ?: (items.groupBy { it.font }.maxByOrNull { it.value.size }?.key ?: "naskh"),
            fit?.size ?: box.height() * 1.4f, fit?.baseline ?: box.bottom, ink, rtl, -1, added = false)
        Store.addField(tpl, it); items = tpl.items
        return it
    }

    /** خانة جديدة في مكان فاضي: نفس حجم وخط ولون قيم النموذج، وفوق السطر لو ضغطت على سطر كتابة. */
    fun addAt(x: Float, y: Float): Item {
        val all = items.filter { !it.added && it.page == page }
        // قيم الخانات اللي جنبها عنوان (مش أرقام الجداول) هي اللي تشبه اللي بيتعبّى
        val vals = all.filter { v -> v.role == Role.VALUE && all.any { l -> l.role == Role.LABEL && l.line == v.line } }.ifEmpty { all.filter { it.role == Role.VALUE } }.ifEmpty { all }
        val near = vals.filter { abs(it.box.cy() - y) < it.box.height() * 1.5f }.minByOrNull { abs(it.box.cy() - y) }
        fun <T> major(l: List<T>): T? = l.groupBy { it }.maxByOrNull { it.value.size }?.key
        val size = near?.size ?: vals.map { it.size }.sorted().let { if (it.isEmpty()) 34f else it[it.size / 2] }
        val font = near?.font ?: major(vals.map { it.font }) ?: "naskh"
        val ink = near?.ink ?: major(vals.map { it.ink }) ?: 0xFF1B2A4A.toInt()
        val rtl = if (all.isEmpty()) true else all.count { it.rtl } * 2 >= all.size
        val h = size * .75f
        // سطر كتابة (منقّط ولا متصل) تحت الضغطة؟ نكتبوا فوقه ومن أوّله، زي باقي القيم
        val p = px(page); var lineY = -1; var lineL = -1; var lineR = -1
        val xi = x.roundToInt().coerceIn(0, p.w - 1)
        val bg = lum(Ink.ringColor(p, RectF(x - 2, y - 2, x + 2, y + 2), 1, 6))
        fun dark(xx: Int, yy: Int) = xx in 0 until p.w && yy in 0 until p.h && p.lumAt(xx, yy) < bg - 45
        fun cnt(yy: Int): Int { var n = 0; for (dx in -150..150) if (dark(xi + dx, yy)) n++; return n }
        for (yy in y.roundToInt()..min(p.h - 1, (y + h * 1.6f).roundToInt())) {
            val n = cnt(yy); if (n <= 40) continue
            if (cnt(yy - 4) * 3 > n && cnt(yy + 4) * 3 > n) continue   // كلام مش سطر رقيق
            lineY = yy
            // أقرب نقطة من السطر للضغطة، وبعدين نمدّوا يمين ويسار (النقاط فيها فراغات صغيرة)
            fun hasAt(xx: Int) = dark(xx, yy) || dark(xx, yy - 1) || dark(xx, yy + 1)
            var s0 = -1; for (d in 0..150) { if (hasAt(xi - d)) { s0 = xi - d; break }; if (hasAt(xi + d)) { s0 = xi + d; break } }
            if (s0 >= 0) { var l = s0; var gap = 0; while (l > 0 && gap < 12) { l--; if (hasAt(l)) gap = 0 else gap++ }; lineL = l + gap
                var r = s0; gap = 0; while (r < p.w - 1 && gap < 12) { r++; if (hasAt(r)) gap = 0 else gap++ }; lineR = r - gap }
            break
        }
        // فوق سطر الكتابة بمسافة تكفي للحروف النازلة (ج، ل، ر)
        val baseline = if (lineY > 0) lineY - size * .42f else y + h * .45f
        val longLine = lineR - lineL > h * 2
        val ax = if (!longLine) x else if (rtl) min(x, lineR - 2f) else max(x, lineL + 2f)
        val box = if (rtl) RectF(ax - h * 3, baseline - h, ax, baseline) else RectF(ax, baseline - h, ax + h * 3, baseline)
        val id = (items.maxOfOrNull { it.id } ?: 0) + 1 + 500000
        val it = Item(id, page, "", box, 100f, Role.VALUE, font, size, baseline, ink, rtl, -1, added = true)
        Store.addField(tpl, it); items = tpl.items
        return it
    }
}

private val states = HashMap<String, EditorState>()

@Composable fun EditorScreen(id: String, blank: Boolean) {
    val t = Store.tpl(id) ?: run { LaunchedEffect(Unit) { Nav.back() }; return }
    val st = remember(id, blank) {
        // نخلّوا حالة آخر نموذجين بس، باش صور الصفحات ما تعبّيش الذاكرة
        if (!states.containsKey(id + blank) && states.size >= 2) states.keys.filter { it != id + blank }.take(states.size - 1).forEach { states.remove(it) }
        states.getOrPut(id + blank) { EditorState(t, blank) }
    }
    BackHandler(st.sel != null || st.changed() > 0 && !st.leaving || st.adding) {
        when { st.sel != null -> st.sel = null; st.adding -> st.adding = false; else -> st.leaving = true }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(st)
        Box(Modifier.weight(1f)) {
            when (st.mode) {
                Mode.LIST -> TextList(st)
                else -> PreviewPane(st)
            }
        }
        Footer(st) { act ->
            if (st.busy) return@Footer
            st.busy = true
            // الحفظ يمشي على مستوى التطبيق (مش الشاشة): ما يتلغاش لو الشاشة تبدّلت، و«لحظة…» ترجع ديما في الآخر
            Nav.scope.launch { try {
                runCatching {
                    if (act == "blank") {
                        val ids = st.erase.filterValues { it }.keys
                        val n = Store.blank(t, ids); states.remove(id + blank); Nav.replace(Scr.Edit(n.id)); Nav.say("انحفظ «${n.name}» في نماذجك")
                    } else {
                        val o = Store.make(t, st.edits.toMap()); Nav.go(Scr.Result(o.id))
                    }
                }.onFailure { if (it !is kotlinx.coroutines.CancellationException) Nav.say(it.message ?: "ما قدرناش نحفظوا", true) }
            } finally { st.busy = false } }
        }
    }
    EditSheet(st)
    Sheet(st.leaving, { st.leaving = false }) {
        Text("تطلع من غير ما تحفظ؟", fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text("غيّرت ${st.changed()}، والتعديلات تقعد هنا لين تقفل التطبيق", color = Sub, fontSize = 14.sp)
        GoldButton("كمّل التعديل", Modifier.fillMaxWidth()) { st.leaving = false }
        GhostButton("اطلع", Modifier.fillMaxWidth()) { st.leaving = false; Nav.back() }
    }
}

@Composable private fun Header(st: EditorState) {
    val t = st.tpl
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { if (st.changed() > 0) st.leaving = true else Nav.back() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(when (st.mode) { Mode.BLANK -> "تفريغ النموذج"; else -> t.name }, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when (st.mode) {
                    Mode.BLANK -> "اختار شن يتمسح، والتصميم يقعد"
                    Mode.LIST -> "كل نصوص النموذج، عدّل اللي تبيه"
                    Mode.VIEW -> if (st.adding) "اضغط على كلام ما عليهش إطار، ولا مكان فاضي" else "المس أي نص وغيّره"
                }, color = Sub, fontSize = 13.sp)
            }
            if (t.pages.size > 1 && st.mode != Mode.LIST) {
                RoundIcon(Icons.Rounded.ChevronRight, "الصفحة اللي قبل", if (st.page > 0) Gold else Mute, 38.dp) { if (st.page > 0) st.page-- }
                Text("${st.page + 1}/${t.pages.size}", Modifier.padding(horizontal = 6.dp), color = Sub, fontSize = 13.sp)
                RoundIcon(Icons.Rounded.ChevronLeft, "الصفحة الجاية", if (st.page < t.pages.size - 1) Gold else Mute, 38.dp) { if (st.page < t.pages.size - 1) st.page++ }
            }
        }
        if (t.kind != Kind.DOCX && st.mode != Mode.BLANK) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(4.dp)) {
                listOf(Mode.VIEW to "على النموذج", Mode.LIST to "كنص").forEach { (m, l) ->
                    val on = st.mode == m
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (on) GoldBrush else androidx.compose.ui.graphics.SolidColor(Color.Transparent)).press(desc = l) { st.mode = m; st.adding = false }, Alignment.Center) {
                        Text(l, color = if (on) Night else Sub, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

/** الصفحة بالتعديلات (معاينة حية)، تتكبّر بإصبعين، وكل نص عليه إطار يتلمس. */
@Composable private fun PreviewPane(st: EditorState) {
    val t = st.tpl; val info = t.pages.getOrNull(st.page) ?: return
    var img by remember(st.page) { mutableStateOf<ImageBitmap?>(null) }
    val editsKey = st.edits.toMap(); val eraseKey = st.erase.toMap()
    LaunchedEffect(st.page, editsKey, eraseKey, st.mode, st.items) {
        delay(if (img == null) 0 else 160)
        img = withContext(Dispatchers.Default) {
            val its = st.pageItems()
            val e = if (st.mode == Mode.BLANK) its.filter { eraseKey[it.id] == true }.associate { it.id to Edit("") } else editsKey.filterKeys { k -> its.any { it.id == k } }
            if (e.isEmpty()) st.src(st.page).asImageBitmap() else Render.page(st.src(st.page), its, e, t.glyphs.filter { it.page == st.page }).asImageBitmap()
        }
    }
    var z by remember(st.page) { mutableFloatStateOf(1f) }
    var off by remember(st.page) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF070A10))) {
        val W = constraints.maxWidth.toFloat(); val H = constraints.maxHeight.toFloat()
        val fit = min(W / info.w, H / info.h)
        fun origin() = Offset((W - info.w * fit * z) / 2f + off.x, (H - info.h * fit * z) / 2f + off.y)
        Canvas(Modifier.fillMaxSize()
            .semantics { contentDescription = "صفحة النموذج" }
            .pointerInput(st.page) { detectTransformGestures { _, pan, zoom, _ -> z = (z * zoom).coerceIn(1f, 6f); off = if (z <= 1.01f) Offset.Zero else off + pan } }
            .pointerInput(st.page, st.mode, st.adding, st.items) {
                detectTapGestures(onDoubleTap = { z = if (z > 1.5f) 1f else 2.5f; if (z == 1f) off = Offset.Zero }) { pos ->
                    val o = origin(); val s = fit * z
                    val x = (pos.x - o.x) / s; val y = (pos.y - o.y) / s
                    if (x < 0 || y < 0 || x > info.w || y > info.h) return@detectTapGestures
                    val pad = 10f / s
                    val hit = st.pageItems().filter { RectF(it.box).apply { inset(-pad, -pad) }.contains(x, y) }.minByOrNull { it.box.width() * it.box.height() }
                    when {
                        st.mode == Mode.BLANK -> if (hit != null) st.erase[hit.id] = !(st.erase[hit.id] ?: false)
                        st.adding -> { st.adding = false; st.sel = hit ?: st.grabAt(x, y) ?: st.addAt(x, y) }
                        hit != null -> st.sel = hit
                    }
                }
            }) {
            val o = origin(); val s = fit * z
            img?.let { drawImage(it, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize((info.w * s).roundToInt(), (info.h * s).roundToInt())) }
            for (it in st.pageItems()) {
                val e = st.edits[it.id]
                val col = when {
                    st.mode == Mode.BLANK -> if (st.erase[it.id] == true) Alarm else Gold.copy(alpha = .35f)
                    it.added -> Blue
                    e != null -> Green
                    it.role == Role.VALUE -> Gold
                    else -> Gold.copy(alpha = .45f)
                }
                val r = RectF(it.box); if (it.added && e != null && e.text.isNotEmpty()) { val w = Fonts.paint(Fonts.get(e.font ?: it.font), it.size * e.scale).measureText(e.text); if (it.rtl) r.left = r.right - w else r.right = r.left + w }
                val pad = 3f
                val tl = Offset(o.x + (r.left - pad) * s, o.y + (r.top - pad) * s); val sz = Size((r.width() + pad * 2) * s, (r.height() + pad * 2) * s)
                val fill = when { st.mode == Mode.BLANK && st.erase[it.id] == true -> .18f; it == st.sel -> .25f; else -> .08f }
                drawRoundRect(col.copy(alpha = col.alpha * fill / .5f * .5f), tl, sz, CornerRadius(4.dp.toPx()))
                drawRoundRect(col, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(if (it == st.sel || e != null) 2.2.dp.toPx() else 1.2.dp.toPx()))
            }
        }
        if (img == null) Box(Modifier.align(Alignment.Center)) { Text("نجهزوا الصفحة…", color = Sub) }
        if (st.mode == Mode.VIEW) {
            Row(Modifier.align(Alignment.BottomStart).padding(12.dp).clip(CircleShape).background(if (st.adding) GoldBrush else androidx.compose.ui.graphics.SolidColor(Card2))
                .border(1.dp, Gold.copy(alpha = .5f), CircleShape).press(desc = "زيد نص في خانة فاضية") { st.adding = !st.adding }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = if (st.adding) Night else Gold); Spacer(Modifier.width(6.dp))
                Text(if (st.adding) "اضغط المكان" else "زيد نص", color = if (st.adding) Night else Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

/** كل نصوص النموذج كقائمة تتعدّل (زي ملف Word). */
@Composable private fun TextList(st: EditorState) {
    val its = st.items.sortedWith(compareBy({ it.page }, { it.line }, { if (it.rtl) -it.box.right else it.box.left }))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(its, key = { it.id }) { it ->
            val v = st.current(it); val edited = st.edits.containsKey(it.id)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, if (edited) Green.copy(alpha = .6f) else Edge, RoundedCornerShape(16.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(when { it.added -> "خانة زدتها"; it.role == Role.LABEL -> "عنوان"; it.role == Role.VALUE -> "قيمة"; else -> "نص" }, when { it.added -> Blue; it.role == Role.VALUE -> Gold; else -> Sub })
                    if (st.tpl.pages.size > 1) { Spacer(Modifier.width(6.dp)); Text("صفحة ${it.page + 1}", color = Mute, fontSize = 12.sp) }
                    Spacer(Modifier.weight(1f))
                    if (edited) Text("رجّع", Modifier.press(desc = "رجّع ${it.text}") { st.edits.remove(it.id) }.padding(4.dp), color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (st.tpl.kind != Kind.DOCX) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Tune, "خط وحجم ${it.text}", Modifier.size(22.dp).press { st.sel = it }, tint = Gold) }
                }
                if (edited && !it.added) Text("كان: ${it.text}", color = Mute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Field(v, { nv -> val e = st.edits[it.id]; st.apply(it, nv, e?.font, e?.scale ?: 1f) }, "النص", Modifier.padding(top = 6.dp), single = st.tpl.kind != Kind.DOCX)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable private fun Footer(st: EditorState, act: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (st.mode == Mode.BLANK) {
            val its = st.items
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("القيم بس", its.all { (st.erase[it.id] == true) == (it.role == Role.VALUE) }) { its.forEach { i -> st.erase[i.id] = i.role == Role.VALUE } }
                Choice("الكل", its.all { st.erase[it.id] == true }) { its.forEach { i -> st.erase[i.id] = true } }
                Choice("ولا شي", its.none { st.erase[it.id] == true }) { its.forEach { i -> st.erase[i.id] = false } }
            }
            val n = st.erase.count { it.value }
            GoldButton(if (n == 0) "اختار شن يتمسح" else "احفظه نموذج فاضي (يتمسح ${countWord(n, "نص واحد", "نصين", "نصوص", "نص")})", Modifier.fillMaxWidth(), Icons.Rounded.CleaningServices, n > 0, st.busy) { act("blank") }
        } else {
            val n = st.changed()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(.9f)) {
                    Text(if (n == 0) "ما غيّرت شي لسه" else "غيّرت ${countWord(n, "نص واحد", "نصين", "نصوص", "نص")}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (n == 0) Sub else Green)
                    Text("الأصل يقعد زي ما هو", color = Mute, fontSize = 12.sp)
                }
                GoldButton("احفظ نسخة جديدة", Modifier.weight(1.4f), Icons.Rounded.Check, n > 0, st.busy, 52.dp) { act("make") }
            }
        }
    }
}

@Composable private fun Choice(t: String, on: Boolean, click: () -> Unit) {
    Text(t, Modifier.clip(CircleShape).background(if (on) GoldBrush else androidx.compose.ui.graphics.SolidColor(Card2)).border(1.dp, if (on) Color.Transparent else Edge, CircleShape)
        .press(desc = t, onClick = click).padding(horizontal = 16.dp, vertical = 8.dp), color = if (on) Night else Sub, fontWeight = FontWeight.Bold, fontSize = 14.sp)
}

/** لوحة تعديل نص واحد: الموجود، والجديد، والخط والحجم. */
@Composable private fun EditSheet(st: EditorState) {
    val it = st.sel
    var keep by remember { mutableStateOf<Item?>(null) }; if (it != null) keep = it
    val item = keep
    val e = item?.let { st.edits[it.id] }
    var text by remember(item?.id) { mutableStateOf(e?.text ?: item?.text ?: "") }
    var font by remember(item?.id) { mutableStateOf(e?.font) }
    var scale by remember(item?.id) { mutableFloatStateOf(e?.scale ?: 1f) }
    val focus = remember { FocusRequester() }
    fun done() { if (item != null) st.apply(item, text, font, scale); st.sel = null }
    fun cancel() { if (item != null && item.added && st.edits[item.id] == null) st.removeField(item); st.sel = null }
    Sheet(it != null, { cancel() }) {
        if (item == null) return@Sheet
        Text(if (item.added) "خانة جديدة" else "عدّل النص", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        if (!item.added) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Edge, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text("الموجود", color = Sub, fontSize = 12.sp); Text(item.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ArrowBack, null, tint = Gold)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1F1A10)).border(1.5.dp, Gold, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text("الجديد", color = Gold, fontSize = 12.sp); Text(text.ifEmpty { "(يتمسح)" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (text.isEmpty()) Alarm else GoldLight, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Field(text, { text = it }, if (item.added) "اكتب اللي يتعبّى هني" else "النص الجديد", focus = focus, single = st.tpl.kind != Kind.DOCX) { done() }
        LaunchedEffect(item.id) { delay(250); runCatching { focus.requestFocus() } }
        if (st.tpl.kind != Kind.DOCX) {
            Text("الخط", color = Sub, fontSize = 13.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("تلقائي · ${Fonts.get(item.font).label}", font == null) { font = null }
                Fonts.candidates(text.ifEmpty { item.text }).filter { it.key != item.font }.forEach { f -> Choice(f.label, font == f.key) { font = f.key } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الحجم", color = Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                RoundIcon(Icons.Rounded.Remove, "صغّر الخط", Gold, 38.dp) { scale = max(.5f, scale - .05f) }
                Text("${(scale * 100).roundToInt()}٪", Modifier.width(64.dp), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                RoundIcon(Icons.Rounded.Add, "كبّر الخط", Gold, 38.dp) { scale = min(2f, scale + .05f) }
            }
            Text(if (font == null && scale == 1f && !hasArabic(text)) "الأرقام اللي موجودة في الورقة تتنسخ من نفسها، باش تطلع مطابقة" else "نفس الحجم واللون ومكان الكتابة، بأقرب خط للأصل",
                color = Mute, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            if (item.added) GhostButton("احذف الخانة", Modifier.weight(1f), Icons.Rounded.DeleteOutline, color = Alarm) { st.removeField(item); st.sel = null }
            else if (st.edits.containsKey(item.id)) GhostButton("رجّع للأصل", Modifier.weight(1f), Icons.Rounded.Undo) { st.edits.remove(item.id); st.sel = null }
            else GhostButton("امسحه", Modifier.weight(1f), Icons.Rounded.Backspace, color = Alarm) { text = ""; done() }
            GoldButton("طبّق", Modifier.weight(1.3f), Icons.Rounded.Check) { done() }
        }
    }
}
