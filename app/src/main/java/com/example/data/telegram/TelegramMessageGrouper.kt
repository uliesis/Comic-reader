package com.example.data.telegram

import java.text.Normalizer
import java.util.Locale

/**
 * Pure, deterministic parser and grouper for Telegram group history.
 *
 * Grouping rules (Phase 1):
 * - A text message containing a `#hashtag` starts a series header (stores display hashtag,
 *   normalized tag, title, authors, and synopsis).
 * - All subsequent messages containing supported comic files (CBZ, CBR, PDF) belong to that
 *   series until the next message containing a hashtag.
 * - Files appearing without any preceding hashtag header are placed in an unassigned group
 *   ("Sin serie" / "No series") at the very end of the list.
 * - Within each group, files are deduplicated by messageId and sorted numerically by issue
 *   number (01, 02, 03, ..., 10), never by raw date or plain alphabetical order.
 * - Photos, stickers, audio, unsupported documents, and text messages without a hashtag are ignored.
 */
object TelegramMessageGrouper {

    const val UNASSIGNED_TAG = "__unassigned__"

    private val HASHTAG_REGEX = Regex("#([\\p{L}\\p{N}_]+)")
    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")
    private val CAMEL_SPLIT_REGEX = Regex("(?<=[\\p{Ll}\\p{N}])(?=[\\p{Lu}])|(?<=[\\p{Lu}])(?=[\\p{Lu}][\\p{Ll}])")
    private val PAREN_YEAR_REGEX = Regex("\\((?:19|20)\\d{2}\\)")
    private val BRACKET_TAG_REGEX = Regex("\\[[^\\]]*]")
    private val ISSUE_EXPLICIT_REGEX = Regex("(?:#|no\\.?|num\\.?|cap\\.?|ch\\.?|issue\\s*)\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
    private val VOLUME_PREFIX_REGEX = Regex("\\b(?:v|vol\\.?)\\s*\\d+\\b", RegexOption.IGNORE_CASE)
    private val OF_TOTAL_REGEX = Regex("\\b(\\d+(?:\\.\\d+)?)\\s*(?:of|de|/)\\s*\\d+\\b", RegexOption.IGNORE_CASE)
    private val NUMBER_TOKEN_REGEX = Regex("\\b(\\d+(?:\\.\\d+)?)\\b")

    data class ParsedHeader(
        val normalizedTag: String,
        val displayHashtag: String,
        val title: String,
        val authors: String,
        val synopsis: String
    )

    /**
     * Normalizes a hashtag to lowercase, stripped of accents, spaces, `#`, and punctuation.
     * Example: `#NightOfTheLivingDead` -> `nightofthelivingdead`
     * Example: `#Cómic Español` -> `comicespanol`
     */
    fun normalizeHashtag(rawTag: String): String {
        val withoutHash = rawTag.trim().removePrefix("#")
        val decomposed = Normalizer.normalize(withoutHash, Normalizer.Form.NFD)
        val noAccents = DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(noAccents.lowercase(Locale.ROOT), "")
    }

    /**
     * Resolves whether a document filename/mimeType is a supported comic archive (CBZ, CBR, PDF).
     * Returns null for unsupported formats (photos, audio, zip, txt, etc.).
     */
    fun resolveComicFormat(fileName: String?, mimeType: String? = null): TelegramComicFormat? {
        val cleanName = fileName?.trim().orEmpty()
        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when (ext) {
            "cbz" -> return TelegramComicFormat.CBZ
            "cbr" -> return TelegramComicFormat.CBR
            "pdf" -> return TelegramComicFormat.PDF
        }
        val cleanMime = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cleanMime == "application/pdf" -> TelegramComicFormat.PDF
            cleanMime == "application/vnd.comicbook+zip" || cleanMime == "application/x-cbz" -> TelegramComicFormat.CBZ
            cleanMime == "application/vnd.comicbook-rar" || cleanMime == "application/x-cbr" -> TelegramComicFormat.CBR
            else -> null
        }
    }

    /**
     * Strips the `.cbz`/`.cbr`/`.pdf` extension cleanly for display.
     */
    fun stripComicExtension(fileName: String): String {
        val trimmed = fileName.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".cbz") || lower.endsWith(".cbr") || lower.endsWith(".pdf") ->
                trimmed.dropLast(4).trim()
            else -> trimmed
        }
    }

    /**
     * Extracts the primary issue number from a comic file name for numeric sorting (01, 02, 03...).
     * Ignores parenthesized publication years like `(2024)` and volume markers like `v2`.
     */
    fun extractIssueNumber(fileName: String): Double? {
        val base = stripComicExtension(fileName)
        val cleaned = BRACKET_TAG_REGEX.replace(PAREN_YEAR_REGEX.replace(base, " "), " ")

        ISSUE_EXPLICIT_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { return it }
        OF_TOTAL_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { return it }

        val withoutVolume = VOLUME_PREFIX_REGEX.replace(cleaned, " ")
        val matches = NUMBER_TOKEN_REGEX.findAll(withoutVolume)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .toList()
        if (matches.isNotEmpty()) {
            // Prefer the last non-year number (e.g. "Night of the living dead 01" -> 1.0)
            val nonYear = matches.lastOrNull { it < 1900.0 || it > 2100.0 }
            return nonYear ?: matches.last()
        }
        return NUMBER_TOKEN_REGEX.findAll(cleaned)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .lastOrNull()
    }

    /**
     * Parses a header message containing at least one `#hashtag`.
     * Supports real-world formats such as:
     * `"Avatar, John Russo, Mike Wolfer, Tomas Aira, 5/5, #NightOfTheLivingDead, [sinopsis]"`
     * as well as multi-line headers (`Title\nAuthors\n#Hashtag\nSynopsis`).
     */
    fun parseHeaderMessage(text: String?): ParsedHeader? {
        if (text.isNullOrBlank()) return null
        val match = HASHTAG_REGEX.find(text) ?: return null
        val displayHashtag = match.value
        val normalizedTag = normalizeHashtag(displayHashtag)
        if (normalizedTag.isEmpty()) return null

        val beforeRaw = text.substring(0, match.range.first).trim()
        val afterRaw = text.substring(match.range.last + 1).trim()

        val cleanedBefore = beforeRaw.trimEnd(',', ';', ':', '-', '—', '–', '|', ' ', '\n', '\r')
        val synopsis = afterRaw.trimStart(',', ';', ':', '-', '—', '–', '|', ' ', '\n', '\r').trim()

        val humanizedFromTag = humanizeHashtag(displayHashtag)

        var title = ""
        var authors = ""

        if (cleanedBefore.isNotEmpty()) {
            val nonBlankLines = cleanedBefore.lines().map { it.trim() }.filter { it.isNotEmpty() }
            when {
                nonBlankLines.size >= 2 -> {
                    title = nonBlankLines.first()
                    authors = nonBlankLines.drop(1).joinToString(" · ")
                }
                cleanedBefore.contains(" - ") -> {
                    val parts = cleanedBefore.split(" - ", limit = 2)
                    title = parts[0].trim()
                    authors = parts[1].trim()
                }
                cleanedBefore.contains(" | ") -> {
                    val parts = cleanedBefore.split(" | ", limit = 2)
                    title = parts[0].trim()
                    authors = parts[1].trim()
                }
                else -> {
                    val commaParts = cleanedBefore.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    if (commaParts.size >= 2) {
                        // Real group format: "Publisher, Author 1, Author 2, 5/5, #SeriesTag, Synopsis"
                        title = humanizedFromTag
                        authors = commaParts.joinToString(", ")
                    } else {
                        title = cleanedBefore
                    }
                }
            }
        } else {
            title = humanizedFromTag
        }

        if (title.isBlank()) {
            title = humanizedFromTag
        }

        return ParsedHeader(
            normalizedTag = normalizedTag,
            displayHashtag = displayHashtag,
            title = title,
            authors = authors,
            synopsis = synopsis
        )
    }

    /**
     * Groups raw Telegram messages into series ordered by hashtag headers, with an optional
     * trailing unassigned group ("Sin serie") for comic files with no preceding hashtag header.
     */
    fun groupMessages(rawMessages: Collection<TelegramRawMessage>): List<TelegramSeriesGroup> {
        if (rawMessages.isEmpty()) return emptyList()

        // 1. Deduplicate by messageId and sort chronologically ascending (oldest first)
        val chronological = LinkedHashMap<Long, TelegramRawMessage>(rawMessages.size)
        for (msg in rawMessages) {
            chronological[msg.messageId] = msg
        }
        val orderedMessages = chronological.values.sortedBy { it.messageId }

        data class MutableSeriesBucket(
            val normalizedTag: String,
            var displayHashtag: String,
            var title: String,
            var authors: String,
            var synopsis: String,
            var headerMessageId: Long,
            val filesByMessageId: LinkedHashMap<Long, TelegramComicFile> = LinkedHashMap()
        )

        val seriesBuckets = LinkedHashMap<String, MutableSeriesBucket>()
        val unassignedFiles = LinkedHashMap<Long, TelegramComicFile>()
        var currentSeriesKey: String? = null

        for (msg in orderedMessages) {
            val format = resolveComicFormat(msg.documentFileName, msg.documentMimeType)
            val hasComicFile = format != null && !msg.documentFileName.isNullOrBlank() && (msg.documentFileId ?: 0) != 0

            val parsedHeader = parseHeaderMessage(msg.text)
            if (parsedHeader != null) {
                currentSeriesKey = parsedHeader.normalizedTag
                val existing = seriesBuckets[parsedHeader.normalizedTag]
                if (existing == null) {
                    seriesBuckets[parsedHeader.normalizedTag] = MutableSeriesBucket(
                        normalizedTag = parsedHeader.normalizedTag,
                        displayHashtag = parsedHeader.displayHashtag,
                        title = parsedHeader.title,
                        authors = parsedHeader.authors,
                        synopsis = parsedHeader.synopsis,
                        headerMessageId = msg.messageId
                    )
                } else {
                    // Preserve richer metadata if a repeated header arrives
                    if (existing.title.isBlank() && parsedHeader.title.isNotBlank()) {
                        existing.title = parsedHeader.title
                    }
                    if (existing.authors.isBlank() && parsedHeader.authors.isNotBlank()) {
                        existing.authors = parsedHeader.authors
                    }
                    if (existing.synopsis.isBlank() && parsedHeader.synopsis.isNotBlank()) {
                        existing.synopsis = parsedHeader.synopsis
                    }
                }
            }

            if (hasComicFile && format != null) {
                val rawFileName = msg.documentFileName!!.trim()
                val comicFile = TelegramComicFile(
                    messageId = msg.messageId,
                    fileId = msg.documentFileId ?: 0,
                    displayName = stripComicExtension(rawFileName),
                    originalFileName = rawFileName,
                    sizeBytes = (msg.documentSizeBytes ?: 0L).coerceAtLeast(0L),
                    format = format,
                    messageDateSec = msg.dateSec,
                    issueNumber = extractIssueNumber(rawFileName)
                )
                val targetBucket = currentSeriesKey?.let { seriesBuckets[it] }
                if (targetBucket != null) {
                    targetBucket.filesByMessageId[comicFile.messageId] = comicFile
                } else {
                    unassignedFiles[comicFile.messageId] = comicFile
                }
            }
        }

        val fileComparator = Comparator<TelegramComicFile> { a, b ->
            val numA = a.issueNumber
            val numB = b.issueNumber
            when {
                numA != null && numB != null -> {
                    val cmp = numA.compareTo(numB)
                    if (cmp != 0) cmp else a.displayName.lowercase(Locale.ROOT).compareTo(b.displayName.lowercase(Locale.ROOT))
                }
                numA != null -> -1
                numB != null -> 1
                else -> a.displayName.lowercase(Locale.ROOT).compareTo(b.displayName.lowercase(Locale.ROOT))
            }
        }

        val result = ArrayList<TelegramSeriesGroup>(seriesBuckets.size + 1)
        // Show series that actually contain supported comic files (most recent header first or chronological)
        for (bucket in seriesBuckets.values) {
            if (bucket.filesByMessageId.isEmpty()) continue
            val sortedFiles = bucket.filesByMessageId.values.sortedWith(fileComparator)
            result.add(
                TelegramSeriesGroup(
                    normalizedTag = bucket.normalizedTag,
                    displayHashtag = bucket.displayHashtag,
                    title = bucket.title,
                    authors = bucket.authors,
                    synopsis = bucket.synopsis,
                    headerMessageId = bucket.headerMessageId,
                    files = sortedFiles,
                    isUnassigned = false
                )
            )
        }

        // Always place unassigned ("Sin serie") at the very end of the list
        if (unassignedFiles.isNotEmpty()) {
            result.add(
                TelegramSeriesGroup(
                    normalizedTag = UNASSIGNED_TAG,
                    displayHashtag = "",
                    title = "",
                    authors = "",
                    synopsis = "",
                    headerMessageId = 0L,
                    files = unassignedFiles.values.sortedWith(fileComparator),
                    isUnassigned = true
                )
            )
        }

        return result
    }

    private fun humanizeHashtag(displayHashtag: String): String {
        val raw = displayHashtag.removePrefix("#").replace('_', ' ').trim()
        if (raw.isEmpty()) return ""
        return CAMEL_SPLIT_REGEX.replace(raw, " ").replace(Regex("\\s+"), " ").trim()
    }
}
