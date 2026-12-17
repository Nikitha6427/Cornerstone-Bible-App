package com.cornerstone.bible.feature.settings

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cornerstone.bible.core.database.backup.BackupManager
import com.cornerstone.bible.core.database.backup.BackupValidationResult
import com.cornerstone.bible.core.database.dao.PlansAndNotificationsDao
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.dao.StudyDao
import com.cornerstone.bible.core.database.entity.NotificationSettingsEntity
import com.cornerstone.bible.core.database.prefs.UserPreferences
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.components.EditorialSectionHeader
import com.cornerstone.bible.core.designsystem.theme.CornerstoneThemeMode
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import com.cornerstone.bible.core.narration.OfflineNarrationEngine
import com.cornerstone.bible.core.scripture.ScriptureRepository
import com.cornerstone.bible.core.scripture.model.Translation
import com.cornerstone.bible.feature.plans.ReadingPlansRepository
import com.cornerstone.bible.feature.settings.notifications.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileSettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val translations: List<Translation> = emptyList(),
    val notificationSettings: List<NotificationSettingsEntity> = emptyList(),
    val streakDays: Int = 0,
    val totalChaptersRead: Int = 0,
    val bookmarkCount: Int = 0,
    val highlightCount: Int = 0,
    val noteCount: Int = 0,
    val statusMessage: String? = null,
)

@HiltViewModel
class ProfileSettingsViewModel @Inject constructor(
    private val prefsRepo: UserPreferencesRepository,
    private val scriptureRepo: ScriptureRepository,
    private val studyDao: StudyDao,
    private val activityDao: ReadingActivityDao,
    private val plansDao: PlansAndNotificationsDao,
    private val plansRepo: ReadingPlansRepository,
    private val backupManager: BackupManager,
    private val reminderScheduler: ReminderScheduler,
    val narrationEngine: OfflineNarrationEngine,
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _translations = MutableStateFlow<List<Translation>>(emptyList())

    init {
        viewModelScope.launch {
            plansRepo.ensureBuiltInPlansSeeded()
            _translations.value = scriptureRepo.getTranslations()
        }
    }

    val uiState: StateFlow<ProfileSettingsUiState> = combine(
        prefsRepo.preferences,
        _translations,
        plansDao.observeNotificationSettings(),
        plansRepo.observeCurrentStreak(),
        activityDao.observeTotalCompletedChapters(),
        studyDao.observeBookmarks(),
        studyDao.observeHighlights(),
        studyDao.observeNotes(),
        _statusMessage,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        ProfileSettingsUiState(
            prefs = arr[0] as UserPreferences,
            translations = arr[1] as List<Translation>,
            notificationSettings = arr[2] as List<NotificationSettingsEntity>,
            streakDays = arr[3] as Int,
            totalChaptersRead = arr[4] as Int,
            bookmarkCount = (arr[5] as List<*>).size,
            highlightCount = (arr[6] as List<*>).size,
            noteCount = (arr[7] as List<*>).size,
            statusMessage = arr[8] as String?,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileSettingsUiState())

    fun updatePrefs(transform: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { prefsRepo.update(transform) }
    }

    fun setUiLanguage(langTag: String) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(uiLanguageTag = langTag) }
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
        }
    }

    fun toggleNotification(setting: NotificationSettingsEntity, enabled: Boolean) {
        viewModelScope.launch {
            val updated = setting.copy(enabled = enabled)
            plansDao.upsertNotificationSetting(updated)
            reminderScheduler.syncSetting(updated)
        }
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = backupManager.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Could not open destination file")
            }.onSuccess {
                _statusMessage.value = "Local backup exported successfully."
            }.onFailure { err ->
                _statusMessage.value = "Export failed: ${err.message}"
            }
        }
    }

    fun importBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read selected file")
                when (val result = backupManager.validateBackupJson(raw)) {
                    is BackupValidationResult.Invalid -> error(result.reason)
                    is BackupValidationResult.Valid -> backupManager.restoreFromValidated(result.payload)
                }
            }.onSuccess {
                _statusMessage.value = "Backup validated and restored."
            }.onFailure { err ->
                _statusMessage.value = "Restore rejected: ${err.message}"
            }
        }
    }

    fun importLocalUsfm(context: Context, uri: Uri) {
        viewModelScope.launch {
            val res = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    scriptureRepo.importLocalUsfm(
                        translationCode = "LOCAL",
                        title = "Imported Local Translation",
                        languageCode = "en",
                        licenseName = "User-supplied local USFM file",
                        inputStream = stream,
                    ).getOrThrow()
                } ?: error("Unable to read USFM file")
            }
            res.onSuccess { count ->
                _translations.value = scriptureRepo.getTranslations()
                _statusMessage.value = "Imported $count verses into local library."
            }.onFailure { err ->
                _statusMessage.value = "USFM import failed: ${err.message}"
            }
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSettingsScreen(
    onOpenPlans: () -> Unit,
    viewModel: ProfileSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showLicensesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportBackup(context, uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importBackup(context, uri) }

    val importUsfmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importLocalUsfm(context, uri) }

    val uiLanguages = listOf(
        "en" to "English",
        "ta" to "தமிழ் (Tamil)",
        "hi" to "हिन्दी (Hindi)",
        "te" to "తెలుగు (Telugu)",
        "ml" to "മലയാളം (Malayalam)",
        "kn" to "ಕನ್ನಡ (Kannada)",
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profile & Settings", style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Local Reading Activity Summary (100% On-Device, No Online Account)
            item {
                EditorialSectionHeader("Local Reading Activity", actionLabel = "Plans", onActionClick = onOpenPlans)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatColumn("Chapters Read", "${state.totalChaptersRead}")
                    StatColumn("Streak", "${state.streakDays}d")
                    StatColumn("Bookmarks", "${state.bookmarkCount}")
                    StatColumn("Notes", "${state.noteCount}")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "All reading history, notes, bookmarks, and preferences stay privately on your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                EditorialDivider()
            }

            // Theme & Accessibility
            item {
                EditorialSectionHeader("Theme & Accessibility")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CornerstoneThemeMode.LIGHT_PARCHMENT to "Parchment",
                        CornerstoneThemeMode.WARM_SEPIA to "Sepia",
                        CornerstoneThemeMode.DARK_FOREST to "Forest",
                        CornerstoneThemeMode.AMOLED_BLACK to "AMOLED",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = state.prefs.themeMode == mode.storageKey,
                            onClick = { viewModel.updatePrefs { it.copy(themeMode = mode.storageKey) } },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "High-Contrast Reading Mode",
                    subtitle = "Stronger text contrast and border clarity",
                    checked = state.prefs.highContrast,
                    onCheckedChange = { v -> viewModel.updatePrefs { it.copy(highContrast = v) } },
                )
                SettingToggleRow(
                    title = "Reduced Motion",
                    subtitle = "Minimize transitions and motion effects",
                    checked = state.prefs.reducedMotion,
                    onCheckedChange = { v -> viewModel.updatePrefs { it.copy(reducedMotion = v) } },
                )
                SettingToggleRow(
                    title = "Subtle Haptic Feedback",
                    subtitle = "Gentle tactile response on verse selection",
                    checked = state.prefs.hapticFeedbackEnabled,
                    onCheckedChange = { v -> viewModel.updatePrefs { it.copy(hapticFeedbackEnabled = v) } },
                )
                EditorialDivider()
            }

            // Independent Interface Language vs Scripture Language
            item {
                EditorialSectionHeader("Interface Language")
                Text(
                    text = "Change app menus independently of your active Bible translation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column {
                    uiLanguages.forEach { (tag, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setUiLanguage(tag) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.prefs.uiLanguageTag == tag,
                                onClick = { viewModel.setUiLanguage(tag) },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                EditorialDivider()
            }

            // Offline Audio Narration Settings
            item {
                EditorialSectionHeader("Offline Audio Narration")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Cornerstone uses installed offline Android Text-to-Speech voices only and never routes scripture to online cloud voices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(viewModel.narrationEngine.buildInstallVoiceDataIntent()) }
                    },
                ) {
                    Icon(Icons.Outlined.RecordVoiceOver, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Manage Offline Speech Voices")
                }
                Spacer(Modifier.height(10.dp))
                EditorialDivider()
            }

            // Local WorkManager Notifications
            item {
                EditorialSectionHeader("Local Reminders")
                Text(
                    text = "Scheduled locally with WorkManager (no push servers). Android battery optimization may shift exact delivery times.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                state.notificationSettings.forEach { setting ->
                    val label = when (setting.type) {
                        "VOTD" -> "Verse of the Day (${"%02d:%02d".format(setting.hour, setting.minute)})"
                        "MORNING" -> "Morning Reading (${"%02d:%02d".format(setting.hour, setting.minute)})"
                        "EVENING" -> "Evening Reading (${"%02d:%02d".format(setting.hour, setting.minute)})"
                        "PLAN" -> "Reading Plan Reminder (${"%02d:%02d".format(setting.hour, setting.minute)})"
                        else -> "Reading Streak Reminder (${"%02d:%02d".format(setting.hour, setting.minute)})"
                    }
                    SettingToggleRow(
                        title = label,
                        subtitle = "Quiet hours: ${setting.quietStartHour}:00 – ${setting.quietEndHour}:00",
                        checked = setting.enabled,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.toggleNotification(setting, enabled)
                        },
                    )
                }
                EditorialDivider()
            }

            // Offline Backup, Restore & Local Translation Import (SAF)
            item {
                EditorialSectionHeader("Backup, Restore & Local Imports")
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportBackupLauncher.launch("cornerstone_backup.json") },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.UploadFile, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Export Local Study Backup (JSON)")
                    }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restore Validated Backup")
                    }
                    OutlinedButton(
                        onClick = { importUsfmLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.LibraryAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import Local USFM Translation")
                    }
                }
                Spacer(Modifier.height(10.dp))
                EditorialDivider()
            }

            // Licences & Attributions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLicensesDialog = true }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Scripture Licences & Attributions", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${state.translations.size} verified offline translations + OFL Noto fonts",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.goldAccent)
                }
            }
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Licences & Attributions") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.translations.size) { idx ->
                        val tr = state.translations[idx]
                        Column {
                            Text("${tr.englishName} (${tr.code})", style = MaterialTheme.typography.titleSmall)
                            Text("Licence: ${tr.licenseName}", style = MaterialTheme.typography.bodySmall)
                            Text(tr.copyright, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(tr.sourceUrl, style = MaterialTheme.typography.labelSmall, color = colors.goldAccent)
                        }
                    }
                    item {
                        EditorialDivider()
                        Spacer(Modifier.height(6.dp))
                        Text("Typography: Noto Serif & Noto Sans (SIL Open Font License 1.1).", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = LocalCornerstoneColors.current.goldAccent)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
