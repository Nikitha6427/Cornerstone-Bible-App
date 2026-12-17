package com.cornerstone.bible.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.dao.StudyDao
import com.cornerstone.bible.core.database.entity.*
import com.cornerstone.bible.core.database.prefs.UserPreferences
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.narration.HighlightSyncMode
import com.cornerstone.bible.core.narration.NarrationState
import com.cornerstone.bible.core.narration.OfflineNarrationEngine
import com.cornerstone.bible.core.scripture.ScriptureRepository
import com.cornerstone.bible.core.scripture.model.*
import com.cornerstone.bible.feature.plans.ReadingPlansRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReaderUiState(
    val isLoading: Boolean = true,
    val translations: List<Translation> = emptyList(),
    val activeTranslation: Translation? = null,
    val parallelTranslation: Translation? = null,
    val books: List<Book> = emptyList(),
    val currentBook: Book? = null,
    val currentChapter: Int = 1,
    val totalChaptersInBook: Int = 1,
    val verses: List<Verse> = emptyList(),
    val parallelVersesByNumber: Map<Int, Verse> = emptyMap(),
    val highlightsByVerse: Map<Int, HighlightEntity> = emptyMap(),
    val bookmarksByVerse: Map<Int, BookmarkEntity> = emptyMap(),
    val notesByVerse: Map<Int, List<NoteEntity>> = emptyMap(),
    val selectedVerseNumbers: Set<Int> = emptySet(),
    val targetScrollVerse: Int? = null,
    val isImmersiveMode: Boolean = false,
    val isChapterMarkedComplete: Boolean = false,
    val comparisonItems: List<VerseComparisonItem> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
    val narration: NarrationState = NarrationState(),
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val scriptureRepo: ScriptureRepository,
    private val studyDao: StudyDao,
    private val activityDao: ReadingActivityDao,
    private val prefsRepo: UserPreferencesRepository,
    private val plansRepo: ReadingPlansRepository,
    val narrationEngine: OfflineNarrationEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _state.asStateFlow()

    private var chapterAnnotationJob: Job? = null
    private var chapterOpenedAtMillis: Long = System.currentTimeMillis()
    private var initialized = false

    init {
        viewModelScope.launch {
            prefsRepo.preferences.collect { prefs ->
                _state.update { it.copy(prefs = prefs) }
                if (initialized && _state.value.currentBook != null) {
                    loadParallelIfNeeded(prefs)
                }
            }
        }
        viewModelScope.launch {
            narrationEngine.state.collect { nState ->
                _state.update { it.copy(narration = nState) }
            }
        }
        viewModelScope.launch {
            val saved = activityDao.getReadingPosition()
            val prefs = prefsRepo.current()
            val trId = saved?.translationId ?: prefs.primaryTranslationId
            val bookId = saved?.bookId ?: "JHN"
            val chapter = saved?.chapterNumber ?: 1
            val verse = saved?.verseNumber ?: 1
            openPassage(trId, bookId, chapter, verse)
            initialized = true
        }
    }

    fun openPassage(
        translationId: String,
        bookId: String,
        chapterNumber: Int,
        verseNumber: Int = 1,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, selectedVerseNumbers = emptySet()) }
            val translations = scriptureRepo.getTranslations()
            val activeTr = translations.firstOrNull { it.id == translationId }
                ?: translations.firstOrNull()
            val resolvedTrId = activeTr?.id ?: "engwebp"
            val books = scriptureRepo.getBooks(resolvedTrId)
            val book = books.firstOrNull { it.bookId == bookId } ?: books.firstOrNull()
            val resolvedBookId = book?.bookId ?: "JHN"
            val maxChapters = book?.chapterCount ?: 1
            val safeChapter = chapterNumber.coerceIn(1, maxChapters)
            val verses = scriptureRepo.getChapterVerses(resolvedTrId, resolvedBookId, safeChapter)

            chapterOpenedAtMillis = System.currentTimeMillis()
            val prefs = prefsRepo.current()
            if (prefs.primaryTranslationId != resolvedTrId) {
                prefsRepo.update { it.copy(primaryTranslationId = resolvedTrId) }
            }

            _state.update {
                it.copy(
                    isLoading = false,
                    translations = translations,
                    activeTranslation = activeTr,
                    books = books,
                    currentBook = book,
                    currentChapter = safeChapter,
                    totalChaptersInBook = maxChapters,
                    verses = verses,
                    targetScrollVerse = verseNumber.takeIf { v -> v > 1 },
                    isChapterMarkedComplete = false,
                )
            }

            loadParallelIfNeeded(prefsRepo.current())
            observeAnnotations(resolvedTrId, resolvedBookId, safeChapter)

            activityDao.saveReadingPosition(
                ReadingPositionEntity(
                    translationId = resolvedTrId,
                    bookId = resolvedBookId,
                    bookName = book?.name ?: resolvedBookId,
                    chapterNumber = safeChapter,
                    verseNumber = verseNumber,
                ),
            )
        }
    }

    private fun observeAnnotations(translationId: String, bookId: String, chapterNumber: Int) {
        chapterAnnotationJob?.cancel()
        chapterAnnotationJob = viewModelScope.launch {
            combine(
                studyDao.observeChapterHighlights(translationId, bookId, chapterNumber),
                studyDao.observeChapterBookmarks(translationId, bookId, chapterNumber),
                studyDao.observeChapterNotes(translationId, bookId, chapterNumber),
            ) { hl, bm, notes ->
                Triple(
                    hl.associateBy { it.verseNumber },
                    bm.associateBy { it.verseNumber },
                    notes.groupBy { it.verseNumber },
                )
            }.collect { (hlMap, bmMap, noteMap) ->
                _state.update {
                    it.copy(
                        highlightsByVerse = hlMap,
                        bookmarksByVerse = bmMap,
                        notesByVerse = noteMap,
                    )
                }
            }
        }
    }

    private suspend fun loadParallelIfNeeded(prefs: UserPreferences) {
        val s = _state.value
        val bookId = s.currentBook?.bookId ?: return
        if (!prefs.parallelModeEnabled) {
            _state.update { it.copy(parallelTranslation = null, parallelVersesByNumber = emptyMap()) }
            return
        }
        val parallelTr = s.translations.firstOrNull { it.id == prefs.parallelTranslationId }
            ?: s.translations.firstOrNull { it.id != s.activeTranslation?.id }
            ?: return
        val pVerses = scriptureRepo.getChapterVerses(parallelTr.id, bookId, s.currentChapter)
        _state.update {
            it.copy(
                parallelTranslation = parallelTr,
                parallelVersesByNumber = pVerses.associateBy { v -> v.verseNumber },
            )
        }
    }

    fun switchTranslation(newTranslationId: String) {
        val s = _state.value
        val bookId = s.currentBook?.bookId ?: "JHN"
        openPassage(newTranslationId, bookId, s.currentChapter, 1)
    }

    fun nextChapter() {
        val s = _state.value
        val book = s.currentBook ?: return
        val trId = s.activeTranslation?.id ?: return
        if (s.currentChapter < book.chapterCount) {
            openPassage(trId, book.bookId, s.currentChapter + 1, 1)
        } else {
            val idx = s.books.indexOfFirst { it.bookId == book.bookId }
            if (idx >= 0 && idx + 1 < s.books.size) {
                openPassage(trId, s.books[idx + 1].bookId, 1, 1)
            }
        }
    }

    fun previousChapter() {
        val s = _state.value
        val book = s.currentBook ?: return
        val trId = s.activeTranslation?.id ?: return
        if (s.currentChapter > 1) {
            openPassage(trId, book.bookId, s.currentChapter - 1, 1)
        } else {
            val idx = s.books.indexOfFirst { it.bookId == book.bookId }
            if (idx > 0) {
                val prevBook = s.books[idx - 1]
                openPassage(trId, prevBook.bookId, prevBook.chapterCount, 1)
            }
        }
    }

    fun toggleImmersiveMode() {
        _state.update { it.copy(isImmersiveMode = !it.isImmersiveMode) }
    }

    fun consumeTargetScroll() {
        _state.update { it.copy(targetScrollVerse = null) }
    }

    fun toggleVerseSelection(verseNumber: Int) {
        _state.update { s ->
            val current = s.selectedVerseNumbers
            val next = if (verseNumber in current) current - verseNumber else current + verseNumber
            s.copy(selectedVerseNumbers = next)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedVerseNumbers = emptySet()) }
    }

    fun applyHighlight(colorKey: String?) {
        val s = _state.value
        val trId = s.activeTranslation?.id ?: return
        val book = s.currentBook ?: return
        val selected = s.verses.filter { it.verseNumber in s.selectedVerseNumbers }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            selected.forEach { v ->
                if (colorKey == null) {
                    studyDao.deleteHighlightAt(trId, book.bookId, s.currentChapter, v.verseNumber)
                } else {
                    studyDao.upsertHighlight(
                        HighlightEntity(
                            translationId = trId,
                            bookId = book.bookId,
                            bookName = book.name,
                            chapterNumber = s.currentChapter,
                            verseNumber = v.verseNumber,
                            verseLabel = v.verseLabel,
                            verseTextSnapshot = v.text,
                            colorKey = colorKey,
                        ),
                    )
                }
            }
            clearSelection()
        }
    }

    fun toggleBookmarkSelected() {
        val s = _state.value
        val trId = s.activeTranslation?.id ?: return
        val book = s.currentBook ?: return
        val selected = s.verses.filter { it.verseNumber in s.selectedVerseNumbers }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            selected.forEach { v ->
                val existing = s.bookmarksByVerse[v.verseNumber]
                if (existing != null) {
                    studyDao.deleteBookmark(existing)
                } else {
                    studyDao.upsertBookmark(
                        BookmarkEntity(
                            translationId = trId,
                            bookId = book.bookId,
                            bookName = book.name,
                            chapterNumber = s.currentChapter,
                            verseNumber = v.verseNumber,
                            verseLabel = v.verseLabel,
                            verseTextSnapshot = v.text,
                        ),
                    )
                }
            }
            clearSelection()
        }
    }

    fun saveNoteForSelected(title: String, body: String) {
        val s = _state.value
        val trId = s.activeTranslation?.id ?: return
        val book = s.currentBook ?: return
        val selected = s.verses.filter { it.verseNumber in s.selectedVerseNumbers }.sortedBy { it.verseNumber }
        if (selected.isEmpty() || body.isBlank()) return

        val first = selected.first()
        val last = selected.last()
        val label = if (first.verseNumber == last.verseNumber) first.verseLabel else "${first.verseLabel}-${last.verseLabel}"

        viewModelScope.launch {
            studyDao.upsertNote(
                NoteEntity(
                    translationId = trId,
                    bookId = book.bookId,
                    bookName = book.name,
                    chapterNumber = s.currentChapter,
                    verseNumber = first.verseNumber,
                    verseEndNumber = last.verseNumber,
                    verseLabel = label,
                    title = title.trim().ifBlank { "${book.name} ${s.currentChapter}:$label" },
                    body = body.trim(),
                ),
            )
            clearSelection()
        }
    }

    fun loadComparisonForSelected() {
        val s = _state.value
        val bookId = s.currentBook?.bookId ?: return
        val verseNum = s.selectedVerseNumbers.minOrNull() ?: return
        viewModelScope.launch {
            val items = scriptureRepo.compareVerseAcrossTranslations(bookId, s.currentChapter, verseNum)
            _state.update { it.copy(comparisonItems = items) }
        }
    }

    fun clearComparison() {
        _state.update { it.copy(comparisonItems = emptyList()) }
    }

    fun startNarrationFromSelectedOrChapter() {
        val s = _state.value
        val trId = s.activeTranslation?.id ?: return
        val bookId = s.currentBook?.bookId ?: return
        val startVerse = s.selectedVerseNumbers.minOrNull() ?: 1
        narrationEngine.startChapterNarration(trId, bookId, s.currentChapter, startVerse, 0)
        clearSelection()
    }

    fun markCurrentChapterCompleted() {
        val s = _state.value
        val trId = s.activeTranslation?.id ?: return
        val book = s.currentBook ?: return
        val elapsedSec = ((System.currentTimeMillis() - chapterOpenedAtMillis) / 1000L).toInt().coerceAtLeast(1)
        viewModelScope.launch {
            plansRepo.recordChapterCompleted(trId, book.bookId, book.name, s.currentChapter, elapsedSec)
            _state.update { it.copy(isChapterMarkedComplete = true) }
        }
    }

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { prefsRepo.update(transform) }
    }

    fun setNarrationHighlightMode(mode: HighlightSyncMode) {
        narrationEngine.setHighlightMode(mode)
    }

    fun selectedVersesFormattedText(): Pair<String, String>? {
        val s = _state.value
        val book = s.currentBook ?: return null
        val selected = s.verses.filter { it.verseNumber in s.selectedVerseNumbers }.sortedBy { it.verseNumber }
        if (selected.isEmpty()) return null
        val ref = if (selected.size == 1) {
            "${book.name} ${s.currentChapter}:${selected.first().verseLabel}"
        } else {
            "${book.name} ${s.currentChapter}:${selected.first().verseLabel}-${selected.last().verseLabel}"
        }
        val text = selected.joinToString(" ") { it.text }
        return text to ref
    }
}
