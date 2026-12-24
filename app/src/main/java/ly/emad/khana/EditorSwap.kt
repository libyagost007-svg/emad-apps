package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** صورة رجعت من جيمناي (مشاركة → خانة)، تستنى النموذج يتفتح. */
object GeminiInbox { var uri by mutableStateOf<Uri?>(null) }

/** تحت وهو يحدد الكلمات: كل كلمة بروحها ولا كلهم بكلمة وحدة، وكم حدد، وزر «شن يخرج مكانهم؟». */
@Composable fun PickFooter(st: EditorState) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("كل كلمة على حدة", !st.merge) { st.merge = false; st.typed.clear() }
            Choice("الكل بكلمة واحدة", st.merge) { st.merge = true; st.typed.clear() }
        }
        val n = st.picked.size
        Text(if (n == 0) "المس الكلمات التي تريد استبدالها" else "المحدد: ${countWord(n, "كلمة واحدة", "كلمتان", "كلمات", "كلمة")}. المس الكلمة مجددًا لإلغائها",
            Modifier.semantics { contentDescription = "عدد الكلمات المحددة: $n" }, color = if (n == 0) Sub else GoldLight, fontSize = 13.sp)
        GoldButton(if (n == 0) "حدد كلمة على الأقل" else "كتابة البديل · ${if (st.merge) 1 else st.groups().size}", Modifier.fillMaxWidth(), Icons.Rounded.Edit, n > 0) { st.live = true }
    }
}

/**
 * مباشر: فوق الأصل (ما يتلمسش)، تحت المخرج يتبدّل مع كل حرف، وتحتهم خانة لكل مكان.
 * نوريوا الجزء اللي فيه الكلمات بس (مكبّر)، وزر يوري الصفحة كاملة.
 */
@Composable fun LivePane(st: EditorState) {
    val info = st.tpl.pages.getOrNull(st.page) ?: return
    var whole by remember { mutableStateOf(false) }
    val ws = st.pageWords(); val gs = st.groups()
    val boxes = st.picked.mapNotNull { ws[it]?.box }
    val area = remember(st.picked.toList(), whole) {
        if (whole || boxes.isEmpty()) RectF(0f, 0f, info.w.toFloat(), info.h.toFloat()) else {
            val u = RectF(boxes[0]); boxes.forEach { u.union(it) }
            val h = max(20f, boxes.maxOf { it.height() })
            RectF(0f, max(0f, u.top - h * 2.2f), info.w.toFloat(), min(info.h.toFloat(), u.bottom + h * 2.2f))
        }
    }
    var orig by remember { mutableStateOf<ImageBitmap?>(null) }
    var out by remember { mutableStateOf<ImageBitmap?>(null) }
    val key = st.draft(); val sw = st.swaps.toList(); val ed = st.edits.toMap()
    LaunchedEffect(area) { orig = withContext(Dispatchers.Default) { crop(st.src(st.page), area).asImageBitmap() } }
    LaunchedEffect(area, key, sw, ed) {
        delay(if (out == null) 0 else 220)
        out = withContext(Dispatchers.Default) {
            val its = st.pageItems(); val touched = st.picked.map { (it / 1000).toInt() }.toSet()
            val e = ed.filterKeys { k -> its.any { it.id == k } && k !in touched }
            val all = sw.filter { it.page == st.page && it.words.none { k -> k in st.picked } } + key
            crop(Render.page(st.src(st.page), its, e, st.tpl.glyphs.filter { it.page == st.page }, swaps = all), area).asImageBitmap()
        }
        st.liveInfo = key.joinToString(" ") { it.text }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val note = st.aiNote
        if (note != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).border(1.dp, (if (st.aiBad) Amber else Green).copy(alpha = .5f), RoundedCornerShape(14.dp))
            .semantics { contentDescription = "جيمناي: $note" }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (st.aiBusy) Icons.Rounded.AutoAwesome else if (st.aiBad) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, null, tint = if (st.aiBad) Amber else Green)
            Spacer(Modifier.width(8.dp)); Text(note, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الأصل", color = Sub, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("مفتاح جيمناي", Modifier.clip(CircleShape).background(Card2).press(desc = "مفتاح جيمناي") { st.keySheet = true }.padding(horizontal = 12.dp, vertical = 5.dp), color = Gold, fontSize = 12.sp)
            Spacer(Modifier.width(6.dp))
            Text(if (whole) "الكلمات فقط" else "الصفحة كاملة", Modifier.clip(CircleShape).background(Card2).press(desc = "تبديل العرض") { whole = !whole }.padding(horizontal = 12.dp, vertical = 5.dp), color = Gold, fontSize = 12.sp)
        }
        Pane(orig, area, "الأصل")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("النتيجة", color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("مباشر", Modifier.clip(CircleShape).background(Green.copy(alpha = .15f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Pane(out, area, "النتيجة المباشرة: ${st.liveInfo}")
        val n = if (st.merge) 1 else gs.size
        for (i in 0 until n) {
            val g = gs.getOrNull(i) ?: continue
            val old = if (st.merge) gs.joinToString(" و") { st.oldText(it) } else st.oldText(g)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Edge, RoundedCornerShape(16.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Gold), Alignment.Center) { Text("${i + 1}", color = Night, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    Spacer(Modifier.width(8.dp))
                    Text(if (st.merge) "حذف: $old" else "الحالي: $old", color = Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Field(st.typed[i] ?: "", { st.type(i, it) }, if (st.merge) "النص البديل عنها" else "النص البديل", Modifier.padding(top = 6.dp))
            }
        }
        if (st.merge && gs.size > 1) Text("يُكتب النص الجديد مكان أول كلمة لمستها، وتُمسح البقية", color = Mute, fontSize = 12.sp)
        Text("اترك الخانة فارغة لمسح الكلمة فقط", color = Mute, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable private fun Pane(img: ImageBitmap?, area: RectF, desc: String) {
    val ratio = (area.width() / max(1f, area.height())).coerceIn(.4f, 6f)
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color(0xFF070A10)).semantics { contentDescription = desc }, Alignment.Center) {
        if (img != null) Image(img, desc, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) else Text("لحظة…", color = Sub)
    }
}

fun crop(b: Bitmap, r: RectF): Bitmap {
    val l = r.left.toInt().coerceIn(0, b.width - 1); val t = r.top.toInt().coerceIn(0, b.height - 1)
    return Bitmap.createBitmap(b, l, t, r.width().toInt().coerceIn(1, b.width - l), r.height().toInt().coerceIn(1, b.height - t))
}

/** تحت في المباشر: جيمناي يضبطها (ببلاش)، ولا يرسمها (مدفوع)، ولا طبّق. */
@Composable fun LiveFooter(st: EditorState) {
    val c = LocalContext.current
    Column(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val ok = st.ready()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            GhostButton("ضبط بجيمناي · مجانًا", Modifier.weight(1.45f), Icons.Rounded.AutoAwesome, ok && !st.aiBusy, st.aiBusy, height = 48.dp) { runAi(c, st, false) }
            GhostButton("رسم \$", Modifier.weight(1f), Icons.Rounded.Brush, ok && !st.aiBusy, height = 48.dp) { if (!ApiKey.has(c)) st.keySheet = true else st.payAsk = true }
        }
        GoldButton("تطبيق", Modifier.fillMaxWidth(), Icons.Rounded.Check, ok && !st.aiBusy, height = 50.dp) { st.commit() }
        if (!ok) Text("اكتب النص البديل لكل كلمة (أو اتركه فارغًا لمسحها)", color = Mute, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** يشغّل جيمناي على الأماكن المحددة. أي غلط: رسالة واضحة، والمعاينة تقعد بكتابة خانة. */
fun runAi(c: android.content.Context, st: EditorState, paid: Boolean) {
    if (!ApiKey.has(c)) { st.keySheet = true; return }
    val list = st.draft(); if (list.isEmpty() || st.aiBusy) return
    st.aiBusy = true; st.aiBad = false; st.aiNote = if (paid) "يرسم جيمناي…" else "يفحص جيمناي الخط…"
    Nav.scope.launch {
        try {
            val notes = ArrayList<String>(); var bad = false
            withContext(Dispatchers.IO) {
                val key = ApiKey.load(c)
                list.forEachIndexed { i, s ->
                    if (!paid && s.text.isBlank()) return@forEachIndexed
                    val d = if (paid) AiEdit.paid(c, st.tpl, s, st.words(s.page), st.src(s.page), key) else AiEdit.free(st.tpl, s, st.words(s.page), st.src(s.page), key)
                    withContext(Dispatchers.Main) { st.tuned[i] = d.swap }
                    notes += d.note; if (!d.ok) bad = true
                }
            }
            st.aiNote = notes.joinToString("\n").ifBlank { null }; st.aiBad = bad
        } catch (e: GeminiApi.Fail) { st.aiNote = e.why; st.aiBad = true; if (e is GeminiApi.Fail.BadKey || e is GeminiApi.Fail.NoKey) st.keySheet = true }
        catch (e: Throwable) { if (e is kotlinx.coroutines.CancellationException) throw e; st.aiNote = "لم يستجب جيمناي. أكملت خانة العمل بدونه"; st.aiBad = true }
        finally { st.aiBusy = false }
    }
}

/** مفتاح جيمناي: يتلصق مرة، يتجرّب، وينحفظ مقفول بقفل الهاتف. */
@Composable fun KeySheet(st: EditorState) = KeySheet(st.keySheet) { st.keySheet = false }

/** page: تُفتح من تحويل الملفات، وهناك تُرسل صورة الصفحة كاملة لا شريط الكلمة. */
@Composable fun KeySheet(open: Boolean, page: Boolean = false, close: () -> Unit) {
    val c = LocalContext.current
    var v by remember(open) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember(open) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val cur = remember(open) { if (open) ApiKey.load(c) else null }
    Sheet(open, close) {
        Text("مفتاح جيمناي", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("احصل عليه مرة واحدة مجانًا من موقع Google AI Studio بحسابك، دون بطاقة. يُحفظ محميًا بقفل الهاتف، ولا يُرسل إلا إلى جوجل.", color = Sub, fontSize = 13.sp, lineHeight = 19.sp)
        if (cur != null) Text("المفتاح المحفوظ: ${ApiKey.masked(cur)}", color = GoldLight, fontSize = 13.sp)
        Field(v, { v = it.trim() }, if (cur == null) "الصق المفتاح هنا" else "الصق مفتاحًا جديدًا")
        msg?.let { (t, bad) -> Text(t, color = if (bad) Alarm else Green, fontSize = 13.sp) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            GhostButton("مسح المفتاح", Modifier.weight(1f), Icons.Rounded.DeleteOutline, cur != null, color = Alarm) { ApiKey.clear(c); close(); Nav.say("مُسح مفتاح جيمناي من الهاتف") }
            GoldButton("حفظ وتجربة", Modifier.weight(1.3f), Icons.Rounded.Check, v.length >= 20, busy) {
                busy = true
                Nav.scope.launch {
                    try {
                        val r = withContext(Dispatchers.IO) { runCatching { GeminiApi.test(v) } }
                        val f = r.exceptionOrNull() as? GeminiApi.Fail
                        when {
                            r.isSuccess || f is GeminiApi.Fail.Quota -> { ApiKey.save(c, v); close(); Nav.say("المفتاح يعمل، وقد حُفظ") }
                            f is GeminiApi.Fail.Offline -> { ApiKey.save(c, v); msg = "حُفظ المفتاح، وتعذّرت تجربته لعدم وجود اتصال بالإنترنت" to false }
                            f is GeminiApi.Fail.BadKey -> msg = "هذا المفتاح غير صحيح. انسخه مجددًا من AI Studio" to true
                            else -> msg = (f?.why ?: "تعذّرت تجربة المفتاح حاليًا") to true
                        }
                    } finally { busy = false }
                }
            }
        }
        Text(if (page) "في تحويل الملفات تُرسل صورة الصفحة كاملة، بعد موافقتك كل مرة. وفي الخطة المجانية قد تستخدمها جوجل لتحسين منتجاتها."
            else "في الخطة المجانية، تستخدم جوجل الشريط المُرسل إليها لتحسين خدماتها، ولا تستخدمه في المدفوعة. لا تُرسل الورقة كاملة.", color = Mute, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

/** قبل الرسم المدفوع: السعر قدامه، وما يمشي شي إلا بضغطة «ارسمها». */
@Composable fun PaySheet(st: EditorState) {
    val c = LocalContext.current
    val n = if (st.payAsk) st.draft().size else 0
    val price = "%.3f".format(java.util.Locale.US, n * GeminiApi.PRICE)
    Sheet(st.payAsk, { st.payAsk = false }) {
        Text("الرسم بجيمناي المدفوع؟", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(if (n == 1) "سيرسم جيمناي الكلمة الجديدة بنفسه" else "سيرسم جيمناي ${countWord(n, "مكانًا واحدًا", "مكانين", "أماكن", "مكانًا")} بنفسه", color = Sub, fontSize = 13.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1F1A10)).border(1.5.dp, Gold, RoundedCornerShape(16.dp)).padding(14.dp)) {
            Text("السعر", color = Sub, fontSize = 12.sp)
            Text("$price دولار", color = GoldLight, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("${GeminiApi.PRICE} دولار لكل مكان، من حسابك في جوجل. تحتسبه جوجل حتى لو كانت الرسمة غير صحيحة.", color = Sub, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Text("يُرسل شريط الكلمة فقط، لا الورقة. وإذا أخطأ جيمناي في الكتابة، تنبّهك خانة قبل التطبيق.", color = Mute, fontSize = 12.sp, lineHeight = 17.sp)
        Text("السعر من صفحة أسعار جوجل: ${GeminiApi.PRICING_URL}", color = Mute, fontSize = 11.sp)
        GoldButton("رسم · $price\$", Modifier.fillMaxWidth(), Icons.Rounded.Brush) { st.payAsk = false; runAi(c, st, true) }
        GhostButton("لا، لتكتبها خانة مجانًا", Modifier.fillMaxWidth(), height = 46.dp) { st.payAsk = false }
    }
}

/**
 * رجعت صورة من جيمناي: نركّبوا الشرائط في مكانها ونوريوه شن قرينا في كل شريط.
 * لو الصورة مش من جيمناي (صورة نموذج جديد)، زر يفتحها نموذج جديد.
 */
@Composable fun GeminiInbox(st: EditorState) {
    val c = LocalContext.current
    val u = GeminiInbox.uri
    var busy by remember { mutableStateOf(false) }
    val job = remember(st.tpl.id, u, st.gem) { Gemini.pending(c)?.takeIf { it.tpl == st.tpl.id } }
    fun take(uri: Uri) {
        val j = Gemini.pending(c)?.takeIf { it.tpl == st.tpl.id } ?: return
        busy = true
        Nav.scope.launch {
            try {
                val img = withContext(Dispatchers.IO) { Gemini.decode(c, uri) }
                if (img == null) { Nav.say("تعذّر فتح الصورة", true); return@launch }
                st.gem = withContext(Dispatchers.Default) { Gemini.receive(c, j, img) }
            } finally { busy = false }
        }
    }
    LaunchedEffect(u) { if (u != null) { GeminiInbox.uri = null; take(u) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { x -> if (x != null) take(x) }
    // مستني صورة جيمناي (مثلاً نزّلها للصور بدل ما يشاركها)
    if (job != null && st.gem == null && !st.picking) {
        Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
            Row(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 150.dp).clip(RoundedCornerShape(16.dp)).background(Card2).border(1.dp, Gold.copy(alpha = .4f), RoundedCornerShape(16.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("في انتظار الصورة من جيمناي", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("شاركها إلى خانة، أو اخترها من الصور إن نزّلتها", color = Sub, fontSize = 12.sp)
                }
                GhostButton("اختيار", Modifier.width(96.dp), busy = busy, height = 40.dp) { gallery.launch("image/*") }
                Icon(Icons.Rounded.Close, "إلغاء طلب جيمناي", Modifier.clip(CircleShape).press(desc = "إلغاء طلب جيمناي") { Gemini.clear(c); st.gem = null; Nav.say("أُلغي طلب جيمناي") }.padding(4.dp), tint = Sub)
            }
        }
    }
    val g = st.gem
    Sheet(g != null, { st.gem = null }) {
        if (g == null) return@Sheet
        val bad = g.backs.count { !it.ok }
        Text(if (bad == 0) "وصلت الكلمات من جيمناي" else "وصلت الكلمات. غير مطابق لطلبك: ${countWord(bad, "شريط واحد", "شريطان", "شرائط", "شريطًا")}", fontWeight = FontWeight.Bold, fontSize = 19.sp)
        if (g.sizeOff) Text("وصلت الصورة بمقاس مختلف، ورُكّبت على المقاس الأصلي. قارنها جيدًا قبل الحفظ", color = Amber, fontSize = 13.sp)
        for (b in g.backs) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (b.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, tint = if (b.ok) Green else Amber)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("${b.strip.n}) ${b.strip.old} ← ${b.strip.text.ifBlank { "(ستُمسح)" }}", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (b.ok) "قُرئت: ${b.read.ifBlank { "فارغة" }}" else "قُرئت: «${b.read.ifBlank { "لا شيء" }}»", color = Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("لم تُمس بقية الورقة، وتُركّب الشرائط في مكانها وحجمها بالضبط", color = Mute, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            GhostButton("تعديل في التطبيق", Modifier.weight(1f)) {
                st.commit(g.backs.map { Swap(it.strip.page, it.strip.words, it.strip.old, it.strip.text) }); Gemini.clear(c); st.gem = null
            }
            GoldButton("تركيب", Modifier.weight(1f), Icons.Rounded.Check) { st.commit(g.swaps); Gemini.clear(c); st.gem = null; Nav.say("رُكّبت الكلمات. راجع النتيجة ثم احفظها") }
        }
        GhostButton("هذه صورة نموذج جديد، وليست من جيمناي", Modifier.fillMaxWidth(), height = 42.dp) { st.gem = null; u?.let { Nav.go(Scr.Reading(it)) } }
    }
}
