package cn.paperfly.workbench.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Modern Flat Porcelain & Cobalt color tokens for PaperFly Stage Compose UI. */
@Immutable
internal data class FlatColors(
    val dark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceMuted: Color,
    val border: Color,
    val borderStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentPressed: Color,
    val accentSoft: Color,
    val accentBorder: Color,
    val onAccent: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    val success: Color,
    val successSoft: Color,
)

internal val LightFlatColors = FlatColors(
    dark = false,
    canvas = Color(0xFFF5F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF1F5F9),
    surfaceMuted = Color(0xFFEEF2F6),
    border = Color(0xFFE2E8F0),
    borderStrong = Color(0xFFCBD5E1),
    ink = Color(0xFF0F172A),
    inkMuted = Color(0xFF64748B),
    accent = Color(0xFF2563EB),
    accentPressed = Color(0xFF1D4ED8),
    accentSoft = Color(0xFFEFF6FF),
    accentBorder = Color(0xFFBFDBFE),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0xFFFEF2F2),
    dangerBorder = Color(0xFFFECACA),
    success = Color(0xFF16A34A),
    successSoft = Color(0xFFF0FDF4),
)

internal val DarkFlatColors = FlatColors(
    dark = true,
    canvas = Color(0xFF0F172A),
    surface = Color(0xFF1E293B),
    surfaceSubtle = Color(0xFF263348),
    surfaceMuted = Color(0xFF334155),
    border = Color(0xFF334155),
    borderStrong = Color(0xFF475569),
    ink = Color(0xFFF8FAFC),
    inkMuted = Color(0xFF94A3B8),
    accent = Color(0xFF3B82F6),
    accentPressed = Color(0xFF2563EB),
    accentSoft = Color(0x293B82F6),
    accentBorder = Color(0x663B82F6),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0x26EF4444),
    dangerBorder = Color(0x55F87171),
    success = Color(0xFF4ADE80),
    successSoft = Color(0x2422C55E),
)

internal val LocalFlatColors = staticCompositionLocalOf { LightFlatColors }

internal object FlatTheme {
    val colors: FlatColors
        @Composable get() = LocalFlatColors.current
}

@Composable
internal fun FlatWorkbenchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkFlatColors else LightFlatColors
    val m3 = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
            error = palette.danger,
            onError = palette.onAccent,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
            error = palette.danger,
            onError = palette.onAccent,
        )
    }
    CompositionLocalProvider(LocalFlatColors provides palette) {
        MaterialTheme(colorScheme = m3, content = content)
    }
}
