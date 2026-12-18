package com.example.ui.library

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Coffee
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
import androidx.compose.material.icons.outlined.Language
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
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ZoomIn
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.archive.AppCacheManager
import com.example.data.library.SeriesNameParser
import com.example.data.local.ComicBookEntity
import com.example.data.local.DOUBLE_TAP_ZOOM_OPTIONS
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.sanitizeDoubleTapZoomScale
import com.example.data.opds.OpdsConnectionTestResult
import com.example.data.opds.OpdsServer
import com.example.data.update.GitHubReleaseInfo
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import com.example.model.ScanEnhancementUtils
import com.example.model.ScanPreset
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.opds.AddOpdsServerDialog
import kotlinx.coroutines.launch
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
        ProvideAppLocale {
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
                        text = stringResource(R.string.book_setup_format_pages, book.format, book.pageCount),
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
                        contentDescription = stringResource(R.string.cd_delete_item, book.title),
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
                    text = stringResource(R.string.book_setup_series_grouping),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        book.seriesExcluded -> stringResource(R.string.book_setup_standalone_excluded)
                        !currentSeriesName.isNullOrBlank() -> stringResource(R.string.book_setup_current_series, currentSeriesName)
                        else -> stringResource(R.string.book_setup_no_series)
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
                            text = stringResource(R.string.book_setup_change_series),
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
                                text = stringResource(R.string.action_remove),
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
                    Text(stringResource(R.string.book_setup_link_guide))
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
                    Text(stringResource(R.string.book_setup_send_nearby))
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
                    Text(stringResource(R.string.action_save))
                }
                Button(
                    onClick = { onSaveAndRead(selectedMode, selectedType, selectedScanPreset, selectedScanContrast) },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("read_book_button")
                ) {
                    Text(stringResource(R.string.book_setup_start_reading))
                }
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
            text = stringResource(R.string.book_setup_scan_title),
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
                            text = stringResource(preset.labelRes),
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
                text = stringResource(R.string.book_setup_scan_contrast_value, String.format(Locale.US, "%.2f", contrast)),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingModeSelectorBlock(
    selectedMode: ReadingMode,
    onSelectMode: (ReadingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val selectedIcon = when (selectedMode) {
        ReadingMode.FULL_PAGE -> Icons.Outlined.FitScreen
        ReadingMode.PANEL_BY_PANEL -> Icons.Outlined.ViewCarousel
        ReadingMode.BUBBLE_ZOOM -> Icons.Outlined.ChatBubbleOutline
        ReadingMode.VERTICAL_SCROLL -> Icons.Outlined.ViewAgenda
    }

    val options = remember {
        listOf(
            Triple(ReadingMode.FULL_PAGE, Icons.Outlined.FitScreen, R.string.mode_full_page_subtitle),
            Triple(ReadingMode.PANEL_BY_PANEL, Icons.Outlined.ViewCarousel, R.string.mode_guided_view),
            Triple(ReadingMode.BUBBLE_ZOOM, Icons.Outlined.ChatBubbleOutline, R.string.mode_bubble_zoom_subtitle),
            Triple(ReadingMode.VERTICAL_SCROLL, Icons.Outlined.ViewAgenda, R.string.mode_vertical_scroll_subtitle)
        )
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.book_setup_reading_mode),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .testTag("reading_mode_dropdown")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = selectedIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(selectedMode.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Outlined.KeyboardArrowUp
                        } else {
                            Icons.Outlined.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                ProvideAppLocale {
                    options.forEach { (mode, icon, subtitleRes) ->
                        val isSelected = mode == selectedMode
                        val optionTag = when (mode) {
                            ReadingMode.FULL_PAGE -> "mode_full_page_option"
                            ReadingMode.PANEL_BY_PANEL -> "mode_panel_by_panel_option"
                            ReadingMode.BUBBLE_ZOOM -> "mode_bubble_zoom_option"
                            ReadingMode.VERTICAL_SCROLL -> "mode_vertical_scroll_option"
                        }
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(mode.labelRes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = stringResource(subtitleRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .testTag("${optionTag}_check")
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                onSelectMode(mode)
                                expanded = false
                            },
                            modifier = Modifier.testTag(optionTag)
                        )
                    }
                }
            }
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
            text = stringResource(R.string.book_type_panel_order_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedType == ComicType.COMIC,
                title = stringResource(R.string.type_comic_short),
                subtitle = stringResource(R.string.dir_ltr_arrow_words),
                icon = Icons.Outlined.MenuBook,
                onClick = { onSelectType(ComicType.COMIC) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("type_comic_option")
            )
            CompactSegmentedChoice(
                selected = selectedType == ComicType.MANGA,
                title = stringResource(R.string.type_manga_short),
                subtitle = stringResource(R.string.dir_rtl_arrow_words),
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
    onUnlinkFolder: (String) -> Unit,
    opdsServers: List<OpdsServer> = emptyList(),
    onTestOpdsConnection: suspend (url: String, username: String, password: String) -> OpdsConnectionTestResult = { _, _, _ ->
        OpdsConnectionTestResult(success = false)
    },
    onSaveOpdsServer: (name: String, url: String, username: String, password: String) -> Unit = { _, _, _, _ -> },
    onDeleteOpdsServer: (String) -> Unit = {},
    onOpenOpdsServer: (OpdsServer) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAddOpdsDialog by remember { mutableStateOf(false) }
    var serverPendingDelete by remember { mutableStateOf<OpdsServer?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        ProvideAppLocale {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.folders_sheet_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.folders_sheet_auto_discover),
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
                            contentDescription = stringResource(R.string.cd_rescan_folders)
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
                            text = stringResource(R.string.folders_sheet_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        folders.forEach { folder ->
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
                                            text = if (folder.fileCount == 1) {
                                                stringResource(R.string.folders_archive_single)
                                            } else {
                                                stringResource(R.string.folders_archive_plural, folder.fileCount)
                                            },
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
                                            contentDescription = stringResource(R.string.cd_unlink_folder, folder.displayName),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Separate OPDS Servers section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("opds_servers_section"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.opds_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showAddOpdsDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("opds_add_server_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.opds_add_server_button))
                        }
                    }

                    if (opdsServers.isEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.opds_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("opds_servers_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            opdsServers.forEach { server ->
                                val statusCd = if (server.isConnected) {
                                    stringResource(R.string.opds_status_connected_cd)
                                } else {
                                    stringResource(R.string.opds_status_untested_cd)
                                }
                                val dotColor = if (server.isConnected) {
                                    Color(0xFF2E7D32)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(MaterialTheme.shapes.medium)
                                                .clickable { onOpenOpdsServer(server) }
                                                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp)
                                                .testTag("opds_server_item"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                                    .semantics { contentDescription = statusCd }
                                                    .testTag(
                                                        if (server.isConnected) {
                                                            "opds_status_dot_connected"
                                                        } else {
                                                            "opds_status_dot_gray"
                                                        }
                                                    )
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = server.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = server.url,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { serverPendingDelete = server },
                                            modifier = Modifier.testTag("delete_opds_server_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(
                                                    R.string.opds_delete_server_cd,
                                                    server.name
                                                ),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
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
                    Text(stringResource(R.string.action_link_folder))
                }
                OutlinedButton(
                    onClick = onOpenSingleFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_open_file_button")
                ) {
                    Text(stringResource(R.string.action_open_file))
                }
            }
        }
        }
    }

    if (showAddOpdsDialog) {
        AddOpdsServerDialog(
            onDismiss = { showAddOpdsDialog = false },
            onTestConnection = onTestOpdsConnection,
            onSaveServer = { name, url, username, password ->
                onSaveOpdsServer(name, url, username, password)
                showAddOpdsDialog = false
            }
        )
    }

    serverPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { serverPendingDelete = null },
            title = {
                ProvideAppLocale {
                    Text(stringResource(R.string.opds_delete_dialog_title))
                }
            },
            text = {
                ProvideAppLocale {
                    Text(
                        text = stringResource(R.string.opds_delete_dialog_body, target.name),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                ProvideAppLocale {
                    Button(
                        onClick = {
                            onDeleteOpdsServer(target.id)
                            serverPendingDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_delete_opds_server_button")
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            },
            dismissButton = {
                ProvideAppLocale {
                    TextButton(
                        onClick = { serverPendingDelete = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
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
    onAlwaysShowInPairsChange: (Boolean) -> Unit = {},
    onEInkModeChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onAutoPageBackgroundColorChange: (Boolean) -> Unit = {},
    onAutoMarginCropChange: (Boolean) -> Unit = {},
    onAppLanguageChange: (AppLanguage) -> Unit = {},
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
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showResetSeriesConfirm by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var currentCacheBytes by remember { mutableStateOf<Long?>(null) }
    var isClearingCache by remember { mutableStateOf(false) }
    var lastClearedCacheBytes by remember { mutableStateOf<Long?>(null) }
    var comicVineKeyInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        currentCacheBytes = AppCacheManager.calculateClearableCacheBytes(context)
    }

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
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = stringResource(R.string.prefs_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://buymeacoffee.com/uliesis")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_buy_me_a_coffee_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Coffee,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.prefs_buy_me_a_coffee))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Prominent Language section right below Buy me a coffee
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_language_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    PreferenceSectionHeader(stringResource(R.string.prefs_section_language))
                }
                Text(
                    text = stringResource(R.string.prefs_language_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactSegmentedChoice(
                        selected = preferences.appLanguage == AppLanguage.ENGLISH,
                        title = stringResource(R.string.prefs_language_english),
                        onClick = { onAppLanguageChange(AppLanguage.ENGLISH) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("language_english_option")
                    )
                    CompactSegmentedChoice(
                        selected = preferences.appLanguage == AppLanguage.SPANISH,
                        title = stringResource(R.string.prefs_language_spanish),
                        onClick = { onAppLanguageChange(AppLanguage.SPANISH) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("language_spanish_option")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 1: Reading
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_section_reading))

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

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_always_show_in_pairs_title),
                    subtitle = stringResource(R.string.prefs_always_show_in_pairs_subtitle),
                    checked = preferences.alwaysShowInPairs,
                    onCheckedChange = onAlwaysShowInPairsChange,
                    switchTestTag = "prefs_always_show_in_pairs_switch"
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 2: Appearance & Viewer
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_section_appearance_viewer))

                ThemeModeSelectorBlock(
                    selectedTheme = preferences.themeMode,
                    onSelectTheme = onThemeModeChange
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_auto_page_bg_title),
                    subtitle = stringResource(R.string.prefs_auto_page_bg_subtitle),
                    checked = preferences.autoPageBackgroundColor,
                    onCheckedChange = onAutoPageBackgroundColorChange,
                    switchTestTag = "prefs_auto_page_background_switch"
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_auto_margin_crop_title),
                    subtitle = stringResource(R.string.prefs_auto_margin_crop_subtitle),
                    checked = preferences.autoMarginCrop,
                    onCheckedChange = onAutoMarginCropChange,
                    switchTestTag = "prefs_auto_margin_crop_switch"
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_show_panel_numbers_title),
                    subtitle = stringResource(R.string.prefs_show_panel_numbers_subtitle),
                    checked = preferences.showPanelGuides,
                    onCheckedChange = onShowGuidesChange
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_theater_scrim_title),
                    subtitle = stringResource(R.string.prefs_theater_scrim_subtitle),
                    checked = preferences.dimOutsidePanel,
                    onCheckedChange = onDimOutsideChange
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_auto_rotate_title),
                    subtitle = stringResource(R.string.prefs_auto_rotate_subtitle_full),
                    checked = preferences.autoRotateWidePanels,
                    onCheckedChange = onAutoRotateWidePanelsChange
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_eink_title),
                    subtitle = stringResource(R.string.prefs_eink_subtitle_full),
                    checked = preferences.eInkMode,
                    onCheckedChange = onEInkModeChange
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_keep_screen_on_title_full),
                    subtitle = stringResource(R.string.prefs_keep_screen_on_subtitle_full),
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
                PreferenceSectionHeader(stringResource(R.string.prefs_section_panel_gestures))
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
                PreferenceSectionHeader(stringResource(R.string.prefs_section_library))
                Text(
                    text = stringResource(R.string.prefs_reset_series_helper),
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
                    Text(stringResource(R.string.prefs_reset_series_button))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 4b: Storage
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_storage_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_section_storage))
                Text(
                    text = stringResource(R.string.prefs_clear_cache_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                currentCacheBytes?.let { bytes ->
                    Text(
                        text = stringResource(
                            R.string.prefs_clear_cache_current_size,
                            AppCacheManager.formatCacheSize(bytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_cache_size_text")
                    )
                }
                OutlinedButton(
                    onClick = {
                        coroutineScope.launch {
                            currentCacheBytes = AppCacheManager.calculateClearableCacheBytes(context)
                            showClearCacheConfirm = true
                        }
                    },
                    enabled = !isClearingCache,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_clear_cache_button")
                ) {
                    if (isClearingCache) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.prefs_clear_cache_button))
                }
                lastClearedCacheBytes?.let { freedBytes ->
                    Text(
                        text = stringResource(
                            R.string.prefs_clear_cache_freed_message,
                            AppCacheManager.formatCacheSize(freedBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("clear_cache_status_text")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section 5: Backup
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_backup_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_section_backup))
                Text(
                    text = stringResource(R.string.prefs_backup_subtitle_full),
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
                    Text(stringResource(R.string.prefs_backup_send))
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
                    Text(stringResource(R.string.prefs_backup_receive))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("comic_vine_api_key_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_comic_vine_key_label))
                Text(
                    text = if (hasComicVineApiKey) {
                        val suffix = maskedComicVineApiKeyHint?.substringAfter("••••", "")?.removeSuffix(")")
                        when {
                            !suffix.isNullOrBlank() -> stringResource(R.string.comic_vine_key_saved_masked, suffix)
                            maskedComicVineApiKeyHint != null -> stringResource(R.string.comic_vine_key_saved_short)
                            else -> stringResource(R.string.prefs_comic_vine_saved_fallback)
                        }
                    } else {
                        stringResource(R.string.prefs_comic_vine_key_helper)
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
                    label = { Text(stringResource(R.string.prefs_comic_vine_key_label)) },
                    placeholder = {
                        Text(
                            if (hasComicVineApiKey) {
                                stringResource(R.string.prefs_comic_vine_replace_placeholder)
                            } else {
                                stringResource(R.string.prefs_comic_vine_enter_placeholder)
                            }
                        )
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
                        Text(stringResource(R.string.action_save))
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
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreferenceSectionHeader(stringResource(R.string.prefs_section_updates))
                Text(
                    text = if (updateState.isReleaseBuild) {
                        stringResource(R.string.prefs_current_version_release, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                    } else {
                        stringResource(R.string.prefs_current_version_debug, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_auto_update_title),
                    subtitle = stringResource(R.string.prefs_auto_update_daily_subtitle),
                    checked = preferences.autoUpdateEnabled,
                    onCheckedChange = onAutoUpdateEnabledChange,
                    modifier = Modifier.testTag("auto_update_enabled_switch")
                )

                PreferenceSwitchRow(
                    title = stringResource(R.string.prefs_auto_update_wifi_title),
                    subtitle = stringResource(R.string.prefs_auto_update_wifi_mobile_subtitle),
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
                        Text(
                            stringResource(
                                R.string.prefs_install_ready_update,
                                updateState.readyVersionTag ?: stringResource(R.string.prefs_install_ready_fallback)
                            )
                        )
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
                        Text(stringResource(R.string.prefs_checking_updates))
                    } else if (updateState.isDownloading) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.prefs_downloading_update))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.prefs_check_updates))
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
                PreferenceSectionHeader(stringResource(R.string.prefs_section_about))
                Text(
                    text = stringResource(R.string.prefs_about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_about_version_text")
                )
            }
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
            title = { ProvideAppLocale { Text(stringResource(R.string.prefs_reset_series_dialog_title)) } },
            text = {
                ProvideAppLocale {
                    Text(
                        text = stringResource(R.string.prefs_reset_series_dialog_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                ProvideAppLocale {
                    Button(
                        onClick = {
                            showResetSeriesConfirm = false
                            onResetSeriesGrouping()
                        },
                        modifier = Modifier.testTag("confirm_reset_series_button")
                    ) {
                        Text(stringResource(R.string.action_reset))
                    }
                }
            },
            dismissButton = {
                ProvideAppLocale {
                    TextButton(onClick = { showResetSeriesConfirm = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }

    if (showClearCacheConfirm) {
        val formattedCurrentSize = AppCacheManager.formatCacheSize(currentCacheBytes ?: 0L)
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { ProvideAppLocale { Text(stringResource(R.string.prefs_clear_cache_dialog_title)) } },
            text = {
                ProvideAppLocale {
                    Text(
                        text = stringResource(R.string.prefs_clear_cache_dialog_body, formattedCurrentSize),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("clear_cache_dialog_body")
                    )
                }
            },
            confirmButton = {
                ProvideAppLocale {
                    Button(
                        onClick = {
                            showClearCacheConfirm = false
                            coroutineScope.launch {
                                isClearingCache = true
                                val freedBytes = AppCacheManager.clearAppCache(context)
                                currentCacheBytes = AppCacheManager.calculateClearableCacheBytes(context)
                                lastClearedCacheBytes = freedBytes
                                isClearingCache = false
                                val localizedCtx = AppLocaleManager.wrapContext(context, preferences.appLanguage)
                                val freedMessage = localizedCtx.getString(
                                    R.string.prefs_clear_cache_freed_message,
                                    AppCacheManager.formatCacheSize(freedBytes)
                                )
                                runCatching {
                                    Toast.makeText(context, freedMessage, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("confirm_clear_cache_button")
                    ) {
                        Text(stringResource(R.string.prefs_clear_cache_confirm))
                    }
                }
            },
            dismissButton = {
                ProvideAppLocale {
                    TextButton(
                        onClick = { showClearCacheConfirm = false },
                        modifier = Modifier.testTag("cancel_clear_cache_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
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
                text = stringResource(R.string.prefs_double_tap_zoom_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = stringResource(R.string.prefs_double_tap_zoom_subtitle),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageTurnAnimationSelectorBlock(
    selectedAnimation: PageTurnAnimation,
    onSelectAnimation: (PageTurnAnimation) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val iconForAnimation: (PageTurnAnimation) -> androidx.compose.ui.graphics.vector.ImageVector = { anim ->
        when (anim) {
            PageTurnAnimation.CURVED_PAGE -> Icons.Outlined.MenuBook
            PageTurnAnimation.BOOK_FLIP -> Icons.Outlined.AutoStories
            PageTurnAnimation.NONE -> Icons.Outlined.FlashOn
        }
    }
    val selectedIcon = iconForAnimation(selectedAnimation)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.prefs_page_turn_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .testTag("page_turn_animation_dropdown")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = selectedIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(selectedAnimation.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Outlined.KeyboardArrowUp
                        } else {
                            Icons.Outlined.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                ProvideAppLocale {
                    PageTurnAnimation.entries.forEach { option ->
                        val isSelected = option == selectedAnimation
                        val optionTag = when (option) {
                            PageTurnAnimation.CURVED_PAGE -> "page_turn_curved_option"
                            PageTurnAnimation.BOOK_FLIP -> "page_turn_book_flip_option"
                            PageTurnAnimation.NONE -> "page_turn_none_option"
                        }
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = iconForAnimation(option),
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(option.labelRes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = stringResource(option.descriptionRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .testTag("${optionTag}_check")
                                    )
                                }
                            } else null,
                            onClick = {
                                onSelectAnimation(option)
                                expanded = false
                            },
                            modifier = Modifier.testTag(optionTag)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FullPageFitModeSelectorBlock(
    selectedMode: FullPageFitMode,
    onSelectMode: (FullPageFitMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.reader_fit_mode_section_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FullPageFitMode.entries.forEach { mode ->
                val isSelected = selectedMode == mode
                val tag = when (mode) {
                    FullPageFitMode.FIT_PAGE -> "reader_fit_mode_page"
                    FullPageFitMode.FIT_WIDTH -> "reader_fit_mode_width"
                    FullPageFitMode.FIT_HEIGHT -> "reader_fit_mode_height"
                }
                Surface(
                    onClick = { onSelectMode(mode) },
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
                            text = stringResource(mode.shortLabelRes),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
        Text(
            text = stringResource(selectedMode.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
            text = stringResource(R.string.panel_transition_title_full),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = animated,
                title = stringResource(R.string.prefs_panel_transition_animated),
                subtitle = stringResource(R.string.panel_transition_animated_short),
                icon = Icons.Outlined.SlowMotionVideo,
                onClick = { onSelectAnimated(true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("panel_transition_animated_option")
            )
            CompactSegmentedChoice(
                selected = !animated,
                title = stringResource(R.string.prefs_panel_transition_instant),
                subtitle = stringResource(R.string.panel_transition_instant_short),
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
            text = stringResource(R.string.prefs_theme_material_you_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.SYSTEM,
                title = stringResource(R.string.theme_system),
                icon = Icons.Outlined.BrightnessAuto,
                onClick = { onSelectTheme(AppThemeMode.SYSTEM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_system_option")
            )
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.LIGHT,
                title = stringResource(R.string.theme_light),
                icon = Icons.Outlined.LightMode,
                onClick = { onSelectTheme(AppThemeMode.LIGHT) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_light_option")
            )
            CompactSegmentedChoice(
                selected = selectedTheme == AppThemeMode.DARK,
                title = stringResource(R.string.theme_dark),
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
    modifier: Modifier = Modifier,
    switchTestTag: String? = null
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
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
                text = stringResource(R.string.prefs_panel_swipe_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = stringResource(selectedAction.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = stringResource(selectedAction.labelRes),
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
                ProvideAppLocale {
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
                                    text = stringResource(option.labelRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = stringResource(option.descriptionRes),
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
                text = stringResource(R.string.dialog_delete_single_book_title, book.title),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = stringResource(R.string.dialog_delete_single_book_body),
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
                    Text(stringResource(R.string.dialog_delete_file_device_btn))
                }
                OutlinedButton(
                    onClick = onRemoveFromLibrary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_remove_library_button")
                ) {
                    Text(stringResource(R.string.dialog_remove_library_only_btn))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.action_cancel))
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
    val titleText = if (count == 1) {
        stringResource(R.string.dialog_delete_books_single_title)
    } else {
        stringResource(R.string.dialog_delete_books_title, count)
    }
    val bodyText = if (count == 1) {
        stringResource(R.string.dialog_delete_selected_single_body)
    } else {
        stringResource(R.string.dialog_delete_selected_plural_body, count)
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
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_multi_delete_button")
            ) {
                Text(stringResource(R.string.action_cancel))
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
        isMulti -> stringResource(R.string.dialog_move_series_multi_subtitle, targetBooks.size)
        else -> stringResource(R.string.dialog_move_series_single_subtitle, targetBooks.first().title)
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
                text = if (isMulti) {
                    stringResource(R.string.dialog_move_series_multi_title, targetBooks.size)
                } else {
                    stringResource(R.string.dialog_move_series_title)
                },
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
                    label = { Text(stringResource(R.string.dialog_move_series_search_label)) },
                    placeholder = { Text(stringResource(R.string.dialog_move_series_search_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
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
                            stringResource(R.string.dialog_move_series_existing_count, availableSeries.size)
                        } else {
                            stringResource(R.string.dialog_move_series_matching_count, filteredSeries.size)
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
                            text = stringResource(R.string.dialog_move_series_no_match, trimmedSearch),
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
                                text = stringResource(R.string.dialog_move_series_new_chip, trimmedSearch),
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
                    label = { Text(stringResource(R.string.dialog_move_series_target_label)) },
                    placeholder = { Text(stringResource(R.string.dialog_move_series_target_placeholder)) },
                    singleLine = true,
                    trailingIcon = {
                        if (seriesNameInput.isNotEmpty()) {
                            IconButton(onClick = { seriesNameInput = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_clear))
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
                Text(
                    if (isMulti) {
                        stringResource(R.string.dialog_move_series_assign_count, targetBooks.size)
                    } else {
                        stringResource(R.string.dialog_move_series_create_and_move)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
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
        title = { Text(stringResource(R.string.dialog_rename_series_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.dialog_rename_series_subtitle, series.totalCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(stringResource(R.string.dialog_rename_series_label)) },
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
                Text(stringResource(R.string.action_rename))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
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
                text = stringResource(R.string.update_available_header, release.tagName),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.update_version_compare, BuildConfig.VERSION_NAME, release.normalizedVersion),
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
                        text = release.releaseNotes.ifBlank { stringResource(R.string.update_notes_fallback) },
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
                        Text(stringResource(R.string.update_action_now))
                    }
                    OutlinedButton(
                        onClick = onLater,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_later_button")
                    ) {
                        Text(stringResource(R.string.action_later))
                    }
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_skip_version_button")
                    ) {
                        Text(stringResource(R.string.update_skip_label))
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
        val dlMb = String.format(Locale.US, "%.1f", downloadedBytes / (1024.0 * 1024.0))
        val totMb = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
        stringResource(R.string.update_downloading_mb_pair, dlMb, totMb)
    } else if (downloadedBytes > 0L) {
        val dlMb = String.format(Locale.US, "%.1f", downloadedBytes / (1024.0 * 1024.0))
        stringResource(R.string.update_downloading_mb_only, dlMb)
    } else {
        stringResource(R.string.update_downloading_preparing)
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
        title = { Text(stringResource(R.string.update_downloading_header, versionTag)) },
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
                Text(stringResource(R.string.action_hide))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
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
        title = { Text(stringResource(R.string.update_permission_title)) },
        text = {
            Text(
                text = stringResource(R.string.update_permission_body),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_install_permission_settings_button")
            ) {
                Text(stringResource(R.string.update_permission_go_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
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
                text = if (count == 1) {
                    stringResource(R.string.reading_reset_title_single)
                } else {
                    stringResource(R.string.reading_reset_title_plural, count)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (count == 1) {
                        stringResource(R.string.reading_reset_body_single)
                    } else {
                        stringResource(R.string.reading_reset_body_plural, count)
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
                            text = stringResource(R.string.reading_reset_stats_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.reading_reset_stats_subtitle),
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
                Text(stringResource(R.string.reading_reset_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_reset_reading_books_button")
            ) {
                Text(stringResource(R.string.action_cancel))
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
                text = if (seriesCount == 1) {
                    stringResource(R.string.delete_series_title_single)
                } else {
                    stringResource(R.string.delete_series_title_plural, seriesCount)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when {
                        seriesCount == 1 && totalBooksCount == 1 -> stringResource(R.string.delete_series_body_single_one)
                        seriesCount == 1 -> stringResource(R.string.delete_series_body_single_many, totalBooksCount)
                        totalBooksCount == 1 -> stringResource(R.string.delete_series_body_plural_one, seriesCount)
                        else -> stringResource(R.string.delete_series_body_plural_many, seriesCount, totalBooksCount)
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
                    Text(stringResource(R.string.delete_series_only_btn))
                }
                Text(
                    text = stringResource(R.string.delete_series_only_desc),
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
                            stringResource(R.string.delete_series_and_one_btn)
                        } else {
                            stringResource(R.string.delete_series_and_many_btn, totalBooksCount)
                        }
                    )
                }
                Text(
                    text = stringResource(R.string.delete_series_and_comics_desc),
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
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}




