package com.cornerstone.bible.core.scripture

import com.cornerstone.bible.core.scripture.model.Book
import com.cornerstone.bible.core.scripture.model.ParsedReference

/**
 * Parses Bible references such as "John 3:16", "1 Cor 13:4-7", "Ps 23",
 * "Jn 1:1", or localized native-script book names like "யோவான் 3:16" / "यूहन्ना 3:16".
 */
object BibleReferenceParser {

    private val COMMON_ABBREVIATIONS: Map<String, String> = mapOf(
        "gen" to "GEN", "ge" to "GEN", "gn" to "GEN",
        "exo" to "EXO", "ex" to "EXO", "exod" to "EXO",
        "lev" to "LEV", "le" to "LEV", "lv" to "LEV",
        "num" to "NUM", "nu" to "NUM", "nm" to "NUM",
        "deu" to "DEU", "deut" to "DEU", "dt" to "DEU",
        "jos" to "JOS", "josh" to "JOS",
        "jdg" to "JDG", "judg" to "JDG",
        "rut" to "RUT", "ruth" to "RUT",
        "1sa" to "1SA", "1sam" to "1SA", "1 sam" to "1SA",
        "2sa" to "2SA", "2sam" to "2SA", "2 sam" to "2SA",
        "1ki" to "1KI", "1kgs" to "1KI", "1 kings" to "1KI",
        "2ki" to "2KI", "2kgs" to "2KI", "2 kings" to "2KI",
        "1ch" to "1CH", "1chr" to "1CH", "1 chron" to "1CH",
        "2ch" to "2CH", "2chr" to "2CH", "2 chron" to "2CH",
        "ezr" to "EZR", "ezra" to "EZR",
        "neh" to "NEH",
        "est" to "EST", "esth" to "EST",
        "job" to "JOB",
        "psa" to "PSA", "ps" to "PSA", "psalm" to "PSA", "psalms" to "PSA",
        "pro" to "PRO", "prov" to "PRO", "pr" to "PRO",
        "ecc" to "ECC", "eccl" to "ECC",
        "sng" to "SNG", "song" to "SNG", "sos" to "SNG",
        "isa" to "ISA",
        "jer" to "JER",
        "lam" to "LAM",
        "ezk" to "EZK", "ezek" to "EZK",
        "dan" to "DAN",
        "hos" to "HOS",
        "jol" to "JOL", "joel" to "JOL",
        "amo" to "AMO", "amos" to "AMO",
        "oba" to "OBA", "obad" to "OBA",
        "jon" to "JON", "jonah" to "JON",
        "mic" to "MIC",
        "nam" to "NAM", "nah" to "NAM",
        "hab" to "HAB",
        "zep" to "ZEP", "zeph" to "ZEP",
        "hag" to "HAG",
        "zec" to "ZEC", "zech" to "ZEC",
        "mal" to "MAL",
        "mat" to "MAT", "matt" to "MAT", "mt" to "MAT",
        "mrk" to "MRK", "mark" to "MRK", "mk" to "MRK",
        "luk" to "LUK", "luke" to "LUK", "lk" to "LUK",
        "jhn" to "JHN", "john" to "JHN", "jn" to "JHN",
        "act" to "ACT", "acts" to "ACT",
        "rom" to "ROM", "ro" to "ROM",
        "1co" to "1CO", "1cor" to "1CO", "1 cor" to "1CO",
        "2co" to "2CO", "2cor" to "2CO", "2 cor" to "2CO",
        "gal" to "GAL",
        "eph" to "EPH",
        "php" to "PHP", "phil" to "PHP",
        "col" to "COL",
        "1th" to "1TH", "1thess" to "1TH", "1 thess" to "1TH",
        "2th" to "2TH", "2thess" to "2TH", "2 thess" to "2TH",
        "1ti" to "1TI", "1tim" to "1TI", "1 tim" to "1TI",
        "2ti" to "2TI", "2tim" to "2TI", "2 tim" to "2TI",
        "tit" to "TIT", "titus" to "TIT",
        "phm" to "PHM", "phlm" to "PHM",
        "heb" to "HEB",
        "jas" to "JAS", "james" to "JAS", "jam" to "JAS",
        "1pe" to "1PE", "1pet" to "1PE", "1 pet" to "1PE",
        "2pe" to "2PE", "2pet" to "2PE", "2 pet" to "2PE",
        "1jn" to "1JN", "1john" to "1JN", "1 john" to "1JN",
        "2jn" to "2JN", "2john" to "2JN", "2 john" to "2JN",
        "3jn" to "3JN", "3john" to "3JN", "3 john" to "3JN",
        "jud" to "JUD", "jude" to "JUD",
        "rev" to "REV", "revelation" to "REV",
    )

    private val REF_REGEX = Regex("""^(.+?)\s+(\d+)(?:[:.](\d+)(?:-(\d+))?)?$""")

    fun parse(rawQuery: String, knownBooks: List<Book>): ParsedReference? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null

        val match = REF_REGEX.matchEntire(trimmed) ?: return null
        val bookQuery = match.groupValues[1].trim().lowercase().replace(".", "")
        val chapter = match.groupValues[2].toIntOrNull() ?: return null
        val verse = match.groupValues[3].toIntOrNull()
        val verseEnd = match.groupValues[4].toIntOrNull()

        if (chapter < 1) return null

        // 1. Exact abbreviation match
        COMMON_ABBREVIATIONS[bookQuery]?.let { id ->
            return ParsedReference(id, chapter, verse, verseEnd)
        }

        // 2. Match against localized book name, short name, or English name
        val exactMatch = knownBooks.firstOrNull { b ->
            b.name.lowercase() == bookQuery ||
                b.shortName.lowercase() == bookQuery ||
                b.englishName.lowercase() == bookQuery ||
                b.bookId.lowercase() == bookQuery
        }
        if (exactMatch != null) {
            return ParsedReference(exactMatch.bookId, chapter, verse, verseEnd)
        }

        // 3. Prefix match on localized or English book names
        val prefixMatch = knownBooks.firstOrNull { b ->
            b.name.lowercase().startsWith(bookQuery) ||
                b.englishName.lowercase().startsWith(bookQuery) ||
                b.shortName.lowercase().startsWith(bookQuery)
        }
        if (prefixMatch != null) {
            return ParsedReference(prefixMatch.bookId, chapter, verse, verseEnd)
        }

        return null
    }
}
