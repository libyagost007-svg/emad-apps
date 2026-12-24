package ly.emad.khana

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** النسخة الجديدة: مقارنة بالأصل، وحفظ PDF، وإرسال صورة لأي تطبيق، وملف Word. */
@Composable fun ResultScreen(id: String) {
    val o = Store.outputs.firstOrNull { it.id == id } ?: run { LaunchedEffect(Unit) { Nav.back() }; return }
    val t = Store.tpl(o.tpl)
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var showOrig by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmDel by remember { mutableStateOf(false) }
    fun run(tag: String, f: suspend () -> Unit) {
        if (busy != null) return; busy = tag
        Nav.scope.launch { try { runCatching { f() }.onFailure { if (it !is kotlinx.coroutines.CancellationException) Nav.say(it.message ?: "حدث خطأ", true) } } finally { busy = null } }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { Nav.back() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(o.name, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${kindName(o.kind)} · ${ago(o.created)}", color = Sub, fontSize = 13.sp)
            }
            RoundIcon(Icons.Rounded.DeleteOutline, "حذف النسخة", Alarm, 38.dp) { confirmDel = true }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (o.kind != Kind.DOCX) {
                Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(4.dp)) {
                    listOf(false to "الجديدة", true to "الأصل").forEach { (orig, l) ->
                        val on = showOrig == orig
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (on) GoldBrush else androidx.compose.ui.graphics.SolidColor(Color.Transparent)).press(desc = l) { showOrig = orig }, Alignment.Center) {
                            Text(l, color = if (on) Night else Sub, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
                val f = if (showOrig) t?.page(page) else o.page(page)
                val img = remember(f?.path, showOrig) { f?.let { Thumbs.get(it, 1600) } }
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF070A10)).padding(8.dp).semantics { contentDescription = if (showOrig) "الصفحة الأصلية" else "الصفحة الجديدة" }, Alignment.Center) {
                    if (img != null) Image(img, null, Modifier.fillMaxWidth().aspectRatio(img.width.toFloat() / img.height), contentScale = ContentScale.Fit)
                    else Text(if (showOrig) "حُذف النموذج الأصلي" else "الصفحة مفقودة", color = Sub, modifier = Modifier.padding(40.dp))
                }
                if (o.pages > 1) Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    RoundIcon(Icons.Rounded.ChevronRight, "الصفحة السابقة", if (page > 0) Gold else Mute, 38.dp) { if (page > 0) page-- }
                    Text("صفحة ${page + 1} من ${o.pages}", Modifier.padding(horizontal = 14.dp), color = Sub)
                    RoundIcon(Icons.Rounded.ChevronLeft, "الصفحة التالية", if (page < o.pages - 1) Gold else Mute, 38.dp) { if (page < o.pages - 1) page++ }
                }
            } else {
                Row(Modifier.fillMaxWidth().panel(20.dp, true).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    DocThumb(null, Kind.DOCX, 54.dp); Spacer(Modifier.width(14.dp))
                    Column { Text("ملف Word جاهز", fontWeight = FontWeight.Bold, fontSize = 17.sp); Text("بخطوطه وتنسيقه الأصليين، ولم يتغيّر إلا النص الذي عدّلته", color = Sub, fontSize = 13.sp, lineHeight = 19.sp) }
                }
            }
            Column(Modifier.fillMaxWidth().panel(18.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("التغييرات", color = Sub, fontSize = 13.sp)
                o.changes.take(12).forEach { Text(it, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (o.changes.size > 12) Text("و${o.changes.size - 12} غيرها", color = Mute, fontSize = 13.sp)
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF0C111B)).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (o.kind == Kind.DOCX) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldButton("حفظ Word", Modifier.weight(1f), Icons.Rounded.Download, busy = busy == "sw") { run("sw") { withContext(Dispatchers.IO) { Store.download(Store.word(o), Store.mimeDocx) }; Nav.say("حُفظ في التنزيلات، مجلد «خانة»") } }
                    GoldButton("إرسال Word", Modifier.weight(1f), Icons.Rounded.Share, busy = busy == "shw") { run("shw") { val f = withContext(Dispatchers.IO) { Store.word(o) }; c.startActivity(Store.shareIntent(listOf(f), Store.mimeDocx, o.name)) } }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldButton("حفظ PDF", Modifier.weight(1f), Icons.Rounded.PictureAsPdf, busy = busy == "pdf") { run("pdf") { withContext(Dispatchers.IO) { Store.download(Store.pdf(o), "application/pdf") }; Nav.say("حُفظ PDF في التنزيلات، مجلد «خانة»") } }
                    GoldButton("إرسال كصورة", Modifier.weight(1f), Icons.Rounded.Share, busy = busy == "img") {
                        run("img") { val fs = withContext(Dispatchers.IO) { Store.images(o) }; c.startActivity(Store.shareIntent(fs, if (o.ext == "jpg") "image/jpeg" else "image/png", o.name)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("حفظ كصورة", Modifier.weight(1f), Icons.Rounded.Image, busy = busy == "si") {
                        run("si") { withContext(Dispatchers.IO) { Store.images(o).forEach { Store.download(it, if (o.ext == "jpg") "image/jpeg" else "image/png") } }; Nav.say("حُفظت الصورة في التنزيلات، مجلد «خانة»") }
                    }
                    GhostButton("Word للتعديل", Modifier.weight(1f), Icons.Rounded.Article, busy = busy == "w") {
                        run("w") { val f = withContext(Dispatchers.Default) { Store.word(o) }; withContext(Dispatchers.IO) { Store.download(f, Store.mimeDocx) }; Nav.say("حُفظ Word في التنزيلات، مجلد «خانة»"); c.startActivity(Store.shareIntent(listOf(f), Store.mimeDocx, o.name)) }
                    }
                }
            }
        }
    }
    Sheet(confirmDel, { confirmDel = false }) {
        Text("حذف هذه النسخة؟", fontWeight = FontWeight.Bold, fontSize = 19.sp); Text("يبقى النموذج الأصلي كما هو", color = Sub, fontSize = 14.sp)
        GoldButton("تأكيد الحذف", Modifier.fillMaxWidth()) { confirmDel = false; Store.delete(o); Nav.back(); Nav.say("حُذفت النسخة") }
        GhostButton("لا، إبقاء النسخة", Modifier.fillMaxWidth()) { confirmDel = false }
    }
}
