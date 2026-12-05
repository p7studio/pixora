package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class AppThemeMode(val label: String) {
    SYSTEM("Auto"),
    LIGHT("Light"),
    DARK("Dark"),
    BRUTALIST("Brutalist UI");

    companion object {
        fun fromRaw(raw: String?): AppThemeMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
        }
    }
}

@Immutable
data class FolioExtendedColors(
    val isLight: Boolean,
    val isBrutalist: Boolean = false,
    val background: Color,
    val groupedBackground: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val glassBorder: Color,
    val innerHighlight: Color,
    val inputFill: Color,
    val secondaryFill: Color,
    val separator: Color,
    val primaryInk: Color,
    val secondaryInk: Color,
    val tertiaryInk: Color,
    val accent: Color,
    val gradientBlue: Color,
    val deepBlue: Color,
    val ambientGlow: Color,
    val lavenderGlow: Color,
    val accentWash: Color,
    val positive: Color,
    val positiveContainer: Color,
    val negative: Color,
    val negativeContainer: Color,
    val warning: Color,
    val progressTrack: Color,
    val tabBarSurface: Color,
    val navBarSurface: Color,
)

internal val LightExtendedColors = FolioExtendedColors(
    isLight = true,
    isBrutalist = false,
    background = GlassLightBgPrimary,
    groupedBackground = GlassLightBgSecondary,
    cardSurface = GlassLightSurface,
    elevatedSurface = GlassLightSurfaceElevated,
    glassBorder = GlassLightBorder,
    innerHighlight = GlassLightInnerHighlight,
    inputFill = GlassLightFill,
    secondaryFill = GlassLightSecondaryFill,
    separator = GlassLightSeparator,
    primaryInk = GlassLightInkPrimary,
    secondaryInk = GlassLightInkSecondary,
    tertiaryInk = GlassLightInkTertiary,
    accent = GlassLightAccentBlue,
    gradientBlue = GlassLightGradientBlue,
    deepBlue = GlassLightDeepBlue,
    ambientGlow = GlassLightAmbientGlow,
    lavenderGlow = GlassLightLavenderGlow,
    accentWash = Color(0x1F3985FF),
    positive = GlassLightGreen,
    positiveContainer = GlassLightGreenWash,
    negative = GlassLightRed,
    negativeContainer = GlassLightRedWash,
    warning = GlassLightOrange,
    progressTrack = Color(0x24172033),
    tabBarSurface = Color(0x88FFFFFF),
    navBarSurface = Color(0x78FFFFFF),
)

internal val DarkExtendedColors = FolioExtendedColors(
    isLight = false,
    isBrutalist = false,
    background = GlassDarkBgPrimary,
    groupedBackground = GlassDarkBgSecondary,
    cardSurface = GlassDarkSurface,
    elevatedSurface = GlassDarkSurfaceElevated,
    glassBorder = GlassDarkBorder,
    innerHighlight = GlassDarkInnerHighlight,
    inputFill = GlassDarkFill,
    secondaryFill = GlassDarkSecondaryFill,
    separator = GlassDarkSeparator,
    primaryInk = GlassDarkInkPrimary,
    secondaryInk = GlassDarkInkSecondary,
    tertiaryInk = GlassDarkInkTertiary,
    accent = GlassDarkAccentGreen,
    gradientBlue = GlassDarkFrostedGlow,
    deepBlue = GlassDarkDeepGreen,
    ambientGlow = GlassDarkAmbientGlow,
    lavenderGlow = GlassDarkFrostMist,
    accentWash = Color(0x2630D158),
    positive = GlassDarkGreen,
    positiveContainer = GlassDarkGreenWash,
    negative = GlassDarkRed,
    negativeContainer = GlassDarkRedWash,
    warning = GlassDarkOrange,
    progressTrack = Color(0x2AF4F6FA),
    tabBarSurface = Color(0xCC13151A),
    navBarSurface = Color(0xB8101217),
)

internal val BrutalistExtendedColors = FolioExtendedColors(
    isLight = true,
    isBrutalist = true,
    background = BrutalistOffWhite,
    groupedBackground = BrutalistWarmBeige,
    cardSurface = BrutalistCardSurface,
    elevatedSurface = BrutalistElevatedSurface,
    glassBorder = BrutalistBlack,
    innerHighlight = BrutalistBlack,
    inputFill = BrutalistCardSurface,
    secondaryFill = BrutalistWarmBeige,
    separator = BrutalistBlack,
    primaryInk = BrutalistBlack,
    secondaryInk = BrutalistInkSecondary,
    tertiaryInk = BrutalistInkTertiary,
    accent = BrutalistCobaltBlue,
    gradientBlue = BrutalistElectricYellow,
    deepBlue = BrutalistRed,
    ambientGlow = Color.Transparent,
    lavenderGlow = BrutalistElectricYellow,
    accentWash = BrutalistElectricYellow,
    positive = BrutalistGreen,
    positiveContainer = BrutalistGreenWash,
    negative = BrutalistRed,
    negativeContainer = BrutalistRedWash,
    warning = BrutalistOrange,
    progressTrack = BrutalistTrackBeige,
    tabBarSurface = BrutalistCardSurface,
    navBarSurface = BrutalistElectricYellow,
)

val LocalFolioColors = staticCompositionLocalOf { LightExtendedColors }

private val FolioLightColorScheme = lightColorScheme(
    primary = GlassLightAccentBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0x263985FF),
    onPrimaryContainer = GlassLightDeepBlue,
    secondary = GlassLightInkSecondary,
    onSecondary = Color.White,
    secondaryContainer = GlassLightBgSecondary,
    onSecondaryContainer = GlassLightInkPrimary,
    tertiary = GlassLightGreen,
    onTertiary = Color.White,
    tertiaryContainer = GlassLightGreenWash,
    onTertiaryContainer = GlassLightGreen,
    background = GlassLightBgPrimary,
    onBackground = GlassLightInkPrimary,
    surface = GlassLightSurfaceElevated,
    onSurface = GlassLightInkPrimary,
    surfaceVariant = GlassLightBgSecondary,
    onSurfaceVariant = GlassLightInkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = GlassLightBgPrimary,
    surfaceContainer = GlassLightBgSecondary,
    surfaceContainerHigh = Color(0xFFE1E9F5),
    surfaceContainerHighest = Color(0xFFD7E2F1),
    outline = GlassLightBorder,
    outlineVariant = GlassLightSeparator,
    error = GlassLightRed,
    onError = Color.White,
    errorContainer = GlassLightRedWash,
    onErrorContainer = GlassLightRed,
)

private val FolioDarkColorScheme = darkColorScheme(
    primary = GlassDarkAccentGreen,
    onPrimary = Color(0xFF041C0A),
    primaryContainer = Color(0x2930D158),
    onPrimaryContainer = GlassDarkAccentGreen,
    secondary = GlassDarkInkSecondary,
    onSecondary = Color.Black,
    secondaryContainer = GlassDarkBgSecondary,
    onSecondaryContainer = GlassDarkInkPrimary,
    tertiary = GlassDarkFrostedGlow,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0x22F4F6FA),
    onTertiaryContainer = GlassDarkInkPrimary,
    background = GlassDarkBgPrimary,
    onBackground = GlassDarkInkPrimary,
    surface = GlassDarkBgSecondary,
    onSurface = GlassDarkInkPrimary,
    surfaceVariant = Color(0xFF1C1F26),
    onSurfaceVariant = GlassDarkInkSecondary,
    surfaceContainerLowest = GlassDarkBgPrimary,
    surfaceContainerLow = Color(0xFF0F1115),
    surfaceContainer = GlassDarkBgSecondary,
    surfaceContainerHigh = Color(0xFF1A1D24),
    surfaceContainerHighest = Color(0xFF232730),
    outline = GlassDarkBorder,
    outlineVariant = GlassDarkSeparator,
    error = GlassDarkRed,
    onError = Color.White,
    errorContainer = GlassDarkRedWash,
    onErrorContainer = GlassDarkRed,
)

private val FolioBrutalistColorScheme = lightColorScheme(
    primary = BrutalistCobaltBlue,
    onPrimary = Color.White,
    primaryContainer = BrutalistElectricYellow,
    onPrimaryContainer = BrutalistBlack,
    secondary = BrutalistBlack,
    onSecondary = Color.White,
    secondaryContainer = BrutalistWarmBeige,
    onSecondaryContainer = BrutalistBlack,
    tertiary = BrutalistRed,
    onTertiary = Color.White,
    tertiaryContainer = BrutalistRedWash,
    onTertiaryContainer = BrutalistBlack,
    background = BrutalistOffWhite,
    onBackground = BrutalistBlack,
    surface = BrutalistCardSurface,
    onSurface = BrutalistBlack,
    surfaceVariant = BrutalistWarmBeige,
    onSurfaceVariant = BrutalistInkSecondary,
    surfaceContainerLowest = BrutalistCardSurface,
    surfaceContainerLow = BrutalistOffWhite,
    surfaceContainer = BrutalistWarmBeige,
    surfaceContainerHigh = BrutalistElevatedSurface,
    surfaceContainerHighest = BrutalistTrackBeige,
    outline = BrutalistBlack,
    outlineVariant = BrutalistBlack,
    error = BrutalistRed,
    onError = Color.White,
    errorContainer = BrutalistRedWash,
    onErrorContainer = BrutalistBlack,
)

val FolioShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val FolioBrutalistShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

@Composable
fun FolioTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useLightBars: Boolean
    val colorScheme: androidx.compose.material3.ColorScheme
    val extendedColors: FolioExtendedColors
    val typography: androidx.compose.material3.Typography
    val shapes: Shapes

    when (themeMode) {
        AppThemeMode.BRUTALIST -> {
            useLightBars = true
            colorScheme = FolioBrutalistColorScheme
            extendedColors = BrutalistExtendedColors
            typography = FolioBrutalistTypography
            shapes = FolioBrutalistShapes
        }
        AppThemeMode.LIGHT -> {
            useLightBars = true
            colorScheme = FolioLightColorScheme
            extendedColors = LightExtendedColors
            typography = FolioTypography
            shapes = FolioShapes
        }
        AppThemeMode.DARK -> {
            useLightBars = false
            colorScheme = FolioDarkColorScheme
            extendedColors = DarkExtendedColors
            typography = FolioTypography
            shapes = FolioShapes
        }
        AppThemeMode.SYSTEM -> {
            val useLight = !systemDark
            useLightBars = useLight
            colorScheme = if (useLight) FolioLightColorScheme else FolioDarkColorScheme
            extendedColors = if (useLight) LightExtendedColors else DarkExtendedColors
            typography = FolioTypography
            shapes = FolioShapes
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = useLightBars
                controller.isAppearanceLightNavigationBars = useLightBars
            }
        }
    }

    CompositionLocalProvider(LocalFolioColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}
