package com.cornerstone.bible.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Core Cornerstone Brand Palette
val ForestBlack = Color(0xFF171F1A)
val Evergreen = Color(0xFF32493C)
val AntiqueGold = Color(0xFFD1BC8A)
val Parchment = Color(0xFFF3EDDF)
val AmoledBlack = Color(0xFF000000)

// Supporting Refined Tones
val ParchmentSurface = Color(0xFFF8F4EA)
val ParchmentElevated = Color(0xFFECE4D2)
val ParchmentInk = Color(0xFF1C231E)
val ParchmentMuted = Color(0xFF5A655D)
val ParchmentOutline = Color(0xFFD5CCB8)

val WarmSepiaBg = Color(0xFFEDE2CC)
val WarmSepiaSurface = Color(0xFFF3E9D6)
val WarmSepiaElevated = Color(0xFFE4D6BC)
val WarmSepiaInk = Color(0xFF2B2218)
val WarmSepiaMuted = Color(0xFF6B5D4D)
val WarmSepiaOutline = Color(0xFFCBBBA0)

val DarkForestSurface = Color(0xFF1E2822)
val DarkForestElevated = Color(0xFF26332B)
val DarkForestInk = Color(0xFFF0EAD9)
val DarkForestMuted = Color(0xFFA8B3AA)
val DarkForestOutline = Color(0xFF36453C)

val AmoledSurface = Color(0xFF0B0E0C)
val AmoledElevated = Color(0xFF151B17)
val AmoledOutline = Color(0xFF2A352E)

val AntiqueGoldDeep = Color(0xFF8C7338)
val AntiqueGoldBright = Color(0xFFE3D0A1)

enum class CornerstoneThemeMode(val storageKey: String) {
    LIGHT_PARCHMENT("light_parchment"),
    WARM_SEPIA("warm_sepia"),
    DARK_FOREST("dark_forest"),
    AMOLED_BLACK("amoled_black");

    val isDark: Boolean
        get() = this == DARK_FOREST || this == AMOLED_BLACK

    companion object {
        fun fromKey(key: String?): CornerstoneThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: LIGHT_PARCHMENT
    }
}

enum class HighlightSwatch(
    val key: String,
    val label: String,
    val lightBg: Color,
    val darkBg: Color,
    val indicatorColor: Color,
) {
    GOLD("gold", "Antique Gold", Color(0x52D1BC8A), Color(0x4AD1BC8A), Color(0xFFC7AD71)),
    SAGE("sage", "Evergreen Sage", Color(0x406F9B82), Color(0x456F9B82), Color(0xFF5D8A70)),
    TERRACOTTA("terracotta", "Warm Clay", Color(0x45D4886A), Color(0x4AD4886A), Color(0xFFC97859)),
    SLATE("slate", "Quiet Slate", Color(0x407B93B2), Color(0x4A7B93B2), Color(0xFF6A84A6)),
    ROSE("rose", "Muted Rose", Color(0x40C48391), Color(0x4AC48391), Color(0xFFB56E7D));

    fun backgroundFor(isDark: Boolean): Color = if (isDark) darkBg else lightBg

    companion object {
        fun fromKey(key: String?): HighlightSwatch =
            entries.firstOrNull { it.key == key } ?: GOLD
    }
}

@Immutable
data class CornerstoneExtendedColors(
    val narrationWordHighlight: Color,
    val narrationVerseHighlight: Color,
    val verseNumberInk: Color,
    val editorialRule: Color,
    val goldAccent: Color,
    val isDark: Boolean,
    val highContrast: Boolean,
)

val LocalCornerstoneColors = staticCompositionLocalOf {
    CornerstoneExtendedColors(
        narrationWordHighlight = Color(0x66D1BC8A),
        narrationVerseHighlight = Color(0x22D1BC8A),
        verseNumberInk = AntiqueGoldDeep,
        editorialRule = ParchmentOutline,
        goldAccent = AntiqueGoldDeep,
        isDark = false,
        highContrast = false,
    )
}

val LocalReducedMotion = staticCompositionLocalOf { false }

private val LightParchmentScheme = lightColorScheme(
    primary = Evergreen,
    onPrimary = Parchment,
    primaryContainer = Color(0xFFD8E4DC),
    onPrimaryContainer = ForestBlack,
    secondary = AntiqueGoldDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEBE1C9),
    onSecondaryContainer = Color(0xFF2B2311),
    tertiary = Color(0xFF4D6457),
    onTertiary = Color.White,
    background = Parchment,
    onBackground = ParchmentInk,
    surface = ParchmentSurface,
    onSurface = ParchmentInk,
    surfaceVariant = ParchmentElevated,
    onSurfaceVariant = ParchmentMuted,
    outline = ParchmentOutline,
    outlineVariant = Color(0xFFE2DAC8),
)

private val WarmSepiaScheme = lightColorScheme(
    primary = Color(0xFF3E4E3C),
    onPrimary = WarmSepiaSurface,
    primaryContainer = Color(0xFFDAD2BE),
    onPrimaryContainer = WarmSepiaInk,
    secondary = Color(0xFF846830),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3D5B7),
    onSecondaryContainer = WarmSepiaInk,
    tertiary = Color(0xFF5F513E),
    onTertiary = Color.White,
    background = WarmSepiaBg,
    onBackground = WarmSepiaInk,
    surface = WarmSepiaSurface,
    onSurface = WarmSepiaInk,
    surfaceVariant = WarmSepiaElevated,
    onSurfaceVariant = WarmSepiaMuted,
    outline = WarmSepiaOutline,
    outlineVariant = Color(0xFFD8CBB2),
)

private val DarkForestScheme = darkColorScheme(
    primary = AntiqueGold,
    onPrimary = ForestBlack,
    primaryContainer = Evergreen,
    onPrimaryContainer = Parchment,
    secondary = Color(0xFF8CA696),
    onSecondary = ForestBlack,
    secondaryContainer = Color(0xFF27392E),
    onSecondaryContainer = DarkForestInk,
    tertiary = AntiqueGoldBright,
    onTertiary = ForestBlack,
    background = ForestBlack,
    onBackground = DarkForestInk,
    surface = DarkForestSurface,
    onSurface = DarkForestInk,
    surfaceVariant = DarkForestElevated,
    onSurfaceVariant = DarkForestMuted,
    outline = DarkForestOutline,
    outlineVariant = Color(0xFF28342C),
)

private val AmoledBlackScheme = darkColorScheme(
    primary = AntiqueGold,
    onPrimary = AmoledBlack,
    primaryContainer = Color(0xFF23342A),
    onPrimaryContainer = Parchment,
    secondary = Color(0xFF9BB4A4),
    onSecondary = AmoledBlack,
    secondaryContainer = Color(0xFF19241D),
    onSecondaryContainer = DarkForestInk,
    tertiary = AntiqueGoldBright,
    onTertiary = AmoledBlack,
    background = AmoledBlack,
    onBackground = Color(0xFFF6F2E8),
    surface = AmoledSurface,
    onSurface = Color(0xFFF6F2E8),
    surfaceVariant = AmoledElevated,
    onSurfaceVariant = Color(0xFFB4BEB6),
    outline = AmoledOutline,
    outlineVariant = Color(0xFF1C241F),
)

@Composable
fun CornerstoneTheme(
    themeMode: CornerstoneThemeMode = CornerstoneThemeMode.LIGHT_PARCHMENT,
    highContrast: Boolean = false,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val baseScheme = when (themeMode) {
        CornerstoneThemeMode.LIGHT_PARCHMENT -> LightParchmentScheme
        CornerstoneThemeMode.WARM_SEPIA -> WarmSepiaScheme
        CornerstoneThemeMode.DARK_FOREST -> DarkForestScheme
        CornerstoneThemeMode.AMOLED_BLACK -> AmoledBlackScheme
    }

    val colorScheme = if (!highContrast) {
        baseScheme
    } else if (themeMode.isDark) {
        baseScheme.copy(
            onBackground = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = Color(0xFFE0E6E1),
            primary = AntiqueGoldBright,
            outline = Color(0xFF7D8E83),
        )
    } else {
        baseScheme.copy(
            onBackground = Color.Black,
            onSurface = Color.Black,
            onSurfaceVariant = Color(0xFF242C27),
            primary = Color(0xFF1B3326),
            outline = Color(0xFF5D665F),
        )
    }

    val extended = CornerstoneExtendedColors(
        narrationWordHighlight = if (themeMode.isDark) {
            if (highContrast) Color(0x99E3D0A1) else Color(0x5CD1BC8A)
        } else {
            if (highContrast) Color(0x99D1BC8A) else Color(0x6BD1BC8A)
        },
        narrationVerseHighlight = if (themeMode.isDark) {
            Color(0x1FD1BC8A)
        } else {
            Color(0x24D1BC8A)
        },
        verseNumberInk = if (themeMode.isDark) AntiqueGold else AntiqueGoldDeep,
        editorialRule = colorScheme.outlineVariant,
        goldAccent = if (themeMode.isDark) AntiqueGold else AntiqueGoldDeep,
        isDark = themeMode.isDark,
        highContrast = highContrast,
    )

    CompositionLocalProvider(
        LocalCornerstoneColors provides extended,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CornerstoneTypography,
            content = content,
        )
    }
}
