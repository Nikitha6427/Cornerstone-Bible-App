package com.cornerstone.bible.core.scripture.model

data class Translation(
    val id: String,
    val code: String,
    val name: String,
    val englishName: String,
    val languageCode: String,
    val iso6393: String,
    val script: String,
    val textDirection: String,
    val licenseName: String,
    val copyright: String,
    val sourceUrl: String,
    val updateDate: String,
    val sha256: String,
    val bookCount: Int,
    val chapterCount: Int,
    val verseCount: Int,
    val isImported: Boolean = false,
)

data class Book(
    val translationId: String,
    val bookId: String,
    val bookOrder: Int,
    val testament: String, // "OT" or "NT"
    val name: String,
    val shortName: String,
    val englishName: String,
    val chapterCount: Int,
)

data class ChapterInfo(
    val translationId: String,
    val bookId: String,
    val chapterNumber: Int,
    val verseCount: Int,
)

data class Verse(
    val id: Long,
    val translationId: String,
    val bookId: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseLabel: String,
    val text: String,
    val paragraphBreak: Boolean,
    val sectionHeading: String?,
)

data class VerseComparisonItem(
    val translation: Translation,
    val bookName: String,
    val verse: Verse?,
)

data class ScriptureSearchResult(
    val translationId: String,
    val translationCode: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseLabel: String,
    val text: String,
    val isReferenceMatch: Boolean = false,
)

data class ParsedReference(
    val bookId: String,
    val chapterNumber: Int,
    val verseNumber: Int? = null,
    val verseEndNumber: Int? = null,
)

data class DailyVerse(
    val translationId: String,
    val translationCode: String,
    val bookId: String,
    val bookName: String,
    val chapterNumber: Int,
    val verseNumber: Int,
    val verseLabel: String,
    val text: String,
    val languageCode: String,
)
