package ly.emad.khana

import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun ago(t: Long): String {
    val d = (System.currentTimeMillis() - t) / 60000
    return when { d < 1 -> "الآن"; d < 60 -> "قبل ${countWord(d.toInt(), "دقيقة واحدة", "دقيقتين", "دقائق", "دقيقة")}"; d < 24 * 60 -> "اليوم ${SimpleDateFormat("HH:mm", Locale.US).format(Date(t))}"; d < 48 * 60 -> "أمس"; else -> SimpleDateFormat("d/M/yyyy", Locale.US).format(Date(t)) }
}

fun kindName(k: Kind) = when (k) { Kind.IMAGE -> "صورة"; Kind.PDF -> "PDF"; Kind.DOCX -> "Word" }

@Composable fun HomeScreen(tab0: Int) {
    var tab by rememberSaveable { mutableIntStateOf(tab0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.weight(1f)) { if (tab == 0) Templates() else Outputs() }
        BottomBar(tab) { tab = it }
    }
}

@Composable private fun BottomBar(tab: Int, set: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().height(70.dp)) {
        listOf(Triple("نماذجي", Icons.Rounded.Description, 0), Triple("تحويل الملفات", Icons.Rounded.SyncAlt, 2), Triple("المخرجات", Icons.Rounded.Download, 1)).forEach { (t, ic, i) ->
            val on = tab == i
            Column(Modifier.weight(1f).fillMaxHeight().press(desc = t) { if (i == 2) { if (Nav.top is Scr.Home) Nav.go(Scr.Convert) } else set(i) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.width(28.dp).height(3.dp).clip(CircleShape).background(if (on) Gold else Color.Transparent)); Spacer(Modifier.height(8.dp))
                Icon(ic, null, Modifier.size(24.dp), tint = if (on || i == 2) Gold else Mute)
                Text(t, color = if (on) Gold else if (i == 2) GoldLight else Mute, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Templates() {
    var menu by remember { mutableStateOf<Template?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Title("نماذجي", "نماذجك التي صممتها، املأها وعدّلها من الهاتف") }
        if (Converter.run != null) item { ConvertCard() }
        item { NanoCard() }
        item { Spacer(Modifier.height(4.dp)); GoldButton("نموذج جديد", Modifier.fillMaxWidth(), Icons.Rounded.Add) { Pick.open = true } }
        if (Store.templates.isEmpty()) item { Empty(Icons.Rounded.Description, "لا توجد نماذج بعد", "صوّر نموذجك أو اختر صورة أو ملف PDF أو Word، وسنحوّله إلى نصوص قابلة للتعديل") }
        else item { Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("النماذج المحفوظة", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f)); Text(countWord(Store.templates.size, "نموذج واحد", "نموذجان", "نماذج", "نموذجًا"), color = Mute, fontSize = 13.sp)
        } }
        items(Store.templates, key = { it.id }) { t -> TemplateCard(t, { Store.touch(t); Nav.go(Scr.Edit(t.id)) }, { menu = t }) }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).panel(18.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp), tint = Gold); Spacer(Modifier.width(12.dp))
                Column { Text("الأصل لا يتغيّر أبدًا", fontWeight = FontWeight.Bold, fontSize = 15.sp); Text("كل تعديل يُنشئ نسخة جديدة في «المخرجات»، وكل شيء داخل هاتفك دون إنترنت", color = Sub, fontSize = 13.sp, lineHeight = 19.sp) }
            }
        }
    }
    TemplateMenu(menu) { menu = null }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun TemplateCard(t: Template, open: () -> Unit, more: () -> Unit) {
    val thumb = remember(t.id) { if (t.kind == Kind.DOCX) null else Thumbs.get(t.page(0)) }
    Row(Modifier.fillMaxWidth().panel(20.dp).combinedClickable(onClick = open, onLongClick = more).semantics { contentDescription = "نموذج ${t.name}" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        DocThumb(thumb, t.kind)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${kindName(t.kind)} · ${countWord(t.items.size, "نص واحد", "نصان", "نصوص", "نصًا")} · ${ago(t.used)}", color = Sub, fontSize = 12.5.sp)
        }
        RoundIcon(Icons.Rounded.MoreVert, "خيارات ${t.name}", Sub, 36.dp, more)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(RoundedCornerShape(13.dp)).background(GoldBrush).press(desc = "تعديل ${t.name}", onClick = open).padding(horizontal = 16.dp, vertical = 9.dp)) { Text("تعديل", color = Night, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
    }
}

@Composable fun DocThumb(b: ImageBitmap?, kind: Kind, w: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(Modifier.width(w).height(w * 1.3f).clip(RoundedCornerShape(7.dp)).background(PaperC), Alignment.Center) {
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (kind == Kind.DOCX) Text("W", color = Color(0xFF2B579A), fontWeight = FontWeight.Bold, fontSize = 22.sp)
        else Icon(Icons.Rounded.Description, null, tint = Mute)
    }
}

@Composable private fun TemplateMenu(t: Template?, close: () -> Unit) {
    var rename by remember { mutableStateOf(false) }
    var name by remember(t) { mutableStateOf(t?.name ?: "") }
    var confirm by remember(t) { mutableStateOf(false) }
    Sheet(t != null, { rename = false; close() }) {
        val tt = t ?: return@Sheet
        Text(tt.name, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        if (rename) {
            Field(name, { name = it }, "اسم النموذج")
            GoldButton("حفظ الاسم", Modifier.fillMaxWidth()) { Store.rename(tt, name); rename = false; close() }
        } else {
            MenuRow(Icons.Rounded.Edit, "تعديل وإصدار نسخة") { close(); Store.touch(tt); Nav.go(Scr.Edit(tt.id)) }
            MenuRow(Icons.Rounded.CleaningServices, "تفريغ (مسح البيانات وإبقاء التصميم)") { close(); Nav.go(Scr.Edit(tt.id, blank = true)) }
            MenuRow(Icons.Rounded.DriveFileRenameOutline, "تغيير الاسم") { rename = true }
            if (!confirm) MenuRow(Icons.Rounded.DeleteOutline, "حذف النموذج", Alarm) { confirm = true }
            else GoldButton("تأكيد الحذف (تبقى النسخ الصادرة عنه)", Modifier.fillMaxWidth()) { Store.delete(tt); close(); Nav.say("حُذف «${tt.name}»") }
        }
    }
}

@Composable fun MenuRow(icon: ImageVector, t: String, color: Color = Ivory, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).press(desc = t, onClick = onClick).padding(vertical = 14.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (color == Ivory) Gold else color); Spacer(Modifier.width(14.dp)); Text(t, color = color, fontSize = 16.sp)
    }
}

@Composable fun Field(v: String, set: (String) -> Unit, label: String, modifier: Modifier = Modifier, single: Boolean = true, focus: androidx.compose.ui.focus.FocusRequester? = null, done: () -> Unit = {}) {
    OutlinedTextField(v, set, modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier), label = { Text(label) }, singleLine = single,
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Tajawal, fontSize = 18.sp, color = Ivory),
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done() }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Edge, focusedLabelColor = Gold, unfocusedLabelColor = Sub, cursorColor = Gold, focusedContainerColor = Card2, unfocusedContainerColor = Card2))
}

/** لوحة تطلع من تحت. */
@Composable fun Sheet(open: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { close() })
    }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        AnimatedVisibility(open, enter = slideInVertically(spring(.85f, 500f)) { it }, exit = slideOutVertically(tween(180)) { it }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color(0xFF111723))
                .border(1.dp, Gold.copy(alpha = .25f), RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).clickable(enabled = false) {}
                .navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp).clip(CircleShape).background(Color(0xFF3A4456)))
                content()
            }
        }
    }
}

@Composable fun SourceSheet(open: Boolean, close: () -> Unit, pick: (String) -> Unit) {
    Sheet(open, close) {
        Text("نموذج جديد", fontWeight = FontWeight.Bold, fontSize = 21.sp); Text("اختر المصدر", color = Sub, fontSize = 14.sp)
        val src = listOf(Triple("cam", "تصوير بالكاميرا", Icons.Rounded.PhotoCamera) to "مع قص الحواف وتعديل الورقة", Triple("img", "صورة من الاستوديو", Icons.Rounded.Image) to "JPG · PNG · لقطة شاشة",
            Triple("pdf", "ملف PDF", Icons.Rounded.PictureAsPdf) to "حتى 10 صفحات", Triple("word", "ملف Word", Icons.Rounded.Article) to "DOCX، يُعدَّل نصه مباشرة")
        src.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                row.forEach { (t, n) -> val (k, title, ic) = t
                    Column(Modifier.weight(1f).panel(22.dp, k == "cam").press(desc = title) { pick(k) }.padding(vertical = 18.dp, horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(Card2).border(1.dp, Gold.copy(alpha = .4f), CircleShape), Alignment.Center) { Icon(ic, null, Modifier.size(28.dp), tint = Gold) }
                        Spacer(Modifier.height(10.dp)); Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center)
                        Text(n, color = Sub, fontSize = 11.5.sp, textAlign = TextAlign.Center, lineHeight = 16.sp)
                    }
                }
            }
        }
        Text("تصلك النتيجة بالصيغة نفسها: الصورة صورة، وPDF ملف PDF، وWord ملف Word", color = GoldLight, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(vertical = 4.dp))
    }
}

@Composable private fun Outputs() {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Title("المخرجات", "كل نسخة عدّلتها، والأصل محفوظ في «نماذجي»") }
        if (Store.outputs.isEmpty()) item { Empty(Icons.Rounded.Download, "لا توجد نسخ بعد", "افتح نموذجًا، وعدّل ما تريد، ثم اضغط «حفظ نسخة جديدة»") }
        items(Store.outputs, key = { it.id }) { o ->
            val thumb = remember(o.id) { if (o.kind == Kind.DOCX) null else Thumbs.get(o.page(0)) }
            Row(Modifier.fillMaxWidth().panel(20.dp, o === Store.outputs.firstOrNull()).press(desc = "نسخة ${o.name}") { Nav.go(Scr.Result(o.id)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                DocThumb(thumb, o.kind, 50.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.name, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(o.changes.firstOrNull() ?: "", color = Green, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${kindName(o.kind)} · ${ago(o.created)}", color = Mute, fontSize = 12.sp)
                }
                Icon(Icons.Rounded.ChevronLeft, null, tint = Gold)
            }
        }
    }
}

/** شاشة القراية: النموذج وخط ذهبي يمسحه وهو يقرا النصوص. */
@Composable fun ReadingScreen(s: Scr.Reading) {
    val c = LocalContext.current
    var err by remember { mutableStateOf<String?>(null) }
    var prog by remember { mutableStateOf("يجري فتح الملف…") }
    val t = rememberInfiniteTransition(label = "scan"); val y by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    LaunchedEffect(s) {
        runCatching {
            Store.import(c, s.uri, s.name) { i, n -> prog = if (n > 1) "تجري قراءة الصفحة ${i + 1} من $n…" else "تجري قراءة نصوص النموذج…" }
        }.onSuccess { tpl ->
            Nav.replace(Scr.Edit(tpl.id))
            Nav.say(if (tpl.items.isEmpty()) "لم نعثر على نصوص واضحة، ويمكنك إضافة الخانات يدويًا" else "جاهز للتعديل: ${countWord(tpl.items.size, "نص واحد", "نصان", "نصوص", "نصًا")}")
        }.onFailure { e -> err = if (e is IllegalStateException || e is IllegalArgumentException) e.message ?: "حدث خطأ أثناء قراءة الملف" else "تعذّرت قراءة الملف. جرّب فتحه من «نموذج جديد» في خانة" }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.width(210.dp).height(280.dp).clip(RoundedCornerShape(10.dp)).background(PaperC)) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0 until 9) { val yy = size.height * (.14f + i * .09f); drawLine(Color(0xFF9A958C), Offset(size.width * .12f, yy), Offset(size.width * (if (i % 3 == 0) .55f else .88f), yy), 5f) }
                if (err == null) {
                    val yy = size.height * y
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Gold.copy(alpha = .35f)), startY = yy - 70f, endY = yy), Offset(0f, yy - 70f), androidx.compose.ui.geometry.Size(size.width, 70f))
                    drawLine(Gold, Offset(0f, yy), Offset(size.width, yy), 5f)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        if (err == null) {
            Text(prog, fontWeight = FontWeight.Bold, fontSize = 19.sp); Text("كل شيء داخل هاتفك، دون إنترنت", color = Sub, fontSize = 14.sp)
        } else {
            Text("تعذّر فتح الملف", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Alarm); Text(err!!, color = Sub, fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp)); GhostButton("رجوع", Modifier.fillMaxWidth()) { Nav.back() }
        }
    }
}


/** حالة جيمناي نانو في الهاتف: شغّال، ولا ينفع ينزّل، ولا يتنزّل. لو الهاتف ما فيهوش ما يبانش شي. */
@Composable private fun NanoCard() {
    var st by remember { mutableStateOf<Nano.State?>(null) }
    var got by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { st = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Nano.check() } }
    val s = st ?: return
    if (s == Nano.State.NONE) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Gold.copy(alpha = .35f), RoundedCornerShape(18.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.AutoAwesome, null, tint = Gold)
        Column(Modifier.weight(1f)) {
            Text(when (s) { Nano.State.READY -> "جيمناي نانو يعمل"; Nano.State.DOWNLOADING -> "جيمناي نانو قيد التنزيل"; else -> "جيمناي نانو متاح لهاتفك" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(when (s) {
                Nano.State.READY -> "يتعرّف على نوع الخط داخل هاتفك، دون إنترنت أو خادم"
                Nano.State.DOWNLOADING -> if (got > 0) "نُزّل ${got / 1_000_000} ميغابايت، أبقِ التطبيق مفتوحًا" else "يكتمل تلقائيًا، ثم يعمل دون إنترنت"
                else -> "يُنزَّل مرة واحدة من جوجل، ثم يعمل دون إنترنت. لا تُرسل أي بيانات من هاتفك"
            }, color = Sub, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (s == Nano.State.DOWNLOADABLE) GhostButton("تفعيل", Modifier.width(92.dp), height = 40.dp) {
            st = Nano.State.DOWNLOADING
            Nav.scope.launch {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Nano.download { got = it } }
                st = Nano.state; Nav.say(if (ok) "جيمناي نانو جاهز" else "لم يكتمل التنزيل. أعد المحاولة عبر شبكة واي فاي", !ok)
            }
        }
    }
}
