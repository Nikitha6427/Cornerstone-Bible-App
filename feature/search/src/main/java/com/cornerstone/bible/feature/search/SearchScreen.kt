package com.cornerstone.bible.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.entity.SearchHistoryEntity
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.components.EditorialEmptyState
import com.cornerstone.bible.core.designsystem.components.EditorialSectionHeader
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import com.cornerstone.bible.core.scripture.ScriptureRepository
import com.cornerstone.bible.core.scripture.model.ScriptureSearchResult
import com.cornerstone.bible.core.scripture.model.Translation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val translations: List<Translation> = emptyList(),
    val selectedTranslationId: String? = null,
    val selectedTestament: String? = null, // null = All, "OT", "NT"
    val results: List<ScriptureSearchResult> = emptyList(),
    val history: List<SearchHistoryEntity> = emptyList(),
    val lastLatencyMs: Long? = null,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val scriptureRepo: ScriptureRepository,
    private val activityDao: ReadingActivityDao,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val translations = scriptureRepo.getTranslations()
            val activeTr = prefsRepo.current().primaryTranslationId
            _state.update { it.copy(translations = translations, selectedTranslationId = activeTr) }
        }
        viewModelScope.launch {
            activityDao.observeSearchHistory().collect { h ->
                _state.update { it.copy(history = h) }
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _state.update { it.copy(query = newQuery) }
        triggerSearch(saveHistory = false)
    }

    fun submitQuery(query: String) {
        _state.update { it.copy(query = query) }
        triggerSearch(saveHistory = true)
    }

    fun selectTranslation(translationId: String?) {
        _state.update { it.copy(selectedTranslationId = translationId) }
        triggerSearch(saveHistory = false)
    }

    fun selectTestament(testament: String?) {
        _state.update { it.copy(selectedTestament = testament) }
        triggerSearch(saveHistory = false)
    }

    fun deleteHistoryItem(query: String) = viewModelScope.launch {
        activityDao.deleteSearchQuery(query)
    }

    fun clearHistory() = viewModelScope.launch {
        activityDao.clearSearchHistory()
    }

    private fun triggerSearch(saveHistory: Boolean) {
        searchJob?.cancel()
        val q = _state.value.query.trim()
        if (q.isEmpty()) {
            _state.update { it.copy(results = emptyList(), isSearching = false, lastLatencyMs = null) }
            return
        }
        searchJob = viewModelScope.launch {
            if (!saveHistory) delay(220L) // Cancel obsolete queries while typing
            _state.update { it.copy(isSearching = true) }
            val start = System.currentTimeMillis()
            val s = _state.value
            val hits = scriptureRepo.search(
                rawQuery = q,
                translationId = s.selectedTranslationId,
                testament = s.selectedTestament,
                limit = 80,
            )
            val elapsed = System.currentTimeMillis() - start
            _state.update { it.copy(results = hits, isSearching = false, lastLatencyMs = elapsed) }
            if (saveHistory || q.length >= 3) {
                activityDao.upsertSearchQuery(SearchHistoryEntity(query = q))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenResult: (translationId: String, bookId: String, chapterNumber: Int, verseNumber: Int) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChange,
                        placeholder = { Text("Search scripture or John 3:16") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onQueryChange("") }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                    )
                },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Translation & Testament Filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedTranslationId == null,
                    onClick = { viewModel.selectTranslation(null) },
                    label = { Text("All Translations") },
                )
                state.translations.forEach { tr ->
                    FilterChip(
                        selected = state.selectedTranslationId == tr.id,
                        onClick = { viewModel.selectTranslation(tr.id) },
                        label = { Text(tr.code) },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(null to "Whole Bible", "OT" to "Old Testament", "NT" to "New Testament").forEach { (k, label) ->
                    FilterChip(
                        selected = state.selectedTestament == k,
                        onClick = { viewModel.selectTestament(k) },
                        label = { Text(label) },
                    )
                }
            }

            if (state.isSearching) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.goldAccent,
                )
            }

            if (state.query.isBlank()) {
                if (state.history.isEmpty()) {
                    EditorialEmptyState(
                        title = "Offline Scripture Search",
                        body = "Search by exact word, phrase, partial word, or Bible reference across English, Tamil, Hindi, Telugu, Malayalam, and Kannada.",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        item {
                            EditorialSectionHeader(
                                title = "Recent Searches",
                                actionLabel = "Clear",
                                onActionClick = viewModel::clearHistory,
                            )
                        }
                        items(state.history, key = { it.query }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.submitQuery(item.query) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(item.query, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteHistoryItem(item.query) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            }
                            EditorialDivider()
                        }
                    }
                }
            } else if (!state.isSearching && state.results.isEmpty()) {
                EditorialEmptyState(
                    title = "No Matching Verses",
                    body = "Try another word, a shorter phrase, or switch the translation filter.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            text = "${state.results.size} result${if (state.results.size == 1) "" else "s"}" +
                                (state.lastLatencyMs?.let { " · ${it} ms offline" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(
                        items = state.results,
                        key = { "${it.translationId}_${it.bookId}_${it.chapterNumber}_${it.verseNumber}" },
                    ) { hit ->
                        val highlightedText = remember(hit.text, state.query, colors.narrationWordHighlight) {
                            buildHighlightedSnippet(hit.text, state.query, colors.narrationWordHighlight)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenResult(hit.translationId, hit.bookId, hit.chapterNumber, hit.verseNumber)
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${hit.bookName} ${hit.chapterNumber}:${hit.verseLabel}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.goldAccent,
                                )
                                Text(
                                    text = if (hit.isReferenceMatch) "${hit.translationCode} · Ref" else hit.translationCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = highlightedText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(10.dp))
                            EditorialDivider()
                        }
                    }
                }
            }
        }
    }
}

private fun buildHighlightedSnippet(
    text: String,
    query: String,
    highlightColor: androidx.compose.ui.graphics.Color,
) = buildAnnotatedString {
    append(text)
    val cleanQuery = query.trim().removeSurrounding("\"")
    if (cleanQuery.length < 2) return@buildAnnotatedString
    val lowerText = text.lowercase()
    val terms = cleanQuery.split(Regex("\\s+")).filter { it.length >= 2 }
    for (term in terms) {
        val lowerTerm = term.lowercase()
        var idx = lowerText.indexOf(lowerTerm)
        while (idx >= 0) {
            addStyle(
                SpanStyle(background = highlightColor, fontWeight = FontWeight.SemiBold),
                start = idx,
                end = (idx + lowerTerm.length).coerceAtMost(text.length),
            )
            idx = lowerText.indexOf(lowerTerm, idx + lowerTerm.length)
        }
    }
}
