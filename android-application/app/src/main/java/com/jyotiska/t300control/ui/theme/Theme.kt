package com.jyotiska.t300control.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.jyotiska.t300control.protocol.AppThemeMode

/** Shared semantic accent tokens inspired by the realme Buds T300 obsidian & champagne palette. */
object T300Palette {
    val ConnectedBadgeBg = Color(0xFF2E9E47)
    val ConnectedBadgeFg = Color(0xFFFFFFFF)
    val ConnectedDot = Color(0xFF34C759)
    val BatteryAmber = Color(0xFFE58E49)
    val BatteryPillBgDark = Color(0xFF332318)
    val BatteryPillFgDark = Color(0xFFF2A66B)
    val BatteryPillBgLight = Color(0xFFF7E4D4)
    val BatteryPillFgLight = Color(0xFF9C4D17)
    val ActivePillOutlineDark = Color(0xFF704E34)
    val ActivePillOutlineLight = Color(0xFFD99868)
}

// Signature Warm Ivory & Terracotta-Amber light palette
val T300LightColorScheme = lightColorScheme(
    primary = Color(0xFFC86D2D), onPrimary = Color.White,
    primaryContainer = Color(0xFFFCE2CE), onPrimaryContainer = Color(0xFF471F04),
    secondary = Color(0xFF755A47), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFE3DA), onSecondaryContainer = Color(0xFF2E1E13),
    tertiary = Color(0xFF2E8555), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDEEE0), onTertiaryContainer = Color(0xFF0A2E1B),
    background = Color(0xFFFBF7F4), onBackground = Color(0xFF1E1814),
    surface = Color(0xFFFBF7F4), onSurface = Color(0xFF1E1814),
    surfaceVariant = Color(0xFFEBE2DA), onSurfaceVariant = Color(0xFF6B5E55),
    outline = Color(0xFF8C7E73), outlineVariant = Color(0xFFD8CCC2),
    error = Color(0xFFBA1A1A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F1EC),
    surfaceContainer = Color(0xFFF1E9E2), surfaceContainerHigh = Color(0xFFEBE1D8),
    surfaceContainerHighest = Color(0xFFE2D7CD)
)

// Signature Warm Obsidian & Peach-Amber dark palette
val T300DarkColorScheme = darkColorScheme(
    primary = Color(0xFFF2B078), onPrimary = Color(0xFF26160B),
    primaryContainer = Color(0xFF332318), onPrimaryContainer = Color(0xFFF2B078),
    secondary = Color(0xFFD8BFA9), onSecondary = Color(0xFF2B1F16),
    secondaryContainer = Color(0xFF2A221C), onSecondaryContainer = Color(0xFFF2E6DC),
    tertiary = Color(0xFFE58E49), onTertiary = Color(0xFF2A1404),
    tertiaryContainer = Color(0xFF3A2618), onTertiaryContainer = Color(0xFFF7C397),
    background = Color(0xFF110E0B), onBackground = Color(0xFFF5EFEA),
    surface = Color(0xFF110E0B), onSurface = Color(0xFFF5EFEA),
    surfaceVariant = Color(0xFF251F1A), onSurfaceVariant = Color(0xFFA89C93),
    outline = Color(0xFF7D7066), outlineVariant = Color(0xFF362D26),
    error = Color(0xFFFF8A7A),
    surfaceContainerLowest = Color(0xFF0C0A08), surfaceContainerLow = Color(0xFF191512),
    surfaceContainer = Color(0xFF211B17), surfaceContainerHigh = Color(0xFF28211C),
    surfaceContainerHighest = Color(0xFF332A24)
)

private val T300Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val Base = Typography()
private val T300Typography = Typography(
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold)
)

@Composable
fun T300ControlTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    useDynamicColors: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> T300DarkColorScheme
        else -> T300LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = T300Typography,
        shapes = T300Shapes,
        content = content
    )
}
