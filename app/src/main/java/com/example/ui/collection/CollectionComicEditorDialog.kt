package com.example.ui.collection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.CollectionComicEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.ui.i18n.ProvideAppLocale

@Composable
fun CollectionCoverThumbnail(
    coverUrl: String?,
    title: String,
    modifier: Modifier = Modifier
) {
    val cleanUrl = coverUrl?.trim()?.takeIf { it.isNotEmpty() }
    var loadFailed by remember(cleanUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .clip(shape)
            .background(colorScheme.surfaceVariant)
            .border(1.dp, colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center
    ) {
        if (cleanUrl != null && !loadFailed) {
            val context = LocalContext.current
            val request = remember(context, cleanUrl) {
                ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = stringResource(R.string.cd_cover_of, title),
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Never invent/generate a fake cover when none exists
            Text(
                text = stringResource(R.string.collection_no_cover_multiline),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}

@Composable
fun CollectionStatusBadge(
    status: CollectionStatus,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val (bg, fg) = when (status) {
        CollectionStatus.LO_QUIERO -> colorScheme.surfaceVariant to colorScheme.onSurfaceVariant
        CollectionStatus.LEYENDO -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        CollectionStatus.LEIDO -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Text(
            text = stringResource(status.labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CollectionComicEditorSheet(
    existingComic: CollectionComicEntity?,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        customCoverUrl: String?
    ) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    val isNew = existingComic == null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(existingComic?.id) { mutableStateOf(existingComic?.title.orEmpty()) }
    var issueNumber by remember(existingComic?.id) { mutableStateOf(existingComic?.issueNumber.orEmpty()) }
    var seriesName by remember(existingComic?.id) { mutableStateOf(existingComic?.seriesName.orEmpty()) }
    var publisher by remember(existingComic?.id) { mutableStateOf(existingComic?.publisher.orEmpty()) }
    var customCoverUrl by remember(existingComic?.id) { mutableStateOf(existingComic?.customCoverUrl.orEmpty()) }
    var format by remember(existingComic?.id) {
        mutableStateOf(existingComic?.formatEnum() ?: CollectionFormat.DIGITAL)
    }
    var status by remember(existingComic?.id) {
        mutableStateOf(existingComic?.statusEnum() ?: CollectionStatus.LO_QUIERO)
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val previewUrl = customCoverUrl.trim().takeIf { it.isNotEmpty() } ?: existingComic?.coverUrl

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        ProvideAppLocale {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(if (isNew) R.string.collection_editor_add_header else R.string.collection_editor_edit_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (existingComic != null && onDelete != null) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("collection_editor_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_from_collection),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_editor)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CollectionCoverThumbnail(
                    coverUrl = previewUrl,
                    title = title.ifBlank { stringResource(R.string.collection_comic_fallback) },
                    modifier = Modifier.size(width = 64.dp, height = 92.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.detail_label_title)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collection_editor_title_input")
                    )
                    OutlinedTextField(
                        value = issueNumber,
                        onValueChange = { issueNumber = it },
                        label = { Text(stringResource(R.string.collection_editor_issue_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collection_editor_issue_input")
                    )
                }
            }

            OutlinedTextField(
                value = seriesName,
                onValueChange = { seriesName = it },
                label = { Text(stringResource(R.string.collection_editor_series_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collection_editor_series_input")
            )

            OutlinedTextField(
                value = publisher,
                onValueChange = { publisher = it },
                label = { Text(stringResource(R.string.collection_editor_publisher_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collection_editor_publisher_input")
            )

            OutlinedTextField(
                value = customCoverUrl,
                onValueChange = { customCoverUrl = it },
                label = { Text(stringResource(R.string.collection_editor_cover_label)) },
                placeholder = { Text("https://...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collection_editor_cover_input")
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = stringResource(R.string.collection_editor_status_label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CollectionStatus.entries.forEach { st ->
                    FilterChip(
                        selected = status == st,
                        onClick = { status = st },
                        label = { Text(stringResource(st.labelRes)) },
                        modifier = Modifier.testTag("collection_editor_status_${st.name.lowercase()}")
                    )
                }
            }

            Text(
                text = stringResource(R.string.collection_editor_format_label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CollectionFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = format == fmt,
                        onClick = { format = fmt },
                        label = { Text(stringResource(fmt.labelRes)) },
                        modifier = Modifier.testTag("collection_editor_format_${fmt.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onSave(
                            title.trim(),
                            issueNumber.trim(),
                            publisher.trim(),
                            seriesName.trim(),
                            format,
                            status,
                            customCoverUrl.trim().takeIf { it.isNotEmpty() }
                        )
                    },
                    enabled = title.trim().isNotEmpty() || seriesName.trim().isNotEmpty(),
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("collection_editor_save_button")
                ) {
                    Text(stringResource(if (isNew) R.string.action_add else R.string.action_save))
                }
            }
        }
        }
    }

    if (showDeleteConfirm && existingComic != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.collection_editor_delete_title_plain)) },
            text = {
                Text(
                    text = stringResource(R.string.collection_editor_delete_body_full, existingComic.title),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existingComic.id)
                    },
                    modifier = Modifier.testTag("confirm_delete_collection_comic_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
