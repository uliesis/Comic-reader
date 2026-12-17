package com.example.data.translation

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.NormalizedRect
import com.example.ui.i18n.AppLocaleManager
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class OcrScript {
    LATIN,
    JAPANESE,
    KOREAN,
    CHINESE
}

enum class TranslationLanguage(
    val mlKitCode: String,
    @StringRes val labelRes: Int,
    val ocrScript: OcrScript
) {
    SPANISH(TranslateLanguage.SPANISH, R.string.translate_lang_spanish, OcrScript.LATIN),
    ENGLISH(TranslateLanguage.ENGLISH, R.string.translate_lang_english, OcrScript.LATIN),
    JAPANESE(TranslateLanguage.JAPANESE, R.string.translate_lang_japanese, OcrScript.JAPANESE),
    KOREAN(TranslateLanguage.KOREAN, R.string.translate_lang_korean, OcrScript.KOREAN),
    CHINESE(TranslateLanguage.CHINESE, R.string.translate_lang_chinese, OcrScript.CHINESE),
    FRENCH(TranslateLanguage.FRENCH, R.string.translate_lang_french, OcrScript.LATIN),
    PORTUGUESE(TranslateLanguage.PORTUGUESE, R.string.translate_lang_portuguese, OcrScript.LATIN),
    ITALIAN(TranslateLanguage.ITALIAN, R.string.translate_lang_italian, OcrScript.LATIN),
    GERMAN(TranslateLanguage.GERMAN, R.string.translate_lang_german, OcrScript.LATIN),
    RUSSIAN(TranslateLanguage.RUSSIAN, R.string.translate_lang_russian, OcrScript.LATIN);

    companion object {
        fun fromBcp47(rawCode: String?): TranslationLanguage? {
            if (rawCode.isNullOrBlank() || rawCode == "und") return null
            val normalized = rawCode.trim().lowercase(Locale.ROOT).substringBefore('-')
            return entries.firstOrNull { it.mlKitCode == normalized }
        }

        fun defaultTargetFor(appLanguage: AppLanguage = AppLocaleManager.currentLanguage): TranslationLanguage {
            return when (appLanguage) {
                AppLanguage.SPANISH -> SPANISH
                AppLanguage.ENGLISH -> ENGLISH
            }
        }
    }
}

@Immutable
data class OcrLineBox(
    val rect: Rect,
    val text: String
)

@Immutable
data class ExtractedOcrBlock(
    val normBounds: NormalizedRect,
    val rawText: String,
    val normalizedText: String,
    val backgroundColorArgb: Int,
    val textColorArgb: Int
)

@Immutable
data class DetectedPageOcrResult(
    val detectedLanguage: TranslationLanguage?,
    val ocrScript: OcrScript,
    val blocks: List<ExtractedOcrBlock>
)

@Immutable
data class TranslatedTextBlock(
    val normBounds: NormalizedRect,
    val originalText: String,
    val translatedText: String,
    val backgroundColorArgb: Int,
    val textColorArgb: Int
)

@Immutable
data class TranslatedPageOverlay(
    val documentUri: String,
    val pageIndex: Int,
    val sourceLanguage: TranslationLanguage,
    val targetLanguage: TranslationLanguage,
    val detectedSourceLanguage: TranslationLanguage?,
    val blocks: List<TranslatedTextBlock>
)

@Immutable
data class PageTranslationUiState(
    val isDialogVisible: Boolean = false,
    val isDetectingLanguage: Boolean = false,
    val isTranslating: Boolean = false,
    val isDownloadingModel: Boolean = false,
    val detectedSourceLanguage: TranslationLanguage? = null,
    val manualSourceLanguage: TranslationLanguage? = null,
    val targetLanguage: TranslationLanguage = TranslationLanguage.defaultTargetFor(),
    val activeOverlay: TranslatedPageOverlay? = null,
    val isOverlayVisible: Boolean = false,
    val errorMessage: String? = null
) {
    val effectiveSourceLanguage: TranslationLanguage
        get() = manualSourceLanguage ?: detectedSourceLanguage ?: TranslationLanguage.ENGLISH

    val isUsingAutoSource: Boolean
        get() = manualSourceLanguage == null
}

sealed interface TranslationProgressEvent {
    data object DownloadingModels : TranslationProgressEvent
    data object TranslatingBlocks : TranslationProgressEvent
}

interface PageTranslationBackend {
    suspend fun detectLanguageAndBlocks(
        bitmap: Bitmap,
        comicType: ComicType,
        preferredSource: TranslationLanguage?
    ): DetectedPageOcrResult

    suspend fun translatePage(
        bitmap: Bitmap,
        documentUri: String,
        pageIndex: Int,
        comicType: ComicType,
        ocrResult: DetectedPageOcrResult?,
        sourceLanguage: TranslationLanguage,
        targetLanguage: TranslationLanguage,
        onProgress: (TranslationProgressEvent) -> Unit
    ): TranslatedPageOverlay
}

class OfflineModelMissingException(
    val sourceLanguage: TranslationLanguage,
    val targetLanguage: TranslationLanguage,
    cause: Throwable? = null
) : Exception(cause?.message, cause)

object ComicTranslationTextUtils {

    private val whitespaceRegex = Regex("\\s+")
    private val trailingHyphenWordBreakRegex = Regex("([\\p{L}])-\\s+([\\p{L}])")
    private val sentencePunctuationRegex = Regex("([.!?…])\\s+([\\p{Ll}])")
    private val isolatedEnglishIRegex = Regex("\\bi(['’](?:m|ll|ve|d|re))?\\b")

    fun normalizeComicTextForTranslation(rawText: String): String {
        val singleLine = rawText
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace(whitespaceRegex, " ")
            .replace(trailingHyphenWordBreakRegex, "$1$2")
            .trim()
        if (singleLine.isEmpty()) return ""

        var letterCount = 0
        var uppercaseCount = 0
        for (ch in singleLine) {
            if (Character.isLetter(ch)) {
                letterCount++
                if (Character.isUpperCase(ch)) uppercaseCount++
            }
        }
        if (letterCount == 0) return singleLine

        // Comic balloons are frequently lettered in ALL CAPS, which hurts NMT and Language ID accuracy.
        val isMostlyAllCaps = uppercaseCount.toFloat() / letterCount.toFloat() >= 0.72f
        if (!isMostlyAllCaps) return singleLine

        val lower = singleLine.lowercase(Locale.ROOT)
        val firstCap = buildString(lower.length) {
            var capitalizeNext = true
            for (ch in lower) {
                if (capitalizeNext && Character.isLetter(ch)) {
                    append(ch.titlecaseChar())
                    capitalizeNext = false
                } else {
                    append(ch)
                    if (ch == '.' || ch == '!' || ch == '?' || ch == '…' || ch == '¿' || ch == '¡') {
                        capitalizeNext = true
                    }
                }
            }
        }
        val capitalizedSentences = sentencePunctuationRegex.replace(firstCap) { m ->
            "${m.groupValues[1]} ${m.groupValues[2].uppercase(Locale.ROOT)}"
        }
        return isolatedEnglishIRegex.replace(capitalizedSentences) { m ->
            val suffix = m.groupValues[1]
            "I$suffix"
        }
    }

    fun hasMeaningfulText(text: String): Boolean {
        var useful = 0
        for (ch in text) {
            if (Character.isLetter(ch) || Character.isIdeographic(ch.code)) {
                useful++
                if (useful >= 2) return true
            }
        }
        return useful >= 1 && text.trim().any { Character.isIdeographic(it.code) }
    }

    /**
     * Splits an OCR block only when constituent lines have a clear balloon gap
     * (e.g. stacked side-by-side balloons merged by OCR), otherwise merges lines
     * cleanly into one natural paragraph box so translation preserves full context.
     */
    fun groupOcrLinesIntoTranslationRects(lines: List<OcrLineBox>): List<OcrLineBox> {
        val valid = lines
            .filter { !it.rect.isEmpty && it.text.isNotBlank() }
            .sortedWith(compareBy<OcrLineBox> { it.rect.top }.thenBy { it.rect.left })
        if (valid.isEmpty()) return emptyList()
        if (valid.size == 1) return valid

        val groups = mutableListOf<MutableList<OcrLineBox>>()
        for (line in valid) {
            val matchingGroup = groups.lastOrNull()?.takeIf { currentGroup ->
                val groupBounds = Rect(currentGroup.first().rect)
                for (item in currentGroup) groupBounds.union(item.rect)
                val avgLineH = currentGroup.map { it.rect.height() }.average().toFloat().coerceAtLeast(10f)
                val verticalGap = line.rect.top - groupBounds.bottom
                val horizontalOverlap = min(line.rect.right, groupBounds.right) - max(line.rect.left, groupBounds.left)
                val horizontalDistance = if (horizontalOverlap > 0) 0 else -horizontalOverlap
                verticalGap <= avgLineH * 1.45f && horizontalDistance <= avgLineH * 2.5f
            }
            if (matchingGroup != null) {
                matchingGroup.add(line)
            } else {
                groups.add(mutableListOf(line))
            }
        }

        return groups.map { group ->
            val bounds = Rect(group.first().rect)
            for (item in group) bounds.union(item.rect)
            val combinedText = group.joinToString(" ") { it.text.trim() }
            OcrLineBox(rect = bounds, text = combinedText)
        }
    }

    /**
     * Samples pixels along the border perimeter ring and interior grid of [rect] inside [bitmap],
     * bins quantized 4-bit colors to isolate the dominant balloon/caption background (ignoring ink strokes),
     * and returns the averaged true RGB of the dominant background plus a readable contrasting text color.
     */
    fun samplePredominantBackgroundColor(bitmap: Bitmap, rect: Rect): Pair<Int, Int> {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0 || rect.isEmpty) {
            return Color.WHITE to 0xFF141518.toInt()
        }

        val w = bitmap.width
        val h = bitmap.height
        val padX = max(3, min(14, rect.width() / 10))
        val padY = max(3, min(14, rect.height() / 10))
        val left = (rect.left - padX).coerceIn(0, w - 1)
        val top = (rect.top - padY).coerceIn(0, h - 1)
        val right = (rect.right + padX).coerceIn(left + 1, w)
        val bottom = (rect.bottom + padY).coerceIn(top + 1, h)
        val regionW = (right - left).coerceAtLeast(1)
        val regionH = (bottom - top).coerceAtLeast(1)

        // Quantize RGB into 16x16x16 bins: key -> [weightedCount, rSum, gSum, bSum, exactCount]
        val bins = HashMap<Int, LongArray>(24)

        fun recordSample(x: Int, y: Int, weight: Long) {
            val px = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
            if (Color.alpha(px) < 40) return
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val key = ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)
            val bucket = bins.getOrPut(key) { LongArray(5) }
            bucket[0] += weight
            bucket[1] += r.toLong()
            bucket[2] += g.toLong()
            bucket[3] += b.toLong()
            bucket[4] += 1L
        }

        // 1. Sample top/bottom/left/right perimeter strips around the text box with weight 2
        val borderStepX = max(1, regionW / 20)
        val borderStepY = max(1, regionH / 16)
        var x = left
        while (x < right) {
            recordSample(x, top, 2L)
            recordSample(x, bottom - 1, 2L)
            x += borderStepX
        }
        var y = top
        while (y < bottom) {
            recordSample(left, y, 2L)
            recordSample(right - 1, y, 2L)
            y += borderStepY
        }

        // 2. Sample interior grid with weight 1
        val stepX = max(1, regionW / 14)
        val stepY = max(1, regionH / 12)
        y = top + 1
        while (y < bottom - 1) {
            x = left + 1
            while (x < right - 1) {
                recordSample(x, y, 1L)
                x += stepX
            }
            y += stepY
        }

        val winning = bins.values.maxByOrNull { it[0] }
        val bgColor = if (winning != null && winning[4] > 0L) {
            val count = winning[4]
            val avgR = (winning[1] / count).toInt().coerceIn(0, 255)
            val avgG = (winning[2] / count).toInt().coerceIn(0, 255)
            val avgB = (winning[3] / count).toInt().coerceIn(0, 255)
            Color.rgb(avgR, avgG, avgB)
        } else {
            Color.WHITE
        }

        val inkColor = pickContrastTextColor(bgColor)
        return bgColor to inkColor
    }

    fun pickContrastTextColor(backgroundColorArgb: Int): Int {
        val r = Color.red(backgroundColorArgb)
        val g = Color.green(backgroundColorArgb)
        val b = Color.blue(backgroundColorArgb)
        val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        return if (luminance >= 0.48f) 0xFF141518.toInt() else Color.WHITE
    }

    fun padNormalizedBounds(
        rect: Rect,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): NormalizedRect {
        val bw = bitmapWidth.coerceAtLeast(1).toFloat()
        val bh = bitmapHeight.coerceAtLeast(1).toFloat()
        val padX = max(3f, rect.width() * 0.04f).coerceAtMost(12f)
        val padY = max(2f, rect.height() * 0.04f).coerceAtMost(10f)
        val l = ((rect.left - padX) / bw).coerceIn(0f, 0.98f)
        val t = ((rect.top - padY) / bh).coerceIn(0f, 0.98f)
        val r = ((rect.right + padX) / bw).coerceIn(l + 0.01f, 1f)
        val b = ((rect.bottom + padY) / bh).coerceIn(t + 0.01f, 1f)
        return NormalizedRect(left = l, top = t, right = r, bottom = b)
    }
}

class MlKitPageTranslationBackend : PageTranslationBackend {

    override suspend fun detectLanguageAndBlocks(
        bitmap: Bitmap,
        comicType: ComicType,
        preferredSource: TranslationLanguage?
    ): DetectedPageOcrResult = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext DetectedPageOcrResult(
                detectedLanguage = preferredSource,
                ocrScript = preferredSource?.ocrScript ?: OcrScript.LATIN,
                blocks = emptyList()
            )
        }

        val inputImage = InputImage.fromBitmap(bitmap, 0)

        // If the user explicitly picked Japanese/Korean/Chinese (or any manual language), run matching recognizer first
        if (preferredSource != null) {
            val raw = runOcrWithScript(inputImage, preferredSource.ocrScript)
            val blocks = extractBlocksFromMlKitResult(bitmap, raw)
            val combinedText = blocks.joinToString(" ") { it.normalizedText }
            val identified = if (blocks.isNotEmpty()) identifyLanguage(combinedText) else null
            return@withContext DetectedPageOcrResult(
                detectedLanguage = identified ?: preferredSource,
                ocrScript = preferredSource.ocrScript,
                blocks = blocks
            )
        }

        // Auto mode: run Latin OCR first, and probe CJK scripts when reading Manga/Webtoon or Latin is sparse
        val latinTextResult = runOcrWithScript(inputImage, OcrScript.LATIN)
        val latinBlocks = extractBlocksFromMlKitResult(bitmap, latinTextResult)
        val latinSample = latinBlocks.joinToString(" ") { it.normalizedText }
        val latinLang = if (latinBlocks.isNotEmpty()) identifyLanguage(latinSample) else null

        val latinCharCount = latinSample.count { Character.isLetter(it) }
        val shouldTryAsianScript = comicType == ComicType.MANGA ||
            comicType == ComicType.WEBTOON ||
            latinCharCount < 8 ||
            latinLang == null

        if (shouldTryAsianScript) {
            val candidateScripts = when (comicType) {
                ComicType.MANGA -> listOf(OcrScript.JAPANESE, OcrScript.KOREAN, OcrScript.CHINESE)
                ComicType.WEBTOON -> listOf(OcrScript.KOREAN, OcrScript.JAPANESE, OcrScript.CHINESE)
                ComicType.COMIC -> listOf(OcrScript.JAPANESE, OcrScript.KOREAN, OcrScript.CHINESE)
            }
            for (script in candidateScripts) {
                val cjkResult = runOcrWithScript(inputImage, script)
                val cjkBlocks = extractBlocksFromMlKitResult(bitmap, cjkResult)
                if (cjkBlocks.isEmpty()) continue
                val cjkSample = cjkBlocks.joinToString(" ") { it.normalizedText }
                val cjkDetected = identifyLanguage(cjkSample)
                val expectedLang = when (script) {
                    OcrScript.JAPANESE -> TranslationLanguage.JAPANESE
                    OcrScript.KOREAN -> TranslationLanguage.KOREAN
                    OcrScript.CHINESE -> TranslationLanguage.CHINESE
                    OcrScript.LATIN -> null
                }
                val hasNativeIdeographs = cjkSample.any { ch ->
                    val block = Character.UnicodeBlock.of(ch)
                    block == Character.UnicodeBlock.HIRAGANA ||
                        block == Character.UnicodeBlock.KATAKANA ||
                        block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                        block == Character.UnicodeBlock.HANGUL_SYLLABLES ||
                        block == Character.UnicodeBlock.HANGUL_JAMO
                }
                if (hasNativeIdeographs && (cjkSample.length >= latinSample.length * 0.45f || latinLang == null)) {
                    return@withContext DetectedPageOcrResult(
                        detectedLanguage = cjkDetected ?: expectedLang,
                        ocrScript = script,
                        blocks = cjkBlocks
                    )
                }
            }
        }

        DetectedPageOcrResult(
            detectedLanguage = latinLang,
            ocrScript = OcrScript.LATIN,
            blocks = latinBlocks
        )
    }

    override suspend fun translatePage(
        bitmap: Bitmap,
        documentUri: String,
        pageIndex: Int,
        comicType: ComicType,
        ocrResult: DetectedPageOcrResult?,
        sourceLanguage: TranslationLanguage,
        targetLanguage: TranslationLanguage,
        onProgress: (TranslationProgressEvent) -> Unit
    ): TranslatedPageOverlay = withContext(Dispatchers.Default) {
        val activeOcr = if (ocrResult != null && ocrResult.ocrScript == sourceLanguage.ocrScript && ocrResult.blocks.isNotEmpty()) {
            ocrResult
        } else {
            detectLanguageAndBlocks(
                bitmap = bitmap,
                comicType = comicType,
                preferredSource = sourceLanguage
            )
        }

        if (activeOcr.blocks.isEmpty()) {
            return@withContext TranslatedPageOverlay(
                documentUri = documentUri,
                pageIndex = pageIndex,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                detectedSourceLanguage = activeOcr.detectedLanguage,
                blocks = emptyList()
            )
        }

        if (sourceLanguage == targetLanguage) {
            return@withContext TranslatedPageOverlay(
                documentUri = documentUri,
                pageIndex = pageIndex,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                detectedSourceLanguage = activeOcr.detectedLanguage,
                blocks = activeOcr.blocks.map { block ->
                    TranslatedTextBlock(
                        normBounds = block.normBounds,
                        originalText = block.rawText,
                        translatedText = block.rawText,
                        backgroundColorArgb = block.backgroundColorArgb,
                        textColorArgb = block.textColorArgb
                    )
                }
            )
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceLanguage.mlKitCode)
            .setTargetLanguage(targetLanguage.mlKitCode)
            .build()
        val translator = Translation.getClient(options)

        try {
            val needsDownload = !isLanguagePairDownloaded(sourceLanguage, targetLanguage)
            if (needsDownload) {
                onProgress(TranslationProgressEvent.DownloadingModels)
            }
            try {
                val conditions = DownloadConditions.Builder().build()
                translator.downloadModelIfNeeded(conditions).awaitTask()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                throw OfflineModelMissingException(sourceLanguage, targetLanguage, t)
            }

            onProgress(TranslationProgressEvent.TranslatingBlocks)
            val translatedBlocks = activeOcr.blocks.map { block ->
                val translated = try {
                    translator.translate(block.normalizedText).awaitTask().trim()
                        .ifBlank { block.rawText }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    block.rawText
                }
                TranslatedTextBlock(
                    normBounds = block.normBounds,
                    originalText = block.rawText,
                    translatedText = translated,
                    backgroundColorArgb = block.backgroundColorArgb,
                    textColorArgb = block.textColorArgb
                )
            }

            TranslatedPageOverlay(
                documentUri = documentUri,
                pageIndex = pageIndex,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                detectedSourceLanguage = activeOcr.detectedLanguage,
                blocks = translatedBlocks
            )
        } finally {
            runCatching { translator.close() }
        }
    }

    private suspend fun runOcrWithScript(image: InputImage, script: OcrScript): Text {
        val recognizer: TextRecognizer = when (script) {
            OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            OcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            OcrScript.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            OcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        }
        return try {
            recognizer.process(image).awaitTask()
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun identifyLanguage(sampleText: String): TranslationLanguage? {
        if (sampleText.isBlank()) return null
        val identifier = LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.32f)
                .build()
        )
        return try {
            val code = identifier.identifyLanguage(sampleText.take(600)).awaitTask()
            TranslationLanguage.fromBcp47(code)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { identifier.close() }
        }
    }

    private suspend fun isLanguagePairDownloaded(
        source: TranslationLanguage,
        target: TranslationLanguage
    ): Boolean {
        val modelManager = RemoteModelManager.getInstance()
        val srcOk = if (source == TranslationLanguage.ENGLISH) {
            true
        } else {
            runCatching {
                modelManager.isModelDownloaded(
                    TranslateRemoteModel.Builder(source.mlKitCode).build()
                ).awaitTask()
            }.getOrDefault(false)
        }
        val dstOk = if (target == TranslationLanguage.ENGLISH) {
            true
        } else {
            runCatching {
                modelManager.isModelDownloaded(
                    TranslateRemoteModel.Builder(target.mlKitCode).build()
                ).awaitTask()
            }.getOrDefault(false)
        }
        return srcOk && dstOk
    }

    private fun extractBlocksFromMlKitResult(bitmap: Bitmap, result: Text): List<ExtractedOcrBlock> {
        val extracted = mutableListOf<ExtractedOcrBlock>()
        for (block in result.textBlocks) {
            val rawLines = block.lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                val txt = line.text.trim()
                if (txt.isEmpty()) null else OcrLineBox(box, txt)
            }
            val units = if (rawLines.isNotEmpty()) {
                ComicTranslationTextUtils.groupOcrLinesIntoTranslationRects(rawLines)
            } else {
                val box = block.boundingBox
                val txt = block.text.trim()
                if (box != null && txt.isNotEmpty()) listOf(OcrLineBox(box, txt)) else emptyList()
            }
            for (unit in units) {
                val normalizedText = ComicTranslationTextUtils.normalizeComicTextForTranslation(unit.text)
                if (!ComicTranslationTextUtils.hasMeaningfulText(normalizedText)) continue
                val (bgColor, textColor) = ComicTranslationTextUtils.samplePredominantBackgroundColor(
                    bitmap = bitmap,
                    rect = unit.rect
                )
                val normBounds = ComicTranslationTextUtils.padNormalizedBounds(
                    rect = unit.rect,
                    bitmapWidth = bitmap.width,
                    bitmapHeight = bitmap.height
                )
                extracted.add(
                    ExtractedOcrBlock(
                        normBounds = normBounds,
                        rawText = unit.text,
                        normalizedText = normalizedText,
                        backgroundColorArgb = bgColor,
                        textColorArgb = textColor
                    )
                )
            }
        }
        return extracted.sortedWith(
            compareBy<ExtractedOcrBlock> { (it.normBounds.top * 10f).toInt() }
                .thenBy { it.normBounds.left }
        )
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) {
                continuation.resume(result)
            }
        }
        addOnFailureListener { exception ->
            if (continuation.isActive) {
                continuation.resumeWithException(exception)
            }
        }
        addOnCanceledListener {
            if (continuation.isActive) {
                continuation.cancel()
            }
        }
    }
}
