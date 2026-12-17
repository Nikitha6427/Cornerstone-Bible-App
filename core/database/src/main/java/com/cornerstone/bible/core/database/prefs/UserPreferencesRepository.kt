package com.cornerstone.bible.core.database.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.cornerstoneDataStore: DataStore<Preferences> by preferencesDataStore(name = "cornerstone_prefs")

@Serializable
data class UserPreferences(
    val themeMode: String = "light_parchment",
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val uiLanguageTag: String = "en", // en, ta, hi, te, ml, kn
    val primaryTranslationId: String = "engwebp",
    val parallelTranslationId: String = "tam2017",
    val parallelModeEnabled: Boolean = false,
    val fontFamily: String = "serif",
    val fontSizeSp: Float = 19f,
    val lineHeightMultiplier: Float = 1.65f,
    val paragraphSpacingDp: Float = 12f,
    val horizontalMarginDp: Float = 22f,
    val showVerseNumbers: Boolean = true,
    val paginatedMode: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true,
    val dailyGoalChapters: Int = 2,
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val narrationHighlightMode: String = "word", // word, sentence, verse
    val autoScrollNarration: Boolean = true,
    val preferredVoiceEng: String = "",
    val preferredVoiceTam: String = "",
    val preferredVoiceHin: String = "",
    val preferredVoiceTel: String = "",
    val preferredVoiceMal: String = "",
    val preferredVoiceKan: String = "",
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val UI_LANGUAGE = stringPreferencesKey("ui_language")
        val PRIMARY_TRANSLATION = stringPreferencesKey("primary_translation")
        val PARALLEL_TRANSLATION = stringPreferencesKey("parallel_translation")
        val PARALLEL_ENABLED = booleanPreferencesKey("parallel_enabled")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing")
        val HORIZONTAL_MARGIN = floatPreferencesKey("horizontal_margin")
        val SHOW_VERSE_NUMBERS = booleanPreferencesKey("show_verse_numbers")
        val PAGINATED_MODE = booleanPreferencesKey("paginated_mode")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val DAILY_GOAL_CHAPTERS = intPreferencesKey("daily_goal_chapters")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val NARRATION_HIGHLIGHT_MODE = stringPreferencesKey("narration_highlight_mode")
        val AUTO_SCROLL_NARRATION = booleanPreferencesKey("auto_scroll_narration")
        val VOICE_EN = stringPreferencesKey("voice_en")
        val VOICE_TA = stringPreferencesKey("voice_ta")
        val VOICE_HI = stringPreferencesKey("voice_hi")
        val VOICE_TE = stringPreferencesKey("voice_te")
        val VOICE_ML = stringPreferencesKey("voice_ml")
        val VOICE_KN = stringPreferencesKey("voice_kn")
    }

    val preferences: Flow<UserPreferences> = context.cornerstoneDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            UserPreferences(
                themeMode = p[Keys.THEME_MODE] ?: "light_parchment",
                highContrast = p[Keys.HIGH_CONTRAST] ?: false,
                reducedMotion = p[Keys.REDUCED_MOTION] ?: false,
                uiLanguageTag = p[Keys.UI_LANGUAGE] ?: "en",
                primaryTranslationId = p[Keys.PRIMARY_TRANSLATION] ?: "engwebp",
                parallelTranslationId = p[Keys.PARALLEL_TRANSLATION] ?: "tam2017",
                parallelModeEnabled = p[Keys.PARALLEL_ENABLED] ?: false,
                fontFamily = p[Keys.FONT_FAMILY] ?: "serif",
                fontSizeSp = p[Keys.FONT_SIZE_SP] ?: 19f,
                lineHeightMultiplier = p[Keys.LINE_HEIGHT] ?: 1.65f,
                paragraphSpacingDp = p[Keys.PARAGRAPH_SPACING] ?: 12f,
                horizontalMarginDp = p[Keys.HORIZONTAL_MARGIN] ?: 22f,
                showVerseNumbers = p[Keys.SHOW_VERSE_NUMBERS] ?: true,
                paginatedMode = p[Keys.PAGINATED_MODE] ?: false,
                hapticFeedbackEnabled = p[Keys.HAPTIC_FEEDBACK] ?: true,
                dailyGoalChapters = p[Keys.DAILY_GOAL_CHAPTERS] ?: 2,
                ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
                ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
                narrationHighlightMode = p[Keys.NARRATION_HIGHLIGHT_MODE] ?: "word",
                autoScrollNarration = p[Keys.AUTO_SCROLL_NARRATION] ?: true,
                preferredVoiceEng = p[Keys.VOICE_EN] ?: "",
                preferredVoiceTam = p[Keys.VOICE_TA] ?: "",
                preferredVoiceHin = p[Keys.VOICE_HI] ?: "",
                preferredVoiceTel = p[Keys.VOICE_TE] ?: "",
                preferredVoiceMal = p[Keys.VOICE_ML] ?: "",
                preferredVoiceKan = p[Keys.VOICE_KN] ?: "",
            )
        }

    suspend fun current(): UserPreferences = preferences.first()

    suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        val next = transform(current())
        writeAll(next)
    }

    suspend fun writeAll(u: UserPreferences) {
        context.cornerstoneDataStore.edit { p ->
            p[Keys.THEME_MODE] = u.themeMode
            p[Keys.HIGH_CONTRAST] = u.highContrast
            p[Keys.REDUCED_MOTION] = u.reducedMotion
            p[Keys.UI_LANGUAGE] = u.uiLanguageTag
            p[Keys.PRIMARY_TRANSLATION] = u.primaryTranslationId
            p[Keys.PARALLEL_TRANSLATION] = u.parallelTranslationId
            p[Keys.PARALLEL_ENABLED] = u.parallelModeEnabled
            p[Keys.FONT_FAMILY] = u.fontFamily
            p[Keys.FONT_SIZE_SP] = u.fontSizeSp.coerceIn(13f, 36f)
            p[Keys.LINE_HEIGHT] = u.lineHeightMultiplier.coerceIn(1.2f, 2.4f)
            p[Keys.PARAGRAPH_SPACING] = u.paragraphSpacingDp.coerceIn(4f, 32f)
            p[Keys.HORIZONTAL_MARGIN] = u.horizontalMarginDp.coerceIn(10f, 44f)
            p[Keys.SHOW_VERSE_NUMBERS] = u.showVerseNumbers
            p[Keys.PAGINATED_MODE] = u.paginatedMode
            p[Keys.HAPTIC_FEEDBACK] = u.hapticFeedbackEnabled
            p[Keys.DAILY_GOAL_CHAPTERS] = u.dailyGoalChapters.coerceIn(1, 20)
            p[Keys.TTS_SPEED] = u.ttsSpeed.coerceIn(0.5f, 2.0f)
            p[Keys.TTS_PITCH] = u.ttsPitch.coerceIn(0.6f, 1.5f)
            p[Keys.NARRATION_HIGHLIGHT_MODE] = u.narrationHighlightMode
            p[Keys.AUTO_SCROLL_NARRATION] = u.autoScrollNarration
            p[Keys.VOICE_EN] = u.preferredVoiceEng
            p[Keys.VOICE_TA] = u.preferredVoiceTam
            p[Keys.VOICE_HI] = u.preferredVoiceHin
            p[Keys.VOICE_TE] = u.preferredVoiceTel
            p[Keys.VOICE_ML] = u.preferredVoiceMal
            p[Keys.VOICE_KN] = u.preferredVoiceKan
        }
    }

    fun voiceForLanguage(prefs: UserPreferences, langCode: String): String = when (langCode.lowercase()) {
        "ta" -> prefs.preferredVoiceTam
        "hi" -> prefs.preferredVoiceHin
        "te" -> prefs.preferredVoiceTel
        "ml" -> prefs.preferredVoiceMal
        "kn" -> prefs.preferredVoiceKan
        else -> prefs.preferredVoiceEng
    }
}
