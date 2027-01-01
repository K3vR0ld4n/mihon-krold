package mihon.krold.widget

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.unit.ColorProvider
import dev.zacsweers.metro.HasMemberInjections
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import mihon.core.metro.metroGraph
import mihon.krold.sfw.SfwWidgetFilter
import mihon.presentation.widget.di.PresentationWidgetGraph
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.presentation.widget.R
import tachiyomi.presentation.widget.WidgetManager
import tachiyomi.presentation.widget.components.CoverHeight
import tachiyomi.presentation.widget.components.CoverWidth
import tachiyomi.presentation.widget.components.LockedWidget
import tachiyomi.presentation.widget.components.UpdatesWidget
import tachiyomi.presentation.widget.util.appWidgetBackgroundRadius
import tachiyomi.presentation.widget.util.calculateRowAndColumnCount

@HasMemberInjections
class RecentHistoryGridGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getHistory: GetHistory

    @Inject private lateinit var securityPreferences: SecurityPreferences

    @Inject private lateinit var sfwWidgetFilter: SfwWidgetFilter

    override val sizeMode = SizeMode.Exact

    @SuppressLint("RestrictedApi")
    private val foreground = ColorProvider(R.color.appwidget_on_secondary_container)

    private val background = ImageProvider(R.drawable.appwidget_background)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.metroGraph<PresentationWidgetGraph>().inject(this)
        val locked = securityPreferences.useAuthenticator.get()
        val containerModifier = GlanceModifier
            .fillMaxSize()
            .background(background)
            .appWidgetBackground()
            .appWidgetBackgroundRadius()

        val manager = GlanceAppWidgetManager(context)
        val (rowCount, columnCount) = manager.getGlanceIds(javaClass)
            .flatMap { manager.getAppWidgetSizes(it) }
            .maxByOrNull { it.height.value * it.width.value }
            ?.calculateRowAndColumnCount(0.dp, 0.dp)
            ?: Pair(1, 4)

        provideContent {
            if (locked) {
                LockedWidget(
                    foreground = foreground,
                    modifier = containerModifier,
                )
                return@provideContent
            }

            val flow = remember(rowCount, columnCount) {
                combine(
                    getHistory.subscribe(""),
                    sfwWidgetFilter.sfwStateRevisionFlow,
                ) { rawHistory, _ ->
                    val visible = sfwWidgetFilter.filterHistory(rawHistory)
                    withContext(Dispatchers.Default) {
                        visible
                            .distinctBy { it.mangaId }
                            .take(rowCount * columnCount)
                            .map { entry ->
                                val bitmap = KroldWidgetUtils.loadCoverBitmap(
                                    context = context,
                                    cover = entry.coverData,
                                    widthDp = CoverWidth.value.toInt(),
                                    heightDp = CoverHeight.value.toInt(),
                                )
                                Pair(entry.mangaId, bitmap)
                            }
                    }
                }
            }
            val data by flow.collectAsState(initial = null)
            UpdatesWidget(
                data = data,
                contentColor = foreground,
                topPadding = 0.dp,
                bottomPadding = 0.dp,
                modifier = containerModifier,
            )
        }
    }
}

class RecentHistoryGridGlanceReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget
        get() = RecentHistoryGridGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetManager.onWidgetEnabled(glanceAppWidget)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetManager.onWidgetDisabled(glanceAppWidget)
    }
}
