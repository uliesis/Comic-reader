package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SendToMobile
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.library.SeriesNameParser
import com.example.data.local.ComicBookEntity
import com.example.data.local.DOUBLE_TAP_ZOOM_OPTIONS
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.sanitizeDoubleTapZoomScale
import com.example.data.update.GitHubReleaseInfo
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSetupBottomSheet(
    book: ComicBookEntity,
    currentSeriesName: String? = null,
    canRemoveFromSeries: Boolean = false,
    onDismiss: () -> Unit,
    onSaveOnly: (ReadingMode, ComicType, ScanPreset, Float) -> Unit,
    onSaveAndRead: (ReadingMode, ComicType, ScanPreset, Float) -> Unit,
    onRequestMoveToSeries: () -> Unit = {},
    onRemoveFromSeries: () -> Unit = {},
    onRequestLinkToGuide: () -> Unit = {},
    onSendToOtherDevice: () -> Unit = {},
    onRequestDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedMode by remember(book.documentUri) { mutableStateOf(book.readingModeEnum()) }
    var selectedType by remember(book.documentUri) { mutableStateOf(book.comicTypeEnum()) }
    var selectedScanPreset by remember(book.documentUri) { mutableStateOf(book.scanPresetEnum()) }
    var selectedScanContrast by remember(book.documentUri) { mutableFloatStateOf(book.scanContrast) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.format} • ${book.pageCount} pages",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier.testTag("sheet_delete_book_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete ${book.title}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            ReadingModeSelectorBlock(
                selectedMode = selectedMode,
                onSelectMode = { selectedMode = it }
            )

            ComicTypeSelectorBlock(
                selectedType = selectedType,
                onSelectType = { selectedType = it }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ScanEnhancementSelectorBlock(
                selectedPreset = selectedScanPreset,
                contrast = selectedScanContrast,
                onSelectPreset = { selectedScanPreset = it },
                onContrastChange = { selectedScanContrast = it }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Series Grouping",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        book.seriesExcluded -> "Standalone volume (excluded from series)"
                        !currentSeriesName.isNullOrBlank() -> "Series: $currentSeriesName"
                        else -> "Standalone volume"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestMoveToSeries,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("move_to_series_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Move to Series",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (canRemoveFromSeries) {
                        OutlinedButton(
                            onClick = onRemoveFromSeries,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("remove_from_series_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Remove",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onRequestLinkToGuide,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("sheet_link_book_to_guide_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Link,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Linkear a guía de lectura")
                }
                OutlinedButton(
                    onClick = onSendToOtherDevice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("sheet_send_comic_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SendToMobile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Enviar a otro dispositivo")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveOnly(selectedMode, selectedType, selectedScanPreset, selectedScanContrast) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_book_settings_button")
                ) {
                    Text("Save")
                }
                Button(
                    onClick = { onSaveAndRead(selectedMode, selectedType, selectedScanPreset, selectedScanContrast) },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("read_book_button")
                ) {
                    Text("Start Reading")
                }
            }
        }
    }
}

@Composable
fun ScanEnhancementSelectorBlock(
    selectedPreset: ScanPreset,
    contrast: Float,
    onSelectPreset: (ScanPreset) -> Unit,
    onContrastChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Mejora de escaneo",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ScanPreset.entries.forEach { preset ->
                val selected = selectedPreset == preset
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelectPreset(preset) }
                        .testTag("scan_preset_${preset.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Contraste: ${String.format(Locale.US, "%.2f", contrast)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "(0.80 - 1.40)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
        Slider(
            value = contrast.coerceIn(ScanEnhancementUtils.MIN_CONTRAST, ScanEnhancementUtils.MAX_CONTRAST),
            onValueChange = { onContrastChange(ScanEnhancementUtils.sanitizeContrast(it)) },
            valueRange = ScanEnhancementUtils.MIN_CONTRAST..ScanEnhancementUtils.MAX_CONTRAST,
            steps = 11,
            modifier = Modifier.testTag("scan_contrast_slider")
        )
    }
}

@Composable
fun ReadingModeSelectorBlock(
    selectedMode: ReadingMode,
    onSelectMode: (ReadingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Reading Mode",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedMode == ReadingMode.FULL_PAGE,
                title = "Full Page",
                subtitle = "Page + zoom",
                icon = Icons.Outlined.FitScreen,
                onClick = { onSelectMode(ReadingMode.FULL_PAGE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("mode_full_page_option")
            )
            CompactSegmentedChoice(
                selected = selectedMode == ReadingMode.PANEL_BY_PANEL,
                title = "Panel by Panel",
                subtitle = "Guided View",
                icon = Icons.Outlined.ViewCarousel,
                onClick = { onSelectMode(ReadingMode.PANEL_BY_PANEL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("mode_panel_by_panel_option")
            )
        }
    }
}

@Composable
fun ComicTypeSelectorBlock(
    selectedType: ComicType,
    onSelectType: (ComicType) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Book Type & Panel Order",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedType == ComicType.COMIC,
                title = "Comic",
                subtitle = "Left → Right",
                icon = Icons.Outlined.MenuBook,
                onClick = { onSelectType(ComicType.COMIC) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("type_comic_option")
            )
            CompactSegmentedChoice(
                selected = selectedType == ComicType.MANGA,
                title = "Manga",
                subtitle = "Right → Left",
                icon = Icons.Outlined.AutoStories,
                onClick = { onSelectType(ComicType.MANGA) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("type_manga_option")
            )
        }
    }
}

@Composable
private fun CompactSegmentedChoice(
    selected: Boolean,
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column(
                horizontalAlignment = if (icon != null) Alignment.Start else Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            contentColor.copy(alpha = 0.82f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PreferenceSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 4.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersManagerBottomSheet(
    folders: List<LinkedFolderEntity>,
    isScanning: Boolean,
    onDismiss: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenSingleFile: () -> Unit,
    onRescanAll: () -> Unit,
    onUnlinkFolder: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Linked Folders",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "CBZ, CBR & PDF files are discovered automatically",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRescanAll,
                    enabled = !isScanning && folders.isNotEmpty(),
                    modifier = Modifier.testTag("sheet_rescan_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Rescan folders"
                    )
                }
            }

            if (folders.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No folders linked yet. Link a device folder containing your CBZ, CBR or PDF files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(folders, key = { it.treeUri }) { folder ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.fileCount} ${if (folder.fileCount == 1) "archive" else "archives"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onUnlinkFolder(folder.treeUri) },
                                    modifier = Modifier.testTag("unlink_folder_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Unlink ${folder.displayName}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddFolder,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("sheet_link_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Link Folder")
                }
                OutlinedButton(
                    onClick = onOpenSingleFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_open_file_button")
                ) {
                    Text("Open File")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesBottomSheet(
    preferences: ReaderPreferences,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onDismiss: () -> Unit,
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onShowGuidesChange: (Boolean) -> Unit,
    onDimOutsideChange: (Boolean) -> Unit,
    onAutoRotateWidePanelsChange: (Boolean) -> Unit,
    onPanelSwipeActionChange: (PanelSwipeAction) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onDoubleTapZoomChange: (Float) -> Unit,
    onPageTurnAnimationChange: (PageTurnAnimation) -> Unit,
    onPanelTransitionAnimatedChange: (Boolean) -> Unit,
    onEInkModeChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onAutoUpdateEnabledChange: (Boolean) -> Unit = {},
    onAutoUpdateWifiOnlyChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
    onResetSeriesGrouping: () -> Unit = {},
    hasComicVineApiKey: Boolean = false,
    maskedComicVineApiKeyHint: String? = null,
    onSaveComicVineApiKey: (String) -> Unit = {},
    onClearComicVineApiKey: () -> Unit = {},
    onSendBackupToOtherDevice: () -> Unit = {},
    onReceiveBackupFromOtherDevice: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showResetSeriesConfirm by remember { mutableStateOf(false) }
    var comicVineKeyInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Preferencias",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            // Section 1: Lectura
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PreferenceSectionHeader("Lectura")

                ReadingModeSelectorBlock(
                    selectedMode = preferences.defaultReadingMode,
                    onSelectMode = onDefaultModeChange
                )

                ComicTypeSelectorBlock(
                    selectedType = preferences.defaultComicType,
                    onSelectType = onDefaultTypeChange
                )

                DoubleTapZoomSelectorBlock(
                    selectedZoom = preferences.doubleTapZoomScale,
                    onSelectZoom = onDoubleTapZoomChange
                )

                PageTurnAnimationSelectorBlock(
                    selectedAnimation = preferences.pageTurnAnimation,
                    onSelectAnimation = onPageTurnAnimationChange
                )

                PanelTransitionSelectorBlock(
                    animated = preferences.panelTransitionAnimated,
                    onSelectAnimated = onPanelTransitionAnimatedChange
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 2: Apariencia y pantalla
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PreferenceSectionHeader("Apariencia y visor")

                ThemeModeSelectorBlock(
                    selectedTheme = preferences.themeMode,
                    onSelectTheme = onThemeModeChange
                )

                PreferenceSwitchRow(
                    title = "Show Panel Numbers",
                    subtitle = "Overlay detected panel boxes and R→L / L→R sequence numbers",
                    checked = preferences.showPanelGuides,
                    onCheckedChange = onShowGuidesChange
                )

                PreferenceSwitchRow(
                    title = "Theater Scrim Outside Focus",
                    subtitle = "Dim surrounding panels during Guided View",
                    checked = preferences.dimOutsidePanel,
                    onCheckedChange = onDimOutsideChange
                )

                PreferenceSwitchRow(
                    title = "Auto-Rotate Wide Panels",
                    subtitle = "Automatically turn horizontal panels 90° to fill the screen length",
                    checked = preferences.autoRotateWidePanels,
                    onCheckedChange = onAutoRotateWidePanelsChange
                )

                PreferenceSwitchRow(
                    title = "E-Ink Mode",
                    subtitle = "High-contrast monochrome interface, instant transitions, and anti-ghosting refresh flash",
                    checked = preferences.eInkMode,
                    onCheckedChange = onEInkModeChange
                )

                PreferenceSwitchRow(
                    title = "Keep Screen On While Reading",
                    subtitle = "Keeps the screen awake during reading sessions (enabled by default)",
                    checked = preferences.keepScreenOn,
                    onCheckedChange = onKeepScreenOnChange
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 3: Swipe Gesture in Panel Mode
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader("Gestos en modo panel")
                PanelSwipeActionDropdownBlock(
                    selectedAction = preferences.panelSwipeAction,
                    onSelectAction = onPanelSwipeActionChange
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 4: Library & Series
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader("Library & Series")
                Text(
                    text = "Clear manual series assignments, renames, and exclusions to return to automatic detection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { showResetSeriesConfirm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("reset_series_grouping_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset Series Grouping")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 5: Respaldo
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_backup_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader("Respaldo")
                Text(
                    text = "Sincroniza progreso, ajustes, paneles editados, guías y estadísticas con otro dispositivo cercano sin cuenta de Google ni internet. No envía archivos CBZ/CBR/PDF ni tu clave de Comic Vine.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        onDismiss()
                        onSendBackupToOtherDevice()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_send_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SendToMobile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar a otro dispositivo")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onReceiveBackupFromOtherDevice()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_receive_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Recibir de otro dispositivo")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("comic_vine_api_key_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader("Comic Vine API key")
                Text(
                    text = if (hasComicVineApiKey) {
                        maskedComicVineApiKeyHint ?: "Guardada de forma cifrada en este dispositivo."
                    } else {
                        "Se guarda cifrada solo en este teléfono para buscar en Comic Vine desde Explorar."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasComicVineApiKey) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("comic_vine_key_status_text")
                )
                OutlinedTextField(
                    value = comicVineKeyInput,
                    onValueChange = { comicVineKeyInput = it },
                    label = { Text("Comic Vine API key") },
                    placeholder = {
                        Text(if (hasComicVineApiKey) "Escribe nueva clave para reemplazar" else "Introduce tu API key")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("comic_vine_api_key_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val keyToSave = comicVineKeyInput.trim()
                            if (keyToSave.isNotEmpty()) {
                                onSaveComicVineApiKey(keyToSave)
                                comicVineKeyInput = ""
                            }
                        },
                        enabled = comicVineKeyInput.trim().isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("comic_vine_save_key_button")
                    ) {
                        Text("Guardar")
                    }
                    OutlinedButton(
                        onClick = {
                            comicVineKeyInput = ""
                            onClearComicVineApiKey()
                        },
                        enabled = hasComicVineApiKey || comicVineKeyInput.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("comic_vine_clear_key_button")
                    ) {
                        Text("Borrar")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader("Actualizaciones")
                Text(
                    text = if (updateState.isReleaseBuild) {
                        "Versión actual: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
                    } else {
                        "Versión actual: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE} • Debug)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PreferenceSwitchRow(
                    title = "Buscar actualizaciones automáticamente",
                    subtitle = "Comprueba versiones estables nuevas una vez al día al abrir la app",
                    checked = preferences.autoUpdateEnabled,
                    onCheckedChange = onAutoUpdateEnabledChange,
                    modifier = Modifier.testTag("auto_update_enabled_switch")
                )

                PreferenceSwitchRow(
                    title = "Solo con WiFi",
                    subtitle = "Evita buscar actualizaciones automáticamente usando datos móviles",
                    checked = preferences.autoUpdateWifiOnly,
                    onCheckedChange = onAutoUpdateWifiOnlyChange,
                    modifier = Modifier.testTag("auto_update_wifi_only_switch")
                )

                if (updateState.readyApkPath != null && !updateState.isDownloading) {
                    Button(
                        onClick = onInstallReadyUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("install_downloaded_update_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instalar actualización (${updateState.readyVersionTag ?: "lista"})")
                    }
                }

                OutlinedButton(
                    onClick = onCheckForUpdatesNow,
                    enabled = !updateState.isChecking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("check_updates_now_button")
                ) {
                    if (updateState.isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buscando actualizaciones...")
                    } else if (updateState.isDownloading) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Descargando actualización...")
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buscar actualizaciones")
                    }
                }

                if (!updateState.lastCheckMessage.isNullOrBlank()) {
                    Text(
                        text = updateState.lastCheckMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("update_check_status_text")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_about_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PreferenceSectionHeader("Acerca de")
                Text(
                    text = "PanelFlow v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_about_version_text")
                )
            }
        }
    }

    if (showResetSeriesConfirm) {
        AlertDialog(
            onDismissRequest = { showResetSeriesConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Reset series grouping?") },
            text = {
                Text(
                    text = "This removes all manual series moves, renamed series titles, and standalone exclusions, restoring automatic grouping from filenames. Your reading progress and files will not be changed.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetSeriesConfirm = false
                        onResetSeriesGrouping()
                    },
                    modifier = Modifier.testTag("confirm_reset_series_button")
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetSeriesConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DoubleTapZoomSelectorBlock(
    selectedZoom: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeZoom = sanitizeDoubleTapZoomScale(selectedZoom)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ZoomIn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Double-Tap Zoom Level",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = "Applies only when double-tapping to zoom in",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DOUBLE_TAP_ZOOM_OPTIONS.forEach { option ->
                val isSelected = abs(activeZoom - option) < 0.05f
                val label = when (option) {
                    1.5f -> "1.5x"
                    2.0f -> "2x"
                    2.5f -> "2.5x"
                    else -> "3x"
                }
                val tag = when (option) {
                    1.5f -> "zoom_level_1_5x"
                    2.0f -> "zoom_level_2x"
                    2.5f -> "zoom_level_2_5x"
                    else -> "zoom_level_3x"
                }
                Surface(
                    onClick = { onSelectZoom(option) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(tag),
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PageTurnAnimationSelectorBlock(
    selectedAnimation: PageTurnAnimation,
    onSelectAnimation: (PageTurnAnimation) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Page Turn Animation",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedAnimation == PageTurnAnimation.BOOK_FLIP,
                title = "Book Page",
                subtitle = "Leaf turn",
                icon = Icons.Outlined.AutoStories,
                onClick = { onSelectAnimation(PageTurnAnimation.BOOK_FLIP) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("page_turn_book_flip_option")
            )
            CompactSegmentedChoice(
                selected = selectedAnimation == PageTurnAnimation.NONE,
                title = "None",
                subtitle = "Instant",
                icon = Icons.Outlined.FlashOn,
                onClick = { onSelectAnimation(PageTurnAnimation.NONE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("page_turn_none_option")
            )
        }
    }
}

@Composable
fun PanelTransitionSelectorBlock(
    animated: Boolean,
    onSelectAnimated: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Panel-by-Panel Transition",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = animated,
                title = "Animated",
                subtitle = "Smooth glide",
                icon = Icons.Outlined.SlowMotionVideo,
                onClick = { onSelectAnimated(true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("panel_transition_animated_option")
            )
            CompactSegmentedChoice(
                selected = !animated,
                title = "Instant",
                subtitle = "Immediate",
                icon = Icons.Outlined.FlashOn,
                onClick = { onSelectAnimated(false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("panel_transition_instant_option")
            )
        }
    }
}

@Composable
private fun ThemeModeSelectorBlock(
    selectedTheme: AppThemeMode,
    onSelectTheme: (AppThemeMode) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Appearance (Material You)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.SYSTEM,
                title = "System",
                icon = Icons.Outlined.BrightnessAuto,
                onClick = { onSelectTheme(AppThemeMode.SYSTEM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_system_option")
            )
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.LIGHT,
                title = "Light",
                icon = Icons.Outlined.LightMode,
                onClick = { onSelectTheme(AppThemeMode.LIGHT) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_light_option")
            )
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.DARK,
                title = "Dark",
                icon = Icons.Outlined.DarkMode,
                onClick = { onSelectTheme(AppThemeMode.DARK) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_dark_option")
            )
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelSwipeActionDropdownBlock(
    selectedAction: PanelSwipeAction,
    onSelectAction: (PanelSwipeAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Swipe Gesture in Panel Mode",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = selectedAction.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = selectedAction.label,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .testTag("panel_swipe_action_dropdown")
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                PanelSwipeAction.entries.forEach { option ->
                    val optionTag = when (option) {
                        PanelSwipeAction.CHANGE_PAGE -> "panel_swipe_option_change_page"
                        PanelSwipeAction.CHANGE_PANEL -> "panel_swipe_option_change_panel"
                        PanelSwipeAction.DRAG_TO_PAN -> "panel_swipe_option_drag_to_pan"
                    }
                    val isSelected = option == selectedAction
                    DropdownMenuItem(
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = {
                            onSelectAction(option)
                            expanded = false
                        },
                        modifier = Modifier.testTag(optionTag)
                    )
                }
            }
        }
    }
}

@Composable
fun DeleteBookDialog(
    book: ComicBookEntity,
    onDismiss: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onDeleteFromDevice: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "Delete \"${book.title}\"?",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = "Choose whether to remove this entry only from PanelFlow's library or permanently delete the archive file from your device.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDeleteFromDevice,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_delete_device_button")
                ) {
                    Text("Delete File from Device")
                }
                OutlinedButton(
                    onClick = onRemoveFromLibrary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_remove_library_button")
                ) {
                    Text("Remove from Library Only")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun DeleteSelectedBooksDialog(
    books: List<ComicBookEntity>,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val count = books.size
    val titleText = if (count == 1) "¿Borrar 1 cómic?" else "¿Borrar $count cómics?"
    val bodyText = if (count == 1) {
        "Se borrará el archivo del dispositivo, desaparecerá de la biblioteca y de su serie, y se eliminará su progreso guardado. Esta acción no se puede deshacer."
    } else {
        "Se borrarán los $count archivos del dispositivo, desaparecerán de la biblioteca y de sus series, y se eliminará su progreso guardado. Esta acción no se puede deshacer."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = titleText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_multi_delete_button")
            ) {
                Text("Borrar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_multi_delete_button")
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun MoveToSeriesDialog(
    targetBooks: List<ComicBookEntity>,
    currentSeriesName: String?,
    availableSeries: List<SeriesSummary>,
    onDismiss: () -> Unit,
    onConfirmMove: (String) -> Unit
) {
    val targetKey = remember(targetBooks) { targetBooks.joinToString("|") { it.documentUri } }
    var searchQuery by remember(targetKey) { mutableStateOf("") }
    var seriesNameInput by remember(targetKey) {
        mutableStateOf(currentSeriesName ?: "")
    }

    val normalizedQuery = remember(searchQuery) {
        SeriesNameParser.normalizeForSearch(searchQuery)
    }
    val filteredSeries = remember(availableSeries, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            availableSeries
        } else {
            availableSeries.filter { summary ->
                SeriesNameParser.normalizeForSearch(summary.displayName).contains(normalizedQuery)
            }
        }
    }

    val trimmedSearch = searchQuery.trim()
    val hasExactExistingMatch = remember(availableSeries, trimmedSearch) {
        if (trimmedSearch.isEmpty()) {
            true
        } else {
            val key = SeriesNameParser.normalizeSeriesKey(trimmedSearch)
            availableSeries.any {
                it.seriesKey == key ||
                    SeriesNameParser.normalizeForSearch(it.displayName) ==
                    SeriesNameParser.normalizeForSearch(trimmedSearch)
            }
        }
    }

    val isMulti = targetBooks.size > 1
    val subtitleText = when {
        targetBooks.isEmpty() -> ""
        isMulti -> "${targetBooks.size} selected volumes"
        else -> "Volume: ${targetBooks.first().title}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.DriveFileMove,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isMulti) "Assign ${targetBooks.size} Volumes to Series" else "Move to Series",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (subtitleText.isNotBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Top search bar for live case- & accent-insensitive filtering of existing series
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search existing series") },
                    placeholder = { Text("Filter series by name...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear series search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("series_picker_search_input")
                )

                if (availableSeries.isNotEmpty()) {
                    Text(
                        text = if (normalizedQuery.isBlank()) {
                            "Existing series (${availableSeries.size})"
                        } else {
                            "Matching series (${filteredSeries.size})"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (filteredSeries.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 184.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredSeries, key = { it.seriesKey }) { summary ->
                                val isSelected = seriesNameInput.trim()
                                    .equals(summary.displayName, ignoreCase = true)
                                Surface(
                                    onClick = { seriesNameInput = summary.displayName },
                                    shape = MaterialTheme.shapes.small,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("series_picker_item_${summary.seriesKey}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isSelected) Icons.Outlined.Check else Icons.Outlined.FolderOpen,
                                            contentDescription = null,
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = summary.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${summary.count}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No existing series match \"$trimmedSearch\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (trimmedSearch.isNotEmpty() && !hasExactExistingMatch) {
                    Surface(
                        onClick = { seriesNameInput = trimmedSearch },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_series_from_search_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "New series: \"$trimmedSearch\"",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = seriesNameInput,
                    onValueChange = { seriesNameInput = it },
                    label = { Text("Target or new series name") },
                    placeholder = { Text("Type a new or selected series") },
                    singleLine = true,
                    trailingIcon = {
                        if (seriesNameInput.isNotEmpty()) {
                            IconButton(onClick = { seriesNameInput = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("move_series_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmMove(seriesNameInput.trim()) },
                enabled = seriesNameInput.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_move_series_button")
            ) {
                Text(if (isMulti) "Assign (${targetBooks.size})" else "Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun RenameSeriesDialog(
    series: LibraryDisplayItem.SeriesFolderItem,
    onDismiss: () -> Unit,
    onConfirmRename: (String) -> Unit
) {
    var nameInput by remember(series.seriesKey) { mutableStateOf(series.displayName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Rename Series") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Updates the display name for all ${series.totalCount} issues in this series.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Series name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_series_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmRename(nameInput.trim()) },
                enabled = nameInput.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_rename_series_button")
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun UpdateAvailableDialog(
    release: GitHubReleaseInfo,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Nueva actualización (${release.tagName})",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Versión instalada: ${BuildConfig.VERSION_NAME} → Nueva: ${release.normalizedVersion}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Text(
                        text = release.releaseNotes.ifBlank { "Mejoras de rendimiento y correcciones." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onUpdateNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_now_button")
                    ) {
                        Text("Actualizar ahora")
                    }
                    OutlinedButton(
                        onClick = onLater,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_later_button")
                    ) {
                        Text("Más tarde")
                    }
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_skip_version_button")
                    ) {
                        Text("No mostrar para esta versión")
                    }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
fun UpdateDownloadProgressDialog(
    versionTag: String,
    progress: Float?,
    downloadedBytes: Long,
    totalBytes: Long,
    onHideInBackground: () -> Unit,
    onCancel: () -> Unit
) {
    val sizeText = if (totalBytes > 0L) {
        val dlMb = downloadedBytes / (1024.0 * 1024.0)
        val totMb = totalBytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%.1f / %.1f MB", dlMb, totMb)
    } else if (downloadedBytes > 0L) {
        val dlMb = downloadedBytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%.1f MB descargados", dlMb)
    } else {
        "Preparando descarga..."
    }

    AlertDialog(
        onDismissRequest = onHideInBackground,
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Descargando $versionTag") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onHideInBackground) {
                Text("Ocultar")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun InstallPermissionDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Permiso necesario para instalar") },
        text = {
            Text(
                text = "La actualización ya se descargó. Para abrir el instalador de Android, permite una sola vez \"Instalar aplicaciones desconocidas\" para PanelFlow en Ajustes.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_install_permission_settings_button")
            ) {
                Text("Ir a Ajustes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun ResetReadingBooksDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (alsoResetStats: Boolean) -> Unit
) {
    var alsoResetStats by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.RestartAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (count == 1) "¿Reiniciar 1 cómic?" else "¿Reiniciar $count cómics?"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (count == 1) {
                        "Se quitará 1 cómic de Reading, se quitará su estado de leyendo y su progreso volverá a 0."
                    } else {
                        "Se quitarán $count cómics de Reading, se quitará su estado de leyendo y sus progresos volverán a 0."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { alsoResetStats = !alsoResetStats }
                        .padding(vertical = 4.dp)
                        .testTag("reset_reading_stats_checkbox_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = alsoResetStats,
                        onCheckedChange = { alsoResetStats = it },
                        modifier = Modifier.testTag("reset_reading_stats_checkbox")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reiniciar también sus estadísticas",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Si se deja desmarcado, el historial de estadísticas se conserva.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alsoResetStats) },
                modifier = Modifier.testTag("confirm_reset_reading_books_button")
            ) {
                Text("Reiniciar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_reset_reading_books_button")
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun DeleteSelectedSeriesDialog(
    seriesCount: Int,
    totalBooksCount: Int,
    onDismiss: () -> Unit,
    onDissolveSeriesOnly: () -> Unit,
    onDeleteSeriesAndComics: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = if (seriesCount == 1) "¿Eliminar 1 serie?" else "¿Eliminar $seriesCount series?"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (seriesCount == 1) {
                        "Seleccionaste 1 serie con $totalBooksCount ${if (totalBooksCount == 1) "cómic" else "cómics"}. Elige qué deseas eliminar:"
                    } else {
                        "Seleccionaste $seriesCount series con $totalBooksCount ${if (totalBooksCount == 1) "cómic" else "cómics"} en total. Elige qué deseas eliminar:"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(
                    onClick = onDissolveSeriesOnly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_series_only_button")
                ) {
                    Text("Eliminar solo la serie")
                }
                Text(
                    text = "Quita la agrupación de serie; los cómics permanecen sueltos en tu biblioteca.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onDeleteSeriesAndComics,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_series_and_comics_button")
                ) {
                    Text(
                        text = if (totalBooksCount == 1) {
                            "Eliminar serie y 1 cómic"
                        } else {
                            "Eliminar series y $totalBooksCount cómics"
                        }
                    )
                }
                Text(
                    text = "Borra permanentemente los archivos del dispositivo y de la biblioteca. Esta acción no se puede deshacer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_series_dialog_button")
            ) {
                Text("Cancelar")
            }
        }
    )
}




