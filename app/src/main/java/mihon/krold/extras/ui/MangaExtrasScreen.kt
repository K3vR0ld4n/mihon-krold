package mihon.krold.extras.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Share
import mihon.krold.extras.model.CoverLocaleFilter
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasFilterState
import mihon.krold.extras.model.PinterestQueryFocus
import mihon.krold.extras.model.RatingBadgeTone
import mihon.krold.extras.resolver.TitleCleaner
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun MangaExtrasScreen(mangaId: Long) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current

    val viewModel = assistedMetroViewModel<MangaExtrasViewModel, MangaExtrasViewModel.Factory> {
        create(mangaId = mangaId)
    }

    val state by viewModel.state.collectAsState()
    var showWebMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.mangaMissing) {
        if (state.mangaMissing) {
            navigator.pop()
        }
    }

    if (state.manga == null) {
        LoadingScreen()
        return
    }

    val visibleTabs = state.visibleTabs
    val selectedTabIndex = visibleTabs.indexOf(state.selectedTab).coerceAtLeast(0)
    val activeTabState = state.tabs[state.selectedTab] ?: MangaExtrasViewModel.TabState()

    val hideThresholdPx = with(LocalDensity.current) { 36.dp.toPx() }
    val showThresholdPx = with(LocalDensity.current) { 20.dp.toPx() }
    var showSubHeader by remember { mutableStateOf(true) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(state.selectedTab) {
        showSubHeader = true
        gridState.scrollToItem(0)
    }

    LaunchedEffect(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) {
        if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
            showSubHeader = true
        }
    }

    val subHeaderScrollConnection = remember(hideThresholdPx, showThresholdPx) {
        var accumulated = 0f
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val dy = consumed.y
                if (dy == 0f) return Offset.Zero
                if ((dy < 0f && accumulated > 0f) || (dy > 0f && accumulated < 0f)) {
                    accumulated = 0f
                }
                accumulated += dy
                if (accumulated <= -hideThresholdPx) {
                    showSubHeader = false
                    accumulated = 0f
                } else if (accumulated >= showThresholdPx) {
                    showSubHeader = true
                    accumulated = 0f
                }
                return Offset.Zero
            }
        }
    }

    BackHandler(enabled = state.isSelectionMode) {
        viewModel.clearSelection()
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.krold_extras_title),
                subtitle = state.manga?.title,
                navigateUp = navigator::pop,
                actionModeCounter = state.selectedIds.size,
                onCancelActionMode = viewModel::clearSelection,
                actionModeActions = {
                    AppBarActions(
                        actions = listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_select_all),
                                icon = MaterialSymbols.Rounded.SelectAll,
                                onClick = viewModel::selectAllInActiveTab,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_select_inverse),
                                icon = MaterialSymbols.Rounded.FlipToBack,
                                onClick = viewModel::invertSelectionInActiveTab,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.action_share),
                                icon = MaterialSymbols.Rounded.Share,
                                onClick = { viewModel.shareSelectedImages(context) },
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.action_save),
                                icon = MaterialSymbols.Rounded.Download,
                                onClick = { viewModel.saveSelectedImages(context) },
                            ),
                        ),
                    )
                },
                actions = {
                    AppBarActions(
                        actions = listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_manual_search),
                                icon = MaterialSymbols.Rounded.Search,
                                onClick = viewModel::openManualSearch,
                            ),
                        ),
                    )
                    Box {
                        IconButton(onClick = { showWebMenu = true }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Public,
                                contentDescription = stringResource(MR.strings.krold_extras_web_menu),
                            )
                        }
                        DropdownMenu(
                            expanded = showWebMenu,
                            onDismissRequest = { showWebMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(MR.strings.krold_extras_web_google_images)) },
                                onClick = {
                                    showWebMenu = false
                                    context.openInBrowser(viewModel.googleImagesSearchUrl())
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(MR.strings.krold_extras_web_pinterest)) },
                                onClick = {
                                    showWebMenu = false
                                    context.openInBrowser(viewModel.pinterestSearchUrl())
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(MR.strings.krold_extras_comic_natalie)) },
                                onClick = {
                                    showWebMenu = false
                                    context.openInBrowser(viewModel.comicNatalieSearchUrl())
                                },
                            )
                            val activeUrl = activeTabState.result.browseUrl
                            if (!activeUrl.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(MR.strings.krold_extras_open_web)) },
                                    onClick = {
                                        showWebMenu = false
                                        context.openInBrowser(activeUrl)
                                    },
                                )
                            }
                        }
                    }
                    AppBarActions(
                        actions = listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_settings),
                                icon = MaterialSymbols.Rounded.Settings,
                                onClick = viewModel::openSettings,
                            ),
                        ),
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = viewModel.snackbarHostState) },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 8.dp,
            ) {
                visibleTabs.forEach { tab ->
                    Tab(
                        selected = tab == state.selectedTab,
                        onClick = { viewModel.selectTab(tab) },
                        text = {
                            Text(
                                text = tabLabel(tab),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (state.batchTotal > 0) {
                Surface(
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (state.batchIsSharing) {
                                    MR.strings.krold_extras_batch_preparing_share
                                } else {
                                    MR.strings.krold_extras_batch_downloading
                                },
                                state.batchDone,
                                state.batchTotal,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        LinearProgressIndicator(
                            progress = {
                                (state.batchDone.toFloat() / state.batchTotal.coerceAtLeast(1).toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showSubHeader || activeTabState.result.items.isEmpty(),
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                Column {
                    ExtrasQuickFilterBar(
                        tab = state.selectedTab,
                        filters = state.filters,
                        isSfwModeLocked = state.isSfwModeLocked,
                        onContentType = viewModel::setContentType,
                        onRatingFilter = viewModel::setRatingFilter,
                        onCoverLocale = viewModel::setCoverLocale,
                        onPinterestFocus = viewModel::setPinterestFocus,
                        onOpenAllFilters = viewModel::openFilterSheet,
                    )

                    MatchedTagStrip(
                        tab = state.selectedTab,
                        matchedTag = activeTabState.result.matchedTag,
                        totalPosts = activeTabState.result.totalPosts,
                        browseUrl = activeTabState.result.browseUrl,
                        hasOverride = state.override != null,
                        onEditClick = viewModel::openManualSearch,
                        onOpenWeb = { url -> context.openInBrowser(url) },
                        onRefresh = viewModel::refreshActiveTab,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(subHeaderScrollConnection),
            ) {
                when {
                    state.isInitializing || activeTabState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (state.isInitializing) {
                                        stringResource(MR.strings.krold_extras_resolving)
                                    } else {
                                        stringResource(MR.strings.krold_extras_loading)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    activeTabState.result.items.isEmpty() -> {
                        ExtrasEmptyState(
                            noteRes = activeTabState.result.noteRes,
                            browseUrl = activeTabState.result.browseUrl,
                            onManualSearch = viewModel::openManualSearch,
                            onOpenWeb = { url -> context.openInBrowser(url) },
                        )
                    }

                    else -> {
                        ExtrasImageGrid(
                            gridState = gridState,
                            items = activeTabState.result.items,
                            selectedIds = state.selectedIds,
                            imageLoader = viewModel.imageLoader,
                            showRatingBadges = state.settings.showRatingBadges,
                            hasMore = activeTabState.result.hasMore,
                            isLoadingMore = activeTabState.isLoadingMore,
                            onImageClick = viewModel::openViewerAt,
                            onToggleSelect = viewModel::toggleSelection,
                            onLoadMore = viewModel::loadMore,
                        )
                    }
                }
            }
        }
    }

    val viewerInitialIndex = state.viewerInitialIndex
    val activeItems = activeTabState.result.items
    if (viewerInitialIndex != null && activeItems.isNotEmpty()) {
        ExtraImageViewerDialog(
            items = activeItems,
            initialIndex = viewerInitialIndex.coerceIn(0, activeItems.lastIndex),
            mangaTitle = state.manga?.title.orEmpty(),
            imageLoader = viewModel.imageLoader,
            resolvingIds = state.resolvingIds,
            failedResolveIds = state.failedResolveIds,
            isBusy = state.isViewerActionBusy,
            canSetAsCover = state.manga?.favorite == true,
            snackbarHostState = viewModel.snackbarHostState,
            onPageSettled = viewModel::onViewerPageSettled,
            onRetryResolve = viewModel::retryResolveForItem,
            onShareClick = { img -> viewModel.shareImage(context, img) },
            onSaveClick = { img -> viewModel.saveImage(context, img) },
            onSetCoverClick = { img -> viewModel.setAsCover(context, img) },
            onOpenBrowserClick = { img -> context.openInBrowser(img.postUrl) },
            onDismissRequest = viewModel::closeViewer,
        )
    }

    if (state.showFilterSheet) {
        ExtrasFilterSheet(
            tab = state.selectedTab,
            filters = state.filters,
            isSfwModeLocked = state.isSfwModeLocked,
            hasDanbooruCredentials = state.settings.effectiveDanbooruTagLimit > 2,
            hasPixivSession = state.settings.hasPixivSession,
            onApply = viewModel::applyFilters,
            onReset = viewModel::resetFilters,
            onDismissRequest = viewModel::closeFilterSheet,
        )
    }

    if (state.showManualSearch) {
        ManualSearchSheet(
            tab = state.selectedTab,
            searchState = state.manualSearchState,
            hasOverride = state.override != null,
            onQueryChange = viewModel::updateManualSearchQuery,
            onSelectTag = viewModel::applyManualTag,
            onSelectMangaDex = viewModel::applyManualMangaDex,
            onApplyGlobalQuery = viewModel::applyManualGlobalQuery,
            onResetOverrides = viewModel::resetManualOverrides,
            onDismissRequest = viewModel::closeManualSearch,
        )
    }

    if (state.showSettings) {
        ExtrasSettingsSheet(
            settings = state.settings,
            authTestState = state.authTestState,
            onTestDanbooru = { user, key -> viewModel.testDanbooruCredentials(context, user, key) },
            onTestPixiv = { cookie -> viewModel.testPixivSession(context, cookie) },
            onSave = viewModel::saveSettings,
            onClearCache = { viewModel.clearCache(context) },
            onDismissRequest = viewModel::closeSettings,
        )
    }
}

@Composable
private fun ExtrasQuickFilterBar(
    tab: ExtraSourceTab,
    filters: ExtrasFilterState,
    isSfwModeLocked: Boolean,
    onContentType: (ExtraContentType) -> Unit,
    onRatingFilter: (ExtraRatingFilter) -> Unit,
    onCoverLocale: (CoverLocaleFilter) -> Unit,
    onPinterestFocus: (PinterestQueryFocus) -> Unit,
    onOpenAllFilters: () -> Unit,
) {
    val hasAdvanced = filters.hasAdvancedFilters(tab)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = hasAdvanced,
            onClick = onOpenAllFilters,
            leadingIcon = {
                Icon(
                    imageVector = MaterialSymbols.Rounded.FilterList,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
            label = { Text(stringResource(MR.strings.krold_extras_filters_button)) },
        )

        VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))

        when (tab) {
            ExtraSourceTab.COVERS -> {
                FilterChip(
                    selected = filters.coverLocale == CoverLocaleFilter.ORIGINAL_JA,
                    onClick = { onCoverLocale(CoverLocaleFilter.ORIGINAL_JA) },
                    label = { Text(stringResource(MR.strings.krold_extras_cover_jp)) },
                )
                FilterChip(
                    selected = filters.coverLocale == CoverLocaleFilter.ALL,
                    onClick = { onCoverLocale(CoverLocaleFilter.ALL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                )
            }

            ExtraSourceTab.DANBOORU -> {
                FilterChip(
                    selected = filters.contentType == ExtraContentType.OFFICIAL,
                    onClick = { onContentType(ExtraContentType.OFFICIAL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                )
                FilterChip(
                    selected = filters.contentType == ExtraContentType.UNOFFICIAL,
                    onClick = { onContentType(ExtraContentType.UNOFFICIAL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_unofficial)) },
                )
                FilterChip(
                    selected = filters.contentType == ExtraContentType.ALL,
                    onClick = { onContentType(ExtraContentType.ALL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                )
                VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))
                QuickRatingChips(filters.ratingFilter, isSfwModeLocked, onRatingFilter)
            }

            ExtraSourceTab.YANDERE, ExtraSourceTab.PIXIV -> {
                QuickRatingChips(filters.ratingFilter, isSfwModeLocked, onRatingFilter)
            }

            ExtraSourceTab.ZEROCHAN -> {
                FilterChip(
                    selected = filters.contentType == ExtraContentType.OFFICIAL,
                    onClick = { onContentType(ExtraContentType.OFFICIAL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                )
                FilterChip(
                    selected = filters.contentType != ExtraContentType.OFFICIAL,
                    onClick = { onContentType(ExtraContentType.ALL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                )
            }

            ExtraSourceTab.PINTEREST -> {
                FilterChip(
                    selected = filters.pinterestFocus == PinterestQueryFocus.OFFICIAL_ART,
                    onClick = { onPinterestFocus(PinterestQueryFocus.OFFICIAL_ART) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                )
                FilterChip(
                    selected = filters.pinterestFocus == PinterestQueryFocus.COVERS,
                    onClick = { onPinterestFocus(PinterestQueryFocus.COVERS) },
                    label = { Text(stringResource(MR.strings.krold_extras_tab_covers)) },
                )
                FilterChip(
                    selected = filters.pinterestFocus == PinterestQueryFocus.ALL,
                    onClick = { onPinterestFocus(PinterestQueryFocus.ALL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                )
            }
        }
    }
}

@Composable
private fun QuickRatingChips(
    ratingFilter: ExtraRatingFilter,
    isSfwModeLocked: Boolean,
    onRatingFilter: (ExtraRatingFilter) -> Unit,
) {
    if (!isSfwModeLocked) {
        FilterChip(
            selected = ratingFilter == ExtraRatingFilter.ALL,
            onClick = { onRatingFilter(ExtraRatingFilter.ALL) },
            label = { Text(stringResource(MR.strings.krold_extras_rating_all)) },
        )
    }
    FilterChip(
        selected = ratingFilter == ExtraRatingFilter.SFW || isSfwModeLocked,
        onClick = { onRatingFilter(ExtraRatingFilter.SFW) },
        label = { Text(stringResource(MR.strings.krold_extras_rating_sfw)) },
    )
    if (!isSfwModeLocked) {
        FilterChip(
            selected = ratingFilter == ExtraRatingFilter.NSFW,
            onClick = { onRatingFilter(ExtraRatingFilter.NSFW) },
            label = { Text(stringResource(MR.strings.krold_extras_rating_nsfw)) },
        )
    }
}

@Composable
private fun MatchedTagStrip(
    tab: ExtraSourceTab,
    matchedTag: String?,
    totalPosts: Int?,
    browseUrl: String?,
    hasOverride: Boolean,
    onEditClick: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    Surface(
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val unit = stringResource(
                if (tab == ExtraSourceTab.COVERS) {
                    MR.strings.krold_extras_unit_covers
                } else {
                    MR.strings.krold_extras_unit_posts
                },
            )
            val displayTag = matchedTag?.let { TitleCleaner.formatTagForDisplay(it) } ?: "—"
            val tagText = buildString {
                if (hasOverride) append("[Manual] ")
                append(displayTag)
                if (totalPosts != null && totalPosts > 0) {
                    append(" · $totalPosts $unit")
                }
            }
            Text(
                text = tagText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onEditClick),
            )
            TextButton(onClick = onEditClick) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(MR.strings.krold_extras_change_tag))
            }
            if (!browseUrl.isNullOrBlank()) {
                TextButton(onClick = { onOpenWeb(browseUrl) }) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                TextButton(onClick = onRefresh) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtrasImageGrid(
    gridState: LazyGridState,
    items: List<ExtraImage>,
    selectedIds: Set<String>,
    imageLoader: ImageLoader,
    showRatingBadges: Boolean,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onImageClick: (Int) -> Unit,
    onToggleSelect: (String) -> Unit,
    onLoadMore: () -> Unit,
) {
    val context = LocalContext.current
    val isSelectionMode = selectedIds.isNotEmpty()

    LaunchedEffect(gridState, items.size, hasMore, isLoadingMore) {
        if (!hasMore || isLoadingMore) return@LaunchedEffect
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 140.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(items = items, key = { _, it -> "${it.source.name}_${it.id}" }) { index, item ->
            val isSelected = item.id in selectedIds
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = CardDefaults.shape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .combinedClickable(
                        onClick = {
                            if (isSelectionMode) {
                                onToggleSelect(item.id)
                            } else {
                                onImageClick(index)
                            }
                        },
                        onLongClick = { onToggleSelect(item.id) },
                    ),
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = remember(item.id, item.thumbUrl) {
                                ImageRequest.Builder(context)
                                    .data(item.thumbUrl)
                                    .crossfade(true)
                                    .build()
                            },
                            imageLoader = imageLoader,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                            )
                        }
                        if (isSelectionMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.Black.copy(alpha = 0.45f)
                                        },
                                    )
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = MaterialSymbols.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                        val ratingLabel = if (showRatingBadges) item.readableRatingLabel() else null
                        if (ratingLabel != null) {
                            val pillColor = when (item.ratingBadgeTone()) {
                                RatingBadgeTone.SAFE -> Color(0xCC16A34A)
                                RatingBadgeTone.ECCHI -> Color(0xCC0284C7)
                                RatingBadgeTone.NSFW -> Color(0xCCD97706)
                                RatingBadgeTone.EXPLICIT -> Color(0xCCDC2626)
                            }
                            Text(
                                text = ratingLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(pillColor)
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (item.subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun ExtrasEmptyState(
    noteRes: StringResource?,
    browseUrl: String?,
    onManualSearch: () -> Unit,
    onOpenWeb: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(noteRes ?: MR.strings.krold_extras_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onManualSearch) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(MR.strings.krold_extras_manual_search))
            }
            if (!browseUrl.isNullOrBlank()) {
                OutlinedButton(onClick = { onOpenWeb(browseUrl) }) {
                    Text(stringResource(MR.strings.krold_extras_open_web))
                }
            }
        }
    }
}

@Composable
private fun tabLabel(tab: ExtraSourceTab): String {
    return when (tab) {
        ExtraSourceTab.COVERS -> stringResource(MR.strings.krold_extras_tab_covers)
        ExtraSourceTab.DANBOORU -> "Danbooru"
        ExtraSourceTab.YANDERE -> "Yande.re"
        ExtraSourceTab.PIXIV -> "Pixiv"
        ExtraSourceTab.ZEROCHAN -> "Zerochan"
        ExtraSourceTab.PINTEREST -> "Pinterest"
    }
}
