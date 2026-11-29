package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeMode
import com.example.data.model.DocumentFormat
import com.example.data.model.ReaderPaperMode

private val LightFolioColorScheme = lightColorScheme(
    primary = ElectricCobalt,
    onPrimary = Color.White,
    primaryContainer = ElectricCobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = VividViolet,
    onSecondary = Color.White,
    secondaryContainer = VividVioletContainer,
    onSecondaryContainer = OnVioletContainer,
    tertiary = FreshTeal,
    onTertiary = Color.White,
    tertiaryContainer = FreshTealContainer,
    onTertiaryContainer = OnTealContainer,
    background = SlateBackground,
    onBackground = SlateInk,
    surface = PureSurface,
    onSurface = SlateInk,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = PureSurface,
    surfaceContainerLow = SlateBackground,
    surfaceContainer = SlateSurfaceVariant,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = SlateBorder,
    outline = SlateMuted.copy(alpha = 0.4f),
    outlineVariant = SlateBorder,
    error = ModernError,
    onError = Color.White,
    errorContainer = ModernErrorContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkFolioColorScheme = darkColorScheme(
    primary = LuminousCobalt,
    onPrimary = Color(0xFF0A1D3D),
    primaryContainer = LuminousCobaltContainer,
    onPrimaryContainer = OnLuminousCobaltContainer,
    secondary = LuminousViolet,
    onSecondary = Color(0xFF24124A),
    secondaryContainer = LuminousVioletContainer,
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = LuminousTeal,
    onTertiary = Color(0xFF052E2B),
    tertiaryContainer = LuminousTealContainer,
    onTertiaryContainer = Color(0xFFCCFBF1),
    background = MidnightBackground,
    onBackground = MidnightInk,
    surface = MidnightSurface,
    onSurface = MidnightInk,
    surfaceVariant = MidnightSurfaceVariant,
    onSurfaceVariant = MidnightMuted,
    surfaceContainerLowest = MidnightBackground,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceVariant,
    surfaceContainerHigh = MidnightSurfaceHigh,
    surfaceContainerHighest = MidnightBorder,
    outline = MidnightMuted.copy(alpha = 0.45f),
    outlineVariant = MidnightBorder,
    error = MidnightError,
    onError = Color(0xFF450A0A),
    errorContainer = FormatPdfDarkContainer,
    onErrorContainer = Color(0xFFFEE2E2)
)

val FolioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class ReaderSurfaceColors(
    val canvas: Color,
    val pageSurface: Color,
    val ink: Color,
    val secondaryInk: Color,
    val rule: Color,
    val isDarkCanvas: Boolean
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun formatAccentColor(format: DocumentFormat): Color {
    val dark = LocalIsDarkTheme.current
    return when (format) {
        DocumentFormat.PDF -> if (dark) FormatPdfDarkColor else FormatPdfColor
        DocumentFormat.DOCX -> if (dark) FormatDocxDarkColor else FormatDocxColor
        DocumentFormat.PPTX -> if (dark) FormatPptxDarkColor else FormatPptxColor
        DocumentFormat.XLSX -> if (dark) FormatXlsxDarkColor else FormatXlsxColor
        DocumentFormat.CSV -> if (dark) FormatCsvDarkColor else FormatCsvColor
        DocumentFormat.HTML -> if (dark) FormatHtmlDarkColor else FormatHtmlColor
        DocumentFormat.MARKDOWN -> if (dark) FormatMdDarkColor else FormatMdColor
        DocumentFormat.TEXT -> if (dark) FormatTextDarkColor else FormatTextColor
    }
}

@Composable
fun formatContainerColor(format: DocumentFormat): Color {
    val dark = LocalIsDarkTheme.current
    return when (format) {
        DocumentFormat.PDF -> if (dark) FormatPdfDarkContainer else FormatPdfContainer
        DocumentFormat.DOCX -> if (dark) FormatDocxDarkContainer else FormatDocxContainer
        DocumentFormat.PPTX -> if (dark) FormatPptxDarkContainer else FormatPptxContainer
        DocumentFormat.XLSX -> if (dark) FormatXlsxDarkContainer else FormatXlsxContainer
        DocumentFormat.CSV -> if (dark) FormatCsvDarkContainer else FormatCsvContainer
        DocumentFormat.HTML -> if (dark) FormatHtmlDarkContainer else FormatHtmlContainer
        DocumentFormat.MARKDOWN -> if (dark) FormatMdDarkContainer else FormatMdContainer
        DocumentFormat.TEXT -> if (dark) FormatTextDarkContainer else FormatTextContainer
    }
}

fun readerColorsFor(mode: ReaderPaperMode): ReaderSurfaceColors = when (mode) {
    ReaderPaperMode.PAPER -> ReaderSurfaceColors(
        canvas = SlateBackground,
        pageSurface = PureSurface,
        ink = SlateInk,
        secondaryInk = SlateMuted,
        rule = SlateBorder,
        isDarkCanvas = false
    )
    ReaderPaperMode.SEPIA -> ReaderSurfaceColors(
        canvas = SepiaCanvas,
        pageSurface = SepiaSurface,
        ink = SepiaInk,
        secondaryInk = SepiaSecondaryInk,
        rule = SepiaRule,
        isDarkCanvas = false
    )
    ReaderPaperMode.NIGHT -> ReaderSurfaceColors(
        canvas = MidnightBackground,
        pageSurface = MidnightSurface,
        ink = MidnightInk,
        secondaryInk = MidnightMuted,
        rule = MidnightBorder,
        isDarkCanvas = true
    )
}

@Composable
fun FolioTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkFolioColorScheme else LightFolioColorScheme

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FolioTypography,
            shapes = FolioShapes,
            content = content
        )
    }
}
