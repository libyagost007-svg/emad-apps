package com.statusmonitor.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = Brand,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    secondary = BrandDark,
    background = LightBackground,
    surface = LightSurface,
)

private val DarkColors = darkColorScheme(
    primary = Brand,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    secondary = BrandDark,
    background = DarkBackground,
    surface = DarkSurface,
)

@Composable
fun StatusMonitorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = Typography(),
        content = content,
    )
}

/** Status colors that adapt to the current theme. */
object StatusColors {
    @Composable fun online() = if (isSystemInDarkTheme()) OnlineGreenDark else OnlineGreen
    @Composable fun offline() = if (isSystemInDarkTheme()) OfflineRedDark else OfflineRed
    @Composable fun unknown() = UnknownGray
}
