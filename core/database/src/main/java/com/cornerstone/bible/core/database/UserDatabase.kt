package com.cornerstone.bible.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.cornerstone.bible.core.database.dao.PlansAndNotificationsDao
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.dao.StudyDao
import com.cornerstone.bible.core.database.entity.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        BookmarkCollectionEntity::class,
        BookmarkEntity::class,
        HighlightEntity::class,
        NoteEntity::class,
        ReadingPositionEntity::class,
        PlaybackPositionEntity::class,
        ReadingHistoryEntity::class,
        ReadingPlanEntity::class,
        ReadingPlanProgressEntity::class,
        NotificationSettingsEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao
    abstract fun readingActivityDao(): ReadingActivityDao
    abstract fun plansAndNotificationsDao(): PlansAndNotificationsDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideUserDatabase(@ApplicationContext context: Context): UserDatabase =
        Room.databaseBuilder(
            context,
            UserDatabase::class.java,
            "cornerstone_user.db",
        ).build()

    @Provides
    fun provideStudyDao(db: UserDatabase): StudyDao = db.studyDao()

    @Provides
    fun provideReadingActivityDao(db: UserDatabase): ReadingActivityDao = db.readingActivityDao()

    @Provides
    fun providePlansAndNotificationsDao(db: UserDatabase): PlansAndNotificationsDao = db.plansAndNotificationsDao()
}
