package tachiyomi.presentation.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZoneContext
import logcat.LogPriority
import mihon.krold.sfw.SfwWidgetFilter
import mihon.krold.widget.CategoryGridGlanceWidget
import mihon.krold.widget.ContinueReadingGlanceWidget
import mihon.krold.widget.RecentHistoryGridGlanceWidget
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.updates.interactor.GetUpdates

@Inject
class WidgetManager(
    private val getUpdates: GetUpdates,
    private val getHistory: GetHistory,
    private val getLibraryManga: GetLibraryManga,
    private val getCategories: GetCategories,
    private val securityPreferences: SecurityPreferences,
    private val sfwWidgetFilter: SfwWidgetFilter,
    private val timeZoneContext: TimeZoneContext,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    context(context: Context)
    fun init(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            val manager = GlanceAppWidgetManager(context)
            val placed = allWidgets.filter { manager.getGlanceIds(it.javaClass).isNotEmpty() }
            placedWidgets.update { it + placed.map { widget -> widget.javaClass } }
        }

        // Only watch updates while an updates widget is on the home screen
        placedWidgets
            .map { placed -> updatesWidgets.any { it.javaClass in placed } }
            .distinctUntilChanged()
            .flatMapLatest { hasWidgets ->
                if (hasWidgets) {
                    combine(
                        getUpdates.subscribe(
                            read = false,
                            after = BaseUpdatesGridGlanceWidget.dateLimit(timeZoneContext.currentTimeZone()),
                        ),
                        securityPreferences.useAuthenticator.changes(),
                        sfwWidgetFilter.sfwStateRevisionFlow,
                        ::Triple,
                    )
                } else {
                    emptyFlow()
                }
            }
            .distinctUntilChanged { old, new ->
                old.second == new.second &&
                    old.third == new.third &&
                    old.first.map { it.chapterId }.toSet() == new.first.map { it.chapterId }.toSet()
            }
            .onEach {
                updateWidgetsSafely(context, updatesWidgets)
            }
            .flowOn(Dispatchers.Default)
            .launchIn(scope)

        // Only watch reading history while Continue Reading or Recently Read widget is placed
        placedWidgets
            .map { placed -> historyWidgets.any { it.javaClass in placed } }
            .distinctUntilChanged()
            .flatMapLatest { hasWidgets ->
                if (hasWidgets) {
                    combine(
                        getHistory.subscribe(""),
                        securityPreferences.useAuthenticator.changes(),
                        sfwWidgetFilter.sfwStateRevisionFlow,
                        ::Triple,
                    )
                } else {
                    emptyFlow()
                }
            }
            .distinctUntilChanged { old, new ->
                old.second == new.second &&
                    old.third == new.third &&
                    old.first.take(12).map { it.mangaId to it.chapterId } ==
                    new.first.take(12).map { it.mangaId to it.chapterId }
            }
            .onEach {
                updateWidgetsSafely(context, historyWidgets)
            }
            .flowOn(Dispatchers.Default)
            .launchIn(scope)

        // Only watch library & categories while a Category widget is placed
        placedWidgets
            .map { placed -> categoryWidgets.any { it.javaClass in placed } }
            .distinctUntilChanged()
            .flatMapLatest { hasWidgets ->
                if (hasWidgets) {
                    combine(
                        getLibraryManga.subscribe(),
                        getCategories.subscribe(),
                        securityPreferences.useAuthenticator.changes(),
                        sfwWidgetFilter.sfwStateRevisionFlow,
                    ) { lib, cats, auth, sfw ->
                        listOf(
                            lib.map { it.id to it.lastRead },
                            cats.map { it.id to it.name },
                            auth,
                            sfw,
                        )
                    }
                } else {
                    emptyFlow()
                }
            }
            .distinctUntilChanged()
            .onEach {
                updateWidgetsSafely(context, categoryWidgets)
            }
            .flowOn(Dispatchers.Default)
            .launchIn(scope)
    }

    private suspend fun updateWidgetsSafely(context: Context, targets: List<GlanceAppWidget>) {
        val active = placedWidgets.value
        targets
            .filter { it.javaClass in active }
            .forEach { widget ->
                try {
                    widget.updateAll(context)
                } catch (e: Exception) {
                    this.logcat(LogPriority.ERROR, e) { "Failed to update widget ${widget.javaClass.simpleName}" }
                }
            }
    }

    companion object {
        private val updatesWidgets: List<GlanceAppWidget>
            get() = listOf(UpdatesGridGlanceWidget(), UpdatesGridCoverScreenGlanceWidget())

        private val historyWidgets: List<GlanceAppWidget>
            get() = listOf(ContinueReadingGlanceWidget(), RecentHistoryGridGlanceWidget())

        private val categoryWidgets: List<GlanceAppWidget>
            get() = listOf(CategoryGridGlanceWidget())

        private val allWidgets: List<GlanceAppWidget>
            get() = updatesWidgets + historyWidgets + categoryWidgets

        private val placedWidgets = MutableStateFlow(emptySet<Class<out GlanceAppWidget>>())

        internal fun onWidgetEnabled(widget: GlanceAppWidget) {
            placedWidgets.update { it + widget.javaClass }
        }

        internal fun onWidgetDisabled(widget: GlanceAppWidget) {
            placedWidgets.update { it - widget.javaClass }
        }
    }
}
