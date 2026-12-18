package com.example.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R
import com.example.data.archive.NaturalOrderComparator

enum class ExploreSource(
    val label: String,
    @StringRes val labelRes: Int
) {
    COMIC_VINE("Comic", R.string.type_comic_short),
    MANGA_UPDATES("Manga", R.string.type_manga_short)
}

enum class CollectionFormat(
    val label: String,
    @StringRes val labelRes: Int
) {
    DIGITAL("Digital", R.string.collection_format_digital),
    FISICO("Physical", R.string.collection_format_physical),
    TOMO("Volume", R.string.collection_format_tomo),
    GRAPA("Single issue", R.string.collection_format_grapa);

    companion object {
        fun fromRaw(raw: String?): CollectionFormat {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DIGITAL
        }
    }
}

enum class CollectionStatus(
    val label: String,
    @StringRes val labelRes: Int
) {
    LO_QUIERO("Wishlist", R.string.collection_status_wishlist),
    LEYENDO("Reading", R.string.collection_status_reading),
    LEIDO("Read", R.string.collection_status_read);

    companion object {
        fun fromRaw(raw: String?): CollectionStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LO_QUIERO
        }
    }
}

enum class CollectionReadFilter(
    val label: String,
    @StringRes val labelRes: Int
) {
    HIDE_READ("Hide read", R.string.collection_read_filter_hide_read),
    ONLY_READ("Show read", R.string.collection_read_filter_only_read),
    ALL("Show all", R.string.collection_read_filter_all),
    ONLY_READING("Reading only", R.string.collection_read_filter_only_reading)
}

enum class CollectionReadingFilter(
    val label: String,
    @StringRes val labelRes: Int
) {
    ALL("All", R.string.collection_reading_filter_all),
    ONLY_READING("Reading only", R.string.collection_reading_filter_only)
}

enum class GuideStepsFilter(
    val label: String,
    @StringRes val labelRes: Int
) {
    UNREAD("Unread", R.string.guide_steps_filter_unread),
    READ("Show read", R.string.guide_steps_filter_read),
    ALL("Show all", R.string.guide_steps_filter_all)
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
    val description: String? = null,
    val volumeCount: Int = 0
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
