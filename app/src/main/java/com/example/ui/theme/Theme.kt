package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val code: String, val label: String) {
    SYSTEM("SYSTEM", "Sistem"),
    LIGHT("LIGHT", "Terang"),
    DARK("DARK", "Gelap");

    companion object {
        fun fromCode(raw: String?): AppThemeMode =
            entries.firstOrNull { it.code == raw } ?: SYSTEM
    }
}

enum class AppThemePalette(
    val code: String,
    val label: String,
    val previewPrimary: Color,
    val previewSecondary: Color,
) {
    EMERALD("EMERALD", "Zamrud", Color(0xFF0A6A4E), Color(0xFFD97706)),
    OCEAN("OCEAN", "Samudra", Color(0xFF0369A1), Color(0xFF0EA5E9)),
    TERRACOTTA("TERRACOTTA", "Kopi", Color(0xFF9A3412), Color(0xFFD97706)),
    INDIGO("INDIGO", "Nila", Color(0xFF4338CA), Color(0xFF0D9488)),
    BERRY("BERRY", "Mawar", Color(0xFFBE185D), Color(0xFFF59E0B));

    companion object {
        fun fromCode(raw: String?): AppThemePalette =
            entries.firstOrNull { it.code == raw } ?: EMERALD
    }
}

private val EmeraldDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = Color(0xFF003827),
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = JadeSecondaryDark,
    onSecondary = Color(0xFF003827),
    secondaryContainer = JadeContainerDark,
    onSecondaryContainer = OnJadeContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = Color(0xFF3E2200),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = OnAmberContainerDark,
    background = ObsidianBackground,
    onBackground = CreamOnSurface,
    surface = ObsidianSurface,
    onSurface = CreamOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = CreamOnSurfaceVariant,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF28332E),
    error = ErrorCrimsonDark,
    errorContainer = ErrorContainerDark,
)

private val EmeraldLightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = OnEmeraldContainerLight,
    secondary = JadeSecondary,
    onSecondary = Color.White,
    secondaryContainer = JadeContainerLight,
    onSecondaryContainer = OnJadeContainerLight,
    tertiary = AmberTertiary,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = OnAmberContainerLight,
    background = AlabasterBackground,
    onBackground = InkOnSurface,
    surface = AlabasterSurface,
    onSurface = InkOnSurface,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = InkOnSurfaceVariant,
    outline = HairlineOutline,
    outlineVariant = Color(0xFFE7E4DC),
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight,
)

private val OceanLightColorScheme = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBAE6FD),
    onSecondaryContainer = Color(0xFF075985),
    tertiary = Color(0xFFEA580C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEDD5),
    onTertiaryContainer = Color(0xFF9A3412),
    background = Color(0xFFF3F8FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2ECF4),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight,
)

private val OceanDarkColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF075985),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFFFB923C),
    onTertiary = Color(0xFF431407),
    tertiaryContainer = Color(0xFF7C2D12),
    onTertiaryContainer = Color(0xFFFFEDD5),
    background = Color(0xFF0B131E),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111C2C),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = ErrorCrimsonDark,
    errorContainer = ErrorContainerDark,
)

private val TerracottaLightColorScheme = lightColorScheme(
    primary = Color(0xFF9A3412),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF7C2D12),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF115E59),
    background = Color(0xFFFAF6F0),
    onBackground = Color(0xFF231915),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF231915),
    surfaceVariant = Color(0xFFF0E6DC),
    onSurfaceVariant = Color(0xFF6B584C),
    outline = Color(0xFFE0D2C5),
    outlineVariant = Color(0xFFECE2D8),
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight,
)

private val TerracottaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFDBA74),
    onPrimary = Color(0xFF431407),
    primaryContainer = Color(0xFF7C2D12),
    onPrimaryContainer = Color(0xFFFFEDD5),
    secondary = Color(0xFFFCD34D),
    onSecondary = Color(0xFF451A03),
    secondaryContainer = Color(0xFF78350F),
    onSecondaryContainer = Color(0xFFFEF3C7),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF17110E),
    onBackground = Color(0xFFF5EFEA),
    surface = Color(0xFF221915),
    onSurface = Color(0xFFF5EFEA),
    surfaceVariant = Color(0xFF332620),
    onSurfaceVariant = Color(0xFFC2B2A6),
    outline = Color(0xFF4A3A32),
    outlineVariant = Color(0xFF322722),
    error = ErrorCrimsonDark,
    errorContainer = ErrorContainerDark,
)

private val IndigoLightColorScheme = lightColorScheme(
    primary = Color(0xFF4338CA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF312E81),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF181926),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181926),
    surfaceVariant = Color(0xFFE7E9F4),
    onSurfaceVariant = Color(0xFF52566D),
    outline = Color(0xFFD1D5E6),
    outlineVariant = Color(0xFFE2E5F0),
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight,
)

private val IndigoDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF312E81),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF115E59),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF10121F),
    onBackground = Color(0xFFEEF0FA),
    surface = Color(0xFF181B2E),
    onSurface = Color(0xFFEEF0FA),
    surfaceVariant = Color(0xFF252942),
    onSurfaceVariant = Color(0xFFA9B0CC),
    outline = Color(0xFF393F63),
    outlineVariant = Color(0xFF262A44),
    error = ErrorCrimsonDark,
    errorContainer = ErrorContainerDark,
)

private val BerryLightColorScheme = lightColorScheme(
    primary = Color(0xFFBE185D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFCE7F3),
    onPrimaryContainer = Color(0xFF831843),
    secondary = Color(0xFF9D174D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBCFE8),
    onSecondaryContainer = Color(0xFF500724),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFFDF6F9),
    onBackground = Color(0xFF24161D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF24161D),
    surfaceVariant = Color(0xFFF5E6EE),
    onSurfaceVariant = Color(0xFF6B525E),
    outline = Color(0xFFE5CED9),
    outlineVariant = Color(0xFFF0DFEA),
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight,
)

private val BerryDarkColorScheme = darkColorScheme(
    primary = Color(0xFFF472B6),
    onPrimary = Color(0xFF500724),
    primaryContainer = Color(0xFF831843),
    onPrimaryContainer = Color(0xFFFCE7F3),
    secondary = Color(0xFFF9A8D4),
    onSecondary = Color(0xFF500724),
    secondaryContainer = Color(0xFF9D174D),
    onSecondaryContainer = Color(0xFFFCE7F3),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF180F14),
    onBackground = Color(0xFFF9EDF2),
    surface = Color(0xFF24161D),
    onSurface = Color(0xFFF9EDF2),
    surfaceVariant = Color(0xFF38222D),
    onSurfaceVariant = Color(0xFFCBB1BE),
    outline = Color(0xFF523443),
    outlineVariant = Color(0xFF36212C),
    error = ErrorCrimsonDark,
    errorContainer = ErrorContainerDark,
)

private fun resolveColorScheme(palette: AppThemePalette, isDark: Boolean): ColorScheme =
    when (palette) {
        AppThemePalette.EMERALD -> if (isDark) EmeraldDarkColorScheme else EmeraldLightColorScheme
        AppThemePalette.OCEAN -> if (isDark) OceanDarkColorScheme else OceanLightColorScheme
        AppThemePalette.TERRACOTTA -> if (isDark) TerracottaDarkColorScheme else TerracottaLightColorScheme
        AppThemePalette.INDIGO -> if (isDark) IndigoDarkColorScheme else IndigoLightColorScheme
        AppThemePalette.BERRY -> if (isDark) BerryDarkColorScheme else BerryLightColorScheme
    }

val KasirShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KasirKuTheme(
    palette: AppThemePalette = AppThemePalette.EMERALD,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> darkTheme
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val colorScheme = resolveColorScheme(palette, useDark)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KasirTypography,
        shapes = KasirShapes,
        content = content,
    )
}
