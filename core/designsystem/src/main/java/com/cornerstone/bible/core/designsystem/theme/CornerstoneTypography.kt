package com.cornerstone.bible.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cornerstone.bible.core.designsystem.R

val NotoSerifFamily = FontFamily(
    Font(R.font.noto_serif_regular, FontWeight.Normal),
    Font(R.font.noto_serif_regular, FontWeight.Medium),
    Font(R.font.noto_serif_regular, FontWeight.SemiBold),
    Font(R.font.noto_serif_regular, FontWeight.Bold),
)

val NotoSansFamily = FontFamily(
    Font(R.font.noto_sans_regular, FontWeight.Normal),
    Font(R.font.noto_sans_regular, FontWeight.Medium),
    Font(R.font.noto_sans_regular, FontWeight.SemiBold),
    Font(R.font.noto_sans_regular, FontWeight.Bold),
)

val NotoTamilFamily = FontFamily(Font(R.font.noto_serif_tamil, FontWeight.Normal))
val NotoDevanagariFamily = FontFamily(Font(R.font.noto_serif_devanagari, FontWeight.Normal))
val NotoTeluguFamily = FontFamily(Font(R.font.noto_serif_telugu, FontWeight.Normal))
val NotoMalayalamFamily = FontFamily(Font(R.font.noto_serif_malayalam, FontWeight.Normal))
val NotoKannadaFamily = FontFamily(Font(R.font.noto_serif_kannada, FontWeight.Normal))

enum class ScriptureFontChoice(val key: String, val displayName: String) {
    SERIF("serif", "Noto Serif"),
    SANS("sans", "Noto Sans"),
    SYSTEM_SERIF("system_serif", "Classic Serif");

    companion object {
        fun fromKey(key: String?): ScriptureFontChoice =
            entries.firstOrNull { it.key == key } ?: SERIF
    }
}

/**
 * Resolves the optimal bundled Noto font for a scripture translation's language/script,
 * preventing missing glyphs or clipped Indic combining characters.
 */
fun scriptureFontFamilyFor(
    languageCode: String,
    fontChoice: ScriptureFontChoice = ScriptureFontChoice.SERIF,
): FontFamily = when (languageCode.lowercase()) {
    "ta", "tam" -> NotoTamilFamily
    "hi", "hin" -> NotoDevanagariFamily
    "te", "tel" -> NotoTeluguFamily
    "ml", "mal" -> NotoMalayalamFamily
    "kn", "kan" -> NotoKannadaFamily
    else -> when (fontChoice) {
        ScriptureFontChoice.SERIF -> NotoSerifFamily
        ScriptureFontChoice.SANS -> NotoSansFamily
        ScriptureFontChoice.SYSTEM_SERIF -> FontFamily.Serif
    }
}

/**
 * Provides extra line-height headroom for Indic scripts whose stacked vowel signs and
 * conjuncts require generous vertical clearance, especially under large accessibility scaling.
 */
fun scriptLineHeightMultiplier(languageCode: String): Float = when (languageCode.lowercase()) {
    "ta", "tam", "hi", "hin", "te", "tel", "ml", "mal", "kn", "kan" -> 1.18f
    else -> 1.0f
}

val CornerstoneTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = NotoSerifFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = NotoSerifFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 34.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = NotoSerifFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = NotoSerifFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = NotoSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    ),
)
