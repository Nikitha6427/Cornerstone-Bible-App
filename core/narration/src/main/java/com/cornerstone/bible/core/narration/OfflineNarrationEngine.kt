package com.cornerstone.bible.core.narration

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.cornerstone.bible.core.common.UnicodeTextSegmenter
import com.cornerstone.bible.core.database.dao.ReadingActivityDao
import com.cornerstone.bible.core.database.entity.PlaybackPositionEntity
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.scripture.ScriptureRepository
import com.cornerstone.bible.core.scripture.model.Verse
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-only Android TextToSpeech narration engine with:
 * - Strict offline voice selection (never falls back silently to cloud/network voices)
 * - Reliable pause/resume via Unicode-safe word boundary offset tracking
 * - Real UtteranceProgressListener.onRangeStart synchronized word/sentence/verse highlighting
 * - Explicit fallback reporting when the active speech engine lacks range callbacks
 * - Monotonic utterance token guard against stale callbacks and rapid seeking
 */
@Singleton
class OfflineNarrationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scriptureRepo: ScriptureRepository,
    private val activityDao: ReadingActivityDao,
    private val prefsRepo: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(NarrationState())
    val state: StateFlow<NarrationState> = _state.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ttsReady = false

    private var chapterVerses: List<Verse> = emptyList()
    private val sessionCounter = AtomicLong(0L)
    @Volatile
    private var activeUtteranceId: String = ""
    @Volatile
    private var currentUtteranceBaseOffset: Int = 0
    @Volatile
    private var lastObservedCharOffset: Int = 0
    @Volatile
    private var receivedRangeCallbackForCurrentUtterance: Boolean = false

    private var sleepTimerJob: Job? = null
    private var pendingStartRequest: (() -> Unit)? = null

    fun ensureInitialized(onReady: (() -> Unit)? = null) {
        if (ttsReady && tts != null) {
            onReady?.invoke()
            return
        }
        if (onReady != null) pendingStartRequest = onReady
        if (tts != null) return

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                attachProgressListener()
                refreshOfflineVoices()
                pendingStartRequest?.invoke()
                pendingStartRequest = null
            } else {
                ttsReady = false
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        errorMessage = "Offline speech engine could not be initialized on this device.",
                    )
                }
            }
        }
    }

    fun refreshOfflineVoices(languageCode: String? = null): List<OfflineVoiceInfo> {
        val engine = tts ?: return emptyList()
        val allVoices = runCatching { engine.voices ?: emptySet() }.getOrDefault(emptySet())
        val offlineVoices = allVoices
            .filter { voice -> isStrictlyOfflineVoice(voice) }
            .filter { voice ->
                languageCode == null || voice.locale.language.equals(languageCode, ignoreCase = true)
            }
            .sortedByDescending { it.quality }
            .map { v ->
                OfflineVoiceInfo(
                    name = v.name,
                    localeTag = v.locale.toLanguageTag(),
                    languageCode = v.locale.language,
                    displayName = "${v.locale.displayLanguage} (${v.locale.displayCountry.ifBlank { v.locale.language.uppercase() }})",
                    quality = v.quality,
                )
            }
        _state.update { it.copy(availableOfflineVoices = offlineVoices) }
        return offlineVoices
    }

    private fun isStrictlyOfflineVoice(voice: Voice): Boolean {
        if (voice.isNetworkConnectionRequired) return false
        val features = voice.features ?: emptySet()
        if (features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) return false
        return true
    }

    fun startChapterNarration(
        translationId: String,
        bookId: String,
        chapterNumber: Int,
        startVerseNumber: Int = 1,
        resumeCharOffset: Int = 0,
    ) {
        ensureInitialized {
            scope.launch {
                val translation = scriptureRepo.getTranslation(translationId)
                val book = scriptureRepo.getBook(translationId, bookId)
                val verses = scriptureRepo.getChapterVerses(translationId, bookId, chapterNumber)
                if (translation == null || verses.isEmpty()) {
                    _state.update {
                        it.copy(status = PlaybackStatus.ERROR, errorMessage = "Chapter text unavailable.")
                    }
                    return@launch
                }

                chapterVerses = verses
                val prefs = prefsRepo.current()
                val startIndex = verses.indexOfFirst { it.verseNumber >= startVerseNumber }.coerceAtLeast(0)
                val selectedVoice = selectOfflineVoiceForLanguage(
                    languageCode = translation.languageCode,
                    preferredVoiceName = prefsRepo.voiceForLanguage(prefs, translation.languageCode),
                )

                if (selectedVoice == null) {
                    _state.update {
                        it.copy(
                            status = PlaybackStatus.VOICE_UNAVAILABLE,
                            translationId = translation.id,
                            translationCode = translation.code,
                            languageCode = translation.languageCode,
                            bookId = bookId,
                            bookName = book?.name ?: bookId,
                            chapterNumber = chapterNumber,
                            missingVoiceLanguage = translation.languageCode,
                            errorMessage = "No offline voice installed for ${Locale(translation.languageCode).displayLanguage}. Install offline speech data in Android TTS settings.",
                        )
                    }
                    return@launch
                }

                tts?.voice = selectedVoice
                tts?.setSpeechRate(prefs.ttsSpeed)
                tts?.setPitch(prefs.ttsPitch)

                _state.update {
                    it.copy(
                        translationId = translation.id,
                        translationCode = translation.code,
                        languageCode = translation.languageCode,
                        bookId = bookId,
                        bookName = book?.name ?: bookId,
                        chapterNumber = chapterNumber,
                        totalVersesInChapter = verses.size,
                        highlightMode = HighlightSyncMode.fromKey(prefs.narrationHighlightMode),
                        speechRate = prefs.ttsSpeed,
                        pitch = prefs.ttsPitch,
                        activeVoiceName = selectedVoice.name,
                        missingVoiceLanguage = null,
                        errorMessage = null,
                    )
                }

                refreshOfflineVoices(translation.languageCode)
                startForegroundPlaybackService()
                speakVerseAt(startIndex, resumeCharOffset)
            }
        }
    }

    private fun selectOfflineVoiceForLanguage(languageCode: String, preferredVoiceName: String): Voice? {
        val engine = tts ?: return null
        val offlineMatching = runCatching { engine.voices ?: emptySet() }
            .getOrDefault(emptySet())
            .filter { isStrictlyOfflineVoice(it) && it.locale.language.equals(languageCode, ignoreCase = true) }

        if (offlineMatching.isEmpty()) return null
        if (preferredVoiceName.isNotBlank()) {
            offlineMatching.firstOrNull { it.name == preferredVoiceName }?.let { return it }
        }
        return offlineMatching.maxByOrNull { it.quality }
    }

    private fun speakVerseAt(index: Int, rawStartOffset: Int = 0) {
        val engine = tts ?: return
        if (index !in chapterVerses.indices) return
        val verse = chapterVerses[index]
        val locale = Locale(_state.value.languageCode)
        val safeOffset = UnicodeTextSegmenter.findSafeResumeOffset(verse.text, rawStartOffset, locale)
        val segmentToSpeak = if (safeOffset in 1 until verse.text.length) {
            verse.text.substring(safeOffset)
        } else {
            verse.text
        }

        val token = sessionCounter.incrementAndGet()
        val utteranceId = "cs_${token}_${verse.verseNumber}_$safeOffset"
        activeUtteranceId = utteranceId
        currentUtteranceBaseOffset = safeOffset
        lastObservedCharOffset = safeOffset
        receivedRangeCallbackForCurrentUtterance = false

        _state.update {
            it.copy(
                status = PlaybackStatus.PLAYING,
                currentVerseIndex = index,
                currentVerseNumber = verse.verseNumber,
                currentVerseLabel = verse.verseLabel,
                currentVerseText = verse.text,
                highlightStart = safeOffset,
                highlightEnd = if (it.highlightMode == HighlightSyncMode.VERSE) verse.text.length else safeOffset,
            )
        }

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        engine.speak(segmentToSpeak, TextToSpeech.QUEUE_FLUSH, params, utteranceId)

        scope.launch {
            persistPlaybackPosition(verse.verseNumber, safeOffset)
        }
    }

    fun pause() {
        if (_state.value.status != PlaybackStatus.PLAYING) return
        sessionCounter.incrementAndGet() // Invalidate any in-flight callbacks
        activeUtteranceId = ""
        tts?.stop()
        val s = _state.value
        val resumeOffset = UnicodeTextSegmenter.findSafeResumeOffset(
            s.currentVerseText,
            lastObservedCharOffset,
            Locale(s.languageCode),
        )
        lastObservedCharOffset = resumeOffset
        _state.update { it.copy(status = PlaybackStatus.PAUSED) }
        scope.launch { persistPlaybackPosition(s.currentVerseNumber, resumeOffset) }
    }

    fun resume() {
        val s = _state.value
        if (s.status == PlaybackStatus.PLAYING) return
        if (chapterVerses.isNotEmpty() && s.currentVerseIndex in chapterVerses.indices) {
            startForegroundPlaybackService()
            speakVerseAt(s.currentVerseIndex, lastObservedCharOffset)
        } else {
            scope.launch {
                val saved = activityDao.getPlaybackPosition()
                if (saved != null) {
                    startChapterNarration(
                        translationId = saved.translationId,
                        bookId = saved.bookId,
                        chapterNumber = saved.chapterNumber,
                        startVerseNumber = saved.verseNumber,
                        resumeCharOffset = saved.charOffset,
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        when (_state.value.status) {
            PlaybackStatus.PLAYING -> pause()
            PlaybackStatus.PAUSED, PlaybackStatus.IDLE -> resume()
            else -> Unit
        }
    }

    fun stop() {
        sessionCounter.incrementAndGet()
        activeUtteranceId = ""
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        tts?.stop()
        _state.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                highlightStart = 0,
                highlightEnd = 0,
                sleepTimerRemainingMinutes = null,
                stopAtEndOfChapter = false,
            )
        }
        stopForegroundPlaybackService()
    }

    fun nextVerse() {
        val next = _state.value.currentVerseIndex + 1
        if (next in chapterVerses.indices) {
            speakVerseAt(next, 0)
        } else {
            nextChapter()
        }
    }

    fun previousVerse() {
        val prev = (_state.value.currentVerseIndex - 1).coerceAtLeast(0)
        if (prev in chapterVerses.indices) {
            speakVerseAt(prev, 0)
        }
    }

    fun nextChapter() {
        val s = _state.value
        scope.launch {
            val chapters = scriptureRepo.getChapters(s.translationId, s.bookId)
            val nextCh = s.chapterNumber + 1
            if (chapters.any { it.chapterNumber == nextCh }) {
                startChapterNarration(s.translationId, s.bookId, nextCh, 1, 0)
            } else {
                val books = scriptureRepo.getBooks(s.translationId)
                val idx = books.indexOfFirst { it.bookId == s.bookId }
                if (idx >= 0 && idx + 1 < books.size) {
                    startChapterNarration(s.translationId, books[idx + 1].bookId, 1, 1, 0)
                } else {
                    stop()
                }
            }
        }
    }

    fun previousChapter() {
        val s = _state.value
        scope.launch {
            if (s.chapterNumber > 1) {
                startChapterNarration(s.translationId, s.bookId, s.chapterNumber - 1, 1, 0)
            } else {
                val books = scriptureRepo.getBooks(s.translationId)
                val idx = books.indexOfFirst { it.bookId == s.bookId }
                if (idx > 0) {
                    val prevBook = books[idx - 1]
                    startChapterNarration(s.translationId, prevBook.bookId, prevBook.chapterCount, 1, 0)
                }
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(clamped)
        _state.update { it.copy(speechRate = clamped) }
        scope.launch { prefsRepo.update { it.copy(ttsSpeed = clamped) } }
        if (_state.value.status == PlaybackStatus.PLAYING) {
            speakVerseAt(_state.value.currentVerseIndex, lastObservedCharOffset)
        }
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.6f, 1.5f)
        tts?.setPitch(clamped)
        _state.update { it.copy(pitch = clamped) }
        scope.launch { prefsRepo.update { it.copy(ttsPitch = clamped) } }
        if (_state.value.status == PlaybackStatus.PLAYING) {
            speakVerseAt(_state.value.currentVerseIndex, lastObservedCharOffset)
        }
    }

    fun setHighlightMode(mode: HighlightSyncMode) {
        _state.update { it.copy(highlightMode = mode) }
        scope.launch { prefsRepo.update { it.copy(narrationHighlightMode = mode.key) } }
    }

    fun selectVoice(voiceName: String, languageCode: String) {
        val engine = tts ?: return
        val voice = runCatching { engine.voices?.firstOrNull { it.name == voiceName && isStrictlyOfflineVoice(it) } }.getOrNull()
        if (voice != null) {
            engine.voice = voice
            _state.update { it.copy(activeVoiceName = voice.name, missingVoiceLanguage = null) }
            scope.launch {
                prefsRepo.update { prefs ->
                    when (languageCode.lowercase()) {
                        "ta" -> prefs.copy(preferredVoiceTam = voice.name)
                        "hi" -> prefs.copy(preferredVoiceHin = voice.name)
                        "te" -> prefs.copy(preferredVoiceTel = voice.name)
                        "ml" -> prefs.copy(preferredVoiceMal = voice.name)
                        "kn" -> prefs.copy(preferredVoiceKan = voice.name)
                        else -> prefs.copy(preferredVoiceEng = voice.name)
                    }
                }
            }
            if (_state.value.status == PlaybackStatus.PLAYING) {
                speakVerseAt(_state.value.currentVerseIndex, lastObservedCharOffset)
            }
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null) {
            _state.update { it.copy(sleepTimerRemainingMinutes = null, stopAtEndOfChapter = false) }
            return
        }
        _state.update { it.copy(sleepTimerRemainingMinutes = minutes, stopAtEndOfChapter = false) }
        sleepTimerJob = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining -= 1
                _state.update { it.copy(sleepTimerRemainingMinutes = remaining.takeIf { r -> r > 0 }) }
            }
            pause()
        }
    }

    fun setStopAtEndOfChapter(enabled: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update { it.copy(stopAtEndOfChapter = enabled, sleepTimerRemainingMinutes = null) }
    }

    fun buildInstallVoiceDataIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)

    private fun attachProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId != activeUtteranceId) return
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId != activeUtteranceId) return
                receivedRangeCallbackForCurrentUtterance = true
                val s = _state.value
                val text = s.currentVerseText
                if (text.isEmpty()) return

                val mappedStart = (currentUtteranceBaseOffset + start).coerceIn(0, text.length)
                val mappedEnd = (currentUtteranceBaseOffset + end).coerceIn(mappedStart, text.length)
                lastObservedCharOffset = mappedStart

                val locale = Locale(s.languageCode)
                val range = when (s.highlightMode) {
                    HighlightSyncMode.WORD -> UnicodeTextSegmenter.snapToWordBoundaries(text, mappedStart, mappedEnd, locale)
                    HighlightSyncMode.SENTENCE -> UnicodeTextSegmenter.findSentenceRange(text, mappedStart, locale)
                    HighlightSyncMode.VERSE -> UnicodeTextSegmenter.TextRange(0, text.length)
                }

                _state.update {
                    it.copy(
                        syncCapability = SyncCapability.PRECISE_RANGE_CALLBACKS,
                        highlightStart = range.start,
                        highlightEnd = range.end,
                    )
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId != activeUtteranceId) return
                scope.launch {
                    if (!receivedRangeCallbackForCurrentUtterance) {
                        _state.update { it.copy(syncCapability = SyncCapability.VERSE_FALLBACK) }
                    }
                    val s = _state.value
                    val nextIdx = s.currentVerseIndex + 1
                    if (nextIdx in chapterVerses.indices) {
                        speakVerseAt(nextIdx, 0)
                    } else if (s.stopAtEndOfChapter) {
                        stop()
                    } else {
                        nextChapter()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != activeUtteranceId) return
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        errorMessage = "Offline speech synthesis encountered an error.",
                    )
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != activeUtteranceId) return
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        errorMessage = "Offline speech synthesis error (code $errorCode).",
                    )
                }
            }
        })
    }

    private suspend fun persistPlaybackPosition(verseNumber: Int, charOffset: Int) {
        val s = _state.value
        activityDao.savePlaybackPosition(
            PlaybackPositionEntity(
                translationId = s.translationId,
                bookId = s.bookId,
                bookName = s.bookName,
                chapterNumber = s.chapterNumber,
                verseNumber = verseNumber,
                charOffset = charOffset,
            ),
        )
    }

    private fun startForegroundPlaybackService() {
        val intent = Intent(context, NarrationPlaybackService::class.java).apply {
            action = NarrationPlaybackService.ACTION_START
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun stopForegroundPlaybackService() {
        val intent = Intent(context, NarrationPlaybackService::class.java).apply {
            action = NarrationPlaybackService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
