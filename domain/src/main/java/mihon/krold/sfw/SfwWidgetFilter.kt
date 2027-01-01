package mihon.krold.sfw

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.updates.model.UpdatesWithRelations

interface SfwWidgetFilter {
    val sfwStateRevisionFlow: Flow<Any>
    suspend fun filterHistory(items: List<HistoryWithRelations>): List<HistoryWithRelations>
    suspend fun filterUpdates(items: List<UpdatesWithRelations>): List<UpdatesWithRelations>
    suspend fun filterLibrary(items: List<LibraryManga>): List<LibraryManga>
    suspend fun isCategoryHidden(categoryId: Long): Boolean
}
