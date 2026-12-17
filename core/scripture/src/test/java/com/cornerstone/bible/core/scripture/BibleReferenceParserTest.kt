package com.cornerstone.bible.core.scripture

import com.cornerstone.bible.core.scripture.model.Book
import org.junit.Assert.*
import org.junit.Test

class BibleReferenceParserTest {

    private val sampleBooks = listOf(
        Book("engwebp", "JHN", 43, "NT", "John", "Jn", "John", 21),
        Book("tam2017", "JHN", 43, "NT", "யோவான்", "யோவா", "John", 21),
        Book("hin2017", "JHN", 43, "NT", "यूहन्ना", "यूह", "John", 21),
        Book("engwebp", "1CO", 46, "NT", "1 Corinthians", "1Co", "1 Corinthians", 16),
        Book("engwebp", "PSA", 19, "OT", "Psalms", "Ps", "Psalms", 150),
    )

    @Test
    fun `parses English reference with verse`() {
        val ref = BibleReferenceParser.parse("John 3:16", sampleBooks)
        assertNotNull(ref)
        assertEquals("JHN", ref!!.bookId)
        assertEquals(3, ref.chapterNumber)
        assertEquals(16, ref.verseNumber)
    }

    @Test
    fun `parses numbered book with verse range`() {
        val ref = BibleReferenceParser.parse("1 Cor 13:4-7", sampleBooks)
        assertNotNull(ref)
        assertEquals("1CO", ref!!.bookId)
        assertEquals(13, ref.chapterNumber)
        assertEquals(4, ref.verseNumber)
        assertEquals(7, ref.verseEndNumber)
    }

    @Test
    fun `parses Tamil and Hindi localized book references`() {
        val ta = BibleReferenceParser.parse("யோவான் 3:16", sampleBooks)
        assertEquals("JHN", ta?.bookId)
        assertEquals(16, ta?.verseNumber)

        val hi = BibleReferenceParser.parse("यूहन्ना 3:16", sampleBooks)
        assertEquals("JHN", hi?.bookId)
        assertEquals(16, hi?.verseNumber)
    }

    @Test
    fun `parses abbreviation chapter-only reference`() {
        val ref = BibleReferenceParser.parse("Ps 23", sampleBooks)
        assertEquals("PSA", ref?.bookId)
        assertEquals(23, ref?.chapterNumber)
        assertNull(ref?.verseNumber)
    }
}
