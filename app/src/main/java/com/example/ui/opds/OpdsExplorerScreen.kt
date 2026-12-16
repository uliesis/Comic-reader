package com.example.ui.opds

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.archive.AppCacheManager
import com.example.data.opds.OpdsClient
import com.example.data.opds.OpdsEntry
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpdsExplorerScreen(
    state: OpdsBrowserUiState,
    onBackToLibrary: () -> Unit,
    onNavigateUpInCatalog: () -> Boolean,
    onRetry: () -> Unit,
    onEntryClick: (OpdsEntry) -> Unit,
    onLoadNextPage: () -> Unit,
    onDownloadFolderSelected: (Uri?) -> Unit,
    onDismissFolderPickerPrompt: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismissDownloadError: () -> Unit,
    onOpenDownloadedComic: (String) -> Unit,
    onConsumeReadyToOpenUri: () -> Unit,
    resolveAuthHeaderForThumbnail: (String?) -> String? = { null }
) {
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        onDownloadFolderSelected(uri)
    }

    LaunchedEffect(state.readyToOpenDocumentUri) {
        val docUri = state.readyToOpenDocumentUri
        if (!docUri.isNullOrBlank()) {
            onConsumeReadyToOpenUri()
            onOpenDownloadedComic(docUri)
        }
    }

    val handleBack = {
        if (!onNavigateUpInCatalog()) {
            onBackToLibrary()
        }
    }

    BackHandler(onBack = handleBack)

    ProvideAppLocale {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = state.currentTitle.ifBlank { stringResource(R.string.opds_section_title) },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("opds_explorer_title")
                            )
                            val serverName = state.server?.name.orEmpty()
                            if (!state.isAtRoot && serverName.isNotBlank()) {
                                Text(
                                    text = serverName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = handleBack,
                            modifier = Modifier.testTag("opds_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.opds_back_cd)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onRetry,
                            enabled = !state.isLoading,
                            modifier = Modifier.testTag("opds_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.opds_retry_button)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.testTag("opds_loading_indicator")
                            )
                        }
                    }

                    state.hasConnectionError -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp)
                                .testTag("opds_offline_state"),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(52.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.opds_offline_message),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            state.connectionErrorMessage?.takeIf { it.isNotBlank() }?.let { detail ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("opds_error_detail_text")
                                )
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = onRetry,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("opds_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.opds_retry_button))
                            }
                        }
                    }

                    state.entries.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.opds_empty_catalog),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        val currentFeedKey = state.breadcrumbs.lastOrNull()?.url ?: state.server?.id.orEmpty()
                        val listState = remember(currentFeedKey) { LazyListState() }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("opds_entries_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(
                                items = state.entries,
                                key = { index, entry ->
                                    "${index}|${entry.id}|${entry.isSectionHeader}|${entry.acquisitionUrl ?: entry.subsectionUrl.orEmpty()}"
                                }
                            ) { _, entry ->
                                if (entry.isSectionHeader) {
                                    OpdsSectionHeaderRow(
                                        entry = entry,
                                        onClick = { onEntryClick(entry) }
                                    )
                                } else {
                                    OpdsCatalogEntryCard(
                                        entry = entry,
                                        authHeader = runCatching { resolveAuthHeaderForThumbnail(entry.thumbnailUrl) }.getOrNull(),
                                        onClick = { onEntryClick(entry) }
                                    )
                                }
                            }

                            if (!state.nextPageUrl.isNullOrBlank()) {
                                item(key = "opds_next_page_footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        OutlinedButton(
                                            onClick = onLoadNextPage,
                                            enabled = !state.isLoadingMore,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag(
                                                    if (state.loadMoreError) {
                                                        "opds_load_more_retry_button"
                                                    } else {
                                                        "opds_load_more_button"
                                                    }
                                                )
                                        ) {
                                            if (state.isLoadingMore) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text(
                                                text = if (state.loadMoreError) {
                                                    stringResource(R.string.opds_retry_button)
                                                } else {
                                                    stringResource(R.string.opds_load_more)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // First-time local folder picker explanation dialog before launching SAF tree picker
        if (state.pendingFolderPickerEntry != null) {
            AlertDialog(
                onDismissRequest = onDismissFolderPickerPrompt,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { ProvideAppLocale { Text(stringResource(R.string.opds_choose_folder_title)) } },
                text = {
                    ProvideAppLocale {
                        Text(
                            text = stringResource(R.string.opds_choose_folder_body),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {
                    ProvideAppLocale {
                        Button(
                            onClick = { folderPickerLauncher.launch(null) },
                            modifier = Modifier.testTag("opds_choose_folder_confirm_button")
                        ) {
                            Text(stringResource(R.string.opds_choose_folder_confirm))
                        }
                    }
                },
                dismissButton = {
                    ProvideAppLocale {
                        TextButton(onClick = onDismissFolderPickerPrompt) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            )
        }

        // Download progress dialog with cancellation
        state.downloadProgress?.let { dl ->
            AlertDialog(
                onDismissRequest = { /* Keep modal while downloading; cancel via button */ },
                title = { ProvideAppLocale { Text(stringResource(R.string.opds_downloading_title)) } },
                text = {
                    ProvideAppLocale {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = dl.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val frac = dl.fraction
                            if (frac != null) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = stringResource(
                                        R.string.opds_downloading_progress,
                                        AppCacheManager.formatCacheSize(dl.downloadedBytes),
                                        AppCacheManager.formatCacheSize(dl.totalBytes)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = stringResource(
                                        R.string.opds_downloading_indeterminate,
                                        AppCacheManager.formatCacheSize(dl.downloadedBytes)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    ProvideAppLocale {
                        TextButton(
                            onClick = onCancelDownload,
                            modifier = Modifier.testTag("opds_cancel_download_button")
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            )
        }

        // Download error dialog
        state.downloadError?.let { errDetail ->
            AlertDialog(
                onDismissRequest = onDismissDownloadError,
                title = { ProvideAppLocale { Text(stringResource(R.string.opds_download_failed_title)) } },
                text = {
                    ProvideAppLocale {
                        Text(
                            text = errDetail.ifBlank { stringResource(R.string.opds_download_failed_body) },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {
                    ProvideAppLocale {
                        Button(onClick = onDismissDownloadError) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun OpdsSectionHeaderRow(
    entry: OpdsEntry,
    onClick: () -> Unit
) {
    val untitledFallback = stringResource(R.string.opds_untitled_item)
    val prepared = remember(entry, untitledFallback) {
        runCatching {
            val safeTitle = entry.title.trim()
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: untitledFallback
            val hasAction = !entry.subsectionUrl.isNullOrBlank() &&
                OpdsClient.isValidHttpUrl(entry.subsectionUrl)
            safeTitle to hasAction
        }.getOrNull()
    } ?: return

    val (safeTitle, hasAction) = prepared
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasAction) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("opds_section_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = safeTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (hasAction) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private data class PreparedOpdsCardData(
    val title: String,
    val subtitle: String?,
    val isAcquisition: Boolean,
    val hasValidHref: Boolean,
    val issueNumber: String?,
    val fileSizeText: String?,
    val itemCount: Int?,
    val imageRequest: ImageRequest?
)

@Composable
private fun OpdsCatalogEntryCard(
    entry: OpdsEntry,
    authHeader: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val untitledFallback = stringResource(R.string.opds_untitled_item)

    val prepared = remember(entry, authHeader, context, untitledFallback) {
        runCatching {
            val safeTitle = entry.title.trim()
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: untitledFallback
            val safeSubtitle = entry.subtitle?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            val safeAcqUrl = entry.acquisitionUrl?.trim()
                ?.takeIf { OpdsClient.isValidHttpUrl(it) }
            val safeSubUrl = entry.subsectionUrl?.trim()
                ?.takeIf { OpdsClient.isValidHttpUrl(it) }
            val isAcquisition = safeAcqUrl != null
            val hasValidHref = safeAcqUrl != null || safeSubUrl != null

            val cleanThumbUrl = entry.thumbnailUrl?.trim()
                ?.takeIf { OpdsClient.isValidHttpUrl(it) }
            val imageRequest = cleanThumbUrl?.let { url ->
                runCatching {
                    ImageRequest.Builder(context)
                        .data(url)
                        .apply {
                            if (!authHeader.isNullOrBlank()) {
                                addHeader("Authorization", authHeader)
                            }
                        }
                        .crossfade(true)
                        .build()
                }.getOrNull()
            }

            val sizeText = entry.fileSizeBytes
                ?.takeIf { it > 0L }
                ?.let { bytes -> runCatching { AppCacheManager.formatCacheSize(bytes) }.getOrNull() }
            val safeIssueNum = entry.issueNumber?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            val safeItemCount = entry.itemCount?.takeIf { it >= 0 }

            PreparedOpdsCardData(
                title = safeTitle,
                subtitle = safeSubtitle,
                isAcquisition = isAcquisition,
                hasValidHref = hasValidHref,
                issueNumber = safeIssueNum,
                fileSizeText = sizeText,
                itemCount = safeItemCount,
                imageRequest = imageRequest
            )
        }.getOrNull()
    } ?: return

    var imageFailed by remember(prepared.imageRequest) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (prepared.hasValidHref) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .testTag("opds_entry_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 74.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (prepared.isAcquisition) {
                        Icons.AutoMirrored.Outlined.MenuBook
                    } else {
                        Icons.Outlined.Folder
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                val req = prepared.imageRequest
                if (req != null && !imageFailed) {
                    AsyncImage(
                        model = req,
                        contentDescription = prepared.title,
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = prepared.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaParts = buildList {
                    if (prepared.isAcquisition) {
                        prepared.issueNumber?.let { num ->
                            add(stringResource(R.string.opds_issue_number_label, num))
                        }
                        prepared.fileSizeText?.let { size ->
                            add(size)
                        }
                    } else {
                        prepared.itemCount?.let { count ->
                            add(
                                if (count == 1) {
                                    stringResource(R.string.opds_items_count_single)
                                } else {
                                    stringResource(R.string.opds_items_count, count)
                                }
                            )
                        }
                    }
                }

                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!prepared.subtitle.isNullOrBlank()) {
                    Text(
                        text = prepared.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (prepared.hasValidHref) {
                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (prepared.isAcquisition) {
                                Icons.Outlined.Download
                            } else {
                                Icons.AutoMirrored.Outlined.KeyboardArrowRight
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
