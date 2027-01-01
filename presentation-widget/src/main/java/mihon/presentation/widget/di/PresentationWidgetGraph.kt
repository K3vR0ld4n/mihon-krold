package mihon.presentation.widget.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import mihon.krold.widget.CategoryGridGlanceWidget
import mihon.krold.widget.ContinueReadingGlanceWidget
import mihon.krold.widget.KroldWidgetPreferences
import mihon.krold.widget.RecentHistoryGridGlanceWidget
import tachiyomi.presentation.widget.BaseUpdatesGridGlanceWidget

@ContributesTo(AppScope::class)
interface PresentationWidgetGraph {
    val kroldWidgetPreferences: KroldWidgetPreferences

    fun inject(widget: BaseUpdatesGridGlanceWidget)
    fun inject(widget: ContinueReadingGlanceWidget)
    fun inject(widget: RecentHistoryGridGlanceWidget)
    fun inject(widget: CategoryGridGlanceWidget)
}
