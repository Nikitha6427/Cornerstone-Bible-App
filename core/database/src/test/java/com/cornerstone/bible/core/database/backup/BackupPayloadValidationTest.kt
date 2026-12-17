package com.cornerstone.bible.core.database.backup

import com.cornerstone.bible.core.database.entity.BookmarkEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class BackupPayloadValidationTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `round-trips valid versioned backup payload`() {
        val payload = CornerstoneBackupPayload(
            bookmarks = listOf(
                BookmarkEntity(
                    id = 1,
                    translationId = "engwebp",
                    bookId = "JHN",
                    bookName = "John",
                    chapterNumber = 3,
                    verseNumber = 16,
                    verseLabel = "16",
                    verseTextSnapshot = "For God so loved the world...",
                ),
            ),
        )
        val encoded = json.encodeToString(payload)
        val decoded = json.decodeFromString<CornerstoneBackupPayload>(encoded)
        assertEquals(CornerstoneBackupPayload.FORMAT_ID, decoded.format)
        assertEquals(1, decoded.schemaVersion)
        assertEquals(1, decoded.bookmarks.size)
        assertEquals("JHN", decoded.bookmarks.first().bookId)
    }
}
