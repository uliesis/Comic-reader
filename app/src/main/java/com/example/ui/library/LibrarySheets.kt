package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.model.ComicType
import com.example.model.ReadingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSetupBottomSheet(
    book: ComicBookEntity,
    onDismiss: () -> Unit,
    onSaveOnly: (ReadingMode, ComicType) -> Unit,
    onSaveAndRead: (ReadingMode, ComicType) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedMode by remember(book.documentUri) { mutableStateOf(book.readingModeEnum()) }
    var selectedType by remember(book.documentUri) { mutableStateOf(book.comicTypeEnum()) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

            ReadingModeSelectorBlock(
                selectedMode = selectedMode,
                onSelectMode = { selectedMode = it }
            )

            ComicTypeSelectorBlock(
                selectedType = selectedType,
                onSelectType = { selectedType = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveOnly(selectedMode, selectedType) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_book_settings_button")
                ) {
                    Text("Save")
                }
                Button(
                    onClick = { onSaveAndRead(selectedMode, selectedType) },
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
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ModeChoiceCard(
                selected = selectedMode == ReadingMode.PANEL_BY_PANEL,
                title = "Panel by Panel",
                subtitle = "Guided View zoom per panel",
                icon = Icons.Outlined.ViewCarousel,
                onClick = { onSelectMode(ReadingMode.PANEL_BY_PANEL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("mode_panel_by_panel_option")
            )
            ModeChoiceCard(
                selected = selectedMode == ReadingMode.BUBBLE_ZOOM,
                title = "Bubble Zoom",
                subtitle = "Full page + dialogue pop-out",
                icon = Icons.Outlined.BubbleChart,
                onClick = { onSelectMode(ReadingMode.BUBBLE_ZOOM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("mode_bubble_zoom_option")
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
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ModeChoiceCard(
                selected = selectedType == ComicType.COMIC,
                title = "Comic",
                subtitle = "Panels ordered Right → Left",
                icon = Icons.Outlined.MenuBook,
                onClick = { onSelectType(ComicType.COMIC) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("type_comic_option")
            )
            ModeChoiceCard(
                selected = selectedType == ComicType.MANGA,
                title = "Manga",
                subtitle = "Panels ordered Left → Right",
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
private fun ModeChoiceCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) contentColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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
                        text = "CBZ & CBR files are discovered automatically",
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
                        text = "No folders linked yet. Link a device folder containing your CBZ or CBR files.",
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
    onDismiss: () -> Unit,
    onDefaultModeChange: (ReadingMode) -> Unit,
    onDefaultTypeChange: (ComicType) -> Unit,
    onShowGuidesChange: (Boolean) -> Unit,
    onDimOutsideChange: (Boolean) -> Unit,
    onDarkThemeChange: (Boolean) -> Unit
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Default Reader Preferences",
                style = MaterialTheme.typography.titleLarge
            )

            ReadingModeSelectorBlock(
                selectedMode = preferences.defaultReadingMode,
                onSelectMode = onDefaultModeChange
            )

            ComicTypeSelectorBlock(
                selectedType = preferences.defaultComicType,
                onSelectType = onDefaultTypeChange
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            PreferenceSwitchRow(
                title = "Show Panel & Bubble Numbers",
                subtitle = "Overlay detected panel boxes and R→L / L→R sequence numbers",
                checked = preferences.showPanelGuides,
                onCheckedChange = onShowGuidesChange
            )

            PreferenceSwitchRow(
                title = "Theater Scrim Outside Focus",
                subtitle = "Dim surrounding panels during Guided View and Bubble Zoom",
                checked = preferences.dimOutsidePanel,
                onCheckedChange = onDimOutsideChange
            )

            PreferenceSwitchRow(
                title = "Dark Ink Studio Theme",
                subtitle = "High-contrast charcoal backdrop for comfortable reading",
                checked = preferences.useDarkTheme,
                onCheckedChange = onDarkThemeChange
            )
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
