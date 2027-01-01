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
        val manualHiddenSourceIds: Set<Long> = emptySet(),
        val customHiddenTags: Set<String> = emptySet(),
        val hideNsfwSources: Boolean = true,
        val hideByMetadata: Boolean = true,
        val hideEcchiTags: Boolean = false,
        val nsfwSourceIds: Set<Long> = emptySet(),
    ) {
        fun allHiddenSourceIds(): Set<Long> {
            if (!enabled) return emptySet()
            return if (hideNsfwSources) {
                nsfwSourceIds + manualHiddenSourceIds
            } else {
                manualHiddenSourceIds
            }
        }
    }

    private data class ExtensionSourceIndex(
        val nsfwSourceIds: Set<Long> = emptySet(),
        val sourceIdsByName: Map<String, Set<Long>> = emptyMap(),
    )

    private val extensionSourceIndexFlow: Flow<ExtensionSourceIndex> = extensionManager.loadedExtensionsFlow
        .map { extensions ->
            val nsfwIds = mutableSetOf<Long>()
            val byName = mutableMapOf<String, MutableSet<Long>>()
            extensions.forEach { ext ->
                val isNsfwExt = ext.contentWarning == ContentWarning.NSFW
                ext.sources.forEach { source ->
                    if (isNsfwExt) nsfwIds.add(source.id)
                    val normalizedName = source.name.trim().lowercase()
                    if (normalizedName.isNotEmpty()) {
                        byName.getOrPut(normalizedName) { mutableSetOf() }.add(source.id)
                    }
                }
            }
            ExtensionSourceIndex(
                nsfwSourceIds = nsfwIds.toSet(),
                sourceIdsByName = byName.mapValues { it.value.toSet() },
            )
        }
        .onStart { emit(ExtensionSourceIndex()) }
        .distinctUntilChanged()

    private val manualSelectionsFlow: Flow<Triple<Set<String>, Set<String>, Set<String>>> = combine(
        preferences.sfwHiddenCategoryIds.changes(),
        preferences.sfwHiddenMangaIds.changes(),
        preferences.sfwHiddenSourceIds.changes(),
        ::Triple,
    )

    private val toggleFlagsFlow: Flow<Triple<Boolean, Boolean, Boolean>> = combine(
        preferences.sfwHideNsfwSources.changes(),
        preferences.sfwHideByMetadata.changes(),
        preferences.sfwHideEcchiTags.changes(),
        ::Triple,
    )

    val rulesFlow: Flow<SfwRules> = combine(
        preferences.sfwModeEnabled.changes(),
        manualSelectionsFlow,
        preferences.sfwCustomHiddenTags.changes(),
        toggleFlagsFlow,
        extensionSourceIndexFlow,
    ) { enabled, (rawCats, rawMangas, rawSources), rawCustomTags, (hideSources, hideMeta, hideEcchi), extIndex ->
        SfwRules(
            enabled = enabled,
            hiddenCategoryIds = rawCats.mapNotNullTo(mutableSetOf()) { it.toLongOrNull() },
            hiddenMangaIds = rawMangas.mapNotNullTo(mutableSetOf()) { it.toLongOrNull() },
            manualHiddenSourceIds = resolveManualHiddenSourceIds(rawSources, extIndex.sourceIdsByName),
            customHiddenTags = parseCustomTags(rawCustomTags),
            hideNsfwSources = hideSources,
            hideByMetadata = hideMeta,
            hideEcchiTags = hideEcchi,
            nsfwSourceIds = extIndex.nsfwSourceIds,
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

        private val CUSTOM_TAG_DELIMITERS = Regex("[,;\\n]+")

        fun resolveManualHiddenSourceIds(
            storedEntries: Set<String>,
            sourceIdsByName: Map<String, Set<Long>>,
        ): Set<Long> {
            if (storedEntries.isEmpty()) return emptySet()
            val resolved = mutableSetOf<Long>()
            storedEntries.forEach { entry ->
                val asId = entry.toLongOrNull()
                if (asId != null) {
                    resolved.add(asId)
                } else {
                    sourceIdsByName[entry.trim().lowercase()]?.let { resolved.addAll(it) }
                }
            }
            return resolved
        }

        fun parseCustomTags(raw: String): Set<String> {
            if (raw.isBlank()) return emptySet()
            return raw.split(CUSTOM_TAG_DELIMITERS)
                .asSequence()
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
        }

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
            if (sourceId in rules.manualHiddenSourceIds) return true
            if (rules.hideNsfwSources && sourceId in rules.nsfwSourceIds) return true

            val normalizedTags = genres.orEmpty()
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }

            if (rules.customHiddenTags.isNotEmpty() && normalizedTags.any { it in rules.customHiddenTags }) {
                return true
            }

            if (rules.hideByMetadata) {
                if (contentRating == ContentRating.Adults) return true
                if (rules.hideEcchiTags && contentRating == ContentRating.Mature) return true

                if (normalizedTags.any { it in NSFW_TAGS }) return true
                if (rules.hideEcchiTags && normalizedTags.any { it in ECCHI_TAGS }) return true
            }

            return false
        }
    }
}
