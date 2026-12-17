package com.cornerstone.bible.core.common

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class UnicodeTextSegmenterTest {

    @Test
    fun `snaps Tamil combining clusters without splitting vowel signs`() {
        val tamil = "தேவன், தம்முடைய ஒரேபேறான குமாரனை விசுவாசிக்கிறவன்"
        val range = UnicodeTextSegmenter.snapToWordBoundaries(tamil, 1, 3, Locale("ta"))
        assertTrue(range.start <= 1)
        assertTrue(range.end >= 3)
        val sliced = tamil.substring(range.start, range.end)
        assertEquals("தேவன்", sliced)
    }

    @Test
    fun `finds Hindi sentence delimited by Devanagari danda`() {
        val hindi = "क्योंकि परमेश्वर ने जगत से ऐसा प्रेम रखा। ताकि जो कोई विश्वास करे।"
        val firstSentence = UnicodeTextSegmenter.findSentenceRange(hindi, 10, Locale("hi"))
        assertTrue(hindi.substring(firstSentence.start, firstSentence.end).endsWith("।"))
        assertTrue(firstSentence.start == 0)
    }

    @Test
    fun `safe resume offset lands cleanly on word boundary for Telugu`() {
        val telugu = "దేవుడు లోకాన్ని ఎంతో ప్రేమించాడు."
        val offset = UnicodeTextSegmenter.findSafeResumeOffset(telugu, 10, Locale("te"))
        assertTrue(offset in 0 until telugu.length)
        assertFalse(telugu[offset].isWhitespace())
    }

    @Test
    fun `deterministic daily verse index is stable within same date`() {
        val date = LocalDate.of(2026, 12, 17)
        val a = DateUtils.deterministicDayIndex(date, 54)
        val b = DateUtils.deterministicDayIndex(date, 54)
        assertEquals(a, b)
        assertTrue(a in 0 until 54)
    }
}
