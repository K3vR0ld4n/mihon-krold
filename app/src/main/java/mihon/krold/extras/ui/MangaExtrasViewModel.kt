package mihon.krold.extras.ui

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.ImageSaver
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.util.editCover
import eu.kanade.tachiyomi.util.system.startActivityOrToast
import eu.kanade.tachiyomi.util.system.toShareIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaDexSearchCandidate
import mihon.krold.extras.model.MangaExtraOverride
import mihon.krold.extras.model.ResolvedIdentity
import mihon.krold.extras.model.TagSuggestion
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.provider.DanbooruProvider
import mihon.krold.extras.provider.MangaDexCoversProvider
import mihon.krold.extras.provider.YandereProvider
import mihon.krold.extras.provider.ZerochanProvider
import mihon.krold.extras.resolver.TitleCleaner
import mihon.krold.extras.resolver.TitleResolver
import mihon.krold.extras.storage.ExtrasStore
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.image.LocalCoverManager
import java.io.ByteArrayInputStream
import java.net.URLEncoder

@AssistedInject
class MangaExtrasViewModel(
    @Assisted private val mangaId: Long,
    private val getManga: GetManga,
    private val updateManga: UpdateManga,
    private val coverCache: CoverCache,
    private val coverManager: LocalCoverManager,
    private val imageSaver: ImageSaver,
    private val httpClient: ExtrasHttpClient,
    private val store: ExtrasStore,
    private val titleResolver: TitleResolver,
    private val mangaDexCovers: MangaDexCoversProvider,
    private val danbooruProvider: DanbooruProvider,
    private val yandereProvider: YandereProvider,
    private val zerochanProvider: ZerochanProvider,
) : ViewModel() {

    val imageLoader: ImageLoader
        get() = httpClient.imageLoader

    val snackbarHostState = SnackbarHostState()

    val state: StateFlow<UiState>
        field = MutableStateFlow(UiState())

    private var activeLoadJob: Job? = null
    private var autocompleteJob: Job? = null
    private var resolvedDanbooruTag: Pair<String, Int>? = null
    private var resolvedYandereTag: Pair<String, Int>? = null

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId)
            if (manga == null) {
                state.update { it.copy(mangaMissing = true, isInitializing = false) }
                return@launch
            }
            val settings = store.getSettings()
            val override = store.getOverride(mangaId)
            val cachedIdentity = store.getCachedIdentity(mangaId)

            state.update {
                it.copy(
                    manga = manga,
                    settings = settings,
                    override = override,
                    identity = cachedIdentity,
                    contentType = settings.defaultContentType,
                    ratingFilter = settings.defaultRatingFilter,
                    isInitializing = cachedIdentity == null,
                )
            }

            val identity = cachedIdentity ?: withContext(Dispatchers.IO) {
                titleResolver.resolve(manga, override)
            }.also { store.putCachedIdentity(mangaId, it) }

            state.update { it.copy(identity = identity, isInitializing = false) }
            loadTabIfNeeded(state.value.selectedTab, force = false)
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): MangaExtrasViewModel
    }

    fun selectTab(tab: ExtraSourceTab) {
        state.update { it.copy(selectedTab = tab) }
        loadTabIfNeeded(tab, force = false)
    }

    fun setContentType(contentType: ExtraContentType) {
        if (state.value.contentType == contentType) return
        state.update { it.copy(contentType = contentType) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun setRatingFilter(ratingFilter: ExtraRatingFilter) {
        if (state.value.ratingFilter == ratingFilter) return
        state.update { it.copy(ratingFilter = ratingFilter) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun setSortOrder(sortOrder: ExtraSortOrder) {
        if (state.value.sortOrder == sortOrder) return
        state.update { it.copy(sortOrder = sortOrder) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun refreshActiveTab() {
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun loadMore() {
        val current = state.value
        val tab = current.selectedTab
        val tabState = current.tabs[tab] ?: return
        if (tabState.isLoading || tabState.isLoadingMore || !tabState.result.hasMore) return
        if (tab == ExtraSourceTab.COVERS) return

        val nextPage = tabState.page + 1
        updateTabState(tab) { it.copy(isLoadingMore = true) }

        viewModelScope.launch {
            val extra = fetchTabPage(tab, nextPage)
            updateTabState(tab) { prev ->
                val merged = (prev.result.items + extra.items).distinctBy { it.id }
                prev.copy(
                    isLoadingMore = false,
                    page = nextPage,
                    result = prev.result.copy(
                        items = merged,
                        hasMore = extra.hasMore,
                    ),
                )
            }
        }
    }

    fun openViewer(image: ExtraImage) {
        state.update { it.copy(viewerImage = image) }
    }

    fun closeViewer() {
        state.update { it.copy(viewerImage = null) }
    }

    fun openManualSearch() {
        val cur = state.value
        val prefill = when (cur.selectedTab) {
            ExtraSourceTab.DANBOORU -> {
                cur.override?.danbooruTag ?: cur.tabs[ExtraSourceTab.DANBOORU]?.result?.matchedTag
            }
            ExtraSourceTab.YANDERE -> {
                cur.override?.yandereTag ?: cur.tabs[ExtraSourceTab.YANDERE]?.result?.matchedTag
            }
            ExtraSourceTab.ZEROCHAN -> cur.override?.zerochanQuery ?: cur.identity?.romaji
            ExtraSourceTab.COVERS -> cur.override?.manualQuery ?: cur.manga?.title
        }.orEmpty()

        state.update {
            it.copy(
                showManualSearch = true,
                manualSearchState = ManualSearchState(query = prefill),
            )
        }
    }

    fun closeManualSearch() {
        autocompleteJob?.cancel()
        state.update { it.copy(showManualSearch = false) }
    }

    fun updateManualSearchQuery(query: String, artistMode: Boolean) {
        state.update {
            it.copy(
                manualSearchState = it.manualSearchState.copy(
                    query = query,
                    artistMode = artistMode,
                ),
            )
        }
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            state.update {
                it.copy(
                    manualSearchState = it.manualSearchState.copy(
                        tagSuggestions = emptyList(),
                        mangaDexCandidates = emptyList(),
                        isSearching = false,
                    ),
                )
            }
            return
        }

        autocompleteJob?.cancel()
        autocompleteJob = viewModelScope.launch {
            state.update { it.copy(manualSearchState = it.manualSearchState.copy(isSearching = true)) }
            val tab = state.value.selectedTab
            val settings = state.value.settings
            val suggestions = when (tab) {
                ExtraSourceTab.DANBOORU -> withContext(Dispatchers.IO) {
                    danbooruProvider.autocompleteTags(trimmed, artistMode, settings)
                }
                ExtraSourceTab.YANDERE -> withContext(Dispatchers.IO) {
                    yandereProvider.autocompleteTags(trimmed, artistMode)
                }
                else -> emptyList()
            }
            val mdCandidates = if (tab == ExtraSourceTab.COVERS || tab == ExtraSourceTab.ZEROCHAN) {
                withContext(Dispatchers.IO) {
                    titleResolver.searchMangaDexCandidates(trimmed)
                }
            } else {
                emptyList()
            }
            state.update {
                it.copy(
                    manualSearchState = it.manualSearchState.copy(
                        tagSuggestions = suggestions,
                        mangaDexCandidates = mdCandidates,
                        isSearching = false,
                    ),
                )
            }
        }
    }

    fun applyManualTag(tag: String) {
        val cleanTag = tag.trim()
        if (cleanTag.isBlank()) return
        val tab = state.value.selectedTab
        viewModelScope.launch {
            val prev = state.value.override ?: MangaExtraOverride()
            val updated = when (tab) {
                ExtraSourceTab.DANBOORU -> {
                    resolvedDanbooruTag = cleanTag to 0
                    prev.copy(danbooruTag = cleanTag)
                }
                ExtraSourceTab.YANDERE -> {
                    resolvedYandereTag = cleanTag to 0
                    prev.copy(yandereTag = cleanTag)
                }
                ExtraSourceTab.ZEROCHAN -> prev.copy(zerochanQuery = cleanTag)
                ExtraSourceTab.COVERS -> prev.copy(manualQuery = cleanTag, mangaDexId = null)
            }
            store.saveOverride(mangaId, updated)
            state.update { it.copy(override = updated, showManualSearch = false) }
            if (tab == ExtraSourceTab.COVERS) {
                reResolveIdentityAndReload()
            } else {
                loadTabIfNeeded(tab, force = true)
            }
        }
    }

    fun applyManualMangaDex(candidate: MangaDexSearchCandidate) {
        viewModelScope.launch {
            val prev = state.value.override ?: MangaExtraOverride()
            val updated = prev.copy(mangaDexId = candidate.id, manualQuery = candidate.title)
            store.saveOverride(mangaId, updated)
            resolvedDanbooruTag = null
            resolvedYandereTag = null
            state.update { it.copy(override = updated, showManualSearch = false, tabs = emptyMap()) }
            reResolveIdentityAndReload()
        }
    }

    fun applyManualGlobalQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val updated = MangaExtraOverride(manualQuery = trimmed)
            store.saveOverride(mangaId, updated)
            resolvedDanbooruTag = null
            resolvedYandereTag = null
            state.update { it.copy(override = updated, showManualSearch = false, tabs = emptyMap()) }
            reResolveIdentityAndReload()
        }
    }

    fun resetManualOverrides() {
        viewModelScope.launch {
            store.clearOverride(mangaId)
            resolvedDanbooruTag = null
            resolvedYandereTag = null
            state.update { it.copy(override = null, showManualSearch = false, tabs = emptyMap()) }
            reResolveIdentityAndReload()
        }
    }

    fun openSettings() {
        state.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        state.update { it.copy(showSettings = false) }
    }

    fun saveSettings(newSettings: ExtrasSettings) {
        viewModelScope.launch {
            store.saveSettings(newSettings)
            val fallbackTab = if (!newSettings.enableZerochan && state.value.selectedTab == ExtraSourceTab.ZEROCHAN) {
                ExtraSourceTab.COVERS
            } else {
                state.value.selectedTab
            }
            state.update {
                it.copy(
                    settings = newSettings,
                    selectedTab = fallbackTab,
                    showSettings = false,
                )
            }
            loadTabIfNeeded(fallbackTab, force = true)
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            store.clearMemoryCache()
            httpClient.clearHttpCache()
            resolvedDanbooruTag = null
            resolvedYandereTag = null
            state.update { it.copy(tabs = emptyMap(), showSettings = false) }
            snackbarHostState.showSnackbar("Extras cache cleared")
            reResolveIdentityAndReload()
        }
    }

    fun saveImage(image: ExtraImage) {
        if (image.isThumbOnlyInApp) {
            viewModelScope.launch {
                snackbarHostState.showSnackbar("Open in browser to download full resolution from Zerochan")
            }
            return
        }
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val mangaTitle = state.value.manga?.title.orEmpty().ifBlank { "Manga" }
                val bytes = withContext(Dispatchers.IO) { httpClient.downloadBytes(image.originalUrl) }
                withContext(Dispatchers.IO) {
                    imageSaver.save(
                        Image.Page(
                            inputStream = { ByteArrayInputStream(bytes) },
                            name = "${mangaTitle}_${image.source.name.lowercase()}_${image.id}",
                            location = Location.Pictures.create("Extras"),
                        ),
                    )
                }
                snackbarHostState.showSnackbar("Saved to Pictures / Extras")
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar("Error saving image")
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    fun shareImage(context: Context, image: ExtraImage) {
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val mangaTitle = state.value.manga?.title.orEmpty().ifBlank { "Manga" }
                val bytes = withContext(Dispatchers.IO) { httpClient.downloadBytes(image.fullUrl) }
                val uri = withContext(Dispatchers.IO) {
                    imageSaver.save(
                        Image.Page(
                            inputStream = { ByteArrayInputStream(bytes) },
                            name = "${mangaTitle}_${image.id}",
                            location = Location.Cache,
                        ),
                    )
                }
                withContext(Dispatchers.Main) {
                    context.startActivityOrToast(uri.toShareIntent(context))
                }
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar("Error sharing image")
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    fun setAsCover(image: ExtraImage) {
        val manga = state.value.manga ?: return
        if (!manga.favorite) {
            viewModelScope.launch {
                snackbarHostState.showSnackbar("Add this manga to your library first to set a custom cover")
            }
            return
        }
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val bytes = withContext(Dispatchers.IO) { httpClient.downloadBytes(image.fullUrl) }
                withContext(Dispatchers.IO) {
                    manga.editCover(
                        coverManager = coverManager,
                        stream = ByteArrayInputStream(bytes),
                        updateManga = updateManga,
                        coverCache = coverCache,
                    )
                }
                snackbarHostState.showSnackbar("Cover updated")
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar("Error updating cover")
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    fun comicNatalieSearchUrl(): String {
        val id = state.value.identity
        val baseTitle = id?.japanese?.takeIf { it.isNotBlank() }
            ?: id?.romaji?.takeIf { it.isNotBlank() }
            ?: state.value.manga?.title.orEmpty()
        val query = "site:natalie.mu/comic $baseTitle 特典"
        return "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
    }

    private fun reResolveIdentityAndReload() {
        val manga = state.value.manga ?: return
        viewModelScope.launch {
            state.update { it.copy(isInitializing = true) }
            val identity = withContext(Dispatchers.IO) {
                titleResolver.resolve(manga, state.value.override)
            }.also { store.putCachedIdentity(mangaId, it) }
            state.update { it.copy(identity = identity, isInitializing = false) }
            loadTabIfNeeded(state.value.selectedTab, force = true)
        }
    }

    private fun loadTabIfNeeded(tab: ExtraSourceTab, force: Boolean) {
        val cur = state.value
        val filterKey = "${cur.contentType}|${cur.ratingFilter}|${cur.sortOrder}|${cur.override}|${cur.settings}"
        val existing = cur.tabs[tab]
        if (!force && existing != null && existing.loadedKey == filterKey && !existing.isLoading) {
            return
        }

        activeLoadJob?.cancel()
        updateTabState(tab) { it.copy(isLoading = true, isLoadingMore = false, page = 1) }

        activeLoadJob = viewModelScope.launch {
            val result = fetchTabPage(tab, page = 1)
            updateTabState(tab) {
                it.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    page = 1,
                    loadedKey = filterKey,
                    result = result,
                )
            }
        }
    }

    private suspend fun fetchTabPage(tab: ExtraSourceTab, page: Int): ExtraPageResult {
        val cur = state.value
        val manga = cur.manga ?: return ExtraPageResult()
        val identity = cur.identity ?: ResolvedIdentity()
        val override = cur.override
        val settings = cur.settings
        val titleList = identity.candidateTitles(
            TitleCleaner.cleanTitle(override?.manualQuery ?: manga.title, manga.author),
        )
        val booruCandidates = TitleCleaner.buildBooruCandidates(titleList)

        return withContext(Dispatchers.IO) {
            when (tab) {
                ExtraSourceTab.COVERS -> mangaDexCovers.fetchCovers(identity.mangaDexId)

                ExtraSourceTab.DANBOORU -> {
                    val resolved = resolvedDanbooruTag
                        ?: danbooruProvider.resolveTag(booruCandidates, override?.danbooruTag, settings)
                            ?.also { resolvedDanbooruTag = it }
                    if (resolved == null) {
                        ExtraPageResult(
                            note = "No Danbooru tag matched automatically. Use Search to pick a series or artist tag.",
                        )
                    } else {
                        danbooruProvider.fetchPosts(
                            tag = resolved.first,
                            totalTagPosts = resolved.second.takeIf { it > 0 },
                            page = page,
                            contentType = cur.contentType,
                            ratingFilter = cur.ratingFilter,
                            sortOrder = cur.sortOrder,
                            settings = settings,
                        )
                    }
                }

                ExtraSourceTab.YANDERE -> {
                    val resolved = resolvedYandereTag
                        ?: yandereProvider.resolveTag(
                            candidates = booruCandidates,
                            danbooruTag = resolvedDanbooruTag?.first,
                            overrideTag = override?.yandereTag,
                        )?.also { resolvedYandereTag = it }
                    if (resolved == null) {
                        ExtraPageResult(
                            note = "No Yande.re tag matched automatically. Use Search to pick a series or artist tag.",
                        )
                    } else {
                        yandereProvider.fetchPosts(
                            tag = resolved.first,
                            totalTagPosts = resolved.second.takeIf { it > 0 },
                            page = page,
                            ratingFilter = cur.ratingFilter,
                            sortOrder = cur.sortOrder,
                        )
                    }
                }

                ExtraSourceTab.ZEROCHAN -> zerochanProvider.fetchPosts(
                    candidateTitles = titleList,
                    overrideQuery = override?.zerochanQuery,
                    page = page,
                    contentType = cur.contentType,
                )
            }
        }
    }

    private fun updateTabState(tab: ExtraSourceTab, transform: (TabState) -> TabState) {
        state.update { cur ->
            val updated = cur.tabs.toMutableMap()
            updated[tab] = transform(updated[tab] ?: TabState())
            cur.copy(tabs = updated)
        }
    }

    @Immutable
    data class TabState(
        val isLoading: Boolean = false,
        val isLoadingMore: Boolean = false,
        val page: Int = 1,
        val loadedKey: String? = null,
        val result: ExtraPageResult = ExtraPageResult(),
    )

    @Immutable
    data class ManualSearchState(
        val query: String = "",
        val artistMode: Boolean = false,
        val isSearching: Boolean = false,
        val tagSuggestions: List<TagSuggestion> = emptyList(),
        val mangaDexCandidates: List<MangaDexSearchCandidate> = emptyList(),
    )

    @Immutable
    data class UiState(
        val manga: Manga? = null,
        val mangaMissing: Boolean = false,
        val isInitializing: Boolean = true,
        val identity: ResolvedIdentity? = null,
        val override: MangaExtraOverride? = null,
        val settings: ExtrasSettings = ExtrasSettings(),
        val selectedTab: ExtraSourceTab = ExtraSourceTab.COVERS,
        val contentType: ExtraContentType = ExtraContentType.OFFICIAL,
        val ratingFilter: ExtraRatingFilter = ExtraRatingFilter.ALL,
        val sortOrder: ExtraSortOrder = ExtraSortOrder.RECENT,
        val tabs: Map<ExtraSourceTab, TabState> = emptyMap(),
        val viewerImage: ExtraImage? = null,
        val isViewerActionBusy: Boolean = false,
        val showManualSearch: Boolean = false,
        val manualSearchState: ManualSearchState = ManualSearchState(),
        val showSettings: Boolean = false,
    ) {
        val visibleTabs: List<ExtraSourceTab>
            get() = buildList {
                add(ExtraSourceTab.COVERS)
                add(ExtraSourceTab.DANBOORU)
                add(ExtraSourceTab.YANDERE)
                if (settings.enableZerochan) add(ExtraSourceTab.ZEROCHAN)
            }
    }
}
