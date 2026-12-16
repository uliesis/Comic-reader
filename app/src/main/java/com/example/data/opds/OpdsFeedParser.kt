package com.example.data.opds

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale

class OpdsParseException(
    val receivedContentType: String,
    message: String,
    cause: Throwable? = null
) : OpdsNetworkException(message, cause = cause)

/**
 * Dispatches OPDS catalog responses between OPDS 2 JSON ([OpdsJsonParser]) and OPDS 1 XML ([OpdsXmlParser])
 * by inspecting the server's Content-Type header and the first non-whitespace character of the payload.
 */
object OpdsFeedParser {

    private const val MAX_FEED_BYTES = 16 * 1024 * 1024

    enum class DetectedFormat {
        JSON,
        XML,
        UNKNOWN
    }

    fun parse(
        inputStream: InputStream,
        baseUrl: String,
        contentType: String?
    ): OpdsFeed {
        val bytes = readBoundedBytes(inputStream)
        val rawContentType = contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
            ?: "desconocido"
        val charset = resolveCharset(contentType)
        val text = String(bytes, charset)
        val firstChar = firstNonWhitespaceChar(text)

        return when (detectFormat(contentType, firstChar)) {
            DetectedFormat.JSON -> {
                try {
                    OpdsJsonParser.parse(text, baseUrl)
                } catch (t: Throwable) {
                    throw OpdsParseException(
                        receivedContentType = rawContentType,
                        message = "No se pudo leer el catálogo, el servidor devolvió $rawContentType",
                        cause = t
                    )
                }
            }

            DetectedFormat.XML -> {
                try {
                    OpdsXmlParser.parse(ByteArrayInputStream(bytes), baseUrl)
                } catch (t: Throwable) {
                    throw OpdsParseException(
                        receivedContentType = rawContentType,
                        message = "No se pudo leer el catálogo, el servidor devolvió $rawContentType",
                        cause = t
                    )
                }
            }

            DetectedFormat.UNKNOWN -> {
                throw OpdsParseException(
                    receivedContentType = rawContentType,
                    message = "No se pudo leer el catálogo, el servidor devolvió $rawContentType"
                )
            }
        }
    }

    internal fun detectFormat(contentType: String?, firstNonWhitespaceChar: Char?): DetectedFormat {
        val ctLower = contentType?.lowercase(Locale.ROOT).orEmpty()
        if (firstNonWhitespaceChar == '{' ||
            firstNonWhitespaceChar == '[' ||
            ctLower.contains("application/opds+json") ||
            (ctLower.contains("json") && firstNonWhitespaceChar != '<')
        ) {
            return DetectedFormat.JSON
        }
        if (firstNonWhitespaceChar == '<' ||
            ctLower.contains("application/atom+xml") ||
            ctLower.contains("xml")
        ) {
            return DetectedFormat.XML
        }
        return DetectedFormat.UNKNOWN
    }

    internal fun firstNonWhitespaceChar(text: String): Char? {
        for (i in text.indices) {
            val c = text[i]
            if (c == '\uFEFF') continue
            if (!c.isWhitespace()) return c
        }
        return null
    }

    private fun resolveCharset(contentType: String?): java.nio.charset.Charset {
        if (contentType.isNullOrBlank()) return Charsets.UTF_8
        val match = Regex("""(?i)charset\s*=\s*"?([A-Za-z0-9_\-]+)"?""").find(contentType)
        val name = match?.groupValues?.getOrNull(1)?.trim() ?: return Charsets.UTF_8
        return runCatching { java.nio.charset.Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }

    private fun readBoundedBytes(inputStream: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = inputStream.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_FEED_BYTES) {
                throw OpdsNetworkException("OPDS feed exceeds maximum allowed size")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
