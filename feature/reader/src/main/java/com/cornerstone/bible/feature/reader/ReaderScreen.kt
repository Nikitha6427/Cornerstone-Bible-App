package com.cornerstone.bible.feature.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.theme.*
import com.cornerstone.bible.core.narration.PlaybackStatus
import com.cornerstone.bible.core.scripture.model.Book
import com.cornerstone.bible.core.scripture.model.Verse
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    initialTranslationId: String? = null,
    initialBookId: String? = null,
    initialChapter: Int? = null,
    initialVerse: Int? = null,
    onImmersiveModeChanged: (Boolean) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalCornerstoneColors.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var showBookSelector by remember { mutableStateOf(false) }
    var showTranslationSheet by remember { mutableStateOf(false) }
    var showTypographySheet by remember { mutableStateOf(false) }
    var showFullAudioPlayer by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var manualScrollPausedFollow by remember { mutableStateOf(false) }

    // Apply deep-link / navigation passage if provided
    LaunchedEffect(initialTranslationId, initialBookId, initialChapter, initialVerse) {
        if (initialBookId != null && initialChapter != null) {
            val tr = initialTranslationId ?: state.prefs.primaryTranslationId
            viewModel.openPassage(tr, initialBookId, initialChapter, initialVerse ?: 1)
        }
    }

    LaunchedEffect(state.isImmersiveMode) {
        onImmersiveModeChanged(state.isImmersiveMode)
    }

    // Scroll to target verse on navigation
    LaunchedEffect(state.targetScrollVerse, state.verses) {
        val target = state.targetScrollVerse ?: return@LaunchedEffect
        val idx = state.verses.indexOfFirst { it.verseNumber >= target }
        if (idx >= 0) {
            listState.scrollToItem(idx + 1)
            viewModel.consumeTargetScroll()
        }
    }

    // Detect manual user drag while narrating to pause auto-follow cleanly
    LaunchedEffect(listState.isScrollInProgress, state.narration.status) {
        if (listState.isScrollInProgress && state.narration.status == PlaybackStatus.PLAYING) {
            manualScrollPausedFollow = true
        }
    }

    // Synchronized auto-scroll to narrated verse when auto-scroll is active
    val isNarrationOnCurrentChapter = state.narration.isActive &&
        state.narration.bookId == state.currentBook?.bookId &&
        state.narration.chapterNumber == state.currentChapter &&
        state.narration.translationId == state.activeTranslation?.id

    LaunchedEffect(state.narration.currentVerseNumber, isNarrationOnCurrentChapter, manualScrollPausedFollow, state.prefs.autoScrollNarration) {
        if (isNarrationOnCurrentChapter && state.prefs.autoScrollNarration && !manualScrollPausedFollow) {
            val idx = state.verses.indexOfFirst { it.verseNumber == state.narration.currentVerseNumber }
            if (idx >= 0) {
                listState.animateScrollToItem((idx + 1).coerceAtLeast(0))
            }
        }
    }

    val activeLang = state.activeTranslation?.languageCode ?: "en"
    val fontFamily = scriptureFontFamilyFor(activeLang, ScriptureFontChoice.fromKey(state.prefs.fontFamily))
    val scriptLh = scriptLineHeightMultiplier(activeLang)
    val lineHeightSp = (state.prefs.fontSizeSp * state.prefs.lineHeightMultiplier * scriptLh).sp

    val readingProgress by remember(listState, state.verses.size) {
        derivedStateOf {
            if (state.verses.isEmpty()) 0f
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                (lastVisible.toFloat() / (state.verses.size + 1).toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    var horizontalSwipeAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(state.currentBook?.bookId, state.currentChapter) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (horizontalSwipeAccum < -140f) {
                            viewModel.nextChapter()
                        } else if (horizontalSwipeAccum > 140f) {
                            viewModel.previousChapter()
                        }
                        horizontalSwipeAccum = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> horizontalSwipeAccum += dragAmount },
                )
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Reader Bar (auto-hides smoothly in immersive mode)
            AnimatedVisibility(
                visible = !state.isImmersiveMode,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
            ) {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    onClick = { showBookSelector = true },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${state.currentBook?.name ?: "John"} ${state.currentChapter}",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Icon(
                                            Icons.Outlined.ArrowDropDown,
                                            contentDescription = "Select book and chapter",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { showTranslationSheet = true },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Text(
                                        text = state.activeTranslation?.code ?: "WEB",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.goldAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = { viewModel.startNarrationFromSelectedOrChapter() }) {
                                Icon(Icons.Outlined.Headphones, contentDescription = "Listen to chapter")
                            }
                            IconButton(onClick = { showTypographySheet = true }) {
                                Icon(Icons.Outlined.TextFields, contentDescription = "Reading appearance")
                            }
                            IconButton(onClick = onOpenSearch) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search scripture")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                    )
                    // Subtle hairline reading progress bar
                    LinearProgressIndicator(
                        progress = { readingProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = colors.goldAccent,
                        trackColor = Color.Transparent,
                    )
                }
            }

            // Scripture Content Area
            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.goldAccent)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = state.prefs.horizontalMarginDp.dp,
                        end = state.prefs.horizontalMarginDp.dp,
                        top = if (state.isImmersiveMode) 48.dp else 18.dp,
                        bottom = 140.dp,
                    ),
                ) {
                    // Chapter Heading
                    item(key = "chapter_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleImmersiveMode() }
                                .padding(bottom = 18.dp),
                        ) {
                            Text(
                                text = (state.currentBook?.name ?: "").uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.goldAccent,
                            )
                            Text(
                                text = "Chapter ${state.currentChapter}",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            if (state.prefs.parallelModeEnabled && state.parallelTranslation != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Parallel: ${state.activeTranslation?.code} + ${state.parallelTranslation?.code}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Verses
                    items(
                        items = state.verses,
                        key = { "${it.translationId}_${it.bookId}_${it.chapterNumber}_${it.verseNumber}_${it.id}" },
                    ) { verse ->
                        val isSelected = verse.verseNumber in state.selectedVerseNumbers
                        val userHighlight = state.highlightsByVerse[verse.verseNumber]
                        val isBookmarked = state.bookmarksByVerse.containsKey(verse.verseNumber)
                        val verseNotes = state.notesByVerse[verse.verseNumber].orEmpty()
                        val isNarratedVerse = isNarrationOnCurrentChapter &&
                            state.narration.currentVerseNumber == verse.verseNumber

                        val permBg = userHighlight?.let {
                            HighlightSwatch.fromKey(it.colorKey).backgroundFor(colors.isDark)
                        } ?: Color.Transparent

                        val rowBg = when {
                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            isNarratedVerse -> colors.narrationVerseHighlight
                            else -> Color.Transparent
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (verse.paragraphBreak) state.prefs.paragraphSpacingDp.dp else 3.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(rowBg)
                                .combinedClickable(
                                    onClick = {
                                        if (state.selectedVerseNumbers.isNotEmpty()) {
                                            viewModel.toggleVerseSelection(verse.verseNumber)
                                        } else {
                                            viewModel.toggleImmersiveMode()
                                        }
                                    },
                                    onLongClick = {
                                        if (state.prefs.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        viewModel.toggleVerseSelection(verse.verseNumber)
                                    },
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .semantics {
                                    contentDescription = "Verse ${verse.verseLabel}. ${verse.text}"
                                },
                        ) {
                            verse.sectionHeading?.let { heading ->
                                Text(
                                    text = heading,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.goldAccent,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                                )
                            }

                            // Build AnnotatedString keeping permanent user highlights independent
                            // from temporary narration word/sentence highlight!
                            val annotated = remember(
                                verse.text,
                                verse.verseLabel,
                                state.prefs.showVerseNumbers,
                                permBg,
                                isNarratedVerse,
                                state.narration.highlightStart,
                                state.narration.highlightEnd,
                                colors.narrationWordHighlight,
                                colors.verseNumberInk,
                            ) {
                                buildAnnotatedString {
                                    if (state.prefs.showVerseNumbers) {
                                        withStyle(
                                            SpanStyle(
                                                color = colors.verseNumberInk,
                                                fontSize = (state.prefs.fontSizeSp * 0.68f).sp,
                                                fontWeight = FontWeight.SemiBold,
                                                baselineShift = BaselineShift.Superscript,
                                            ),
                                        ) {
                                            append("${verse.verseLabel} ")
                                        }
                                    }
                                    val textStartInAnnotated = length
                                    withStyle(SpanStyle(background = permBg)) {
                                        append(verse.text)
                                    }
                                    if (isNarratedVerse) {
                                        val hStart = state.narration.highlightStart.coerceIn(0, verse.text.length)
                                        val hEnd = state.narration.highlightEnd.coerceIn(hStart, verse.text.length)
                                        if (hEnd > hStart) {
                                            addStyle(
                                                style = SpanStyle(background = colors.narrationWordHighlight),
                                                start = textStartInAnnotated + hStart,
                                                end = textStartInAnnotated + hEnd,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    text = annotated,
                                    fontFamily = fontFamily,
                                    fontSize = state.prefs.fontSizeSp.sp,
                                    lineHeight = lineHeightSp,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isBookmarked || verseNotes.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (isBookmarked) {
                                            Icon(
                                                Icons.Outlined.Bookmark,
                                                contentDescription = "Bookmarked",
                                                tint = colors.goldAccent,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        if (verseNotes.isNotEmpty()) {
                                            Icon(
                                                Icons.Outlined.EditNote,
                                                contentDescription = "Has note",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Parallel translation verse inline beneath primary verse
                            if (state.prefs.parallelModeEnabled) {
                                val pVerse = state.parallelVersesByNumber[verse.verseNumber]
                                val pTr = state.parallelTranslation
                                if (pVerse != null && pTr != null) {
                                    val pFont = scriptureFontFamilyFor(pTr.languageCode, ScriptureFontChoice.SERIF)
                                    val pLh = scriptLineHeightMultiplier(pTr.languageCode)
                                    Text(
                                        text = pVerse.text,
                                        fontFamily = pFont,
                                        fontSize = (state.prefs.fontSizeSp * 0.88f).sp,
                                        lineHeight = (state.prefs.fontSizeSp * 0.88f * state.prefs.lineHeightMultiplier * pLh).sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Chapter Footer: Mark Chapter Completed + Previous/Next Chapter Navigation
                    item(key = "chapter_footer") {
                        Spacer(Modifier.height(28.dp))
                        EditorialDivider()
                        Spacer(Modifier.height(16.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.markCurrentChapterCompleted() },
                                enabled = !state.isChapterMarkedComplete,
                            ) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (state.isChapterMarkedComplete) "Chapter Recorded as Read" else "Mark Chapter as Read",
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                TextButton(onClick = { viewModel.previousChapter() }) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = null)
                                    Text("Previous")
                                }
                                TextButton(onClick = { viewModel.nextChapter() }) {
                                    Text("Next")
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Return to Narration floating pill when user manually scrolls away
        AnimatedVisibility(
            visible = isNarrationOnCurrentChapter && manualScrollPausedFollow,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 86.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    manualScrollPausedFollow = false
                    val idx = state.verses.indexOfFirst { it.verseNumber == state.narration.currentVerseNumber }
                    if (idx >= 0) {
                        scope.launch { listState.animateScrollToItem(idx + 1) }
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Return to Narration")
            }
        }

        // Compact bottom audio mini-player
        CompactAudioMiniPlayer(
            state = state.narration,
            onExpand = { showFullAudioPlayer = true },
            onTogglePlayPause = { viewModel.narrationEngine.togglePlayPause() },
            onNextVerse = { viewModel.narrationEngine.nextVerse() },
            onStop = { viewModel.narrationEngine.stop() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (state.isImmersiveMode) 12.dp else 4.dp),
        )

        // Smoothly animated contextual verse action panel when 1+ verses are selected
        AnimatedVisibility(
            visible = state.selectedVerseNumbers.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            VerseActionPanel(
                selectedCount = state.selectedVerseNumbers.size,
                onHighlight = { viewModel.applyHighlight(it) },
                onBookmark = { viewModel.toggleBookmarkSelected() },
                onCopy = {
                    viewModel.selectedVersesFormattedText()?.let { (txt, ref) ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(ref, "$txt — $ref (${state.activeTranslation?.code})"))
                    }
                    viewModel.clearSelection()
                },
                onShareText = {
                    viewModel.selectedVersesFormattedText()?.let { (txt, ref) ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "“$txt”\n— $ref (${state.activeTranslation?.code})")
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Verse"))
                    }
                    viewModel.clearSelection()
                },
                onShareImage = {
                    viewModel.selectedVersesFormattedText()?.let { (txt, ref) ->
                        VerseImageRenderer.shareVerseAsImage(
                            context = context,
                            verseText = txt,
                            reference = ref,
                            translationCode = state.activeTranslation?.code ?: "WEB",
                            darkCard = colors.isDark,
                        )
                    }
                    viewModel.clearSelection()
                },
                onAddNote = { showAddNoteDialog = true },
                onListenHere = { viewModel.startNarrationFromSelectedOrChapter() },
                onCompare = { viewModel.loadComparisonForSelected() },
                onClose = { viewModel.clearSelection() },
            )
        }
    }

    // Book & Chapter Selector Sheet
    if (showBookSelector) {
        BookChapterSelectorSheet(
            books = state.books,
            currentBookId = state.currentBook?.bookId,
            onSelect = { bookId, ch ->
                showBookSelector = false
                viewModel.openPassage(state.activeTranslation?.id ?: "engwebp", bookId, ch, 1)
            },
            onDismiss = { showBookSelector = false },
        )
    }

    // Translation Picker Sheet
    if (showTranslationSheet) {
        ModalBottomSheet(onDismissRequest = { showTranslationSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
            ) {
                Text("Select Translation", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                state.translations.forEach { tr ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showTranslationSheet = false
                                viewModel.switchTranslation(tr.id)
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = tr.id == state.activeTranslation?.id,
                            onClick = {
                                showTranslationSheet = false
                                viewModel.switchTranslation(tr.id)
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${tr.code} · ${tr.englishName}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${tr.name} · ${tr.licenseName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    EditorialDivider()
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Typography & Reading Controls Sheet
    if (showTypographySheet) {
        ModalBottomSheet(onDismissRequest = { showTypographySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Reading Appearance", style = MaterialTheme.typography.headlineSmall)

                // Theme chips
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CornerstoneThemeMode.LIGHT_PARCHMENT to "Parchment",
                        CornerstoneThemeMode.WARM_SEPIA to "Sepia",
                        CornerstoneThemeMode.DARK_FOREST to "Forest",
                        CornerstoneThemeMode.AMOLED_BLACK to "AMOLED",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = state.prefs.themeMode == mode.storageKey,
                            onClick = { viewModel.updatePreferences { it.copy(themeMode = mode.storageKey) } },
                            label = { Text(label) },
                        )
                    }
                }

                // Font family
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScriptureFontChoice.entries.forEach { fc ->
                        FilterChip(
                            selected = state.prefs.fontFamily == fc.key,
                            onClick = { viewModel.updatePreferences { it.copy(fontFamily = fc.key) } },
                            label = { Text(fc.displayName) },
                        )
                    }
                }

                Text("Font Size: ${state.prefs.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.prefs.fontSizeSp,
                    onValueChange = { v -> viewModel.updatePreferences { it.copy(fontSizeSp = v) } },
                    valueRange = 14f..32f,
                )

                Text("Line Height: ${"%.2f".format(state.prefs.lineHeightMultiplier)}×", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.prefs.lineHeightMultiplier,
                    onValueChange = { v -> viewModel.updatePreferences { it.copy(lineHeightMultiplier = v) } },
                    valueRange = 1.3f..2.2f,
                )

                Text("Margins: ${state.prefs.horizontalMarginDp.toInt()} dp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.prefs.horizontalMarginDp,
                    onValueChange = { v -> viewModel.updatePreferences { it.copy(horizontalMarginDp = v) } },
                    valueRange = 12f..40f,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show Verse Numbers", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.prefs.showVerseNumbers,
                        onCheckedChange = { c -> viewModel.updatePreferences { it.copy(showVerseNumbers = c) } },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Parallel Translation", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.prefs.parallelModeEnabled,
                        onCheckedChange = { c -> viewModel.updatePreferences { it.copy(parallelModeEnabled = c) } },
                    )
                }

                if (state.prefs.parallelModeEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.translations.filter { it.id != state.activeTranslation?.id }.forEach { tr ->
                            FilterChip(
                                selected = state.prefs.parallelTranslationId == tr.id,
                                onClick = { viewModel.updatePreferences { it.copy(parallelTranslationId = tr.id) } },
                                label = { Text(tr.code) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Full Audio Player Sheet
    if (showFullAudioPlayer) {
        FullAudioPlayerSheet(
            state = state.narration,
            autoScrollEnabled = state.prefs.autoScrollNarration,
            engine = viewModel.narrationEngine,
            onToggleAutoScroll = { enabled -> viewModel.updatePreferences { it.copy(autoScrollNarration = enabled) } },
            onDismiss = { showFullAudioPlayer = false },
        )
    }

    // Compare Translations Sheet
    if (state.comparisonItems.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { viewModel.clearComparison() }) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text("Compare Translations", style = MaterialTheme.typography.headlineSmall)
                }
                items(state.comparisonItems, key = { it.translation.id }) { item ->
                    val pFont = scriptureFontFamilyFor(item.translation.languageCode, ScriptureFontChoice.SERIF)
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "${item.translation.code} · ${item.bookName} ${state.currentChapter}:${item.verse?.verseLabel ?: ""}",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.goldAccent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.verse?.text ?: "Verse not present in this translation's versification.",
                            fontFamily = pFont,
                            fontSize = 17.sp,
                            lineHeight = (26f * scriptLineHeightMultiplier(item.translation.languageCode)).sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        EditorialDivider()
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    // Add Note Dialog
    if (showAddNoteDialog) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            title = { Text("Add Study Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title (optional)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Reflection or study note") },
                        minLines = 3,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveNoteForSelected(title, body)
                        showAddNoteDialog = false
                    },
                    enabled = body.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun VerseActionPanel(
    selectedCount: Int,
    onHighlight: (String?) -> Unit,
    onBookmark: () -> Unit,
    onCopy: () -> Unit,
    onShareText: () -> Unit,
    onShareImage: () -> Unit,
    onAddNote: () -> Unit,
    onListenHere: () -> Unit,
    onCompare: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$selectedCount verse${if (selectedCount == 1) "" else "s"} selected",
                    style = MaterialTheme.typography.titleSmall,
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                }
            }

            // Highlight Swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HighlightSwatch.entries.forEach { swatch ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatch.indicatorColor)
                            .clickable { onHighlight(swatch.key) }
                            .semantics { contentDescription = "Highlight ${swatch.label}" },
                    )
                }
                OutlinedButton(
                    onClick = { onHighlight(null) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("Clear", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ActionChipButton(Icons.Outlined.BookmarkBorder, "Bookmark", onBookmark)
                ActionChipButton(Icons.Outlined.EditNote, "Note", onAddNote)
                ActionChipButton(Icons.Outlined.Headphones, "Listen", onListenHere)
                ActionChipButton(Icons.Outlined.CompareArrows, "Compare", onCompare)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TextButton(onClick = onCopy) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                TextButton(onClick = onShareText) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Text")
                }
                TextButton(onClick = onShareImage) {
                    Icon(Icons.Outlined.Image, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Verse Image")
                }
            }
        }
    }
}

@Composable
private fun ActionChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookChapterSelectorSheet(
    books: List<Book>,
    currentBookId: String?,
    onSelect: (bookId: String, chapter: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var testamentFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedBook by remember { mutableStateOf<Book?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            if (selectedBook == null) {
                Text("Select Book", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter books...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All (66)", "OT" to "Old Testament", "NT" to "New Testament").forEach { (k, label) ->
                        FilterChip(
                            selected = testamentFilter == k,
                            onClick = { testamentFilter = k },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val filtered = books.filter { b ->
                    (testamentFilter == "ALL" || b.testament == testamentFilter) &&
                        (searchQuery.isBlank() ||
                            b.name.contains(searchQuery, ignoreCase = true) ||
                            b.englishName.contains(searchQuery, ignoreCase = true))
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(filtered, key = { it.bookId }) { book ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedBook = book }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    book.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (book.bookId == currentBookId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                )
                                if (book.name != book.englishName) {
                                    Text(
                                        book.englishName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                "${book.chapterCount} ch",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        EditorialDivider()
                    }
                }
            } else {
                val book = selectedBook!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { selectedBook = null }) { Text("← Books") }
                    Spacer(Modifier.width(8.dp))
                    Text(book.name, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items((1..book.chapterCount).toList()) { ch ->
                        Surface(
                            onClick = { onSelect(book.bookId, ch) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("$ch", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
