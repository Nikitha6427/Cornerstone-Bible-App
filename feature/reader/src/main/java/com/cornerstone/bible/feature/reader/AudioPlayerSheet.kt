package com.cornerstone.bible.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cornerstone.bible.core.designsystem.components.EditorialDivider
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors
import com.cornerstone.bible.core.narration.*

@Composable
fun CompactAudioMiniPlayer(
    state: NarrationState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextVerse: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCornerstoneColors.current
    AnimatedVisibility(
        visible = state.isActive || state.status == PlaybackStatus.VOICE_UNAVAILABLE,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clickable(onClick = onExpand),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column {
                if (state.totalVersesInChapter > 0 && state.isActive) {
                    val progress = (state.currentVerseIndex + 1).toFloat() / state.totalVersesInChapter.toFloat()
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = colors.goldAccent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GraphicEq,
                        contentDescription = null,
                        tint = colors.goldAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (state.status == PlaybackStatus.VOICE_UNAVAILABLE) {
                                "Offline voice required (${state.languageCode.uppercase()})"
                            } else {
                                "${state.bookName} ${state.chapterNumber}:${state.currentVerseLabel} · ${state.translationCode}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (state.status == PlaybackStatus.VOICE_UNAVAILABLE) {
                                "Tap for offline voice setup"
                            } else {
                                "Verse ${state.currentVerseIndex + 1} of ${state.totalVersesInChapter.coerceAtLeast(1)} • ${"%.2f".format(state.speechRate)}×"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (state.isActive) {
                        IconButton(onClick = onTogglePlayPause) {
                            Icon(
                                imageVector = if (state.status == PlaybackStatus.PLAYING) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (state.status == PlaybackStatus.PLAYING) "Pause narration" else "Resume narration",
                            )
                        }
                        IconButton(onClick = onNextVerse) {
                            Icon(Icons.Outlined.SkipNext, contentDescription = "Next verse")
                        }
                    }
                    IconButton(onClick = onStop) {
                        Icon(Icons.Outlined.Close, contentDescription = "Stop narration")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullAudioPlayerSheet(
    state: NarrationState,
    autoScrollEnabled: Boolean,
    engine: OfflineNarrationEngine,
    onToggleAutoScroll: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCornerstoneColors.current
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "${state.translationCode} · OFFLINE NARRATION",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.goldAccent,
                    )
                    Text(
                        text = "${state.bookName} ${state.chapterNumber}",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Return to Reader")
                }
            }

            if (state.status == PlaybackStatus.VOICE_UNAVAILABLE) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Offline Voice Not Installed",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            state.errorMessage
                                ?: "Cornerstone strictly uses offline speech voices and never falls back to online synthesis. Install the offline voice pack for this language in Android Text-to-Speech settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { runCatching { context.startActivity(engine.buildInstallVoiceDataIntent()) } }) {
                            Text("Install Offline Voice Data")
                        }
                    }
                }
            }

            // Current verse display + honest verse-based progress (no fabricated timestamps)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Verse ${state.currentVerseLabel} (${state.currentVerseIndex + 1} of ${state.totalVersesInChapter.coerceAtLeast(1)})",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.goldAccent,
                    )
                    Text(
                        text = state.currentVerseText.ifBlank { "Ready to narrate chapter." },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.syncCapability == SyncCapability.VERSE_FALLBACK) {
                        Text(
                            text = "Sync mode: Verse-level (active speech engine did not emit word-range callbacks)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.totalVersesInChapter > 0) {
                val progress = (state.currentVerseIndex + 1).toFloat() / state.totalVersesInChapter.toFloat()
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = colors.goldAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            // Primary Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { engine.previousChapter() }) {
                    Icon(Icons.Outlined.FastRewind, contentDescription = "Previous chapter")
                }
                IconButton(onClick = { engine.previousVerse() }) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous verse", modifier = Modifier.size(30.dp))
                }
                FilledIconButton(
                    onClick = { engine.togglePlayPause() },
                    modifier = Modifier.size(62.dp),
                ) {
                    Icon(
                        imageVector = if (state.status == PlaybackStatus.PLAYING) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (state.status == PlaybackStatus.PLAYING) "Pause" else "Play",
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = { engine.nextVerse() }) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next verse", modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = { engine.nextChapter() }) {
                    Icon(Icons.Outlined.FastForward, contentDescription = "Next chapter")
                }
            }

            EditorialDivider()

            // Highlight Sync Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Highlight Synchronization", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HighlightSyncMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.highlightMode == mode,
                            onClick = { engine.setHighlightMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }

            // Speed & Pitch
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Speed: ${"%.2f".format(state.speechRate)}×", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = state.speechRate,
                    onValueChange = { engine.setSpeechRate(it) },
                    valueRange = 0.5f..2.0f,
                )
                Text("Pitch: ${"%.2f".format(state.pitch)}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = state.pitch,
                    onValueChange = { engine.setPitch(it) },
                    valueRange = 0.7f..1.4f,
                )
            }

            // Sleep Timer
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = when {
                        state.stopAtEndOfChapter -> "Sleep Timer: End of chapter"
                        state.sleepTimerRemainingMinutes != null -> "Sleep Timer: ${state.sleepTimerRemainingMinutes} min remaining"
                        else -> "Sleep Timer: Off"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "Off", 10 to "10m", 20 to "20m", 30 to "30m").forEach { (mins, label) ->
                        FilterChip(
                            selected = !state.stopAtEndOfChapter && state.sleepTimerRemainingMinutes == mins,
                            onClick = { engine.setSleepTimerMinutes(mins) },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(
                        selected = state.stopAtEndOfChapter,
                        onClick = { engine.setStopAtEndOfChapter(!state.stopAtEndOfChapter) },
                        label = { Text("Chapter") },
                    )
                }
            }

            // Auto-scroll toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-scroll Reader", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Keep the active verse in view while narrating",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = autoScrollEnabled, onCheckedChange = onToggleAutoScroll)
            }

            // Offline Voices for current language
            if (state.availableOfflineVoices.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Installed Offline Voices", style = MaterialTheme.typography.titleSmall)
                    state.availableOfflineVoices.take(4).forEach { v ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { engine.selectVoice(v.name, state.languageCode) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.activeVoiceName == v.name,
                                onClick = { engine.selectVoice(v.name, state.languageCode) },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("${v.displayName} (${v.localeTag})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
