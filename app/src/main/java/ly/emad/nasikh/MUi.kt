package ly.emad.nasikh

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// الثيم الثلجي بألوان شعار مصرف الواحة: الأصفر الذهبي والرمادي، على أبيض ثلجي
val IceTop = Color(0xFFFFFFFF)
val IceMid = Color(0xFFF3F7FB)
val IceLow = Color(0xFFE6EDF5)
val Card1 = Color(0xFFFFFFFF)
val Card2 = Color(0xFFF1F5F9)
val Gold = Color(0xFFFFCC66)
val GoldLight = Color(0xFFFFE3A3)
val GoldDark = Color(0xFFF0B240)
val GoldDeep = Color(0xFFD29A2A)
val GoldInk = Color(0xFF8A6110)
val Ink = Color(0xFF2A2B2D)
val Sub = Color(0xFF6F7378)
val Mute = Color(0xFFA0A5AA)
val Line = Color(0xFFE2E8EF)
val Ok = Color(0xFF1E9E6A)
val Bad = Color(0xFFD64545)
val Info = Color(0xFF3F74B5)
val GoldGrad = Brush.linearGradient(listOf(GoldLight, Gold, GoldDark))
val GoldEdge = Brush.linearGradient(listOf(Gold.copy(alpha = .75f), Color(0xFFC9D6E3).copy(alpha = .6f), Gold.copy(alpha = .5f)))

/** الواجهة من اليمين لليسار في كل مكان (حتى غطاء البريد اللي ما ياخذش اتجاه التطبيق)، وكل فقرة تاخذ اتجاهها من حروفها:
 *  العربي من اليمين، والاسم اللاتيني يقعد مرتب وعلى اليمين كمان. */
@Composable fun Ice(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalTextStyle provides TextStyle(fontFamily = Tajawal, color = Ink, fontSize = 15.sp, lineHeight = 22.sp, textDirection = TextDirection.Content, textAlign = TextAlign.Right), content = content)
}

/** شاشة ثلجية: عنوان فوق، المحتوى في الوسط، والأزرار تحت قريبة من الإبهام. */
@Composable fun IceScreen(title: String, sub: String, back: Boolean = false, tab: Int? = null, scroll: Boolean = true, action: (@Composable () -> Unit)? = null,
                          bottom: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Ice {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IceTop, IceMid, IceLow)))) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 22.dp, end = 14.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = Sub, maxLines = 2)
            }
            action?.invoke()
            if (back) Box(Modifier.padding(start = 8.dp).size(44.dp).clip(CircleShape).background(Card1).border(1.dp, GoldEdge, CircleShape).press { Nav.pop() }.semantics { contentDescription = "رجوع" }, Alignment.Center) {
                Icon(Icons.Rounded.ChevronLeft, null, tint = GoldDeep, modifier = Modifier.size(26.dp))
            }
        }
        val body = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp)
        Column(if (scroll) body.verticalScroll(rememberScrollState()) else body, verticalArrangement = Arrangement.spacedBy(12.dp)) { Spacer(Modifier.height(4.dp)); content(); Spacer(Modifier.height(8.dp)) }
        if (bottom != null) Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 10.dp, top = 4.dp).then(if (tab == null) Modifier.navigationBarsPadding().imePadding() else Modifier.imePadding()), verticalArrangement = Arrangement.spacedBy(8.dp), content = bottom)
        if (tab != null) MTabBar(tab)
    }
}

object MTabs { var cur by mutableIntStateOf(0) }

@Composable fun MTabBar(cur: Int) {
    val c = androidx.compose.ui.platform.LocalContext.current
    val items = listOf(Triple("إرسال", Icons.Rounded.Send, 0), Triple("البريد", Icons.Rounded.Mail, 1), Triple("الحساب", Icons.Rounded.Person, 2))
    Column(Modifier.fillMaxWidth().background(Card1)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .45f)))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(66.dp)) {
            items.forEach { (t, ic, i) ->
                val on = i == cur; val col by animateColorAsState(if (on) GoldDeep else Mute, label = "tab")
                Column(Modifier.weight(1f).fillMaxHeight().press { if (i == 1 && Mail.ready(c) && Mail.lastProblem == null && !Mail.hidden(c)) Mail.start(c) else if (MTabs.cur != i) { MTabs.cur = i; Nav.home() } }.semantics { contentDescription = t }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (on) GoldDeep else Color.Transparent))
                    Spacer(Modifier.height(7.dp)); Icon(ic, null, tint = col, modifier = Modifier.size(25.dp)); Text(t, fontSize = 12.sp, color = col, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable fun IceCard(modifier: Modifier = Modifier, glow: Boolean = false, fill: Color = Card1, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().then(if (glow) Modifier.shadow(10.dp, RoundedCornerShape(22.dp), ambientColor = Color(0xFF5B6B7C), spotColor = Color(0xFF5B6B7C)) else Modifier)
        .clip(RoundedCornerShape(22.dp)).background(fill).border(1.dp, GoldEdge, RoundedCornerShape(22.dp)).padding(pad), content = content)
}

@Composable fun GoldButton(text: String, icon: ImageVector? = Icons.Rounded.Send, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, working: Boolean = false, onClick: () -> Unit) {
    val a by animateFloatAsState(if (enabled) 1f else .45f, label = "a")
    Row(modifier.fillMaxWidth().height(56.dp).alpha(a).shadow(if (enabled) 8.dp else 0.dp, RoundedCornerShape(18.dp), spotColor = GoldDark).clip(RoundedCornerShape(18.dp)).background(GoldGrad)
        .then(if (busy || working) Modifier.sweep(Color.White) else Modifier).press(enabled && !busy, onClick).semantics { contentDescription = text }, Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = Ink, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
    }
}

@Composable fun LineButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, color: Color = Sub, enabled: Boolean = true, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().height(50.dp).alpha(if (enabled) 1f else .45f).clip(RoundedCornerShape(16.dp)).border(1.dp, Color(0xFFCBD4DD), RoundedCornerShape(16.dp)).background(Card1.copy(alpha = .6f)).press(enabled, onClick).semantics { contentDescription = text }, Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = color, fontWeight = FontWeight.Medium, fontSize = 15.sp)
    }
}

@Composable fun Chip(text: String, on: Boolean = false, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).then(if (on) Modifier.background(GoldGrad) else Modifier.background(Card2).border(1.dp, Color(0xFFDCE3EA), RoundedCornerShape(18.dp)))
        .press(onClick = onClick).semantics { contentDescription = text }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = if (on) Ink else Sub, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)) }
        Text(text, fontSize = 13.sp, color = if (on) Ink else Sub, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = .13f)).padding(horizontal = 10.dp, vertical = 3.dp), color = color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable fun Badge(icon: ImageVector, color: Color = GoldDeep, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Card2).border(1.dp, color.copy(alpha = .4f), CircleShape), Alignment.Center) { Icon(icon, null, tint = color, modifier = Modifier.size(size * .5f)) }
}

fun iconOf(k: String): ImageVector = when (k) {
    "exit" -> Icons.Rounded.ExitToApp; "late" -> Icons.Rounded.Schedule; "leave" -> Icons.Rounded.DateRange; "scan" -> Icons.Rounded.DocumentScanner; else -> Icons.Rounded.Email
}

/** خانة كتابة ثلجية (نص عادي، والمؤشر يقعد في مكانه). */
@Composable fun IceInput(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String = "", lines: Int = 1, mail: Boolean = false, ltr: Boolean = false, desc: String? = null) {
    var tf by remember { mutableStateOf(TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
    val shown = if (tf.text == value) tf else TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
    Column(modifier.fillMaxWidth()) {
        if (label.isNotEmpty()) Text(label, fontSize = 12.5.sp, color = Sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        BasicTextField(shown, { tf = it; if (it.text != value) onChange(it.text) }, Modifier.fillMaxWidth().semantics { contentDescription = desc ?: label.ifEmpty { hint } }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 14,
            textStyle = TextStyle(fontFamily = Tajawal, color = Ink, fontSize = 15.sp, lineHeight = 23.sp, textDirection = if (ltr) androidx.compose.ui.text.style.TextDirection.Ltr else androidx.compose.ui.text.style.TextDirection.Content),
            cursorBrush = SolidColor(GoldDeep), keyboardOptions = if (mail) KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done) else KeyboardOptions.Default,
            decorationBox = { inner -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).border(1.dp, Color(0xFFDCE3EA), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) { if (value.isEmpty() && hint.isNotEmpty()) Text(hint, color = Mute, fontSize = 14.sp); inner() } })
    }
}

@Composable fun IceInputV(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, label: String, lines: Int = 1, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.5.sp, color = Sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 16,
            textStyle = TextStyle(fontFamily = Tajawal, color = Ink, fontSize = 15.sp, lineHeight = 23.sp), cursorBrush = SolidColor(GoldDeep),
            decorationBox = { inner -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).border(1.dp, Color(0xFFDCE3EA), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) { inner() } })
    }
}

@Composable fun SectionTitle(t: String, end: String? = null, onEnd: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (end != null) Text(end, fontSize = 13.sp, color = GoldInk, fontWeight = FontWeight.Bold, modifier = Modifier.then(if (onEnd != null) Modifier.press(onClick = onEnd) else Modifier).padding(4.dp))
    }
}

@Composable fun Divider() { Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Color(0x141E2A38))) }

@Composable fun IceSheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.activity.compose.BackHandler(visible, onDismiss)
    androidx.compose.animation.AnimatedVisibility(visible, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Ice {
            Box(Modifier.fillMaxSize().background(Color(0x591E2A38)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onDismiss), Alignment.BottomCenter) {
                Column(Modifier.animateEnterExit(androidx.compose.animation.slideInVertically { it }, androidx.compose.animation.slideOutVertically { it }).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Card1).border(BorderStroke(1.dp, GoldEdge), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}.navigationBarsPadding().imePadding().padding(20.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFCBD4DD)))
                    content()
                }
            }
        }
    }
}
