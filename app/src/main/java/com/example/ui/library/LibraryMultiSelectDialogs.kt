package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReadingGuideEntity
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

private enum class MultiLinkGuideMode {
    EXISTING,
    CREATE_NEW
}

@Composable
fun MultiSelectLinkToGuideDialog(
    books: List<ComicBookEntity>,
    availableGuides: List<ReadingGuideEntity>,
    eInkMode: Boolean,
    onDismiss: () -> Unit,
    onLinkToExistingGuide: (Long) -> Unit,
    onCreateAndLinkGuide: (guideName: String, publisher: String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    var mode by remember(availableGuides.isEmpty()) {
        mutableStateOf(
            if (availableGuides.isEmpty()) MultiLinkGuideMode.CREATE_NEW else MultiLinkGuideMode.EXISTING
        )
    }
    var selectedGuideId by remember(availableGuides) {
        mutableStateOf(availableGuides.firstOrNull()?.id)
    }
    var newGuideName by remember { mutableStateOf("") }
    var newGuidePublisher by remember { mutableStateOf("") }

    val canConfirm = when (mode) {
        MultiLinkGuideMode.EXISTING -> selectedGuideId != null && availableGuides.any { it.id == selectedGuideId }
        MultiLinkGuideMode.CREATE_NEW -> newGuideName.trim().isNotEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Link,
                contentDescription = null,
                tint = if (eInkMode) eInkInk else colorScheme.primary
            )
        },
        title = {
            Text(stringResource(R.string.library_multi_link_guide_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (books.size == 1) {
                        stringResource(R.string.library_multi_link_guide_subtitle_single, books.first().title)
                    } else {
                        stringResource(R.string.library_multi_link_guide_subtitle_plural, books.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                )

                if (availableGuides.isNotEmpty()) {
                    GuideModeOptionRow(
                        selected = mode == MultiLinkGuideMode.EXISTING,
                        title = stringResource(R.string.library_multi_link_existing_guide),
                        eInkMode = eInkMode,
                        eInkPaper = eInkPaper,
                        eInkInk = eInkInk,
                        testTag = "multi_link_mode_existing",
                        onClick = { mode = MultiLinkGuideMode.EXISTING }
                    )

                    if (mode == MultiLinkGuideMode.EXISTING) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp)
                                .testTag("multi_link_existing_guides_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableGuides.forEach { guide ->
                                val isPicked = selectedGuideId == guide.id
                                Surface(
                                    onClick = { selectedGuideId = guide.id },
                                    shape = RoundedCornerShape(10.dp),
                                    color = when {
                                        eInkMode -> eInkPaper
                                        isPicked -> colorScheme.primaryContainer
                                        else -> colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 2.dp else 1.dp,
                                        color = when {
                                            eInkMode -> eInkInk
                                            isPicked -> colorScheme.primary
                                            else -> colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("multi_link_guide_item_${guide.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = guide.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                color = when {
                                                    eInkMode -> eInkInk
                                                    isPicked -> colorScheme.onPrimaryContainer
                                                    else -> colorScheme.onSurface
                                                },
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (guide.publisher.isNotBlank()) {
                                                Text(
                                                    text = guide.publisher,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = when {
                                                        eInkMode -> eInkInk.copy(alpha = 0.8f)
                                                        isPicked -> colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                        else -> colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.library_multi_link_no_guides_create_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("multi_link_no_guides_hint")
                    )
                }

                GuideModeOptionRow(
                    selected = mode == MultiLinkGuideMode.CREATE_NEW,
                    title = stringResource(R.string.library_multi_link_create_new_guide),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "multi_link_mode_create_new",
                    onClick = { mode = MultiLinkGuideMode.CREATE_NEW }
                )

                if (mode == MultiLinkGuideMode.CREATE_NEW) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newGuideName,
                            onValueChange = { newGuideName = it },
                            label = { Text(stringResource(R.string.guides_name_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("multi_link_new_guide_name_input")
                        )
                        OutlinedTextField(
                            value = newGuidePublisher,
                            onValueChange = { newGuidePublisher = it },
                            label = { Text(stringResource(R.string.guides_publisher_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("multi_link_new_guide_publisher_input")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (mode) {
                        MultiLinkGuideMode.EXISTING -> {
                            val id = selectedGuideId ?: return@Button
                            onLinkToExistingGuide(id)
                        }
                        MultiLinkGuideMode.CREATE_NEW -> {
                            onCreateAndLinkGuide(newGuideName.trim(), newGuidePublisher.trim())
                        }
                    }
                },
                enabled = canConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("multi_link_guide_confirm_button")
            ) {
                Icon(
                    imageVector = if (mode == MultiLinkGuideMode.CREATE_NEW) Icons.Outlined.Add else Icons.Outlined.BookmarkAdded,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (mode == MultiLinkGuideMode.CREATE_NEW) {
                        stringResource(R.string.library_multi_link_create_and_add)
                    } else {
                        stringResource(R.string.action_link)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("multi_link_guide_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun GuideModeOptionRow(
    selected: Boolean,
    title: String,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = when {
            eInkMode -> eInkPaper
            selected -> colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = when {
                eInkMode -> eInkInk
                selected -> colorScheme.primary
                else -> colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (eInkMode) eInkInk else colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private enum class PostGuideSeriesMode {
    CREATE_NEW,
    EXISTING
}

@Composable
fun AssignSeriesAfterGuideLinkDialog(
    prompt: PendingSeriesAssignmentAfterGuideLink,
    availableSeries: List<SeriesSummary>,
    eInkMode: Boolean,
    onAssignToSeries: (String) -> Unit,
    onSkip: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    var mode by remember(prompt) { mutableStateOf(PostGuideSeriesMode.CREATE_NEW) }
    var newSeriesName by remember(prompt) { mutableStateOf(prompt.suggestedGuideName) }
    var selectedExistingSeries by remember(prompt, availableSeries) {
        mutableStateOf(availableSeries.firstOrNull()?.displayName)
    }

    val canConfirm = when (mode) {
        PostGuideSeriesMode.CREATE_NEW -> newSeriesName.trim().isNotEmpty()
        PostGuideSeriesMode.EXISTING -> !selectedExistingSeries.isNullOrBlank()
    }

    AlertDialog(
        onDismissRequest = onSkip,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = if (eInkMode) eInkInk else colorScheme.primary
            )
        },
        title = {
            Text(stringResource(R.string.library_post_guide_series_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (prompt.documentUris.size == 1) {
                        stringResource(R.string.library_post_guide_series_body_single, prompt.suggestedGuideName)
                    } else {
                        stringResource(
                            R.string.library_post_guide_series_body_plural,
                            prompt.documentUris.size,
                            prompt.suggestedGuideName
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                )

                GuideModeOptionRow(
                    selected = mode == PostGuideSeriesMode.CREATE_NEW,
                    title = stringResource(R.string.library_post_guide_series_create_new),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "post_guide_series_mode_new",
                    onClick = { mode = PostGuideSeriesMode.CREATE_NEW }
                )

                if (mode == PostGuideSeriesMode.CREATE_NEW) {
                    OutlinedTextField(
                        value = newSeriesName,
                        onValueChange = { newSeriesName = it },
                        label = { Text(stringResource(R.string.move_series_name_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp)
                            .testTag("post_guide_series_name_input")
                    )
                }

                if (availableSeries.isNotEmpty()) {
                    GuideModeOptionRow(
                        selected = mode == PostGuideSeriesMode.EXISTING,
                        title = stringResource(R.string.library_post_guide_series_pick_existing),
                        eInkMode = eInkMode,
                        eInkPaper = eInkPaper,
                        eInkInk = eInkInk,
                        testTag = "post_guide_series_mode_existing",
                        onClick = { mode = PostGuideSeriesMode.EXISTING }
                    )

                    if (mode == PostGuideSeriesMode.EXISTING) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp)
                                .testTag("post_guide_series_existing_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableSeries.forEach { series ->
                                val isPicked = selectedExistingSeries == series.displayName
                                Surface(
                                    onClick = { selectedExistingSeries = series.displayName },
                                    shape = RoundedCornerShape(10.dp),
                                    color = when {
                                        eInkMode -> eInkPaper
                                        isPicked -> colorScheme.primaryContainer
                                        else -> colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 2.dp else 1.dp,
                                        color = when {
                                            eInkMode -> eInkInk
                                            isPicked -> colorScheme.primary
                                            else -> colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("post_guide_series_item_${series.seriesKey}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = series.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                            color = when {
                                                eInkMode -> eInkInk
                                                isPicked -> colorScheme.onPrimaryContainer
                                                else -> colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${series.count}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                eInkMode -> eInkInk
                                                isPicked -> colorScheme.onPrimaryContainer
                                                else -> colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = when (mode) {
                        PostGuideSeriesMode.CREATE_NEW -> newSeriesName.trim()
                        PostGuideSeriesMode.EXISTING -> selectedExistingSeries?.trim().orEmpty()
                    }
                    if (target.isNotEmpty()) {
                        onAssignToSeries(target)
                    }
                },
                enabled = canConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("post_guide_series_confirm_button")
            ) {
                Text(stringResource(R.string.library_post_guide_series_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("post_guide_series_skip_button")
            ) {
                Text(stringResource(R.string.library_post_guide_series_skip))
            }
        }
    )
}
