package io.github.gaebobman.slidegyro.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val DarkScheme = darkColorScheme(
    primary            = Clay,
    onPrimary          = Color.White,
    primaryContainer   = Color(0xFF4A2F25),
    onPrimaryContainer = Color(0xFFF7D9CC),
    secondary          = Sky,
    onSecondary        = BackgroundDark,
    secondaryContainer = SurfaceVariantDark,
    onSecondaryContainer = TextPrimary,
    tertiary           = Olive,
    onTertiary         = Color.White,
    background         = BackgroundDark,
    onBackground       = TextPrimary,
    surface            = SurfaceDark,
    onSurface          = TextPrimary,
    surfaceVariant     = SurfaceVariantDark,
    onSurfaceVariant   = TextSecondary,
    outline            = DividerDark,
    error              = ErrorRed,
    onError            = TextPrimary
)

private val LightScheme = lightColorScheme(
    primary            = Clay,
    onPrimary          = Color.White,
    primaryContainer   = Color(0xFFF6E3DA),
    onPrimaryContainer = Color(0xFF6B2E1A),
    secondary          = Sky,
    onSecondary        = Color.White,
    secondaryContainer = SurfaceVariantLight,
    onSecondaryContainer = TextPrimaryLight,
    tertiary           = Olive,
    onTertiary         = Color.White,
    background         = BackgroundLight,
    onBackground       = TextPrimaryLight,
    surface            = SurfaceLight,
    onSurface          = TextPrimaryLight,
    surfaceVariant     = SurfaceVariantLight,
    onSurfaceVariant   = TextSecondaryLight,
    outline            = DividerColorLight,
    error              = ErrorRed,
    onError            = SurfaceLight
)

@Composable
fun BTRemoteTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "light" -> false
        "dark"  -> true
        else    -> systemDark
    }
    val colorScheme = if (useDark) DarkScheme else LightScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars     = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography  = AppTypography,
        content     = content
    )
}
