package com.example.ui.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.archive.LocalSeriesSuggestion
import com.example.data.local.ReadingGuideEntity
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

@Composable
fun ExploreWizardLocalSeriesDialog(
    remoteSeriesTitle: String,
    localSeriesNames: List<String>,
    suggestions: List<LocalSeriesSuggestion>,
    bookCountsBySeries: Map<String, Int>,
    onSelectSeries: (String) -> Unit,
    onContinueWithoutFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var filterQuery by remember(remoteSeriesTitle) { mutableStateOf("") }

    val bestMatch = suggestions.firstOrNull { it.isStrongMatch }
    val filteredSeries = remember(localSeriesNames, filterQuery, bestMatch) {
        val clean = filterQuery.trim().lowercase()
        localSeriesNames.filter { name ->
            val matchesFilter = clean.isEmpty() || name.lowercase().contains(clean)
            val hideBestMatchDuplicate = clean.isEmpty() && bestMatch != null && name == bestMatch.seriesName
            matchesFilter && !hideBestMatchDuplicate
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colorScheme.secondaryContainer,
                    modifier = Modifier.testTag("explore_wizard_step_local_badge")
                ) {
                    Text(
                        text = stringResource(R.string.explore_wizard_step_local),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(stringResource(R.string.explore_pick_series_title))
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (bestMatch != null) {
                    val fileCount = bookCountsBySeries[bestMatch.seriesName] ?: 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.primaryContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.5.dp, colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explore_best_match_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.explore_suggested_local_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary
                                )
                            }
                            Button(
                                onClick = { onSelectSeries(bestMatch.seriesName) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("explore_best_match_button")
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.explore_suggested_local_button,
                                        bestMatch.seriesName,
                                        fileCount
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (localSeriesNames.size > 4 || bestMatch == null) {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text(stringResource(R.string.explore_filter_local_series_hint)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explore_local_series_filter_input")
                    )
                }

                if (bestMatch != null && filteredSeries.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.explore_other_local_series_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                if (filteredSeries.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredSeries.forEach { seriesName ->
                            val count = bookCountsBySeries[seriesName] ?: 0
                            Surface(
                                onClick = { onSelectSeries(seriesName) },
                                shape = RoundedCornerShape(8.dp),
                                color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("pick_series_$seriesName")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FolderOpen,
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = seriesName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (count > 0) {
                                        Text(
                                            text = "($count)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = onContinueWithoutFiles,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("explore_skip_local_files_button")
                    ) {
                        Text(
                            text = stringResource(R.string.explore_skip_local_files_button),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = stringResource(R.string.explore_import_local_only_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pick_series_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private enum class WizardGuideChoiceRadio {
    CREATE_NEW,
    ADD_TO_EXISTING,
    NONE
}

@Composable
fun ExploreWizardGuideChoiceDialog(
    prompt: PendingGuideCreationPrompt,
    existingGuides: List<ReadingGuideEntity>,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onConfirm: (GuideImportOption) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedMode by remember(prompt) { mutableStateOf<WizardGuideChoiceRadio?>(null) }
    var selectedExistingGuideId by remember(prompt) { mutableStateOf<Long?>(null) }

    val canConfirm = when (selectedMode) {
        WizardGuideChoiceRadio.CREATE_NEW -> true
        WizardGuideChoiceRadio.NONE -> true
        WizardGuideChoiceRadio.ADD_TO_EXISTING -> selectedExistingGuideId != null &&
            existingGuides.any { it.id == selectedExistingGuideId }
        null -> false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colorScheme.secondaryContainer,
                    modifier = Modifier.testTag("explore_wizard_step_guide_badge")
                ) {
                    Text(
                        text = stringResource(R.string.explore_wizard_step_guide),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(stringResource(R.string.explore_guide_choice_title))
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.explore_guide_choice_body,
                        prompt.issuesToImport.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )

                WizardGuideChoiceOptionCard(
                    selected = selectedMode == WizardGuideChoiceRadio.CREATE_NEW,
                    title = stringResource(R.string.explore_guide_option_create_new),
                    subtitle = stringResource(
                        R.string.explore_guide_option_create_new_sub,
                        prompt.series.title
                    ),
                    testTag = "guide_choice_create_new",
                    onClick = { selectedMode = WizardGuideChoiceRadio.CREATE_NEW }
                )

                WizardGuideChoiceOptionCard(
                    selected = selectedMode == WizardGuideChoiceRadio.ADD_TO_EXISTING,
                    title = stringResource(R.string.explore_guide_option_existing),
                    subtitle = if (existingGuides.isEmpty()) {
                        stringResource(R.string.explore_guide_option_existing_empty)
                    } else {
                        stringResource(R.string.explore_guide_option_existing_sub)
                    },
                    testTag = "guide_choice_existing",
                    onClick = { selectedMode = WizardGuideChoiceRadio.ADD_TO_EXISTING }
                )

                if (selectedMode == WizardGuideChoiceRadio.ADD_TO_EXISTING) {
                    if (existingGuides.isEmpty()) {
                        Text(
                            text = stringResource(R.string.explore_guide_option_no_guides_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 4.dp)
                                .testTag("guide_choice_existing_empty_notice")
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp)
                                .testTag("guide_choice_existing_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingGuides.forEach { guide ->
                                val isPicked = selectedExistingGuideId == guide.id
                                Surface(
                                    onClick = { selectedExistingGuideId = guide.id },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isPicked) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 1.5.dp else 1.dp,
                                        color = if (isPicked) colorScheme.primary else colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("guide_choice_existing_item_${guide.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = guide.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isPicked) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (guide.publisher.isNotBlank()) {
                                                Text(
                                                    text = guide.publisher,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isPicked) {
                                                        colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                    } else {
                                                        colorScheme.onSurfaceVariant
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

                WizardGuideChoiceOptionCard(
                    selected = selectedMode == WizardGuideChoiceRadio.NONE,
                    title = stringResource(R.string.explore_guide_option_none),
                    subtitle = stringResource(R.string.explore_guide_option_none_sub),
                    testTag = "guide_choice_none",
                    onClick = { selectedMode = WizardGuideChoiceRadio.NONE }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val option = when (selectedMode) {
                        WizardGuideChoiceRadio.CREATE_NEW -> GuideImportOption.CreateNew
                        WizardGuideChoiceRadio.ADD_TO_EXISTING -> {
                            val id = selectedExistingGuideId ?: return@Button
                            GuideImportOption.AddToExisting(id)
                        }
                        WizardGuideChoiceRadio.NONE -> GuideImportOption.None
                        null -> return@Button
                    }
                    onConfirm(option)
                },
                enabled = canConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("guide_choice_confirm_button")
            ) {
                Text(stringResource(R.string.explore_guide_confirm_import))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canGoBack) {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("guide_choice_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_back))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("guide_choice_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun WizardGuideChoiceOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colorScheme.primary else colorScheme.outlineVariant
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
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
