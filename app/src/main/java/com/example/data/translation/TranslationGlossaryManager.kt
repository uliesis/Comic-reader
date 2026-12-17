package com.example.data.translation

import android.content.Context
import com.example.data.local.UserIdiomDao
import com.example.model.ComicType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class IdiomEntry(
    val source: String,
    val target: String,
    val sourceLanguage: String,
    val targetLanguage: String
)

data class ProtectedTextResult(
    val protectedText: String,
    val tokenToReplacement: Map<String, String>
)

/**
 * Loads and caches preloaded idiom glossaries (from assets/idioms/idioms_<src>_<dst>.json)
 * and proper-noun/onomatopoeia exceptions (from assets/exceptions.json) in memory per language pair,
 * merging with user-added Room idioms where user entries take precedence on duplicate sources.
 */
class TranslationGlossaryManager(
    private val appContext: Context,
    private val userIdiomDao: UserIdiomDao? = null
) {

    private val preloadedPairCache = ConcurrentHashMap<String, List<IdiomEntry>>()

    @Volatile
    private var cachedExceptions: List<String>? = null

    private fun pairKey(sourceLang: String, targetLang: String): String {
        return "${sourceLang.trim().lowercase(Locale.ROOT)}_${targetLang.trim().lowercase(Locale.ROOT)}"
    }

    fun getPreloadedIdioms(sourceLang: String, targetLang: String): List<IdiomEntry> {
        val key = pairKey(sourceLang, targetLang)
        return preloadedPairCache.getOrPut(key) {
            loadPreloadedIdiomsFromAssets(sourceLang, targetLang)
        }
    }

    fun getExceptions(): List<String> {
        cachedExceptions?.let { return it }
        val loaded = loadExceptionsFromAssets()
        cachedExceptions = loaded
        return loaded
    }

    suspend fun getMergedGlossary(
        sourceLang: String,
        targetLang: String
    ): List<IdiomEntry> = withContext(Dispatchers.IO) {
        val src = sourceLang.trim().lowercase(Locale.ROOT)
        val dst = targetLang.trim().lowercase(Locale.ROOT)
        val preloaded = getPreloadedIdioms(src, dst)
        val userEntries = userIdiomDao?.getByLanguagePairOnce(src, dst).orEmpty().map { entity ->
            IdiomEntry(
                source = entity.source.trim().lowercase(Locale.ROOT),
                target = entity.target.trim(),
                sourceLanguage = entity.sourceLanguage.trim().lowercase(Locale.ROOT),
                targetLanguage = entity.targetLanguage.trim().lowercase(Locale.ROOT)
            )
        }
        mergeGlossaries(preloaded, userEntries)
    }

    private fun loadPreloadedIdiomsFromAssets(sourceLang: String, targetLang: String): List<IdiomEntry> {
        val src = sourceLang.trim().lowercase(Locale.ROOT)
        val dst = targetLang.trim().lowercase(Locale.ROOT)
        val assetPath = "idioms/idioms_${src}_${dst}.json"
        return try {
            val rawJson = appContext.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseIdiomsJson(rawJson)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun loadExceptionsFromAssets(): List<String> {
        return try {
            val rawJson = appContext.assets.open("exceptions.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseExceptionsJson(rawJson)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        fun mergeGlossaries(
            preloaded: List<IdiomEntry>,
            userAdded: List<IdiomEntry>
        ): List<IdiomEntry> {
            val merged = LinkedHashMap<String, IdiomEntry>(preloaded.size + userAdded.size)
            for (entry in preloaded) {
                val normSource = entry.source.trim().lowercase(Locale.ROOT)
                val target = entry.target.trim()
                if (normSource.isNotEmpty() && target.isNotEmpty()) {
                    merged[normSource] = entry.copy(source = normSource, target = target)
                }
            }
            // User entries overwrite preloaded entries on duplicate source
            for (entry in userAdded) {
                val normSource = entry.source.trim().lowercase(Locale.ROOT)
                val target = entry.target.trim()
                if (normSource.isNotEmpty() && target.isNotEmpty()) {
                    merged[normSource] = entry.copy(source = normSource, target = target)
                }
            }
            return merged.values.sortedByDescending { it.source.length }
        }

        fun parseIdiomsJson(rawJson: String): List<IdiomEntry> {
            val array = JSONArray(rawJson)
            val result = ArrayList<IdiomEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val source = obj.optString("source", "").trim().lowercase(Locale.ROOT)
                val target = obj.optString("target", "").trim()
                val sourceLanguage = obj.optString("sourceLanguage", "").trim().lowercase(Locale.ROOT)
                val targetLanguage = obj.optString("targetLanguage", "").trim().lowercase(Locale.ROOT)
                if (source.isNotEmpty() && target.isNotEmpty()) {
                    result.add(
                        IdiomEntry(
                            source = source,
                            target = target,
                            sourceLanguage = sourceLanguage,
                            targetLanguage = targetLanguage
                        )
                    )
                }
            }
            return result
        }

        fun parseExceptionsJson(rawJson: String): List<String> {
            val trimmed = rawJson.trim()
            val items = LinkedHashSet<String>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) items.add(v)
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                for (key in listOf("properNouns", "onomatopoeia", "exceptions")) {
                    val arr = obj.optJSONArray(key) ?: continue
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i, "").trim()
                        if (v.isNotEmpty()) items.add(v)
                    }
                }
            }
            return items.sortedByDescending { it.length }
        }
    }
}

/**
 * Handles pre-translation replacement of idioms and proper-noun/onomatopoeia exceptions
 * with opaque tokens (__IDIOM_N__, __KEEP_N__), and exact post-translation restoration
 * with safe fallback when any token is lost or corrupted.
 */
object TranslationProtectionEngine {

    private val anyTokenRegex = Regex("__(?:IDIOM|KEEP)_\\d+__", RegexOption.IGNORE_CASE)

    fun protectText(
        input: String,
        idioms: List<IdiomEntry>,
        exceptions: List<String>
    ): ProtectedTextResult {
        if (input.isBlank() || (idioms.isEmpty() && exceptions.isEmpty())) {
            return ProtectedTextResult(input, emptyMap())
        }

        val tokenMap = LinkedHashMap<String, String>()
        var working = input
        var idiomIndex = 0
        var keepIndex = 0

        // 1. Replace idioms sorted longest-first, case-insensitively with word boundaries
        val sortedIdioms = idioms
            .filter { it.source.isNotBlank() && it.target.isNotBlank() }
            .sortedByDescending { it.source.length }

        for (entry in sortedIdioms) {
            val regex = buildBoundaryRegex(entry.source)
            if (regex.containsMatchIn(working)) {
                working = regex.replace(working) {
                    val token = "__IDIOM_${idiomIndex++}__"
                    tokenMap[token] = entry.target
                    token
                }
            }
        }

        // 2. Replace proper nouns and onomatopoeia sorted longest-first, preserving exact original match
        val sortedExceptions = exceptions
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedByDescending { it.length }

        for (term in sortedExceptions) {
            val regex = buildBoundaryRegex(term)
            if (regex.containsMatchIn(working)) {
                working = regex.replace(working) { match ->
                    val token = "__KEEP_${keepIndex++}__"
                    tokenMap[token] = match.value
                    token
                }
            }
        }

        return ProtectedTextResult(
            protectedText = working,
            tokenToReplacement = tokenMap
        )
    }

    /**
     * Restores exact tokens in [translatedText] using [expectedTokens].
     * If any expected token was lost by the translator, or if any placeholder token remains visible,
     * returns [fallbackOriginal] so no raw token ever appears on screen.
     */
    fun restoreText(
        translatedText: String,
        expectedTokens: Map<String, String>,
        fallbackOriginal: String
    ): String {
        if (translatedText.isBlank()) return fallbackOriginal

        var restored = translatedText
        for ((token, replacement) in expectedTokens) {
            if (!restored.contains(token)) {
                return fallbackOriginal
            }
            restored = restored.replace(token, replacement)
        }

        // Guard against any leaked/mangled placeholder token remaining visible
        if (anyTokenRegex.containsMatchIn(restored)) {
            return fallbackOriginal
        }

        return restored.trim().ifBlank { fallbackOriginal }
    }

    fun extractExpectedTokens(
        protectedSlice: String,
        allTokens: Map<String, String>
    ): Map<String, String> {
        if (allTokens.isEmpty()) return emptyMap()
        val subset = LinkedHashMap<String, String>()
        for ((token, replacement) in allTokens) {
            if (protectedSlice.contains(token)) {
                subset[token] = replacement
            }
        }
        return subset
    }

    private fun buildBoundaryRegex(phrase: String): Regex {
        val escaped = Regex.escape(phrase)
        val firstChar = phrase.first()
        val lastChar = phrase.last()
        val prefix = if (needsWordBoundary(firstChar)) "(?<![\\p{L}\\p{N}_])" else ""
        val suffix = if (needsWordBoundary(lastChar)) "(?![\\p{L}\\p{N}_])" else ""
        return Regex("$prefix$escaped$suffix", RegexOption.IGNORE_CASE)
    }

    private fun needsWordBoundary(ch: Char): Boolean {
        if (!Character.isLetterOrDigit(ch)) return false
        val block = Character.UnicodeBlock.of(ch)
        val isCjk = block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
            block == Character.UnicodeBlock.HANGUL_SYLLABLES ||
            block == Character.UnicodeBlock.HANGUL_JAMO
        return !isCjk
    }
}

/**
 * Implements page-level reading-order sorting, single-call `[1] ... [2] ...` combined translation,
 * and automatic block-by-block fallback when markers are missing or mismatched.
 */
object PageContextTranslationHelper {

    private val markerRegex = Regex("[\\[［]\\s*(\\d+)\\s*[\\]］]")

    fun orderBlocksInReadingOrder(
        blocks: List<ExtractedOcrBlock>,
        comicType: ComicType
    ): List<ExtractedOcrBlock> {
        if (blocks.size <= 1) return blocks
        return when (comicType) {
            ComicType.MANGA -> blocks.sortedWith(
                compareBy<ExtractedOcrBlock> { (it.normBounds.top * 10f).toInt() }
                    .thenByDescending { it.normBounds.right }
                    .thenBy { it.normBounds.top }
            )

            ComicType.COMIC,
            ComicType.WEBTOON -> blocks.sortedWith(
                compareBy<ExtractedOcrBlock> { (it.normBounds.top * 10f).toInt() }
                    .thenBy { it.normBounds.left }
                    .thenBy { it.normBounds.top }
            )
        }
    }

    fun combineBlocksWithMarkers(orderedBlocks: List<ExtractedOcrBlock>): String {
        return orderedBlocks.mapIndexed { index, block ->
            "[${index + 1}] ${block.normalizedText}"
        }.joinToString(" ")
    }

    /**
     * Splits [translatedText] by numbered markers `[1]`, `[2]`, ..., `[expectedCount]`.
     * Returns null if the number of markers does not match [expectedCount], if any marker index
     * is missing or out of order, or if any part becomes empty.
     */
    fun splitTranslatedByMarkers(
        translatedText: String,
        expectedCount: Int
    ): List<String>? {
        if (expectedCount <= 0 || translatedText.isBlank()) return null
        val matches = markerRegex.findAll(translatedText).toList()
        if (matches.size != expectedCount) return null

        val parts = ArrayList<String>(expectedCount)
        for (i in 0 until expectedCount) {
            val number = matches[i].groupValues[1].toIntOrNull() ?: return null
            if (number != i + 1) return null
            val contentStart = matches[i].range.last + 1
            val contentEnd = if (i + 1 < expectedCount) {
                matches[i + 1].range.first
            } else {
                translatedText.length
            }
            if (contentEnd < contentStart) return null
            val slice = translatedText.substring(contentStart, contentEnd).trim()
            if (slice.isEmpty()) return null
            parts.add(slice)
        }
        return parts
    }

    /**
     * Translates all [blocks] together in reading order for page-level context with glossary
     * and exception protection, falling back immediately to block-by-block translation with the
     * same glossary protection if markers are lost or mismatched.
     */
    suspend fun translateBlocksWithContext(
        blocks: List<ExtractedOcrBlock>,
        comicType: ComicType,
        idioms: List<IdiomEntry>,
        exceptions: List<String>,
        translateFn: suspend (String) -> String
    ): List<TranslatedTextBlock> {
        if (blocks.isEmpty()) return emptyList()
        val orderedBlocks = orderBlocksInReadingOrder(blocks, comicType)

        // Single-block shortcut: no markers needed, still applies glossary & exceptions
        if (orderedBlocks.size == 1) {
            val block = orderedBlocks[0]
            val translated = translateSingleBlockProtected(block, idioms, exceptions, translateFn)
            return listOf(
                TranslatedTextBlock(
                    normBounds = block.normBounds,
                    originalText = block.rawText,
                    translatedText = translated,
                    backgroundColorArgb = block.backgroundColorArgb,
                    textColorArgb = block.textColorArgb
                )
            )
        }

        // Combined page-context translation
        val combinedOriginal = combineBlocksWithMarkers(orderedBlocks)
        val protectedCombined = TranslationProtectionEngine.protectText(
            input = combinedOriginal,
            idioms = idioms,
            exceptions = exceptions
        )
        val expectedTokensPerBlock = splitTranslatedByMarkers(
            translatedText = protectedCombined.protectedText,
            expectedCount = orderedBlocks.size
        )?.map { slice ->
            TranslationProtectionEngine.extractExpectedTokens(slice, protectedCombined.tokenToReplacement)
        }

        val combinedTranslated = try {
            translateFn(protectedCombined.protectedText)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        val splitParts = combinedTranslated?.let {
            splitTranslatedByMarkers(it, orderedBlocks.size)
        }

        if (splitParts != null && expectedTokensPerBlock != null) {
            return orderedBlocks.mapIndexed { index, block ->
                val restored = TranslationProtectionEngine.restoreText(
                    translatedText = splitParts[index],
                    expectedTokens = expectedTokensPerBlock[index],
                    fallbackOriginal = block.rawText
                )
                TranslatedTextBlock(
                    normBounds = block.normBounds,
                    originalText = block.rawText,
                    translatedText = restored,
                    backgroundColorArgb = block.backgroundColorArgb,
                    textColorArgb = block.textColorArgb
                )
            }
        }

        // Immediate fallback: translate block-by-block with the exact same glossary & exception protection
        return orderedBlocks.map { block ->
            val translated = translateSingleBlockProtected(block, idioms, exceptions, translateFn)
            TranslatedTextBlock(
                normBounds = block.normBounds,
                originalText = block.rawText,
                translatedText = translated,
                backgroundColorArgb = block.backgroundColorArgb,
                textColorArgb = block.textColorArgb
            )
        }
    }

    private suspend fun translateSingleBlockProtected(
        block: ExtractedOcrBlock,
        idioms: List<IdiomEntry>,
        exceptions: List<String>,
        translateFn: suspend (String) -> String
    ): String {
        val protected = TranslationProtectionEngine.protectText(
            input = block.normalizedText,
            idioms = idioms,
            exceptions = exceptions
        )
        val rawTranslated = try {
            translateFn(protected.protectedText).trim()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return block.rawText
        }
        return TranslationProtectionEngine.restoreText(
            translatedText = rawTranslated,
            expectedTokens = protected.tokenToReplacement,
            fallbackOriginal = block.rawText
        )
    }
}
