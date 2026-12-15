package com.example.ui.telegram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Refresh
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.telegram.TelegramAuthState
import com.example.data.telegram.TelegramComicFile
import com.example.data.telegram.TelegramGroupInfo
import com.example.data.telegram.TelegramSeriesGroup
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramFilesScreen(
    state: TelegramUiState,
    eInkMode: Boolean,
    onBack: (() -> Unit)? = null,
    bottomContentPadding: Dp = 14.dp,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectGroup: (TelegramGroupInfo) -> Unit,
    onRefreshGroups: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showGroupPicker by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val currentLocale = remember(configuration) {
        configuration.locales.get(0) ?: Locale.getDefault()
    }

    val isConnected = state.authState is TelegramAuthState.Connected

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("telegram_files_screen"),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.telegram_screen_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = state.selectedChatTitle
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("telegram_selected_group_subtitle")
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("telegram_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = stringResource(R.string.telegram_screen_back)
                                )
                            }
                        }
                    },
                    actions = {
                        if (isConnected) {
                            IconButton(
                                onClick = {
                                    if (state.groups.isEmpty()) {
                                        onRefreshGroups()
                                    }
                                    showGroupPicker = true
                                },
                                modifier = Modifier.testTag("telegram_switch_group_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Group,
                                    contentDescription = stringResource(R.string.telegram_screen_switch_group)
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                enabled = !state.isRefreshingHistory && !state.isInitialBlockingLoad,
                                modifier = Modifier.testTag("telegram_refresh_files_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.telegram_screen_refresh)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                if (!isConnected) {
                    TelegramCenteredStatus(
                        title = stringResource(R.string.telegram_files_not_connected_title),
                        body = stringResource(R.string.telegram_files_not_connected_body),
                        actionLabel = stringResource(R.string.telegram_screen_back),
                        onAction = { onBack?.invoke() },
                        modifier = Modifier.testTag("telegram_not_connected_state")
                    )
                } else if (state.selectedChatId == null) {
                    TelegramCenteredStatus(
                        title = stringResource(R.string.telegram_screen_title),
                        body = stringResource(R.string.telegram_files_no_group_selected),
                        actionLabel = stringResource(R.string.telegram_groups_refresh),
                        onAction = {
                            onRefreshGroups()
                            showGroupPicker = true
                        },
                        modifier = Modifier.testTag("telegram_no_group_state")
                    )
                } else {
                    val content: @Composable () -> Unit = {
                        TelegramSeriesListContent(
                            state = state,
                            eInkMode = eInkMode,
                            locale = currentLocale,
                            bottomContentPadding = bottomContentPadding,
                            onRefresh = onRefresh,
                            onLoadMore = onLoadMore
                        )
                    }

                    if (eInkMode) {
                        // In E-Ink mode, skip PullToRefresh animations for zero-flicker static rendering
                        Box(modifier = Modifier.fillMaxSize()) {
                            content()
                        }
                    } else {
                        PullToRefreshBox(
                            isRefreshing = state.isRefreshingHistory,
                            onRefresh = onRefresh,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("telegram_pull_to_refresh")
                        ) {
                            content()
                        }
                    }
                }
            }
        }

        // Full-screen dark blocking loading overlay shown on first load when no cached list exists
        if (state.isInitialBlockingLoad) {
            val blockerInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (eInkMode) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        } else {
                            Color.Black.copy(alpha = 0.62f)
                        }
                    )
                    .clickable(
                        interactionSource = blockerInteraction,
                        indication = null,
                        onClick = {}
                    )
                    .testTag("telegram_loading_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = if (eInkMode) 0.dp else 6.dp,
                    shadowElevation = if (eInkMode) 0.dp else 8.dp,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (eInkMode) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 220.dp, max = 300.dp)
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (!eInkMode) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(34.dp),
                                strokeWidth = 3.dp
                            )
                        }
                        Text(
                            text = stringResource(R.string.telegram_files_loading_overlay),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    if (showGroupPicker) {
        TelegramGroupPickerDialog(
            groups = state.groups,
            selectedChatId = state.selectedChatId,
            isLoading = state.isLoadingGroups,
            eInkMode = eInkMode,
            onSelectGroup = { group ->
                onSelectGroup(group)
                showGroupPicker = false
            },
            onRefreshGroups = onRefreshGroups,
            onDismiss = { showGroupPicker = false }
        )
    }
}

@Composable
private fun TelegramSeriesListContent(
    state: TelegramUiState,
    eInkMode: Boolean,
    locale: Locale,
    bottomContentPadding: Dp,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit
) {
    val listState = rememberLazyListState()
    val errorMessage = resolveTelegramErrorMessage(state.errorKind, state.errorDetail)

    // Infinite scroll trigger when approaching the bottom of the loaded history
    LaunchedEffect(
        listState,
        state.hasMoreHistory,
        state.isLoadingHistory,
        state.isRefreshingHistory,
        state.seriesGroups.size
    ) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 3
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && state.hasMoreHistory && !state.isLoadingHistory && !state.isRefreshingHistory) {
                    onLoadMore()
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .testTag("telegram_series_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isShowingOfflineCache && state.seriesGroups.isNotEmpty()) {
            item(key = "telegram_offline_cache_row") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_offline_cache_banner"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = if (eInkMode) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    } else {
                        null
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.telegram_files_offline_showing_cache),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("telegram_offline_retry_button")
                        ) {
                            Text(stringResource(R.string.telegram_files_retry))
                        }
                    }
                }
            }
        }

        if (errorMessage != null) {
            item(key = "telegram_error_row") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_files_error_banner"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = if (eInkMode) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    } else {
                        null
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("telegram_files_retry_button")
                        ) {
                            Text(stringResource(R.string.telegram_files_retry))
                        }
                    }
                }
            }
        }

        if (
            state.seriesGroups.isEmpty() &&
            !state.isLoadingHistory &&
            !state.isInitialBlockingLoad &&
            !state.isRefreshingHistory
        ) {
            item(key = "telegram_empty_row") {
                TelegramCenteredStatus(
                    title = stringResource(R.string.telegram_files_empty_title),
                    body = stringResource(R.string.telegram_files_empty_body),
                    actionLabel = if (state.hasMoreHistory) {
                        stringResource(R.string.telegram_files_load_more_button)
                    } else {
                        stringResource(R.string.telegram_screen_refresh)
                    },
                    onAction = if (state.hasMoreHistory) onLoadMore else onRefresh,
                    modifier = Modifier.testTag("telegram_files_empty_state")
                )
            }
        }

        items(
            items = state.seriesGroups,
            key = { series ->
                if (series.isUnassigned) "unassigned_series" else "series_${series.normalizedTag}"
            }
        ) { series ->
            TelegramSeriesCard(
                series = series,
                eInkMode = eInkMode,
                locale = locale
            )
        }

        if ((state.isLoadingHistory || state.isRefreshingHistory) && !state.isInitialBlockingLoad) {
            item(key = "telegram_loading_footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                        .testTag("telegram_loading_footer"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!eInkMode) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = stringResource(R.string.telegram_files_loading_more),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (state.hasMoreHistory && state.seriesGroups.isNotEmpty()) {
            item(key = "telegram_load_more_footer") {
                OutlinedButton(
                    onClick = onLoadMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("telegram_load_more_button")
                ) {
                    Text(stringResource(R.string.telegram_files_load_more_button))
                }
            }
        }
    }
}

@Composable
private fun TelegramSeriesCard(
    series: TelegramSeriesGroup,
    eInkMode: Boolean,
    locale: Locale
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(
                if (series.isUnassigned) {
                    "telegram_series_unassigned"
                } else {
                    "telegram_series_${series.normalizedTag}"
                }
            ),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = if (eInkMode) 0.dp else 1.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (eInkMode) {
                MaterialTheme.colorScheme.outline
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (series.isUnassigned) {
                        stringResource(R.string.telegram_files_no_series)
                    } else {
                        series.displayHashtag
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (series.isUnassigned) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = if (eInkMode) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    } else {
                        null
                    }
                ) {
                    val countText = if (series.files.size == 1) {
                        stringResource(R.string.telegram_files_count_single)
                    } else {
                        stringResource(R.string.telegram_files_count, series.files.size)
                    }
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (!series.isUnassigned && series.title.isNotBlank()) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!series.isUnassigned && series.authors.isNotBlank()) {
                Text(
                    text = series.authors,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!series.isUnassigned && series.synopsis.isNotBlank()) {
                Text(
                    text = series.synopsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(
                color = if (eInkMode) {
                    MaterialTheme.colorScheme.outline
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                series.files.forEachIndexed { index, file ->
                    TelegramComicFileRow(
                        file = file,
                        eInkMode = eInkMode,
                        locale = locale
                    )
                    if (index < series.files.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(
                                alpha = if (eInkMode) 1f else 0.5f
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramComicFileRow(
    file: TelegramComicFile,
    eInkMode: Boolean,
    locale: Locale
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("telegram_file_row_${file.messageId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = file.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = file.formattedSizeMiB(locale),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = if (eInkMode) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    } else {
                        null
                    }
                ) {
                    Text(
                        text = file.format.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            OutlinedButton(
                onClick = {},
                enabled = false,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("telegram_download_disabled_${file.messageId}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.telegram_files_download_button),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Text(
                text = stringResource(R.string.telegram_files_phase2_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TelegramCenteredStatus(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = onAction,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("telegram_status_action_button")
        ) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun TelegramGroupPickerDialog(
    groups: List<TelegramGroupInfo>,
    selectedChatId: Long?,
    isLoading: Boolean,
    eInkMode: Boolean,
    onSelectGroup: (TelegramGroupInfo) -> Unit,
    onRefreshGroups: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.telegram_group_picker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!eInkMode) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        Text(stringResource(R.string.telegram_groups_loading))
                    }
                } else if (groups.isEmpty()) {
                    Text(stringResource(R.string.telegram_groups_empty))
                } else {
                    groups.forEach { group ->
                        val selected = group.chatId == selectedChatId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectGroup(group) }
                                .padding(vertical = 4.dp)
                                .testTag("telegram_dialog_group_${group.chatId}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectGroup(group) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.telegram_group_members, group.memberCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.telegram_group_picker_close))
            }
        },
        dismissButton = {
            TextButton(onClick = onRefreshGroups) {
                Text(stringResource(R.string.telegram_screen_refresh))
            }
        }
    )
}
