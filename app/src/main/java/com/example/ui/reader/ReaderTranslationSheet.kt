package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.data.local.UserIdiomEntity
import com.example.data.translation.PageTranslationUiState
import com.example.data.translation.TranslationLanguage
import com.example.ui.i18n.ProvideAppLocale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderTranslationSheet(
    translationState: PageTranslationUiState,
    hasOverlayOnCurrentPage: Boolean,
    isOverlayVisibleOnCurrentPage: Boolean,
    hasAnyTranslatedPages: Boolean = hasOverlayOnCurrentPage,
    userIdioms: List<UserIdiomEntity> = emptyList(),
    onDismiss: () -> Unit,
    onSelectManualSource: (TranslationLanguage?) -> Unit,
    onSelectTargetLanguage: (TranslationLanguage) -> Unit,
    onSetAutoTranslateEnabled: (Boolean) -> Unit = {},
    onAddUserIdiom: (String, String) -> Unit = { _, _ -> },
    onUpdateUserIdiom: (Long, String, String) -> Unit = { _, _, _ -> },
    onDeleteUserIdiom: (Long) -> Unit = {},
    onConfirmTranslate: () -> Unit,
    onStopTranslating: () -> Unit = {},
    onToggleOverlayVisibility: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showIdiomDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        ProvideAppLocale {
            val colorScheme = MaterialTheme.colorScheme
            var sourceDropdownExpanded by remember { mutableStateOf(false) }

            val detectedLangName = translationState.detectedSourceLanguage?.let {
                stringResource(it.labelRes)
            }
            val currentSourceSummary = when {
                translationState.isDetectingLanguage -> {
                    stringResource(R.string.reader_translate_source_detecting)
                }
                translationState.manualSourceLanguage != null -> {
                    stringResource(translationState.manualSourceLanguage.labelRes)
                }
                detectedLangName != null -> {
                    stringResource(R.string.reader_translate_source_auto_detected, detectedLangName)
                }
                else -> {
                    stringResource(R.string.reader_translate_source_auto_unknown)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("reader_translate_sheet"),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Translate,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.reader_translate_sheet_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.reader_translate_sheet_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("translate_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close)
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                // Source language (auto-detected + manual override dropdown)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.reader_translate_source_label),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (translationState.manualSourceLanguage != null) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.reader_translate_source_manual_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            onClick = { sourceDropdownExpanded = true },
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("translate_source_selector")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (translationState.isDetectingLanguage) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (translationState.isUsingAutoSource) {
                                            colorScheme.primary
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Text(
                                    text = currentSourceSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Icon(
                                    imageVector = Icons.Outlined.ArrowDropDown,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = sourceDropdownExpanded,
                            onDismissRequest = { sourceDropdownExpanded = false }
                        ) {
                            ProvideAppLocale {
                                val autoLabel = if (detectedLangName != null) {
                                    stringResource(R.string.reader_translate_source_auto_option, detectedLangName)
                                } else {
                                    stringResource(R.string.reader_translate_source_auto_option_unknown)
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = autoLabel,
                                            fontWeight = if (translationState.manualSourceLanguage == null) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        )
                                    },
                                    leadingIcon = if (translationState.manualSourceLanguage == null) {
                                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        sourceDropdownExpanded = false
                                        onSelectManualSource(null)
                                    },
                                    modifier = Modifier.testTag("translate_source_option_auto")
                                )
                                HorizontalDivider()
                                TranslationLanguage.entries.forEach { lang ->
                                    val isSelected = translationState.manualSourceLanguage == lang
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(lang.labelRes),
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        },
                                        leadingIcon = if (isSelected) {
                                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            sourceDropdownExpanded = false
                                            onSelectManualSource(lang)
                                        },
                                        modifier = Modifier.testTag("translate_source_option_${lang.mlKitCode}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Target language selector (chips)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.reader_translate_target_label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TranslationLanguage.entries.forEach { lang ->
                            val selected = translationState.targetLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectTargetLanguage(lang) },
                                label = { Text(stringResource(lang.labelRes)) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.testTag("translate_target_chip_${lang.mlKitCode}")
                            )
                        }
                    }
                }

                // Auto-translate switch below target language selector
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.reader_translate_auto_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.reader_translate_auto_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = translationState.autoTranslateEnabled,
                            onCheckedChange = onSetAutoTranslateEnabled,
                            modifier = Modifier.testTag("translate_auto_switch")
                        )
                    }
                }

                if (!translationState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = translationState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Action buttons
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onConfirmTranslate,
                        enabled = !translationState.isTranslating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("translate_confirm_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Translate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hasOverlayOnCurrentPage) {
                                stringResource(R.string.reader_translate_retranslate_button)
                            } else {
                                stringResource(R.string.reader_translate_confirm_button)
                            }
                        )
                    }

                    val canStopTranslating = hasOverlayOnCurrentPage ||
                        hasAnyTranslatedPages ||
                        translationState.autoTranslateEnabled ||
                        translationState.isTranslating ||
                        translationState.isDownloadingModel
                    if (canStopTranslating) {
                        OutlinedButton(
                            onClick = onStopTranslating,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.error),
                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("translate_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.reader_translate_stop_button))
                        }
                    }

                    OutlinedButton(
                        onClick = { showIdiomDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("translate_add_idiom_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.reader_translate_add_idiom_button))
                    }

                    if (hasOverlayOnCurrentPage) {
                        OutlinedButton(
                            onClick = onToggleOverlayVisibility,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("translate_toggle_visibility_button")
                        ) {
                            Icon(
                                imageVector = if (isOverlayVisibleOnCurrentPage) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isOverlayVisibleOnCurrentPage) {
                                    stringResource(R.string.reader_translate_show_original_button)
                                } else {
                                    stringResource(R.string.reader_translate_show_translated_button)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showIdiomDialog) {
        UserIdiomGlossaryDialog(
            sourceLanguage = translationState.effectiveSourceLanguage,
            targetLanguage = translationState.targetLanguage,
            userIdioms = userIdioms,
            onDismiss = { showIdiomDialog = false },
            onSaveNew = onAddUserIdiom,
            onUpdateExisting = onUpdateUserIdiom,
            onDelete = onDeleteUserIdiom
        )
    }
}

@Composable
private fun UserIdiomGlossaryDialog(
    sourceLanguage: TranslationLanguage,
    targetLanguage: TranslationLanguage,
    userIdioms: List<UserIdiomEntity>,
    onDismiss: () -> Unit,
    onSaveNew: (String, String) -> Unit,
    onUpdateExisting: (Long, String, String) -> Unit,
    onDelete: (Long) -> Unit
) {
    var sourceInput by remember { mutableStateOf("") }
    var targetInput by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            ProvideAppLocale {
                Text(
                    text = if (editingId == null) {
                        stringResource(R.string.reader_translate_idiom_dialog_title)
                    } else {
                        stringResource(R.string.reader_translate_idiom_dialog_edit_title)
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            ProvideAppLocale {
                val colorScheme = MaterialTheme.colorScheme
                val pairDisplay = "${stringResource(sourceLanguage.labelRes)} → ${stringResource(targetLanguage.labelRes)}"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("idiom_glossary_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Active language pair (pre-selected)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("idiom_language_pair_display")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.reader_translate_idiom_pair_label),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = pairDisplay,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    OutlinedTextField(
                        value = sourceInput,
                        onValueChange = { sourceInput = it },
                        label = { Text(stringResource(R.string.reader_translate_idiom_source_label)) },
                        placeholder = { Text(stringResource(R.string.reader_translate_idiom_source_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("idiom_source_input")
                    )

                    OutlinedTextField(
                        value = targetInput,
                        onValueChange = { targetInput = it },
                        label = { Text(stringResource(R.string.reader_translate_idiom_target_label)) },
                        placeholder = { Text(stringResource(R.string.reader_translate_idiom_target_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("idiom_target_input")
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    Text(
                        text = stringResource(R.string.reader_translate_idiom_user_list_title, userIdioms.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (userIdioms.isEmpty()) {
                        Text(
                            text = stringResource(R.string.reader_translate_idiom_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            userIdioms.forEach { idiom ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("user_idiom_row_${idiom.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = idiom.source,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "→ ${idiom.target}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingId = idiom.id
                                                sourceInput = idiom.source
                                                targetInput = idiom.target
                                            },
                                            modifier = Modifier.testTag("idiom_edit_${idiom.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = stringResource(R.string.cd_edit_idiom),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (editingId == idiom.id) {
                                                    editingId = null
                                                    sourceInput = ""
                                                    targetInput = ""
                                                }
                                                onDelete(idiom.id)
                                            },
                                            modifier = Modifier.testTag("idiom_delete_${idiom.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete_idiom),
                                                tint = colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                val canSave = sourceInput.trim().isNotEmpty() && targetInput.trim().isNotEmpty()
                Button(
                    onClick = {
                        val currentEditId = editingId
                        if (currentEditId == null) {
                            onSaveNew(sourceInput, targetInput)
                        } else {
                            onUpdateExisting(currentEditId, sourceInput, targetInput)
                        }
                        editingId = null
                        sourceInput = ""
                        targetInput = ""
                    },
                    enabled = canSave,
                    modifier = Modifier.testTag("idiom_save_button")
                ) {
                    Text(
                        text = if (editingId == null) {
                            stringResource(R.string.reader_translate_idiom_save)
                        } else {
                            stringResource(R.string.reader_translate_idiom_update)
                        }
                    )
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("idiom_cancel_button")
                ) {
                    Text(stringResource(R.string.reader_translate_idiom_cancel))
                }
            }
        }
    )
}
