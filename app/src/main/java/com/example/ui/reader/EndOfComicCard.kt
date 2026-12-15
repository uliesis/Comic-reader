package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.library.SeriesNameParser
import com.example.data.local.ComicBookEntity
import com.example.data.local.ComicLinkEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity

@Immutable
data class NextComicSuggestion(
    val documentUri: String,
    val title: String,
    val displayLabel: String,
    val isFromReadingGuide: Boolean
)

@Immutable
data class EndOfComicCardState(
    val isVisible: Boolean = false,
    val finishedDisplayLabel: String = "",
    val nextComic: NextComicSuggestion? = null
)

fun resolveEndOfComicCardState(
    currentDocumentUri: String,
    fallbackTitle: String,
    libraryBooks: List<ComicBookEntity>,
    guides: List<ReadingGuideEntity>,
    steps: List<ReadingGuideStepEntity>,
    links: List<ComicLinkEntity>
): EndOfComicCardState {
    val booksByUri = libraryBooks.associateBy { it.documentUri }
    val currentBook = booksByUri[currentDocumentUri]
    val finishedLabel = currentBook?.title?.takeIf { it.isNotBlank() }
        ?: fallbackTitle.ifBlank { currentBook?.fileName.orEmpty() }

    // 1. Check Reading Guide sequence first (can span different series)
    val directStep = steps.firstOrNull { it.linkedDocumentUri == currentDocumentUri }
    val linkedStep = directStep ?: links
        .firstOrNull { it.documentUri == currentDocumentUri }
        ?.guideStepId
        ?.let { stepId -> steps.firstOrNull { it.id == stepId } }

    var nextSuggestion: NextComicSuggestion? = null
    if (linkedStep != null) {
        val guideSteps = steps
            .filter { it.guideId == linkedStep.guideId }
            .sortedWith(compareBy<ReadingGuideStepEntity> { it.sortOrder }.thenBy { it.id })
        val curIdx = guideSteps.indexOfFirst { it.id == linkedStep.id }
        if (curIdx >= 0) {
            for (i in (curIdx + 1) until guideSteps.size) {
                val candidateStep = guideSteps[i]
                val candidateUri = candidateStep.linkedDocumentUri
                    ?.takeIf { it.isNotBlank() && it in booksByUri }
                    ?: links.firstOrNull { it.guideStepId == candidateStep.id }
                        ?.documentUri
                        ?.takeIf { it.isNotBlank() && it in booksByUri }
                if (candidateUri != null) {
                    val nextBook = booksByUri.getValue(candidateUri)
                    val label = candidateStep.title.takeIf { it.isNotBlank() } ?: nextBook.title
                    nextSuggestion = NextComicSuggestion(
                        documentUri = nextBook.documentUri,
                        title = nextBook.title,
                        displayLabel = label,
                        isFromReadingGuide = true
                    )
                    break
                }
            }
        }
    } else if (currentBook != null && !currentBook.seriesExcluded) {
        // 2. Fallback to next issue in the same series present in the user's library
        fun effectiveSeriesKey(book: ComicBookEntity): String? {
            if (book.seriesExcluded) return null
            val manual = book.manualSeriesName?.trim()
            if (!manual.isNullOrEmpty()) {
                return SeriesNameParser.normalizeSeriesKey(manual).ifBlank { manual.lowercase() }
            }
            val parsed = SeriesNameParser.parse(book.fileName.ifBlank { book.title })
            return parsed.seriesKey.takeIf { it.isNotBlank() }
        }

        val currentSeriesKey = effectiveSeriesKey(currentBook)
        if (!currentSeriesKey.isNullOrBlank()) {
            val sameSeries = libraryBooks
                .filter { effectiveSeriesKey(it) == currentSeriesKey }
                .sortedWith { a, b ->
                    SeriesNameParser.compareIssues(
                        aInfo = SeriesNameParser.parse(a.fileName.ifBlank { a.title }),
                        aFileName = a.fileName.ifBlank { a.title },
                        bInfo = SeriesNameParser.parse(b.fileName.ifBlank { b.title }),
                        bFileName = b.fileName.ifBlank { b.title }
                    )
                }
            val curIdx = sameSeries.indexOfFirst { it.documentUri == currentDocumentUri }
            val nextBook = if (curIdx >= 0) sameSeries.getOrNull(curIdx + 1) else null
            if (nextBook != null) {
                val parsed = SeriesNameParser.parse(nextBook.title.ifBlank { nextBook.fileName })
                val num = parsed.issueNumber
                val displayLabel = if (num != null) {
                    if (num == num.toLong().toDouble()) "#${num.toLong()}" else "#$num"
                } else {
                    nextBook.title
                }
                nextSuggestion = NextComicSuggestion(
                    documentUri = nextBook.documentUri,
                    title = nextBook.title,
                    displayLabel = displayLabel,
                    isFromReadingGuide = false
                )
            }
        }
    }

    return EndOfComicCardState(
        isVisible = true,
        finishedDisplayLabel = finishedLabel,
        nextComic = nextSuggestion
    )
}

@Composable
fun EndOfComicOverlayCard(
    cardState: EndOfComicCardState,
    eInkMode: Boolean,
    onReadNext: (String) -> Unit,
    onBackToLibrary: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!cardState.isVisible) return

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (eInkMode) eInkPaper.copy(alpha = 0.75f) else Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(24.dp)
            .testTag("reader_end_of_comic_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (eInkMode) eInkPaper else colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = if (eInkMode) 2.dp else 1.dp,
                color = if (eInkMode) eInkInk else colorScheme.outlineVariant
            ),
            tonalElevation = if (eInkMode) 0.dp else 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("reader_end_of_comic_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (eInkMode) eInkInk else colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = stringResource(R.string.reader_end_finished_title, cardState.finishedDisplayLabel),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (eInkMode) eInkInk else colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_end_finished_title")
                    )
                }

                val next = cardState.nextComic
                if (next != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (eInkMode) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (eInkMode) eInkInk else colorScheme.primary.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.reader_end_next_label, next.displayLabel),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (eInkMode) eInkInk else colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("reader_end_next_label")
                            )
                            if (next.isFromReadingGuide) {
                                Text(
                                    text = stringResource(R.string.reader_end_next_from_guide),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (eInkMode) eInkInk else colorScheme.primary
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { onReadNext(next.documentUri) },
                        colors = if (eInkMode) {
                            ButtonDefaults.buttonColors(containerColor = eInkInk, contentColor = eInkPaper)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reader_end_read_next_button")
                    ) {
                        Text(stringResource(R.string.reader_end_read_next))
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.NavigateNext,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.reader_end_no_next_in_library),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("reader_end_no_next_message")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onBackToLibrary,
                        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("reader_end_back_library_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.LibraryBooks,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.reader_end_back_to_library),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reader_end_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}
