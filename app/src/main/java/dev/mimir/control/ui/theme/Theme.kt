package dev.mimir.control.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.mimir.control.data.model.AccentPalette
import dev.mimir.control.data.model.ThemeMode

@Immutable
data class MimirColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val accentHighlight: Color,
    val accentText: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val bubbleReceived: Color
)

val LocalMimirColors = staticCompositionLocalOf {
    MimirColors(
        isDark = false,
        background = Color(0xFFFAF7F2),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFF2ECE2),
        border = Color(0xFFE5DCD0),
        textPrimary = Color(0xFF1C1917),
        textSecondary = Color(0xFF57534E),
        accentStart = Color(0xFFC2410C),
        accentEnd = Color(0xFFB45309),
        accentHighlight = Color(0xFFEA580C),
        accentText = Color(0xFFC2410C),
        success = Color(0xFF15803D),
        warning = Color(0xFFB45309),
        error = Color(0xFFB91C1C),
        bubbleReceived = Color(0xFFF2ECE2)
    )
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF3358E6)): Color {
    return runCatching {
        val clean = hex.trim().removePrefix("#")
        val value = clean.toLong(16)
        if (clean.length == 6) Color(0xFF000000L or value) else Color(value)
    }.getOrDefault(fallback)
}

private val MimirTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun MimirTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentPalette: AccentPalette = AccentPalette.AMBER,
    content: @Composable () -> Unit
) {
    val start = parseHexColor(accentPalette.startHex, Color(0xFFC2410C))
    val end = parseHexColor(accentPalette.endHex, Color(0xFFB45309))
    val highlight = parseHexColor(accentPalette.highlightHex, Color(0xFFEA580C))

    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val mimirColors = if (isDark) {
        MimirColors(
            isDark = true,
            background = Color(0xFF070B16),
            surface = Color(0xFF0E1528),
            surfaceElevated = Color(0xFF151F3A),
            border = Color(0xFF223055),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFF9AA8C7),
            accentStart = start,
            accentEnd = end,
            accentHighlight = highlight,
            accentText = Color(0xFFFDBA74).takeIf { accentPalette == AccentPalette.AMBER } ?: Color(0xFF8FB0FF),
            success = Color(0xFF4ADE80),
            warning = Color(0xFFFBBF24),
            error = Color(0xFFF87171),
            bubbleReceived = Color(0xFF141D35)
        )
    } else {
        // Warm Alabaster & Copper bright palette
        MimirColors(
            isDark = false,
            background = Color(0xFFFAF7F2),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFF2ECE2),
            border = Color(0xFFE5DCD0),
            textPrimary = Color(0xFF1C1917),
            textSecondary = Color(0xFF57534E),
            accentStart = start,
            accentEnd = end,
            accentHighlight = highlight,
            accentText = start,
            success = Color(0xFF15803D),
            warning = Color(0xFFB45309),
            error = Color(0xFFB91C1C),
            bubbleReceived = Color(0xFFF2ECE2)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            @Suppress("DEPRECATION")
            window.statusBarColor = mimirColors.background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = mimirColors.surface.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = start,
            onPrimary = Color.White,
            secondary = end,
            onSecondary = Color.White,
            background = mimirColors.background,
            onBackground = mimirColors.textPrimary,
            surface = mimirColors.surface,
            onSurface = mimirColors.textPrimary,
            surfaceVariant = mimirColors.surfaceElevated,
            onSurfaceVariant = mimirColors.textSecondary,
            outline = mimirColors.border,
            error = mimirColors.error
        )
    } else {
        lightColorScheme(
            primary = start,
            onPrimary = Color.White,
            secondary = end,
            onSecondary = Color.White,
            background = mimirColors.background,
            onBackground = mimirColors.textPrimary,
            surface = mimirColors.surface,
            onSurface = mimirColors.textPrimary,
            surfaceVariant = mimirColors.surfaceElevated,
            onSurfaceVariant = mimirColors.textSecondary,
            outline = mimirColors.border,
            error = mimirColors.error
        )
    }

    CompositionLocalProvider(LocalMimirColors provides mimirColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MimirTypography,
            content = content
        )
    }
}
