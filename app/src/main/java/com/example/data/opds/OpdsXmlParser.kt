package com.example.data.opds

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

object OpdsXmlParser {

    private const val REL_SUBSECTION = "subsection"
    private const val REL_NEXT = "next"
    private const val REL_THUMBNAIL = "http://opds-spec.org/image/thumbnail"
    private const val REL_IMAGE = "http://opds-spec.org/image"
    private const val REL_ACQUISITION_PREFIX = "http://opds-spec.org/acquisition"

    private val NON_NAVIGATION_RELS = setOf(
        "self", "start", "next", "previous", "prev", "first", "last", "search",
        "alternate", "up", REL_THUMBNAIL, REL_IMAGE
    )

    private val COUNT_IN_SUMMARY_REGEX = Regex(
        """(?i)\b(\d+)\s+(?:books?|issues?|volumes?|chapters?|comics?|files?|items?|n[uú]meros?|tomos?|cap[ií]tulos?)\b"""
    )

    private val ISSUE_NUMBER_IN_TITLE_REGEX = Regex(
        """(?i)(?:#\s*|issue\s+|vol\.?\s*|v\.?\s*|ch(?:apter)?\.?\s*|n[uú]m\.?\s*)(\d+(?:\.\d+)?)"""
    )

    private val EXTENT_BYTES_REGEX = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*(gb|mb|kb|b)?""")

    fun parse(inputStream: InputStream, baseUrl: String): OpdsFeed {
        val parser = Xml.newPullParser()
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        parser.setInput(inputStream, null)

        var feedTitle = ""
        var nextPageUrl: String? = null
        val entries = mutableListOf<OpdsEntry>()

        var inEntry = false
        var entryId = ""
        var entryTitle = ""
        var entrySummary = ""
        var entryNumber: String? = null
        var entryExtentBytes: Long? = null
        var entrySubsectionUrl: String? = null
        var entryFallbackNavUrl: String? = null
        var entrySubsectionCount: Int? = null
        var entryThumbUrl: String? = null
        var entryFallbackImageUrl: String? = null
        val acquisitionLinks = mutableListOf<AcquisitionCandidate>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val localName = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    if (!inEntry) {
                        when (localName) {
                            "title" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty() && feedTitle.isEmpty()) {
                                    feedTitle = text
                                }
                            }
                            "link" -> {
                                val rel = parser.getAttributeValue(null, "rel")?.trim()?.lowercase(Locale.ROOT).orEmpty()
                                val href = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                                if (rel == REL_NEXT && href.isNotEmpty() && nextPageUrl == null) {
                                    nextPageUrl = resolveHttpUrl(baseUrl, href)
                                }
                            }
                            "entry" -> {
                                inEntry = true
                                entryId = ""
                                entryTitle = ""
                                entrySummary = ""
                                entryNumber = null
                                entryExtentBytes = null
                                entrySubsectionUrl = null
                                entryFallbackNavUrl = null
                                entrySubsectionCount = null
                                entryThumbUrl = null
                                entryFallbackImageUrl = null
                                acquisitionLinks.clear()
                            }
                        }
                    } else {
                        when (localName) {
                            "id" -> entryId = safeNextText(parser).trim()
                            "title" -> entryTitle = safeNextText(parser).trim()
                            "summary", "content" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty() && entrySummary.isEmpty()) {
                                    entrySummary = text
                                }
                            }
                            "number", "position" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty() && entryNumber == null) {
                                    entryNumber = text
                                }
                            }
                            "extent" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty() && entryExtentBytes == null) {
                                    entryExtentBytes = parseExtentToBytes(text)
                                }
                            }
                            "link" -> {
                                val rel = parser.getAttributeValue(null, "rel")?.trim().orEmpty()
                                val relLower = rel.lowercase(Locale.ROOT)
                                val href = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                                val type = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                                val typeLower = type.lowercase(Locale.ROOT)
                                val lengthAttr = parser.getAttributeValue(null, "length")?.trim()?.toLongOrNull()
                                val linkTitle = parser.getAttributeValue(null, "title")?.trim()
                                val thrCount = readThreadCountAttribute(parser)
                                val resolvedHref = if (href.isNotEmpty()) resolveHttpUrl(baseUrl, href) else null

                                if (resolvedHref != null) {
                                    when {
                                        relLower == REL_THUMBNAIL -> {
                                            if (entryThumbUrl == null) entryThumbUrl = resolvedHref
                                        }
                                        relLower == REL_IMAGE -> {
                                            if (entryFallbackImageUrl == null) entryFallbackImageUrl = resolvedHref
                                        }
                                        relLower.startsWith(REL_ACQUISITION_PREFIX) -> {
                                            acquisitionLinks.add(
                                                AcquisitionCandidate(
                                                    url = resolvedHref,
                                                    mimeType = type.ifBlank { null },
                                                    lengthBytes = lengthAttr?.takeIf { it > 0L },
                                                    title = linkTitle?.takeIf { it.isNotBlank() }
                                                )
                                            )
                                        }
                                        relLower == REL_SUBSECTION -> {
                                            if (entrySubsectionUrl == null) {
                                                entrySubsectionUrl = resolvedHref
                                            }
                                            if (thrCount != null && entrySubsectionCount == null) {
                                                entrySubsectionCount = thrCount
                                            }
                                        }
                                        typeLower.contains("application/atom+xml") &&
                                            relLower !in NON_NAVIGATION_RELS -> {
                                            if (entryFallbackNavUrl == null) {
                                                entryFallbackNavUrl = resolvedHref
                                            }
                                            if (thrCount != null && entrySubsectionCount == null) {
                                                entrySubsectionCount = thrCount
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val localName = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    if (inEntry && localName == "entry") {
                        val bestAcquisition = pickBestAcquisition(acquisitionLinks)
                        val resolvedNavUrl = entrySubsectionUrl ?: entryFallbackNavUrl
                        val resolvedCount = entrySubsectionCount ?: extractCountFromText(entrySummary)
                        val resolvedIssueNumber = entryNumber ?: extractIssueNumberFromTitle(entryTitle)
                        val resolvedSize = bestAcquisition?.lengthBytes ?: entryExtentBytes
                        val fileNameHint = bestAcquisition?.let { deriveFileNameHint(it.url, it.title, entryTitle, it.mimeType) }

                        if (resolvedNavUrl != null || bestAcquisition != null) {
                            entries.add(
                                OpdsEntry(
                                    id = entryId.ifBlank {
                                        resolvedNavUrl ?: bestAcquisition?.url ?: "${entries.size}"
                                    },
                                    title = entryTitle.ifBlank { "Untitled" },
                                    subtitle = entrySummary.takeIf { it.isNotBlank() },
                                    issueNumber = resolvedIssueNumber,
                                    itemCount = resolvedCount,
                                    thumbnailUrl = entryThumbUrl ?: entryFallbackImageUrl,
                                    subsectionUrl = resolvedNavUrl,
                                    acquisitionUrl = bestAcquisition?.url,
                                    acquisitionMimeType = bestAcquisition?.mimeType,
                                    fileSizeBytes = resolvedSize,
                                    fileNameHint = fileNameHint
                                )
                            )
                        }
                        inEntry = false
                    }
                }
            }
            eventType = parser.next()
        }

        return OpdsFeed(
            title = feedTitle,
            entries = entries,
            nextPageUrl = nextPageUrl
        )
    }

    private data class AcquisitionCandidate(
        val url: String,
        val mimeType: String?,
        val lengthBytes: Long?,
        val title: String?
    )

    private fun pickBestAcquisition(candidates: List<AcquisitionCandidate>): AcquisitionCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { scoreAcquisition(it) }
    }

    private fun scoreAcquisition(c: AcquisitionCandidate): Int {
        val mime = c.mimeType?.lowercase(Locale.ROOT).orEmpty()
        val path = runCatching { URI(c.url).path?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        return when {
            mime.contains("comicbook+zip") || mime.contains("x-cbz") || path.endsWith(".cbz") -> 100
            mime.contains("comicbook-rar") || mime.contains("x-cbr") || path.endsWith(".cbr") -> 95
            mime.contains("application/pdf") || path.endsWith(".pdf") -> 90
            mime.contains("application/zip") -> 70
            mime.contains("application/x-rar") -> 65
            mime.contains("application/octet-stream") -> 50
            mime.contains("epub") -> 10
            else -> 30
        }
    }

    private fun readThreadCountAttribute(parser: XmlPullParser): Int? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)?.lowercase(Locale.ROOT)
            if (attrName == "count") {
                val parsed = parser.getAttributeValue(i)?.trim()?.toIntOrNull()
                if (parsed != null && parsed >= 0) return parsed
            }
        }
        return null
    }

    private fun extractCountFromText(text: String): Int? {
        if (text.isBlank()) return null
        val match = COUNT_IN_SUMMARY_REGEX.find(text) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()
    }

    private fun extractIssueNumberFromTitle(title: String): String? {
        if (title.isBlank()) return null
        val match = ISSUE_NUMBER_IN_TITLE_REGEX.find(title) ?: return null
        return match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private fun parseExtentToBytes(raw: String): Long? {
        val match = EXTENT_BYTES_REGEX.find(raw.trim()) ?: return null
        val number = match.groupValues.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull() ?: return null
        val unit = match.groupValues.getOrNull(2)?.lowercase(Locale.ROOT).orEmpty()
        val multiplier = when (unit) {
            "gb" -> 1024.0 * 1024.0 * 1024.0
            "mb" -> 1024.0 * 1024.0
            "kb" -> 1024.0
            else -> 1.0
        }
        return (number * multiplier).toLong().takeIf { it > 0L }
    }

    internal fun deriveFileNameHint(
        url: String,
        linkTitle: String?,
        entryTitle: String,
        mimeType: String?
    ): String {
        val ext = inferExtension(mimeType, url, linkTitle)
        val rawPathSegment = runCatching {
            val rawPath = URI(url).rawPath.orEmpty()
            val last = rawPath.substringAfterLast('/')
            if (last.isNotBlank()) URLDecoder.decode(last, "UTF-8") else ""
        }.getOrDefault("")

        val candidate = when {
            hasComicExtension(rawPathSegment) -> rawPathSegment
            !linkTitle.isNullOrBlank() && hasComicExtension(linkTitle) -> linkTitle
            else -> {
                val base = entryTitle.ifBlank { rawPathSegment.ifBlank { "comic" } }
                if (hasComicExtension(base)) base else "$base.$ext"
            }
        }
        return sanitizeFileName(candidate, ext)
    }

    internal fun hasComicExtension(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return lower.endsWith(".cbz") || lower.endsWith(".cbr") || lower.endsWith(".pdf")
    }

    internal fun inferExtension(mimeType: String?, url: String? = null, fileName: String? = null): String {
        val lowerName = fileName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val lowerUrl = url?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val lowerMime = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            lowerName.endsWith(".cbr") || lowerUrl.endsWith(".cbr") || lowerMime.contains("cbr") || lowerMime.contains("rar") -> "cbr"
            lowerName.endsWith(".pdf") || lowerUrl.endsWith(".pdf") || lowerMime.contains("pdf") -> "pdf"
            else -> "cbz"
        }
    }

    internal fun sanitizeFileName(rawName: String, fallbackExt: String = "cbz"): String {
        val leaf = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("..", "_")
            .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        val base = leaf.ifBlank { "comic.$fallbackExt" }
        return if (hasComicExtension(base)) base else "$base.$fallbackExt"
    }

    internal fun resolveHttpUrl(baseUrl: String, rawHref: String): String? {
        val trimmed = rawHref.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val resolved = URL(URL(baseUrl), trimmed)
            val protocol = resolved.protocol.lowercase(Locale.ROOT)
            if (protocol != "http" && protocol != "https") {
                null
            } else {
                resolved.toString()
            }
        }.getOrNull()
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return runCatching { parser.nextText().orEmpty() }.getOrDefault("")
    }
}
