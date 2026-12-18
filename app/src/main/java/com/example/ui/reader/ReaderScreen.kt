package com.example.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.translation.TranslationLanguage
import com.example.model.ComicType
import com.example.model.FullPageFitMode
import com.example.model.NormalizedRect
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingDirection
import com.example.model.ReadingMode
import com.example.model.ScanPreset
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.ComicTypeSelectorBlock
import com.example.ui.library.DoubleTapZoomSelectorBlock
import com.example.ui.library.FullPageFitModeSelectorBlock
import com.example.ui.library.PageTurnAnimationSelectorBlock
import com.example.ui.library.PanelSwipeActionDropdownBlock
import com.example.ui.library.PanelTransitionSelectorBlock
import com.example.ui.library.ReadingModeSelectorBlock
import com.example.ui.library.ScanEnhancementSelectorBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    pageZoomStates: Map<Int, ZoomState>? = null,
    onPageZoomStateChange: ((Int, ZoomState) -> Unit)? = null,
    onBack: () -> Unit,
    onStepNext: () -> Unit,
    onStepPrev: () -> Unit,
    onSelectBubbleStep: (Int, Boolean) -> Unit = { _, _ -> },
    onPageNext: () -> Unit = {},
    onPagePrev: () -> Unit = {},
    onJumpToPage: (Int) -> Unit,
    onReadingModeChange: (ReadingMode) -> Unit,
    onComicTypeChange: (ComicType) -> Unit,
    onToggleFullPagePeek: () -> Unit,
    onTogglePanelGuides: () -> Unit,
    onToggleDimOutside: () -> Unit,
    onToggleAutoRotateWidePanels: () -> Unit,
    onPanelSwipeActionChange: (PanelSwipeAction) -> Unit,
    onDoubleTapZoomChange: (Float) -> Unit,
    onPageTurnAnimationChange: (PageTurnAnimation) -> Unit,
    onPanelTransitionAnimatedChange: (Boolean) -> Unit,
    onEInkModeChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onAutoPageBackgroundColorChange: (Boolean) -> Unit = {},
    onAutoMarginCropChange: (Boolean) -> Unit = {},
    onScanEnhancementChange: (ScanPreset, Float) -> Unit = { _, _ -> },
    onViewportSizeChanged: (Int, Int) -> Unit = { _, _ -> },
    onRequestHighRes: () -> Unit = {},
    onSetCurrentPageAsCover: () -> Unit = {},
    onResetCoverToFirstPage: () -> Unit = {},
    onGetCachedPageThumbnail: (Int) -> Bitmap?,
    onLoadPageThumbnail: suspend (Int) -> Bitmap?,
    onGetCachedPageBitmap: (Int) -> Bitmap? = { null },
    onEnsurePageBitmapReady: (suspend (Int) -> Bitmap?)? = null,
    onVerticalVisiblePageChanged: (Int) -> Unit = {},
    onToggleGuidedMode: () -> Unit,
    onTogglePreferredGuidedMode: () -> Unit = {},
    onClearDirectionToast: () -> Unit,
    onEnterPanelEditMode: () -> Unit,
    onClosePanelEditMode: () -> Unit,
    onSelectEditPanel: (Int) -> Unit,
    onUpdateEditPanel: (Int, NormalizedRect) -> Unit,
    onAddEditPanel: (NormalizedRect) -> Unit,
    onNudgeEditPanel: (Float, Float) -> Unit,
    onScaleEditPanel: (Float) -> Unit,
    onMoveEditPanelOrder: (Int) -> Unit,
    onDeleteEditPanel: () -> Unit,
    onRedetectEditPanels: () -> Unit,
    onSaveEditedPanels: () -> Unit,
    onReaderForegroundChanged: (Boolean) -> Unit = {},
    onReadingActivity: () -> Unit = {},
    onFullPageFitModeChange: (FullPageFitMode) -> Unit = {},
    onTwoPageLandscapeEnabledChange: (Boolean) -> Unit = {},
    onDismissEndOfComicCard: () -> Unit = {},
    onOpenNextComic: (String) -> Unit = {},
    onBackToLibrary: () -> Unit = onBack,
    onOpenTranslateSheet: () -> Unit = {},
    onDismissTranslateSheet: () -> Unit = {},
    onSelectManualSourceLanguage: (TranslationLanguage?) -> Unit = {},
    onSelectTargetTranslationLanguage: (TranslationLanguage) -> Unit = {},
    onSetAutoTranslateEnabled: (Boolean) -> Unit = {},
    onAddUserIdiom: (String, String) -> Unit = { _, _ -> },
    onUpdateUserIdiom: (Long, String, String) -> Unit = { _, _, _ -> },
    onDeleteUserIdiom: (Long) -> Unit = {},
    onConfirmTranslatePage: () -> Unit = {},
    onStopTranslating: () -> Unit = {},
    onTogglePageTranslationVisibility: () -> Unit = {},
    onToggleBookmark: (Int) -> Unit = {}
) {
    BackHandler {
        when {
            state.translation.isDialogVisible -> onDismissTranslateSheet()
            state.endOfComicCard.isVisible -> onDismissEndOfComicCard()
            state.isEditingPanels -> onClosePanelEditMode()
            else -> onBack()
        }
    }

    var showHud by remember { mutableStateOf(true) }
    var showReaderSettings by remember { mutableStateOf(false) }
    var showThumbnailSelector by remember { mutableStateOf(false) }
    var showPortraitOnlyNotice by remember { mutableStateOf(false) }

    LaunchedEffect(showPortraitOnlyNotice) {
        if (showPortraitOnlyNotice) {
            delay(2400)
            showPortraitOnlyNotice = false
        }
    }

    // Automatically hide the HUD menu whenever exiting panel edit mode (Close, Save, or Back)
    var wasEditingPanels by remember { mutableStateOf(state.isEditingPanels) }
    LaunchedEffect(state.isEditingPanels) {
        if (wasEditingPanels && !state.isEditingPanels) {
            showHud = false
        }
        wasEditingPanels = state.isEditingPanels
    }

    // Show status/system bars whenever the menu or panel editor is visible; hide them when only the comic is shown
    val view = LocalView.current
    val visiblePageTranslations = remember(state.pageTranslations, state.hiddenTranslationPages) {
        state.pageTranslations.filterKeys { it !in state.hiddenTranslationPages }
    }
    val showSystemBars = showHud || state.isEditingPanels || state.errorMessage != null
    LaunchedEffect(view, showSystemBars) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showSystemBars) {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(view) {
        onDispose {
            val window = view.context.findActivity()?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Keep screen awake while reading if enabled (enabled by default)
    DisposableEffect(view, state.keepScreenOn) {
        view.keepScreenOn = state.keepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }

    // Register hardware Volume Up / Volume Down buttons:
    // - In Vertical Scroll mode: scroll down / up continuously instead of turning pages.
    // - In Full Page / Panel by Panel: call unified turnPage (Comic LTR: VolDown = +1, VolUp = -1; Manga RTL: reversed).
    val volumeController = LocalVolumeKeyController.current
    val pageTurnHandle = remember { PageTurnHandle() }
    val verticalScrollHandle = remember { VerticalScrollHandle() }
    val currentComicType by rememberUpdatedState(state.comicType)
    val currentReadingMode by rememberUpdatedState(state.readingMode)
    val currentIsEditingPanels by rememberUpdatedState(state.isEditingPanels)
    DisposableEffect(volumeController, pageTurnHandle, verticalScrollHandle) {
        volumeController.register(
            onNextPage = {
                if (!currentIsEditingPanels) {
                    if (currentReadingMode == ReadingMode.VERTICAL_SCROLL) {
                        verticalScrollHandle.scroll(1)
                    } else {
                        val dir = if (currentComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) -1 else 1
                        pageTurnHandle.turnPage(dir)
                    }
                }
            },
            onPrevPage = {
                if (!currentIsEditingPanels) {
                    if (currentReadingMode == ReadingMode.VERTICAL_SCROLL) {
                        verticalScrollHandle.scroll(-1)
                    } else {
                        val dir = if (currentComicType.readingDirection == ReadingDirection.RIGHT_TO_LEFT) 1 else -1
                        pageTurnHandle.turnPage(dir)
                    }
                }
            }
        )
        onDispose {
            volumeController.unregister()
        }
    }

    LaunchedEffect(state.directionToastMessage) {
        if (state.directionToastMessage != null) {
            delay(2200)
            onClearDirectionToast()
        }
    }

    val latestOnForegroundChanged by rememberUpdatedState(onReaderForegroundChanged)
    val latestOnReadingActivity by rememberUpdatedState(onReadingActivity)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            latestOnForegroundChanged(true)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> latestOnForegroundChanged(true)
                Lifecycle.Event.ON_PAUSE -> latestOnForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestOnForegroundChanged(false)
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val useAutoPageBg = state.autoPageBackgroundColor && !state.eInkMode
    val dominantPageColor by produceState<Color?>(
        initialValue = null,
        keys = arrayOf(
            useAutoPageBg,
            state.documentUri,
            state.currentPage,
            state.readingMode,
            state.bitmap,
            state.spreadSecondaryBitmap
        )
    ) {
        if (!useAutoPageBg) {
            value = null
            return@produceState
        }
        val primaryBmp = if (state.readingMode == ReadingMode.VERTICAL_SCROLL) {
            onGetCachedPageBitmap(state.currentPage)?.takeIf { !it.isRecycled }
                ?: onEnsurePageBitmapReady?.invoke(state.currentPage)?.takeIf { !it.isRecycled }
                ?: state.bitmap?.takeIf { !it.isRecycled }
        } else {
            state.bitmap?.takeIf { !it.isRecycled }
        }
        val secondaryBmp = if (state.readingMode != ReadingMode.VERTICAL_SCROLL && state.isTwoPageSpreadActive) {
            state.spreadSecondaryBitmap?.takeIf { !it.isRecycled }
        } else {
            null
        }
        if (primaryBmp == null) return@produceState
        val extracted = withContext(Dispatchers.Default) {
            PageDominantColorExtractor.extractPredominantColor(
                primaryBitmap = primaryBmp,
                secondaryBitmap = secondaryBmp
            )
        }
        if (extracted != null) {
            value = extracted
        }
    }
    val targetReaderBackground = if (useAutoPageBg && dominantPageColor != null) {
        dominantPageColor!!
    } else {
        colorScheme.background
    }
    val readerBackgroundColor by animateColorAsState(
        targetValue = targetReaderBackground,
        animationSpec = tween(durationMillis = if (state.eInkMode) 0 else 280),
        label = "reader_auto_page_background"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBackgroundColor)
            .testTag("reader_root_container")
            .onKeyEvent { keyEvent ->
                when (keyEvent.key) {
                    Key.VolumeDown -> {
                        if (keyEvent.type == KeyEventType.KeyDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                            volumeController.dispatchNext()
                        }
                        true
                    }
                    Key.VolumeUp -> {
                        if (keyEvent.type == KeyEventType.KeyDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                            volumeController.dispatchPrev()
                        }
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.changedToDown() }) {
                            latestOnReadingActivity()
                        }
                    }
                }
            }
    ) {
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            maxWidth > maxHeight
        LaunchedEffect(isLandscape) {
            if (!isLandscape) {
                showPortraitOnlyNotice = false
            }
        }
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
                        text = stringResource(R.string.reader_unable_open_archive),
                        style = MaterialTheme.typography.titleLarge,
                        color = colorScheme.onBackground
                    )
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onBack) {
                        Text(stringResource(R.string.reader_back_to_library))
                    }
                }
            }

            bmp != null && !bmp.isRecycled && state.isEditingPanels &&
                (state.readingMode == ReadingMode.PANEL_BY_PANEL || state.readingMode == ReadingMode.BUBBLE_ZOOM) -> {
                PanelEditorView(
                    bitmap = bmp,
                    currentPage = state.currentPage,
                    panels = state.editablePanels,
                    selectedPanelIndex = state.selectedEditPanelIndex,
                    isRedetecting = state.isRedetectingPanels,
                    isEditingBubbles = state.isEditingBubbles || state.readingMode == ReadingMode.BUBBLE_ZOOM,
                    onSelectPanel = onSelectEditPanel,
                    onUpdatePanel = onUpdateEditPanel,
                    onAddPanel = onAddEditPanel,
                    onNudgeSelected = onNudgeEditPanel,
                    onScaleSelected = onScaleEditPanel,
                    onMoveOrderSelected = onMoveEditPanelOrder,
                    onDeleteSelected = onDeleteEditPanel,
                    onRedetect = onRedetectEditPanels,
                    onSavePanels = onSaveEditedPanels,
                    onClose = onClosePanelEditMode
                )
            }

            state.readingMode == ReadingMode.VERTICAL_SCROLL && state.pageCount > 0 -> {
                VerticalScrollReaderViewport(
                    comicId = state.documentUri,
                    pageCount = state.pageCount,
                    currentPage = state.currentPage,
                    doubleTapZoomScale = state.doubleTapZoomScale,
                    eInkMode = state.eInkMode,
                    scanPreset = state.scanPreset,
                    scanContrast = state.scanContrast,
                    visiblePageTranslations = visiblePageTranslations,
                    pageZoomStates = pageZoomStates,
                    onPageZoomStateChange = onPageZoomStateChange,
                    onGetCachedPageBitmap = { idx ->
                        onGetCachedPageBitmap(idx) ?: if (idx == state.currentPage) bmp else null
                    },
                    onEnsurePageBitmapReady = onEnsurePageBitmapReady,
                    onViewportSizeChanged = onViewportSizeChanged,
                    onVisiblePageChanged = onVerticalVisiblePageChanged,
                    onToggleHud = { showHud = !showHud },
                    onUserActivity = latestOnReadingActivity,
                    verticalScrollHandle = verticalScrollHandle,
                    backgroundColor = readerBackgroundColor,
                    autoMarginCrop = state.autoMarginCrop,
                    bookmarkedPages = state.bookmarkedPages,
                    onToggleBookmark = onToggleBookmark
                )
            }

            bmp != null && !bmp.isRecycled -> {
                ReaderViewport(
                    bitmap = bmp,
                    comicId = state.documentUri,
                    currentPage = state.currentPage,
                    pageCount = state.pageCount,
                    isLoading = state.isLoading,
                    prevPageBitmap = state.adjacentPrevBitmap,
                    nextPageBitmap = state.adjacentNextBitmap,
                    analysis = state.analysis,
                    readingMode = state.readingMode,
                    comicType = state.comicType,
                    currentStepIndex = state.currentStepIndex,
                    showPanelGuides = state.showPanelGuides,
                    dimOutsidePanel = state.dimOutsidePanel,
                    autoRotateWidePanels = state.autoRotateWidePanels,
                    panelSwipeAction = state.panelSwipeAction,
                    doubleTapZoomScale = state.doubleTapZoomScale,
                    pageTurnAnimation = state.pageTurnAnimation,
                    panelTransitionAnimated = state.panelTransitionAnimated,
                    eInkMode = state.eInkMode,
                    scanPreset = state.scanPreset,
                    scanContrast = state.scanContrast,
                    sharpenedBitmap = state.sharpenedBitmap,
                    isFullPagePeek = state.isFullPagePeek,
                    fullPageFitMode = state.fullPageFitMode,
                    isTwoPageSpreadActive = state.isTwoPageSpreadActive,
                    alwaysShowInPairs = state.alwaysShowInPairs,
                    activeSpread = state.activeSpread,
                    spreadSecondaryBitmap = state.spreadSecondaryBitmap,
                    prevSpread = state.adjacentPrevSpread,
                    prevSpreadPrimaryBitmap = state.adjacentPrevSpreadPrimaryBitmap,
                    prevSpreadSecondaryBitmap = state.adjacentPrevSpreadSecondaryBitmap,
                    nextSpread = state.adjacentNextSpread,
                    nextSpreadPrimaryBitmap = state.adjacentNextSpreadPrimaryBitmap,
                    nextSpreadSecondaryBitmap = state.adjacentNextSpreadSecondaryBitmap,
                    spreadPanelSteps = state.spreadPanelSteps,
                    currentSpreadStepIndex = state.currentSpreadStepIndex,
                    accentColor = colorScheme.primary,
                    onAccentColor = colorScheme.onPrimary,
                    secondaryAccentColor = colorScheme.tertiary,
                    visiblePageTranslations = visiblePageTranslations,
                    pageTurnHandle = pageTurnHandle,
                    pageZoomStates = pageZoomStates,
                    onPageZoomStateChange = onPageZoomStateChange,
                    onEnsurePageBitmapReady = onEnsurePageBitmapReady,
                    onStepNext = onStepNext,
                    onStepPrev = onStepPrev,
                    onSelectBubbleStep = onSelectBubbleStep,
                    onPageNext = onPageNext,
                    onPagePrev = onPagePrev,
                    onViewportSizeChanged = onViewportSizeChanged,
                    onRequestHighRes = onRequestHighRes,
                    onToggleGuidedMode = onToggleGuidedMode,
                    onToggleHud = { showHud = !showHud },
                    onUserActivity = latestOnReadingActivity,
                    useAutoPageBackground = useAutoPageBg,
                    autoMarginCrop = state.autoMarginCrop,
                    bookmarkedPages = state.bookmarkedPages,
                    onToggleBookmark = onToggleBookmark
                )
            }
        }

        if (state.isLoading && bmp == null) {
            Surface(
                shape = CircleShape,
                color = colorScheme.surface.copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(
                    color = colorScheme.primary,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(28.dp)
                )
            }
        }

        val showGuidedAnalysisLoading = state.isAnalyzing &&
            (state.readingMode == ReadingMode.PANEL_BY_PANEL || state.readingMode == ReadingMode.BUBBLE_ZOOM) &&
            !state.isEditingPanels &&
            !state.isFullPagePeek &&
            bmp != null && !bmp.isRecycled

        if (showGuidedAnalysisLoading) {
            Surface(
                shape = CircleShape,
                color = colorScheme.surface.copy(alpha = 0.94f),
                contentColor = colorScheme.onSurface,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                shadowElevation = if (state.eInkMode) 0.dp else 6.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("reader_analyzing_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.reader_analyzing_loading),
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }

        // Direction / Mode confirmation pill
        AnimatedVisibility(
            visible = state.directionToastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 74.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
                shadowElevation = 6.dp
            ) {
                Text(
                    text = state.directionToastMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Top HUD matching reference reader bar with Material You dynamic colors
        AnimatedVisibility(
            visible = showHud && !state.isEditingPanels,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = colorScheme.surface.copy(alpha = 0.94f),
                contentColor = colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                tint = colorScheme.onSurface
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.reader_top_page_meta,
                                    state.currentPage + 1,
                                    stringResource(state.comicType.labelRes),
                                    state.comicType.readingDirection.arrowLabel
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Edit Panels / Edit Bubbles icon (same pencil icon, adapts to active guided mode; portrait only)
                        if ((state.readingMode == ReadingMode.PANEL_BY_PANEL || state.readingMode == ReadingMode.BUBBLE_ZOOM) &&
                            bmp != null && !bmp.isRecycled
                        ) {
                            val isBubbleMode = state.readingMode == ReadingMode.BUBBLE_ZOOM
                            val hasCustomOnPage = if (isBubbleMode) {
                                state.hasCustomBubblesOnPage
                            } else {
                                state.hasCustomPanelsOnPage
                            }
                            IconButton(
                                onClick = {
                                    if (isLandscape) {
                                        showPortraitOnlyNotice = true
                                    } else {
                                        showPortraitOnlyNotice = false
                                        onEnterPanelEditMode()
                                    }
                                },
                                modifier = Modifier.testTag("enter_panel_edit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(
                                        if (isBubbleMode) R.string.reader_quick_edit_bubbles
                                        else R.string.reader_quick_edit_panels
                                    ),
                                    tint = if (hasCustomOnPage) colorScheme.primary else colorScheme.onSurface
                                )
                            }
                        }

                        // Page Thumbnail Selector button
                        IconButton(
                            onClick = { showThumbnailSelector = true },
                            modifier = Modifier.testTag("reader_thumbnail_selector_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Dashboard,
                                contentDescription = stringResource(R.string.cd_page_thumbnails),
                                tint = colorScheme.onSurface
                            )
                        }

                        // Page Translation button (100% offline ML Kit OCR + Translate)
                        IconButton(
                            onClick = onOpenTranslateSheet,
                            modifier = Modifier.testTag("reader_translate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Translate,
                                contentDescription = stringResource(R.string.cd_translate_page),
                                tint = if (state.isTranslationVisibleOnCurrentPage ||
                                    state.translation.isTranslating ||
                                    state.translation.isDownloadingModel
                                ) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.onSurface
                                }
                            )
                        }

                        IconButton(
                            onClick = onTogglePreferredGuidedMode,
                            modifier = Modifier.testTag("toggle_bubble_zoom_guided_button")
                        ) {
                            Icon(
                                imageVector = if (state.preferBubbleZoomGuidedMode) {
                                    Icons.Filled.ChatBubble
                                } else {
                                    Icons.Outlined.ChatBubbleOutline
                                },
                                contentDescription = stringResource(
                                    if (state.preferBubbleZoomGuidedMode) {
                                        R.string.cd_bubble_zoom_toggle_on
                                    } else {
                                        R.string.cd_bubble_zoom_toggle_off
                                    }
                                ),
                                tint = if (state.preferBubbleZoomGuidedMode) colorScheme.primary else colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { showReaderSettings = true },
                            modifier = Modifier.testTag("reader_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        val activeOverlay = state.activePageOverlay
        val showTranslationProgressPill = state.translation.isTranslating || state.translation.isDownloadingModel
        val showActiveTranslationPill = !showTranslationProgressPill &&
            showHud &&
            !state.isEditingPanels &&
            activeOverlay != null

        if (showTranslationProgressPill) {
            Surface(
                shape = CircleShape,
                color = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                shadowElevation = if (state.eInkMode) 0.dp else 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .padding(top = 68.dp)
                    .testTag("reader_translate_progress_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.translation.isDownloadingModel) {
                            stringResource(
                                R.string.reader_translate_status_downloading,
                                stringResource(state.translation.effectiveSourceLanguage.labelRes),
                                stringResource(state.translation.targetLanguage.labelRes)
                            )
                        } else {
                            stringResource(R.string.reader_translate_status_translating)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else if (showActiveTranslationPill && activeOverlay != null) {
            Surface(
                onClick = onTogglePageTranslationVisibility,
                shape = CircleShape,
                color = if (state.isTranslationVisibleOnCurrentPage) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceVariant
                },
                contentColor = if (state.isTranslationVisibleOnCurrentPage) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                },
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                shadowElevation = if (state.eInkMode) 0.dp else 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .padding(top = 68.dp)
                    .heightIn(min = 48.dp)
                    .testTag("reader_translate_toggle_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.isTranslationVisibleOnCurrentPage) {
                            stringResource(
                                R.string.reader_translate_active_pill,
                                stringResource(activeOverlay.sourceLanguage.labelRes),
                                stringResource(activeOverlay.targetLanguage.labelRes)
                            )
                        } else {
                            stringResource(R.string.reader_translate_original_short)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Bottom HUD: Thumbnail Strip + "page / total • panel x/y" + Slider & Step buttons
        AnimatedVisibility(
            visible = showHud && !state.isEditingPanels && state.pageCount > 0,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val listState = rememberLazyListState()
            val isRtlManga = state.comicType == ComicType.MANGA

            LaunchedEffect(state.currentPage, showHud, state.comicType) {
                if (showHud && state.currentPage in 0 until state.pageCount) {
                    listState.animateScrollToItem(
                        index = state.currentPage,
                        scrollOffset = -180
                    )
                }
            }

            Surface(
                color = colorScheme.surface.copy(alpha = 0.95f),
                contentColor = colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                var sliderPosition by remember(state.currentPage) {
                    mutableFloatStateOf(state.currentPage.toFloat())
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Page Thumbnail Scrubber Strip
                    LazyRow(
                        state = listState,
                        reverseLayout = isRtlManga,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(82.dp)
                            .testTag("reader_thumbnail_strip")
                    ) {
                        items(count = state.pageCount, key = { it }) { pageIdx ->
                            PageThumbnailItem(
                                documentUri = state.documentUri,
                                pageIndex = pageIdx,
                                isSelected = pageIdx == state.currentPage,
                                isBookmarked = pageIdx in state.bookmarkedPages,
                                eInkMode = state.eInkMode,
                                getCachedThumbnail = onGetCachedPageThumbnail,
                                loadThumbnail = onLoadPageThumbnail,
                                onClick = { onJumpToPage(pageIdx) }
                            )
                        }
                    }

                    // Compact Status Line + Prev / Slider / Next Row
                    val compactStatus = buildCompactReaderStatus(state)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = compactStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(126.dp)
                        )

                        FilledTonalIconButton(
                            onClick = onStepPrev,
                            enabled = state.currentPage > 0 || state.currentStepIndex > 0,
                            modifier = Modifier
                                .size(40.dp)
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
                                    thumbColor = colorScheme.primary,
                                    activeTrackColor = colorScheme.primary,
                                    inactiveTrackColor = colorScheme.surfaceVariant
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
                            enabled = state.pageCount > 0,
                            modifier = Modifier
                                .size(40.dp)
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

        val portraitOnlyNoticeModifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
        val portraitOnlyNoticeContent: @Composable () -> Unit = {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
                shadowElevation = if (state.eInkMode) 0.dp else 6.dp,
                border = if (state.eInkMode) BorderStroke(1.dp, colorScheme.outline) else null,
                modifier = Modifier
                    .semantics(mergeDescendants = true) {}
                    .testTag("reader_portrait_only_notice")
            ) {
                Text(
                    text = stringResource(
                        if (state.readingMode == ReadingMode.BUBBLE_ZOOM) {
                            R.string.reader_edit_bubbles_portrait_only
                        } else {
                            R.string.reader_edit_panels_portrait_only
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.inverseOnSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
        if (state.eInkMode) {
            if (showPortraitOnlyNotice) {
                Box(modifier = portraitOnlyNoticeModifier) {
                    portraitOnlyNoticeContent()
                }
            }
        } else {
            AnimatedVisibility(
                visible = showPortraitOnlyNotice,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = portraitOnlyNoticeModifier
            ) {
                portraitOnlyNoticeContent()
            }
        }

        // Item 6: End-of-comic next-issue overlay card (shown only when attempting to advance past last page/panel)
        EndOfComicOverlayCard(
            cardState = state.endOfComicCard,
            eInkMode = state.eInkMode,
            onReadNext = onOpenNextComic,
            onBackToLibrary = onBackToLibrary,
            onDismiss = onDismissEndOfComicCard,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (showReaderSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showReaderSettings = false },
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
                Text(
                    text = stringResource(R.string.reader_volume_options_title),
                    style = MaterialTheme.typography.titleLarge
                )

                ReadingModeSelectorBlock(
                    selectedMode = state.readingMode,
                    onSelectMode = onReadingModeChange
                )

                FullPageFitModeSelectorBlock(
                    selectedMode = state.fullPageFitMode,
                    onSelectMode = onFullPageFitModeChange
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
                        Text(
                            text = stringResource(R.string.reader_two_page_landscape_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.reader_two_page_landscape_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.twoPageLandscapeEnabled,
                        onCheckedChange = onTwoPageLandscapeEnabledChange,
                        modifier = Modifier.testTag("setting_two_page_landscape")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ScanEnhancementSelectorBlock(
                    selectedPreset = state.scanPreset,
                    contrast = state.scanContrast,
                    onSelectPreset = { onScanEnhancementChange(it, state.scanContrast) },
                    onContrastChange = { onScanEnhancementChange(state.scanPreset, it) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                DoubleTapZoomSelectorBlock(
                    selectedZoom = state.doubleTapZoomScale,
                    onSelectZoom = onDoubleTapZoomChange
                )

                PageTurnAnimationSelectorBlock(
                    selectedAnimation = state.pageTurnAnimation,
                    onSelectAnimation = onPageTurnAnimationChange
                )

                PanelTransitionSelectorBlock(
                    animated = state.panelTransitionAnimated,
                    onSelectAnimated = onPanelTransitionAnimatedChange
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.reader_show_sequence_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(
                                R.string.reader_show_sequence_subtitle,
                                state.comicType.readingDirection.arrowLabel
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.showPanelGuides,
                        onCheckedChange = { onTogglePanelGuides() }
                    )
                }

                if (state.readingMode == ReadingMode.PANEL_BY_PANEL || state.readingMode == ReadingMode.BUBBLE_ZOOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = stringResource(R.string.reader_full_page_peek_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = stringResource(R.string.reader_full_page_peek_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.isFullPagePeek,
                            onCheckedChange = { onToggleFullPagePeek() },
                            modifier = Modifier.testTag("setting_full_page_peek")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.reader_theater_dimming_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.reader_theater_dimming_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.dimOutsidePanel,
                        onCheckedChange = { onToggleDimOutside() }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.prefs_auto_rotate_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.prefs_auto_rotate_subtitle_full),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoRotateWidePanels,
                        onCheckedChange = { onToggleAutoRotateWidePanels() },
                        modifier = Modifier.testTag("setting_auto_rotate_wide_panels")
                    )
                }

                PanelSwipeActionDropdownBlock(
                    selectedAction = state.panelSwipeAction,
                    onSelectAction = onPanelSwipeActionChange
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.prefs_auto_page_bg_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.prefs_auto_page_bg_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoPageBackgroundColor,
                        onCheckedChange = { onAutoPageBackgroundColorChange(it) },
                        modifier = Modifier.testTag("setting_auto_page_background")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.prefs_auto_margin_crop_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.prefs_auto_margin_crop_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoMarginCrop,
                        onCheckedChange = { onAutoMarginCropChange(it) },
                        modifier = Modifier.testTag("setting_auto_margin_crop")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.prefs_eink_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.prefs_eink_subtitle_full),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.eInkMode,
                        onCheckedChange = { onEInkModeChange(it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.prefs_keep_screen_on_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.prefs_keep_screen_on_subtitle_full),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.keepScreenOn,
                        onCheckedChange = { onKeepScreenOnChange(it) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.reader_quick_cover_section),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (state.hasCustomCover) {
                                        stringResource(R.string.reader_cover_custom_desc)
                                    } else {
                                        stringResource(R.string.reader_cover_default_desc)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onSetCurrentPageAsCover()
                                showReaderSettings = false
                            },
                            enabled = state.bitmap.let { it != null && !it.isRecycled } && !state.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("sheet_set_cover_button")
                        ) {
                            Text(stringResource(R.string.reader_cover_set_page_btn, state.currentPage + 1))
                        }

                        if (state.hasCustomCover) {
                            OutlinedButton(
                                onClick = {
                                    onResetCoverToFirstPage()
                                    showReaderSettings = false
                                },
                                enabled = !state.isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("sheet_reset_cover_button")
                            ) {
                                Text(stringResource(R.string.reader_cover_restore_btn))
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showThumbnailSelector) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showThumbnailSelector = false },
            sheetState = sheetState,
            containerColor = colorScheme.surface
        ) {
            ProvideAppLocale {
                var jumpInput by remember { mutableStateOf("") }
                var jumpError by remember { mutableStateOf(false) }
                val safePageCount = state.pageCount.coerceAtLeast(1)
                val targetScrollPage = state.currentPage.coerceIn(0, safePageCount - 1)
                val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = targetScrollPage)
                LaunchedEffect(showThumbnailSelector, targetScrollPage, state.pageCount) {
                    if (showThumbnailSelector && state.pageCount > 0) {
                        gridState.scrollToItem(targetScrollPage)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.reader_page_selector_title, state.pageCount),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showThumbnailSelector = false }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = jumpInput,
                            onValueChange = {
                                jumpInput = it
                                jumpError = false
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.reader_jump_label, state.pageCount),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium,
                            isError = jumpError,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val p = jumpInput.trim().toIntOrNull()
                                    if (p != null && p in 1..state.pageCount) {
                                        jumpError = false
                                        showThumbnailSelector = false
                                        jumpInput = ""
                                        onJumpToPage(p - 1)
                                    } else {
                                        jumpError = true
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("reader_selector_jump_input")
                        )
                        Button(
                            onClick = {
                                val p = jumpInput.trim().toIntOrNull()
                                if (p != null && p in 1..state.pageCount) {
                                    jumpError = false
                                    showThumbnailSelector = false
                                    jumpInput = ""
                                    onJumpToPage(p - 1)
                                } else {
                                    jumpError = true
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reader_selector_jump_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_go),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (jumpError) {
                        Text(
                            text = stringResource(R.string.reader_jump_invalid, state.pageCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.error
                        )
                    }

                    if (state.bookmarks.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.reader_page_selector_bookmarks, state.bookmarks.size),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reader_selector_bookmarks_row")
                            ) {
                                items(state.bookmarks.size, key = { idx -> state.bookmarks[idx].pageIndex }) { idx ->
                                    val bm = state.bookmarks[idx]
                                    val bmPageIdx = bm.pageIndex
                                    val isCurrentBm = bmPageIdx == state.currentPage
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier
                                            .width(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                onJumpToPage(bmPageIdx)
                                                showThumbnailSelector = false
                                            }
                                            .testTag("reader_selector_bookmark_$bmPageIdx")
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colorScheme.surfaceVariant,
                                            border = if (isCurrentBm) {
                                                BorderStroke(2.dp, colorScheme.primary)
                                            } else {
                                                BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f))
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.70f)
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                var bmThumb by remember(state.documentUri, bmPageIdx) {
                                                    mutableStateOf(onGetCachedPageThumbnail(bmPageIdx))
                                                }
                                                LaunchedEffect(state.documentUri, bmPageIdx) {
                                                    if (bmThumb == null || bmThumb?.isRecycled == true) {
                                                        bmThumb = onLoadPageThumbnail(bmPageIdx)
                                                    }
                                                }
                                                val bmp = bmThumb
                                                if (bmp != null && !bmp.isRecycled) {
                                                    Image(
                                                        bitmap = remember(bmp) { bmp.asImageBitmap() },
                                                        contentDescription = stringResource(R.string.cd_bookmark_page, bmPageIdx + 1),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    drawCompactCornerBookmarkBadge(
                                                        cardSize = size,
                                                        accentColor = colorScheme.primary,
                                                        cutoutBackgroundColor = colorScheme.surface,
                                                        eInkMode = state.eInkMode
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${bmPageIdx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCurrentBm) colorScheme.primary else colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (state.bookmarks.isNotEmpty()) 290.dp else 370.dp)
                    ) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(4),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("reader_selector_page_grid")
                        ) {
                            items(count = state.pageCount, key = { it }) { pageIdx ->
                                val isCurrent = pageIdx == state.currentPage
                                val isBookmarked = pageIdx in state.bookmarkedPages
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant,
                                    border = if (isCurrent) {
                                        BorderStroke(2.dp, colorScheme.primary)
                                    } else {
                                        BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    },
                                    modifier = Modifier
                                        .aspectRatio(0.72f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onJumpToPage(pageIdx)
                                            showThumbnailSelector = false
                                        }
                                        .testTag("reader_selector_page_$pageIdx")
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        var thumbBitmap by remember(state.documentUri, pageIdx) {
                                            mutableStateOf(onGetCachedPageThumbnail(pageIdx))
                                        }
                                        LaunchedEffect(state.documentUri, pageIdx) {
                                            if (thumbBitmap == null || thumbBitmap?.isRecycled == true) {
                                                thumbBitmap = onLoadPageThumbnail(pageIdx)
                                            }
                                        }
                                        val bmp = thumbBitmap
                                        if (bmp != null && !bmp.isRecycled) {
                                            Image(
                                                bitmap = remember(bmp) { bmp.asImageBitmap() },
                                                contentDescription = stringResource(R.string.cd_page_number, pageIdx + 1),
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }

                                        if (isBookmarked) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                drawCompactCornerBookmarkBadge(
                                                    cardSize = size,
                                                    accentColor = colorScheme.primary,
                                                    cutoutBackgroundColor = colorScheme.surface,
                                                    eInkMode = state.eInkMode
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .background(Color.Black.copy(alpha = 0.75f))
                                                .padding(vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${pageIdx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCurrent) colorScheme.primaryContainer else Color.White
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
    }

    if (state.translation.isDialogVisible) {
        ReaderTranslationSheet(
            translationState = state.translation,
            hasOverlayOnCurrentPage = state.activePageOverlay != null,
            isOverlayVisibleOnCurrentPage = state.isTranslationVisibleOnCurrentPage,
            hasAnyTranslatedPages = state.pageTranslations.isNotEmpty(),
            userIdioms = state.userIdiomsForCurrentPair,
            onDismiss = onDismissTranslateSheet,
            onSelectManualSource = onSelectManualSourceLanguage,
            onSelectTargetLanguage = onSelectTargetTranslationLanguage,
            onSetAutoTranslateEnabled = onSetAutoTranslateEnabled,
            onAddUserIdiom = onAddUserIdiom,
            onUpdateUserIdiom = onUpdateUserIdiom,
            onDeleteUserIdiom = onDeleteUserIdiom,
            onConfirmTranslate = onConfirmTranslatePage,
            onStopTranslating = onStopTranslating,
            onToggleOverlayVisibility = onTogglePageTranslationVisibility
        )
    }
}

@Composable
private fun PageThumbnailItem(
    documentUri: String,
    pageIndex: Int,
    isSelected: Boolean,
    isBookmarked: Boolean = false,
    eInkMode: Boolean = false,
    getCachedThumbnail: (Int) -> Bitmap?,
    loadThumbnail: suspend (Int) -> Bitmap?,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var thumbBitmap by remember(documentUri, pageIndex) {
        mutableStateOf(getCachedThumbnail(pageIndex))
    }

    LaunchedEffect(documentUri, pageIndex) {
        if (thumbBitmap == null || thumbBitmap?.isRecycled == true) {
            thumbBitmap = loadThumbnail(pageIndex)
        }
    }

    val itemWidth = if (isSelected) 54.dp else 48.dp
    val itemHeight = if (isSelected) 78.dp else 70.dp

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surfaceVariant,
        border = if (isSelected) {
            BorderStroke(2.dp, colorScheme.primary)
        } else {
            BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = Modifier
            .size(width = itemWidth, height = itemHeight)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = thumbBitmap
            if (bmp != null && !bmp.isRecycled) {
                val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.cd_page_number, pageIndex + 1),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isBookmarked) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCompactCornerBookmarkBadge(
                        cardSize = size,
                        accentColor = colorScheme.primary,
                        cutoutBackgroundColor = colorScheme.surface,
                        eInkMode = eInkMode
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            Text(
                text = "${pageIndex + 1}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) colorScheme.primary else Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
            )
        }
    }
}

@Composable
private fun buildCompactReaderStatus(state: ReaderUiState): String {
    val total = state.pageCount.coerceAtLeast(1)
    val spreadPages = if (state.isTwoPageSpreadActive) {
        state.activeSpread?.readingOrderPages.orEmpty()
    } else {
        emptyList()
    }
    val pagePart = if (spreadPages.size == 2) {
        "${spreadPages.first() + 1}-${spreadPages.last() + 1} / $total"
    } else {
        "${state.currentPage + 1} / $total"
    }
    return when (state.readingMode) {
        ReadingMode.FULL_PAGE -> stringResource(R.string.reader_status_full, pagePart)
        ReadingMode.VERTICAL_SCROLL -> stringResource(R.string.reader_status_vertical, pagePart)
        ReadingMode.PANEL_BY_PANEL -> {
            val pStep = state.analysis?.panelSteps?.getOrNull(state.currentStepIndex)
            val panelCount = state.analysis?.panels?.size ?: 1
            if (pStep == null || pStep.isFullPageOverview) {
                stringResource(R.string.reader_status_full, pagePart)
            } else {
                stringResource(R.string.reader_status_panel, pagePart, (pStep.panelIndex ?: 0) + 1, panelCount)
            }
        }
        ReadingMode.BUBBLE_ZOOM -> {
            val bStep = state.analysis?.bubbleSteps?.getOrNull(state.currentStepIndex)
            val bubbleCount = state.analysis?.bubbles?.size ?: 0
            if (bStep == null || bStep.isFullPageOverview || bubbleCount == 0) {
                stringResource(R.string.reader_status_full, pagePart)
            } else {
                stringResource(R.string.reader_status_bubble, pagePart, (bStep.panelIndex ?: 0) + 1, bubbleCount)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
