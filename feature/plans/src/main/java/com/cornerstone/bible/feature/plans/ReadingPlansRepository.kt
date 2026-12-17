package com.cornerstone.bible.feature.plans

import com.cornerstone.bible.core.common.DateUtils
import com.cornerstone.bible.core.database.dao.PlansAndNotificationsDao
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.entity.NotificationSettingsEntity
import com.cornerstone.bible.core.database.entity.ReadingHistoryEntity
import com.cornerstone.bible.core.database.entity.ReadingPlanEntity
import com.cornerstone.bible.core.database.entity.ReadingPlanProgressEntity
import com.cornerstone.bible.core.scripture.ScriptureRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class DailyActivityBar(
    val dateIso: String,
    val dayLetter: String,
    val completedChapters: Int,
)

@Singleton
class ReadingPlansRepository @Inject constructor(
    private val plansDao: PlansAndNotificationsDao,
    private val activityDao: ReadingActivityDao,
    private val scriptureRepo: ScriptureRepository,
) {
    fun observePlans(): Flow<List<ReadingPlanEntity>> = plansDao.observePlans()
    fun observeActivePlan(): Flow<ReadingPlanEntity?> = plansDao.observeActivePlan()
    fun observePlanProgress(planId: String): Flow<List<ReadingPlanProgressEntity>> =
        plansDao.observePlanProgress(planId)

    fun observeCurrentStreak(): Flow<Int> = activityDao.observeCompletedDates().map { dates ->
        computeStreak(dates)
    }

    fun observeWeeklyActivity(): Flow<List<DailyActivityBar>> =
        activityDao.observeReadingHistory(limit = 300).map { history ->
            val today = LocalDate.now()
            val byDate = history.filter { it.isCompleted }.groupBy { it.localDateIso }
            (6 downTo 0).map { offset ->
                val d = today.minusDays(offset.toLong())
                val iso = d.toString()
                DailyActivityBar(
                    dateIso = iso,
                    dayLetter = d.dayOfWeek.name.take(1),
                    completedChapters = byDate[iso]?.size ?: 0,
                )
            }
        }

    fun computeStreak(sortedDescIsoDates: List<String>, today: LocalDate = LocalDate.now()): Int {
        if (sortedDescIsoDates.isEmpty()) return 0
        val parsed = sortedDescIsoDates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.distinct().sortedDescending()
        if (parsed.isEmpty()) return 0
        var expected = today
        if (parsed.first() == today.minusDays(1)) {
            expected = today.minusDays(1)
        } else if (parsed.first() != today) {
            return 0
        }
        var streak = 0
        for (date in parsed) {
            if (date == expected) {
                streak++
                expected = expected.minusDays(1)
            } else if (date.isBefore(expected)) {
                break
            }
        }
        return streak
    }

    suspend fun ensureBuiltInPlansSeeded() {
        val existing = plansDao.getAllPlans()
        if (existing.isEmpty()) {
            plansDao.upsertPlans(
                listOf(
                    ReadingPlanEntity(
                        id = "nt_30",
                        title = "30-Day New Testament",
                        description = "Read through all 27 New Testament books in 30 days (~8–9 chapters daily).",
                        totalDays = 30,
                        planType = "NT_30",
                    ),
                    ReadingPlanEntity(
                        id = "bible_90",
                        title = "90-Day Whole Bible",
                        description = "An intensive 90-day journey through Genesis to Revelation.",
                        totalDays = 90,
                        planType = "BIBLE_90",
                    ),
                    ReadingPlanEntity(
                        id = "bible_365",
                        title = "365-Day Whole Bible",
                        description = "Read the entire Bible at a steady, contemplative pace over one year.",
                        totalDays = 365,
                        planType = "BIBLE_365",
                    ),
                    ReadingPlanEntity(
                        id = "psalms_30",
                        title = "30-Day Psalms",
                        description = "Five Psalms each day for morning and evening prayer.",
                        totalDays = 30,
                        planType = "PSALMS_30",
                    ),
                    ReadingPlanEntity(
                        id = "proverbs_31",
                        title = "31-Day Proverbs",
                        description = "One chapter of Proverbs each day of the month.",
                        totalDays = 31,
                        planType = "PROVERBS_31",
                    ),
                ),
            )
        }

        // Seed default notification settings (all opt-in off except VOTD optional)
        plansDao.insertDefaultNotifications(
            listOf(
                NotificationSettingsEntity("VOTD", enabled = false, hour = 7, minute = 30),
                NotificationSettingsEntity("MORNING", enabled = false, hour = 7, minute = 0),
                NotificationSettingsEntity("EVENING", enabled = false, hour = 20, minute = 30),
                NotificationSettingsEntity("PLAN", enabled = false, hour = 8, minute = 0),
                NotificationSettingsEntity("STREAK", enabled = false, hour = 19, minute = 30),
            ),
        )
    }

    suspend fun startPlan(planId: String) {
        ensureBuiltInPlansSeeded()
        val plan = plansDao.getAllPlans().firstOrNull { it.id == planId } ?: return
        plansDao.deactivateOtherPlans(planId)
        val started = plan.copy(
            isActive = true,
            isPaused = false,
            startedDateIso = plan.startedDateIso ?: DateUtils.todayIso(),
            currentDay = plan.currentDay.coerceAtLeast(1),
        )
        plansDao.upsertPlan(started)

        val existingProgress = plansDao.getAllPlanProgress().filter { it.planId == planId }
        if (existingProgress.isEmpty()) {
            val schedule = generatePlanSchedule(plan)
            plansDao.insertPlanProgress(schedule)
        }
    }

    suspend fun togglePausePlan(plan: ReadingPlanEntity) {
        plansDao.upsertPlan(plan.copy(isPaused = !plan.isPaused))
    }

    suspend fun recoverMissedDays(plan: ReadingPlanEntity) {
        // Shifts start date forward so user's current incomplete day aligns with today cleanly
        val progress = plansDao.getAllPlanProgress().filter { it.planId == plan.id }
        val nextIncompleteDay = progress.firstOrNull { !it.isCompleted }?.dayNumber ?: 1
        val adjustedStart = LocalDate.now().minusDays((nextIncompleteDay - 1).toLong()).toString()
        plansDao.upsertPlan(
            plan.copy(
                startedDateIso = adjustedStart,
                currentDay = nextIncompleteDay,
                isPaused = false,
            ),
        )
    }

    /**
     * Records a genuine chapter completion (called only after real reading engagement or
     * explicit completion confirmation, never on initial screen open).
     */
    suspend fun recordChapterCompleted(
        translationId: String,
        bookId: String,
        bookName: String,
        chapterNumber: Int,
        durationSeconds: Int,
    ) {
        val today = DateUtils.todayIso()
        val existing = activityDao.findTodayEntry(translationId, bookId, chapterNumber, today)
        if (existing != null) {
            activityDao.insertReadingHistory(
                existing.copy(
                    readingDurationSeconds = existing.readingDurationSeconds + durationSeconds,
                    isCompleted = true,
                    openedAt = System.currentTimeMillis(),
                ),
            )
        } else {
            activityDao.insertReadingHistory(
                ReadingHistoryEntity(
                    translationId = translationId,
                    bookId = bookId,
                    bookName = bookName,
                    chapterNumber = chapterNumber,
                    localDateIso = today,
                    readingDurationSeconds = durationSeconds,
                    isCompleted = true,
                ),
            )
        }

        // Also update active reading plan if this chapter belongs to it
        val activePlan = plansDao.getActivePlan()
        if (activePlan != null && !activePlan.isPaused) {
            plansDao.markChapterInPlan(activePlan.id, bookId, chapterNumber, true, today)
        }
    }

    suspend fun togglePlanChapterCompleted(item: ReadingPlanProgressEntity) {
        val nowCompleted = !item.isCompleted
        val today = if (nowCompleted) DateUtils.todayIso() else null
        plansDao.upsertPlanProgress(item.copy(isCompleted = nowCompleted, completedDateIso = today))
    }

    private suspend fun generatePlanSchedule(plan: ReadingPlanEntity): List<ReadingPlanProgressEntity> {
        val books = scriptureRepo.getBooks("engwebp")
        val allChapters: List<Pair<String, Int>> = when (plan.planType) {
            "NT_30" -> books.filter { it.testament == "NT" }.flatMap { b -> (1..b.chapterCount).map { b.bookId to it } }
            "PSALMS_30" -> (1..150).map { "PSA" to it }
            "PROVERBS_31" -> (1..31).map { "PRO" to it }
            else -> books.flatMap { b -> (1..b.chapterCount).map { b.bookId to it } }
        }
        if (allChapters.isEmpty()) return emptyList()
        val totalDays = plan.totalDays.coerceAtLeast(1)
        return allChapters.mapIndexed { idx, (bookId, ch) ->
            val dayNum = ((idx.toLong() * totalDays) / allChapters.size).toInt().coerceIn(0, totalDays - 1) + 1
            ReadingPlanProgressEntity(
                planId = plan.id,
                dayNumber = dayNum,
                bookId = bookId,
                chapterNumber = ch,
                isCompleted = false,
            )
        }
    }
}
