package cn.paperfly.workbench.ui

import android.os.Build
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Material 3 Expressive spring physics tokens for spatial movement and visual effects. */
internal object ExpressiveMotion {
    fun <T> fastSpatial(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)
    fun <T> defaultSpatial(): SpringSpec<T> = spring(dampingRatio = 0.65f, stiffness = 380f)
    fun <T> slowSpatial(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 200f)
    fun <T> fastEffects(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 3800f)
    fun <T> defaultEffects(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 1600f)
}

/** Material 3 Expressive color tokens mapped from dynamic or fallback tonal palettes. */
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
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val onErrorContainer: Color,
    val outlineVariant: Color,
    val scrim: Color,
)

internal val ExpressiveLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF4555D2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E4FF),
    onPrimaryContainer = Color(0xFF0A1B8D),
    secondary = Color(0xFF565D7E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDBE1FF),
    onSecondaryContainer = Color(0xFF131B37),
    tertiary = Color(0xFF006C53),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF8EF7D4),
    onTertiaryContainer = Color(0xFF002117),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF191B23),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF191B23),
    surfaceVariant = Color(0xFFE1E0EC),
    onSurfaceVariant = Color(0xFF454654),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F2FC),
    surfaceContainer = Color(0xFFEDECF7),
    surfaceContainerHigh = Color(0xFFE7E6F2),
    surfaceContainerHighest = Color(0xFFE1E0EC),
    outline = Color(0xFF757685),
    outlineVariant = Color(0xFFC5C5D6),
    scrim = Color(0xFF000000),
)

internal val ExpressiveDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFBCC4FF),
    onPrimary = Color(0xFF12239E),
    primaryContainer = Color(0xFF2B3BB8),
    onPrimaryContainer = Color(0xFFE0E4FF),
    secondary = Color(0xFFBFC5EB),
    onSecondary = Color(0xFF282F4D),
    secondaryContainer = Color(0xFF3E4565),
    onSecondaryContainer = Color(0xFFDBE1FF),
    tertiary = Color(0xFF6DDAB8),
    onTertiary = Color(0xFF003829),
    tertiaryContainer = Color(0xFF00513E),
    onTertiaryContainer = Color(0xFF8EF7D4),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF11131B),
    onBackground = Color(0xFFE4E4EE),
    surface = Color(0xFF11131B),
    onSurface = Color(0xFFE4E4EE),
    surfaceVariant = Color(0xFF454654),
    onSurfaceVariant = Color(0xFFC5C5D6),
    surfaceContainerLowest = Color(0xFF0C0E15),
    surfaceContainerLow = Color(0xFF191B23),
    surfaceContainer = Color(0xFF1D1F28),
    surfaceContainerHigh = Color(0xFF282A33),
    surfaceContainerHighest = Color(0xFF33353E),
    outline = Color(0xFF8F90A0),
    outlineVariant = Color(0xFF454654),
    scrim = Color(0xFF000000),
)

internal fun flatColorsFrom(scheme: ColorScheme, dark: Boolean): FlatColors = FlatColors(
    dark = dark,
    canvas = scheme.surface,
    surface = if (dark) scheme.surfaceContainerLow else scheme.surfaceContainerLowest,
    surfaceSubtle = scheme.surfaceContainer,
    surfaceMuted = scheme.surfaceContainerHigh,
    border = scheme.outlineVariant,
    borderStrong = scheme.outline,
    ink = scheme.onSurface,
    inkMuted = scheme.onSurfaceVariant,
    accent = scheme.primary,
    accentPressed = scheme.onPrimaryContainer,
    accentSoft = scheme.primaryContainer,
    accentBorder = scheme.primary.copy(alpha = 0.35f),
    onAccent = scheme.onPrimary,
    danger = scheme.error,
    dangerSoft = scheme.errorContainer,
    dangerBorder = scheme.error.copy(alpha = 0.35f),
    success = scheme.tertiary,
    successSoft = scheme.tertiaryContainer,
    surfaceContainerLowest = scheme.surfaceContainerLowest,
    surfaceContainerLow = scheme.surfaceContainerLow,
    surfaceContainer = scheme.surfaceContainer,
    surfaceContainerHigh = scheme.surfaceContainerHigh,
    surfaceContainerHighest = scheme.surfaceContainerHighest,
    primaryContainer = scheme.primaryContainer,
    onPrimaryContainer = scheme.onPrimaryContainer,
    secondary = scheme.secondary,
    onSecondary = scheme.onSecondary,
    secondaryContainer = scheme.secondaryContainer,
    onSecondaryContainer = scheme.onSecondaryContainer,
    tertiary = scheme.tertiary,
    onTertiary = scheme.onTertiary,
    tertiaryContainer = scheme.tertiaryContainer,
    onTertiaryContainer = scheme.onTertiaryContainer,
    onErrorContainer = scheme.onErrorContainer,
    outlineVariant = scheme.outlineVariant,
    scrim = scheme.scrim,
)

internal val LightFlatColors: FlatColors = flatColorsFrom(ExpressiveLightColorScheme, dark = false)
internal val DarkFlatColors: FlatColors = flatColorsFrom(ExpressiveDarkColorScheme, dark = true)

internal val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

internal val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

internal val LocalFlatColors = staticCompositionLocalOf { LightFlatColors }

internal object FlatTheme {
    val colors: FlatColors
        @Composable get() = LocalFlatColors.current
}

@Composable
internal fun FlatWorkbenchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val m3 = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !inPreview -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ExpressiveDarkColorScheme
        else -> ExpressiveLightColorScheme
    }
    val palette = flatColorsFrom(m3, dark = darkTheme)
    CompositionLocalProvider(LocalFlatColors provides palette) {
        MaterialTheme(
            colorScheme = m3,
            typography = ExpressiveTypography,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}
