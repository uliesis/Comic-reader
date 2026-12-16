package com.example.data.opds

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Parser for OPDS 2.0 JSON catalogs (e.g., Open Library, Readium Web Publication Manifest OPDS).
 * OPDS 1 XML continues to be parsed separately by [OpdsXmlParser].
 */
object OpdsJsonParser {

    private val ISSUE_NUMBER_IN_TITLE_REGEX = Regex(
        """(?i)(?:#\s*|issue\s+|vol\.?\s*|v\.?\s*|ch(?:apter)?\.?\s*|n[uú]m\.?\s*)(\d+(?:\.\d+)?)"""
    )

    fun parse(jsonText: String, baseUrl: String): OpdsFeed {
        val trimmed = jsonText.trimStart('\uFEFF').trim()
        val root = JSONObject(trimmed)

        val rootMetadata = root.optJSONObject("metadata")
        val feedTitle = optCleanString(rootMetadata, "title")
            .ifBlank { optCleanString(root, "title") }

        val feedLinks = parseTopLevelLinks(root.optJSONArray("links"), baseUrl)
        val entries = mutableListOf<OpdsEntry>()

        // 1) navigation (categories / series)
        parseNavigationArray(root.optJSONArray("navigation"), baseUrl, entries, idPrefix = "nav")

        // 2) publications (books / issues)
        parsePublicationsArray(root.optJSONArray("publications"), baseUrl, entries, idPrefix = "pub")

        // 3) groups (each group as a section with its title and nested navigation/publications)
        val groups = root.optJSONArray("groups")
        if (groups != null) {
            for (gIdx in 0 until groups.length()) {
                val groupObj = groups.optJSONObject(gIdx) ?: continue
                val groupMeta = groupObj.optJSONObject("metadata")
                val groupTitle = optCleanString(groupMeta, "title")
                    .ifBlank { optCleanString(groupObj, "title") }
                val groupLinks = parseTopLevelLinks(groupObj.optJSONArray("links"), baseUrl)
                val groupHref = groupLinks.selfUrl
                    ?: groupLinks.alternateNavUrl
                    ?: groupLinks.startUrl

                val groupEntries = mutableListOf<OpdsEntry>()
                parseNavigationArray(
                    groupObj.optJSONArray("navigation"),
                    baseUrl,
                    groupEntries,
                    idPrefix = "grp-$gIdx-nav"
                )
                parsePublicationsArray(
                    groupObj.optJSONArray("publications"),
                    baseUrl,
                    groupEntries,
                    idPrefix = "grp-$gIdx-pub"
                )

                if (groupEntries.isNotEmpty()) {
                    if (groupTitle.isNotEmpty()) {
                        entries.add(
                            OpdsEntry(
                                id = "grp-$gIdx-header-$groupTitle",
                                title = groupTitle,
                                subsectionUrl = groupHref,
                                isSectionHeader = true
                            )
                        )
                    }
                    entries.addAll(groupEntries)
                } else if (groupTitle.isNotEmpty() && groupHref != null) {
                    entries.add(
                        OpdsEntry(
                            id = "grp-$gIdx-$groupHref",
                            title = groupTitle,
                            itemCount = optPositiveInt(groupMeta, "numberOfItems"),
                            subsectionUrl = groupHref
                        )
                    )
                }
            }
        }

        return OpdsFeed(
            title = feedTitle,
            entries = entries,
            nextPageUrl = feedLinks.nextUrl,
            selfUrl = feedLinks.selfUrl,
            startUrl = feedLinks.startUrl
        )
    }

    private data class FeedLinkSet(
        val selfUrl: String? = null,
        val startUrl: String? = null,
        val nextUrl: String? = null,
        val alternateNavUrl: String? = null
    )

    private fun parseTopLevelLinks(linksArray: JSONArray?, baseUrl: String): FeedLinkSet {
        if (linksArray == null) return FeedLinkSet()
        var selfUrl: String? = null
        var startUrl: String? = null
        var nextUrl: String? = null
        var alternateNavUrl: String? = null

        for (i in 0 until linksArray.length()) {
            val link = linksArray.optJSONObject(i) ?: continue
            if (link.optBoolean("templated", false)) continue
            val rawHref = optCleanString(link, "href")
            if (rawHref.isEmpty() || isUriTemplate(rawHref)) continue
            val resolved = OpdsXmlParser.resolveHttpUrl(baseUrl, rawHref) ?: continue
            val rels = extractRels(link)
            val typeLower = optCleanString(link, "type").lowercase(Locale.ROOT)

            if ("next" in rels && nextUrl == null) nextUrl = resolved
            if ("self" in rels && selfUrl == null) selfUrl = resolved
            if ("start" in rels && startUrl == null) startUrl = resolved
            if (("subsection" in rels || typeLower.contains("opds+json")) &&
                "next" !in rels && "previous" !in rels && "prev" !in rels &&
                alternateNavUrl == null
            ) {
                alternateNavUrl = resolved
            }
        }
        return FeedLinkSet(
            selfUrl = selfUrl,
            startUrl = startUrl,
            nextUrl = nextUrl,
            alternateNavUrl = alternateNavUrl
        )
    }

    private fun parseNavigationArray(
        navArray: JSONArray?,
        baseUrl: String,
        out: MutableList<OpdsEntry>,
        idPrefix: String
    ) {
        if (navArray == null) return
        for (i in 0 until navArray.length()) {
            val item = navArray.optJSONObject(i) ?: continue
            if (item.optBoolean("templated", false)) continue
            val rawHref = optCleanString(item, "href")
            val resolvedHref = if (rawHref.isNotEmpty() && !isUriTemplate(rawHref)) {
                OpdsXmlParser.resolveHttpUrl(baseUrl, rawHref)
            } else {
                null
            }

            val itemMeta = item.optJSONObject("metadata")
            val title = optCleanString(item, "title")
                .ifBlank { optCleanString(itemMeta, "title") }
            if (resolvedHref == null && title.isEmpty()) continue

            val props = item.optJSONObject("properties")
            val count = optPositiveInt(item, "numberOfItems")
                ?: optPositiveInt(itemMeta, "numberOfItems")
                ?: optPositiveInt(props, "numberOfItems")
            val subtitle = optCleanString(item, "subtitle")
                .ifBlank { optCleanString(item, "description") }
                .takeIf { it.isNotEmpty() }
            val thumb = extractCoverUrl(item, baseUrl)

            out.add(
                OpdsEntry(
                    id = optCleanString(item, "id").ifBlank { "$idPrefix-$i-${resolvedHref.orEmpty()}" },
                    title = title,
                    subtitle = subtitle,
                    itemCount = count,
                    thumbnailUrl = thumb,
                    subsectionUrl = resolvedHref
                )
            )
        }
    }

    private fun parsePublicationsArray(
        pubsArray: JSONArray?,
        baseUrl: String,
        out: MutableList<OpdsEntry>,
        idPrefix: String
    ) {
        if (pubsArray == null) return
        for (i in 0 until pubsArray.length()) {
            val pub = pubsArray.optJSONObject(i) ?: continue
            val metadata = pub.optJSONObject("metadata")
            val title = optCleanString(metadata, "title")
                .ifBlank { optCleanString(pub, "title") }
            val authors = extractAuthors(metadata)
            val subtitle = authors
                ?: optCleanString(metadata, "subtitle").takeIf { it.isNotEmpty() }
                ?: optCleanString(metadata, "description").takeIf { it.isNotEmpty() }
            val pubId = optCleanString(metadata, "identifier")
                .ifBlank { optCleanString(pub, "id") }
            val issueNum = optCleanString(metadata, "number").takeIf { it.isNotEmpty() }
                ?: optCleanString(metadata, "position").takeIf { it.isNotEmpty() }
                ?: extractIssueNumberFromTitle(title)

            val thumbUrl = extractCoverUrl(pub, baseUrl)
            val acqCandidates = mutableListOf<AcquisitionCandidate>()
            var fallbackNavUrl: String? = null

            val linksArray = pub.optJSONArray("links")
            if (linksArray != null) {
                for (lIdx in 0 until linksArray.length()) {
                    val link = linksArray.optJSONObject(lIdx) ?: continue
                    if (link.optBoolean("templated", false)) continue
                    val rawHref = optCleanString(link, "href")
                    if (rawHref.isEmpty() || isUriTemplate(rawHref)) continue
                    val resolvedHref = OpdsXmlParser.resolveHttpUrl(baseUrl, rawHref) ?: continue

                    val rels = extractRels(link)
                    val type = optCleanString(link, "type").ifBlank { null }
                    val linkTitle = optCleanString(link, "title").ifBlank { null }
                    val linkProps = link.optJSONObject("properties")
                    val sizeBytes = optPositiveLong(link, "length")
                        ?: optPositiveLong(link, "size")
                        ?: optPositiveLong(linkProps, "size")
                        ?: optPositiveLong(linkProps, "length")

                    val isAcqRel = rels.any { rel ->
                        rel == "acquisition" ||
                            rel.startsWith("acquisition/") ||
                            rel.startsWith("http://opds-spec.org/acquisition")
                    }
                    if (isAcqRel) {
                        acqCandidates.add(
                            AcquisitionCandidate(
                                url = resolvedHref,
                                mimeType = type,
                                lengthBytes = sizeBytes,
                                title = linkTitle,
                                rels = rels
                            )
                        )
                    } else if (fallbackNavUrl == null &&
                        ("subsection" in rels || (type?.lowercase(Locale.ROOT)?.contains("opds+json") == true && "self" !in rels))
                    ) {
                        fallbackNavUrl = resolvedHref
                    }
                }
            }

            val bestAcq = pickBestAcquisition(acqCandidates)
            if (bestAcq == null && fallbackNavUrl == null && title.isEmpty()) continue

            val fileNameHint = bestAcq?.let {
                if (OpdsClient.isSupportedFormat(it.mimeType, it.url, it.title)) {
                    deriveFileNameHint(it.url, it.title, title, it.mimeType)
                } else {
                    null
                }
            }

            out.add(
                OpdsEntry(
                    id = pubId.ifBlank { "$idPrefix-$i-${bestAcq?.url ?: fallbackNavUrl.orEmpty()}" },
                    title = title,
                    subtitle = subtitle,
                    issueNumber = issueNum,
                    thumbnailUrl = thumbUrl,
                    subsectionUrl = if (bestAcq == null) fallbackNavUrl else null,
                    acquisitionUrl = bestAcq?.url,
                    acquisitionMimeType = bestAcq?.mimeType,
                    fileSizeBytes = bestAcq?.lengthBytes,
                    fileNameHint = fileNameHint
                )
            )
        }
    }

    private data class AcquisitionCandidate(
        val url: String,
        val mimeType: String?,
        val lengthBytes: Long?,
        val title: String?,
        val rels: Set<String>
    )

    private fun pickBestAcquisition(candidates: List<AcquisitionCandidate>): AcquisitionCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { scoreAcquisition(it) }
    }

    private fun scoreAcquisition(c: AcquisitionCandidate): Int {
        val mime = c.mimeType?.lowercase(Locale.ROOT).orEmpty()
        val path = runCatching { URI(c.url).path?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        val relBonus = when {
            c.rels.any { it == "acquisition" || it == "http://opds-spec.org/acquisition" || it.endsWith("/open-access") } -> 20
            c.rels.any { it.endsWith("/sample") } -> 5
            else -> 0
        }
        val formatScore = when {
            mime.contains("comicbook+zip") || mime.contains("x-cbz") || path.endsWith(".cbz") -> 120
            mime.contains("comicbook-rar") || mime.contains("x-cbr") || path.endsWith(".cbr") -> 115
            mime.contains("application/pdf") || mime.contains("/pdf") || path.endsWith(".pdf") -> 110
            mime.contains("epub") || path.endsWith(".epub") -> 105
            OpdsClient.isExplicitlyUnsupportedFormat(mime, path, c.title) -> -50
            mime.contains("application/zip") -> 60
            mime.contains("application/x-rar") -> 55
            mime.contains("application/octet-stream") -> 40
            mime.isBlank() -> 30
            else -> -40
        }
        return formatScore + relBonus
    }

    private fun extractCoverUrl(container: JSONObject, baseUrl: String): String? {
        val images = container.optJSONArray("images")
        if (images != null) {
            var bestUrl: String? = null
            var bestScore = Int.MIN_VALUE
            for (i in 0 until images.length()) {
                val img = images.optJSONObject(i) ?: continue
                val href = optCleanString(img, "href")
                val resolved = OpdsXmlParser.resolveHttpUrl(baseUrl, href) ?: continue
                val rels = extractRels(img)
                val width = optPositiveInt(img, "width")
                val score = when {
                    "http://opds-spec.org/image/thumbnail" in rels || "thumbnail" in rels -> 100
                    width != null && width in 80..450 -> 80
                    else -> 50
                }
                if (score > bestScore) {
                    bestScore = score
                    bestUrl = resolved
                }
            }
            if (bestUrl != null) return bestUrl
        }

        val iconObj = container.optJSONObject("icon")
        if (iconObj != null) {
            OpdsXmlParser.resolveHttpUrl(baseUrl, optCleanString(iconObj, "href"))?.let { return it }
        }

        val links = container.optJSONArray("links")
        if (links != null) {
            var fallbackImage: String? = null
            for (i in 0 until links.length()) {
                val link = links.optJSONObject(i) ?: continue
                val rels = extractRels(link)
                val resolved = OpdsXmlParser.resolveHttpUrl(baseUrl, optCleanString(link, "href")) ?: continue
                if ("http://opds-spec.org/image/thumbnail" in rels || "thumbnail" in rels) {
                    return resolved
                }
                if (fallbackImage == null && ("http://opds-spec.org/image" in rels || "cover" in rels)) {
                    fallbackImage = resolved
                }
            }
            if (fallbackImage != null) return fallbackImage
        }
        return null
    }

    private fun extractAuthors(metadata: JSONObject?): String? {
        if (metadata == null) return null
        val key = when {
            metadata.has("author") && !metadata.isNull("author") -> "author"
            metadata.has("authors") && !metadata.isNull("authors") -> "authors"
            else -> return null
        }
        val raw = metadata.opt(key) ?: return null
        val names = mutableListOf<String>()
        when (raw) {
            is String -> raw.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }?.let { names.add(it) }
            is JSONObject -> optCleanString(raw, "name").takeIf { it.isNotEmpty() }?.let { names.add(it) }
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    when (val el = raw.opt(i)) {
                        is String -> el.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }?.let { names.add(it) }
                        is JSONObject -> optCleanString(el, "name").takeIf { it.isNotEmpty() }?.let { names.add(it) }
                    }
                }
            }
        }
        return names.distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private fun extractRels(obj: JSONObject): Set<String> {
        if (!obj.has("rel") || obj.isNull("rel")) return emptySet()
        val raw = obj.opt("rel") ?: return emptySet()
        return when (raw) {
            is String -> raw.trim().lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() && it != "null" }
                ?.let { setOf(it) }
                ?: emptySet()
            is JSONArray -> buildSet {
                for (i in 0 until raw.length()) {
                    if (raw.isNull(i)) continue
                    val v = raw.optString(i, "").trim().lowercase(Locale.ROOT)
                    if (v.isNotEmpty() && v != "null") add(v)
                }
            }
            else -> emptySet()
        }
    }

    private fun deriveFileNameHint(
        url: String,
        linkTitle: String?,
        entryTitle: String,
        mimeType: String?
    ): String {
        val ext = OpdsClient.inferSupportedExtension(mimeType, url, linkTitle)
        val rawPathSegment = runCatching {
            val rawPath = URI(url).rawPath.orEmpty()
            val last = rawPath.substringAfterLast('/')
            if (last.isNotBlank()) URLDecoder.decode(last, "UTF-8") else ""
        }.getOrDefault("")

        val candidate = when {
            OpdsClient.hasSupportedExtension(rawPathSegment) -> rawPathSegment
            !linkTitle.isNullOrBlank() && OpdsClient.hasSupportedExtension(linkTitle) -> linkTitle
            else -> {
                val base = entryTitle.ifBlank { rawPathSegment.ifBlank { "book" } }
                if (OpdsClient.hasSupportedExtension(base)) base else "$base.$ext"
            }
        }
        return OpdsClient.sanitizeSupportedFileName(candidate, ext)
    }

    private fun extractIssueNumberFromTitle(title: String): String? {
        if (title.isBlank()) return null
        val match = ISSUE_NUMBER_IN_TITLE_REGEX.find(title) ?: return null
        return match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private fun optCleanString(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        val value = obj.opt(key) ?: return ""
        val text = value.toString().trim()
        return if (text.equals("null", ignoreCase = true)) "" else text
    }

    private fun optPositiveInt(obj: JSONObject?, key: String): Int? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val value = obj.optInt(key, -1)
        return value.takeIf { it >= 0 }
    }

    private fun optPositiveLong(obj: JSONObject?, key: String): Long? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val value = obj.optLong(key, -1L)
        return value.takeIf { it > 0L }
    }

    private fun isUriTemplate(href: String): Boolean {
        return href.contains('{') && href.contains('}')
    }
}
