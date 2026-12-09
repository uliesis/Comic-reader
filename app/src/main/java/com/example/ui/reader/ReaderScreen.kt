package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ComicType
import com.example.model.ReadingMode
import com.example.ui.library.ComicTypeSelectorBlock
import com.example.ui.library.ReadingModeSelectorBlock
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkSurface
import com.example.ui.theme.PaperWhite
import com.example.ui.theme.Vermilion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    onBack: () -> Unit,
    onStepNext: () -> Unit,
    onStepPrev: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onSelectStep: (Int) -> Unit,
    onReadingModeChange: (ReadingMode) -> Unit,
    onComicTypeChange: (ComicType) -> Unit,
    onToggleFullPagePeek: () -> Unit,
    onTogglePanelGuides: () -> Unit,
    onToggleDimOutside: () -> Unit,
    onClearDirectionToast: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showHud by remember { mutableStateOf(true) }
    var showReaderSettings by remember { mutableStateOf(false) }

    LaunchedEffect(state.directionToastMessage) {
        if (state.directionToastMessage != null) {
            delay(2200)
            onClearDirectionToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InkCharcoal)
    ) {
        val bmp = state.bitmap
        when {
            state.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Unable to Open Archive",
                        style = MaterialTheme.typography.titleLarge,
                        color = PaperWhite
                    )
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PaperWhite.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onBack) {
                        Text("Back to Library")
                    }
                }
            }

            bmp != null && !bmp.isRecycled -> {
                ReaderViewport(
                    bitmap = bmp,
                    analysis = state.analysis,
                    readingMode = state.readingMode,
                    comicType = state.comicType,
                    currentStepIndex = state.currentStepIndex,
                    showPanelGuides = state.showPanelGuides,
                    dimOutsidePanel = state.dimOutsidePanel,
                    isFullPagePeek = state.isFullPagePeek,
                    onStepNext = onStepNext,
                    onStepPrev = onStepPrev,
                    onSelectStep = onSelectStep,
                    onToggleHud = { showHud = !showHud }
                )
            }
        }

        if (state.isLoading) {
            Surface(
                shape = CircleShape,
                color = InkSurface.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(
                    color = Vermilion,
                    modifier = Modifier.padding(14.dp).size(28.dp)
                )
            }
        }

        // Direction change confirmation pill
        AnimatedVisibility(
            visible = state.directionToastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Vermilion,
                shadowElevation = 6.dp
            ) {
                Text(
                    text = state.directionToastMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Top HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = InkCharcoal.copy(alpha = 0.90f),
                contentColor = PaperWhite,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("reader_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = PaperWhite
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = PaperWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.format} • ${state.comicType.label} (${state.comicType.readingDirection.arrowLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperWhite.copy(alpha = 0.72f)
                            )
                        }
                        IconButton(
                            onClick = onToggleFullPagePeek,
                            modifier = Modifier.testTag("full_page_peek_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Fullscreen,
                                contentDescription = "Toggle full page overview",
                                tint = if (state.isFullPagePeek) Vermilion else PaperWhite
                            )
                        }
                        IconButton(
                            onClick = onTogglePanelGuides,
                            modifier = Modifier.testTag("toggle_guides_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridOn,
                                contentDescription = stringResource(R.string.cd_toggle_overlay),
                                tint = if (state.showPanelGuides) Vermilion else PaperWhite
                            )
                        }
                        IconButton(
                            onClick = { showReaderSettings = true },
                            modifier = Modifier.testTag("reader_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = PaperWhite
                            )
                        }
                    }

                    // Live Reading Mode & Comic/Manga Type Switcher Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderQuickToggleChip(
                            selected = state.readingMode == ReadingMode.PANEL_BY_PANEL,
                            label = "Panel by Panel",
                            icon = Icons.Outlined.ViewCarousel,
                            onClick = { onReadingModeChange(ReadingMode.PANEL_BY_PANEL) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_mode_panel_button")
                        )
                        ReaderQuickToggleChip(
                            selected = state.readingMode == ReadingMode.BUBBLE_ZOOM,
                            label = "Bubble Zoom",
                            icon = Icons.Outlined.BubbleChart,
                            onClick = { onReadingModeChange(ReadingMode.BUBBLE_ZOOM) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_mode_bubble_button")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderQuickToggleChip(
                            selected = state.comicType == ComicType.COMIC,
                            label = "Comic (R→L)",
                            icon = Icons.Outlined.MenuBook,
                            onClick = { onComicTypeChange(ComicType.COMIC) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_type_comic_button")
                        )
                        ReaderQuickToggleChip(
                            selected = state.comicType == ComicType.MANGA,
                            label = "Manga (L→R)",
                            icon = Icons.Outlined.AutoStories,
                            onClick = { onComicTypeChange(ComicType.MANGA) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_type_manga_button")
                        )
                    }
                }
            }
        }

        // Bottom Navigation & Page/Panel Scrubber HUD
        AnimatedVisibility(
            visible = showHud && state.pageCount > 0,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = InkCharcoal.copy(alpha = 0.92f),
                contentColor = PaperWhite,
                modifier = Modifier.fillMaxWidth()
            ) {
                var sliderPosition by remember(state.currentPage) {
                    mutableFloatStateOf(state.currentPage.toFloat())
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val unitLabel = if (state.readingMode == ReadingMode.PANEL_BY_PANEL) "Panel" else "Bubble"
                        Text(
                            text = "$unitLabel ${state.currentStepIndex + 1} / ${state.totalStepsOnPage.coerceAtLeast(1)} • ${state.comicType.readingDirection.arrowLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Vermilion
                        )
                        Text(
                            text = "Page ${state.currentPage + 1} / ${state.pageCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = PaperWhite.copy(alpha = 0.85f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onStepPrev,
                            enabled = state.currentPage > 0 || state.currentStepIndex > 0,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.NavigateBefore,
                                contentDescription = stringResource(R.string.cd_prev_step)
                            )
                        }

                        if (state.pageCount > 1) {
                            Slider(
                                value = sliderPosition,
                                onValueChange = { sliderPosition = it },
                                onValueChangeFinished = {
                                    onJumpToPage(sliderPosition.roundToInt())
                                },
                                valueRange = 0f..(state.pageCount - 1).toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = Vermilion,
                                    activeTrackColor = Vermilion
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reader_page_slider")
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        FilledTonalIconButton(
                            onClick = onStepNext,
                            enabled = state.currentPage + 1 < state.pageCount ||
                                state.currentStepIndex + 1 < state.totalStepsOnPage,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.NavigateNext,
                                contentDescription = stringResource(R.string.cd_next_step)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showReaderSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showReaderSettings = false },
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
                    text = "Volume Reading Options",
                    style = MaterialTheme.typography.titleLarge
                )

                ReadingModeSelectorBlock(
                    selectedMode = state.readingMode,
                    onSelectMode = onReadingModeChange
                )

                ComicTypeSelectorBlock(
                    selectedType = state.comicType,
                    onSelectType = onComicTypeChange
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Show Sequence Numbers", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Display detected panels & bubbles with ${state.comicType.readingDirection.arrowLabel} numbers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.showPanelGuides,
                        onCheckedChange = { onTogglePanelGuides() }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Theater Dimming", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Dim panels outside your active reading focus",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.dimOutsidePanel,
                        onCheckedChange = { onToggleDimOutside() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderQuickToggleChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = MaterialTheme.shapes.small,
        color = if (selected) Vermilion.copy(alpha = 0.22f) else InkSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) Vermilion else Color.White.copy(alpha = 0.14f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Vermilion else PaperWhite.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else PaperWhite.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
