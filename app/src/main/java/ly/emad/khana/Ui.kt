package ly.emad.khana

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role as SRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

// ليل كحلي غامق، وذهب للي يتضغط عليه، والورق وحده الفاتح
val Night = Color(0xFF0A0E16)
val Night2 = Color(0xFF121A28)
val Card = Color(0xFF151C2A)
val Card2 = Color(0xFF1A2333)
val Edge = Color(0xFF262F40)
val Gold = Color(0xFFD9B46C)
val GoldLight = Color(0xFFF3DDA6)
val GoldDeep = Color(0xFFA9823F)
val Ivory = Color(0xFFF4EFE4)
val Sub = Color(0xFF97A0B0)
val Mute = Color(0xFF5E6878)
val Green = Color(0xFF3DD68C)
val Blue = Color(0xFF7FA7D9)
val Amber = Color(0xFFF2B84B)
val Alarm = Color(0xFFFF7A6B)
val PaperC = Color(0xFFF1EDE4)

val GoldBrush = Brush.linearGradient(listOf(Color(0xFFF6E3B0), Gold, GoldDeep))
val GoldText = Brush.verticalGradient(listOf(Color(0xFFFFF1C9), Color(0xFFC99A4E)))
val HeroBrush = Brush.linearGradient(listOf(Color(0xFF1F2738), Color(0xFF111723)))

val Tajawal = FontFamily(Font(R.font.tajawal_regular, FontWeight.Normal), Font(R.font.tajawal_medium, FontWeight.Medium), Font(R.font.tajawal_bold, FontWeight.Bold))

@Composable fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, onPrimary = Night, background = Night, surface = Card, onSurface = Ivory, onBackground = Ivory, error = Alarm)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalTextStyle provides TextStyle(fontFamily = Tajawal, color = Ivory, fontSize = 16.sp, lineHeight = 24.sp), content = content)
    }
}

/** خلفية التطبيق: كحلي متدرج وضوء ذهبي خفيف من فوق. */
fun Modifier.appBg() = drawBehind {
    drawRect(Brush.verticalGradient(listOf(Night2, Night)))
    drawRect(Brush.radialGradient(listOf(Gold.copy(alpha = .16f), Color.Transparent), center = Offset(size.width * .85f, 0f), radius = size.width * 1.1f))
}

fun Modifier.press(enabled: Boolean = true, desc: String? = null, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val h = LocalHapticFeedback.current
    val s by animateFloatAsState(if (down) .95f else 1f, spring(.5f, 700f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
        .then(if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier)
        .clickable(src, null, enabled, role = SRole.Button) { h.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
}

/** زر ذهبي كبير. */
@Composable fun GoldButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, busy: Boolean = false, height: Dp = 56.dp, onClick: () -> Unit) {
    val a by animateFloatAsState(if (enabled) 1f else .45f, label = "a")
    Box(modifier.height(height).shadow(if (enabled) 14.dp else 0.dp, RoundedCornerShape(18.dp), ambientColor = Gold, spotColor = Color.Black)
        .clip(RoundedCornerShape(18.dp)).background(GoldBrush, alpha = a).then(if (busy) Modifier.shimmer() else Modifier).press(enabled && !busy, text, onClick), Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = Night); Spacer(Modifier.width(8.dp)) }
            Text(if (busy) "لحظة…" else text, color = Night, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

/** زر ثانوي شفاف بحدود. */
@Composable fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, busy: Boolean = false, height: Dp = 52.dp, color: Color = Gold, onClick: () -> Unit) {
    Box(modifier.height(height).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Color(0xFF3A4456), RoundedCornerShape(16.dp))
        .then(if (busy) Modifier.shimmer() else Modifier).press(enabled && !busy, text, onClick), Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = color); Spacer(Modifier.width(8.dp)) }
            Text(if (busy) "لحظة…" else text, color = if (enabled) color else Mute, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

/** بطاقة بحدود ذهبية خفيفة. */
fun Modifier.panel(radius: Dp = 22.dp, hero: Boolean = false) = clip(RoundedCornerShape(radius))
    .then(if (hero) Modifier.background(HeroBrush) else Modifier.background(Card))
    .border(1.dp, Brush.linearGradient(listOf(Gold.copy(alpha = .5f), Gold.copy(alpha = .06f), Gold.copy(alpha = .3f))), RoundedCornerShape(radius))

/** لمعة تمشي على الزر وهو يشتغل. */
fun Modifier.shimmer(): Modifier = composed {
    val t = rememberInfiniteTransition(label = "sh"); val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "x")
    drawWithContent {
        drawContent()
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .35f), Color.Transparent), start = Offset(size.width * x - size.width * .3f, 0f), end = Offset(size.width * x + size.width * .3f, size.height)))
    }
}

@Composable fun Title(t: String, sub: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(t, style = TextStyle(brush = GoldText, fontFamily = Tajawal, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp))
        if (sub != null) Text(sub, color = Sub, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable fun Pill(t: String, color: Color, modifier: Modifier = Modifier) =
    Text(t, modifier.clip(CircleShape).background(color.copy(alpha = .15f)).padding(horizontal = 10.dp, vertical = 3.dp), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)

@Composable fun RoundIcon(icon: ImageVector, desc: String, tint: Color = Gold, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Card).border(1.dp, Gold.copy(alpha = .3f), CircleShape).press(desc = desc, onClick = onClick), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * .5f), tint = tint)
    }
}

@Composable fun Empty(icon: ImageVector, t: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Card2).border(1.dp, Gold.copy(alpha = .3f), CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(40.dp), tint = Gold) }
        Spacer(Modifier.height(14.dp)); Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(sub, color = Sub, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 30.dp))
    }
}

/** صور مصغّرة للنماذج والنسخ. */
object Thumbs {
    private val cache = LruCache<String, ImageBitmap>(40)
    fun get(f: File, px: Int = 360): ImageBitmap? {
        val k = f.path + f.lastModified(); cache.get(k)?.let { return it }
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
        val b = BitmapFactory.decodeFile(f.path, o)?.asImageBitmap() ?: return null
        cache.put(k, b); return b
    }
}

/** عدد مع معدوده بالفصحى: many منصوب («نصًا») من 11 إلى 99، ومن غير تنوين مع 0 و100. */
fun countWord(n: Int, one: String, two: String, few: String, many: String) = when { n == 1 -> one; n == 2 -> two; n % 100 in 3..10 -> "$n $few"; n % 100 in 11..99 -> "$n $many"; else -> "$n ${many.removeSuffix("ًا")}" }
