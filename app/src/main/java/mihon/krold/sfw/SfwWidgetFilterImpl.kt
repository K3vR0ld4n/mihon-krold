package mihon.krold.sfw

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.updates.model.UpdatesWithRelations

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class SfwWidgetFilterImpl(
    private val engine: SfwFilterEngine,
    private val getManga: GetManga,
) : SfwWidgetFilter {

    override val sfwStateRevisionFlow: Flow<Any>
        get() = engine.rulesFlow

    override suspend fun filterHistory(items: List<HistoryWithRelations>): List<HistoryWithRelations> {
        val rules = engine.rulesFlow.first()
        if (!rules.enabled) return items
        val hiddenLibraryIds = engine.hiddenLibraryMangaIdsFlow.first()
        val hiddenSources = rules.allHiddenSourceIds()
        val needsMetadataLookup = rules.hideByMetadata || rules.customHiddenTags.isNotEmpty()
        return items.filterNot { entry ->
            when {
                entry.mangaId in hiddenLibraryIds -> true
                entry.mangaId in rules.hiddenMangaIds -> true
                entry.coverData.sourceId in hiddenSources -> true
                needsMetadataLookup -> {
                    val manga = getManga.await(entry.mangaId)
                    manga != null && engine.isHidden(manga, emptyList(), rules)
                }
                else -> false
            }
        }
    }

    override suspend fun filterUpdates(items: List<UpdatesWithRelations>): List<UpdatesWithRelations> {
        val hiddenLibraryIds = engine.hiddenLibraryMangaIdsFlow.first()
        if (hiddenLibraryIds.isEmpty()) return items
        return items.filterNot { it.mangaId in hiddenLibraryIds }
    }

    override suspend fun filterLibrary(items: List<LibraryManga>): List<LibraryManga> {
        val rules = engine.rulesFlow.first()
        if (!rules.enabled) return items
        return items.filterNot { engine.isHidden(it, rules) }
    }

    override suspend fun isCategoryHidden(categoryId: Long): Boolean {
        val rules = engine.rulesFlow.first()
        return rules.enabled && categoryId in rules.hiddenCategoryIds
    }
}
