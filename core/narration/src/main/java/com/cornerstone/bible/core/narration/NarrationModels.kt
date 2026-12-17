package com.cornerstone.bible.core.narration

enum class HighlightSyncMode(val key: String, val label: String) {
    WORD("word", "Word"),
    SENTENCE("sentence", "Sentence"),
    VERSE("verse", "Verse");

    companion object {
        fun fromKey(key: String?): HighlightSyncMode =
            entries.firstOrNull { it.key == key } ?: WORD
    }
}

enum class SyncCapability {
    PRECISE_RANGE_CALLBACKS,
    VERSE_FALLBACK,
}

enum class PlaybackStatus {
    IDLE,
    PLAYING,
    PAUSED,
    VOICE_UNAVAILABLE,
    ERROR,
}

data class OfflineVoiceInfo(
    val name: String,
    val localeTag: String,
    val languageCode: String,
    val displayName: String,
    val quality: Int,
)

data class NarrationState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val translationId: String = "engwebp",
    val translationCode: String = "WEB",
    val languageCode: String = "en",
    val bookId: String = "JHN",
    val bookName: String = "John",
    val chapterNumber: Int = 1,
    val totalVersesInChapter: Int = 0,
    val currentVerseIndex: Int = 0,
    val currentVerseNumber: Int = 1,
    val currentVerseLabel: String = "1",
    val currentVerseText: String = "",
    val highlightStart: Int = 0,
    val highlightEnd: Int = 0,
    val highlightMode: HighlightSyncMode = HighlightSyncMode.WORD,
    val syncCapability: SyncCapability = SyncCapability.PRECISE_RANGE_CALLBACKS,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val activeVoiceName: String = "",
    val availableOfflineVoices: List<OfflineVoiceInfo> = emptyList(),
    val missingVoiceLanguage: String? = null,
    val sleepTimerRemainingMinutes: Int? = null,
    val stopAtEndOfChapter: Boolean = false,
    val errorMessage: String? = null,
) {
    val isActive: Boolean
        get() = status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED
}
