package mihon.krold.extras.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.tachiyomi.util.system.openInBrowser
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Settings
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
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

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                titleContent = {
                    AppBarTitle(
                        title = stringResource(MR.strings.krold_extras_title),
                        subtitle = state.manga?.title,
                    )
                },
                navigateUp = navigator::pop,
                actions = {
                    AppBarActions(
                        actions = listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_manual_search),
                                icon = MaterialSymbols.Rounded.Search,
                                onClick = viewModel::openManualSearch,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.krold_extras_comic_natalie),
                                icon = MaterialSymbols.Rounded.Public,
                                onClick = { context.openInBrowser(viewModel.comicNatalieSearchUrl()) },
                            ),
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
            PrimaryTabRow(selectedTabIndex = selectedTabIndex) {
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

            if (state.selectedTab != ExtraSourceTab.COVERS) {
                ExtrasFilterBar(
                    tab = state.selectedTab,
                    contentType = state.contentType,
                    ratingFilter = state.ratingFilter,
                    sortOrder = state.sortOrder,
                    onContentType = viewModel::setContentType,
                    onRatingFilter = viewModel::setRatingFilter,
                    onSortOrder = viewModel::setSortOrder,
                )
            }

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

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                            note = activeTabState.result.note,
                            browseUrl = activeTabState.result.browseUrl,
                            onManualSearch = viewModel::openManualSearch,
                            onOpenWeb = { url -> context.openInBrowser(url) },
                        )
                    }

                    else -> {
                        ExtrasImageGrid(
                            items = activeTabState.result.items,
                            imageLoader = viewModel.imageLoader,
                            hasMore = activeTabState.result.hasMore,
                            isLoadingMore = activeTabState.isLoadingMore,
                            onImageClick = viewModel::openViewer,
                            onLoadMore = viewModel::loadMore,
                        )
                    }
                }
            }
        }
    }

    state.viewerImage?.let { selected ->
        ExtraImageViewerDialog(
            image = selected,
            imageLoader = viewModel.imageLoader,
            isBusy = state.isViewerActionBusy,
            canSetAsCover = state.manga?.favorite == true,
            snackbarHostState = viewModel.snackbarHostState,
            onShareClick = { viewModel.shareImage(context, selected) },
            onSaveClick = { viewModel.saveImage(selected) },
            onSetCoverClick = { viewModel.setAsCover(selected) },
            onOpenBrowserClick = { context.openInBrowser(selected.postUrl) },
            onDismissRequest = viewModel::closeViewer,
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
            onSave = viewModel::saveSettings,
            onClearCache = viewModel::clearCache,
            onDismissRequest = viewModel::closeSettings,
        )
    }
}

@Composable
private fun ExtrasFilterBar(
    tab: ExtraSourceTab,
    contentType: ExtraContentType,
    ratingFilter: ExtraRatingFilter,
    sortOrder: ExtraSortOrder,
    onContentType: (ExtraContentType) -> Unit,
    onRatingFilter: (ExtraRatingFilter) -> Unit,
    onSortOrder: (ExtraSortOrder) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tab == ExtraSourceTab.DANBOORU || tab == ExtraSourceTab.ZEROCHAN) {
            FilterChip(
                selected = contentType == ExtraContentType.OFFICIAL,
                onClick = { onContentType(ExtraContentType.OFFICIAL) },
                label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
            )
            if (tab == ExtraSourceTab.DANBOORU) {
                FilterChip(
                    selected = contentType == ExtraContentType.UNOFFICIAL,
                    onClick = { onContentType(ExtraContentType.UNOFFICIAL) },
                    label = { Text(stringResource(MR.strings.krold_extras_filter_unofficial)) },
                )
            }
            FilterChip(
                selected = contentType == ExtraContentType.ALL,
                onClick = { onContentType(ExtraContentType.ALL) },
                label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
            )
        }

        if (tab == ExtraSourceTab.DANBOORU || tab == ExtraSourceTab.YANDERE) {
            if (tab == ExtraSourceTab.DANBOORU) {
                VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))
            }
            FilterChip(
                selected = ratingFilter == ExtraRatingFilter.ALL,
                onClick = { onRatingFilter(ExtraRatingFilter.ALL) },
                label = { Text(stringResource(MR.strings.krold_extras_rating_all)) },
            )
            FilterChip(
                selected = ratingFilter == ExtraRatingFilter.SFW,
                onClick = { onRatingFilter(ExtraRatingFilter.SFW) },
                label = { Text(stringResource(MR.strings.krold_extras_rating_sfw)) },
            )
            FilterChip(
                selected = ratingFilter == ExtraRatingFilter.NSFW,
                onClick = { onRatingFilter(ExtraRatingFilter.NSFW) },
                label = { Text(stringResource(MR.strings.krold_extras_rating_nsfw)) },
            )

            VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))
            FilterChip(
                selected = sortOrder == ExtraSortOrder.RECENT,
                onClick = { onSortOrder(ExtraSortOrder.RECENT) },
                label = { Text(stringResource(MR.strings.krold_extras_sort_recent)) },
            )
            FilterChip(
                selected = sortOrder == ExtraSortOrder.SCORE,
                onClick = { onSortOrder(ExtraSortOrder.SCORE) },
                label = { Text(stringResource(MR.strings.krold_extras_sort_score)) },
            )
        }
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
            val tagText = buildString {
                if (hasOverride) append("[Manual] ")
                append(matchedTag ?: "—")
                if (totalPosts != null && totalPosts > 0) {
                    val unit = if (tab == ExtraSourceTab.COVERS) "covers" else "posts"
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
    items: List<ExtraImage>,
    imageLoader: ImageLoader,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onImageClick: (ExtraImage) -> Unit,
    onLoadMore: () -> Unit,
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 140.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items = items, key = { "${it.source.name}_${it.id}" }) { item ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onImageClick(item) },
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.thumbUrl)
                                .build(),
                            imageLoader = imageLoader,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (item.rating.isNotBlank() && item.source != ExtraSourceTab.COVERS) {
                            val pillColor = when {
                                item.isNsfw && item.rating.equals("e", ignoreCase = true) -> Color(0xCCDC2626)
                                item.isNsfw -> Color(0xCCD97706)
                                else -> Color(0xCC16A34A)
                            }
                            Text(
                                text = item.rating.uppercase(),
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

        if (hasMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoadingMore) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    } else {
                        OutlinedButton(onClick = onLoadMore) {
                            Text(stringResource(MR.strings.krold_extras_load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtrasEmptyState(
    note: String?,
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
                text = note ?: stringResource(MR.strings.krold_extras_empty),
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
        ExtraSourceTab.ZEROCHAN -> "Zerochan"
    }
}
