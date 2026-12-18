package com.example.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SendToMobile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import com.example.data.remote.ComicVineIssueSearchResult
import com.example.model.ExploreSource
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesSummary
import com.example.ui.dialogs.CatalogMangaUpdatesApplyMode
import com.example.ui.dialogs.RelinkMissingFileDialog
import com.example.ui.dialogs.SingleComicLinkDialog
import com.example.ui.dialogs.UnifiedCatalogIdentifyDialogs
import com.example.ui.explore.GuideImportOption
import com.example.ui.reader.drawCompactCornerBookmarkBadge
import java.io.File

@Composable
fun ComicDetailScreen(
    state: ComicDetailUiState,
    onBack: () -> Unit,
    onRead: (documentUri: String) -> Unit,
    onOpenLinkDialog: () -> Unit,
    onCloseLinkDialog: () -> Unit,
    onSelectGuideForLink: (Long) -> Unit,
    onConfirmSingleLink: (Long, Long) -> Unit,
    onUnlinkComic: () -> Unit,
    onOpenRelinkDialog: () -> Unit,
    onCloseRelinkDialog: () -> Unit,
    onConfirmRelink: (String) -> Unit,
    onClearStatus: () -> Unit,
    onSendToOtherDevice: (() -> Unit)? = null,
    onOpenComicVineSearch: () -> Unit = {},
    onDismissMissingApiKeyDialog: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onComicVineTitleQueryChange: (String) -> Unit = {},
    onComicVineIssueQueryChange: (String) -> Unit = {},
    onSearchComicVine: () -> Unit = {},
    onCloseComicVineSearchDialog: () -> Unit = {},
    onSelectComicVineResult: (ComicVineIssueSearchResult) -> Unit = {},
    onConfirmComicVineGuideOption: (GuideImportOption) -> Unit = {},
    onDismissComicVineGuideChoiceDialog: () -> Unit = {},
    onOpenCatalogIdentify: (() -> Unit)? = null,
    onCatalogSourceChange: (ExploreSource) -> Unit = {},
    onCatalogTitleQueryChange: (String) -> Unit = {},
    onCatalogIssueQueryChange: (String) -> Unit = {},
    onCatalogSearch: () -> Unit = {},
    onCatalogSelectCvIssue: (ComicVineIssueSearchResult) -> Unit = {},
    onCatalogSelectSeries: (RemoteSeriesSummary) -> Unit = {},
    onCatalogChooseMuMode: (CatalogMangaUpdatesApplyMode) -> Unit = {},
    onCatalogChapterFilterChange: (String) -> Unit = {},
    onCatalogSelectMuChapter: (RemoteIssueItem) -> Unit = {},
    onCatalogConfirmMatches: (Map<String, String>) -> Unit = {},
    onCatalogConfirmGuideOption: (GuideImportOption) -> Unit = {},
    onCatalogBackStep: () -> Unit = {},
    onDismissCatalogIdentify: () -> Unit = {},
    onRateComic: (Int) -> Unit = {},
    onOpenBookmark: (documentUri: String, pageIndex: Int) -> Unit = { _, _ -> }
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    val eInk = state.eInkMode
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearStatus()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = if (eInk) eInkPaper else colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("comic_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = if (eInk) eInkInk else colorScheme.onBackground
                    )
                }

                Text(
                    text = stringResource(R.string.detail_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (eInk) eInkInk else colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )

                if (state.isLinked && state.documentUri != null) {
                    IconButton(
                        onClick = onUnlinkComic,
                        modifier = Modifier.testTag("comic_detail_unlink_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LinkOff,
                            contentDescription = stringResource(R.string.detail_action_unlink_guide),
                            tint = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!state.isLinked && state.documentUri != null) {
                    IconButton(
                        onClick = onOpenLinkDialog,
                        modifier = Modifier.testTag("comic_detail_link_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = stringResource(R.string.detail_action_link_guide),
                            tint = if (eInk) eInkInk else colorScheme.primary
                        )
                    }
                }
            }

            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.testTag("comic_detail_loading"))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Cover at the top, large and centered
                    val prefersRemoteCover = !state.hasCustomCover && !state.remoteCoverUrl.isNullOrBlank()
                    var remoteCoverLoadError by remember(state.remoteCoverUrl) { mutableStateOf(false) }
                    val showRemoteCover = prefersRemoteCover && !remoteCoverLoadError
                    val hasCover = showRemoteCover || !state.localCoverPath.isNullOrBlank() || (!state.remoteCoverUrl.isNullOrBlank() && !remoteCoverLoadError)
                    val coverModifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth(0.65f)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(12.dp))
                        .shadow(elevation = if (eInk) 0.dp else 4.dp, shape = RoundedCornerShape(12.dp))

                    if (hasCover) {
                        val imageModel: Any? = when {
                            showRemoteCover -> state.remoteCoverUrl
                            !state.localCoverPath.isNullOrBlank() -> File(state.localCoverPath)
                            !remoteCoverLoadError -> state.remoteCoverUrl
                            else -> null
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.outlineVariant),
                            modifier = coverModifier.testTag("comic_detail_cover")
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(imageModel)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = state.title ?: state.fileName ?: stringResource(R.string.detail_cover_fallback_cd),
                                contentScale = ContentScale.Crop,
                                onError = {
                                    if (imageModel is String) {
                                        remoteCoverLoadError = true
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (eInk) eInkPaper else colorScheme.surfaceVariant,
                            border = BorderStroke(1.5.dp, if (eInk) eInkInk else colorScheme.outline),
                            modifier = coverModifier.testTag("comic_detail_cover_placeholder")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BrokenImage,
                                        contentDescription = null,
                                        tint = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = state.fileName ?: stringResource(R.string.detail_file_no_cover),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    // Centered 5-star rating row between cover and Read button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("comic_detail_rating_section")
                    ) {
                        val goldStarColor = if (isDark) Color(0xFFFFC107) else Color(0xFFF5A623)
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("comic_detail_rating_stars")
                        ) {
                            for (star in 1..5) {
                                val isFilled = star <= state.rating
                                IconButton(
                                    onClick = { onRateComic(star) },
                                    modifier = Modifier.testTag("comic_detail_star_$star")
                                ) {
                                    Icon(
                                        imageVector = if (isFilled) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                        contentDescription = stringResource(R.string.detail_rate_star_cd, star),
                                        tint = if (isFilled) {
                                            if (eInk) eInkInk else goldStarColor
                                        } else {
                                            if (eInk) eInkInk.copy(alpha = 0.45f) else colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.detail_your_rating, state.rating),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("comic_detail_rating_label")
                        )
                    }

                    // Botón "Leer" justo abajo de la portada
                    Button(
                        onClick = {
                            val uri = state.documentUri
                            if (!uri.isNullOrBlank() && state.canRead) {
                                onRead(uri)
                            }
                        },
                        enabled = state.canRead,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("comic_detail_read_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_read),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.canRead && !state.documentUri.isNullOrBlank() && onSendToOtherDevice != null) {
                        OutlinedButton(
                            onClick = onSendToOtherDevice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("comic_detail_send_device_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SendToMobile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.detail_action_send_nearby))
                        }
                    }

                    // Warning if file missing
                    if (state.isFileMissing) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("comic_detail_file_missing_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = stringResource(R.string.guides_step_file_missing),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Button(
                                    onClick = onOpenRelinkDialog,
                                    modifier = Modifier.testTag("comic_detail_relink_button")
                                ) {
                                    Text(stringResource(R.string.guides_step_relink))
                                }
                            }
                        }
                    }

                    // If this is a remote Collection/Guide comic not yet linked to a local file
                    if (!state.canRead && !state.isFileMissing && (state.guideStepId != null || state.collectionComicId != null)) {
                        OutlinedButton(
                            onClick = onOpenRelinkDialog,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("comic_detail_link_local_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.detail_link_local_file))
                        }
                    }

                    if (state.bookmarks.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("comic_detail_bookmarks_section"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.detail_section_bookmarks),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (eInk) eInkInk else colorScheme.onBackground
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("comic_detail_bookmarks_row")
                            ) {
                                items(state.bookmarks, key = { it.pageIndex }) { bookmark ->
                                    val canOpenBookmark = state.canRead && !state.documentUri.isNullOrBlank()
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .width(72.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = canOpenBookmark) {
                                                val uri = state.documentUri
                                                if (!uri.isNullOrBlank() && state.canRead) {
                                                    onOpenBookmark(uri, bookmark.pageIndex)
                                                }
                                            }
                                            .testTag("comic_detail_bookmark_item_${bookmark.pageIndex}")
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (eInk) eInkPaper else colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.dp,
                                                if (eInk) eInkInk else colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.68f)
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                val thumbFile = bookmark.thumbnailPath
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?.let { File(it) }
                                                    ?.takeIf { it.exists() }
                                                if (thumbFile != null) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(thumbFile)
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = stringResource(
                                                            R.string.cd_bookmark_page,
                                                            bookmark.pageIndex + 1
                                                        ),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                                                            contentDescription = stringResource(
                                                                R.string.cd_bookmark_page,
                                                                bookmark.pageIndex + 1
                                                            ),
                                                            tint = if (eInk) eInkInk else colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                    }
                                                }
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    drawCompactCornerBookmarkBadge(
                                                        cardSize = size,
                                                        accentColor = colorScheme.primary,
                                                        cutoutBackgroundColor = if (eInk) eInkPaper else colorScheme.background,
                                                        eInkMode = eInk
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${bookmark.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (eInk) eInkInk else colorScheme.onBackground,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("comic_detail_bookmark_page_${bookmark.pageIndex}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = if (eInk) eInkInk.copy(alpha = 0.3f) else colorScheme.outlineVariant)

                    // METADATA SECTION
                    if (state.isLinked) {
                        // "Si el cómic está linkeado a Comic Vine, muestra abajo del botón Leer su sinopsis,
                        // junto con su título, número, serie, editorial, año, fecha y descripción."
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("comic_detail_linked_info"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!state.title.isNullOrBlank()) {
                                Text(
                                    text = state.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (eInk) eInkInk else colorScheme.onBackground
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val sourceBadgeText = when {
                                    state.linkSource.equals(ExploreSource.COMIC_VINE.name, ignoreCase = true) ->
                                        stringResource(R.string.detail_source_badge_comic_vine)
                                    state.linkSource.equals(ExploreSource.MANGA_UPDATES.name, ignoreCase = true) ->
                                        stringResource(R.string.detail_source_badge_manga_updates)
                                    else -> null
                                }
                                if (!sourceBadgeText.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (eInk) eInkPaper else colorScheme.secondaryContainer,
                                        border = BorderStroke(
                                            1.dp,
                                            if (eInk) eInkInk else colorScheme.secondary.copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier.testTag("comic_detail_source_badge")
                                    ) {
                                        Text(
                                            text = sourceBadgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (eInk) eInkInk else colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (!state.issueNumber.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (eInk) eInkPaper else colorScheme.primaryContainer,
                                        border = BorderStroke(1.dp, if (eInk) eInkInk else colorScheme.primary)
                                    ) {
                                        Text(
                                            text = "#${state.issueNumber}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (eInk) eInkInk else colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (!state.seriesName.isNullOrBlank()) {
                                    Text(
                                        text = state.seriesName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            val publisherLabel = stringResource(R.string.detail_label_publisher)
                            val yearLabel = stringResource(R.string.detail_label_year)
                            val releaseDateLabel = stringResource(R.string.detail_label_release_date)
                            val metaItems = buildList {
                                if (!state.publisher.isNullOrBlank()) add(publisherLabel to state.publisher)
                                if (!state.year.isNullOrBlank()) add(yearLabel to state.year)
                                if (!state.releaseDate.isNullOrBlank()) add(releaseDateLabel to state.releaseDate)
                            }
                            if (metaItems.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (eInk) eInkInk.copy(alpha = 0.6f) else colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        metaItems.forEach { (label, value) ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "$label:",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = value,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (eInk) eInkInk else colorScheme.onBackground,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (!state.description.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (eInk) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (eInk) eInkInk else colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("comic_detail_synopsis")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.detail_section_synopsis),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (eInk) eInkInk else colorScheme.primary
                                        )
                                        Text(
                                            text = state.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (eInk) eInkInk else colorScheme.onBackground,
                                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
                                        )
                                    }
                                }
                            } else if (state.isFetchingRemoteSynopsis) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.detail_loading_synopsis),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (eInk) eInkInk else colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!state.fileName.isNullOrBlank()) {
                                Text(
                                    text = stringResource(R.string.detail_file_prefix, state.fileName),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (eInk) eInkInk.copy(alpha = 0.7f) else colorScheme.outline
                                )
                            }

                            val openIdentifyAction = {
                                onOpenCatalogIdentify?.invoke() ?: onOpenComicVineSearch()
                            }
                            val hasMangaUpdatesInfo = state.linkSource.equals(
                                ExploreSource.MANGA_UPDATES.name,
                                ignoreCase = true
                            )
                            if (!state.hasComicVineInfo && !hasMangaUpdatesInfo && state.documentUri != null) {
                                OutlinedButton(
                                    onClick = openIdentifyAction,
                                    enabled = !state.isSavingComicVineLink,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("comic_detail_search_comic_vine_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.detail_search_catalog))
                                }
                            } else if (state.documentUri != null && (state.hasComicVineInfo || hasMangaUpdatesInfo)) {
                                OutlinedButton(
                                    onClick = openIdentifyAction,
                                    enabled = !state.isSavingComicVineLink,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("comic_detail_reidentify_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.detail_reidentify_catalog))
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("comic_detail_unlinked_info"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = state.fileName ?: stringResource(R.string.detail_local_file_fallback),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (eInk) eInkInk else colorScheme.onBackground
                            )

                            if (state.documentUri != null) {
                                OutlinedButton(
                                    onClick = onOpenLinkDialog,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("comic_detail_link_prompt_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.detail_link_to_reading_guide))
                                }

                                if (!state.hasComicVineInfo) {
                                    OutlinedButton(
                                        onClick = { onOpenCatalogIdentify?.invoke() ?: onOpenComicVineSearch() },
                                        enabled = !state.isSavingComicVineLink,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("comic_detail_search_comic_vine_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.detail_search_catalog))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (state.showLinkDialog) {
        SingleComicLinkDialog(
            comicTitle = state.title ?: state.fileName ?: stringResource(R.string.collection_comic_fallback),
            guides = state.availableGuides,
            stepsForSelectedGuide = state.stepsForSelectedGuide,
            selectedGuideId = state.selectedGuideIdForLink,
            onSelectGuide = onSelectGuideForLink,
            onDismiss = onCloseLinkDialog,
            onConfirmLink = onConfirmSingleLink
        )
    }

    if (state.showRelinkDialog) {
        RelinkMissingFileDialog(
            stepTitle = state.title ?: state.fileName ?: stringResource(R.string.detail_step_fallback),
            availableBooks = state.availableLibraryBooks,
            onDismiss = onCloseRelinkDialog,
            onConfirmRelink = onConfirmRelink
        )
    }

    if (state.showMissingApiKeyDialog) {
        ComicDetailMissingApiKeyDialog(
            onOpenSettings = onOpenSettings,
            onDismiss = onDismissMissingApiKeyDialog
        )
    }

    if (state.showComicVineSearchDialog) {
        ComicDetailComicVineSearchDialog(
            titleQuery = state.cvSearchTitleQuery,
            issueQuery = state.cvSearchIssueQuery,
            isSearching = state.isSearchingComicVine,
            hasSearched = state.cvHasSearched,
            errorMessage = state.cvSearchError,
            results = state.cvSearchResults,
            eInkMode = eInk,
            onTitleQueryChange = onComicVineTitleQueryChange,
            onIssueQueryChange = onComicVineIssueQueryChange,
            onSearch = onSearchComicVine,
            onSelectResult = onSelectComicVineResult,
            onDismiss = onCloseComicVineSearchDialog
        )
    }

    val pendingCvResult = state.pendingComicVineResult
    if (state.showComicVineGuideChoiceDialog && pendingCvResult != null) {
        ComicDetailGuideChoiceDialog(
            result = pendingCvResult,
            existingGuides = state.availableGuides,
            eInkMode = eInk,
            onConfirm = onConfirmComicVineGuideOption,
            onDismiss = onDismissComicVineGuideChoiceDialog
        )
    }

    UnifiedCatalogIdentifyDialogs(
        state = state.catalogIdentifyState,
        eInkMode = eInk,
        onSourceChange = onCatalogSourceChange,
        onTitleQueryChange = onCatalogTitleQueryChange,
        onIssueQueryChange = onCatalogIssueQueryChange,
        onSearch = onCatalogSearch,
        onSelectCvIssue = onCatalogSelectCvIssue,
        onSelectSeries = onCatalogSelectSeries,
        onChooseMangaUpdatesMode = onCatalogChooseMuMode,
        onChapterFilterQueryChange = onCatalogChapterFilterChange,
        onSelectMuChapter = onCatalogSelectMuChapter,
        onConfirmMatches = onCatalogConfirmMatches,
        onConfirmGuideOption = onCatalogConfirmGuideOption,
        onBackStep = onCatalogBackStep,
        onOpenSettings = onOpenSettings,
        onDismiss = onDismissCatalogIdentify
    )
}
