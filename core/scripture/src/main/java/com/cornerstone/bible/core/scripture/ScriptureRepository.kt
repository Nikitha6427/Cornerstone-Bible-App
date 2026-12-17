package com.cornerstone.bible.core.scripture

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.cornerstone.bible.core.common.DateUtils
import com.cornerstone.bible.core.common.IoDispatcher
import com.cornerstone.bible.core.common.UnicodeTextSegmenter
import com.cornerstone.bible.core.scripture.model.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.security.MessageDigest
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScriptureRepository @Inject constructor(
    private val dbProvider: ScriptureDatabaseProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * Curated pool of authentic canonical scripture references for deterministic daily selection.
     * Every reference is resolved directly from the active local translation database.
     */
    private val dailyVersePool: List<Triple<String, Int, Int>> = listOf(
        Triple("PSA", 23, 1), Triple("JHN", 3, 16), Triple("PRO", 3, 5),
        Triple("ISA", 41, 10), Triple("ROM", 8, 28), Triple("MAT", 11, 28),
        Triple("PHP", 4, 6), Triple("JOS", 1, 9), Triple("PSA", 46, 1),
        Triple("PSA", 119, 105), Triple("JER", 29, 11), Triple("LAM", 3, 22),
        Triple("ISA", 40, 31), Triple("MAT", 6, 33), Triple("JHN", 14, 6),
        Triple("JHN", 16, 33), Triple("ROM", 12, 2), Triple("1CO", 13, 4),
        Triple("2CO", 12, 9), Triple("GAL", 5, 22), Triple("EPH", 2, 8),
        Triple("PHP", 4, 13), Triple("COL", 3, 23), Triple("1TH", 5, 16),
        Triple("2TI", 1, 7), Triple("HEB", 11, 1), Triple("HEB", 13, 8),
        Triple("JAS", 1, 5), Triple("1PE", 5, 7), Triple("1JN", 4, 19),
        Triple("PSA", 27, 1), Triple("PSA", 34, 8), Triple("PSA", 37, 4),
        Triple("PSA", 91, 1), Triple("PSA", 121, 1), Triple("PSA", 139, 14),
        Triple("PRO", 16, 3), Triple("PRO", 18, 10), Triple("MIC", 6, 8),
        Triple("ZEP", 3, 17), Triple("MAT", 5, 14), Triple("MAT", 28, 20),
        Triple("JHN", 1, 5), Triple("JHN", 8, 12), Triple("JHN", 15, 5),
        Triple("ROM", 5, 8), Triple("ROM", 15, 13), Triple("EPH", 6, 10),
        Triple("REV", 21, 4), Triple("PSA", 19, 1), Triple("PSA", 100, 5),
        Triple("ISA", 26, 3), Triple("ISA", 53, 5), Triple("MAT", 7, 7),
    )

    suspend fun getTranslations(): List<Translation> = withContext(ioDispatcher) {
        val list = mutableListOf<Translation>()
        list += readTranslationsFrom(dbProvider.getBundledDatabase(), isImported = false)
        list += readTranslationsFrom(dbProvider.getImportedDatabase(), isImported = true)
        list
    }

    suspend fun getTranslation(translationId: String): Translation? =
        getTranslations().firstOrNull { it.id == translationId }

    private fun readTranslationsFrom(db: SQLiteDatabase, isImported: Boolean): List<Translation> {
        val result = mutableListOf<Translation>()
        db.rawQuery(
            """
            SELECT id, code, name, english_name, language_code, iso639_3, script,
                   text_direction, license_name, copyright, source_url, update_date,
                   sha256, book_count, chapter_count, verse_count
            FROM translations
            ORDER BY CASE id
                WHEN 'engwebp' THEN 1
                WHEN 'tam2017' THEN 2
                WHEN 'hin2017' THEN 3
                WHEN 'tel2017' THEN 4
                WHEN 'mal' THEN 5
                WHEN 'kanirv' THEN 6
                ELSE 99
            END, english_name ASC
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                result += Translation(
                    id = c.getString(0),
                    code = c.getString(1),
                    name = c.getString(2),
                    englishName = c.getString(3),
                    languageCode = c.getString(4),
                    iso6393 = c.getString(5),
                    script = c.getString(6),
                    textDirection = c.getString(7),
                    licenseName = c.getString(8),
                    copyright = c.getString(9),
                    sourceUrl = c.getString(10),
                    updateDate = c.getString(11),
                    sha256 = c.getString(12),
                    bookCount = c.getInt(13),
                    chapterCount = c.getInt(14),
                    verseCount = c.getInt(15),
                    isImported = isImported,
                )
            }
        }
        return result
    }

    private fun databaseForTranslation(translationId: String): SQLiteDatabase {
        val bundled = dbProvider.getBundledDatabase()
        bundled.rawQuery("SELECT 1 FROM translations WHERE id = ? LIMIT 1", arrayOf(translationId)).use {
            if (it.moveToFirst()) return bundled
        }
        return dbProvider.getImportedDatabase()
    }

    suspend fun getBooks(translationId: String): List<Book> = withContext(ioDispatcher) {
        val db = databaseForTranslation(translationId)
        val books = mutableListOf<Book>()
        db.rawQuery(
            """
            SELECT translation_id, book_id, book_order, testament, name, short_name, english_name, chapter_count
            FROM books
            WHERE translation_id = ?
            ORDER BY book_order ASC
            """.trimIndent(),
            arrayOf(translationId),
        ).use { c ->
            while (c.moveToNext()) {
                books += Book(
                    translationId = c.getString(0),
                    bookId = c.getString(1),
                    bookOrder = c.getInt(2),
                    testament = c.getString(3),
                    name = c.getString(4),
                    shortName = c.getString(5),
                    englishName = c.getString(6),
                    chapterCount = c.getInt(7),
                )
            }
        }
        books
    }

    suspend fun getBook(translationId: String, bookId: String): Book? =
        getBooks(translationId).firstOrNull { it.bookId == bookId }

    suspend fun getChapters(translationId: String, bookId: String): List<ChapterInfo> = withContext(ioDispatcher) {
        val db = databaseForTranslation(translationId)
        val list = mutableListOf<ChapterInfo>()
        db.rawQuery(
            """
            SELECT translation_id, book_id, chapter_number, verse_count
            FROM chapters
            WHERE translation_id = ? AND book_id = ?
            ORDER BY chapter_number ASC
            """.trimIndent(),
            arrayOf(translationId, bookId),
        ).use { c ->
            while (c.moveToNext()) {
                list += ChapterInfo(
                    translationId = c.getString(0),
                    bookId = c.getString(1),
                    chapterNumber = c.getInt(2),
                    verseCount = c.getInt(3),
                )
            }
        }
        list
    }

    suspend fun getChapterVerses(
        translationId: String,
        bookId: String,
        chapterNumber: Int,
    ): List<Verse> = withContext(ioDispatcher) {
        val db = databaseForTranslation(translationId)
        val verses = mutableListOf<Verse>()
        db.rawQuery(
            """
            SELECT id, translation_id, book_id, chapter_number, verse_number, verse_label, text, paragraph_break, section_heading
            FROM verses
            WHERE translation_id = ? AND book_id = ? AND chapter_number = ?
            ORDER BY verse_number ASC, id ASC
            """.trimIndent(),
            arrayOf(translationId, bookId, chapterNumber.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                verses += Verse(
                    id = c.getLong(0),
                    translationId = c.getString(1),
                    bookId = c.getString(2),
                    chapterNumber = c.getInt(3),
                    verseNumber = c.getInt(4),
                    verseLabel = c.getString(5),
                    text = c.getString(6),
                    paragraphBreak = c.getInt(7) == 1,
                    sectionHeading = c.getString(8),
                )
            }
        }
        verses
    }

    suspend fun getVerse(
        translationId: String,
        bookId: String,
        chapterNumber: Int,
        verseNumber: Int,
    ): Verse? = withContext(ioDispatcher) {
        val db = databaseForTranslation(translationId)
        db.rawQuery(
            """
            SELECT id, translation_id, book_id, chapter_number, verse_number, verse_label, text, paragraph_break, section_heading
            FROM verses
            WHERE translation_id = ? AND book_id = ? AND chapter_number = ? AND verse_number = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(translationId, bookId, chapterNumber.toString(), verseNumber.toString()),
        ).use { c ->
            if (c.moveToFirst()) {
                Verse(
                    id = c.getLong(0),
                    translationId = c.getString(1),
                    bookId = c.getString(2),
                    chapterNumber = c.getInt(3),
                    verseNumber = c.getInt(4),
                    verseLabel = c.getString(5),
                    text = c.getString(6),
                    paragraphBreak = c.getInt(7) == 1,
                    sectionHeading = c.getString(8),
                )
            } else {
                null
            }
        }
    }

    suspend fun compareVerseAcrossTranslations(
        bookId: String,
        chapterNumber: Int,
        verseNumber: Int,
    ): List<VerseComparisonItem> = withContext(ioDispatcher) {
        val translations = getTranslations()
        translations.map { tr ->
            val bookName = getBook(tr.id, bookId)?.name ?: bookId
            val verse = getVerse(tr.id, bookId, chapterNumber, verseNumber)
            VerseComparisonItem(
                translation = tr,
                bookName = bookName,
                verse = verse,
            )
        }
    }

    suspend fun getDeterministicDailyVerse(
        translationId: String,
        date: LocalDate = LocalDate.now(),
    ): DailyVerse? = withContext(ioDispatcher) {
        val idx = DateUtils.deterministicDayIndex(date, dailyVersePool.size)
        val (bookId, chapter, verseNum) = dailyVersePool[idx]
        val translation = getTranslation(translationId) ?: getTranslations().firstOrNull() ?: return@withContext null
        val verse = getVerse(translation.id, bookId, chapter, verseNum)
            ?: getChapterVerses(translation.id, bookId, chapter).firstOrNull()
            ?: return@withContext null
        val bookName = getBook(translation.id, bookId)?.name ?: bookId
        DailyVerse(
            translationId = translation.id,
            translationCode = translation.code,
            bookId = bookId,
            bookName = bookName,
            chapterNumber = verse.chapterNumber,
            verseNumber = verse.verseNumber,
            verseLabel = verse.verseLabel,
            text = verse.text,
            languageCode = translation.languageCode,
        )
    }

    /**
     * Fast indexed offline search supporting:
     * - Bible references ("John 3:16", "Ps 23", localized book names & abbreviations)
     * - FTS4 Unicode61 exact words, phrases, and partial prefix matching for Latin scripts
     * - NFC-normalized Unicode-aware substring matching for Indic scripts (where SQLite
     *   unicode61 splits combining vowel signs)
     */
    suspend fun search(
        rawQuery: String,
        translationId: String? = null,
        testament: String? = null,
        bookId: String? = null,
        limit: Int = 80,
    ): List<ScriptureSearchResult> = withContext(ioDispatcher) {
        val query = UnicodeTextSegmenter.normalizeNfc(rawQuery.trim())
        if (query.isEmpty()) return@withContext emptyList()

        val translations = getTranslations()
        val trMap = translations.associateBy { it.id }
        val targetTranslationId = translationId ?: translations.firstOrNull()?.id ?: "engwebp"
        val results = mutableListOf<ScriptureSearchResult>()

        // 1. Check direct Bible reference match across active translation's books
        val booksForRef = getBooks(targetTranslationId)
        val parsedRef = BibleReferenceParser.parse(query, booksForRef)
        if (parsedRef != null) {
            val book = booksForRef.firstOrNull { it.bookId == parsedRef.bookId }
            val tr = trMap[targetTranslationId]
            if (book != null && tr != null) {
                if (parsedRef.verseNumber != null) {
                    val startV = parsedRef.verseNumber
                    val endV = (parsedRef.verseEndNumber ?: startV).coerceAtLeast(startV)
                    val chapterVerses = getChapterVerses(targetTranslationId, parsedRef.bookId, parsedRef.chapterNumber)
                    chapterVerses.filter { it.verseNumber in startV..endV }.forEach { v ->
                        results += ScriptureSearchResult(
                            translationId = tr.id,
                            translationCode = tr.code,
                            bookId = v.bookId,
                            bookName = book.name,
                            chapterNumber = v.chapterNumber,
                            verseNumber = v.verseNumber,
                            verseLabel = v.verseLabel,
                            text = v.text,
                            isReferenceMatch = true,
                        )
                    }
                } else {
                    getChapterVerses(targetTranslationId, parsedRef.bookId, parsedRef.chapterNumber)
                        .take(5)
                        .forEach { v ->
                            results += ScriptureSearchResult(
                                translationId = tr.id,
                                translationCode = tr.code,
                                bookId = v.bookId,
                                bookName = book.name,
                                chapterNumber = v.chapterNumber,
                                verseNumber = v.verseNumber,
                                verseLabel = v.verseLabel,
                                text = v.text,
                                isReferenceMatch = true,
                            )
                        }
                }
            }
        }

        val db = dbProvider.getBundledDatabase()
        val hasIndic = containsIndicScript(query)

        val whereClauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (!translationId.isNullOrBlank()) {
            whereClauses += "v.translation_id = ?"
            args += translationId
        }
        if (!testament.isNullOrBlank()) {
            whereClauses += "b.testament = ?"
            args += testament
        }
        if (!bookId.isNullOrBlank()) {
            whereClauses += "v.book_id = ?"
            args += bookId
        }

        if (!hasIndic) {
            // Use SQLite FTS4 for fast Latin exact/phrase/prefix matching
            val ftsQuery = buildFtsQuery(query)
            if (ftsQuery.isNotEmpty()) {
                val extraWhere = if (whereClauses.isNotEmpty()) "AND ${whereClauses.joinToString(" AND ")}" else ""
                val sql = """
                    SELECT v.translation_id, t.code, v.book_id, b.name, v.chapter_number, v.verse_number, v.verse_label, v.text
                    FROM verses_fts f
                    JOIN verses v ON v.id = f.docid
                    JOIN translations t ON t.id = v.translation_id
                    JOIN books b ON b.translation_id = v.translation_id AND b.book_id = v.book_id
                    WHERE verses_fts MATCH ? $extraWhere
                    LIMIT ?
                """.trimIndent()
                val fullArgs = arrayOf(ftsQuery) + args.toTypedArray() + arrayOf(limit.toString())
                runCatching {
                    db.rawQuery(sql, fullArgs).use { c ->
                        while (c.moveToNext()) {
                            results += ScriptureSearchResult(
                                translationId = c.getString(0),
                                translationCode = c.getString(1),
                                bookId = c.getString(2),
                                bookName = c.getString(3),
                                chapterNumber = c.getInt(4),
                                verseNumber = c.getInt(5),
                                verseLabel = c.getString(6),
                                text = c.getString(7),
                            )
                        }
                    }
                }
            }
        } else {
            // Unicode-aware exact substring matching for Tamil, Hindi, Telugu, Malayalam, Kannada
            // (avoids unicode61 splitting on Indic combining vowel signs)
            whereClauses += "v.text LIKE ?"
            args += "%$query%"
            val sql = """
                SELECT v.translation_id, t.code, v.book_id, b.name, v.chapter_number, v.verse_number, v.verse_label, v.text
                FROM verses v
                JOIN translations t ON t.id = v.translation_id
                JOIN books b ON b.translation_id = v.translation_id AND b.book_id = v.book_id
                WHERE ${whereClauses.joinToString(" AND ")}
                LIMIT ?
            """.trimIndent()
            val fullArgs = args.toTypedArray() + arrayOf(limit.toString())
            db.rawQuery(sql, fullArgs).use { c ->
                while (c.moveToNext()) {
                    results += ScriptureSearchResult(
                        translationId = c.getString(0),
                        translationCode = c.getString(1),
                        bookId = c.getString(2),
                        bookName = c.getString(3),
                        chapterNumber = c.getInt(4),
                        verseNumber = c.getInt(5),
                        verseLabel = c.getString(6),
                        text = c.getString(7),
                    )
                }
            }
        }

        results.distinctBy { "${it.translationId}:${it.bookId}:${it.chapterNumber}:${it.verseNumber}" }
            .take(limit)
    }

    /**
     * Validates and imports a local legally licensed USFM file into the separate imported
     * translations database without modifying bundled scripture or user notes.
     */
    suspend fun importLocalUsfm(
        translationCode: String,
        title: String,
        languageCode: String,
        licenseName: String,
        inputStream: InputStream,
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val rawBytes = inputStream.readBytes()
            val sha = MessageDigest.getInstance("SHA-256").digest(rawBytes)
                .joinToString("") { "%02x".format(it) }
            val text = rawBytes.toString(Charsets.UTF_8)
            val lines = BufferedReader(InputStreamReader(rawBytes.inputStream(), Charsets.UTF_8)).readLines()

            var bookId: String? = null
            var bookName = ""
            var currentChapter = 0
            val verses = mutableListOf<Triple<Int, String, String>>() // chapter, label, text

            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("\\id ") -> bookId = line.split(" ").getOrNull(1)?.uppercase()
                    line.startsWith("\\h ") -> bookName = line.removePrefix("\\h ").trim()
                    line.startsWith("\\toc2 ") -> bookName = line.removePrefix("\\toc2 ").trim()
                    line.startsWith("\\c ") -> currentChapter = line.removePrefix("\\c ").trim().toIntOrNull() ?: currentChapter
                    line.startsWith("\\v ") && currentChapter > 0 -> {
                        val parts = line.removePrefix("\\v ").trim().split(" ", limit = 2)
                        if (parts.size == 2) {
                            val label = parts[0]
                            val clean = parts[1].replace(Regex("""\\\+?[a-zA-Z0-9]+\*?"""), "").trim()
                            if (clean.isNotEmpty()) {
                                verses += Triple(currentChapter, label, UnicodeTextSegmenter.normalizeNfc(clean))
                            }
                        }
                    }
                }
            }

            val resolvedBookId = bookId ?: error("Valid USFM \\id marker not found in file.")
            if (verses.isEmpty()) error("No valid scripture verses found in USFM file.")

            val tid = "imp_${translationCode.lowercase().replace(Regex("[^a-z0-9]"), "")}"
            val db = dbProvider.getImportedDatabase()
            db.beginTransaction()
            try {
                db.insertWithOnConflict(
                    "translations",
                    null,
                    ContentValues().apply {
                        put("id", tid)
                        put("code", translationCode.uppercase().take(10))
                        put("name", title)
                        put("english_name", title)
                        put("language_code", languageCode)
                        put("iso639_3", languageCode)
                        put("script", "Custom")
                        put("text_direction", "ltr")
                        put("license_name", licenseName)
                        put("copyright", "Locally imported translation")
                        put("source_url", "local://import")
                        put("update_date", DateUtils.todayIso())
                        put("sha256", sha)
                        put("book_count", 1)
                        put("chapter_count", verses.map { it.first }.distinct().size)
                        put("verse_count", verses.size)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
                db.insertWithOnConflict(
                    "books",
                    null,
                    ContentValues().apply {
                        put("translation_id", tid)
                        put("book_id", resolvedBookId)
                        put("book_order", 1)
                        put("testament", "OT")
                        put("name", bookName.ifBlank { resolvedBookId })
                        put("short_name", resolvedBookId)
                        put("english_name", bookName.ifBlank { resolvedBookId })
                        put("chapter_count", verses.map { it.first }.distinct().size)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
                verses.groupBy { it.first }.forEach { (ch, list) ->
                    db.insertWithOnConflict(
                        "chapters",
                        null,
                        ContentValues().apply {
                            put("translation_id", tid)
                            put("book_id", resolvedBookId)
                            put("chapter_number", ch)
                            put("verse_count", list.size)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                    list.forEach { (_, label, vText) ->
                        val vNum = label.takeWhile { it.isDigit() }.toIntOrNull() ?: 1
                        db.insert(
                            "verses",
                            null,
                            ContentValues().apply {
                                put("translation_id", tid)
                                put("book_id", resolvedBookId)
                                put("chapter_number", ch)
                                put("verse_number", vNum)
                                put("verse_label", label)
                                put("text", vText)
                                put("paragraph_break", 0)
                            },
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            verses.size
        }
    }

    private fun containsIndicScript(text: String): Boolean =
        text.any { ch ->
            val code = ch.code
            code in 0x0900..0x0D7F // Devanagari, Tamil, Telugu, Kannada, Malayalam blocks
        }

    private fun buildFtsQuery(query: String): String {
        val cleaned = query.replace(Regex("""[^\p{L}\p{N}\s"]"""), " ").trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.startsWith("\"") && cleaned.endsWith("\"") && cleaned.length > 2) {
            return cleaned
        }
        return cleaned.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { token -> "${token}*" }
    }
}
