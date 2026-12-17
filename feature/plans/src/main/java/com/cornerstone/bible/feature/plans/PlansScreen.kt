package com.cornerstone.bible.feature.plans

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cornerstone.bible.core.database.entity.ReadingPlanEntity
import com.cornerstone.bible.core.database.entity.ReadingPlanProgressEntity
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.components.EditorialSectionHeader
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlansUiState(
    val plans: List<ReadingPlanEntity> = emptyList(),
    val activePlan: ReadingPlanEntity? = null,
    val activePlanProgress: List<ReadingPlanProgressEntity> = emptyList(),
    val currentStreak: Int = 0,
    val dailyGoalChapters: Int = 2,
    val weeklyActivity: List<DailyActivityBar> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlansViewModel @Inject constructor(
    private val plansRepo: ReadingPlansRepository,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    init {
        viewModelScope.launch { plansRepo.ensureBuiltInPlansSeeded() }
    }

    private val activeProgressFlow = plansRepo.observeActivePlan().flatMapLatest { active ->
        if (active == null) flowOf(emptyList()) else plansRepo.observePlanProgress(active.id)
    }

    val uiState: StateFlow<PlansUiState> = combine(
        plansRepo.observePlans(),
        plansRepo.observeActivePlan(),
        activeProgressFlow,
        plansRepo.observeCurrentStreak(),
        prefsRepo.preferences,
        plansRepo.observeWeeklyActivity(),
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        PlansUiState(
            plans = arr[0] as List<ReadingPlanEntity>,
            activePlan = arr[1] as ReadingPlanEntity?,
            activePlanProgress = arr[2] as List<ReadingPlanProgressEntity>,
            currentStreak = arr[3] as Int,
            dailyGoalChapters = (arr[4] as com.cornerstone.bible.core.database.prefs.UserPreferences).dailyGoalChapters,
            weeklyActivity = arr[5] as List<DailyActivityBar>,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlansUiState())

    fun startPlan(planId: String) = viewModelScope.launch { plansRepo.startPlan(planId) }
    fun togglePause(plan: ReadingPlanEntity) = viewModelScope.launch { plansRepo.togglePausePlan(plan) }
    fun recoverMissedDays(plan: ReadingPlanEntity) = viewModelScope.launch { plansRepo.recoverMissedDays(plan) }
    fun toggleChapter(item: ReadingPlanProgressEntity) = viewModelScope.launch { plansRepo.togglePlanChapterCompleted(item) }
    fun updateDailyGoal(chapters: Int) = viewModelScope.launch {
        prefsRepo.update { it.copy(dailyGoalChapters = chapters.coerceIn(1, 20)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansScreen(
    onBack: () -> Unit,
    onOpenChapter: (bookId: String, chapterNumber: Int) -> Unit,
    viewModel: PlansViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reading Plans", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Active Plan Detail
            state.activePlan?.let { active ->
                val completedCount = state.activePlanProgress.count { it.isCompleted }
                val totalCount = state.activePlanProgress.size.coerceAtLeast(1)
                val fraction = completedCount.toFloat() / totalCount.toFloat()
                val nextDay = state.activePlanProgress.firstOrNull { !it.isCompleted }?.dayNumber ?: active.totalDays
                val todayItems = state.activePlanProgress.filter { it.dayNumber == nextDay }

                item {
                    EditorialSectionHeader("Active Plan")
                    Spacer(Modifier.height(6.dp))
                    Text(active.title, style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (active.isPaused) "Paused • Day $nextDay of ${active.totalDays}" else "Day $nextDay of ${active.totalDays} • $completedCount / $totalCount chapters",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = colors.goldAccent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.togglePause(active) }) {
                            Icon(
                                if (active.isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (active.isPaused) "Resume" else "Pause")
                        }
                        OutlinedButton(onClick = { viewModel.recoverMissedDays(active) }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Catch Up")
                        }
                    }
                }

                item {
                    EditorialSectionHeader("Day $nextDay Readings")
                }

                items(todayItems, key = { "${it.planId}_${it.dayNumber}_${it.bookId}_${it.chapterNumber}" }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChapter(item.bookId, item.chapterNumber) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.toggleChapter(item) }) {
                            Icon(
                                imageVector = if (item.isCompleted) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                contentDescription = if (item.isCompleted) "Completed" else "Mark complete",
                                tint = if (item.isCompleted) colors.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${item.bookId} ${item.chapterNumber}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Tap to read in Bible",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    EditorialDivider()
                }
            }

            // Weekly Activity & Goal
            item {
                EditorialSectionHeader("Weekly Activity & Daily Goal")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    state.weeklyActivity.forEach { bar ->
                        val ratio = (bar.completedChapters.toFloat() / state.dailyGoalChapters.coerceAtLeast(1)).coerceIn(0.08f, 1f)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height((56 * ratio).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (bar.completedChapters >= state.dailyGoalChapters) {
                                            colors.goldAccent
                                        } else if (bar.completedChapters > 0) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                    ),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(bar.dayLetter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Daily Goal: ${state.dailyGoalChapters} chapter${if (state.dailyGoalChapters == 1) "" else "s"} • Streak: ${state.currentStreak}d",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row {
                        TextButton(onClick = { viewModel.updateDailyGoal(state.dailyGoalChapters - 1) }) { Text("−") }
                        TextButton(onClick = { viewModel.updateDailyGoal(state.dailyGoalChapters + 1) }) { Text("+") }
                    }
                }
                EditorialDivider()
            }

            // Available Plans
            item {
                EditorialSectionHeader("Available Plans")
            }

            items(state.plans, key = { it.id }) { plan ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(plan.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                plan.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        if (plan.isActive) {
                            AssistChip(onClick = {}, label = { Text("Active") })
                        } else {
                            FilledTonalButton(onClick = { viewModel.startPlan(plan.id) }) {
                                Text("Start")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EditorialDivider()
                }
            }
        }
    }
}
