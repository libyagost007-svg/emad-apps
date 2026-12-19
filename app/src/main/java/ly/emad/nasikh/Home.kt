package ly.emad.nasikh

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** الشاشة الأولى: بطاقة مسح عريضة، وجنبها بطاقة المستندات الممسوحة. */
@Composable fun HomeScreen() {
    val docs = Store.docs; val n = docs.size
    val scan = { Nav.go(Scr.Cam(Store.create(docs.firstOrNull()?.mode ?: Mode.COLOR))) }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 1100f)).systemBarsPadding().padding(horizontal = 22.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("ناسخ", fontSize = 42.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
        Text("صوّر الورقة من أي زاوية، وتطلع كأنها من ماسحة ضوئية", color = Mist, fontSize = 16.sp)
        Hero(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp))
        Row(Modifier.fillMaxWidth().height(220.dp).padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.6f).fillMaxHeight().press(onClick = scan).shadow(18.dp, RoundedCornerShape(28.dp), spotColor = Beam, ambientColor = Beam).clip(RoundedCornerShape(28.dp)).background(Beam).sweep(Color.White, 2200), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(54.dp), tint = Night)
                Text("مسح مستند", Modifier.padding(top = 12.dp), color = Night, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).fillMaxHeight().press { Nav.go(Scr.Library) }.clip(RoundedCornerShape(28.dp)).background(Raised).padding(12.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Box(Modifier.size(62.dp, 80.dp)) {
                    val last = docs.take(3).mapNotNull { it.pages.firstOrNull() }
                    for (i in 2 downTo 0) {
                        val m = Modifier.fillMaxSize().graphicsLayer { rotationZ = listOf(0f, 6f, -8f)[i]; scaleX = 1f - i * .05f; scaleY = scaleX }.shadow(6.dp, RoundedCornerShape(5.dp))
                        val p = last.getOrNull(i)
                        if (p != null) Sheet(p, 200, m, 5.dp) else Box(m.clip(RoundedCornerShape(5.dp)).background(listOf(Paper, Color(0xFFC6D5E8), Color(0xFF8FA8C8))[i]))
                    }
                }
                Text("المستندات الممسوحة", Modifier.padding(top = 14.dp), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(if (n == 0) "ما فيش بعد" else pagesOf(n), Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(if (n == 0) Night.copy(alpha = .4f) else Beam).padding(horizontal = 10.dp), color = if (n == 0) Mist else Night, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

fun pagesOf(n: Int) = when { n == 1 -> "مستند واحد"; n == 2 -> "مستندان"; n in 3..10 -> "$n مستندات"; else -> "$n مستند" }

/** المستندات الممسوحة، مع البحث والحفظ والمشاركة. */
@Composable fun LibraryScreen() {
    val docs = Store.docs; val act = rememberActions(); var menu by remember { mutableStateOf<Doc?>(null) }; var find by remember { mutableStateOf("") }
    val scan = { Nav.go(Scr.Cam(Store.create(docs.firstOrNull()?.mode ?: Mode.COLOR))) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f))) {
        val shown = if (find.isBlank()) docs.toList() else docs.filter { Namer.norm(it.shownTitle).contains(Namer.norm(find)) }
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 10.dp, 20.dp, 130.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            item(span = { GridItemSpan(2) }, key = "head") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { Nav.pop() }; Spacer(Modifier.width(14.dp))
                        Text("المستندات الممسوحة", fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                    }
                    if (docs.isNotEmpty()) Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .6f)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Mist); Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (find.isEmpty()) Text("ابحث في مستنداتك", color = Mist)
                            BasicTextField(find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 16.sp), cursorBrush = SolidColor(Beam))
                        }
                    }
                }
            }
            items(shown, key = { it.id }) { d -> DocCard(d, act, Modifier.animateItem(placementSpec = spring(.75f, 300f)), { Nav.go(Scr.Docu(d, false)) }) { menu = d } }
            if (shown.isEmpty()) item(span = { GridItemSpan(2) }, key = "none") { Text(if (docs.isEmpty()) "ما فيش مستندات بعد. امسح أول ورقة وتلقاها هنا." else "ما فيش مستند بهذا الاسم", Modifier.fillMaxWidth().padding(top = 60.dp), color = Mist, textAlign = TextAlign.Center) }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Night))).navigationBarsPadding().padding(20.dp, 26.dp, 20.dp, 18.dp)) {
            Row(Modifier.press(onClick = scan).fillMaxWidth().height(60.dp).clip(RoundedCornerShape(20.dp)).background(Beam), Arrangement.Center, Alignment.CenterVertically) {
                Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(24.dp), tint = Night); Spacer(Modifier.width(12.dp)); Text("مسح مستند", color = Night, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        DocMenu(menu) { menu = null }
    }
}

@Composable private fun DocCard(d: Doc, act: Actions, modifier: Modifier, open: () -> Unit, more: () -> Unit) {
    Column(modifier) {
        Box(Modifier.press(onClick = open).fillMaxWidth().aspectRatio(.74f).padding(top = 6.dp)) {
            for (i in minOf(d.pages.size - 1, 2) downTo 1) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (i == 1) -3.2f else 3.4f; scaleX = .96f; scaleY = .96f }.clip(RoundedCornerShape(8.dp)).background(if (i == 1) Color(0xFFC6D5E8) else Color(0xFF8FA8C8)))
            d.pages.firstOrNull()?.let { Sheet(it, 420, Modifier.fillMaxSize().shadow(10.dp, RoundedCornerShape(8.dp)), 8.dp) }
        }
        Text(d.shownTitle, Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${pagesWord(d.pages.size)}، ${size(d.bytes())}", color = Mist, fontSize = 13.sp, lineHeight = 20.sp)
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            Mini(Icons.Rounded.Download, "حفظ في الهاتف", act.working == "save" + d.id) { act.save(d) }
            Mini(Icons.Rounded.Share, "مشاركة", act.working == "share" + d.id) { act.share(d) }
            Mini(Icons.Rounded.MoreHoriz, "خيارات", false, more)
        }
    }
}

@Composable private fun RowScope.Mini(icon: ImageVector, label: String, busy: Boolean, onClick: () -> Unit) =
    Box(Modifier.weight(1f).press(!busy, onClick).height(42.dp).clip(RoundedCornerShape(13.dp)).background(Raised).then(if (busy) Modifier.sweep() else Modifier), Alignment.Center) { Icon(icon, label, Modifier.size(20.dp), tint = Paper) }

@Composable fun DocMenu(doc: Doc?, close: () -> Unit) {
    var sure by remember(doc) { mutableStateOf(false) }; var last by remember { mutableStateOf<Doc?>(null) }; if (doc != null) last = doc
    var name by remember(doc) { mutableStateOf(doc?.shownTitle ?: "") }
    if (doc != null) androidx.activity.compose.BackHandler { close() }
    Shade(doc != null, close) {
        val d = last ?: return@Shade
        Text(if (sure) "نحذف «${d.shownTitle}»؟" else "اسم المستند", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        if (sure) {
            Text("ينحذف من التطبيق نهائيا. النسخ اللي حفظتها في الهاتف تقعد مكانها.", color = Mist)
            WideButton("حذف المستند", Icons.Rounded.Delete, Modifier.fillMaxWidth()) { close(); Store.delete(d); Nav.say("انحذف المستند") }
            WideButton("رجوع", null, Modifier.fillMaxWidth(), primary = false) { sure = false }
        } else {
            NameField(name, false) { name = it }
            WideButton("حفظ الاسم", Icons.Rounded.Check, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { d.title = name.trim(); d.autoTitle = false; Store.save(d); close() }
            WideButton("حذف المستند", Icons.Rounded.Delete, Modifier.fillMaxWidth(), primary = false) { sure = true }
        }
    }
}

@Composable fun NameField(value: String, naming: Boolean, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(Raised).then(if (naming) Modifier.sweep() else Modifier).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(if (naming) "نقرا في الموضوع…" else value, { if (!naming) onChange(it.replace("\n", " ").take(80)) }, Modifier.weight(1f), readOnly = naming, maxLines = 2, textStyle = TextStyle(fontFamily = Tajawal, color = if (naming) Mist else Paper, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(Beam))
        Spacer(Modifier.width(10.dp)); Icon(Icons.Rounded.Edit, null, Modifier.size(20.dp), tint = Mist)
    }
}
