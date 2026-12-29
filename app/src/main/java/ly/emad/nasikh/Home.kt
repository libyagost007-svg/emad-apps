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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/** التبويب المفتوح تحت: 0 مسح، 1 صلاحية وثائق، 2 كَرت، 3 مستنداتي الخاصة. */
object Tabs { var cur by mutableIntStateOf(0) }

/** الشاشة الأولى: التبويب المفتوح، وتحته شريط التبويبات. */
@Composable fun HomeScreen() {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 1100f))) {
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.Crossfade(Tabs.cur, animationSpec = androidx.compose.animation.core.tween(220), label = "tab") { t -> when (t) { 1 -> MuhlaTab(); 2 -> KartTab(); 3 -> VaultTab(); else -> ScanTab() } }
        }
        TabBar()
    }
}

@Composable fun TabBar() {
    val today = Muhla.today(); val near = Muhla.items.count { it.day - today <= 30 }
    Row(Modifier.fillMaxWidth().background(Deep).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        listOf(Triple(Icons.Rounded.DocumentScanner, "مسح", 0), Triple(Icons.Rounded.EventAvailable, "صلاحية وثائق", 1), Triple(Icons.Rounded.ContactPage, "كَرت", 2), Triple(Icons.Rounded.Lock, "مستنداتي", 3)).forEach { (icon, t, i) ->
            val on = Tabs.cur == i
            val bg by androidx.compose.animation.animateColorAsState(if (on) Raised else Color.Transparent, label = "tabbg")
            Column(Modifier.weight(1f).press { Tabs.cur = i }.semantics(mergeDescendants = true) { contentDescription = "تبويب $t"; stateDescription = if (on) "مفتوح" else "" }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    Box(Modifier.width(62.dp).height(34.dp).clip(RoundedCornerShape(17.dp)).background(bg), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = if (on) Beam else Mist) }
                    if (i == 1 && near > 0) Text("$near", Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Color(0xFFFF7A70)).padding(horizontal = 6.dp), color = Night, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text(t, Modifier.padding(top = 3.dp), color = if (on) Beam else Mist, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

/** تبويب «مسح»: بطاقة مسح عريضة، وجنبها بطاقة المستندات الممسوحة. */
@Composable fun ScanTab() {
    val docs = Store.docs; val n = docs.size
    val scan = { Nav.go(Scr.Cam(Store.create(docs.firstOrNull { !it.personal }?.mode?.takeIf { it != Mode.SCAN } ?: Mode.COLOR))) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 22.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ناسخ", Modifier.weight(1f), fontSize = 42.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold)
            RoundIcon(Icons.Rounded.Settings, "الإعدادات") { Nav.go(Scr.Settings) }
        }
        Text("صوّر الورقة من أي زاوية، وستظهر كأنها من ماسحة ضوئية", Modifier.padding(top = 10.dp), color = Mist, fontSize = 16.sp)
        Hero(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp))
        if (OldPics.ask) Column(Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Deep).padding(16.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
            Text("صور محفوظة سابقًا ليست في ألبوم المعرض (${OldPics.n})", fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 23.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                WideButton("إظهارها في المعرض", Icons.Rounded.PhotoLibrary, Modifier.weight(1f), busy = OldPics.busy) { OldPics.move() }
                WideButton("لاحقًا", null, Modifier.weight(.42f), primary = false, enabled = !OldPics.busy) { OldPics.later() }
            }
        }
        Row(Modifier.fillMaxWidth().height(196.dp).padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.6f).fillMaxHeight().press(onClick = scan).shadow(18.dp, RoundedCornerShape(28.dp), spotColor = Beam, ambientColor = Beam).clip(RoundedCornerShape(28.dp)).background(Beam).sweep(Color.White, 2200), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(54.dp), tint = Night)
                Text("مسح مستند", Modifier.padding(top = 12.dp), color = Night, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).fillMaxHeight().press { Nav.go(Scr.Library) }.clip(RoundedCornerShape(28.dp)).background(Raised).padding(12.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp, 70.dp)) {
                    val last = docs.take(3).mapNotNull { it.pages.firstOrNull() }
                    for (i in 2 downTo 0) {
                        val m = Modifier.fillMaxSize().graphicsLayer { rotationZ = listOf(0f, 6f, -8f)[i]; scaleX = 1f - i * .05f; scaleY = scaleX }.shadow(6.dp, RoundedCornerShape(5.dp))
                        val p = last.getOrNull(i)
                        if (p != null) Sheet(p, 200, m, 5.dp) else Box(m.clip(RoundedCornerShape(5.dp)).background(listOf(Paper, Color(0xFFC6D5E8), Color(0xFF8FA8C8))[i]))
                    }
                }
                Text("المستندات الممسوحة", Modifier.padding(top = 10.dp), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Box(Modifier.padding(top = 8.dp).height(26.dp).clip(RoundedCornerShape(13.dp)).background(if (n == 0) Night.copy(alpha = .4f) else Beam).padding(horizontal = 12.dp), Alignment.Center) {
                    Text(if (n == 0) "لا يوجد شيء بعد" else pagesOf(n), Modifier.padding(top = 3.dp), color = if (n == 0) Mist else Night, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        style = TextStyle(fontFamily = Tajawal, lineHeight = 13.sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)))
                }
            }
        }
        ToolStrip(Modifier.padding(bottom = 16.dp))
    }
}

/** بعد فعل أو حرف جر: «تم نقل صورتين». */
fun photosAcc(n: Int) = when { n == 1 -> "صورة واحدة"; n == 2 -> "صورتين"; n in 3..10 -> "$n صور"; else -> "$n صورة" }
fun pagesOf(n: Int) = when { n == 1 -> "مستند واحد"; n == 2 -> "مستندان"; n in 3..10 -> "$n مستندات"; else -> "$n مستند" }

/** اختيار عدة مستندات من المكتبة باش يتجمّعوا في PDF واحد (بترتيب الاختيار). */
object Pick {
    var on by mutableStateOf(false)
    val ids = mutableStateListOf<String>()
    fun start(pre: List<String> = emptyList()) { ids.clear(); ids.addAll(pre); on = true }
    fun stop() { on = false; ids.clear() }
    fun toggle(d: Doc) { if (d.id in ids) ids.remove(d.id) else ids.add(d.id) }
    /** يحذف المختارين كلهم مرة وحدة (بعد التأكيد). */
    fun deleteAll(): Int { val ds = docs(); ds.forEach { Store.delete(it) }; stop(); return ds.size }
    fun docs() = ids.mapNotNull { id -> Store.docs.firstOrNull { it.id == id } }
}

/** المستندات الممسوحة، مع البحث والحفظ والمشاركة. */
@Composable fun LibraryScreen() {
    val docs = Store.docs; val act = rememberActions(); var menu by remember { mutableStateOf<Doc?>(null) }; var find by remember { mutableStateOf("") }
    var askDel by remember { mutableStateOf(false) }
    BackHandler(Pick.on && !askDel) { Pick.stop() }
    LaunchedEffect(docs.size) { Pick.ids.removeAll { id -> docs.none { it.id == id } } }
    val scan = { Nav.go(Scr.Cam(Store.create(docs.firstOrNull { !it.personal }?.mode?.takeIf { it != Mode.SCAN } ?: Mode.COLOR))) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f))) {
        val hits = remember(find, docs.size) { if (find.isBlank()) docs.map { it to null } else docs.mapNotNull { d -> Search.match(d, find)?.let { d to it.ifEmpty { null } } } }
        val shown = hits.map { it.first }; val snip = hits.toMap()
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 10.dp, 20.dp, 130.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            item(span = { GridItemSpan(2) }, key = "head") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { if (Pick.on) Pick.stop() else Nav.pop() }; Spacer(Modifier.width(14.dp))
                        Text(if (Pick.on) "اختر المستندات" else "المستندات الممسوحة", Modifier.weight(1f), fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                        if (Pick.on && docs.size > 1) { val all = Pick.ids.size == shown.size && shown.isNotEmpty(); RoundIcon(Icons.Rounded.DoneAll, if (all) "إلغاء تحديد الكل" else "تحديد الكل", on = all) { if (all) Pick.ids.clear() else { shown.forEach { if (it.id !in Pick.ids) Pick.ids.add(it.id) } } }; Spacer(Modifier.width(10.dp)) }
                        if (docs.isNotEmpty()) RoundIcon(if (Pick.on) Icons.Rounded.Close else Icons.Rounded.LibraryAddCheck, if (Pick.on) "إلغاء الاختيار" else "اختر عدة مستندات", on = Pick.on) { if (Pick.on) Pick.stop() else Pick.start() }
                    }
                    if (Pick.on) Text("اضغط على المستند لتحديده أو إلغاء تحديده. يتم الجمع في PDF بترتيب اختيارك", Modifier.padding(top = 8.dp), color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
                    else if (docs.size > 0) Text("اضغط مطوّلًا على مستند لاختيار أكثر من مستند", Modifier.padding(top = 8.dp), color = Mist, fontSize = 13.sp, lineHeight = 19.sp)
                    if (docs.isNotEmpty()) Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .6f)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Mist); Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (find.isEmpty()) Text("ابحث في مستنداتك", color = Mist)
                            BasicTextField(find, { find = it }, Modifier.fillMaxWidth().semantics { contentDescription = "ابحث في مستنداتك" }, singleLine = true, textStyle = TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 16.sp), cursorBrush = SolidColor(Beam))
                        }
                    }
                }
            }
            items(shown, key = { it.id }) { d -> DocCard(d, act, Modifier.animateItem(placementSpec = spring(.75f, 300f)), { if (Pick.on) Pick.toggle(d) else Nav.go(Scr.Docu(d, false)) }, snip[d], find, Pick.ids.indexOf(d.id).takeIf { Pick.on && it >= 0 }?.plus(1), { if (Pick.on) Pick.toggle(d) else Pick.start(listOf(d.id)) }) { menu = d } }
            if (shown.isEmpty()) item(span = { GridItemSpan(2) }, key = "none") { Text(if (docs.isEmpty()) "لا توجد مستندات بعد. امسح أول ورقة وستجدها هنا." else "لا يوجد مستند بهذا الاسم", Modifier.fillMaxWidth().padding(top = 60.dp), color = Mist, textAlign = TextAlign.Center) }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Night))).navigationBarsPadding().padding(20.dp, 26.dp, 20.dp, 18.dp)) {
            if (Pick.on) {
                val n = Pick.ids.size
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.press(n > 0) { askDel = true }.semantics { contentDescription = "احذف المختارة" }.height(60.dp).clip(RoundedCornerShape(20.dp)).background(if (n > 0) Alarm.copy(alpha = .22f) else Raised).padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(24.dp), tint = if (n > 0) Alarm else Mist); if (n > 0) { Spacer(Modifier.width(8.dp)); Text("$n", color = Alarm, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    }
                    Row(Modifier.weight(1f).press(n > 0) { Share.open(Pick.docs()) }.height(60.dp).clip(RoundedCornerShape(20.dp)).background(if (n > 0) Beam else Raised), Arrangement.Center, Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(24.dp), tint = if (n > 0) Night else Mist); Spacer(Modifier.width(10.dp))
                        Text(when { n == 0 -> "اختر مستندات"; n == 1 -> "احفظ المستند أو أرسله"; else -> "اجمع ${pagesOf(n)} في PDF واحد" }, color = if (n > 0) Night else Mist, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else Row(Modifier.press(onClick = scan).fillMaxWidth().height(60.dp).clip(RoundedCornerShape(20.dp)).background(Beam), Arrangement.Center, Alignment.CenterVertically) {
                Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(24.dp), tint = Night); Spacer(Modifier.width(12.dp)); Text("مسح مستند", color = Night, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        DocMenu(menu) { menu = null }
        if (askDel) BackHandler { askDel = false }
        Shade(askDel, { askDel = false }) {
            val n = Pick.ids.size
            Text(if (n == 1) "هل تريد حذف «${Pick.docs().firstOrNull()?.shownTitle ?: ""}»؟" else "هل تريد حذف ${pagesOf(n)}؟", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("ستُحذف من التطبيق نهائيًا، وتبقى النسخ التي حفظتها في الهاتف في مكانها.", color = Mist)
            WideButton(if (n == 1) "حذف المستند" else "احذف ${pagesOf(n)}", Icons.Rounded.Delete, Modifier.fillMaxWidth()) { askDel = false; val k = Pick.deleteAll(); Nav.say(if (k == 1) "تم حذف المستند" else "تم حذف ${pagesOf(k)}") }
            WideButton("رجوع", null, Modifier.fillMaxWidth(), primary = false) { askDel = false }
        }
    }
}

@Composable private fun DocCard(d: Doc, act: Actions, modifier: Modifier, open: () -> Unit, snippet: String?, q: String, order: Int? = null, long: () -> Unit = {}, more: () -> Unit) {
    Column(modifier) {
        Box(Modifier.press(long, open).fillMaxWidth().aspectRatio(.74f).padding(top = 6.dp).semantics { if (Pick.on) contentDescription = (if (order != null) "مختار $order: " else "اختر: ") + d.shownTitle }) {
            for (i in minOf(d.pages.size - 1, 2) downTo 1) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (i == 1) -3.2f else 3.4f; scaleX = .96f; scaleY = .96f }.clip(RoundedCornerShape(8.dp)).background(if (i == 1) Color(0xFFC6D5E8) else Color(0xFF8FA8C8)))
            d.pages.firstOrNull()?.let { Sheet(it, 420, Modifier.fillMaxSize().shadow(10.dp, RoundedCornerShape(8.dp)), 8.dp) }
            if (order != null) Box(Modifier.fillMaxSize().border(4.dp, Beam, RoundedCornerShape(8.dp)))
            if (Pick.on) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp).clip(CircleShape).background(if (order != null) Beam else Night.copy(alpha = .55f)).border(2.dp, if (order != null) Beam else Paper, CircleShape), Alignment.Center) {
                if (order != null) Text("$order", color = Night, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        Text(d.shownTitle, Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${pagesWord(d.pages.size)}، ${size(d.bytes())}", color = Mist, fontSize = 13.sp, lineHeight = 20.sp)
        if (snippet != null) Text(Search.highlight(snippet, q), Modifier.padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).background(Raised.copy(alpha = .6f)).padding(8.dp, 4.dp), fontSize = 13.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
        Text(if (sure) "هل تريد حذف «${d.shownTitle}»؟" else "اسم المستند", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        if (sure) {
            Text("سيُحذف من التطبيق نهائيًا، وتبقى النسخ التي حفظتها في الهاتف في مكانها.", color = Mist)
            WideButton("حذف المستند", Icons.Rounded.Delete, Modifier.fillMaxWidth()) { close(); Store.delete(d); Nav.say("تم حذف المستند") }
            WideButton("رجوع", null, Modifier.fillMaxWidth(), primary = false) { sure = false }
        } else {
            if (d.suggestions.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("عناوين مقترحة من الورقة", color = Mist, fontSize = 14.sp)
                d.suggestions.forEach { t -> Text(t, Modifier.fillMaxWidth().press { name = t }.clip(RoundedCornerShape(14.dp)).background(if (name == t) Color(0xFF1C4678) else Raised).padding(14.dp, 10.dp), fontWeight = if (name == t) FontWeight.Bold else FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp) }
            }
            NameField(name, false) { name = it }
            WideButton("حفظ الاسم", Icons.Rounded.Check, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { d.title = name.trim(); d.autoTitle = false; Store.save(d); close() }
            WideButton("نقل إلى مستنداتي الخاصة", Icons.Rounded.Lock, Modifier.fillMaxWidth(), primary = false) { val n = Vault.move(d, true); close(); Nav.say(if (n == null) "انتظر حتى تكتمل معالجة الصفحات" else "نُقل إلى مستنداتي الخاصة، وهو مقفل ببصمتك", n == null) }
            WideButton("حذف المستند", Icons.Rounded.Delete, Modifier.fillMaxWidth(), primary = false) { sure = true }
        }
    }
}

@Composable fun NameField(value: String, naming: Boolean, field: Modifier = Modifier, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(Raised).then(if (naming) Modifier.sweep() else Modifier).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(if (naming) "جارٍ قراءة الموضوع…" else value, { if (!naming) onChange(it.replace("\n", " ").take(80)) }, Modifier.weight(1f).then(field).semantics { contentDescription = "عنوان المستند" }, readOnly = naming, maxLines = 2, textStyle = TextStyle(fontFamily = Tajawal, color = if (naming) Mist else Paper, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(Beam))
        Spacer(Modifier.width(10.dp)); Icon(Icons.Rounded.Edit, null, Modifier.size(20.dp), tint = Mist)
    }
}

@Composable fun SettingsScreen() {
    val has = remember { Engine.hasOutlook() }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f)).systemBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { Nav.pop() }; Spacer(Modifier.width(14.dp)); Text("الإعدادات", fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold) }
        Text("الكاميرا", Modifier.padding(top = 22.dp, start = 4.dp), color = Beam, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Column(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(22.dp)).background(Deep).padding(horizontal = 18.dp, vertical = 8.dp)) {
            SettingRow("زر «تلقائي / يدوي» في الكاميرا", "يظهر الزر في الأسفل بجانب زر التصوير. في الوضع اليدوي لا يصوّر إلا عندما تضغط.", Prefs.modeBtn) { Prefs.modeBtn = !Prefs.modeBtn }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Raised))
            SettingRow("توقّف بعد كل صورة واسألني", "بعد كل صورة: «صفحة ثانية» أو «إنهاء»، حتى لا يصوّر الورقة نفسها مرتين.", Prefs.askEach) { Prefs.askEach = !Prefs.askEach }
        }
        Column(Modifier.padding(top = 16.dp).clip(RoundedCornerShape(22.dp)).background(Deep).padding(horizontal = 18.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).press { Prefs.outlook = !Prefs.outlook }.semantics(mergeDescendants = true) { contentDescription = "إرسال مباشر لأوتلوك" ; stateDescription = if (Prefs.outlook) "مفعّل" else "متوقف" }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("إرسال مباشر لأوتلوك", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(if (has) "زر يفتح رسالة جديدة مرفقًا بها الملف، وموضوعها اسم المستند" else "أوتلوك غير مثبّت في الهاتف، لذا لا يظهر الزر حتى لو كان مفعّلًا", color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.width(12.dp)); Switch(Prefs.outlook)
            }
        }
        // الملفات المحفوظة قبل 2.5 في التنزيلات: ننقلوها لمجلد ناسخ (نقل بس، بلا حذف)
        var old by remember { mutableIntStateOf(0) }; var moving by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { old = withContext(Dispatchers.IO) { Engine.oldSaved().size }; OldPics.n = withContext(Dispatchers.IO) { Engine.oldPics() }?.size ?: 0 }
        Text("الملفات المحفوظة", Modifier.padding(top = 22.dp, start = 4.dp), color = Beam, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Column(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(22.dp)).background(Deep).padding(18.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
            Text("الصور: ${Engine.ALBUM_SHOWN}", fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 23.sp)
            Text("ملفات PDF: ${Engine.FOLDER_SHOWN}", fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 23.sp)
            if (OldPics.n > 0) {
                Text("صور محفوظة سابقًا ليست في ألبوم المعرض (${OldPics.n})", color = Mist, fontSize = 14.sp)
                WideButton("إظهارها في المعرض", Icons.Rounded.PhotoLibrary, Modifier.fillMaxWidth(), busy = OldPics.busy) { OldPics.move() }
            }
            if (old > 0) {
                Text("يوجد $old ${if (old == 1) "ملف محفوظ" else "ملفات محفوظة"} سابقًا في مجلد «ناسخ» داخل مجلد Download", color = Mist, fontSize = 14.sp)
                WideButton("نقلها إلى مجلد ناسخ", Icons.Rounded.DriveFileMove, Modifier.fillMaxWidth(), busy = moving) { moving = true; Engine.scope.launchSafe({ moving = false }) { val n = Engine.moveOld(); old = Engine.oldSaved().size; Nav.say(if (n > 0) "تم نقل $n ${if (n == 1) "ملف" else "ملفات"} إلى مجلد ناسخ" else "تعذّر نقل الملفات", n == 0) } }
            }
        }
        Spacer(Modifier.weight(1f))
        Text("ناسخ ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth(), color = Mist, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable private fun SettingRow(title: String, sub: String, on: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).press(onClick = toggle).semantics(mergeDescendants = true) { contentDescription = title; stateDescription = if (on) "مفعّل" else "متوقف" }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp); Text(sub, color = Mist, fontSize = 14.sp, lineHeight = 20.sp) }
        Spacer(Modifier.width(12.dp)); Switch(on)
    }
}

@Composable fun Switch(on: Boolean) {
    val bias by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else -1f, spring(.55f, 500f), label = "sw")
    val bg by androidx.compose.animation.animateColorAsState(if (on) Beam else Color(0xFF2A4269), label = "swb")
    Box(Modifier.size(56.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(4.dp)) { Box(Modifier.align(androidx.compose.ui.BiasAlignment(bias, 0f)).size(24.dp).clip(RoundedCornerShape(12.dp)).background(Paper)) }
}

/** البحث في الاسم وفي كتابة كل الصفحات. */
object Search {
    /** null: ما فيش تطابق. "": التطابق في الاسم. غير ذلك: سطر فيه الكلمة. */
    fun match(d: Doc, q: String): String? {
        val n = Namer.norm(q.trim()); if (n.isEmpty()) return ""
        if (Namer.norm(d.shownTitle).contains(n)) return ""
        for (p in d.pages) { val t = p.text ?: continue; for (line in t.lines()) if (Namer.norm(line).contains(n)) return line.trim() }
        return null
    }
    fun highlight(line: String, q: String) = androidx.compose.ui.text.buildAnnotatedString {
        val n = Namer.norm(q.trim()); val nl = Namer.norm(line); val i = if (nl.length == line.length) nl.indexOf(n) else -1
        if (i < 0 || n.isEmpty()) { append(line); return@buildAnnotatedString }
        val a = maxOf(0, i - 30); if (a > 0) append("…"); append(line.substring(a, i))
        pushStyle(androidx.compose.ui.text.SpanStyle(color = Night, background = Beam, fontWeight = FontWeight.Bold)); append(line.substring(i, i + n.length)); pop()
        append(line.substring(i + n.length))
    }
}
