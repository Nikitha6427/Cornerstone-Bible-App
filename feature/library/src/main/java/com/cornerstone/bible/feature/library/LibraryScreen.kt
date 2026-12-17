package com.cornerstone.bible.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
import com.cornerstone.bible.core.common.DateUtils
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.dao.StudyDao
import com.cornerstone.bible.core.database.entity.*
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.components.EditorialEmptyState
import com.cornerstone.bible.core.designsystem.theme.HighlightSwatch
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val collections: List<BookmarkCollectionEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val history: List<ReadingHistoryEntity> = emptyList(),
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val studyDao: StudyDao,
    private val activityDao: ReadingActivityDao,
) : ViewModel() {

    val uiState: StateFlow<LibraryUiState> = combine(
        studyDao.observeBookmarks(),
        studyDao.observeCollections(),
        studyDao.observeHighlights(),
        studyDao.observeNotes(),
        activityDao.observeReadingHistory(100),
    ) { b, c, h, n, hist ->
        LibraryUiState(
            bookmarks = b,
            collections = c,
            highlights = h,
            notes = n,
            history = hist,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun deleteBookmark(item: BookmarkEntity) = viewModelScope.launch { studyDao.deleteBookmark(item) }
    fun restoreBookmark(item: BookmarkEntity) = viewModelScope.launch { studyDao.upsertBookmark(item) }
    fun toggleFavorite(item: BookmarkEntity) = viewModelScope.launch {
        studyDao.upsertBookmark(item.copy(isFavorite = !item.isFavorite))
    }

    fun createCollection(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) studyDao.upsertCollection(BookmarkCollectionEntity(name = name.trim()))
    }

    fun deleteHighlight(item: HighlightEntity) = viewModelScope.launch { studyDao.deleteHighlight(item) }
    fun restoreHighlight(item: HighlightEntity) = viewModelScope.launch { studyDao.upsertHighlight(item) }

    fun updateNote(note: NoteEntity, newTitle: String, newBody: String) = viewModelScope.launch {
        studyDao.updateNote(note.copy(title = newTitle.trim(), body = newBody.trim(), updatedAt = System.currentTimeMillis()))
    }

    fun deleteNote(note: NoteEntity) = viewModelScope.launch { studyDao.deleteNote(note) }
    fun restoreNote(note: NoteEntity) = viewModelScope.launch { studyDao.upsertNote(note) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPassage: (translationId: String, bookId: String, chapterNumber: Int, verseNumber: Int) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var colorFilter by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }

    val tabs = listOf("Bookmarks", "Highlights", "Notes", "History")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Library", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { showNewCollectionDialog = true }) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New collection")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    // Bookmarks + Favorites filter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = !favoritesOnly,
                            onClick = { favoritesOnly = false },
                            label = { Text("All (${state.bookmarks.size})") },
                        )
                        FilterChip(
                            selected = favoritesOnly,
                            onClick = { favoritesOnly = true },
                            label = { Text("Favourites") },
                        )
                    }
                    val list = if (favoritesOnly) state.bookmarks.filter { it.isFavorite } else state.bookmarks
                    if (list.isEmpty()) {
                        EditorialEmptyState(
                            title = "No Bookmarks Yet",
                            body = "Long-press any verse in the Bible reader to bookmark passages for study and reflection.",
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                            items(list, key = { it.id }) { bm ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenPassage(bm.translationId, bm.bookId, bm.chapterNumber, bm.verseNumber) }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${bm.bookName} ${bm.chapterNumber}:${bm.verseLabel}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.goldAccent,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(bm.verseTextSnapshot, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    IconButton(onClick = { viewModel.toggleFavorite(bm) }) {
                                        Icon(
                                            if (bm.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                            contentDescription = "Toggle favourite",
                                            tint = if (bm.isFavorite) colors.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = {
                                        viewModel.deleteBookmark(bm)
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar("Bookmark removed", actionLabel = "Undo")
                                            if (res == SnackbarResult.ActionPerformed) viewModel.restoreBookmark(bm)
                                        }
                                    }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete bookmark")
                                    }
                                }
                                EditorialDivider()
                            }
                        }
                    }
                }

                1 -> {
                    // Highlights with Color Filter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = colorFilter == null,
                            onClick = { colorFilter = null },
                            label = { Text("All") },
                        )
                        HighlightSwatch.entries.forEach { sw ->
                            FilterChip(
                                selected = colorFilter == sw.key,
                                onClick = { colorFilter = sw.key },
                                label = { Text(sw.label) },
                            )
                        }
                    }
                    val filtered = if (colorFilter == null) state.highlights else state.highlights.filter { it.colorKey == colorFilter }
                    if (filtered.isEmpty()) {
                        EditorialEmptyState(
                            title = "No Highlights",
                            body = "Long-press a verse in the reader to apply a subtle colour highlight.",
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                            items(filtered, key = { it.id }) { hl ->
                                val sw = HighlightSwatch.fromKey(hl.colorKey)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenPassage(hl.translationId, hl.bookId, hl.chapterNumber, hl.verseNumber) }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp, end = 12.dp)
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(sw.indicatorColor),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${hl.bookName} ${hl.chapterNumber}:${hl.verseLabel}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.goldAccent,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(hl.verseTextSnapshot, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    IconButton(onClick = {
                                        viewModel.deleteHighlight(hl)
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar("Highlight removed", actionLabel = "Undo")
                                            if (res == SnackbarResult.ActionPerformed) viewModel.restoreHighlight(hl)
                                        }
                                    }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete highlight")
                                    }
                                }
                                EditorialDivider()
                            }
                        }
                    }
                }

                2 -> {
                    // Notes with Edit + Undo Delete
                    if (state.notes.isEmpty()) {
                        EditorialEmptyState(
                            title = "No Study Notes",
                            body = "Keep personal reflections offline. Long-press any verse or passage to attach a note.",
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                            items(state.notes, key = { it.id }) { note ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenPassage(note.translationId, note.bookId, note.chapterNumber, note.verseNumber) }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${note.bookName} ${note.chapterNumber}:${note.verseLabel}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.goldAccent,
                                        )
                                        Text(note.title, style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(4.dp))
                                        Text(note.body, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    IconButton(onClick = { editingNote = note }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit note")
                                    }
                                    IconButton(onClick = {
                                        viewModel.deleteNote(note)
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar("Note deleted", actionLabel = "Undo")
                                            if (res == SnackbarResult.ActionPerformed) viewModel.restoreNote(note)
                                        }
                                    }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete note")
                                    }
                                }
                                EditorialDivider()
                            }
                        }
                    }
                }

                3 -> {
                    // Reading History
                    if (state.history.isEmpty()) {
                        EditorialEmptyState(
                            title = "No Reading History Yet",
                            body = "Chapters you finish reading will appear here automatically.",
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                            items(state.history, key = { it.id }) { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenPassage(entry.translationId, entry.bookId, entry.chapterNumber, 1) }
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text("${entry.bookName} ${entry.chapterNumber}", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            DateUtils.formatShortDate(entry.localDateIso),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (entry.isCompleted) {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            contentDescription = "Completed",
                                            tint = colors.goldAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                EditorialDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    editingNote?.let { note ->
        var title by remember(note.id) { mutableStateOf(note.title) }
        var body by remember(note.id) { mutableStateOf(note.body) }
        AlertDialog(
            onDismissRequest = { editingNote = null },
            title = { Text("Edit Study Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") })
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Note") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateNote(note, title, body)
                        editingNote = null
                    },
                    enabled = body.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingNote = null }) { Text("Cancel") }
            },
        )
    }

    if (showNewCollectionDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewCollectionDialog = false },
            title = { Text("New Bookmark Collection") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Collection name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createCollection(name)
                        showNewCollectionDialog = false
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewCollectionDialog = false }) { Text("Cancel") }
            },
        )
    }
}
