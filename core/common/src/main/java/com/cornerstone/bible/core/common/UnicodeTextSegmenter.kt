package com.cornerstone.bible.core.common

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * Unicode-safe text segmentation utilities designed for both Latin and complex Indic scripts
 * (Tamil, Devanagari/Hindi, Telugu, Malayalam, Kannada).
 *
 * Ensures that character ranges used for TextToSpeech synchronized highlighting never split
 * grapheme clusters or combining marks (matras, viramas, anusvaras, etc.).
 */
object UnicodeTextSegmenter {

    data class TextRange(val start: Int, val end: Int) {
        val isEmpty: Boolean get() = end <= start
    }

    fun normalizeNfc(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFC)

    /**
     * Expands an arbitrary UTF-16 [start, end) range (such as one reported by Android's
     * UtteranceProgressListener.onRangeStart) so that it aligns cleanly with Unicode grapheme
     * cluster boundaries and full word boundaries for the given locale.
     */
    fun snapToWordBoundaries(
        text: String,
        start: Int,
        end: Int,
        locale: Locale,
    ): TextRange {
        if (text.isEmpty()) return TextRange(0, 0)
        val clampedStart = start.coerceIn(0, text.length)
        val clampedEnd = end.coerceIn(clampedStart, text.length)

        val wordIter = BreakIterator.getWordInstance(locale)
        wordIter.setText(text)

        val snappedStart = if (wordIter.isBoundary(clampedStart)) {
            clampedStart
        } else {
            wordIter.preceding(clampedStart).let { if (it == BreakIterator.DONE) 0 else it }
        }

        val snappedEnd = if (clampedEnd > snappedStart && wordIter.isBoundary(clampedEnd)) {
            clampedEnd
        } else {
            val probe = if (clampedEnd <= snappedStart) snappedStart else clampedEnd - 1
            wordIter.following(probe).let { if (it == BreakIterator.DONE) text.length else it }
        }

        return snapToGraphemeBoundaries(text, snappedStart, snappedEnd, locale)
    }

    /**
     * Finds the full sentence containing [offset] using locale-aware sentence boundaries
     * plus Indic danda (।, ॥) awareness.
     */
    fun findSentenceRange(
        text: String,
        offset: Int,
        locale: Locale,
    ): TextRange {
        if (text.isEmpty()) return TextRange(0, 0)
        val clamped = offset.coerceIn(0, (text.length - 1).coerceAtLeast(0))

        // Check Indic danda / punctuation first for Devanagari & Indic scripture
        val sentenceTerminators = setOf('.', '!', '?', '।', '॥', ';')
        val sentIter = BreakIterator.getSentenceInstance(locale)
        sentIter.setText(text)

        var sStart = if (sentIter.isBoundary(clamped)) clamped else sentIter.preceding(clamped)
        if (sStart == BreakIterator.DONE) sStart = 0
        var sEnd = sentIter.following(clamped)
        if (sEnd == BreakIterator.DONE) sEnd = text.length

        // Refine within [sStart, sEnd) for Indic danda which some ICU versions miss
        for (i in clamped - 1 downTo sStart) {
            if (text[i] in sentenceTerminators) {
                sStart = (i + 1).coerceAtMost(text.length)
                break
            }
        }
        for (i in clamped until sEnd) {
            if (text[i] in sentenceTerminators) {
                sEnd = (i + 1).coerceAtMost(text.length)
                break
            }
        }
        while (sStart < sEnd && text[sStart].isWhitespace()) sStart++
        while (sEnd > sStart && text[sEnd - 1].isWhitespace()) sEnd--

        return snapToGraphemeBoundaries(text, sStart, sEnd, locale)
    }

    /**
     * Guarantees [start, end) never cuts through a combining character sequence or surrogate pair.
     */
    fun snapToGraphemeBoundaries(
        text: String,
        start: Int,
        end: Int,
        locale: Locale,
    ): TextRange {
        if (text.isEmpty()) return TextRange(0, 0)
        val cStart = start.coerceIn(0, text.length)
        val cEnd = end.coerceIn(cStart, text.length)
        val charIter = BreakIterator.getCharacterInstance(locale)
        charIter.setText(text)

        val safeStart = if (charIter.isBoundary(cStart)) {
            cStart
        } else {
            charIter.preceding(cStart).let { if (it == BreakIterator.DONE) 0 else it }
        }
        val safeEnd = if (charIter.isBoundary(cEnd)) {
            cEnd
        } else {
            charIter.following(cEnd).let { if (it == BreakIterator.DONE) text.length else it }
        }
        return TextRange(safeStart.coerceIn(0, text.length), safeEnd.coerceIn(safeStart, text.length))
    }

    /**
     * Finds the nearest safe resume offset at or before [rawOffset] so TTS pause/resume
     * always restarts cleanly at a word boundary without clipping mid-syllable.
     */
    fun findSafeResumeOffset(text: String, rawOffset: Int, locale: Locale): Int {
        if (text.isEmpty() || rawOffset <= 0) return 0
        if (rawOffset >= text.length) return 0
        val wordIter = BreakIterator.getWordInstance(locale)
        wordIter.setText(text)
        val boundary = if (wordIter.isBoundary(rawOffset)) {
            rawOffset
        } else {
            wordIter.preceding(rawOffset).let { if (it == BreakIterator.DONE) 0 else it }
        }
        var idx = boundary.coerceIn(0, text.length)
        while (idx < text.length && text[idx].isWhitespace()) idx++
        return idx
    }
}
