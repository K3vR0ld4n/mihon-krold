package mihon.krold.extras.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.system.startActivityOrToast
import eu.kanade.tachiyomi.util.system.toShareIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.krold.extras.model.CoverLocaleFilter
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasFilterState
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaDexSearchCandidate
import mihon.krold.extras.model.MangaExtraOverride
import mihon.krold.extras.model.ManualSearchMode
import mihon.krold.extras.model.PinterestQueryFocus
import mihon.krold.extras.model.ResolvedIdentity
import mihon.krold.extras.model.TagSuggestion
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import mihon.krold.extras.provider.DanbooruProvider
import mihon.krold.extras.provider.MangaDexCoversProvider
import mihon.krold.extras.provider.PinterestProvider
import mihon.krold.extras.provider.PixivProvider
import mihon.krold.extras.provider.YandereProvider
import mihon.krold.extras.provider.ZerochanProvider
import mihon.krold.extras.resolver.TitleCleaner
import mihon.krold.extras.resolver.TitleResolver
import mihon.krold.extras.storage.ExtrasStore
import mihon.krold.sfw.SfwModePreferences
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.source.local.image.LocalCoverManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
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
    private val pixivProvider: PixivProvider,
    private val zerochanProvider: ZerochanProvider,
    private val pinterestProvider: PinterestProvider,
    private val sfwPreferences: SfwModePreferences,
) : ViewModel() {

    val imageLoader: ImageLoader
        get() = httpClient.imageLoader

    val snackbarHostState = SnackbarHostState()

    val state: StateFlow<UiState>
        field = MutableStateFlow(UiState())

    private var identityJob: Job? = null
    private var activeLoadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var autocompleteJob: Job? = null
    private var credentialVerifyJob: Job? = null
    private var resolvedDanbooruTag: Pair<String, Int>? = null
    private var resolvedYandereTag: Pair<String, Int>? = null

    init {
        identityJob = viewModelScope.launch {
            val manga = getManga.await(mangaId)
            if (manga == null) {
                state.update { it.copy(mangaMissing = true, isInitializing = false) }
                return@launch
            }
            val settings = store.getSettings()
            val override = store.getOverride(mangaId)
            val cachedIdentity = store.getCachedIdentity(mangaId)
            val initialTab = settings.enabledTabs().first()
            val sfwLocked = sfwPreferences.sfwModeEnabled.get()

            state.update {
                it.copy(
                    manga = manga,
                    settings = settings,
                    override = override,
                    identity = cachedIdentity,
                    selectedTab = initialTab,
                    isSfwModeLocked = sfwLocked,
                    filters = ExtrasFilterState(
                        contentType = settings.defaultContentType,
                        ratingFilter = coerceRatingForSfwLock(settings.defaultRatingFilter, sfwLocked),
                    ),
                    isInitializing = cachedIdentity == null,
                )
            }

            viewModelScope.launch {
                sfwPreferences.sfwModeEnabled.changes().collect { locked ->
                    val prevLocked = state.value.isSfwModeLocked
                    val coerced = coerceRatingForSfwLock(state.value.filters.ratingFilter, locked)
                    val changedRating = coerced != state.value.filters.ratingFilter
                    if (locked != prevLocked || changedRating) {
                        state.update {
                            it.copy(
                                isSfwModeLocked = locked,
                                filters = it.filters.copy(ratingFilter = coerced),
                            )
                        }
                        if (changedRating && state.value.manga != null) {
                            loadTabIfNeeded(state.value.selectedTab, force = true)
                        }
                    }
                }
            }

            val identity = cachedIdentity ?: withContext(Dispatchers.IO) {
                titleResolver.resolve(manga, override)
            }.also { store.putCachedIdentity(mangaId, it) }

            state.update { it.copy(identity = identity, isInitializing = false) }
            loadTabIfNeeded(initialTab, force = false)
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): MangaExtrasViewModel
    }

    fun selectTab(tab: ExtraSourceTab) {
        state.update { it.copy(selectedTab = tab, selectedIds = emptySet(), viewerInitialIndex = null) }
        loadTabIfNeeded(tab, force = false)
    }

    fun setContentType(contentType: ExtraContentType) {
        if (state.value.filters.contentType == contentType) return
        state.update { it.copy(filters = it.filters.copy(contentType = contentType), selectedIds = emptySet()) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun setRatingFilter(ratingFilter: ExtraRatingFilter) {
        val effective = coerceRatingForSfwLock(ratingFilter, state.value.isSfwModeLocked)
        if (state.value.filters.ratingFilter == effective) return
        state.update { it.copy(filters = it.filters.copy(ratingFilter = effective), selectedIds = emptySet()) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun setCoverLocale(locale: CoverLocaleFilter) {
        if (state.value.filters.coverLocale == locale) return
        state.update { it.copy(filters = it.filters.copy(coverLocale = locale), selectedIds = emptySet()) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun setPinterestFocus(focus: PinterestQueryFocus) {
        if (state.value.filters.pinterestFocus == focus) return
        state.update { it.copy(filters = it.filters.copy(pinterestFocus = focus), selectedIds = emptySet()) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun openFilterSheet() {
        state.update { it.copy(showFilterSheet = true) }
    }

    fun closeFilterSheet() {
        state.update { it.copy(showFilterSheet = false) }
    }

    fun applyFilters(newFilters: ExtrasFilterState) {
        val effective = newFilters.copy(
            ratingFilter = coerceRatingForSfwLock(newFilters.ratingFilter, state.value.isSfwModeLocked),
        )
        state.update { it.copy(filters = effective, showFilterSheet = false, selectedIds = emptySet()) }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun resetFilters() {
        state.update {
            it.copy(
                filters = ExtrasFilterState(
                    ratingFilter = coerceRatingForSfwLock(it.settings.defaultRatingFilter, it.isSfwModeLocked),
                ),
                showFilterSheet = false,
                selectedIds = emptySet(),
            )
        }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun refreshActiveTab() {
        state.update {
            it.copy(
                selectedIds = emptySet(),
                viewerInitialIndex = null,
                failedResolveIds = emptySet(),
            )
        }
        loadTabIfNeeded(state.value.selectedTab, force = true)
    }

    fun toggleSelection(imageId: String) {
        state.update { cur ->
            val next = if (imageId in cur.selectedIds) cur.selectedIds - imageId else cur.selectedIds + imageId
            cur.copy(selectedIds = next)
        }
    }

    fun selectAllInActiveTab() {
        val items = state.value.tabs[state.value.selectedTab]?.result?.items.orEmpty()
        state.update { it.copy(selectedIds = items.mapTo(linkedSetOf()) { img -> img.id }) }
    }

    fun invertSelectionInActiveTab() {
        val items = state.value.tabs[state.value.selectedTab]?.result?.items.orEmpty()
        state.update { cur ->
            val inverted = items.mapNotNullTo(linkedSetOf()) { img ->
                img.id.takeIf { id -> id !in cur.selectedIds }
            }
            cur.copy(selectedIds = inverted)
        }
    }

    fun clearSelection() {
        state.update { it.copy(selectedIds = emptySet()) }
    }

    fun saveSelectedImages(context: Context) {
        val cur = state.value
        if (cur.batchTotal > 0) return
        val selected = cur.tabs[cur.selectedTab]?.result?.items
            ?.filter { it.id in cur.selectedIds }
            .orEmpty()
        if (selected.isEmpty()) return

        viewModelScope.launch {
            state.update {
                it.copy(
                    selectedIds = emptySet(),
                    batchDone = 0,
                    batchTotal = selected.size,
                    batchIsSharing = false,
                )
            }
            val mangaTitle = DiskUtil.buildValidFilename(
                state.value.manga?.title.orEmpty().ifBlank { "Manga" },
            ).take(80)
            var savedCount = 0
            try {
                selected.forEachIndexed { idx, img ->
                    runSuspendCatching {
                        val resolved = ensureBestUrls(img)
                        val bytes = downloadValidImageBytes(resolved, preferOriginal = true)
                        val safeName = DiskUtil.buildValidFilename(
                            "${mangaTitle}_${resolved.source.name.lowercase()}_${resolved.id.take(24)}",
                        )
                        withContext(Dispatchers.IO) {
                            imageSaver.save(
                                Image.Page(
                                    inputStream = { ByteArrayInputStream(bytes) },
                                    name = safeName,
                                    location = Location.Pictures.create("Gallery"),
                                ),
                            )
                        }
                        savedCount++
                    }.onFailure { logcat(LogPriority.ERROR, it) }
                    state.update { it.copy(batchDone = idx + 1) }
                }
            } finally {
                state.update { it.copy(batchDone = 0, batchTotal = 0) }
            }

            val message = when {
                savedCount == 0 -> context.stringResource(MR.strings.krold_extras_error_saving)
                savedCount == selected.size -> context.stringResource(MR.strings.krold_extras_batch_saved, savedCount)
                else -> context.stringResource(MR.strings.krold_extras_batch_saved_partial, savedCount, selected.size)
            }
            snackbarHostState.showSnackbar(message, withDismissAction = true)
        }
    }

    fun shareSelectedImages(context: Context) {
        val cur = state.value
        if (cur.batchTotal > 0) return
        val selected = cur.tabs[cur.selectedTab]?.result?.items
            ?.filter { it.id in cur.selectedIds }
            .orEmpty()
        if (selected.isEmpty()) return

        viewModelScope.launch {
            state.update {
                it.copy(
                    selectedIds = emptySet(),
                    batchDone = 0,
                    batchTotal = selected.size,
                    batchIsSharing = true,
                )
            }
            val mangaTitle = DiskUtil.buildValidFilename(
                state.value.manga?.title.orEmpty().ifBlank { "Manga" },
            ).take(80)
            val uris = mutableListOf<Uri>()
            try {
                selected.forEachIndexed { idx, img ->
                    runSuspendCatching {
                        val resolved = ensureBestUrls(img)
                        val bytes = downloadValidImageBytes(resolved, preferOriginal = false)
                        val safeName = DiskUtil.buildValidFilename(
                            "${mangaTitle}_${resolved.source.name.lowercase()}_${resolved.id.take(24)}",
                        )
                        val uri = withContext(Dispatchers.IO) {
                            imageSaver.save(
                                Image.Page(
                                    inputStream = { ByteArrayInputStream(bytes) },
                                    name = safeName,
                                    location = Location.Cache,
                                ),
                            )
                        }
                        uris.add(uri)
                    }.onFailure { logcat(LogPriority.ERROR, it) }
                    state.update { it.copy(batchDone = idx + 1) }
                }
            } finally {
                state.update { it.copy(batchDone = 0, batchTotal = 0) }
            }

            if (uris.isEmpty()) {
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_error_sharing),
                    withDismissAction = true,
                )
                return@launch
            }

            withContext(Dispatchers.Main) {
                if (uris.size == 1) {
                    context.startActivityOrToast(uris.first().toShareIntent(context))
                } else {
                    val clip = ClipData.newRawUri(null, uris.first()).apply {
                        uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "image/*"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                        clipData = clip
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivityOrToast(Intent.createChooser(intent, null))
                }
            }
        }
    }

    fun loadMore() {
        val current = state.value
        val tab = current.selectedTab
        val tabState = current.tabs[tab] ?: return
        if (tabState.isLoading || tabState.isLoadingMore || !tabState.result.hasMore) return
        if (tab == ExtraSourceTab.COVERS) return
        if (tab == ExtraSourceTab.PINTEREST && tabState.nextCursor.isNullOrBlank()) return

        val startPage = tabState.page + 1
        val expectedKey = tabState.loadedKey
        updateTabState(tab) { it.copy(isLoadingMore = true) }

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            var pageToFetch = startPage
            var cursorToFetch = tabState.nextCursor
            var collected = emptyList<ExtraImage>()
            var hasMore = false
            val existingIds = tabState.result.items.mapTo(mutableSetOf()) { it.id }

            // Client-side rating/orientation filters can drop an entire page; advance up to 3 pages automatically.
            var attempts = 0
            while (attempts < 3) {
                attempts++
                val extra = fetchTabPage(tab, pageToFetch, cursorToFetch)
                hasMore = extra.hasMore
                cursorToFetch = extra.nextCursor
                val novel = extra.items.filter { it.id !in existingIds }
                if (novel.isNotEmpty()) {
                    collected = novel
                    break
                }
                if (!hasMore || (tab == ExtraSourceTab.PINTEREST && cursorToFetch.isNullOrBlank())) break
                pageToFetch++
            }

            updateTabState(tab) { prev ->
                if (prev.loadedKey != expectedKey) return@updateTabState prev
                val merged = (prev.result.items + collected).distinctBy { it.id }
                val madeProgress = merged.size > prev.result.items.size
                prev.copy(
                    isLoadingMore = false,
                    page = pageToFetch,
                    nextCursor = cursorToFetch,
                    result = prev.result.copy(
                        items = merged,
                        hasMore = hasMore && madeProgress,
                    ),
                )
            }
        }
    }

    fun openViewerAt(index: Int) {
        state.update { it.copy(viewerInitialIndex = index) }
        onViewerPageSettled(index)
    }

    fun onViewerPageSettled(index: Int) {
        val cur = state.value
        val tab = cur.selectedTab
        val tabState = cur.tabs[tab] ?: return
        val items = tabState.result.items
        if (index !in items.indices) return
        resolveFullResForItem(tab, items[index])
        items.getOrNull(index + 1)?.let { next -> resolveFullResForItem(tab, next) }
        if (index >= items.lastIndex - 3 && tabState.result.hasMore && !tabState.isLoadingMore) {
            loadMore()
        }
    }

    fun retryResolveForItem(image: ExtraImage) {
        val itemKey = "${image.source.name}_${image.id}"
        state.update { it.copy(failedResolveIds = it.failedResolveIds - itemKey) }
        resolveFullResForItem(state.value.selectedTab, image, force = true)
    }

    fun closeViewer() {
        state.update { it.copy(viewerInitialIndex = null) }
    }

    private fun resolveFullResForItem(tab: ExtraSourceTab, image: ExtraImage, force: Boolean = false) {
        if (image.originalUrl != image.thumbUrl) return
        if (image.source != ExtraSourceTab.PIXIV && image.source != ExtraSourceTab.ZEROCHAN) return
        val itemKey = "${image.source.name}_${image.id}"
        val cur = state.value
        if (itemKey in cur.resolvingIds) return
        if (!force && itemKey in cur.failedResolveIds) return

        state.update { it.copy(resolvingIds = it.resolvingIds + itemKey) }
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                when (image.source) {
                    ExtraSourceTab.PIXIV -> pixivProvider.resolveFullUrls(image.id, state.value.settings)
                    ExtraSourceTab.ZEROCHAN -> zerochanProvider.resolveFullUrls(image.id)
                    else -> null
                }
            }

            if (resolved != null) {
                val upgraded = image.copy(fullUrl = resolved.first, originalUrl = resolved.second)
                updateTabState(tab) { prev ->
                    val updatedItems = prev.result.items.map { existing ->
                        if (existing.id == image.id && existing.source == image.source) upgraded else existing
                    }
                    prev.copy(result = prev.result.copy(items = updatedItems))
                }
                state.update {
                    it.copy(
                        resolvingIds = it.resolvingIds - itemKey,
                        failedResolveIds = it.failedResolveIds - itemKey,
                    )
                }
            } else {
                state.update {
                    it.copy(
                        resolvingIds = it.resolvingIds - itemKey,
                        failedResolveIds = it.failedResolveIds + itemKey,
                    )
                }
            }
        }
    }

    fun openManualSearch() {
        val cur = state.value
        val tab = cur.selectedTab
        val defaultMode = when (tab) {
            ExtraSourceTab.DANBOORU, ExtraSourceTab.YANDERE -> ManualSearchMode.SERIES_TAG
            else -> ManualSearchMode.MANGA_NAME
        }
        val prefill = when (tab) {
            ExtraSourceTab.DANBOORU -> {
                cur.override?.danbooruTag ?: cur.tabs[ExtraSourceTab.DANBOORU]?.result?.matchedTag
            }
            ExtraSourceTab.YANDERE -> {
                cur.override?.yandereTag ?: cur.tabs[ExtraSourceTab.YANDERE]?.result?.matchedTag
            }
            ExtraSourceTab.PIXIV -> {
                cur.override?.pixivQuery ?: cur.identity?.japanese?.ifBlank { cur.identity.romaji }
            }
            ExtraSourceTab.ZEROCHAN -> cur.override?.zerochanQuery ?: cur.identity?.romaji
            ExtraSourceTab.PINTEREST -> {
                cur.override?.pinterestQuery
                    ?: cur.identity?.romaji?.ifBlank { cur.identity.english }
                    ?: cur.manga?.title
            }
            ExtraSourceTab.COVERS -> cur.override?.manualQuery ?: cur.manga?.title
        }.orEmpty()

        val altChips = buildAlternativeTitleChips(cur.manga, cur.identity)

        state.update {
            it.copy(
                showManualSearch = true,
                manualSearchState = ManualSearchState(
                    query = prefill,
                    mode = defaultMode,
                    alternativeTitles = altChips,
                ),
            )
        }
        if (prefill.length >= 2) {
            updateManualSearchQuery(prefill, defaultMode)
        }
    }

    fun closeManualSearch() {
        autocompleteJob?.cancel()
        state.update { it.copy(showManualSearch = false) }
    }

    fun updateManualSearchQuery(query: String, mode: ManualSearchMode) {
        state.update {
            it.copy(
                manualSearchState = it.manualSearchState.copy(
                    query = query,
                    mode = mode,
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
            val artistMode = mode == ManualSearchMode.ARTIST_TAG

            val suggestions = if (mode != ManualSearchMode.MANGA_NAME) {
                when (tab) {
                    ExtraSourceTab.DANBOORU -> withContext(Dispatchers.IO) {
                        danbooruProvider.autocompleteTags(trimmed, artistMode, settings)
                    }
                    ExtraSourceTab.YANDERE -> withContext(Dispatchers.IO) {
                        yandereProvider.autocompleteTags(trimmed, artistMode)
                    }
                    else -> emptyList()
                }
            } else {
                emptyList()
            }

            val mdCandidates = if (mode == ManualSearchMode.MANGA_NAME) {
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
                    val booruTag = if (cleanTag.contains(' ')) TitleCleaner.toBooruSlug(cleanTag) else cleanTag
                    resolvedDanbooruTag = booruTag to 0
                    prev.copy(danbooruTag = booruTag)
                }
                ExtraSourceTab.YANDERE -> {
                    val booruTag = if (cleanTag.contains(' ')) TitleCleaner.toBooruSlug(cleanTag) else cleanTag
                    resolvedYandereTag = booruTag to 0
                    prev.copy(yandereTag = booruTag)
                }
                ExtraSourceTab.PIXIV -> prev.copy(pixivQuery = cleanTag)
                ExtraSourceTab.ZEROCHAN -> prev.copy(zerochanQuery = cleanTag)
                ExtraSourceTab.PINTEREST -> prev.copy(pinterestQuery = cleanTag)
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
            val updated = prev.copy(
                mangaDexId = candidate.id,
                manualQuery = candidate.title,
                danbooruTag = null,
                yandereTag = null,
                pixivQuery = null,
                zerochanQuery = null,
                pinterestQuery = null,
            )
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
        state.update { it.copy(showSettings = true, authTestState = AuthTestUiState()) }
    }

    fun closeSettings() {
        state.update { it.copy(showSettings = false, authTestState = AuthTestUiState()) }
    }

    fun testDanbooruCredentials(context: Context, username: String, apiKey: String) {
        val trimmedUser = username.trim()
        val trimmedKey = apiKey.trim()
        viewModelScope.launch {
            state.update {
                it.copy(
                    authTestState = it.authTestState.copy(
                        isTestingDanbooru = true,
                        danbooruMessage = null,
                        danbooruValid = null,
                    ),
                )
            }
            val res = withContext(Dispatchers.IO) {
                danbooruProvider.verifyCredentials(trimmedUser, trimmedKey)
            }
            val msg = if (res.valid) {
                context.stringResource(
                    MR.strings.krold_extras_danbooru_test_ok,
                    res.username,
                    res.levelName,
                    res.tagLimit,
                )
            } else {
                context.stringResource(MR.strings.krold_extras_danbooru_test_fail)
            }
            state.update {
                it.copy(
                    authTestState = it.authTestState.copy(
                        isTestingDanbooru = false,
                        danbooruValid = res.valid,
                        danbooruMessage = msg,
                        detectedDanbooruTagLimit = if (res.valid) res.tagLimit else 2,
                        testedDanbooruUser = trimmedUser,
                        testedDanbooruKey = trimmedKey,
                    ),
                )
            }
        }
    }

    fun testPixivSession(context: Context, cookie: String) {
        viewModelScope.launch {
            state.update {
                it.copy(
                    authTestState = it.authTestState.copy(
                        isTestingPixiv = true,
                        pixivMessage = null,
                        pixivValid = null,
                    ),
                )
            }
            val res = withContext(Dispatchers.IO) {
                pixivProvider.verifySession(cookie)
            }
            val msg = when {
                res.valid && res.userName.isNotBlank() -> {
                    context.stringResource(MR.strings.krold_extras_pixiv_test_ok_user, res.userName)
                }
                res.valid -> context.stringResource(MR.strings.krold_extras_pixiv_test_ok)
                else -> context.stringResource(MR.strings.krold_extras_pixiv_test_fail)
            }
            state.update {
                it.copy(
                    authTestState = it.authTestState.copy(
                        isTestingPixiv = false,
                        pixivValid = res.valid,
                        pixivMessage = msg,
                    ),
                )
            }
        }
    }

    fun saveSettings(newSettings: ExtrasSettings) {
        val prevSettings = state.value.settings
        val authTest = state.value.authTestState
        val credsChanged = newSettings.danbooruUsername != prevSettings.danbooruUsername ||
            newSettings.danbooruApiKey != prevSettings.danbooruApiKey
        val testedSameCreds = authTest.danbooruValid == true &&
            authTest.testedDanbooruUser == newSettings.danbooruUsername &&
            authTest.testedDanbooruKey == newSettings.danbooruApiKey
        val initialTagLimit = when {
            !newSettings.hasDanbooruCredentials -> 2
            testedSameCreds -> authTest.detectedDanbooruTagLimit
            credsChanged -> 2
            else -> newSettings.danbooruTagLimit
        }
        val finalSettings = newSettings.copy(danbooruTagLimit = initialTagLimit)
        val enabled = finalSettings.enabledTabs()
        val fallbackTab = if (state.value.selectedTab in enabled) {
            state.value.selectedTab
        } else {
            enabled.first()
        }
        val updatedFilters = if (finalSettings.defaultRatingFilter != prevSettings.defaultRatingFilter) {
            state.value.filters.copy(
                ratingFilter = coerceRatingForSfwLock(
                    finalSettings.defaultRatingFilter,
                    state.value.isSfwModeLocked,
                ),
            )
        } else {
            state.value.filters
        }

        // Dismiss immediately to prevent double-taps; persist and refresh asynchronously.
        state.update {
            it.copy(
                settings = finalSettings,
                selectedTab = fallbackTab,
                filters = updatedFilters,
                showSettings = false,
                authTestState = AuthTestUiState(),
            )
        }

        credentialVerifyJob?.cancel()
        viewModelScope.launch {
            store.saveSettings(finalSettings)
            loadTabIfNeeded(fallbackTab, force = true)
        }

        if (credsChanged && finalSettings.hasDanbooruCredentials && !testedSameCreds) {
            credentialVerifyJob = viewModelScope.launch {
                val check = withContext(Dispatchers.IO) {
                    danbooruProvider.verifyCredentials(
                        finalSettings.danbooruUsername,
                        finalSettings.danbooruApiKey,
                    )
                }
                if (check.valid && check.tagLimit != finalSettings.danbooruTagLimit) {
                    val cur = state.value.settings
                    if (cur.danbooruUsername == finalSettings.danbooruUsername &&
                        cur.danbooruApiKey == finalSettings.danbooruApiKey
                    ) {
                        val upgraded = cur.copy(danbooruTagLimit = check.tagLimit)
                        store.saveSettings(upgraded)
                        state.update { it.copy(settings = upgraded) }
                        if (state.value.selectedTab == ExtraSourceTab.DANBOORU) {
                            loadTabIfNeeded(ExtraSourceTab.DANBOORU, force = true)
                        }
                    }
                }
            }
        }
    }

    fun clearCache(context: Context) {
        credentialVerifyJob?.cancel()
        loadMoreJob?.cancel()
        viewModelScope.launch {
            store.clearIdentityCache()
            httpClient.clearHttpCache()
            resolvedDanbooruTag = null
            resolvedYandereTag = null
            state.update {
                it.copy(
                    tabs = emptyMap(),
                    showSettings = false,
                    viewerInitialIndex = null,
                    resolvingIds = emptySet(),
                    failedResolveIds = emptySet(),
                )
            }
            snackbarHostState.showSnackbar(
                context.stringResource(MR.strings.krold_extras_cache_cleared),
                withDismissAction = true,
            )
            reResolveIdentityAndReload()
        }
    }

    fun saveImage(context: Context, image: ExtraImage) {
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val resolvedImage = ensureBestUrls(image)
                val mangaTitle = DiskUtil.buildValidFilename(
                    state.value.manga?.title.orEmpty().ifBlank { "Manga" },
                ).take(80)
                val safeName = DiskUtil.buildValidFilename(
                    "${mangaTitle}_${resolvedImage.source.name.lowercase()}_${resolvedImage.id.take(24)}",
                )
                val bytes = downloadValidImageBytes(resolvedImage, preferOriginal = true)
                withContext(Dispatchers.IO) {
                    imageSaver.save(
                        Image.Page(
                            inputStream = { ByteArrayInputStream(bytes) },
                            name = safeName,
                            location = Location.Pictures.create("Gallery"),
                        ),
                    )
                }
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_saved_to_pictures),
                    withDismissAction = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_error_saving),
                    withDismissAction = true,
                )
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    fun shareImage(context: Context, image: ExtraImage) {
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val resolvedImage = ensureBestUrls(image)
                val mangaTitle = DiskUtil.buildValidFilename(
                    state.value.manga?.title.orEmpty().ifBlank { "Manga" },
                ).take(80)
                val safeName = DiskUtil.buildValidFilename("${mangaTitle}_${resolvedImage.id.take(24)}")
                val bytes = downloadValidImageBytes(resolvedImage, preferOriginal = false)
                val uri = withContext(Dispatchers.IO) {
                    imageSaver.save(
                        Image.Page(
                            inputStream = { ByteArrayInputStream(bytes) },
                            name = safeName,
                            location = Location.Cache,
                        ),
                    )
                }
                withContext(Dispatchers.Main) {
                    context.startActivityOrToast(uri.toShareIntent(context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_error_sharing),
                    withDismissAction = true,
                )
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    fun setAsCover(context: Context, image: ExtraImage) {
        val manga = state.value.manga ?: return
        if (!manga.favorite) {
            viewModelScope.launch {
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_add_to_library_first),
                    withDismissAction = true,
                )
            }
            return
        }
        viewModelScope.launch {
            state.update { it.copy(isViewerActionBusy = true) }
            try {
                val resolvedImage = ensureBestUrls(image)
                val bytes = downloadValidImageBytes(resolvedImage, preferOriginal = false)
                withContext(Dispatchers.IO) {
                    manga.editCover(
                        coverManager = coverManager,
                        stream = ByteArrayInputStream(bytes),
                        updateManga = updateManga,
                        coverCache = coverCache,
                    )
                }
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_cover_updated),
                    withDismissAction = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.krold_extras_error_updating_cover),
                    withDismissAction = true,
                )
            } finally {
                state.update { it.copy(isViewerActionBusy = false) }
            }
        }
    }

    private suspend fun downloadValidImageBytes(
        image: ExtraImage,
        preferOriginal: Boolean,
    ): ByteArray = withContext(Dispatchers.IO) {
        val candidates = if (preferOriginal) {
            listOf(image.originalUrl, image.fullUrl, image.thumbUrl)
        } else {
            listOf(image.fullUrl, image.originalUrl, image.thumbUrl)
        }.filter { it.isNotBlank() }.distinct()

        var lastError: Throwable? = null
        for (url in candidates) {
            val bytes = runSuspendCatching { httpClient.downloadBytes(url) }
                .onFailure { lastError = it }
                .getOrNull() ?: continue

            if (ImageUtil.findImageType { ByteArrayInputStream(bytes) } != null) {
                return@withContext bytes
            }

            // Fallback: re-encode unusual bitmap formats (e.g. BMP) to PNG so ImageSaver accepts them.
            val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            if (decoded != null) {
                val baos = ByteArrayOutputStream()
                decoded.compress(Bitmap.CompressFormat.PNG, 100, baos)
                decoded.recycle()
                return@withContext baos.toByteArray()
            }
        }
        throw lastError ?: IOException("No valid image bytes available")
    }

    fun googleImagesSearchUrl(): String {
        val id = state.value.identity
        val title = id?.romaji?.takeIf { it.isNotBlank() }
            ?: id?.english?.takeIf { it.isNotBlank() }
            ?: state.value.manga?.title.orEmpty()
        return "https://www.google.com/search?tbm=isch&q=${URLEncoder.encode(title, "UTF-8")}"
    }

    fun pinterestSearchUrl(): String {
        val id = state.value.identity
        val title = state.value.override?.pinterestQuery?.takeIf { it.isNotBlank() }
            ?: id?.romaji?.takeIf { it.isNotBlank() }
            ?: id?.english?.takeIf { it.isNotBlank() }
            ?: state.value.manga?.title.orEmpty()
        return PinterestProvider.buildBrowseUrl(title)
    }

    fun comicNatalieSearchUrl(): String {
        val id = state.value.identity
        val baseTitle = id?.japanese?.takeIf { it.isNotBlank() }
            ?: id?.romaji?.takeIf { it.isNotBlank() }
            ?: state.value.manga?.title.orEmpty()
        val query = "site:natalie.mu/comic $baseTitle"
        return "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
    }

    private suspend fun ensureBestUrls(image: ExtraImage): ExtraImage {
        if (image.originalUrl != image.thumbUrl) return image
        val resolved = withContext(Dispatchers.IO) {
            when (image.source) {
                ExtraSourceTab.PIXIV -> pixivProvider.resolveFullUrls(image.id, state.value.settings)
                ExtraSourceTab.ZEROCHAN -> zerochanProvider.resolveFullUrls(image.id)
                else -> null
            }
        } ?: return image

        val upgraded = image.copy(fullUrl = resolved.first, originalUrl = resolved.second)
        updateTabState(image.source) { prev ->
            val updatedItems = prev.result.items.map { existing ->
                if (existing.id == image.id && existing.source == image.source) upgraded else existing
            }
            prev.copy(result = prev.result.copy(items = updatedItems))
        }
        return upgraded
    }

    private fun buildAlternativeTitleChips(manga: Manga?, identity: ResolvedIdentity?): List<String> {
        val out = linkedSetOf<String>()
        if (identity != null) {
            if (identity.romaji.isNotBlank()) out.add(identity.romaji)
            if (identity.english.isNotBlank()) out.add(identity.english)
            if (identity.japanese.isNotBlank()) out.add(identity.japanese)
            identity.altTitles.filter { it.isNotBlank() && it.length <= 75 }.take(8).forEach { out.add(it) }
        }
        if (manga != null) {
            val clean = TitleCleaner.cleanTitle(manga.title, manga.author)
            if (clean.isNotBlank()) out.add(clean)
            manga.altTitles.filter { it.isNotBlank() && it.length <= 75 }.take(5).forEach { out.add(it) }
            TitleCleaner.cleanAuthor(manga.author)?.let { out.add(it) }
        }
        return out.take(12).toList()
    }

    private fun reResolveIdentityAndReload() {
        val manga = state.value.manga ?: return
        identityJob?.cancel()
        activeLoadJob?.cancel()
        loadMoreJob?.cancel()
        identityJob = viewModelScope.launch {
            state.update {
                it.copy(
                    isInitializing = true,
                    viewerInitialIndex = null,
                    failedResolveIds = emptySet(),
                )
            }
            val identity = withContext(Dispatchers.IO) {
                titleResolver.resolve(manga, state.value.override)
            }.also { store.putCachedIdentity(mangaId, it) }
            state.update { it.copy(identity = identity, isInitializing = false) }
            loadTabIfNeeded(state.value.selectedTab, force = true)
        }
    }

    private fun loadTabIfNeeded(tab: ExtraSourceTab, force: Boolean) {
        val cur = state.value
        val filterKey = "${cur.filters.cacheKeyFor(tab)}|${cur.override}|${cur.settings.authCacheKeyFor(tab)}"
        val existing = cur.tabs[tab]
        if (!force && existing != null && existing.loadedKey == filterKey && !existing.isLoading) {
            return
        }

        activeLoadJob?.cancel()
        loadMoreJob?.cancel()
        updateTabState(tab) { it.copy(isLoading = true, isLoadingMore = false, page = 1, nextCursor = null) }

        activeLoadJob = viewModelScope.launch {
            val result = fetchTabPage(tab, page = 1, cursor = null)
            updateTabState(tab) {
                it.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    page = 1,
                    nextCursor = result.nextCursor,
                    loadedKey = filterKey,
                    result = result,
                )
            }
        }
    }

    private suspend fun fetchTabPage(
        tab: ExtraSourceTab,
        page: Int,
        cursor: String? = null,
    ): ExtraPageResult {
        val cur = state.value
        val manga = cur.manga ?: return ExtraPageResult()
        val identity = cur.identity ?: ResolvedIdentity()
        val override = cur.override
        val settings = cur.settings
        val filters = cur.filters
        val cleanOrig = TitleCleaner.cleanTitle(override?.manualQuery ?: manga.title, manga.author)
        val titleList = identity.candidateTitles(cleanOrig)
        val pixivTitles = identity.pixivCandidateTitles(cleanOrig)
        val booruCandidates = TitleCleaner.buildBooruCandidates(titleList)

        return withContext(Dispatchers.IO) {
            when (tab) {
                ExtraSourceTab.COVERS -> mangaDexCovers.fetchCovers(
                    mangaDexId = identity.mangaDexId,
                    displayTitle = identity.displayTitle(cleanOrig),
                    localeFilter = filters.coverLocale,
                )

                ExtraSourceTab.DANBOORU -> {
                    val resolved = resolvedDanbooruTag
                        ?: danbooruProvider.resolveTag(booruCandidates, override?.danbooruTag, settings)
                            ?.also { resolvedDanbooruTag = it }
                    if (resolved == null) {
                        ExtraPageResult(
                            noteRes = MR.strings.krold_extras_note_danbooru_no_tag,
                        )
                    } else {
                        danbooruProvider.fetchPosts(
                            tag = resolved.first,
                            totalTagPosts = resolved.second.takeIf { it > 0 },
                            page = page,
                            contentType = filters.contentType,
                            ratingFilter = filters.ratingFilter,
                            sortOrder = filters.sortOrder,
                            staticOnly = filters.danbooruStaticOnly,
                            officialSubtype = filters.danbooruOfficialSubtype,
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
                            noteRes = MR.strings.krold_extras_note_yandere_no_tag,
                        )
                    } else {
                        yandereProvider.fetchPosts(
                            tag = resolved.first,
                            totalTagPosts = resolved.second.takeIf { it > 0 },
                            page = page,
                            ratingFilter = filters.ratingFilter,
                            sortOrder = filters.sortOrder,
                            orientation = filters.orientation,
                            hdOnly = filters.yandereHdOnly,
                        )
                    }
                }

                ExtraSourceTab.PIXIV -> pixivProvider.fetchPosts(
                    candidateTitles = pixivTitles,
                    overrideQuery = override?.pixivQuery,
                    page = page,
                    ratingFilter = filters.ratingFilter,
                    workType = filters.pixivWorkType,
                    sortOrder = filters.pixivSortOrder,
                    settings = settings,
                )

                ExtraSourceTab.ZEROCHAN -> zerochanProvider.fetchPosts(
                    candidateTitles = titleList,
                    overrideQuery = override?.zerochanQuery,
                    page = page,
                    contentType = filters.contentType,
                    sortOrder = filters.sortOrder,
                    orientation = filters.orientation,
                    sizeFilter = filters.zerochanSize,
                )

                ExtraSourceTab.PINTEREST -> pinterestProvider.fetchPosts(
                    candidateTitles = titleList,
                    overrideQuery = override?.pinterestQuery,
                    bookmark = cursor,
                    focus = filters.pinterestFocus,
                    orientation = filters.orientation,
                    hdOnly = filters.pinterestHdOnly,
                )
            }
        }
    }

    private fun coerceRatingForSfwLock(
        rating: ExtraRatingFilter,
        locked: Boolean,
    ): ExtraRatingFilter {
        if (!locked) return rating
        return if (rating == ExtraRatingFilter.GENERAL_ONLY) {
            ExtraRatingFilter.GENERAL_ONLY
        } else {
            ExtraRatingFilter.SFW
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
        val nextCursor: String? = null,
        val loadedKey: String? = null,
        val result: ExtraPageResult = ExtraPageResult(),
    )

    @Immutable
    data class ManualSearchState(
        val query: String = "",
        val mode: ManualSearchMode = ManualSearchMode.MANGA_NAME,
        val isSearching: Boolean = false,
        val alternativeTitles: List<String> = emptyList(),
        val tagSuggestions: List<TagSuggestion> = emptyList(),
        val mangaDexCandidates: List<MangaDexSearchCandidate> = emptyList(),
    )

    @Immutable
    data class AuthTestUiState(
        val isTestingDanbooru: Boolean = false,
        val danbooruValid: Boolean? = null,
        val danbooruMessage: String? = null,
        val detectedDanbooruTagLimit: Int = 2,
        val testedDanbooruUser: String = "",
        val testedDanbooruKey: String = "",
        val isTestingPixiv: Boolean = false,
        val pixivValid: Boolean? = null,
        val pixivMessage: String? = null,
    )

    @Immutable
    data class UiState(
        val manga: Manga? = null,
        val mangaMissing: Boolean = false,
        val isInitializing: Boolean = true,
        val identity: ResolvedIdentity? = null,
        val override: MangaExtraOverride? = null,
        val settings: ExtrasSettings = ExtrasSettings(),
        val isSfwModeLocked: Boolean = false,
        val selectedTab: ExtraSourceTab = ExtraSourceTab.COVERS,
        val filters: ExtrasFilterState = ExtrasFilterState(),
        val tabs: Map<ExtraSourceTab, TabState> = emptyMap(),
        val viewerInitialIndex: Int? = null,
        val resolvingIds: Set<String> = emptySet(),
        val failedResolveIds: Set<String> = emptySet(),
        val isViewerActionBusy: Boolean = false,
        val selectedIds: Set<String> = emptySet(),
        val batchDone: Int = 0,
        val batchTotal: Int = 0,
        val batchIsSharing: Boolean = false,
        val showFilterSheet: Boolean = false,
        val showManualSearch: Boolean = false,
        val manualSearchState: ManualSearchState = ManualSearchState(),
        val showSettings: Boolean = false,
        val authTestState: AuthTestUiState = AuthTestUiState(),
    ) {
        val visibleTabs: List<ExtraSourceTab>
            get() = settings.enabledTabs()

        val isSelectionMode: Boolean
            get() = selectedIds.isNotEmpty()
    }
}
