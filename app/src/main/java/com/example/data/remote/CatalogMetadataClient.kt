package com.example.data.remote

import com.example.BuildConfig
import com.example.model.ExploreSource
import com.example.model.IssueNumberUtils
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesDetailResult
import com.example.model.RemoteSeriesSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.min

class MissingComicVineApiKeyException : IllegalStateException(MESSAGE) {
    companion object {
        const val MESSAGE = "Pon tu API key en Ajustes para buscar en Comic Vine"
    }
}

data class HttpResponsePayload(
    val code: Int,
    val body: String
)

data class ComicVineIssueExtraMetadata(
    val description: String?,
    val startYear: String,
    val releaseDate: String,
    val publisher: String
)

interface CatalogHttpExecutor {
    fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponsePayload
    fun postJson(url: String, jsonBody: String, headers: Map<String, String> = emptyMap()): HttpResponsePayload
}

class UrlConnectionCatalogHttpExecutor : CatalogHttpExecutor {
    override fun get(url: String, headers: Map<String, String>): HttpResponsePayload {
        return executeRequest(url = url, method = "GET", jsonBody = null, headers = headers)
    }

    override fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponsePayload {
        return executeRequest(url = url, method = "POST", jsonBody = jsonBody, headers = headers)
    }

    private fun executeRequest(
        url: String,
        method: String,
        jsonBody: String?,
        headers: Map<String, String>
    ): HttpResponsePayload {
        var currentUrl = url
        var redirects = 0
        while (redirects < MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PanelFlow-Android/${BuildConfig.VERSION_NAME}")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (jsonBody != null) {
                    conn.outputStream.use { out ->
                        out.write(jsonBody.toByteArray(Charsets.UTF_8))
                    }
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isNotEmpty()) {
                        currentUrl = URL(URL(currentUrl), location).toString()
                        redirects++
                        continue
                    }
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return HttpResponsePayload(code = code, body = body)
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones al consultar el catálogo")
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_REDIRECTS = 4
    }
}

class CatalogMetadataClient(
    private val http: CatalogHttpExecutor = UrlConnectionCatalogHttpExecutor()
) {

    suspend fun searchSeries(
        query: String,
        source: ExploreSource,
        comicVineApiKey: String?
    ): List<RemoteSeriesSummary> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        when (source) {
            ExploreSource.COMIC_VINE -> {
                val key = comicVineApiKey?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw MissingComicVineApiKeyException()
                searchComicVine(cleanQuery, key)
            }
            ExploreSource.MANGA_UPDATES -> {
                searchMangaUpdates(cleanQuery)
            }
        }
    }

    suspend fun fetchSeriesDetail(
        series: RemoteSeriesSummary,
        comicVineApiKey: String?
    ): RemoteSeriesDetailResult = withContext(Dispatchers.IO) {
        when (series.source) {
            ExploreSource.COMIC_VINE -> {
                val key = comicVineApiKey?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw MissingComicVineApiKeyException()
                fetchComicVineSeriesDetail(series, key)
            }
            ExploreSource.MANGA_UPDATES -> {
                fetchMangaUpdatesSeriesDetail(series)
            }
        }
    }

    suspend fun lookupComicVineIssueCoversForSeries(
        seriesTitle: String,
        apiKey: String
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanTitle = seriesTitle.trim()
        if (cleanKey.isEmpty() || cleanTitle.isEmpty()) return@withContext emptyMap()

        runCatching {
            val matches = searchComicVine(cleanTitle, cleanKey)
            val bestSeries = matches.firstOrNull {
                it.title.equals(cleanTitle, ignoreCase = true)
            } ?: matches.firstOrNull() ?: return@runCatching emptyMap()

            val detail = fetchComicVineSeriesDetail(bestSeries, cleanKey, maxIssues = 200)
            val map = HashMap<String, String>(detail.issues.size)
            for (issue in detail.issues) {
                val cover = issue.coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val normNum = IssueNumberUtils.normalizeIssueNumber(issue.issueNumber).lowercase()
                if (normNum.isNotEmpty() && normNum !in map) {
                    map[normNum] = cover
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    suspend fun fetchComicVineIssueMetadata(
        externalIssueId: String,
        externalSeriesId: String,
        apiKey: String
    ): ComicVineIssueExtraMetadata? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext null
        val encodedKey = URLEncoder.encode(cleanKey, Charsets.UTF_8.name())

        var synopsis = ""
        var releaseDate = ""
        var startYear = ""
        var publisher = ""
        var resolvedSeriesId = externalSeriesId.trim()

        val numericIssueId = externalIssueId.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        if (numericIssueId != null) {
            runCatching {
                val issueUrl = "$COMIC_VINE_BASE/issue/4000-$numericIssueId/?api_key=$encodedKey&format=json&field_list=id,name,issue_number,cover_date,store_date,deck,description,volume"
                val response = safeExecute("Comic Vine") { http.get(issueUrl) }
                val json = parseComicVineJson(response)
                val obj = json.optJSONObject("results")
                if (obj != null) {
                    val rawDeck = obj.optString("deck", "").takeIf { it != "null" }.orEmpty()
                    val rawDesc = obj.optString("description", "").takeIf { it != "null" }.orEmpty()
                    synopsis = combineComicVineSynopsis(rawDeck, rawDesc)
                    val coverDate = obj.optString("cover_date", "").takeIf { it != "null" }.orEmpty().trim()
                    val storeDate = obj.optString("store_date", "").takeIf { it != "null" }.orEmpty().trim()
                    releaseDate = storeDate.ifBlank { coverDate }
                    if (resolvedSeriesId.isBlank()) {
                        resolvedSeriesId = obj.optJSONObject("volume")?.opt("id")?.toString()?.trim().orEmpty()
                    }
                }
            }
        }

        val numericSeriesId = resolvedSeriesId.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        if (numericSeriesId != null && (synopsis.isBlank() || startYear.isBlank() || publisher.isBlank())) {
            runCatching {
                val volUrl = "$COMIC_VINE_BASE/volume/4050-$numericSeriesId/?api_key=$encodedKey&format=json&field_list=id,name,start_year,publisher,deck,description"
                val response = safeExecute("Comic Vine") { http.get(volUrl) }
                val json = parseComicVineJson(response)
                val obj = json.optJSONObject("results")
                if (obj != null) {
                    if (synopsis.isBlank()) {
                        val rawDeck = obj.optString("deck", "").takeIf { it != "null" }.orEmpty()
                        val rawDesc = obj.optString("description", "").takeIf { it != "null" }.orEmpty()
                        synopsis = combineComicVineSynopsis(rawDeck, rawDesc)
                    }
                    if (startYear.isBlank()) {
                        startYear = obj.optString("start_year", "").takeIf { it != "null" }.orEmpty().trim()
                    }
                    if (publisher.isBlank()) {
                        publisher = decodeHtmlEntities(
                            obj.optJSONObject("publisher")?.optString("name", "").orEmpty()
                        ).trim()
                    }
                }
            }
        }

        if (synopsis.isBlank() && startYear.isBlank() && releaseDate.isBlank() && publisher.isBlank()) {
            null
        } else {
            ComicVineIssueExtraMetadata(
                description = synopsis.takeIf { it.isNotBlank() },
                startYear = startYear,
                releaseDate = releaseDate,
                publisher = publisher
            )
        }
    }

    internal fun searchComicVine(query: String, apiKey: String): List<RemoteSeriesSummary> {
        val encodedQuery = URLEncoder.encode(query, Charsets.UTF_8.name())
        val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
        val url = "$COMIC_VINE_BASE/search/?api_key=$encodedKey&format=json&resources=volume&query=$encodedQuery&limit=20&field_list=id,name,start_year,count_of_issues,publisher,image,deck,description"
        val response = safeExecute("Comic Vine") { http.get(url) }
        val json = parseComicVineJson(response)
        val results = json.optJSONArray("results") ?: return emptyList()

        return buildList(results.length()) {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val id = obj.opt("id")?.toString()?.trim().orEmpty()
                val title = decodeHtmlEntities(obj.optString("name", "")).trim()
                if (id.isEmpty() || title.isEmpty()) continue
                val publisherObj = obj.optJSONObject("publisher")
                val publisher = decodeHtmlEntities(publisherObj?.optString("name", "").orEmpty()).trim()
                val startYear = obj.optString("start_year", "").takeIf { it != "null" }.orEmpty().trim()
                val issueCount = obj.optInt("count_of_issues", 0).coerceAtLeast(0)
                val coverUrl = extractComicVineImageUrl(obj.optJSONObject("image"))
                val rawDeck = obj.optString("deck", "").takeIf { it != "null" }.orEmpty()
                val rawDesc = obj.optString("description", "").takeIf { it != "null" }.orEmpty()
                val desc = combineComicVineSynopsis(rawDeck, rawDesc)
                add(
                    RemoteSeriesSummary(
                        source = ExploreSource.COMIC_VINE,
                        externalId = id,
                        title = title,
                        publisher = publisher,
                        startYear = startYear,
                        issueCount = issueCount,
                        coverUrl = coverUrl,
                        description = desc.takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }

    internal fun fetchComicVineSeriesDetail(
        series: RemoteSeriesSummary,
        apiKey: String,
        maxIssues: Int = MAX_COMIC_VINE_ISSUES
    ): RemoteSeriesDetailResult {
        val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
        val encodedVolumeId = URLEncoder.encode(series.externalId, Charsets.UTF_8.name())
        val collected = ArrayList<RemoteIssueItem>()
        var offset = 0
        var totalExpected = Int.MAX_VALUE

        while (offset < totalExpected && collected.size < maxIssues) {
            val pageSize = min(COMIC_VINE_PAGE_SIZE, maxIssues - collected.size)
            val url = "$COMIC_VINE_BASE/issues/?api_key=$encodedKey&format=json&filter=volume:$encodedVolumeId&sort=issue_number:asc&limit=$pageSize&offset=$offset&field_list=id,issue_number,name,cover_date,store_date,image,deck,description"
            val response = safeExecute("Comic Vine") { http.get(url) }
            val json = parseComicVineJson(response)
            val totalResults = json.optInt("number_of_total_results", 0)
            if (totalResults > 0) {
                totalExpected = totalResults
            }
            val results = json.optJSONArray("results") ?: break
            if (results.length() == 0) break

            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val issueId = obj.opt("id")?.toString()?.trim().orEmpty()
                if (issueId.isEmpty()) continue
                val rawIssueNum = obj.optString("issue_number", "").takeIf { it != "null" }.orEmpty().trim()
                val rawName = obj.optString("name", "").takeIf { it != "null" }.orEmpty()
                val cleanTitle = decodeHtmlEntities(rawName).trim()
                val coverDate = obj.optString("cover_date", "").takeIf { it != "null" }.orEmpty().trim()
                val storeDate = obj.optString("store_date", "").takeIf { it != "null" }.orEmpty().trim()
                val releaseDate = storeDate.ifBlank { coverDate }
                val coverUrl = extractComicVineImageUrl(obj.optJSONObject("image"))
                val rawDeck = obj.optString("deck", "").takeIf { it != "null" }.orEmpty()
                val rawDesc = obj.optString("description", "").takeIf { it != "null" }.orEmpty()
                val desc = combineComicVineSynopsis(rawDeck, rawDesc)
                val displayTitle = when {
                    cleanTitle.isNotBlank() -> cleanTitle
                    rawIssueNum.isNotBlank() -> "${series.title} #$rawIssueNum"
                    else -> series.title
                }
                collected.add(
                    RemoteIssueItem(
                        source = ExploreSource.COMIC_VINE,
                        externalSeriesId = series.externalId,
                        externalIssueId = issueId,
                        seriesTitle = series.title,
                        publisher = series.publisher,
                        issueNumber = rawIssueNum,
                        title = displayTitle,
                        releaseDate = releaseDate,
                        coverUrl = coverUrl,
                        description = desc.takeIf { it.isNotBlank() } ?: series.description
                    )
                )
            }

            val returnedCount = results.length()
            if (returnedCount < pageSize) break
            offset += returnedCount
        }

        val sortedIssues = collected.sortedWith { a, b ->
            IssueNumberUtils.compareIssues(
                numA = a.issueNumber,
                dateA = a.releaseDate,
                titleA = a.title,
                numB = b.issueNumber,
                dateB = b.releaseDate,
                titleB = b.title
            )
        }
        val updatedSeries = if (series.issueCount == 0 && sortedIssues.isNotEmpty()) {
            series.copy(issueCount = sortedIssues.size)
        } else {
            series
        }
        return RemoteSeriesDetailResult(series = updatedSeries, issues = sortedIssues)
    }

    internal fun searchMangaUpdates(query: String): List<RemoteSeriesSummary> {
        val payload = JSONObject().apply {
            put("search", query)
            put("page", 1)
            put("perpage", 20)
        }.toString()
        val response = safeExecute("MangaUpdates") {
            http.postJson("$MANGA_UPDATES_BASE/series/search", payload)
        }
        if (response.code !in 200..299) {
            throw IOException("MangaUpdates respondió con error HTTP ${response.code}")
        }
        val root = runCatching { JSONObject(response.body) }
            .getOrElse { throw IOException("Respuesta inválida de MangaUpdates") }
        val results = root.optJSONArray("results") ?: return emptyList()

        return buildList(results.length()) {
            for (i in 0 until results.length()) {
                val entry = results.optJSONObject(i) ?: continue
                val record = entry.optJSONObject("record") ?: entry
                val id = record.opt("series_id")?.toString()?.trim().orEmpty()
                val title = decodeHtmlEntities(record.optString("title", "")).trim()
                if (id.isEmpty() || title.isEmpty()) continue
                val year = record.optString("year", "").takeIf { it != "null" }.orEmpty().trim()
                val publisher = extractMangaUpdatesPublisher(record)
                val issueCount = extractMangaUpdatesCount(record)
                val coverUrl = extractMangaUpdatesImageUrl(record.optJSONObject("image"))
                val rawDesc = record.optString("description", "").takeIf { it != "null" }.orEmpty()
                val desc = cleanHtmlDescription(rawDesc)
                add(
                    RemoteSeriesSummary(
                        source = ExploreSource.MANGA_UPDATES,
                        externalId = id,
                        title = title,
                        publisher = publisher,
                        startYear = year,
                        issueCount = issueCount,
                        coverUrl = coverUrl,
                        description = desc.takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }

    internal fun fetchMangaUpdatesSeriesDetail(series: RemoteSeriesSummary): RemoteSeriesDetailResult {
        val encodedId = URLEncoder.encode(series.externalId, Charsets.UTF_8.name())
        val response = safeExecute("MangaUpdates") {
            http.get("$MANGA_UPDATES_BASE/series/$encodedId")
        }
        if (response.code !in 200..299) {
            throw IOException("MangaUpdates respondió con error HTTP ${response.code}")
        }
        val detailJson = runCatching { JSONObject(response.body) }
            .getOrElse { throw IOException("Respuesta inválida de MangaUpdates") }

        val resolvedTitle = decodeHtmlEntities(detailJson.optString("title", series.title))
            .trim()
            .ifBlank { series.title }
        val resolvedPublisher = extractMangaUpdatesPublisher(detailJson).ifBlank { series.publisher }
        val resolvedYear = detailJson.optString("year", series.startYear)
            .takeIf { it != "null" }
            .orEmpty()
            .trim()
            .ifBlank { series.startYear }
        val resolvedCover = extractMangaUpdatesImageUrl(detailJson.optJSONObject("image")) ?: series.coverUrl
        val rawDesc = detailJson.optString("description", "").takeIf { it != "null" }.orEmpty()
        val resolvedDesc = cleanHtmlDescription(rawDesc).takeIf { it.isNotBlank() } ?: series.description

        val releaseDatesByChapter = fetchMangaUpdatesReleaseDatesBestEffort(series.externalId)
        val countFromRecord = extractMangaUpdatesCount(detailJson)
        val maxFromReleases = releaseDatesByChapter.keys.maxOrNull() ?: 0
        val totalIssues = maxOf(countFromRecord, series.issueCount, maxFromReleases)
            .coerceAtMost(MAX_MANGA_UPDATES_CHAPTERS)

        val issues = if (totalIssues > 0) {
            (1..totalIssues).map { chapterNum ->
                val numStr = chapterNum.toString()
                val releaseDate = releaseDatesByChapter[chapterNum].orEmpty()
                RemoteIssueItem(
                    source = ExploreSource.MANGA_UPDATES,
                    externalSeriesId = series.externalId,
                    externalIssueId = "ch-$chapterNum",
                    seriesTitle = resolvedTitle,
                    publisher = resolvedPublisher,
                    issueNumber = numStr,
                    title = "$resolvedTitle #$numStr",
                    releaseDate = releaseDate,
                    coverUrl = resolvedCover,
                    description = resolvedDesc
                )
            }
        } else {
            emptyList()
        }

        val updatedSummary = series.copy(
            title = resolvedTitle,
            publisher = resolvedPublisher,
            startYear = resolvedYear,
            issueCount = totalIssues,
            coverUrl = resolvedCover,
            description = resolvedDesc
        )
        return RemoteSeriesDetailResult(
            series = updatedSummary,
            issues = issues
        )
    }

    private fun fetchMangaUpdatesReleaseDatesBestEffort(seriesId: String): Map<Int, String> {
        val numericId = seriesId.toLongOrNull() ?: return emptyMap()
        return runCatching {
            val payload = JSONObject().apply {
                put("search", numericId.toString())
                put("search_type", "series")
                put("page", 1)
                put("perpage", 100)
            }.toString()
            val response = http.postJson("$MANGA_UPDATES_BASE/releases/search", payload)
            if (response.code !in 200..299) return@runCatching emptyMap()
            val root = JSONObject(response.body)
            val results = root.optJSONArray("results") ?: return@runCatching emptyMap()
            val map = HashMap<Int, String>()
            for (i in 0 until results.length()) {
                val entry = results.optJSONObject(i) ?: continue
                val record = entry.optJSONObject("record") ?: entry
                val rawChapter = record.optString("chapter", "").trim()
                val releaseDate = record.optString("release_date", "").takeIf { it != "null" }.orEmpty().trim()
                if (rawChapter.isBlank()) continue
                val chapterInt = rawChapter.toDoubleOrNull()?.toInt() ?: continue
                if (chapterInt > 0 && releaseDate.isNotEmpty() && chapterInt !in map) {
                    map[chapterInt] = releaseDate
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun parseComicVineJson(response: HttpResponsePayload): JSONObject {
        if (response.code == 401 || response.code == 403) {
            throw IOException("API key de Comic Vine inválida o sin permisos (HTTP ${response.code})")
        }
        if (response.code == 429) {
            throw IOException("Límite de peticiones de Comic Vine alcanzado. Inténtalo en unos minutos.")
        }
        if (response.code !in 200..299) {
            throw IOException("Comic Vine respondió con error HTTP ${response.code}")
        }
        val json = runCatching { JSONObject(response.body) }
            .getOrElse { throw IOException("Respuesta inválida de Comic Vine") }
        val statusCode = json.optInt("status_code", 1)
        if (statusCode != 1) {
            val errMsg = when (statusCode) {
                100 -> "API key de Comic Vine inválida"
                107 -> "Límite de peticiones de Comic Vine alcanzado"
                else -> json.optString("error", "Error en Comic Vine ($statusCode)").ifBlank {
                    "Error en Comic Vine ($statusCode)"
                }
            }
            throw IOException(errMsg)
        }
        return json
    }

    private inline fun safeExecute(provider: String, block: () -> HttpResponsePayload): HttpResponsePayload {
        return try {
            block()
        } catch (e: IOException) {
            // Never propagate raw URL / query string in case an underlying exception includes it
            val safeMessage = e.message
                ?.takeIf { !it.contains("api_key", ignoreCase = true) }
                ?: "Error de red al conectar con $provider"
            throw IOException(safeMessage)
        }
    }

    companion object {
        private const val COMIC_VINE_BASE = "https://comicvine.gamespot.com/api"
        private const val MANGA_UPDATES_BASE = "https://api.mangaupdates.com/v1"
        private const val COMIC_VINE_PAGE_SIZE = 100
        private const val MAX_COMIC_VINE_ISSUES = 600
        private const val MAX_MANGA_UPDATES_CHAPTERS = 1500
        private val VOLUME_COUNT_REGEX = Regex("(\\d+)\\s+(?:Volumes?|Chapters?|Tomo|Tomos|Capítulos?)", RegexOption.IGNORE_CASE)

        internal fun extractComicVineImageUrl(imageObj: JSONObject?): String? {
            if (imageObj == null) return null
            val candidates = listOf(
                imageObj.optString("medium_url", ""),
                imageObj.optString("small_url", ""),
                imageObj.optString("thumb_url", ""),
                imageObj.optString("super_url", ""),
                imageObj.optString("original_url", "")
            )
            return candidates
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && it != "null" && (it.startsWith("http://") || it.startsWith("https://")) }
        }

        internal fun extractMangaUpdatesImageUrl(imageObj: JSONObject?): String? {
            if (imageObj == null) return null
            val urlObj = imageObj.optJSONObject("url")
            val candidates = if (urlObj != null) {
                listOf(urlObj.optString("original", ""), urlObj.optString("thumb", ""))
            } else {
                listOf(imageObj.optString("original", ""), imageObj.optString("thumb", ""))
            }
            return candidates
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && it != "null" && (it.startsWith("http://") || it.startsWith("https://")) }
        }

        internal fun extractMangaUpdatesPublisher(obj: JSONObject): String {
            val publishers: JSONArray? = obj.optJSONArray("publishers")
            if (publishers != null) {
                for (i in 0 until publishers.length()) {
                    val p = publishers.optJSONObject(i) ?: continue
                    val name = decodeHtmlEntities(p.optString("publisher_name", "")).trim()
                    if (name.isNotEmpty() && name != "null") return name
                }
            }
            val publications: JSONArray? = obj.optJSONArray("publications")
            if (publications != null) {
                for (i in 0 until publications.length()) {
                    val p = publications.optJSONObject(i) ?: continue
                    val name = decodeHtmlEntities(p.optString("publisher_name", "")).trim()
                    if (name.isNotEmpty() && name != "null") return name
                }
            }
            return ""
        }

        internal fun extractMangaUpdatesCount(obj: JSONObject): Int {
            val latestChapter = obj.optInt("latest_chapter", 0).coerceAtLeast(0)
            if (latestChapter > 0) return latestChapter
            val status = obj.optString("status", "")
            val match = VOLUME_COUNT_REGEX.find(status)
            val parsed = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            return parsed.coerceAtLeast(0)
        }

        internal fun decodeHtmlEntities(raw: String): String {
            if (!raw.contains('&')) return raw
            return raw
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }

        internal fun combineComicVineSynopsis(deckRaw: String, descriptionRaw: String): String {
            val cleanDeck = cleanHtmlDescription(deckRaw)
            val cleanDesc = cleanHtmlDescription(descriptionRaw)
            return when {
                cleanDesc.isBlank() -> cleanDeck
                cleanDeck.isBlank() -> cleanDesc
                cleanDesc.contains(cleanDeck, ignoreCase = true) -> cleanDesc
                else -> "$cleanDeck\n\n$cleanDesc"
            }
        }

        internal fun cleanHtmlDescription(raw: String): String {
            if (raw.isBlank() || raw == "null") return ""
            val withNewlines = raw
                .replace("(?i)<br\\s*/?>".toRegex(), "\n")
                .replace("(?i)</p>".toRegex(), "\n\n")
                .replace("(?i)<p[^>]*>".toRegex(), "")
                .replace("(?i)</li>".toRegex(), "\n")
                .replace("(?i)<li[^>]*>".toRegex(), "• ")
            val stripped = withNewlines.replace("<[^>]+>".toRegex(), "")
            return decodeHtmlEntities(stripped)
                .lines()
                .map { it.trim() }
                .joinToString("\n")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }
    }
}

