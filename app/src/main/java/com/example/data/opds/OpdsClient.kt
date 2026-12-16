package com.example.data.opds

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class DownloadedOpdsFile(
    val tempFile: File,
    val fileName: String,
    val fileSizeBytes: Long,
    val format: String
)

open class OpdsNetworkException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null
) : IOException(message, cause)

class OpdsUnsupportedFormatException(
    message: String = "Formato no soportado en PanelFlow"
) : OpdsNetworkException(message)

class OpdsClient {

    suspend fun testConnection(
        url: String,
        username: String,
        password: String
    ): OpdsConnectionTestResult = withContext(Dispatchers.IO) {
        val trimmedUrl = url.trim()
        if (!isValidHttpUrl(trimmedUrl)) {
            return@withContext OpdsConnectionTestResult(
                success = false,
                serverMessage = "Invalid URL (use http:// or https://)"
            )
        }
        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(
                urlString = trimmedUrl,
                username = username,
                password = password,
                acceptHeader = ACCEPT_OPDS
            )
            val code = connection.responseCode
            val responseMsg = connection.responseMessage?.trim().orEmpty()
            if (code in 200..299) {
                // Verify we can parse the OPDS 1 XML or OPDS 2 JSON response
                val finalUrl = connection.url?.toString() ?: trimmedUrl
                val responseContentType = connection.contentType
                connection.inputStream.use { stream ->
                    OpdsFeedParser.parse(stream, finalUrl, responseContentType)
                }
                OpdsConnectionTestResult(
                    success = true,
                    serverMessage = null,
                    statusCode = code
                )
            } else {
                val errorSnippet = readShortErrorSnippet(connection)
                val detail = buildString {
                    append("HTTP ").append(code)
                    if (responseMsg.isNotEmpty()) append(' ').append(responseMsg)
                    if (!errorSnippet.isNullOrBlank()) append(" — ").append(errorSnippet)
                }
                OpdsConnectionTestResult(
                    success = false,
                    serverMessage = detail,
                    statusCode = code
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            OpdsConnectionTestResult(
                success = false,
                serverMessage = e.localizedMessage?.take(160)
            )
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    suspend fun fetchFeed(
        url: String,
        username: String,
        password: String
    ): OpdsFeed = withContext(Dispatchers.IO) {
        val trimmedUrl = url.trim()
        if (!isValidHttpUrl(trimmedUrl)) {
            throw OpdsNetworkException("Invalid OPDS URL")
        }
        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(
                urlString = trimmedUrl,
                username = username,
                password = password,
                acceptHeader = ACCEPT_OPDS
            )
            val code = connection.responseCode
            if (code !in 200..299) {
                val msg = connection.responseMessage?.trim().orEmpty()
                throw OpdsNetworkException(
                    message = if (msg.isNotEmpty()) "HTTP $code $msg" else "HTTP $code",
                    statusCode = code
                )
            }
            val finalUrl = connection.url?.toString() ?: trimmedUrl
            val responseContentType = connection.contentType
            connection.inputStream.use { input ->
                OpdsFeedParser.parse(input, finalUrl, responseContentType)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpdsNetworkException) {
            throw e
        } catch (e: Throwable) {
            throw OpdsNetworkException(e.localizedMessage ?: "Network error", cause = e)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    suspend fun downloadToTempFile(
        entry: OpdsEntry,
        username: String,
        password: String,
        destTempFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): DownloadedOpdsFile = withContext(Dispatchers.IO) {
        val downloadUrl = entry.acquisitionUrl?.trim().orEmpty()
        if (!isValidHttpUrl(downloadUrl)) {
            throw OpdsNetworkException("Invalid download URL")
        }
        var connection: HttpURLConnection? = null
        try {
            destTempFile.parentFile?.mkdirs()
            if (destTempFile.exists()) destTempFile.delete()

            connection = openFollowingRedirects(
                urlString = downloadUrl,
                username = username,
                password = password,
                acceptHeader = "*/*",
                readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS
            )
            val code = connection.responseCode
            if (code !in 200..299) {
                val msg = connection.responseMessage?.trim().orEmpty()
                throw OpdsNetworkException(
                    message = if (msg.isNotEmpty()) "HTTP $code $msg" else "HTTP $code",
                    statusCode = code
                )
            }

            val totalBytes = connection.contentLengthLong.let { len ->
                if (len > 0L) len else (entry.fileSizeBytes ?: -1L)
            }
            val contentType = connection.contentType ?: entry.acquisitionMimeType
            val contentDisposition = connection.getHeaderField("Content-Disposition")
            val finalUrl = connection.url?.toString() ?: downloadUrl
            val dispositionFileName = parseContentDispositionFileName(contentDisposition)
            if (!isSupportedFormat(contentType, finalUrl, dispositionFileName ?: entry.fileNameHint)) {
                throw OpdsUnsupportedFormatException()
            }
            val resolvedFileName = resolveDownloadFileName(
                contentDisposition = contentDisposition,
                finalUrl = finalUrl,
                entry = entry,
                contentType = contentType
            )
            val format = resolveComicFormat(resolvedFileName, contentType)

            var downloaded = 0L
            var lastEmitBytes = 0L
            onProgress(0L, totalBytes)

            connection.inputStream.use { input ->
                FileOutputStream(destTempFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastEmitBytes >= 64 * 1024 || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastEmitBytes = downloaded
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L || destTempFile.length() <= 0L) {
                runCatching { destTempFile.delete() }
                throw OpdsNetworkException("Downloaded file is empty")
            }

            onProgress(downloaded, if (totalBytes > 0L) maxOf(totalBytes, downloaded) else downloaded)

            DownloadedOpdsFile(
                tempFile = destTempFile,
                fileName = resolvedFileName,
                fileSizeBytes = destTempFile.length(),
                format = format
            )
        } catch (e: CancellationException) {
            runCatching { destTempFile.delete() }
            throw e
        } catch (e: Throwable) {
            runCatching { destTempFile.delete() }
            if (e is OpdsNetworkException) throw e
            throw OpdsNetworkException(e.localizedMessage ?: "Download error", cause = e)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun openFollowingRedirects(
        urlString: String,
        username: String,
        password: String,
        acceptHeader: String,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        val initialUrl = URL(urlString)
        val authHeader = buildBasicAuthHeader(username, password)
        var currentUrl = urlString
        for (hop in 0..maxRedirects) {
            val parsed = URL(currentUrl)
            val protocol = parsed.protocol.lowercase(Locale.ROOT)
            if (protocol != "http" && protocol != "https") {
                throw OpdsNetworkException("Unsupported URL scheme: $protocol")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", USER_AGENT)
                if (authHeader != null && isSameOrigin(initialUrl, parsed)) {
                    setRequestProperty("Authorization", authHeader)
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrEmpty()) {
                    throw OpdsNetworkException("Redirect without Location header", statusCode = code)
                }
                val nextUrl = OpdsXmlParser.resolveHttpUrl(currentUrl, location)
                    ?: throw OpdsNetworkException("Invalid redirect target")
                currentUrl = nextUrl
                continue
            }
            return conn
        }
        throw OpdsNetworkException("Too many redirects")
    }

    private fun readShortErrorSnippet(connection: HttpURLConnection): String? {
        return runCatching {
            val err = connection.errorStream ?: return null
            val raw = err.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(256)
                val count = reader.read(buf)
                if (count > 0) String(buf, 0, count) else ""
            }
            val cleaned = raw.replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            cleaned.take(120).takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val DEFAULT_READ_TIMEOUT_MS = 20_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 45_000
        private const val ACCEPT_OPDS = "application/atom+xml, application/opds+json;q=0.95, application/xml;q=0.9, application/json;q=0.8, text/xml;q=0.7, */*;q=0.5"
        private const val USER_AGENT = "PanelFlow-OPDS/1.0"

        private val UNSUPPORTED_EXTENSIONS = setOf(
            ".mobi", ".azw", ".azw3", ".acsm", ".djvu", ".fb2", ".txt",
            ".html", ".htm", ".xhtml", ".lit", ".prc", ".pdb", ".rtf",
            ".doc", ".docx", ".mp3", ".m4b", ".daisy"
        )

        fun isValidHttpUrl(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return false
            return runCatching {
                val parsed = URL(trimmed)
                val proto = parsed.protocol.lowercase(Locale.ROOT)
                (proto == "http" || proto == "https") && !parsed.host.isNullOrBlank()
            }.getOrDefault(false)
        }

        fun buildBasicAuthHeader(username: String, password: String): String? {
            if (username.isEmpty() && password.isEmpty()) return null
            val token = "$username:$password".toByteArray(Charsets.UTF_8)
            val encoded = Base64.encodeToString(token, Base64.NO_WRAP)
            return "Basic $encoded"
        }

        fun isSameOrigin(origin: URL, target: URL): Boolean {
            val originPort = if (origin.port != -1) origin.port else origin.defaultPort
            val targetPort = if (target.port != -1) target.port else target.defaultPort
            return origin.protocol.equals(target.protocol, ignoreCase = true) &&
                origin.host.equals(target.host, ignoreCase = true) &&
                originPort == targetPort
        }

        internal fun parseContentDispositionFileName(header: String?): String? {
            if (header.isNullOrBlank()) return null
            // RFC 5987: filename*=UTF-8''encoded_name.cbz
            val extMatch = Regex("""(?i)filename\*\s*=\s*(?:[^']*)'[^']*'([^;\r\n]+)""").find(header)
            if (extMatch != null) {
                val raw = extMatch.groupValues[1].trim().trim('"')
                val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                if (decoded.isNotBlank()) return decoded
            }
            // Standard: filename="name.cbz" or filename=name.cbz
            val stdMatch = Regex("""(?i)filename\s*=\s*(?:"([^"]+)"|([^;\r\n]+))""").find(header)
            if (stdMatch != null) {
                val value = (stdMatch.groupValues[1].ifBlank { stdMatch.groupValues[2] }).trim()
                if (value.isNotBlank()) return value
            }
            return null
        }

        internal fun isSupportedAcquisition(entry: OpdsEntry): Boolean {
            if (!entry.isAcquisition) return false
            return isSupportedFormat(
                mimeType = entry.acquisitionMimeType,
                url = entry.acquisitionUrl,
                fileName = entry.fileNameHint
            )
        }

        internal fun isSupportedFormat(mimeType: String?, url: String? = null, fileName: String? = null): Boolean {
            val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val path = extractLowerPath(url)
            val name = fileName?.trim()?.lowercase(Locale.ROOT).orEmpty()

            if (isExplicitlyUnsupportedFormat(mime, path, name)) {
                return false
            }

            if (mime.contains("comicbook+zip") || mime.contains("x-cbz") ||
                path.endsWith(".cbz") || name.endsWith(".cbz") ||
                mime.contains("comicbook-rar") || mime.contains("x-cbr") ||
                path.endsWith(".cbr") || name.endsWith(".cbr") ||
                mime.contains("application/pdf") || mime.contains("/pdf") ||
                path.endsWith(".pdf") || name.endsWith(".pdf") ||
                mime.contains("epub") ||
                path.endsWith(".epub") || name.endsWith(".epub")
            ) {
                return true
            }

            // Generic archive/binary MIME types used by Kavita/Komga OPDS 1 links without extensions
            if (mime.isBlank() ||
                mime.contains("application/zip") ||
                mime.contains("application/x-rar") ||
                mime.contains("application/octet-stream")
            ) {
                return true
            }

            return false
        }

        internal fun isExplicitlyUnsupportedFormat(
            mimeLower: String,
            pathLower: String,
            fileNameOrTitle: String? = null
        ): Boolean {
            val lowerName = fileNameOrTitle?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (UNSUPPORTED_EXTENSIONS.any { ext -> pathLower.endsWith(ext) || lowerName.endsWith(ext) }) {
                return true
            }
            return mimeLower.contains("text/html") ||
                mimeLower.contains("xhtml") ||
                mimeLower.contains("adobe.adept") ||
                mimeLower.contains("mobipocket") ||
                mimeLower.contains("x-kindle") ||
                mimeLower.contains("djvu") ||
                mimeLower.contains("fictionbook") ||
                mimeLower.contains("text/plain") ||
                mimeLower.startsWith("audio/") ||
                mimeLower.startsWith("video/")
        }

        internal fun hasSupportedExtension(name: String): Boolean {
            val lower = name.trim().lowercase(Locale.ROOT)
            return lower.endsWith(".cbz") ||
                lower.endsWith(".cbr") ||
                lower.endsWith(".pdf") ||
                lower.endsWith(".epub")
        }

        internal fun inferSupportedExtension(mimeType: String?, url: String? = null, fileName: String? = null): String {
            val lowerName = fileName?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val lowerUrl = extractLowerPath(url)
            val lowerMime = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                lowerName.endsWith(".cbr") || lowerUrl.endsWith(".cbr") || lowerMime.contains("cbr") || lowerMime.contains("rar") -> "cbr"
                lowerName.endsWith(".pdf") || lowerUrl.endsWith(".pdf") || lowerMime.contains("pdf") -> "pdf"
                lowerName.endsWith(".epub") || lowerUrl.endsWith(".epub") || lowerMime.contains("epub") -> "epub"
                else -> "cbz"
            }
        }

        internal fun sanitizeSupportedFileName(rawName: String, fallbackExt: String = "cbz"): String {
            val leaf = rawName
                .replace('\\', '/')
                .substringAfterLast('/')
                .replace("..", "_")
                .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
                .trim()
                .trimStart('.')
            val base = leaf.ifBlank { "comic.$fallbackExt" }
            return if (hasSupportedExtension(base)) base else "$base.$fallbackExt"
        }

        private fun extractLowerPath(url: String?): String {
            if (url.isNullOrBlank()) return ""
            return runCatching { URI(url).path?.lowercase(Locale.ROOT).orEmpty() }
                .getOrDefault(url.trim().lowercase(Locale.ROOT))
        }

        internal fun resolveDownloadFileName(
            contentDisposition: String?,
            finalUrl: String,
            entry: OpdsEntry,
            contentType: String?
        ): String {
            val ext = inferSupportedExtension(contentType ?: entry.acquisitionMimeType, finalUrl, entry.fileNameHint)
            val fromHeader = parseContentDispositionFileName(contentDisposition)
            if (!fromHeader.isNullOrBlank()) {
                return sanitizeSupportedFileName(fromHeader, ext)
            }
            if (!entry.fileNameHint.isNullOrBlank()) {
                return sanitizeSupportedFileName(entry.fileNameHint, ext)
            }
            val rawPathSegment = runCatching {
                val rawPath = URI(finalUrl).rawPath.orEmpty()
                val last = rawPath.substringAfterLast('/')
                if (last.isNotBlank()) URLDecoder.decode(last, "UTF-8") else ""
            }.getOrDefault("")
            val candidate = if (hasSupportedExtension(rawPathSegment)) {
                rawPathSegment
            } else {
                val base = entry.title.ifBlank { rawPathSegment.ifBlank { "comic" } }
                if (hasSupportedExtension(base)) base else "$base.$ext"
            }
            return sanitizeSupportedFileName(candidate, ext)
        }

        internal fun resolveComicFormat(fileName: String, contentType: String?): String {
            val lower = fileName.lowercase(Locale.ROOT)
            val mime = contentType?.lowercase(Locale.ROOT).orEmpty()
            return when {
                lower.endsWith(".pdf") || mime.contains("pdf") -> "PDF"
                lower.endsWith(".cbr") || mime.contains("cbr") || mime.contains("rar") -> "CBR"
                lower.endsWith(".epub") || mime.contains("epub") -> "EPUB"
                else -> "CBZ"
            }
        }
    }
}
