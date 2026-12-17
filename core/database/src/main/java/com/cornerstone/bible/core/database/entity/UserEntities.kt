package com.cornerstone.bible.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "bookmark_collections",
    indices = [Index(value = ["name"], unique = true)],
)
data class BookmarkCollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["translationId", "bookId", "chapterNumber", "verseNumber"], unique = true),
        Index(value = ["collectionId"]),
        Index(value = ["createdAt"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseLabel: String,
    val verseTextSnapshot: String,
    val collectionId: Long? = null,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(
    tableName = "highlights",
    indices = [
        Index(value = ["translationId", "bookId", "chapterNumber", "verseNumber"], unique = true),
        Index(value = ["colorKey"]),
        Index(value = ["updatedAt"]),
    ],
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseLabel: String,
    val verseTextSnapshot: String,
    val colorKey: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(
    tableName = "notes",
    indices = [
        Index(value = ["translationId", "bookId", "chapterNumber", "verseNumber"]),
        Index(value = ["updatedAt"]),
    ],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseEndNumber: Int = verseNumber,
    val verseLabel: String,
    val title: String,
    val body: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "reading_position")
data class ReadingPositionEntity(
    @PrimaryKey val id: Int = 1,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int = 1,
    val scrollOffset: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "playback_position")
data class PlaybackPositionEntity(
    @PrimaryKey val id: Int = 1,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int = 1,
    val charOffset: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(
    tableName = "reading_history",
    indices = [
        Index(value = ["localDateIso"]),
        Index(value = ["bookId", "chapterNumber"]),
        Index(value = ["openedAt"]),
    ],
)
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val translationId: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val localDateIso: String,
    val readingDurationSeconds: Int = 0,
    val isCompleted: Boolean = false,
    val openedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "reading_plans")
data class ReadingPlanEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val totalDays: Int,
    val planType: String,
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val startedDateIso: String? = null,
    val currentDay: Int = 1,
)

@Serializable
@Entity(
    tableName = "reading_plan_progress",
    primaryKeys = ["planId", "dayNumber", "bookId", "chapterNumber"],
    indices = [Index(value = ["planId", "dayNumber"])],
)
data class ReadingPlanProgressEntity(
    val planId: String,
    val dayNumber: Int,
    val bookId: String,
    val chapterNumber: Int,
    val isCompleted: Boolean = false,
    val completedDateIso: String? = null,
)

@Serializable
@Entity(tableName = "notification_settings")
data class NotificationSettingsEntity(
    @PrimaryKey val type: String, // VOTD, MORNING, EVENING, PLAN, STREAK
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 30,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 6,
)

@Serializable
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis(),
)
