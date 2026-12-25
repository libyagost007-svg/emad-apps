package ly.emad.jalib

import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// أبيض صافٍ وأزرق ملكي، والأزرق الفاتح للمساحات الثانوية فقط
val Snow = Color(0xFFFFFFFF)
val Frost = Color(0xFFF4F8FE)
val Ice = Color(0xFFE8F0FC)
val Line = Color(0xFFDCE6F5)
val Royal = Color(0xFF1A47A0)
val RoyalDeep = Color(0xFF123A86)
val Sky = Color(0xFF3D73D9)
val Ink = Color(0xFF0F2547)
val Muted = Color(0xFF6A7D9C)
val Danger = Color(0xFFC0392B)
val Good = Color(0xFF1F8A5B)
val Warn = Color(0xFFB7791F)

val Tajawal = FontFamily(Font(R.font.tajawal_regular, FontWeight.Normal), Font(R.font.tajawal_medium, FontWeight.Medium), Font(R.font.tajawal_bold, FontWeight.Bold))

@Composable fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Royal, onPrimary = Snow, background = Snow, surface = Snow, onSurface = Ink, onBackground = Ink,
        surfaceVariant = Frost, secondaryContainer = Ice, error = Danger)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalTextStyle provides TextStyle(fontFamily = Tajawal, color = Ink, fontSize = 15.sp, lineHeight = 22.sp), content = content)
    }
}

fun size(b: Long): String = when {
    b <= 0 -> "—"
    b < 1024 * 1000 -> "${(b + 512) / 1024} ك.ب"
    b < 1024L * 1024 * 1000 -> String.format(Locale.US, "%.0f م.ب", b / 1048576f)
    else -> String.format(Locale.US, "%.1f ج.ب", b / 1073741824f)
}

fun clock(s: Int): String = if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.US, "%d:%02d", s / 60, s % 60)

fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val h = LocalHapticFeedback.current
    val s by animateFloatAsState(if (down) .95f else 1f, spring(.5f, 800f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, enabled, role = Role.Button) { h.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
}

@Composable fun BigButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (!enabled) Line else if (primary) Royal else Snow
    Row(modifier.height(52.dp).clip(RoundedCornerShape(16.dp))
        .then(if (primary && enabled) Modifier.background(Brush.horizontalGradient(listOf(Sky, Royal, RoyalDeep))) else Modifier.background(bg))
        .then(if (!primary) Modifier.border(1.dp, Line, RoundedCornerShape(16.dp)) else Modifier)
        .press(enabled, onClick).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val fg = if (primary) Snow else Royal
        if (icon != null) { Icon(icon, null, tint = if (enabled) fg else Muted, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) fg else Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable fun Card(modifier: Modifier = Modifier, pad: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Snow).border(1.dp, Line, RoundedCornerShape(20.dp)).padding(pad.dp), content = content)
}

@Composable fun Chip(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Royal else Frost, label = "chip")
    Row(Modifier.clip(RoundedCornerShape(50)).background(bg).border(1.dp, if (selected) Royal else Line, RoundedCornerShape(50)).press(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(16.dp), tint = if (selected) Snow else Royal); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (selected) Snow else Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

fun siteName(s: String) = when (s) {
    "youtube" -> "يوتيوب"; "tiktok" -> "تيك توك"; "instagram" -> "إنستقرام"; "facebook" -> "فيسبوك"
    "snapchat" -> "سناب شات"; "x" -> "إكس"; "local" -> "محوّل"; else -> s
}

fun siteColor(s: String) = when (s) {
    "youtube" -> Color(0xFFE53935); "tiktok" -> Color(0xFF111111); "instagram" -> Color(0xFFD62976); "facebook" -> Color(0xFF1877F2)
    "snapchat" -> Color(0xFFE6C200); "x" -> Color(0xFF14171A); "local" -> Good; else -> Royal
}

fun siteIcon(s: String): ImageVector = when (s) {
    "youtube" -> Icons.Rounded.SmartDisplay; "tiktok" -> Icons.Rounded.MusicVideo; "instagram" -> Icons.Rounded.PhotoCamera
    "facebook" -> Icons.Rounded.Groups; "snapchat" -> Icons.Rounded.ChatBubble; "x" -> Icons.Rounded.Tag; "local" -> Icons.Rounded.Transform
    else -> Icons.Rounded.Language
}

@Composable fun SiteBadge(site: String) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Snow).border(1.dp, Line, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(siteIcon(site), null, Modifier.size(14.dp), tint = siteColor(site)); Spacer(Modifier.width(5.dp))
        Text(siteName(site), fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable fun Progress(p: Float, modifier: Modifier = Modifier, indeterminate: Boolean = false) {
    val a by animateFloatAsState(p.coerceIn(0f, 1f), tween(350), label = "p")
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Ice)) {
        if (indeterminate) {
            val t = rememberInfiniteTransition(label = "ind"); val x by t.animateFloat(-0.3f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "x")
            Box(Modifier.fillMaxWidth(0.3f).fillMaxHeight().graphicsLayer { translationX = -x * size.width * 3.3f }.clip(CircleShape).background(Royal))
        } else Box(Modifier.fillMaxWidth(a).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(Royal, Sky))))
    }
}

@Composable fun Shimmer(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "sh"); val a by t.animateFloat(.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(modifier.graphicsLayer { alpha = a }.clip(RoundedCornerShape(14.dp)).background(Ice))
}

@Composable fun SectionTitle(t: String) = Text(t, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))

/** صف يتمرر بالعرض (زي فلاتر المكتبة): لما يوصل لطرفه ما يسلّمش السحبة للصفحات، فالتبويب ما يتبدلش وأنت تقلّب فيه. */
val KeepHorizontal = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
                              source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) = androidx.compose.ui.geometry.Offset(available.x, 0f)
    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity) =
        androidx.compose.ui.unit.Velocity(available.x, 0f)
}
