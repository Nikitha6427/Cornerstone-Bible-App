package com.cornerstone.bible.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.cornerstone.bible.core.database.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    // Bookmarks
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId AND chapterNumber = :chapterNumber AND translationId = :translationId")
    fun observeChapterBookmarks(translationId: String, bookId: String, chapterNumber: Int): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentBookmarks(limit: Int): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    // Collections
    @Query("SELECT * FROM bookmark_collections ORDER BY name ASC")
    fun observeCollections(): Flow<List<BookmarkCollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(collection: BookmarkCollectionEntity): Long

    @Delete
    suspend fun deleteCollection(collection: BookmarkCollectionEntity)

    @Query("SELECT * FROM bookmark_collections")
    suspend fun getAllCollections(): List<BookmarkCollectionEntity>

    // Highlights
    @Query("SELECT * FROM highlights ORDER BY updatedAt DESC")
    fun observeHighlights(): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE translationId = :translationId AND bookId = :bookId AND chapterNumber = :chapterNumber")
    fun observeChapterHighlights(translationId: String, bookId: String, chapterNumber: Int): Flow<List<HighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHighlight(highlight: HighlightEntity): Long

    @Query("DELETE FROM highlights WHERE translationId = :translationId AND bookId = :bookId AND chapterNumber = :chapterNumber AND verseNumber = :verseNumber")
    suspend fun deleteHighlightAt(translationId: String, bookId: String, chapterNumber: Int, verseNumber: Int)

    @Delete
    suspend fun deleteHighlight(highlight: HighlightEntity)

    @Query("SELECT * FROM highlights")
    suspend fun getAllHighlights(): List<HighlightEntity>

    // Notes
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE translationId = :translationId AND bookId = :bookId AND chapterNumber = :chapterNumber ORDER BY verseNumber ASC")
    fun observeChapterNotes(translationId: String, bookId: String, chapterNumber: Int): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Delete
    suspend fun deleteNote(note: NoteEntity)

    @Query("SELECT * FROM notes")
    suspend fun getAllNotes(): List<NoteEntity>
}

@Dao
interface ReadingActivityDao {
    @Query("SELECT * FROM reading_position WHERE id = 1")
    fun observeReadingPosition(): Flow<ReadingPositionEntity?>

    @Query("SELECT * FROM reading_position WHERE id = 1")
    suspend fun getReadingPosition(): ReadingPositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReadingPosition(position: ReadingPositionEntity)

    @Query("SELECT * FROM playback_position WHERE id = 1")
    fun observePlaybackPosition(): Flow<PlaybackPositionEntity?>

    @Query("SELECT * FROM playback_position WHERE id = 1")
    suspend fun getPlaybackPosition(): PlaybackPositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlaybackPosition(position: PlaybackPositionEntity)

    @Query("SELECT * FROM reading_history ORDER BY openedAt DESC LIMIT :limit")
    fun observeReadingHistory(limit: Int = 100): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history WHERE localDateIso = :dateIso AND isCompleted = 1")
    fun observeCompletedToday(dateIso: String): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT DISTINCT localDateIso FROM reading_history WHERE isCompleted = 1 ORDER BY localDateIso DESC")
    fun observeCompletedDates(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM reading_history WHERE isCompleted = 1")
    fun observeTotalCompletedChapters(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadingHistory(entry: ReadingHistoryEntity): Long

    @Query("SELECT * FROM reading_history WHERE translationId = :translationId AND bookId = :bookId AND chapterNumber = :chapterNumber AND localDateIso = :dateIso LIMIT 1")
    suspend fun findTodayEntry(translationId: String, bookId: String, chapterNumber: Int, dateIso: String): ReadingHistoryEntity?

    @Query("SELECT * FROM reading_history")
    suspend fun getAllReadingHistory(): List<ReadingHistoryEntity>

    // Search history
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 15")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}

@Dao
interface PlansAndNotificationsDao {
    @Query("SELECT * FROM reading_plans ORDER BY isActive DESC, totalDays ASC")
    fun observePlans(): Flow<List<ReadingPlanEntity>>

    @Query("SELECT * FROM reading_plans WHERE isActive = 1 LIMIT 1")
    fun observeActivePlan(): Flow<ReadingPlanEntity?>

    @Query("SELECT * FROM reading_plans WHERE isActive = 1 LIMIT 1")
    suspend fun getActivePlan(): ReadingPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlans(plans: List<ReadingPlanEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: ReadingPlanEntity)

    @Query("UPDATE reading_plans SET isActive = 0 WHERE id != :activePlanId")
    suspend fun deactivateOtherPlans(activePlanId: String)

    @Query("SELECT * FROM reading_plan_progress WHERE planId = :planId ORDER BY dayNumber ASC")
    fun observePlanProgress(planId: String): Flow<List<ReadingPlanProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanProgress(items: List<ReadingPlanProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlanProgress(item: ReadingPlanProgressEntity)

    @Query("UPDATE reading_plan_progress SET isCompleted = :completed, completedDateIso = :dateIso WHERE planId = :planId AND bookId = :bookId AND chapterNumber = :chapterNumber")
    suspend fun markChapterInPlan(planId: String, bookId: String, chapterNumber: Int, completed: Boolean, dateIso: String?)

    @Query("SELECT * FROM reading_plans")
    suspend fun getAllPlans(): List<ReadingPlanEntity>

    @Query("SELECT * FROM reading_plan_progress")
    suspend fun getAllPlanProgress(): List<ReadingPlanProgressEntity>

    // Notifications
    @Query("SELECT * FROM notification_settings ORDER BY type ASC")
    fun observeNotificationSettings(): Flow<List<NotificationSettingsEntity>>

    @Query("SELECT * FROM notification_settings")
    suspend fun getAllNotificationSettings(): List<NotificationSettingsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotificationSetting(setting: NotificationSettingsEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefaultNotifications(settings: List<NotificationSettingsEntity>)
}
