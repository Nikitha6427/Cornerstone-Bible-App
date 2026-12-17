package com.cornerstone.bible.core.database.backup

import androidx.room.withTransaction
import com.cornerstone.bible.core.database.UserDatabase
import com.cornerstone.bible.core.database.entity.*
import com.cornerstone.bible.core.database.prefs.UserPreferences
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CornerstoneBackupPayload(
    val format: String = FORMAT_ID,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val preferences: UserPreferences = UserPreferences(),
    val collections: List<BookmarkCollectionEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val readingPosition: ReadingPositionEntity? = null,
    val playbackPosition: PlaybackPositionEntity? = null,
    val readingHistory: List<ReadingHistoryEntity> = emptyList(),
    val readingPlans: List<ReadingPlanEntity> = emptyList(),
    val readingPlanProgress: List<ReadingPlanProgressEntity> = emptyList(),
    val notificationSettings: List<NotificationSettingsEntity> = emptyList(),
) {
    companion object {
        const val FORMAT_ID = "cornerstone-bible-backup"
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

sealed interface BackupValidationResult {
    data class Valid(val payload: CornerstoneBackupPayload) : BackupValidationResult
    data class Invalid(val reason: String) : BackupValidationResult
}

@Singleton
class BackupManager @Inject constructor(
    private val userDatabase: UserDatabase,
    private val prefsRepo: UserPreferencesRepository,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportBackupJson(): String {
        val study = userDatabase.studyDao()
        val activity = userDatabase.readingActivityDao()
        val plans = userDatabase.plansAndNotificationsDao()
        val payload = CornerstoneBackupPayload(
            preferences = prefsRepo.current(),
            collections = study.getAllCollections(),
            bookmarks = study.getAllBookmarks(),
            highlights = study.getAllHighlights(),
            notes = study.getAllNotes(),
            readingPosition = activity.getReadingPosition(),
            playbackPosition = activity.getPlaybackPosition(),
            readingHistory = activity.getAllReadingHistory(),
            readingPlans = plans.getAllPlans(),
            readingPlanProgress = plans.getAllPlanProgress(),
            notificationSettings = plans.getAllNotificationSettings(),
        )
        return json.encodeToString(payload)
    }

    fun validateBackupJson(rawJson: String): BackupValidationResult {
        if (rawJson.isBlank()) {
            return BackupValidationResult.Invalid("Backup file is empty.")
        }
        val payload = runCatching {
            json.decodeFromString<CornerstoneBackupPayload>(rawJson)
        }.getOrElse { err ->
            return BackupValidationResult.Invalid("Malformed JSON backup: ${err.message}")
        }

        if (payload.format != CornerstoneBackupPayload.FORMAT_ID) {
            return BackupValidationResult.Invalid("Unrecognized backup format '${payload.format}'.")
        }
        if (payload.schemaVersion < 1 || payload.schemaVersion > CornerstoneBackupPayload.CURRENT_SCHEMA_VERSION) {
            return BackupValidationResult.Invalid(
                "Unsupported backup version ${payload.schemaVersion} (supported: 1..${CornerstoneBackupPayload.CURRENT_SCHEMA_VERSION}).",
            )
        }
        if (payload.bookmarks.any { it.bookId.isBlank() || it.chapterNumber < 1 || it.verseNumber < 1 }) {
            return BackupValidationResult.Invalid("Backup contains invalid bookmark coordinates.")
        }
        if (payload.highlights.any { it.bookId.isBlank() || it.chapterNumber < 1 || it.verseNumber < 1 }) {
            return BackupValidationResult.Invalid("Backup contains invalid highlight coordinates.")
        }
        if (payload.notes.any { it.bookId.isBlank() || it.chapterNumber < 1 || it.verseNumber < 1 }) {
            return BackupValidationResult.Invalid("Backup contains invalid note coordinates.")
        }
        return BackupValidationResult.Valid(payload)
    }

    suspend fun restoreFromValidated(payload: CornerstoneBackupPayload) {
        val study = userDatabase.studyDao()
        val activity = userDatabase.readingActivityDao()
        val plans = userDatabase.plansAndNotificationsDao()

        userDatabase.withTransaction {
            payload.collections.forEach { study.upsertCollection(it) }
            payload.bookmarks.forEach { study.upsertBookmark(it) }
            payload.highlights.forEach { study.upsertHighlight(it) }
            payload.notes.forEach { study.upsertNote(it) }
            payload.readingPosition?.let { activity.saveReadingPosition(it) }
            payload.playbackPosition?.let { activity.savePlaybackPosition(it) }
            payload.readingHistory.forEach { activity.insertReadingHistory(it) }
            if (payload.readingPlans.isNotEmpty()) plans.upsertPlans(payload.readingPlans)
            payload.readingPlanProgress.forEach { plans.upsertPlanProgress(it) }
            payload.notificationSettings.forEach { plans.upsertNotificationSetting(it) }
        }
        prefsRepo.writeAll(payload.preferences)
    }
}
