package com.example.model

import androidx.compose.runtime.Immutable
import com.example.data.archive.NaturalOrderComparator

enum class ExploreSource(val label: String) {
    COMIC_VINE("Cómic"),
    MANGA_UPDATES("Manga")
}

enum class CollectionFormat(val label: String) {
    DIGITAL("Digital"),
    FISICO("Físico"),
    TOMO("Tomo"),
    GRAPA("Grapa");

    companion object {
        fun fromRaw(raw: String?): CollectionFormat {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DIGITAL
        }
    }
}

enum class CollectionStatus(val label: String) {
    LO_QUIERO("Lo quiero"),
    LEYENDO("Leyendo"),
    LEIDO("Leído");

    companion object {
        fun fromRaw(raw: String?): CollectionStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LO_QUIERO
        }
    }
}

enum class CollectionReadFilter(val label: String) {
    HIDE_READ("Ocultar leídos"),
    ONLY_READ("Ver los leídos"),
    ALL("Ver todos"),
    ONLY_READING("Solo leyendo")
}

enum class CollectionReadingFilter(val label: String) {
    ALL("Todas"),
    ONLY_READING("Solo leyendo")
}

enum class GuideStepsFilter(val label: String) {
    UNREAD("Sin leer"),
    READ("Ver los leídos"),
    ALL("Ver todos")
}

@Immutable
data class RemoteSeriesSummary(
    val source: ExploreSource,
    val externalId: String,
    val title: String,
    val publisher: String,
    val startYear: String,
    val issueCount: Int,
    val coverUrl: String?,
    val description: String? = null
)

@Immutable
data class RemoteIssueItem(
    val source: ExploreSource,
    val externalSeriesId: String,
    val externalIssueId: String,
    val seriesTitle: String,
    val publisher: String,
    val issueNumber: String,
    val title: String,
    val releaseDate: String,
    val coverUrl: String?,
    val description: String? = null
) {
    val sortKey: Double
        get() = IssueNumberUtils.parseSortKey(issueNumber)

    val displayTitle: String
        get() {
            val cleanTitle = title.trim()
            val cleanNum = issueNumber.trim()
            return when {
                cleanTitle.isNotBlank() -> cleanTitle
                cleanNum.isNotBlank() -> "$seriesTitle #$cleanNum"
                else -> seriesTitle
            }
        }
}

@Immutable
data class RemoteSeriesDetailResult(
    val series: RemoteSeriesSummary,
    val issues: List<RemoteIssueItem>
)

object IssueNumberUtils {
    private val LEADING_DECIMAL_REGEX = Regex("(\\d+(?:\\.\\d+)?)")

    fun parseSortKey(rawIssueNumber: String?): Double {
        val cleaned = rawIssueNumber?.trim().orEmpty()
        if (cleaned.isEmpty()) return Double.MAX_VALUE / 2.0
        val exact = cleaned.toDoubleOrNull()
        if (exact != null) return exact
        val match = LEADING_DECIMAL_REGEX.find(cleaned) ?: return Double.MAX_VALUE / 2.0
        return match.groupValues[1].toDoubleOrNull() ?: (Double.MAX_VALUE / 2.0)
    }

    fun normalizeIssueNumber(rawIssueNumber: String?): String {
        val trimmed = rawIssueNumber?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return trimmed.removePrefix("#").trim()
    }

    fun compareIssues(
        numA: String?,
        dateA: String?,
        titleA: String?,
        numB: String?,
        dateB: String?,
        titleB: String?
    ): Int {
        val sortA = parseSortKey(numA)
        val sortB = parseSortKey(numB)
        if (sortA != sortB) return sortA.compareTo(sortB)

        val dA = dateA?.trim().orEmpty()
        val dB = dateB?.trim().orEmpty()
        if (dA.isNotEmpty() && dB.isNotEmpty() && dA != dB) {
            return dA.compareTo(dB)
        }
        if (dA.isNotEmpty() != dB.isNotEmpty()) {
            return if (dA.isNotEmpty()) -1 else 1
        }

        val numCmp = NaturalOrderComparator.compare(numA.orEmpty(), numB.orEmpty())
        if (numCmp != 0) return numCmp

        return NaturalOrderComparator.compare(titleA.orEmpty(), titleB.orEmpty())
    }
}
