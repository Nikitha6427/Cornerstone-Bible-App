package com.cornerstone.bible.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cornerstone.bible.core.common.DateUtils
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.dao.StudyDao
import com.cornerstone.bible.core.database.entity.BookmarkEntity
import com.cornerstone.bible.core.database.entity.PlaybackPositionEntity
import com.cornerstone.bible.core.database.entity.ReadingPlanEntity
import com.cornerstone.bible.core.database.entity.ReadingPositionEntity
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.designsystem.components.CornerstoneMark
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.components.EditorialSectionHeader
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import com.cornerstone.bible.core.designsystem.theme.ScriptureFontChoice
import com.cornerstone.bible.core.designsystem.theme.scriptLineHeightMultiplier
import com.cornerstone.bible.core.designsystem.theme.scriptureFontFamilyFor
import com.cornerstone.bible.core.narration.OfflineNarrationEngine
import com.cornerstone.bible.core.scripture.ScriptureRepository
import com.cornerstone.bible.core.scripture.model.DailyVerse
import com.cornerstone.bible.feature.plans.ReadingPlansRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

data class HomeUiState(
    val formattedDate: String = DateUtils.formatEditorialDate(),
    val greeting: String = "Good morning",
    val dailyVerse: DailyVerse? = null,
    val readingPosition: ReadingPositionEntity? = null,
    val playbackPosition: PlaybackPositionEntity? = null,
    val activePlan: ReadingPlanEntity? = null,
    val activePlanCompleted: Int = 0,
    val activePlanTotal: Int = 0,
    val recentBookmarks: List<BookmarkEntity> = emptyList(),
    val chaptersReadToday: Int = 0,
    val dailyGoalChapters: Int = 2,
    val totalChaptersRead: Int = 0,
    val streakDays: Int = 0,
    val activeTranslationId: String = "engwebp",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val scriptureRepo: ScriptureRepository,
    private val studyDao: StudyDao,
    private val activityDao: ReadingActivityDao,
    private val prefsRepo: UserPreferencesRepository,
    private val plansRepo: ReadingPlansRepository,
    private val narrationEngine: OfflineNarrationEngine,
) : ViewModel() {

    init {
        viewModelScope.launch { plansRepo.ensureBuiltInPlansSeeded() }
    }

    private val dailyVerseFlow: Flow<DailyVerse?> = prefsRepo.preferences
        .map { it.primaryTranslationId }
        .distinctUntilChanged()
        .mapLatest { trId -> scriptureRepo.getDeterministicDailyVerse(trId) }

    private val activePlanStatsFlow = plansRepo.observeActivePlan().flatMapLatest { plan ->
        if (plan == null) {
            flowOf(Triple<ReadingPlanEntity?, Int, Int>(null, 0, 0))
        } else {
            plansRepo.observePlanProgress(plan.id).map { list ->
                Triple(plan, list.count { it.isCompleted }, list.size)
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        dailyVerseFlow,
        activityDao.observeReadingPosition(),
        activityDao.observePlaybackPosition(),
        activePlanStatsFlow,
        studyDao.observeRecentBookmarks(4),
        activityDao.observeCompletedToday(DateUtils.todayIso()),
        activityDao.observeTotalCompletedChapters(),
        plansRepo.observeCurrentStreak(),
        prefsRepo.preferences,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val planTriple = arr[3] as Triple<ReadingPlanEntity?, Int, Int>
        val prefs = arr[8] as com.cornerstone.bible.core.database.prefs.UserPreferences
        HomeUiState(
            formattedDate = DateUtils.formatEditorialDate(),
            greeting = timeGreeting(),
            dailyVerse = arr[0] as DailyVerse?,
            readingPosition = arr[1] as ReadingPositionEntity?,
            playbackPosition = arr[2] as PlaybackPositionEntity?,
            activePlan = planTriple.first,
            activePlanCompleted = planTriple.second,
            activePlanTotal = planTriple.third,
            recentBookmarks = arr[4] as List<BookmarkEntity>,
            chaptersReadToday = (arr[5] as List<*>).size,
            totalChaptersRead = arr[6] as Int,
            streakDays = arr[7] as Int,
            dailyGoalChapters = prefs.dailyGoalChapters,
            activeTranslationId = prefs.primaryTranslationId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun resumeNarration(pos: PlaybackPositionEntity) {
        narrationEngine.startChapterNarration(
            translationId = pos.translationId,
            bookId = pos.bookId,
            chapterNumber = pos.chapterNumber,
            startVerseNumber = pos.verseNumber,
            resumeCharOffset = pos.charOffset,
        )
    }

    private fun timeGreeting(): String = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
fun HomeScreen(
    onOpenReader: (translationId: String, bookId: String, chapterNumber: Int, verseNumber: Int) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlans: () -> Unit,
    onOpenLibrary: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Editorial Masthead: Date & Minimal Greeting
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = state.formattedDate.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.goldAccent,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = state.greeting,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                CornerstoneMark(
                    size = 34.dp,
                    strokeColor = colors.goldAccent,
                )
            }
        }

        // Quick Bible Search Bar
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSearch)
                    .semantics { contentDescription = "Search scripture" },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Search verses, words, or John 3:16",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Verse of the Day (Editorial Typographic Feature)
        state.dailyVerse?.let { votd ->
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onOpenReader(votd.translationId, votd.bookId, votd.chapterNumber, votd.verseNumber)
                        }
                        .padding(vertical = 4.dp),
                ) {
                    EditorialSectionHeader("Verse of the Day")
                    Spacer(Modifier.height(10.dp))
                    val fontFamily = scriptureFontFamilyFor(votd.languageCode, ScriptureFontChoice.SERIF)
                    val lhMult = scriptLineHeightMultiplier(votd.languageCode)
                    Text(
                        text = "“${votd.text}”",
                        fontFamily = fontFamily,
                        fontSize = 20.sp,
                        lineHeight = (31f * lhMult).sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${votd.bookName} ${votd.chapterNumber}:${votd.verseLabel} · ${votd.translationCode}",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.goldAccent,
                        )
                        Text(
                            text = "Read chapter →",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    EditorialDivider()
                }
            }
        }

        // Continue Reading & Continue Listening
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val readPos = state.readingPosition
                EditorialSectionHeader("Continue")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (readPos != null) {
                                onOpenReader(readPos.translationId, readPos.bookId, readPos.chapterNumber, readPos.verseNumber)
                            } else {
                                onOpenReader(state.activeTranslationId, "JHN", 1, 1)
                            }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (readPos != null) "Continue Reading" else "Begin Reading",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (readPos != null) "${readPos.bookName} ${readPos.chapterNumber}" else "John 1",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.playbackPosition?.let { playPos ->
                    EditorialDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.resumeNarration(playPos)
                                onOpenReader(playPos.translationId, playPos.bookId, playPos.chapterNumber, playPos.verseNumber)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Headphones,
                            contentDescription = null,
                            tint = colors.goldAccent,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Continue Listening",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${playPos.bookName} ${playPos.chapterNumber}:${playPos.verseNumber}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Resume audio",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                EditorialDivider()
            }
        }

        // Daily Reading Goal & Progress (100% Real Local Activity)
        item {
            val goalRatio = (state.chaptersReadToday.toFloat() / state.dailyGoalChapters.coerceAtLeast(1)).coerceIn(0f, 1f)
            Column(modifier = Modifier.fillMaxWidth()) {
                EditorialSectionHeader("Daily Reading Goal", actionLabel = "Plans", onActionClick = onOpenPlans)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.chaptersReadToday} of ${state.dailyGoalChapters} chapters today",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (state.streakDays > 0) "${state.streakDays}-day streak" else "${state.totalChaptersRead} completed total",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.goldAccent,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { goalRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = colors.goldAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }

        // Current Reading Plan
        item {
            val activePlan = state.activePlan
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPlans),
            ) {
                EditorialSectionHeader("Reading Plan")
                Spacer(Modifier.height(4.dp))
                if (activePlan != null) {
                    val pct = if (state.activePlanTotal > 0) {
                        (state.activePlanCompleted * 100) / state.activePlanTotal
                    } else 0
                    Text(activePlan.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${state.activePlanCompleted} of ${state.activePlanTotal} chapters ($pct%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "No active reading plan yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Choose from 30-day New Testament, 90-day, 365-day, Psalms, or Proverbs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(14.dp))
                EditorialDivider()
            }
        }

        // Recent Bookmarks
        if (state.recentBookmarks.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionHeader("Recent Bookmarks", actionLabel = "Library", onActionClick = onOpenLibrary)
                    state.recentBookmarks.forEach { bm ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenReader(bm.translationId, bm.bookId, bm.chapterNumber, bm.verseNumber)
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = "${bm.bookName} ${bm.chapterNumber}:${bm.verseLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.goldAccent,
                            )
                            Text(
                                text = bm.verseTextSnapshot,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
