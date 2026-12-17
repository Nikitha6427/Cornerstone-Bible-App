package com.cornerstone.bible.feature.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.cornerstone.bible.core.database.dao.PlansAndNotificationsDao
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.scripture.ScriptureRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDependenciesEntryPoint {
    fun scriptureRepository(): ScriptureRepository
    fun readingActivityDao(): ReadingActivityDao
    fun plansDao(): PlansAndNotificationsDao
    fun prefsRepository(): UserPreferencesRepository
}

private val WidgetBg = ColorProvider(day = Color(0xFFF3EDDF), night = Color(0xFF171F1A))
private val WidgetInk = ColorProvider(day = Color(0xFF1C231E), night = Color(0xFFF3EDDF))
private val WidgetMuted = ColorProvider(day = Color(0xFF5A655D), night = Color(0xFFA8B3AA))
private val WidgetGold = ColorProvider(day = Color(0xFF8C7338), night = Color(0xFFD1BC8A))

private fun deepLinkIntent(context: Context, uriString: String): Intent =
    Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
        setPackage(context.packageName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

class VerseOfTheDayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, WidgetDependenciesEntryPoint::class.java)
        val trId = deps.prefsRepository().current().primaryTranslationId
        val votd = runCatching { deps.scriptureRepository().getDeterministicDailyVerse(trId) }.getOrNull()

        val uri = if (votd != null) {
            "cornerstone://reader/${votd.translationId}/${votd.bookId}/${votd.chapterNumber}/${votd.verseNumber}"
        } else {
            "cornerstone://home"
        }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetBg)
                    .cornerRadius(16.dp)
                    .clickable(actionStartActivity(deepLinkIntent(context, uri)))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "VERSE OF THE DAY",
                    style = TextStyle(color = WidgetGold, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = votd?.let { "“${it.text}”" } ?: "Open Cornerstone to read today's scripture.",
                    style = TextStyle(color = WidgetInk, fontSize = 14.sp),
                    maxLines = 4,
                )
                Spacer(GlanceModifier.height(8.dp))
                Text(
                    text = votd?.let { "${it.bookName} ${it.chapterNumber}:${it.verseLabel} · ${it.translationCode}" } ?: "Cornerstone",
                    style = TextStyle(color = WidgetGold, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

class VerseOfTheDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VerseOfTheDayWidget()
}

class ContinueReadingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, WidgetDependenciesEntryPoint::class.java)
        val pos = runCatching { deps.readingActivityDao().getReadingPosition() }.getOrNull()
        val uri = if (pos != null) {
            "cornerstone://reader/${pos.translationId}/${pos.bookId}/${pos.chapterNumber}/${pos.verseNumber}"
        } else {
            "cornerstone://reader"
        }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetBg)
                    .cornerRadius(16.dp)
                    .clickable(actionStartActivity(deepLinkIntent(context, uri)))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "CONTINUE READING",
                    style = TextStyle(color = WidgetGold, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = pos?.let { "${it.bookName} ${it.chapterNumber}" } ?: "John 1",
                    style = TextStyle(color = WidgetInk, fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = "Tap to resume offline reading",
                    style = TextStyle(color = WidgetMuted, fontSize = 12.sp),
                )
            }
        }
    }
}

class ContinueReadingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ContinueReadingWidget()
}

class ReadingPlanWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, WidgetDependenciesEntryPoint::class.java)
        val active = runCatching { deps.plansDao().getActivePlan() }.getOrNull()
        val progress = if (active != null) {
            runCatching { deps.plansDao().getAllPlanProgress().filter { it.planId == active.id } }.getOrDefault(emptyList())
        } else emptyList()
        val completed = progress.count { it.isCompleted }
        val total = progress.size

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetBg)
                    .cornerRadius(16.dp)
                    .clickable(actionStartActivity(deepLinkIntent(context, "cornerstone://plans")))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "READING PLAN",
                    style = TextStyle(color = WidgetGold, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = active?.title ?: "Start a Reading Plan",
                    style = TextStyle(color = WidgetInk, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 2,
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = if (active != null && total > 0) {
                        "$completed of $total chapters completed"
                    } else {
                        "Tap to choose a plan"
                    },
                    style = TextStyle(color = WidgetMuted, fontSize = 12.sp),
                )
            }
        }
    }
}

class ReadingPlanWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReadingPlanWidget()
}
