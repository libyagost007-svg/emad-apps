package ly.emad.matn.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ly.emad.matn.R

@Immutable class Tones(
    val back: Color, val surface: Color, val ink: Color, val mute: Color, val line: Color, val primary: Color, val soft: Color, val onPrimary: Color, val gold: Color,
    val selection: Color, val error: Color, val onError: Color, val errorSoft: Color, val ok: Color, val okSoft: Color, val dark: Boolean,
    /** نتائج البحث داخل المستند، والنتيجة الحالية بينها. */
    val found: Color = if (dark) Color(0xFF54460C) else Color(0xFFFFE9A6), val foundNow: Color = if (dark) Color(0xFF7A4B1F) else Color(0xFFF7B267),
)
private val light = Tones(Color(0xFFFBFAFB), Color.White, Color(0xFF231A26), Color(0xFF6D6271), Color(0xFFE6DFE8), Color(0xFF5A2A5E), Color(0xFFF3E6F4), Color.White, Color(0xFF8A6420), Color(0xFFE3C9E6), Color(0xFFA3261D), Color.White, Color(0xFFFBE3E0), Color(0xFF256A44), Color(0xFFE2F3E8), false)
private val dark = Tones(Color(0xFF17121A), Color(0xFF211A25), Color(0xFFF2EBF4), Color(0xFFB4A7B9), Color(0xFF392F3E), Color(0xFFE4B6E7), Color(0xFF3B2540), Color(0xFF37143B), Color(0xFFE3BD74), Color(0xFF5D3A63), Color(0xFFFF9A8F), Color(0xFF4A0E08), Color(0xFF43201D), Color(0xFF9FE0B9), Color(0xFF1D3A29), true)
private val LocalTones = staticCompositionLocalOf { light }
val tones: Tones @Composable @ReadOnlyComposable get() = LocalTones.current

val Plex = FontFamily(Font(R.font.plex, FontWeight.Normal), Font(R.font.plex_b, FontWeight.Bold))
val Amiri = FontFamily(Font(R.font.amiri, FontWeight.Normal), Font(R.font.amiri_b, FontWeight.Bold))

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

@Composable fun MatnTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val t = if (when (choice) { ThemeChoice.SYSTEM -> isSystemInDarkTheme(); ThemeChoice.LIGHT -> false; ThemeChoice.DARK -> true }) dark else light
    val base = if (t.dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(primary = t.primary, onPrimary = t.onPrimary, primaryContainer = t.soft, onPrimaryContainer = t.ink, secondary = t.gold, background = t.back, onBackground = t.ink, surface = t.surface, onSurface = t.ink, surfaceVariant = t.soft, onSurfaceVariant = t.mute,
        surfaceContainer = t.surface, surfaceContainerLow = t.surface, surfaceContainerHigh = t.surface, surfaceContainerHighest = t.soft, outline = t.line, outlineVariant = t.line, error = t.error, onError = t.onError, inverseSurface = t.ink, inverseOnSurface = t.back)
    val d = TextStyle(fontFamily = Plex); val y = Typography().run { copy(
        displayLarge.merge(d), displayMedium.merge(d), displaySmall.merge(d), headlineLarge.merge(d), headlineMedium.merge(d), headlineSmall.merge(d), titleLarge.merge(d), titleMedium.merge(d), titleSmall.merge(d), bodyLarge.merge(d), bodyMedium.merge(d), bodySmall.merge(d), labelLarge.merge(d), labelMedium.merge(d), labelSmall.merge(d)) }
    MaterialTheme(colorScheme = colors, typography = y) { CompositionLocalProvider(LocalTones provides t, content = content) }
}

/** أحجام النص في الواجهة. لا شيء أصغر من 12. */
object Type {
    val screen = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 38.sp)
    val title = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 27.sp)
    val item = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 23.sp)
    val body = TextStyle(fontFamily = Plex, fontSize = 15.sp, lineHeight = 24.sp)
    val small = TextStyle(fontFamily = Plex, fontSize = 13.sp, lineHeight = 20.sp)
    val tiny = TextStyle(fontFamily = Plex, fontSize = 12.sp, lineHeight = 18.sp)
    val button = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 22.sp)
}
