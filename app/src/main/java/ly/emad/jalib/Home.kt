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
    var many by remember { mutableStateOf<List<String>?>(null) }   // لصقت كذا رابط مع بعض
    var pickedEntries by remember { mutableStateOf<Set<Int>>(emptySet()) }  // مقاطع القائمة اللي تبي تحملها

    var gen by remember { mutableIntStateOf(0) }   // رقم آخر جلب: نتيجة جلب قديم بطيء ما تغطيش جلب أحدث
    fun fetch(u: String) {
        TestHooks.fetches++
        Speed.tapAt = System.currentTimeMillis(); Speed.gotAt = 0; Speed.shownAt = 0
        val links = findUrls(u)
        if (links.size > 1) { gen++; focus.clearFocus(); loading = false; info = null; err = null; gate = Gate.NONE; many = links; return }
        many = null
        val link = links.firstOrNull() ?: u.trim()
        if (link.isBlank()) return
        val retryAfterLogin = gate != Gate.NONE
        val my = ++gen
        focus.clearFocus(); loading = true; err = null; gate = Gate.NONE; fixed = false; info = null; trim = false
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { TestHooks.err?.let { throw RuntimeException(it) }; TestHooks.info ?: Engine.info(c, link) } }
            if (my != gen) return@launch
            r.onSuccess { i -> Speed.gotAt = System.currentTimeMillis(); info = i; fixed = retryAfterLogin; pickedEntries = i.entries.indices.toSet(); height = (i.qualities.firstOrNull { it.height in 1..1080 && it.compat } ?: i.qualities.firstOrNull { it.height in 1..1080 })?.height ?: i.qualities.firstOrNull()?.height ?: 1080; range = 0f..1f }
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
    LaunchedEffect(a.shared) { a.shared?.let { url = it; auto = false; a.shared = null; if (a.offer.any { o -> it.contains(o) }) a.offer = emptyList(); fetch(it) } }

    // الحافظة فيها رابط جديد: نسألوا «نحمله؟» (الشاشة الرئيسية بتجيب نفسها لهني من أي تبويب)
    val offer = a.offer.takeIf { it.isNotEmpty() && !loading && info == null && many == null && !(it.size == 1 && it[0] == url) }
    fun acceptOffer(l: List<String>) {
        a.offer = emptyList()
        if (l.size > 1) fetch(l.joinToString(" ")) else { url = l[0]; auto = true; fetch(l[0]) }
    }

    val showGate = gate != Gate.NONE && err != null && !loading
    val bottomBar = showGate || offer != null
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = if (bottomBar) 150.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // سؤال الحافظة فوق، وأزراره تحت
        if (offer != null) OfferCard(offer)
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
            if (url.isNotEmpty()) Icon(Icons.Rounded.Close, "مسح", tint = Muted, modifier = Modifier.padding(start = 6.dp).size(22.dp).press { gen++; loading = false; url = ""; info = null; err = null; gate = Gate.NONE; auto = false; many = null })
            else Icon(Icons.Rounded.ContentPaste, "لصق", tint = Royal, modifier = Modifier.padding(start = 6.dp).size(24.dp).press { readUrls(c)?.let { url = it; a.offer = emptyList(); Prefs.lastClip = findUrls(it).joinToString(" "); fetch(it) } })
        }
        if (info == null && !loading && many == null && offer == null) BigButton("جلب الفيديو", Icons.Rounded.Search, Modifier.fillMaxWidth(), enabled = url.isNotBlank()) { fetch(url) }

        AnimatedContent(Triple(loading, info, err), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "home") { (ld, inf, e) ->
            val links = many
            when {
                links != null && !ld -> ManyCard(links, kind, { kind = it }) {
                    enqueueMany(c, links, kind); many = null; url = ""; auto = false; a.tab = 1
                }
                ld -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Shimmer(Modifier.fillMaxWidth().height(190.dp)); Shimmer(Modifier.fillMaxWidth(.8f).height(20.dp)); Shimmer(Modifier.fillMaxWidth().height(48.dp))
                    Text("جارٍ جلب المعلومات من الموقع…", color = Muted, fontSize = 13.sp)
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
                        Text("تم الدخول إلى إنستقرام، وهذا الريل المقيّد جاهز", color = Good, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Preview(inf)
                    if (inf.image) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Frost).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Image, null, tint = Royal); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("هذا المنشور صورة", fontWeight = FontWeight.Bold)
                            Text(if (inf.imageW > 0) "تُحمَّل بأعلى دقة (${inf.imageW}×${inf.imageH}) إلى ألبوم جالب" else "تُحمَّل بأعلى دقة إلى ألبوم جالب في المعرض", color = Muted, fontSize = 13.sp)
                        }
                    }
                    // فيديو أو صوت (للمنشور المخلوط: يخص الفيديوهات بس، والصور تتحمل صور)
                    if (inf.hasVideo) {
                    if (inf.playlist && inf.entries.any { it.image }) Text("الفيديوهات الموجودة في المنشور:", color = Muted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Segment("فيديو", Icons.Rounded.Movie, kind == Kind.VIDEO, Modifier.weight(1f)) { kind = Kind.VIDEO }
                        Segment("صوت", Icons.Rounded.MusicNote, kind == Kind.AUDIO, Modifier.weight(1f)) { kind = Kind.AUDIO }
                    }
                    if (kind == Kind.VIDEO) {
                        val qs = if (inf.playlist) listOf(1080, 720, 480, 360).map { Quality(it, 0) } else inf.qualities
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            qs.forEach { q -> Option(Engine.qualityLabel(q.height), listOfNotNull(if (q.size > 0) "≈ ${size(q.size)}" else null, if (!q.compat) "يُحوَّل بعد التحميل" else null).joinToString(" · "), height == q.height) { height = q.height } }
                        }
                        if (inf.hasSubs || (inf.playlist && inf.entries.none { it.image })) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ClosedCaption, null, tint = Royal); Spacer(Modifier.width(8.dp))
                            Text("تحميل الترجمة مع الفيديو", Modifier.weight(1f)); Switch(subs, { subs = it }, colors = switchColors())
                        }
                    } else {
                        val ab = if (inf.duration > 0) inf.duration * 40_000L else inf.audioSize
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Option("MP3 · 320", if (ab > 0) "≈ ${size(ab)}" else "يعمل على كل الأجهزة", afmt == "mp3") { afmt = "mp3" }
                            Option("M4A · الجودة الأصلية", if (inf.audioSize > 0) "≈ ${size(inf.audioSize)}" else "أصغر حجمًا", afmt == "m4a") { afmt = "m4a" }
                        }
                    }
                    }
                    if (!inf.playlist && !inf.image && inf.duration > 2) TrimBox(inf.duration, trim, range, { trim = it }, { range = it })
                    if (inf.playlist) EntryPicker(inf, pickedEntries) { pickedEntries = it }
                    val label = when {
                        inf.image -> "تحميل الصورة"
                        inf.playlist -> if (pickedEntries.size == inf.entries.size) "تحميل الكل (${inf.entries.size})" else "تحميل المختار (${pickedEntries.size})"
                        kind == Kind.VIDEO -> "تحميل الفيديو"; else -> "تحميل الصوت"
                    }
                    BigButton(label, Icons.Rounded.Download, Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = "زر التحميل" }, enabled = !inf.playlist || pickedEntries.isNotEmpty()) {
                        val (f, t) = if (trim) (range.start * inf.duration).toInt() to (range.endInclusive * inf.duration).toInt() else null to null
                        val h = if (kind == Kind.VIDEO) maxOf(height, 0) else 0
                        // الحجم المتوقع (لحد الواي فاي): جودة الفيديو اللي اخترتها، ولا الصوت تقريباً
                        val est = if (kind == Kind.VIDEO) inf.qualities.firstOrNull { it.height == h }?.size ?: 0L
                            else if (inf.duration > 0) inf.duration * 40_000L else inf.audioSize
                        val part = if (f != null && t != null && inf.duration > 0) est * (t - f) / inf.duration else est
                        enqueue(c, inf, if (inf.image) Kind.IMAGE else kind, h, f, t, afmt, subs, pick = pickedEntries, size = part)
                        info = null; url = ""; auto = false
                    }
                }
                else -> Hints(a)
            }
        }
        ActiveMini(a)
    }
    // أزرار الدخول تحت قريبة من الصبع، والشرح فوق
    AnimatedVisibility(offer != null && !showGate, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
        val l = offer ?: emptyList()
        Column(Modifier.fillMaxWidth().background(Snow).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (l.size > 1) "نعم، حمّلها (${l.size})" else "نعم، حمّله", Icons.Rounded.Download, Modifier.fillMaxWidth().height(56.dp)) { acceptOffer(l) }
            BigButton("لا، شكراً", null, Modifier.fillMaxWidth(), primary = false) { a.offer = emptyList() }
        }
    }
    AnimatedVisibility(showGate, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
        Column(Modifier.fillMaxWidth().background(Snow).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (gate) {
                Gate.IG_BLOCKED -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("حساب آخر", Icons.Rounded.SwitchAccount, Modifier.weight(1f), primary = false) { Cookies.remove(c, "instagram"); a.loginSite = "instagram"; a.page = "login" }
                    BigButton("إعادة المحاولة", Icons.Rounded.Refresh, Modifier.weight(1f)) { fetch(url) }
                }
                else -> {
                    BigButton(if (gate == Gate.IG_EXPIRED) "سجّل الدخول من جديد واجلبه" else "سجّل الدخول إلى إنستقرام واجلبه", Icons.Rounded.Login, Modifier.fillMaxWidth().height(56.dp)) { a.loginSite = "instagram"; a.page = "login" }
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
        Gate.IG_EXPIRED -> Triple(Icons.Rounded.LockClock, "انتهت جلسة دخولك إلى إنستقرام",
            "أخرجك إنستقرام من الحساب المسجّل في جالب (تغيّرت كلمة المرور أو انتهت الجلسة). سجّل الدخول من جديد، وسيجلب جالب الريل تلقائيًا.")
        Gate.IG_BLOCKED -> Triple(Icons.Rounded.Block, "إنستقرام يحجب هذا الريل حتى عن حسابك",
            "حسابك مسجّل في جالب، لكن إنستقرام لا يسمح له بمشاهدة هذا الريل (ربما بسبب عمر الحساب أو بلده). افتحه في تطبيق إنستقرام بالحساب نفسه: إن لم يظهر، فسجّل الدخول بحساب آخر.")
        Gate.IG_VISITOR_LIMIT -> Triple(Icons.Rounded.Lock, "يتطلب إنستقرام تسجيل الدخول لجلب هذا الفيديو",
            "يمنع إنستقرام الجلب كزائر الآن (كثرة الطلبات من الشبكة نفسها، أو المنشور يتطلب حسابًا). سجّل الدخول إلى حسابك مرة واحدة من جالب، وبعدها سيجلبه بشكل طبيعي.")
        else -> Triple(Icons.Rounded.Lock, "هذا الريل مقيّد على الزوار",
            "جعله صاحبه مرئيًا للحسابات المسجّلة فقط (حسب العمر أو البلد)، وجالب يجلب كزائر. سجّل الدخول إلى حسابك في إنستقرام مرة واحدة من جالب، وبعدها سيجلب هذا الريل وأي ريل مقيّد مثله.")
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
                Text("تكتب كلمة المرور في صفحة إنستقرام نفسها، ويُحفظ الدخول في جوالك فقط.", color = Ink, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun Preview(inf: Info) {
    SideEffect { if (Speed.gotAt > 0 && Speed.shownAt == 0L) Speed.shownAt = System.currentTimeMillis() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(1.dp, Line, RoundedCornerShape(20.dp)).background(Snow)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Ice)) {
            if (inf.thumb != null) AsyncImage(inf.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (inf.image) Icons.Rounded.Image else if (inf.playlist) Icons.Rounded.PlaylistPlay else Icons.Rounded.PlayCircle, null, tint = Royal, modifier = Modifier.align(Alignment.Center).size(52.dp))
            Box(Modifier.align(Alignment.TopStart).padding(10.dp)) { SiteBadge(inf.site) }
            val tag = if (inf.image) "صورة" else if (inf.playlist) "${inf.entries.size} ${if (inf.entries.any { it.image }) "عناصر" else "مقطع"}" else if (inf.duration > 0) clock(inf.duration) else null
            if (tag != null) Text(tag, color = Snow, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                .clip(RoundedCornerShape(8.dp)).background(Ink.copy(alpha = .8f)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Text(inf.title, Modifier.padding(14.dp), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                Text(if (on) "من ${clock((range.start * dur).toInt())} إلى ${clock((range.endInclusive * dur).toInt())}" else "حمّل جزءًا معيّنًا فقط", color = Muted, fontSize = 13.sp)
            }
            Switch(on, setOn, colors = switchColors())
        }
        AnimatedVisibility(on) {
            RangeSlider(range, { setRange(it) }, Modifier.semantics { contentDescription = "شريط القص" }, valueRange = 0f..1f, colors = SliderDefaults.colors(thumbColor = Royal, activeTrackColor = Royal, inactiveTrackColor = Ice))
        }
    }
}

@Composable
private fun Hints(a: MainActivity) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Frost).border(1.dp, Line, RoundedCornerShape(16.dp)).press { a.page = "statuses" }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Forum, null, tint = Good); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("حالات واتساب", fontWeight = FontWeight.Bold)
                Text("احفظ الحالات التي شاهدتها في المعرض", color = Muted, fontSize = 12.sp)
            }
            Icon(Icons.Rounded.ChevronLeft, null, tint = Muted)
        }
        SectionTitle("يحمّل من")
        val sites = listOf("youtube", "tiktok", "instagram", "facebook", "snapchat", "x")
        sites.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { s -> Box(Modifier.weight(1f)) { SiteTile(s) } } }
        }
        Text("وأكثر من ألف موقع آخر. يمكنك أيضًا مشاركة الرابط من أي تطبيق واختيار «جالب».", color = Muted, fontSize = 13.sp)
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
    SectionTitle("جارٍ التحميل")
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

/** سؤال الحافظة: رابط (ولا كذا رابط) نسخته من تطبيق ثاني. */
@Composable
private fun OfferCard(l: List<String>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Frost).border(1.5.dp, Royal, RoundedCornerShape(18.dp)).padding(14.dp)
        .semantics { contentDescription = "وُجد رابط منسوخ" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ContentPaste, null, tint = Royal, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(if (l.size > 1) "وُجدت ${l.size} روابط منسوخة" else "وُجد رابط منسوخ", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            SiteBadge(Engine.siteOf("", l[0]))
        }
        Spacer(Modifier.height(6.dp))
        l.take(3).forEach { Text(it, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(textDirection = TextDirection.Ltr)) }
        if (l.size > 3) Text("و${l.size - 3} غيرها", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(if (l.size > 1) "هل تريد إضافتها كلها إلى الطابور؟" else "نسخته قبل قليل. هل تريد تحميله؟", color = Royal, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}

/** لصقت كذا رابط: يتحطوا كلهم في الطابور ويتحملوا وحدة بوحدة. */
@Composable
private fun ManyCard(l: List<String>, kind: Kind, setKind: (Kind) -> Unit, go: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlaylistAdd, null, tint = Royal); Spacer(Modifier.width(8.dp))
                Text("وُجدت ${l.size} روابط", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            l.take(6).forEachIndexed { i, u ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Icon(siteIcon(Engine.siteOf("", u)), null, tint = siteColor(Engine.siteOf("", u)), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                    Text("${i + 1}. $u", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(textDirection = TextDirection.Ltr))
                }
            }
            if (l.size > 6) Text("و${l.size - 6} غيرها", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text("تُحمَّل واحدًا تلو الآخر في الخلفية، ويعرض الإشعار «1 من ${l.size}». الفيديو بجودة 1080 أو أقل.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Segment("فيديو", Icons.Rounded.Movie, kind == Kind.VIDEO, Modifier.weight(1f)) { setKind(Kind.VIDEO) }
            Segment("صوت", Icons.Rounded.MusicNote, kind == Kind.AUDIO, Modifier.weight(1f)) { setKind(Kind.AUDIO) }
        }
        BigButton("حمّلها كلها (${l.size})", Icons.Rounded.Download, Modifier.fillMaxWidth().height(56.dp), onClick = go)
    }
}

/** مقاطع قائمة التشغيل: تختار اللي تبيه (الكل مختار من الأول). */
@Composable
private fun EntryPicker(inf: Info, sel: Set<Int>, set: (Set<Int>) -> Unit) {
    var all by remember(inf) { mutableStateOf(inf.entries.size <= 30) }
    Card(pad = 12) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("اخترت ${sel.size} من ${inf.entries.size}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (sel.size == inf.entries.size) "إلغاء التحديد" else "تحديد الكل", color = Royal, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.press { set(if (sel.size == inf.entries.size) emptySet() else inf.entries.indices.toSet()) }.padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        val shown = if (all) inf.entries.indices else inf.entries.indices.take(30)
        shown.forEach { i ->
            val on = i in sel
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Frost else Snow)
                .border(1.dp, if (on) Royal.copy(alpha = .6f) else Line, RoundedCornerShape(12.dp)).press { set(if (on) sel - i else sel + i) }
                .semantics { contentDescription = "مقطع ${i + 1}" }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) Royal else Snow).border(1.5.dp, if (on) Royal else Line, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                    if (on) Icon(Icons.Rounded.Check, null, tint = Snow, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(10.dp))
                val e = inf.entries[i]
                if (e.thumb != null) Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Ice)) {
                    AsyncImage(e.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (!e.image) Icon(Icons.Rounded.PlayCircle, null, tint = Snow, modifier = Modifier.align(Alignment.Center).size(18.dp))
                } else if (e.index > 0) Icon(if (e.image) Icons.Rounded.Image else Icons.Rounded.Movie, null, tint = Royal, modifier = Modifier.size(20.dp))
                if (e.thumb != null || e.index > 0) Spacer(Modifier.width(10.dp))
                Text(if (e.index > 0) e.title else "${i + 1}. ${e.title}", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!all) Text("عرض الـ${inf.entries.size - 30} المتبقية", color = Royal, fontWeight = FontWeight.Medium, fontSize = 13.sp,
            modifier = Modifier.press { all = true }.padding(8.dp))
    }
}
