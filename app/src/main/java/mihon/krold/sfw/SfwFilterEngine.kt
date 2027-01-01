package mihon.krold.sfw

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.extension.ExtensionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import mihon.domain.extension.model.ContentWarning
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.domain.manga.model.Manga

@Inject
@SingleIn(AppScope::class)
class SfwFilterEngine(
    private val preferences: SfwModePreferences,
    extensionManager: ExtensionManager,
    getLibraryManga: GetLibraryManga,
) {

    data class SfwRules(
        val enabled: Boolean = false,
        val hiddenCategoryIds: Set<Long> = emptySet(),
        val hiddenMangaIds: Set<Long> = emptySet(),
        val hideNsfwSources: Boolean = true,
        val hideByMetadata: Boolean = true,
        val hideEcchiTags: Boolean = false,
        val nsfwSourceIds: Set<Long> = emptySet(),
    )

    private val nsfwSourceIdsFlow: Flow<Set<Long>> = extensionManager.loadedExtensionsFlow
        .map { extensions ->
            extensions
                .asSequence()
                .filter { it.contentWarning == ContentWarning.NSFW }
                .flatMap { it.sources.asSequence() }
                .map { it.id }
                .toSet()
        }
        .onStart { emit(emptySet()) }
        .distinctUntilChanged()

    private val toggleFlagsFlow: Flow<Triple<Boolean, Boolean, Boolean>> = combine(
        preferences.sfwHideNsfwSources.changes(),
        preferences.sfwHideByMetadata.changes(),
        preferences.sfwHideEcchiTags.changes(),
        ::Triple,
    )

    val rulesFlow: Flow<SfwRules> = combine(
        preferences.sfwModeEnabled.changes(),
        preferences.sfwHiddenCategoryIds.changes(),
        preferences.sfwHiddenMangaIds.changes(),
        toggleFlagsFlow,
        nsfwSourceIdsFlow,
    ) { enabled, rawCats, rawMangas, (hideSources, hideMeta, hideEcchi), nsfwSources ->
        SfwRules(
            enabled = enabled,
            hiddenCategoryIds = rawCats.mapNotNullTo(mutableSetOf()) { it.toLongOrNull() },
            hiddenMangaIds = rawMangas.mapNotNullTo(mutableSetOf()) { it.toLongOrNull() },
            hideNsfwSources = hideSources,
            hideByMetadata = hideMeta,
            hideEcchiTags = hideEcchi,
            nsfwSourceIds = nsfwSources,
        )
    }
        .distinctUntilChanged()

    val hiddenLibraryMangaIdsFlow: Flow<Set<Long>> = rulesFlow
        .flatMapLatest { rules ->
            if (!rules.enabled) {
                flowOf(emptySet())
            } else {
                getLibraryManga.subscribe().map { list ->
                    list.asSequence()
                        .filter { isHidden(it, rules) }
                        .map { it.id }
                        .toSet()
                }
            }
        }
        .distinctUntilChanged()

    fun isHidden(libraryManga: LibraryManga, rules: SfwRules): Boolean {
        return isHidden(libraryManga.manga, libraryManga.categories, rules)
    }

    fun isHidden(manga: Manga, categoryIds: Collection<Long>, rules: SfwRules): Boolean {
        return isMangaHidden(
            mangaId = manga.id,
            sourceId = manga.source,
            categoryIds = categoryIds,
            contentRating = manga.contentRating,
            genres = manga.genre,
            rules = rules,
        )
    }

    companion object {
        private val NSFW_TAGS = setOf(
            "hentai",
            "adult",
            "adulto",
            "smut",
            "erotica",
            "erotico",
            "erótico",
            "pornographic",
            "pornografico",
            "pornográfico",
            "nsfw",
            "18+",
            "+18",
            "r18",
            "r-18",
            "r 18",
            "x-rated",
            "explicit",
            "hardcore",
            "contenido adulto",
            "para adultos",
            "only adults",
            "adults only",
        )

        private val ECCHI_TAGS = setOf(
            "ecchi",
            "suggestive",
            "sugestivo",
            "borderline h",
            "borderline-h",
            "mature",
            "maduro",
            "sexual violence",
        )

        fun isMangaHidden(
            mangaId: Long,
            sourceId: Long,
            categoryIds: Collection<Long>,
            contentRating: ContentRating?,
            genres: List<String>?,
            rules: SfwRules,
        ): Boolean {
            if (!rules.enabled) return false
            if (mangaId in rules.hiddenMangaIds) return true
            if (categoryIds.any { it in rules.hiddenCategoryIds }) return true
            if (rules.hideNsfwSources && sourceId in rules.nsfwSourceIds) return true

            if (rules.hideByMetadata) {
                if (contentRating == ContentRating.Adults) return true
                if (rules.hideEcchiTags && contentRating == ContentRating.Mature) return true

                val normalizedTags = genres.orEmpty()
                    .asSequence()
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                if (normalizedTags.any { it in NSFW_TAGS }) return true
                if (rules.hideEcchiTags && normalizedTags.any { it in ECCHI_TAGS }) return true
            }

            return false
        }
    }
}
