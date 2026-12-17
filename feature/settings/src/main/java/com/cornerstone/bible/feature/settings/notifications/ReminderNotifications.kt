package com.cornerstone.bible.feature.settings.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.cornerstone.bible.core.database.dao.PlansAndNotificationsDao
import com.cornerstone.bible.core.database.entity.NotificationSettingsEntity
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.scripture.ScriptureRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun syncSetting(setting: NotificationSettingsEntity) {
        val workManager = WorkManager.getInstance(context)
        val uniqueName = "cornerstone_reminder_${setting.type}"
        if (!setting.enabled) {
            workManager.cancelUniqueWork(uniqueName)
            return
        }

        val initialDelayMinutes = computeInitialDelayMinutes(setting.hour, setting.minute)
        val request = PeriodicWorkRequestBuilder<ReminderNotificationWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
            .setInputData(workDataOf(ReminderNotificationWorker.KEY_TYPE to setting.type))
            .build()

        workManager.enqueueUniquePeriodicWork(
            uniqueName,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun computeInitialDelayMinutes(targetHour: Int, targetMinute: Int): Long {
        val now = ZonedDateTime.now()
        var next = now.withHour(targetHour.coerceIn(0, 23))
            .withMinute(targetMinute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        if (!next.isAfter(now)) {
            next = next.plusDays(1)
        }
        return Duration.between(now, next).toMinutes().coerceAtLeast(1L)
    }
}

@HiltWorker
class ReminderNotificationWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val plansDao: PlansAndNotificationsDao,
    private val scriptureRepo: ScriptureRepository,
    private val prefsRepo: UserPreferencesRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val type = inputData.getString(KEY_TYPE) ?: return Result.success()
        val setting = plansDao.getAllNotificationSettings().firstOrNull { it.type == type }
        if (setting == null || !setting.enabled) return Result.success()

        // Respect quiet hours
        val hourNow = LocalTime.now().hour
        if (isWithinQuietHours(hourNow, setting.quietStartHour, setting.quietEndHour)) {
            return Result.success()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        ensureChannel()

        val prefs = prefsRepo.current()
        val (title, body, deepLink) = when (type) {
            "VOTD" -> {
                val votd = scriptureRepo.getDeterministicDailyVerse(prefs.primaryTranslationId)
                if (votd != null) {
                    Triple(
                        "Verse of the Day · ${votd.bookName} ${votd.chapterNumber}:${votd.verseLabel}",
                        votd.text,
                        "cornerstone://reader/${votd.translationId}/${votd.bookId}/${votd.chapterNumber}/${votd.verseNumber}",
                    )
                } else {
                    Triple("Verse of the Day", "Open Cornerstone to read today's scripture.", "cornerstone://home")
                }
            }
            "MORNING" -> Triple("Morning Reading", "Take a quiet moment in scripture this morning.", "cornerstone://reader")
            "EVENING" -> Triple("Evening Reading", "Close the day with a chapter of scripture.", "cornerstone://reader")
            "PLAN" -> {
                val active = plansDao.getActivePlan()
                Triple(
                    active?.title ?: "Reading Plan Reminder",
                    "Continue today's scheduled reading in Cornerstone.",
                    "cornerstone://plans",
                )
            }
            else -> Triple("Reading Habit Reminder", "Read a chapter today to continue your reading habit.", "cornerstone://home")
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
            setPackage(appContext.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            type.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(appContext).notify(type.hashCode(), notification)
        return Result.success()
    }

    private fun isWithinQuietHours(hour: Int, quietStart: Int, quietEnd: Int): Boolean =
        if (quietStart <= quietEnd) {
            hour in quietStart until quietEnd
        } else {
            hour >= quietStart || hour < quietEnd
        }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appContext.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reading Reminders & Verse of the Day",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Local offline reading reminders and daily verse notifications"
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val KEY_TYPE = "reminder_type"
        const val CHANNEL_ID = "cornerstone_reminders"
    }
}

@AndroidEntryPoint
class BootTimezoneReceiver : BroadcastReceiver() {
    @Inject lateinit var plansDao: PlansAndNotificationsDao
    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED
        ) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    plansDao.getAllNotificationSettings()
                        .filter { it.enabled }
                        .forEach { scheduler.syncSetting(it) }
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
