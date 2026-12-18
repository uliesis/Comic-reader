package com.example.data.archive

import com.example.data.library.SeriesNameParser
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.model.ExploreSource
import com.example.model.IssueNumberUtils
import com.example.model.RemoteIssueItem

enum class MatchStatus(val label: String) {
    MATCHED("Matched"),
    AMBIGUOUS("Ambiguous"),
    UNMATCHED("Unmatched")
}

data class ComicLinkProposal(
    val remoteIssue: RemoteIssueItem,
    val status: MatchStatus,
    val matchedBookUri: String?,
    val candidateBookUris: List<String>,
    val matchLevel: Int, // 1 = ID+Num, 2 = Name+Num+Year, 3 = Num, 0 = None
    val multiNumberWarning: String? = null,
    val multiNumberFileName: String? = null,
    val guideStepId: Long? = null
)

data class LocalSeriesSuggestion(
    val seriesName: String,
    val score: Int,
    val isStrongMatch: Boolean
)

object ComicMatchingUtils {
    private val PUNCTUATION_REGEX = Regex("[^a-zA-Z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val YEAR_REGEX = Regex("\\b(19\\d{2}|20\\d{2})\\b")
    private val RANGE_REGEX = Regex(
        "(?:#|ch(?:apter)?|vol(?:ume)?|t(?:omo)?|núm(?:ero)?|cap(?:[ií]tulo)?)?\\s*0*(\\d+(?:\\.\\d+)?)\\s*[-–—]\\s*#?0*(\\d+(?:\\.\\d+)?)",
        RegexOption.IGNORE_CASE
    )
    private val SINGLE_ISSUE_REGEX = Regex(
        "(?:#|ch(?:apter)?|issue|núm(?:ero)?|cap(?:[ií]tulo)?|t(?:omo)?|v|vol(?:ume)?)\\.?\\s*0*(\\d+(?:\\.\\d+)?)",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_NUMBER_REGEX = Regex("(\\d+(?:\\.\\d+)?)(?:\\.[a-zA-Z0-9]+)?$")
    private val STOP_WORDS = setOf("the", "and", "of", "in", "la", "el", "los", "las", "de", "del", "y")

    fun normalize(raw: String?): String {
        val s = raw.orEmpty().trim()
        if (s.isEmpty()) return ""
        val strippedExt = s.replace(Regex("""\.(cbz|cbr|pdf|zip|rar|7z)$""", RegexOption.IGNORE_CASE), "")
        val normalizedKey = SeriesNameParser.normalizeSeriesKey(strippedExt)
        if (normalizedKey.isNotBlank()) return normalizedKey
        val withoutPunctuation = PUNCTUATION_REGEX.replace(strippedExt.lowercase(), " ")
        return MULTI_SPACE_REGEX.replace(withoutPunctuation, " ").trim()
    }

    fun canonicalizeIssueNumber(raw: String?): String {
        val cleaned = IssueNumberUtils.normalizeIssueNumber(raw).lowercase()
        if (cleaned.isEmpty()) return ""
        val asDouble = cleaned.toDoubleOrNull()
        if (asDouble != null) {
            return if (asDouble == asDouble.toLong().toDouble()) {
                asDouble.toLong().toString()
            } else {
                asDouble.toBigDecimal().stripTrailingZeros().toPlainString()
            }
        }
        return cleaned
    }

    fun extractYear(fileName: String?, text: String?): String? {
        val combined = "${fileName.orEmpty()} ${text.orEmpty()}"
        return YEAR_REGEX.find(combined)?.value
    }

    fun hasMultipleNumbers(fileName: String?, title: String?): Boolean {
        val combined = "${fileName.orEmpty()} ${title.orEmpty()}"
        val match = RANGE_REGEX.find(combined) ?: return false
        val start = match.groupValues[1].toDoubleOrNull()
        val end = match.groupValues[2].toDoubleOrNull()
        // Ignore year ranges like 2016-2020
        if (start != null && start >= 1900 && end != null && end >= 1900) return false
        return start != null && end != null && end > start
    }

    fun extractFirstIssueNumber(fileName: String?, title: String?): String? {
        val rawFile = fileName.orEmpty()
        val rawTitle = title.orEmpty()
        val combined = "$rawFile $rawTitle"
        val rangeMatch = RANGE_REGEX.find(combined)
        if (rangeMatch != null) {
            val start = rangeMatch.groupValues[1].toDoubleOrNull()
            val end = rangeMatch.groupValues[2].toDoubleOrNull()
            if (start != null && end != null && !(start >= 1900 && end >= 1900) && end > start) {
                return canonicalizeIssueNumber(rangeMatch.groupValues[1])
            }
        }
        // Use SeriesNameParser first on fileName (handles "Batman 001 (2016).cbz" accurately)
        val parsed = SeriesNameParser.parse(rawFile.ifBlank { rawTitle })
        if (parsed.issueNumber != null) {
            return canonicalizeIssueNumber(parsed.issueNumber.toString())
        }
        val singleMatch = SINGLE_ISSUE_REGEX.find(combined)
        if (singleMatch != null) {
            return canonicalizeIssueNumber(singleMatch.groupValues[1])
        }
        val trailingMatch = TRAILING_NUMBER_REGEX.find(rawFile)
        if (trailingMatch != null) {
            return canonicalizeIssueNumber(trailingMatch.groupValues[1])
        }
        return null
    }

    fun extractBookIssueNumber(book: ComicBookEntity): String {
        return extractFirstIssueNumber(book.fileName, book.title)
            ?: canonicalizeIssueNumber(book.title)
    }

    /**
     * Ranks local library series names by similarity to a remote series title so Explore can
     * automatically suggest the best matching local folder without forcing manual scrolling.
     */
    fun findBestLocalSeriesMatches(
        remoteSeriesTitle: String,
        localSeriesNames: List<String>
    ): List<LocalSeriesSuggestion> {
        val normRemote = normalize(remoteSeriesTitle)
        if (normRemote.isBlank() || localSeriesNames.isEmpty()) {
            return localSeriesNames.map { LocalSeriesSuggestion(it, 0, false) }
        }
        val remoteTokens = normRemote.split(' ')
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .ifEmpty { normRemote.split(' ').filter { it.isNotBlank() } }
            .toSet()

        return localSeriesNames.distinct().map { localName ->
            val normLocal = normalize(localName)
            val score: Int
            val strong: Boolean
            when {
                normLocal.isBlank() -> {
                    score = 0
                    strong = false
                }
                normLocal == normRemote -> {
                    score = 100
                    strong = true
                }
                normLocal.contains(normRemote) || normRemote.contains(normLocal) -> {
                    val ratio = minOf(normLocal.length, normRemote.length).toFloat() /
                        maxOf(normLocal.length, normRemote.length).coerceAtLeast(1).toFloat()
                    score = (75 + (ratio * 20f).toInt()).coerceIn(75, 95)
                    strong = ratio >= 0.45f
                }
                else -> {
                    val localTokens = normLocal.split(' ')
                        .filter { it.length >= 2 && it !in STOP_WORDS }
                        .ifEmpty { normLocal.split(' ').filter { it.isNotBlank() } }
                        .toSet()
                    if (localTokens.isEmpty() || remoteTokens.isEmpty()) {
                        score = 0
                        strong = false
                    } else {
                        val shared = remoteTokens.intersect(localTokens).size
                        val union = remoteTokens.union(localTokens).size.coerceAtLeast(1)
                        val jaccard = shared.toFloat() / union.toFloat()
                        score = (jaccard * 70f).toInt()
                        strong = shared > 0 && jaccard >= 0.5f
                    }
                }
            }
            LocalSeriesSuggestion(
                seriesName = localName,
                score = score,
                isStrongMatch = strong
            )
        }.sortedWith(
            compareByDescending<LocalSeriesSuggestion> { it.score }
                .thenBy { it.seriesName.lowercase() }
        )
    }

    /**
     * 3-level match strictly within the explicitly selected series:
     * Level 1: Comic Vine / MangaUpdates ID + issue number.
     * Level 2: Normalized series name + issue number + year.
     * Level 3: Issue number only (strictly allowed ONLY within the selected series).
     */
    fun matchRemoteIssuesToLocalBooks(
        remoteIssues: List<RemoteIssueItem>,
        localBooksInSeries: List<ComicBookEntity>,
        existingLinks: List<ComicLinkEntity> = emptyList(),
        stepIdByExternalIssueId: Map<String, Long> = emptyMap()
    ): List<ComicLinkProposal> {
        val linksByDocUri = existingLinks.associateBy { it.documentUri }

        val bookMetas = localBooksInSeries.map { book ->
            val parsed = SeriesNameParser.parse(book.fileName.ifBlank { book.title })
            val num = extractBookIssueNumber(book)
            val normNum = canonicalizeIssueNumber(num)
            val year = extractYear(book.fileName, book.title).orEmpty()
            val normTitle = normalize(book.manualSeriesName ?: parsed.displaySeriesName.ifBlank { book.title })
            val isMulti = hasMultipleNumbers(book.fileName, book.title)
            val existingLink = linksByDocUri[book.documentUri]
            BookMeta(
                book = book,
                issueNumber = num,
                normalizedIssueNumber = normNum,
                year = year,
                normalizedTitle = normTitle,
                isMultiNumber = isMulti,
                existingLink = existingLink
            )
        }

        val proposals = ArrayList<ComicLinkProposal>(remoteIssues.size)

        for (remote in remoteIssues) {
            val remoteNumNorm = canonicalizeIssueNumber(remote.issueNumber)
            val remoteYear = extractYear(null, remote.releaseDate).orEmpty()
            val remoteTitleNorm = normalize(remote.seriesTitle)
            val stepId = stepIdByExternalIssueId[remote.externalIssueId]

            if (remoteNumNorm.isBlank()) {
                proposals.add(
                    ComicLinkProposal(
                        remoteIssue = remote,
                        status = MatchStatus.UNMATCHED,
                        matchedBookUri = null,
                        candidateBookUris = emptyList(),
                        matchLevel = 0,
                        multiNumberWarning = null,
                        guideStepId = stepId
                    )
                )
                continue
            }

            // LEVEL 1: Comic Vine / MangaUpdates ID + issue number
            val level1Candidates = bookMetas.filter { meta ->
                val link = meta.existingLink
                link != null &&
                    link.externalSeriesId.isNotBlank() &&
                    remote.externalSeriesId.isNotBlank() &&
                    link.externalSeriesId == remote.externalSeriesId &&
                    canonicalizeIssueNumber(link.issueNumber.ifBlank { meta.normalizedIssueNumber }) == remoteNumNorm
            }

            if (level1Candidates.size == 1) {
                val chosen = level1Candidates.first()
                proposals.add(buildMatchedProposal(remote, chosen, 1, stepId))
                continue
            } else if (level1Candidates.size > 1) {
                proposals.add(buildAmbiguousProposal(remote, level1Candidates, 1, stepId))
                continue
            }

            // LEVEL 2: Normalized name + issue number + year
            val level2Candidates = if (remoteYear.isNotBlank() && remoteTitleNorm.isNotBlank()) {
                bookMetas.filter { meta ->
                    meta.normalizedIssueNumber == remoteNumNorm &&
                        meta.year.isNotBlank() &&
                        remoteYear == meta.year &&
                        meta.normalizedTitle.isNotBlank() &&
                        (meta.normalizedTitle == remoteTitleNorm ||
                            meta.normalizedTitle.contains(remoteTitleNorm) ||
                            remoteTitleNorm.contains(meta.normalizedTitle))
                }
            } else {
                emptyList()
            }

            if (level2Candidates.size == 1) {
                val chosen = level2Candidates.first()
                proposals.add(buildMatchedProposal(remote, chosen, 2, stepId))
                continue
            } else if (level2Candidates.size > 1) {
                proposals.add(buildAmbiguousProposal(remote, level2Candidates, 2, stepId))
                continue
            }

            // LEVEL 3: Issue number only (strictly scoped to the user-selected series)
            val level3Candidates = bookMetas.filter { meta ->
                meta.normalizedIssueNumber == remoteNumNorm
            }

            when {
                level3Candidates.size == 1 -> {
                    val chosen = level3Candidates.first()
                    proposals.add(buildMatchedProposal(remote, chosen, 3, stepId))
                }
                level3Candidates.size > 1 -> {
                    proposals.add(buildAmbiguousProposal(remote, level3Candidates, 3, stepId))
                }
                else -> {
                    proposals.add(
                        ComicLinkProposal(
                            remoteIssue = remote,
                            status = MatchStatus.UNMATCHED,
                            matchedBookUri = null,
                            candidateBookUris = emptyList(),
                            matchLevel = 0,
                            multiNumberWarning = null,
                            guideStepId = stepId
                        )
                    )
                }
            }
        }

        return proposals
    }

    fun matchGuideStepsToLocalBooks(
        guide: ReadingGuideEntity,
        steps: List<ReadingGuideStepEntity>,
        localBooksInSeries: List<ComicBookEntity>,
        existingLinks: List<ComicLinkEntity> = emptyList(),
        comicsById: Map<Long, CollectionComicEntity> = emptyMap()
    ): List<ComicLinkProposal> {
        val sourceEnum = if (guide.source.equals(ExploreSource.MANGA_UPDATES.name, ignoreCase = true)) {
            ExploreSource.MANGA_UPDATES
        } else {
            ExploreSource.COMIC_VINE
        }
        val stepIdByExtId = HashMap<String, Long>(steps.size)
        val pseudoRemoteIssues = steps.map { step ->
            val linkedComic = step.linkedComicId?.let { comicsById[it] }
            val extIssueId = linkedComic?.externalIssueId?.takeIf { it.isNotBlank() } ?: "step-${step.id}"
            stepIdByExtId[extIssueId] = step.id
            val yearOrDate = step.releaseDate.ifBlank { linkedComic?.releaseDate.orEmpty() }
                .ifBlank { linkedComic?.startYear.orEmpty() }
            RemoteIssueItem(
                source = sourceEnum,
                externalSeriesId = guide.externalSeriesId.ifBlank { linkedComic?.externalSeriesId.orEmpty() },
                externalIssueId = extIssueId,
                seriesTitle = step.seriesName.ifBlank { guide.seriesName }.ifBlank { guide.name },
                publisher = step.publisher.ifBlank { guide.publisher },
                issueNumber = step.issueNumber,
                title = step.title,
                releaseDate = yearOrDate,
                coverUrl = step.coverUrl,
                description = linkedComic?.description
            )
        }
        return matchRemoteIssuesToLocalBooks(
            remoteIssues = pseudoRemoteIssues,
            localBooksInSeries = localBooksInSeries,
            existingLinks = existingLinks,
            stepIdByExternalIssueId = stepIdByExtId
        )
    }

    private fun buildMatchedProposal(
        remote: RemoteIssueItem,
        chosen: BookMeta,
        level: Int,
        stepId: Long?
    ): ComicLinkProposal {
        val warning = if (chosen.isMultiNumber) {
            "The file \"${chosen.book.fileName}\" contains multiple issues. It will be linked to the first step (#${remote.issueNumber}), leaving the rest to mark manually."
        } else null
        return ComicLinkProposal(
            remoteIssue = remote,
            status = MatchStatus.MATCHED,
            matchedBookUri = chosen.book.documentUri,
            candidateBookUris = listOf(chosen.book.documentUri),
            matchLevel = level,
            multiNumberWarning = warning,
            multiNumberFileName = if (chosen.isMultiNumber) chosen.book.fileName else null,
            guideStepId = stepId
        )
    }

    private fun buildAmbiguousProposal(
        remote: RemoteIssueItem,
        candidates: List<BookMeta>,
        level: Int,
        stepId: Long?
    ): ComicLinkProposal {
        return ComicLinkProposal(
            remoteIssue = remote,
            status = MatchStatus.AMBIGUOUS,
            matchedBookUri = null, // Do not auto-pick ambiguous matches without user choice
            candidateBookUris = candidates.map { it.book.documentUri },
            matchLevel = level,
            multiNumberWarning = null,
            guideStepId = stepId
        )
    }

    private data class BookMeta(
        val book: ComicBookEntity,
        val issueNumber: String,
        val normalizedIssueNumber: String,
        val year: String,
        val normalizedTitle: String,
        val isMultiNumber: Boolean,
        val existingLink: ComicLinkEntity?
    )
}
