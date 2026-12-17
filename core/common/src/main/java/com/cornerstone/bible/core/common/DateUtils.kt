package com.cornerstone.bible.core.common

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object DateUtils {
    fun todayIso(): String = LocalDate.now().toString()

    fun formatEditorialDate(date: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String {
        val formatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
        return date.format(formatter)
    }

    fun formatShortDate(isoDate: String, locale: Locale = Locale.getDefault()): String =
        runCatching {
            LocalDate.parse(isoDate).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        }.getOrDefault(isoDate)

    /**
     * Deterministic positive index for a given local calendar date so Verse of the Day
     * remains stable all day across app restarts and timezone-aware local days.
     */
    fun deterministicDayIndex(date: LocalDate, poolSize: Int): Int {
        if (poolSize <= 0) return 0
        val daySeed = date.toEpochDay()
        // Knuth multiplicative hash for uniform daily distribution
        val mixed = ((daySeed * 2654435761L) xor (daySeed ushr 16)) and 0x7FFFFFFFL
        return (mixed % poolSize.toLong()).toInt()
    }
}
