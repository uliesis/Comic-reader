package com.example.data.library

import com.example.data.archive.NaturalOrderComparator
import java.text.Normalizer
import java.util.Locale

data class ParsedSeriesInfo(
    val seriesKey: String,
    val displaySeriesName: String,
    val issueNumber: Double?,
    val isSpecial: Boolean
)

object SeriesNameParser {

    private val EXTENSION_REGEX = Regex("""\.(cbz|cbr|pdf|zip|rar|7z)$""", RegexOption.IGNORE_CASE)
    private val BRACKETS_REGEX = Regex("""\[[^\]]*\]""")
    private val PARENS_REGEX = Regex("""\([^)]*\)""")
    private val UNDERSCORE_REGEX = Regex("""_+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val TRAILING_SEPARATORS_REGEX = Regex("""[\s\-–—:,#.]+$""")
    private val LEADING_SEPARATORS_REGEX = Regex("""^[\s\-–—:,]+""")

    // Explicit issue / chapter / volume markers:
    // e.g. "Batman #1", "Batman v01", "Naruto Vol. 3", "One Piece Chapter 1050", "Serie Cap. 12.5"
    private val EXPLICIT_MARKER_REGEX = Regex(
        """(?:^|[\s\-–—:,])(?:(?:chapter|cap[ií]tulo|cap|ch|volume|vol|issue|iss|tomo|libro|book|n[úu]mero|numero|no|n[°º])\.?\s*|#\s*|v\.?(?=\s*\d)|v(?=\d))0*(\d+(?:\.\d+)?)(?=$|[\s\-–—:,])""",
        RegexOption.IGNORE_CASE
    )

    // Special / Annual marker at the end of a series title (e.g. "Batman Annual 1" -> base "Batman")
    private val TRAILING_SPECIAL_REGEX = Regex(
        """^(.+?)(?:[\s\-–—:,]+)(annual|anual|special|especial|extra|giant[\s\-]?size|king[\s\-]?size|one[\s\-]?shot)$""",
        RegexOption.IGNORE_CASE
    )

    // Trailing issue number at the end (e.g. "Batman 001", "Serie 12.5")
    private val TRAILING_NUMBER_REGEX = Regex(
        """^(.+?)(?:[\s\-–—:,]+)0*(\d+(?:\.\d+)?)$"""
    )

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val APOSTROPHE_REGEX = Regex("""['’`´]""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}\s]""")

    fun parse(rawName: String): ParsedSeriesInfo {
        val withoutExt = EXTENSION_REGEX.replace(rawName.trim(), "")
        val noBrackets = BRACKETS_REGEX.replace(withoutExt, " ")
        val noParens = PARENS_REGEX.replace(noBrackets, " ")
        val spacesClean = MULTI_SPACE_REGEX.replace(
            UNDERSCORE_REGEX.replace(noParens, " "),
            " "
        ).trim()

        val fallbackName = cleanDisplayName(spacesClean)
            .ifBlank { cleanDisplayName(withoutExt) }
            .ifBlank { rawName.trim() }

        if (spacesClean.isBlank()) {
            val key = normalizeSeriesKey(fallbackName)
            return ParsedSeriesInfo(
                seriesKey = key,
                displaySeriesName = fallbackName,
                issueNumber = null,
                isSpecial = false
            )
        }

        var workingTitle = spacesClean
        var extractedIssue: Double? = null
        var isSpecial = false

        // 1. Check explicit issue/volume/chapter marker first
        val explicitMatches = EXPLICIT_MARKER_REGEX.findAll(workingTitle).toList()
        if (explicitMatches.isNotEmpty()) {
            val targetMatch = explicitMatches.lastOrNull { match ->
                cleanDisplayName(workingTitle.substring(0, match.range.first)).isNotBlank()
            }
            if (targetMatch != null) {
                val candidatePrefix = cleanDisplayName(workingTitle.substring(0, targetMatch.range.first))
                val num = targetMatch.groupValues[1].toDoubleOrNull()
                if (candidatePrefix.isNotBlank() && num != null) {
                    workingTitle = candidatePrefix
                    extractedIssue = num
                }
            }
        }

        // 2. If no explicit marker found, check trailing plain/decimal number (e.g. "Batman 001", "Serie 12.5")
        if (extractedIssue == null) {
            val trailingMatch = TRAILING_NUMBER_REGEX.find(workingTitle)
            if (trailingMatch != null) {
                val candidatePrefix = cleanDisplayName(trailingMatch.groupValues[1])
                val num = trailingMatch.groupValues[2].toDoubleOrNull()
                if (candidatePrefix.isNotBlank() && num != null) {
                    workingTitle = candidatePrefix
                    extractedIssue = num
                }
            }
        }

        // 3. Check for trailing Annual / Special qualifier when base series name remains non-empty
        val specialMatch = TRAILING_SPECIAL_REGEX.find(workingTitle)
        if (specialMatch != null) {
            val baseSeries = cleanDisplayName(specialMatch.groupValues[1])
            if (baseSeries.isNotBlank()) {
                workingTitle = baseSeries
                isSpecial = true
            }
        }

        val finalDisplayName = cleanDisplayName(workingTitle).ifBlank { fallbackName }
        val normalizedKey = normalizeSeriesKey(finalDisplayName).ifBlank {
            finalDisplayName.lowercase(Locale.ROOT)
        }

        return ParsedSeriesInfo(
            seriesKey = normalizedKey,
            displaySeriesName = finalDisplayName,
            issueNumber = extractedIssue,
            isSpecial = isSpecial
        )
    }

    fun normalizeSeriesKey(name: String): String {
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
        val withoutAccents = DIACRITICS_REGEX.replace(decomposed, "")
        val withoutApostrophes = APOSTROPHE_REGEX.replace(withoutAccents, "")
        val alnumAndSpaces = NON_ALNUM_REGEX.replace(withoutApostrophes, " ")
        return MULTI_SPACE_REGEX.replace(alnumAndSpaces, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun normalizeForSearch(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val withoutAccents = DIACRITICS_REGEX.replace(decomposed, "")
        return MULTI_SPACE_REGEX.replace(withoutAccents, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun compareIssues(
        aInfo: ParsedSeriesInfo,
        aFileName: String,
        bInfo: ParsedSeriesInfo,
        bFileName: String
    ): Int {
        val numA = aInfo.issueNumber
        val numB = bInfo.issueNumber
        when {
            numA != null && numB != null -> {
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp
            }
            numA != null && numB == null -> return -1
            numA == null && numB != null -> return 1
        }
        if (aInfo.isSpecial != bInfo.isSpecial) {
            return if (aInfo.isSpecial) 1 else -1
        }
        return NaturalOrderComparator.compare(aFileName, bFileName)
    }

    private fun cleanDisplayName(raw: String): String {
        var s = LEADING_SEPARATORS_REGEX.replace(raw, "")
        s = TRAILING_SEPARATORS_REGEX.replace(s, "")
        return MULTI_SPACE_REGEX.replace(s, " ").trim()
    }
}
