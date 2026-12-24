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
import androidx.compose.ui.graphics.nativeCanvas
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
    var items by mutableStateOf(tpl.items)
    /** التفريغ كلمة كلمة: true = تتمسح. */
    val wErase = mutableStateMapOf<Long, Boolean>()
    var confirmAll by mutableStateOf(false)
    private val wcache = HashMap<Int, List<BWord>>()
    fun resetItem(it: Item) { val toks = Blank.tokens(it.text); toks.indices.forEach { i -> wErase[Blank.key(it.id, i)] = !Blank.keepByDefault(it, toks, i) } }
    init { tpl.items.forEach { resetItem(it) } }
    fun erased(item: Int, idx: Int) = wErase[Blank.key(item, idx)] == true
    fun toggle(item: Int, idx: Int) { mark(); val k = Blank.key(item, idx); wErase[k] = wErase[k] != true }
    /** كلمات الصفحة بمكانها (للصور وPDF)؛ في Word من غير مكان. */
    fun words(pg: Int): List<BWord> = if (tpl.kind == Kind.DOCX) items.flatMap { it -> Blank.tokens(it.text).mapIndexed { i, w -> BWord(it.id, i, w, null, null) } }
        else wcache.getOrPut(pg) { Blank.words(items.filter { it.page == pg && !it.added }, px(pg)) }
    fun wordKeys() = items.filter { !it.added }.flatMap { it -> Blank.tokens(it.text).indices.map { i -> Blank.key(it.id, i) } }
    fun keepTitles() { mark(); items.forEach { it -> val toks = Blank.tokens(it.text); toks.indices.forEach { i -> if (Blank.keepByDefault(it, toks, i)) wErase[Blank.key(it.id, i)] = false } } }
    fun eraseAll() { mark(); wordKeys().forEach { wErase[it] = true } }
    fun resetAll() { mark(); items.forEach { resetItem(it) } }
    fun isDefault() = items.filter { !it.added }.all { it -> val toks = Blank.tokens(it.text); toks.indices.all { i -> erased(it.id, i) == !Blank.keepByDefault(it, toks, i) } }
    fun titlesKept() = items.filter { !it.added }.all { it -> val toks = Blank.tokens(it.text); toks.indices.all { i -> !Blank.keepByDefault(it, toks, i) || !erased(it.id, i) } }
    var busy by mutableStateOf(false)
    var leaving by mutableStateOf(false)
    private val srcs = HashMap<Int, Bitmap>(); private val pxs = HashMap<Int, Px>()
    fun src(i: Int): Bitmap = srcs.getOrPut(i) { Store.pageBitmap(tpl, i) }
    fun px(i: Int): Px = pxs.getOrPut(i) { Px(src(i)) }
    fun pageItems() = items.filter { it.page == page }
    fun current(it: Item) = edits[it.id]?.text ?: it.text
    fun changed() = swaps.size + edits.count { (k, e) -> val it = items.firstOrNull { x -> x.id == k }; it != null && (e.text != it.text || e.font != null || e.scale != 1f) }

    // ── التراجع: كل تغيير ينحفظ قبله شكل الشغل كامل (النصوص، الخانات المزيودة، اختيار التفريغ) ──
    private data class Snap(val edits: Map<Int, Edit>, val items: List<Item>, val erase: Map<Long, Boolean>, val swaps: List<Swap>)
    private val undos = ArrayDeque<Snap>(); private val redos = ArrayDeque<Snap>()
    var undoN by mutableIntStateOf(0); private set
    var redoN by mutableIntStateOf(0); private set
    private fun snap() = Snap(edits.toMap(), tpl.items, wErase.toMap(), swaps.toList())
    private fun sync() { undoN = undos.size; redoN = redos.size }
    /** ينادى قبل أي تغيير. */
    fun mark() { val s = snap(); if (undos.lastOrNull() != s) undos.addLast(s); if (undos.size > 200) undos.removeFirst(); redos.clear(); sync() }
    private fun restore(s: Snap) {
        edits.clear(); edits.putAll(s.edits)
        if (tpl.items != s.items) { tpl.items = s.items; Store.save(tpl); items = tpl.items; wcache.clear() }
        wErase.clear(); wErase.putAll(s.erase); swaps.clear(); swaps.addAll(s.swaps); sel = null
    }
    fun undo() { val now = snap(); while (undos.lastOrNull() == now) undos.removeLast(); val s = undos.removeLastOrNull() ?: return sync(); redos.addLast(now); restore(s); sync() }
    fun redo() { val s = redos.removeLastOrNull() ?: return sync(); undos.addLast(snap()); restore(s); sync() }
    /**
     * بعد ما يزيد خطوطه: نعاودوا نطابقوا كل الكلام في الصور، واللي خط المستخدم أقرب ليه من خطه الحالي ياخذه
     * (بحجمه ومكانه). يرجّع كم نص تغيّر. يتراجع بزر التراجع زي أي تغيير.
     */
    fun rematch(faces: List<Face>): Int {
        if (tpl.kind == Kind.DOCX || faces.isEmpty()) return 0
        val before = snap(); var n = 0
        val next = tpl.items.map { it ->
            if (it.added || it.text.isBlank()) return@map it
            val p = px(it.page); val bg = Ink.ringColor(p, it.box, 1, 4)
            val cur = Analyze.scores(p, it.box, bg, it.ink, it.text, it.rtl, listOf(Fonts.get(it.font))).firstOrNull { f -> f.face.key == it.font }?.score ?: -9f
            val b = Analyze.scores(p, it.box, bg, it.ink, it.text, it.rtl, faces).filter { f -> f.face in faces }.maxByOrNull { f -> f.score }
            if (b != null && b.score > cur + .03f) { n++; it.copy(font = b.face.key, size = b.size, baseline = b.baseline) } else it
        }
        if (n > 0) { undos.addLast(before); redos.clear(); tpl.items = next; Store.save(tpl); items = tpl.items; wcache.clear(); sync() }
        return n
    }
    /** أقرب الخطوط لنص معيّن في الصورة، مع نسبة المطابقة. */
    fun nearest(it: Item, n: Int = 6): List<Pair<Face, Int>> {
        if (tpl.kind == Kind.DOCX || it.added || it.text.isBlank()) return emptyList()
        val p = px(it.page); val bg = Ink.ringColor(p, it.box, 1, 4)
        return Analyze.scores(p, it.box, bg, it.ink, it.text, it.rtl).sortedByDescending { f -> f.score }.distinctBy { f -> f.face.key }.take(n)
            .map { f -> f.face to (f.score.coerceIn(0f, 1f) * 100).roundToInt() }
    }
    // ── تحديد كلمات وتبديلها ──
    /** التبديلات اللي تطبّقت (تتحفظ مع النسخة). */
    val swaps = mutableStateListOf<Swap>()
    var picking by mutableStateOf(false)
    /** الكلمات المحددة بالترتيب اللي لمسها بيه. */
    val picked = mutableStateListOf<Long>()
    var merge by mutableStateOf(false)
    /** رقم المجموعة → اللي يخرج مكانها (null = ما كتبش لسه). */
    val typed = mutableStateMapOf<Int, String>()
    var live by mutableStateOf(false)
    /** اللي ضبطه جيمناي لكل مكان (رقم المجموعة → التبديل بخطه وحجمه، ولا بالشريط اللي رسمه). */
    val tuned = mutableStateMapOf<Int, Swap>()
    var aiNote by mutableStateOf<String?>(null)
    var aiBad by mutableStateOf(false)
    var aiBusy by mutableStateOf(false)
    var keySheet by mutableStateOf(false)
    var payAsk by mutableStateOf(false)
    /** آخر معاينة مباشرة ترسمت بشن (للاختبار ولقارئ الشاشة). */
    var liveInfo by mutableStateOf("")
    var gem by mutableStateOf<Gemini.Result?>(null)

    fun startPick() { picking = true; live = false; picked.clear(); typed.clear(); tuned.clear(); aiNote = null; sel = null; adding = false }
    fun stopPick() { picking = false; live = false; picked.clear(); typed.clear(); tuned.clear(); aiNote = null }
    fun pick(item: Int, idx: Int) { val k = Blank.key(item, idx); if (k in picked) picked.remove(k) else picked.add(k); typed.clear(); tuned.clear() }
    fun type(i: Int, v: String) { typed[i] = v; tuned.remove(i); if (merge) tuned.clear() }
    fun pageWords(): Map<Long, BWord> = words(page).associateBy { Blank.key(it.item, it.idx) }

    /**
     * المجموعات: كل كلمة بروحها، ولا (كلهم بكلمة وحدة) الكلمات المتلاصقة في نفس النص تولّي مكان واحد.
     * في «كلهم بكلمة وحدة» أول مجموعة (فيها أول كلمة لمسها) ياخذ الجديد، والباقيات يتمسحن.
     */
    fun groups(): List<List<Long>> {
        if (!merge) return picked.map { listOf(it) }
        val runs = ArrayList<MutableList<Long>>()
        for (k in picked.sorted()) { val last = runs.lastOrNull()?.last(); if (last != null && last / 1000 == k / 1000 && k == last + 1) runs.last() += k else runs += mutableListOf(k) }
        val first = picked.firstOrNull()
        return runs.sortedBy { r -> if (first in r) -1 else picked.indexOf(r.first()) }
    }
    fun oldText(g: List<Long>): String { val ws = pageWords(); return g.mapNotNull { ws[it]?.text }.joinToString(" ") }
    /** التبديلات اللي قاعد يكتب فيها توا (معاينة مباشرة). */
    fun draft(): List<Swap> {
        val gs = groups()
        val base = if (merge) { val t0 = typed[0] ?: return emptyList(); gs.mapIndexed { i, g -> Swap(page, g, oldText(g), if (i == 0) t0 else "") } }
        else gs.mapIndexedNotNull { i, g -> typed[i]?.let { Swap(page, g, oldText(g), it) } }
        // اللي ضبطه جيمناي ياخذ مكان العادي، لو لسه نفس الكلمات ونفس الكتابة
        return base.mapIndexed { i, s -> tuned[i]?.takeIf { x -> x.words == s.words && x.text == s.text } ?: s }
    }
    fun ready() = picked.isNotEmpty() && (if (merge) typed[0] != null else groups().indices.all { typed[it] != null })
    /** يطبّق اللي كتبه (ولا اللي رجع من جيمناي) ويرجع للنموذج. */
    fun commit(list: List<Swap> = draft()) {
        if (list.isEmpty()) return; mark()
        val keys = list.flatMap { it.words }.toSet(); swaps.removeAll { s -> s.words.any { it in keys } }
        // تعديل يدوي قديم على نفس النص يغطّي التبديل (يمسح النص كامل ويكتبه): نشيلوه، والتبديل يمشي على الكلمات الأصلية
        keys.map { (it / 1000).toInt() }.toSet().forEach { edits.remove(it) }
        swaps.addAll(list); stopPick()
    }

    fun revert(id: Int) { if (edits.containsKey(id)) { mark(); edits.remove(id) } }

    fun apply(it: Item, text: String, font: String?, scale: Float) {
        val e = edits[it.id]
        if (e?.text == text && e.font == font && e.scale == scale) return
        if (e == null && text == it.text && font == null && scale == 1f && !it.added) return
        mark()
        // تعديل النص كامل باليد ياخذ مكان أي تبديل كلمات فيه
        swaps.removeAll { s -> s.words.any { k -> k / 1000 == it.id.toLong() } }
        if (text == it.text && font == null && scale == 1f && !it.added) edits.remove(it.id) else edits[it.id] = Edit(text, font, scale)
        if (it.added && text.isBlank()) { edits.remove(it.id); removeField(it) }
    }
    fun removeField(it: Item) { mark(); Store.removeField(tpl, it.id); items = tpl.items; edits.remove(it.id) }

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
        mark(); Store.addField(tpl, it); items = tpl.items; wcache.clear()
        // في التفريغ: الكلام اللي مسكته يتحدد للمسح، ولمسة ثانية تخليه
        Blank.tokens(it.text).indices.forEach { i -> wErase[Blank.key(it.id, i)] = mode == Mode.BLANK }
        return it
    }

    /** خانة جديدة في مكان فاضي: نفس حجم وخط ولون قيم النموذج، وفوق السطر لو ضغطت على سطر كتابة. */
    fun addAt(x: Float, y: Float): Item {
        val all = items.filter { !it.added && it.page == page }
        // قيم الخانات اللي جنبها عنوان (مش أرقام الجداول) هي اللي تشبه اللي بيتعبّى
        val vals = all.filter { v -> v.role == Role.VALUE && all.any { l -> l.role == Role.LABEL && l.line == v.line } }.ifEmpty { all.filter { it.role == Role.VALUE } }.ifEmpty { all }
        // المسافة من الضغطة لكل نص
        fun dist2(it: Item): Float { val dx = max(0f, max(it.box.left - x, x - it.box.right)); val dy = max(0f, max(it.box.top - y, y - it.box.bottom)); return dx * dx + dy * dy }
        // الأولوية: قيمة معبّية في نفس السطر ولا السطر اللي جنبه، وإلا أقرب كلام للضغطة (مش قيم بعيدة في الورقة)
        val valNear = vals.filter { it.role == Role.VALUE && abs(it.box.centerY() - y) < it.box.height() * 2.5f }.minByOrNull { dist2(it) }
        val textNear = all.minByOrNull { dist2(it) }
        val ref = valNear ?: textNear
        fun <T> major(l: List<T>): T? = l.groupBy { it }.maxByOrNull { it.value.size }?.key
        var size = ref?.size ?: 34f
        // العنوان عريض في العادة، والتعبئة بنفس الخط من غير عريض
        val font = ref?.let { r -> if (r.role != Role.VALUE) r.font.removeSuffix("_b") else r.font } ?: major(vals.map { it.font }) ?: "naskh"
        val ink = ref?.ink ?: 0xFF1B2A4A.toInt()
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
        // المساحة فوق السطر: لو فيه كلام فوقه (زي «الكتابة بالحروف فقط») ما نكبّروش أكثر منها
        if (lineY > 0) {
            val above = all.filter { it.box.bottom < lineY && it.box.right > min(x, lineL.toFloat()) - 20 && it.box.left < max(x, lineR.toFloat()) + 20 }.maxOfOrNull { it.box.bottom }
            if (above != null) { val room = lineY - above - 6f; if (room > 8f) size = min(size, room / 1.17f) }
        }
        val hh = size * .75f
        // فوق سطر الكتابة بمسافة تكفي للحروف النازلة (ج، ل، ر)
        val baseline = if (lineY > 0) lineY - size * .42f else y + hh * .45f
        val longLine = lineR - lineL > hh * 2
        val ax = if (!longLine) x else if (rtl) min(x, lineR - 2f) else max(x, lineL + 2f)
        // عرض الخانة = طول السطر الباقي (الكتابة تصغر لو ما دخلتش)
        val wAvail = if (!longLine) hh * 3 else if (rtl) max(hh * 3, ax - lineL) else max(hh * 3, lineR - ax)
        val box = if (rtl) RectF(ax - wAvail, baseline - hh, ax, baseline) else RectF(ax, baseline - hh, ax + wAvail, baseline)
        val id = (items.maxOfOrNull { it.id } ?: 0) + 1 + 500000
        val it = Item(id, page, "", box, 100f, Role.VALUE, font, size, baseline, ink, rtl, -1, added = true)
        mark(); Store.addField(tpl, it); items = tpl.items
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
    val doAct = remember(st) { actOf(st, id, blank) }
    BackHandler(st.sel != null || st.changed() > 0 && !st.leaving || st.adding || st.picking || st.keySheet || st.payAsk) {
        when { st.keySheet -> st.keySheet = false; st.payAsk -> st.payAsk = false; st.sel != null -> st.sel = null; st.adding -> st.adding = false; st.live -> st.live = false; st.picking -> st.stopPick(); else -> st.leaving = true }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(st)
        Box(Modifier.weight(1f)) {
            when {
                st.live -> LivePane(st)
                st.mode == Mode.LIST -> TextList(st)
                st.mode == Mode.BLANK && st.tpl.kind == Kind.DOCX -> BlankList(st)
                else -> PreviewPane(st)
            }
        }
        if (st.live) LiveFooter(st) else if (st.picking) PickFooter(st) else Footer(st) { act -> doAct(act) }
    }
    GeminiInbox(st)
    KeySheet(st); PaySheet(st)
    Sheet(st.confirmAll, { st.confirmAll = false }) {
        Text("مسح كل النصوص؟", fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text("لم تختر أي كلمة لإبقائها، فسيصدر النموذج بخطوطه وجداوله فقط", color = Sub, fontSize = 14.sp)
        GoldButton("نعم، مسح الكل", Modifier.fillMaxWidth()) { st.confirmAll = false; doAct("blank") }
        GhostButton("لا، سأختار", Modifier.fillMaxWidth()) { st.confirmAll = false }
    }
    EditSheetAndLeave(st)
}

@Composable private fun EditSheetAndLeave(st: EditorState) {
    EditSheet(st)
    Sheet(st.leaving, { st.leaving = false }) {
        Text("الخروج دون حفظ؟", fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text("عدد التعديلات: ${st.changed()}، وتبقى هنا حتى إغلاق التطبيق", color = Sub, fontSize = 14.sp)
        GoldButton("متابعة التعديل", Modifier.fillMaxWidth()) { st.leaving = false }
        GhostButton("خروج", Modifier.fillMaxWidth()) { st.leaving = false; Nav.back() }
    }
}

private fun actOf(st: EditorState, id: String, blank: Boolean): (String) -> Unit = { act ->
    val t = st.tpl
    if (!st.busy) {
        st.busy = true
        val snap = st.wErase.toMap(); val edits = st.edits.toMap(); val sw = st.swaps.toList()
        // الحفظ يمشي على مستوى التطبيق (مش الشاشة): ما يتلغاش لو الشاشة تبدّلت، و«لحظة…» ترجع ديما في الآخر
        Nav.scope.launch { try {
            runCatching {
                if (act == "blank") {
                    val n = Store.blankWords(t) { a, b -> snap[Blank.key(a, b)] == true }
                    states.remove(id + blank); Nav.replace(Scr.Edit(n.id)); Nav.say("حُفظ «${n.name}» في نماذجك")
                } else {
                    val o = Store.make(t, edits, sw); Nav.go(Scr.Result(o.id))
                }
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) Nav.say(it.message ?: "تعذّر الحفظ", true) }
        } finally { st.busy = false } }
    }
}

@Composable private fun Header(st: EditorState) {
    val t = st.tpl
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { when { st.live -> st.live = false; st.picking -> st.stopPick(); st.changed() > 0 -> st.leaving = true; else -> Nav.back() } }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(when (st.mode) { Mode.BLANK -> "تفريغ النموذج"; else -> t.name }, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when (st.mode) {
                    Mode.BLANK -> "المس الكلمات التي تريد إبقاءها، ويُمسح الباقي"
                    Mode.LIST -> "كل نصوص النموذج، عدّل ما تريد"
                    Mode.VIEW -> when { st.live -> "الأصل في الأعلى، والنتيجة المباشرة في الأسفل"; st.picking -> "المس الكلمات التي تريد استبدالها"; st.adding -> "اضغط على نص بلا إطار، أو على مكان فارغ"; else -> "المس أي نص لتغييره" }
                }, color = Sub, fontSize = 13.sp)
            }
            if (t.pages.size > 1 && st.mode != Mode.LIST) {
                RoundIcon(Icons.Rounded.ChevronRight, "الصفحة السابقة", if (st.page > 0) Gold else Mute, 38.dp) { if (st.page > 0) st.page-- }
                Text("${st.page + 1}/${t.pages.size}", Modifier.padding(horizontal = 6.dp), color = Sub, fontSize = 13.sp)
                RoundIcon(Icons.Rounded.ChevronLeft, "الصفحة التالية", if (st.page < t.pages.size - 1) Gold else Mute, 38.dp) { if (st.page < t.pages.size - 1) st.page++ }
            }
        }
        if (st.mode == Mode.BLANK) {
            // فوق: كم كلمة، كم تقعد، كم تتمسح
            val keys = st.wordKeys(); val er = keys.count { st.wErase[it] == true }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(10.dp).semantics(mergeDescendants = true) { contentDescription = "عدّاد التفريغ: ${keys.size} كلمة، ${keys.size - er} تبقى، $er تُمسح" },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("${keys.size} كلمة", Gold); Pill("${keys.size - er} تبقى ✓", Green); Pill("$er تُمسح", Alarm)
            }
        }
        if (t.kind != Kind.DOCX && st.mode != Mode.BLANK && !st.picking) {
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
    val editsKey = st.edits.toMap(); val eraseKey = st.wErase.toMap(); val swapKey = st.swaps.toList()
    LaunchedEffect(st.page, editsKey, eraseKey, st.mode, st.items, swapKey) {
        delay(if (img == null) 0 else 160)
        img = withContext(Dispatchers.Default) {
            val its = st.pageItems()
            // في التفريغ نخلّوا الصفحة الأصلية باينة: لازم يشوف الكلمة باش يقرر تقعد ولا تتمسح
            if (st.mode == Mode.BLANK) st.src(st.page).asImageBitmap()
            else {
                val e = editsKey.filterKeys { k -> its.any { it.id == k } }; val sw = swapKey.filter { it.page == st.page }
                if (e.isEmpty() && sw.isEmpty()) st.src(st.page).asImageBitmap() else Render.page(st.src(st.page), its, e, t.glyphs.filter { it.page == st.page }, swaps = sw).asImageBitmap()
            }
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
                        st.picking -> {
                            val w = st.words(st.page).filter { w -> w.box != null && RectF(w.box).apply { inset(-pad, -pad) }.contains(x, y) }.minByOrNull { w -> w.box!!.width() * w.box.height() }
                            if (w != null) st.pick(w.item, w.idx)
                            else st.grabAt(x, y)?.let { g -> Blank.tokens(g.text).indices.forEach { i -> st.pick(g.id, i) } }
                        }
                        st.mode == Mode.BLANK -> {
                            val w = st.words(st.page).filter { w -> w.box != null && RectF(w.box).apply { inset(-pad, -pad) }.contains(x, y) }.minByOrNull { w -> w.box!!.width() * w.box.height() }
                            if (w != null) st.toggle(w.item, w.idx) else st.grabAt(x, y)
                        }
                        st.adding -> { st.adding = false; st.sel = hit ?: st.grabAt(x, y) ?: st.addAt(x, y) }
                        hit != null -> st.sel = hit
                    }
                }
            }) {
            val o = origin(); val s = fit * z
            img?.let { drawImage(it, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize((info.w * s).roundToInt(), (info.h * s).roundToInt())) }
            if (st.mode == Mode.BLANK) for (w in st.words(st.page)) {
                val r = w.box ?: continue; val er = st.erased(w.item, w.idx); val col = if (er) Alarm else Green; val pad = 3f
                val tl = Offset(o.x + (r.left - pad) * s, o.y + (r.top - pad) * s); val sz = Size((r.width() + pad * 2) * s, (r.height() + pad * 2) * s)
                drawRoundRect(col.copy(alpha = if (er) .14f else .2f), tl, sz, CornerRadius(4.dp.toPx()))
                drawRoundRect(col, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(if (er) 1.2.dp.toPx() else 2.dp.toPx()))
                if (!er) {
                    // علامة ✓ صغيرة في الركن: الكلمة هذي تقعد
                    val c = Offset(tl.x + sz.width, tl.y); val rr = 7.dp.toPx()
                    drawCircle(Green, rr, c)
                    val path = androidx.compose.ui.graphics.Path().apply { moveTo(c.x - rr * .45f, c.y); lineTo(c.x - rr * .1f, c.y + rr * .38f); lineTo(c.x + rr * .5f, c.y - rr * .35f) }
                    drawPath(path, Night, style = Stroke(1.6.dp.toPx()))
                }
            }
            if (st.picking) {
                val gs = st.groups(); val ws = st.pageWords()
                gs.forEachIndexed { gi, g ->
                    g.forEachIndexed { j, k ->
                        val r = ws[k]?.box ?: return@forEachIndexed; val pad = 3f
                        val tl = Offset(o.x + (r.left - pad) * s, o.y + (r.top - pad) * s); val sz = Size((r.width() + pad * 2) * s, (r.height() + pad * 2) * s)
                        drawRoundRect(Gold.copy(alpha = .18f), tl, sz, CornerRadius(4.dp.toPx())); drawRoundRect(Gold, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(2.2.dp.toPx()))
                        if (j == 0) {
                            val c = Offset(tl.x, tl.y); val rr = 9.dp.toPx(); drawCircle(Gold, rr, c)
                            drawContext.canvas.nativeCanvas.drawText("${gi + 1}", c.x, c.y + rr * .4f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0E16.toInt(); textSize = rr * 1.2f; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true })
                        }
                    }
                }
            } else if (st.mode != Mode.BLANK) for (it in st.pageItems()) {
                val e = st.edits[it.id]
                val col = when {
                    it.added -> Blue
                    e != null -> Green
                    it.role == Role.VALUE -> Gold
                    else -> Gold.copy(alpha = .45f)
                }
                val r = RectF(it.box); if (it.added && e != null && e.text.isNotEmpty()) { val w = Fonts.paint(Fonts.get(e.font ?: it.font), it.size * e.scale).measureText(e.text); if (it.rtl) r.left = r.right - w else r.right = r.left + w }
                val pad = 3f
                val tl = Offset(o.x + (r.left - pad) * s, o.y + (r.top - pad) * s); val sz = Size((r.width() + pad * 2) * s, (r.height() + pad * 2) * s)
                val fill = when { it == st.sel -> .25f; else -> .08f }
                drawRoundRect(col.copy(alpha = col.alpha * fill / .5f * .5f), tl, sz, CornerRadius(4.dp.toPx()))
                drawRoundRect(col, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(if (it == st.sel || e != null) 2.2.dp.toPx() else 1.2.dp.toPx()))
            }
        }
        if (img == null) Box(Modifier.align(Alignment.Center)) { Text("يجري تجهيز الصفحة…", color = Sub) }
        if (st.mode == Mode.VIEW && !st.picking) {
            Row(Modifier.align(Alignment.BottomStart).padding(12.dp).clip(CircleShape).background(if (st.adding) GoldBrush else androidx.compose.ui.graphics.SolidColor(Card2))
                .border(1.dp, Gold.copy(alpha = .5f), CircleShape).press(desc = "إضافة نص في خانة فارغة") { st.adding = !st.adding }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = if (st.adding) Night else Gold); Spacer(Modifier.width(6.dp))
                Text(if (st.adding) "اضغط على المكان" else "إضافة نص", color = if (st.adding) Night else Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                    Pill(when { it.added -> "خانة مضافة"; it.role == Role.LABEL -> "عنوان"; it.role == Role.VALUE -> "قيمة"; else -> "نص" }, when { it.added -> Blue; it.role == Role.VALUE -> Gold; else -> Sub })
                    if (st.tpl.pages.size > 1) { Spacer(Modifier.width(6.dp)); Text("صفحة ${it.page + 1}", color = Mute, fontSize = 12.sp) }
                    Spacer(Modifier.weight(1f))
                    if (edited) Text("استعادة", Modifier.press(desc = "استعادة ${it.text}") { st.revert(it.id) }.padding(4.dp), color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (st.tpl.kind != Kind.DOCX) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Tune, "خط وحجم ${it.text}", Modifier.size(22.dp).press { st.sel = it }, tint = Gold) }
                }
                if (edited && !it.added) Text("السابق: ${it.text}", color = Mute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Field(v, { nv -> val e = st.edits[it.id]; st.apply(it, nv, e?.font, e?.scale ?: 1f) }, "النص", Modifier.padding(top = 6.dp), single = st.tpl.kind != Kind.DOCX)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable private fun Footer(st: EditorState, act: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (st.undoN > 0 || st.redoN > 0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            GhostButton(if (st.undoN > 0) "تراجع (${st.undoN})" else "تراجع", Modifier.weight(1f), Icons.Rounded.Undo, st.undoN > 0, height = 44.dp) { st.undo() }
            GhostButton(if (st.redoN > 0) "إعادة (${st.redoN})" else "إعادة", Modifier.weight(1f), Icons.Rounded.Redo, st.redoN > 0, height = 44.dp) { st.redo() }
        }
        if (st.mode == Mode.BLANK) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("إبقاء العناوين", st.titlesKept()) { st.keepTitles() }
                Choice("مسح الكل", st.wordKeys().all { st.wErase[it] == true }) { st.eraseAll() }
                Choice("إعادة الضبط", st.isDefault()) { st.resetAll() }
            }
            val keys = st.wordKeys(); val n = keys.count { st.wErase[it] == true }
            GoldButton(if (n == 0) "المس الكلمات المراد مسحها" else "تفريغ · مسح ${countWord(n, "كلمة واحدة", "كلمتين", "كلمات", "كلمة")}", Modifier.fillMaxWidth(), Icons.Rounded.CleaningServices, n > 0, st.busy) {
                if (n == keys.size) st.confirmAll = true else act("blank")
            }
            Text("المس الكلمة لإبقائها، والمسها مجددًا لمسحها", Modifier.fillMaxWidth(), color = Mute, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            if (st.mode == Mode.VIEW && st.tpl.kind != Kind.DOCX)
                GhostButton("تحديد كلمات واستبدالها", Modifier.fillMaxWidth(), Icons.Rounded.AutoFixHigh, height = 46.dp) { st.startPick() }
            val n = st.changed()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(.9f)) {
                    Text(if (n == 0) "لا توجد تعديلات بعد" else "عدّلت ${countWord(n, "نصًا واحدًا", "نصين", "نصوص", "نصًا")}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (n == 0) Sub else Green)
                    Text("يبقى الأصل كما هو", color = Mute, fontSize = 12.sp)
                }
                GoldButton("حفظ نسخة جديدة", Modifier.weight(1.4f), Icons.Rounded.Check, n > 0, st.busy, 52.dp) { act("make") }
            }
        }
    }
}

/** تفريغ ملف Word: كل فقرة وكلماتها، المس الكلمة تقعد. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun BlankList(st: EditorState) {
    val its = st.items.sortedBy { it.page }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(its, key = { it.id }) { it ->
            FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Edge, RoundedCornerShape(16.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Blank.tokens(it.text).forEachIndexed { i, w ->
                    val er = st.erased(it.id, i); val col = if (er) Alarm else Green
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(col.copy(alpha = if (er) .12f else .18f)).border(1.dp, col, RoundedCornerShape(10.dp))
                        .press(desc = "كلمة $w") { st.toggle(it.id, i) }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!er) { Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = Green); Spacer(Modifier.width(4.dp)) }
                        Text(w, color = if (er) Alarm else Ivory, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable internal fun Choice(t: String, on: Boolean, click: () -> Unit) {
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
    var picking by remember(item?.id) { mutableStateOf(false) }
    fun done() { if (item != null) st.apply(item, text, font, scale); st.sel = null }
    fun cancel() { if (item != null && item.added && st.edits[item.id] == null) st.removeField(item); st.sel = null }
    Sheet(it != null, { cancel() }) {
        if (item == null) return@Sheet
        if (picking) { FontPicker(st, item, text.ifEmpty { item.text }, font, { font = it; picking = false }) { picking = false }; return@Sheet }
        Text(if (item.added) "خانة جديدة" else "تعديل النص", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        if (!item.added) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Edge, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text("الحالي", color = Sub, fontSize = 12.sp); Text(item.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ArrowBack, null, tint = Gold)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1F1A10)).border(1.5.dp, Gold, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text("الجديد", color = Gold, fontSize = 12.sp); Text(text.ifEmpty { "(سيُمسح)" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (text.isEmpty()) Alarm else GoldLight, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Field(text, { text = it }, if (item.added) "اكتب النص المطلوب هنا" else "النص الجديد", focus = focus, single = st.tpl.kind != Kind.DOCX) { done() }
        LaunchedEffect(item.id) { delay(250); runCatching { focus.requestFocus() } }
        if (st.tpl.kind != Kind.DOCX) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).border(1.dp, Edge, RoundedCornerShape(14.dp))
                .press(desc = "تغيير الخط") { picking = true }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (font == null) "الخط · تلقائي" else "الخط", color = Sub, fontSize = 12.sp)
                    Text(Fonts.get(font ?: item.font).label, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(Color(item.ink)).border(1.dp, Edge, RoundedCornerShape(6.dp)))
                Text("اللون نفسه", color = Sub, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, end = 10.dp))
                Text("تغيير", color = Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الحجم", color = Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                RoundIcon(Icons.Rounded.Remove, "تصغير الخط", Gold, 38.dp) { scale = max(.5f, scale - .05f) }
                Text("${(scale * 100).roundToInt()}٪", Modifier.width(64.dp), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                RoundIcon(Icons.Rounded.Add, "تكبير الخط", Gold, 38.dp) { scale = min(2f, scale + .05f) }
            }
            Text(if (font == null && scale == 1f && !hasArabic(text)) "تُنسخ الأرقام الموجودة في الورقة نفسها لتظهر مطابقة" else "بالحجم واللون ومكان الكتابة نفسها، وبأقرب خط إلى الأصل",
                color = Mute, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            if (item.added) GhostButton("حذف الخانة", Modifier.weight(1f), Icons.Rounded.DeleteOutline, color = Alarm) { st.removeField(item); st.sel = null }
            else if (st.edits.containsKey(item.id)) GhostButton("استعادة الأصل", Modifier.weight(1f), Icons.Rounded.Undo) { st.revert(item.id); st.sel = null }
            else GhostButton("مسح", Modifier.weight(1f), Icons.Rounded.Backspace, color = Alarm) { text = ""; done() }
            GoldButton("تطبيق", Modifier.weight(1.3f), Icons.Rounded.Check) { done() }
        }
    }
}


/** قائمة الخطوط: الأقرب لهالكلام أول، وبعدها خطوطه، وبعدها كل الخطوط. كل سطر مكتوب بخطه. زر زيادة خط من الهاتف تحت. */
@Composable private fun FontPicker(st: EditorState, item: Item, sample: String, cur: String?, pick: (String?) -> Unit, back: () -> Unit) {
    val ver = Fonts.version
    var near by remember(item.id, ver) { mutableStateOf<List<Pair<Face, Int>>?>(null) }
    LaunchedEffect(item.id, ver) { near = withContext(Dispatchers.Default) { runCatching { st.nearest(item) }.getOrDefault(emptyList()) } }
    var busy by remember { mutableStateOf(false) }
    val add = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { us ->
        if (us.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        Nav.scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { us.map { Fonts.addUser(Store.app, it) } }
                val ok = res.filterIsInstance<Fonts.Added.Ok>().flatMap { it.faces }
                val bad = res.filterIsInstance<Fonts.Added.Bad>()
                if (ok.isEmpty()) { Nav.say(bad.firstOrNull()?.why ?: "لم يُضف أي خط", true); return@launch }
                val n = withContext(Dispatchers.Default) { st.rematch(ok) }
                Nav.say(when { n > 0 -> "أُضيف ${countWord(ok.size, "خط واحد", "خطان", "خطوط", "خطًا")}، والمطابق في الورقة: ${countWord(n, "نص واحد", "نصان", "نصوص", "نصًا")}"
                    else -> "أُضيف ${countWord(ok.size, "خط واحد", "خطان", "خطوط", "خطًا")} إلى «خطوطك» في الأعلى" })
                if (ok.size == 1 && ok[0].arabic == hasArabic(sample)) pick(ok[0].key)
            } finally { busy = false }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("اختيار الخط", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("يبقى الحجم واللون والمكان كالأصل", color = Sub, fontSize = 12.sp)
        }
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(Color(item.ink)).border(1.dp, Edge, RoundedCornerShape(7.dp)))
    }
    val ok = Fonts.candidates(sample)
    val mine = ok.filter { it.user }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { FontRow(null, "تلقائي · ${Fonts.get(item.font).label}", Fonts.get(item.font), sample, null, cur == null) { pick(null) } }
        val nr = near
        if (nr == null) item { Text("تجري مقارنة الخطوط بنص الورقة…", color = Mute, fontSize = 12.sp, modifier = Modifier.padding(6.dp)) }
        else if (nr.isNotEmpty()) {
            item { Text("الأقرب إلى هذا النص", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
            items(nr, key = { "n" + it.first.key }) { (f, pc) -> FontRow(f.key, f.label, f, sample, pc, cur == f.key) { pick(f.key) } }
        }
        if (mine.isNotEmpty()) {
            item { Text("خطوطك", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
            items(mine, key = { "u" + it.key }) { f -> FontRow(f.key, f.label, f, sample, null, cur == f.key) { pick(f.key) } }
        }
        item { Text("كل الخطوط · ${ok.size - mine.size}", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
        items(ok.filter { !it.user }, key = { "a" + it.key }) { f -> FontRow(f.key, f.label, f, sample, null, cur == f.key) { pick(f.key) } }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        GhostButton("إضافة خط من الهاتف", Modifier.weight(1.3f), Icons.Rounded.Add, busy = busy) { add.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) }
        GoldButton("رجوع", Modifier.weight(1f), Icons.Rounded.ArrowForward) { back() }
    }
    Text("خطوط Word مثل Simplified Arabic موجودة في الحاسوب (مجلد Fonts). انسخ ملف الخط إلى الهاتف وأضفه مرة واحدة، ويبقى داخل التطبيق فقط", color = Mute, fontSize = 11.sp, lineHeight = 15.sp)
}

@Composable private fun FontRow(key: String?, label: String, f: Face, sample: String, pc: Int?, on: Boolean, click: () -> Unit) {
    val fam = remember(f.key) { runCatching { androidx.compose.ui.text.font.FontFamily(f.tf) }.getOrNull() }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFF1F1A10) else Card)
        .border(if (on) 1.5.dp else 1.dp, if (on) Gold else Edge, RoundedCornerShape(14.dp))
        .press(desc = "خط $label") { click() }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(sample.take(40), fontFamily = fam, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) GoldLight else Color.White)
            Text(label, color = Sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (pc != null) Text("مطابق $pc٪", color = if (pc >= 70) Green else Sub, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (on) Icon(Icons.Rounded.Check, null, tint = Gold, modifier = Modifier.padding(start = 6.dp))
    }
}
