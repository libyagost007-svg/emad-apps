package ly.emad.jalib

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object Clip { var last: String? = null }

@Composable
fun HomeScreen(a: MainActivity) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var url by rememberSaveable { mutableStateOf("") }
    var auto by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<Info?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var gate by remember { mutableStateOf(Gate.NONE) }
    var fixed by remember { mutableStateOf(false) }   // الجلب نجح بعد ما دخلت لإنستقرام
    var kind by remember { mutableStateOf(Kind.VIDEO) }
    var height by remember { mutableIntStateOf(-1) }
    var afmt by remember { mutableStateOf(Prefs.audioFmt) }
    var subs by remember { mutableStateOf(Prefs.subs) }
    var trim by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(0f..1f) }

    var gen by remember { mutableIntStateOf(0) }   // رقم آخر جلب: نتيجة جلب قديم بطيء ما تغطيش جلب أحدث
    fun fetch(u: String) {
        val link = findUrl(u) ?: u.trim()
        if (link.isBlank()) return
        val retryAfterLogin = gate != Gate.NONE
        val my = ++gen
        focus.clearFocus(); loading = true; err = null; gate = Gate.NONE; fixed = false; info = null; trim = false
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { TestHooks.err?.let { throw RuntimeException(it) }; TestHooks.info ?: Engine.info(c, link) } }
            if (my != gen) return@launch
            r.onSuccess { i -> info = i; fixed = retryAfterLogin; height = i.qualities.firstOrNull { it.height in 1..1080 }?.height ?: i.qualities.first().height; range = 0f..1f }
                .onFailure { t ->
                    val g = withContext(Dispatchers.IO) { Engine.gate(c, t.message) }
                    if (my != gen) return@launch
                    // الدخول انتهى: نمسحوه من جالب باش المرة الجاية يطلب دخول جديد بدل ما يطيح بنفس الخطأ
                    if (g == Gate.IG_EXPIRED) withContext(Dispatchers.IO) { Cookies.remove(c, "instagram") }
                    gate = g; err = if (g == Gate.NONE) Engine.friendly(t.message) else ""
                }
            loading = false
        }
    }

    // رجعت من صفحة الدخول: نعاودوا نجيبوا نفس الرابط وحدنا
    LaunchedEffect(a.afterLogin) { if (a.afterLogin > 0 && url.isNotBlank()) fetch(url) }

    // رابط من زر المشاركة
    LaunchedEffect(a.shared) { a.shared?.let { url = it; auto = false; a.shared = null; fetch(it) } }

    // لصق تلقائي: أندرويد يسمح بقراءة الحافظة لما تكون النافذة في المقدمة فقط
    val win = LocalWindowInfo.current
    LaunchedEffect(win.isWindowFocused) {
        if (win.isWindowFocused) {
            val u = readUrl(c)
            if (u != null && u != Clip.last && u != url && !loading) { Clip.last = u; url = u; auto = true; fetch(u) }
        }
    }

    val showGate = gate != Gate.NONE && err != null && !loading
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = if (showGate) 150.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // حقل الرابط
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Frost).border(1.dp, if (url.isNotBlank()) Royal.copy(alpha = .5f) else Line, RoundedCornerShape(18.dp))
            .padding(start = 14.dp, end = 8.dp).height(58.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Link, null, tint = Royal, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (url.isEmpty()) Text("الصق رابط فيديو من أي موقع", color = Muted)
                BasicTextField(url, { url = it; auto = false }, singleLine = true, cursorBrush = SolidColor(Royal),
                    textStyle = TextStyle(fontFamily = Tajawal, fontSize = 14.sp, color = Ink, textDirection = TextDirection.Ltr),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { fetch(url) }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "رابط الفيديو" })
            }
            AnimatedVisibility(auto) {
                Text("لُصق تلقائياً", color = Snow, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp)).background(Royal).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            if (url.isNotEmpty()) Icon(Icons.Rounded.Close, "مسح", tint = Muted, modifier = Modifier.padding(start = 6.dp).size(22.dp).press { gen++; loading = false; url = ""; info = null; err = null; gate = Gate.NONE; auto = false })
            else Icon(Icons.Rounded.ContentPaste, "لصق", tint = Royal, modifier = Modifier.padding(start = 6.dp).size(24.dp).press { readUrl(c)?.let { url = it; fetch(it) } })
        }
        if (info == null && !loading) BigButton("جلب الفيديو", Icons.Rounded.Search, Modifier.fillMaxWidth(), enabled = url.isNotBlank()) { fetch(url) }

        AnimatedContent(Triple(loading, info, err), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "home") { (ld, inf, e) ->
            when {
                ld -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Shimmer(Modifier.fillMaxWidth().height(190.dp)); Shimmer(Modifier.fillMaxWidth(.8f).height(20.dp)); Shimmer(Modifier.fillMaxWidth().height(48.dp))
                    Text("يجلب المعلومات من الموقع…", color = Muted, fontSize = 13.sp)
                }
                e != null && gate != Gate.NONE -> GateCard(gate)
                e != null -> Card {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.ErrorOutline, null, tint = Danger); Spacer(Modifier.width(8.dp)); Text("تعذّر جلب الفيديو", fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.height(6.dp)); Text(e, color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp)); BigButton("إعادة المحاولة", Icons.Rounded.Refresh, Modifier.fillMaxWidth(), primary = false) { fetch(url) }
                }
                inf != null -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (fixed) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Good.copy(alpha = .1f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = Good); Spacer(Modifier.width(8.dp))
                        Text("دخلت لإنستقرام، وهذا الريل المقيّد جاهز", color = Good, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Preview(inf)
                    // فيديو أو صوت
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Segment("فيديو", Icons.Rounded.Movie, kind == Kind.VIDEO, Modifier.weight(1f)) { kind = Kind.VIDEO }
                        Segment("صوت", Icons.Rounded.MusicNote, kind == Kind.AUDIO, Modifier.weight(1f)) { kind = Kind.AUDIO }
                    }
                    if (kind == Kind.VIDEO) {
                        val qs = if (inf.playlist) listOf(1080, 720, 480, 360).map { Quality(it, 0) } else inf.qualities
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            qs.forEach { q -> Option(Engine.qualityLabel(q.height), if (q.size > 0) "≈ ${size(q.size)}" else "", height == q.height) { height = q.height } }
                        }
                        if (inf.hasSubs || inf.playlist) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ClosedCaption, null, tint = Royal); Spacer(Modifier.width(8.dp))
                            Text("تحميل الترجمة مع الفيديو", Modifier.weight(1f)); Switch(subs, { subs = it }, colors = switchColors())
                        }
                    } else {
                        val ab = if (inf.duration > 0) inf.duration * 40_000L else inf.audioSize
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Option("MP3 · 320", if (ab > 0) "≈ ${size(ab)}" else "يشتغل على كل الأجهزة", afmt == "mp3") { afmt = "mp3" }
                            Option("M4A · الجودة الأصلية", if (inf.audioSize > 0) "≈ ${size(inf.audioSize)}" else "أصغر حجمًا", afmt == "m4a") { afmt = "m4a" }
                        }
                    }
                    if (!inf.playlist && inf.duration > 2) TrimBox(inf.duration, trim, range, { trim = it }, { range = it })
                    val label = when {
                        inf.playlist -> "تحميل الكل (${inf.entries.size})"
                        kind == Kind.VIDEO -> "تحميل الفيديو"; else -> "تحميل الصوت"
                    }
                    BigButton(label, Icons.Rounded.Download, Modifier.fillMaxWidth().height(56.dp)) {
                        val (f, t) = if (trim) (range.start * inf.duration).toInt() to (range.endInclusive * inf.duration).toInt() else null to null
                        enqueue(c, inf, kind, if (kind == Kind.VIDEO) maxOf(height, 0) else 0, f, t, afmt, subs)
                        info = null; url = ""; auto = false
                    }
                }
                else -> Hints()
            }
        }
        ActiveMini(a)
    }
    // أزرار الدخول تحت قريبة من الصبع، والشرح فوق
    AnimatedVisibility(showGate, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
        Column(Modifier.fillMaxWidth().background(Snow).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (gate) {
                Gate.IG_BLOCKED -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("حساب ثاني", Icons.Rounded.SwitchAccount, Modifier.weight(1f), primary = false) { Cookies.remove(c, "instagram"); a.loginSite = "instagram"; a.page = "login" }
                    BigButton("إعادة المحاولة", Icons.Rounded.Refresh, Modifier.weight(1f)) { fetch(url) }
                }
                else -> {
                    BigButton(if (gate == Gate.IG_EXPIRED) "ادخل من جديد وجيبه" else "ادخل لإنستقرام وجيبه", Icons.Rounded.Login, Modifier.fillMaxWidth().height(56.dp)) { a.loginSite = "instagram"; a.page = "login" }
                    BigButton("إعادة المحاولة", Icons.Rounded.Refresh, Modifier.fillMaxWidth(), primary = false) { fetch(url) }
                }
            }
        }
    }
    }
}

/** شرح ليش الريل ما جاش، بكلام واضح. الأزرار تحت الشاشة. */
@Composable
private fun GateCard(g: Gate) {
    val (icon, title, body) = when (g) {
        Gate.IG_EXPIRED -> Triple(Icons.Rounded.LockClock, "دخولك لإنستقرام انتهى",
            "إنستقرام طلّعك من الحساب اللي في جالب (تغيّرت كلمة السر أو الجلسة قدمت). ادخل من جديد، وجالب يرجع يجيب الريل وحده.")
        Gate.IG_BLOCKED -> Triple(Icons.Rounded.Block, "إنستقرام مانع هالريل حتى على حسابك",
            "حسابك داخل في جالب، لكن إنستقرام ما يخليه يشوف هالريل (ممكن عمر الحساب أو بلده). افتحه في تطبيق إنستقرام بنفس الحساب: لو ما ظهرش، ادخل بحساب ثاني.")
        Gate.IG_VISITOR_LIMIT -> Triple(Icons.Rounded.Lock, "إنستقرام يبي دخول باش يعطيك هالفيديو",
            "إنستقرام قافل الجلب كزائر توا (كثرة طلبات من نفس الشبكة، أو المنشور يبي حساب). ادخل لحسابك مرة وحدة من جالب، وبعدها يجيبه عادي.")
        else -> Triple(Icons.Rounded.Lock, "هالريل مقيّد على الزوار",
            "صاحبه خلاه يبان بس للحسابات الداخلة (حسب العمر أو البلد)، وجالب يجلب كزائر. ادخل لحسابك في إنستقرام مرة وحدة من جالب، وبعدها يجيب هالريل وأي ريل مقيّد زيه.")
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ice), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Royal) }
            Spacer(Modifier.width(10.dp)); Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp)); Text(body, color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
        if (g == Gate.IG_LOGIN || g == Gate.IG_VISITOR_LIMIT) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Frost).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, null, tint = Good, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("كلمة السر تكتبها في صفحة إنستقرام نفسها، والدخول يتحفظ في جوالك بس.", color = Ink, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun Preview(inf: Info) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(1.dp, Line, RoundedCornerShape(20.dp)).background(Snow)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Ice)) {
            if (inf.thumb != null) AsyncImage(inf.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (inf.playlist) Icons.Rounded.PlaylistPlay else Icons.Rounded.PlayCircle, null, tint = Royal, modifier = Modifier.align(Alignment.Center).size(52.dp))
            Box(Modifier.align(Alignment.TopStart).padding(10.dp)) { SiteBadge(inf.site) }
            val tag = if (inf.playlist) "${inf.entries.size} مقطع" else if (inf.duration > 0) clock(inf.duration) else null
            if (tag != null) Text(tag, color = Snow, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                .clip(RoundedCornerShape(8.dp)).background(Ink.copy(alpha = .8f)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Text(inf.title, Modifier.padding(14.dp), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (inf.playlist) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            inf.entries.take(4).forEachIndexed { i, e -> Text("${i + 1}. ${e.title}", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (inf.entries.size > 4) Text("و${inf.entries.size - 4} غيرها", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Segment(t: String, icon: androidx.compose.ui.graphics.vector.ImageVector, sel: Boolean, m: Modifier, onClick: () -> Unit) {
    Row(m.height(48.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) Royal else Snow).border(1.dp, if (sel) Royal else Line, RoundedCornerShape(14.dp)).press(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = if (sel) Snow else Muted, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Text(t, color = if (sel) Snow else Muted, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Option(t: String, sub: String, sel: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (sel) Frost else Snow).border(if (sel) 1.5.dp else 1.dp, if (sel) Royal else Line, RoundedCornerShape(14.dp))
        .press(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioDot(sel); Spacer(Modifier.width(10.dp))
        Text(t, Modifier.weight(1f), fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) RoyalDeep else Ink)
        Text(sub, color = if (sel) Royal else Muted, fontSize = 13.sp)
    }
}

@Composable fun RadioDot(sel: Boolean) {
    Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).border(2.dp, if (sel) Royal else Line, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
        if (sel) Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(Royal))
    }
}

@Composable fun switchColors() = SwitchDefaults.colors(checkedTrackColor = Royal, checkedThumbColor = Snow, uncheckedTrackColor = Ice, uncheckedBorderColor = Line, uncheckedThumbColor = Muted)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimBox(dur: Int, on: Boolean, range: ClosedFloatingPointRange<Float>, setOn: (Boolean) -> Unit, setRange: (ClosedFloatingPointRange<Float>) -> Unit) {
    Card(pad = 14) {
        Row(Modifier.press { setOn(!on) }, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ContentCut, null, tint = Royal); Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("قص المقطع", fontWeight = FontWeight.Bold)
                Text(if (on) "من ${clock((range.start * dur).toInt())} إلى ${clock((range.endInclusive * dur).toInt())}" else "حمّل جزء معيّن بس", color = Muted, fontSize = 13.sp)
            }
            Switch(on, setOn, colors = switchColors())
        }
        AnimatedVisibility(on) {
            RangeSlider(range, { setRange(it) }, Modifier.semantics { contentDescription = "شريط القص" }, valueRange = 0f..1f, colors = SliderDefaults.colors(thumbColor = Royal, activeTrackColor = Royal, inactiveTrackColor = Ice))
        }
    }
}

@Composable
private fun Hints() {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("يحمّل من")
        val sites = listOf("youtube", "tiktok", "instagram", "facebook", "snapchat", "x")
        sites.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { s -> Box(Modifier.weight(1f)) { SiteTile(s) } } }
        }
        Text("وأكثر من ألف موقع غيرها. تقدر كمان تشارك الرابط من أي تطبيق وتختار «جالب».", color = Muted, fontSize = 13.sp)
    }
}

@Composable private fun SiteTile(s: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Frost).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(siteIcon(s), null, tint = siteColor(s), modifier = Modifier.size(26.dp)); Spacer(Modifier.height(4.dp))
        Text(siteName(s), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** التحميلات الجارية تحت الشاشة الرئيسية. */
@Composable
private fun ActiveMini(a: MainActivity) {
    val act = Queue.jobs.filter { it.active }
    if (act.isEmpty()) return
    SectionTitle("جاري التحميل")
    act.take(3).forEach { j ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Frost).press { a.tab = 1 }.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(siteIcon(j.site), null, tint = siteColor(j.site), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text(j.title, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (j.state == St.RUNNING && j.progress > 0) "${(j.progress * 100).toInt()}%" else if (j.state == St.WAITING) "ينتظر" else "", color = Royal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp)); Progress(j.progress, indeterminate = j.state != St.RUNNING || j.progress <= 0f)
        }
    }
}
