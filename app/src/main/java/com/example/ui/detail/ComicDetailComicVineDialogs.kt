package com.example.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ReadingGuideEntity
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.ui.collection.CollectionCoverThumbnail
import com.example.ui.explore.GuideImportOption
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

@Composable
internal fun ComicDetailMissingApiKeyDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.detail_cv_missing_key_title))
        },
        text = {
            Text(
                text = stringResource(R.string.detail_cv_missing_key_body),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenSettings()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("comic_detail_go_settings_button")
            ) {
                Text(stringResource(R.string.detail_cv_go_to_settings))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("comic_detail_missing_key_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun ComicDetailComicVineSearchDialog(
    titleQuery: String,
    issueQuery: String,
    isSearching: Boolean,
    hasSearched: Boolean,
    errorMessage: String?,
    results: List<ComicVineIssueSearchResult>,
    eInkMode: Boolean,
    onTitleQueryChange: (String) -> Unit,
    onIssueQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectResult: (ComicVineIssueSearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.detail_cv_search_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = titleQuery,
                    onValueChange = onTitleQueryChange,
                    label = { Text(stringResource(R.string.detail_cv_search_title_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cv_search_title_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = issueQuery,
                        onValueChange = onIssueQueryChange,
                        label = { Text(stringResource(R.string.detail_cv_search_issue_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cv_search_issue_input")
                    )

                    Button(
                        onClick = onSearch,
                        enabled = !isSearching,
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("cv_search_submit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_search))
                    }
                }

                when {
                    isSearching -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.testTag("cv_search_loading")
                            )
                        }
                    }

                    !errorMessage.isNullOrBlank() -> {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.error,
                            modifier = Modifier.testTag("cv_search_error")
                        )
                    }

                    !hasSearched -> {
                        Text(
                            text = stringResource(R.string.detail_cv_search_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }

                    results.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.detail_cv_search_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("cv_search_empty")
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cv_search_results_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            results.forEach { item ->
                                ComicVineIssueResultRow(
                                    item = item,
                                    eInkMode = eInkMode,
                                    eInkPaper = eInkPaper,
                                    eInkInk = eInkInk,
                                    onClick = { onSelectResult(item) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cv_search_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun ComicVineIssueResultRow(
    item: ComicVineIssueSearchResult,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val resolvedYear = item.seriesStartYear.ifBlank {
        com.example.data.archive.ComicMatchingUtils.extractYear(null, item.releaseDate).orEmpty()
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (eInkMode) eInkInk else colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag("cv_search_result_${item.externalIssueId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollectionCoverThumbnail(
                coverUrl = item.coverUrl,
                title = item.seriesTitle,
                modifier = Modifier
                    .width(46.dp)
                    .height(68.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.seriesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.issueNumber.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.primary)
                        ) {
                            Text(
                                text = "#${item.issueNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (eInkMode) eInkInk else colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (resolvedYear.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.secondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                if (eInkMode) eInkInk else colorScheme.secondary.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.detail_cv_year_label, resolvedYear),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (eInkMode) eInkInk else colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                val secondaryMeta = buildList {
                    if (item.publisher.isNotBlank()) add(item.publisher)
                    if (item.issueTitle.isNotBlank() &&
                        !item.issueTitle.equals(item.seriesTitle, ignoreCase = true)
                    ) {
                        add(item.issueTitle)
                    }
                }.joinToString(" • ")

                if (secondaryMeta.isNotBlank()) {
                    Text(
                        text = secondaryMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private enum class DetailGuideChoiceMode {
    ADD_TO_EXISTING,
    CREATE_NEW,
    NONE
}

@Composable
internal fun ComicDetailGuideChoiceDialog(
    result: ComicVineIssueSearchResult,
    existingGuides: List<ReadingGuideEntity>,
    eInkMode: Boolean,
    onConfirm: (GuideImportOption) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    var selectedMode by remember(result) { mutableStateOf<DetailGuideChoiceMode?>(null) }
    var selectedExistingGuideId by remember(result) { mutableStateOf<Long?>(null) }

    val canConfirm = when (selectedMode) {
        DetailGuideChoiceMode.CREATE_NEW -> true
        DetailGuideChoiceMode.NONE -> true
        DetailGuideChoiceMode.ADD_TO_EXISTING -> selectedExistingGuideId != null &&
            existingGuides.any { it.id == selectedExistingGuideId }
        null -> false
    }

    val resolvedYear = result.seriesStartYear.ifBlank {
        com.example.data.archive.ComicMatchingUtils.extractYear(null, result.releaseDate).orEmpty()
    }
    val summaryHeader = buildString {
        append(result.seriesTitle)
        if (resolvedYear.isNotBlank()) append(" ($resolvedYear)")
        if (result.issueNumber.isNotBlank()) append(" #${result.issueNumber}")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.detail_cv_guide_choice_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = summaryHeader,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (eInkMode) eInkInk else colorScheme.onSurface
                        )
                        if (result.publisher.isNotBlank()) {
                            Text(
                                text = result.publisher,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.detail_cv_guide_choice_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
                )

                // Option 1: Add to an existing reading guide
                DetailGuideChoiceOptionCard(
                    selected = selectedMode == DetailGuideChoiceMode.ADD_TO_EXISTING,
                    title = stringResource(R.string.detail_cv_guide_option_existing),
                    subtitle = if (existingGuides.isEmpty()) {
                        stringResource(R.string.explore_guide_option_existing_empty)
                    } else {
                        stringResource(R.string.detail_cv_guide_option_existing_sub)
                    },
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "detail_guide_choice_existing",
                    onClick = { selectedMode = DetailGuideChoiceMode.ADD_TO_EXISTING }
                )

                if (selectedMode == DetailGuideChoiceMode.ADD_TO_EXISTING) {
                    if (existingGuides.isEmpty()) {
                        Text(
                            text = stringResource(R.string.explore_guide_option_no_guides_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 4.dp)
                                .testTag("detail_guide_choice_existing_empty_notice")
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp)
                                .testTag("detail_guide_choice_existing_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingGuides.forEach { guide ->
                                val isPicked = selectedExistingGuideId == guide.id
                                Surface(
                                    onClick = { selectedExistingGuideId = guide.id },
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        eInkMode -> eInkPaper
                                        isPicked -> colorScheme.primaryContainer
                                        else -> colorScheme.surfaceVariant.copy(alpha = 0.6f)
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
                                        .testTag("detail_guide_choice_existing_item_${guide.id}")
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
                }

                // Option 2: Create a new reading guide
                DetailGuideChoiceOptionCard(
                    selected = selectedMode == DetailGuideChoiceMode.CREATE_NEW,
                    title = stringResource(R.string.detail_cv_guide_option_create_new),
                    subtitle = stringResource(
                        R.string.explore_guide_option_create_new_sub,
                        result.seriesTitle
                    ),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "detail_guide_choice_create_new",
                    onClick = { selectedMode = DetailGuideChoiceMode.CREATE_NEW }
                )

                // Option 3: Only download comic info
                DetailGuideChoiceOptionCard(
                    selected = selectedMode == DetailGuideChoiceMode.NONE,
                    title = stringResource(R.string.detail_cv_guide_option_none),
                    subtitle = stringResource(R.string.detail_cv_guide_option_none_sub),
                    eInkMode = eInkMode,
                    eInkPaper = eInkPaper,
                    eInkInk = eInkInk,
                    testTag = "detail_guide_choice_none",
                    onClick = { selectedMode = DetailGuideChoiceMode.NONE }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val option = when (selectedMode) {
                        DetailGuideChoiceMode.CREATE_NEW -> GuideImportOption.CreateNew
                        DetailGuideChoiceMode.ADD_TO_EXISTING -> {
                            val id = selectedExistingGuideId ?: return@Button
                            GuideImportOption.AddToExisting(id)
                        }
                        DetailGuideChoiceMode.NONE -> GuideImportOption.None
                        null -> return@Button
                    }
                    onConfirm(option)
                },
                enabled = canConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("detail_guide_choice_confirm_button")
            ) {
                Text(stringResource(R.string.detail_cv_guide_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("detail_guide_choice_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun DetailGuideChoiceOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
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
            selected -> colorScheme.primaryContainer.copy(alpha = 0.65f)
            else -> colorScheme.surfaceVariant.copy(alpha = 0.45f)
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
            .heightIn(min = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (eInkMode) eInkInk else colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
