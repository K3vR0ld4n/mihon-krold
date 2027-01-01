package mihon.krold.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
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
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.widget.R
import tachiyomi.presentation.widget.WidgetManager
import tachiyomi.presentation.widget.components.CoverHeight
import tachiyomi.presentation.widget.components.CoverWidth
import tachiyomi.presentation.widget.components.LockedWidget
import tachiyomi.presentation.widget.components.UpdatesMangaCover
import tachiyomi.presentation.widget.util.appWidgetBackgroundRadius
import tachiyomi.presentation.widget.util.calculateRowAndColumnCount

@HasMemberInjections
class CategoryGridGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getLibraryManga: GetLibraryManga

    @Inject private lateinit var getCategories: GetCategories

    @Inject private lateinit var widgetPreferences: KroldWidgetPreferences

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
        val appWidgetId = manager.getAppWidgetId(id)
        val (rowCount, columnCount) = manager.getGlanceIds(javaClass)
            .flatMap { manager.getAppWidgetSizes(it) }
            .maxByOrNull { it.height.value * it.width.value }
            ?.calculateRowAndColumnCount(HEADER_PADDING, 4.dp)
            ?: Pair(1, 4)

        provideContent {
            if (locked) {
                LockedWidget(
                    foreground = foreground,
                    modifier = containerModifier,
                )
                return@provideContent
            }

            val flow = remember(appWidgetId, rowCount, columnCount) {
                combine(
                    widgetPreferences.observeCategoryId(appWidgetId),
                    getCategories.subscribe(),
                    getLibraryManga.subscribe(),
                    sfwWidgetFilter.sfwStateRevisionFlow,
                ) { selectedCategoryId, categories, libraryMangas, _ ->
                    val categoryLabel = if (selectedCategoryId == KroldWidgetPreferences.ALL_LIBRARY_CATEGORY_ID) {
                        context.stringResource(MR.strings.krold_widget_category_all)
                    } else {
                        categories.firstOrNull { it.id == selectedCategoryId }?.name
                            ?: context.stringResource(MR.strings.krold_widget_category_label)
                    }

                    val isHiddenCat = selectedCategoryId != KroldWidgetPreferences.ALL_LIBRARY_CATEGORY_ID &&
                        sfwWidgetFilter.isCategoryHidden(selectedCategoryId)

                    val covers = if (isHiddenCat) {
                        emptyList()
                    } else {
                        val sfwFiltered = sfwWidgetFilter.filterLibrary(libraryMangas)
                        val matching = if (selectedCategoryId == KroldWidgetPreferences.ALL_LIBRARY_CATEGORY_ID) {
                            sfwFiltered
                        } else {
                            sfwFiltered.filter { selectedCategoryId in it.categories }
                        }
                        withContext(Dispatchers.Default) {
                            matching
                                .sortedWith(
                                    compareByDescending<LibraryManga> { it.lastRead }
                                        .thenByDescending { it.unreadCount }
                                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.manga.title },
                                )
                                .take(rowCount * columnCount)
                                .map { libManga ->
                                    val bitmap = KroldWidgetUtils.loadCoverBitmap(
                                        context = context,
                                        cover = libManga.manga.asMangaCover(),
                                        widthDp = CoverWidth.value.toInt(),
                                        heightDp = CoverHeight.value.toInt(),
                                    )
                                    Pair(libManga.id, bitmap)
                                }
                        }
                    }

                    CategoryWidgetData(
                        headerTitle = categoryLabel,
                        covers = covers,
                    )
                }
            }

            val data by flow.collectAsState(initial = null)
            CategoryGridContent(
                data = data,
                foreground = foreground,
                modifier = containerModifier,
            )
        }
    }

    private data class CategoryWidgetData(
        val headerTitle: String,
        val covers: List<Pair<Long, Bitmap?>>,
    )

    @Composable
    private fun CategoryGridContent(
        data: CategoryWidgetData?,
        foreground: ColorProvider,
        modifier: GlanceModifier,
    ) {
        val context = LocalContext.current
        val size = LocalSize.current
        val (rowCount, columnCount) = size.calculateRowAndColumnCount(HEADER_PADDING, 4.dp)

        Column(
            modifier = modifier.padding(top = 8.dp, bottom = 6.dp, start = 6.dp, end = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (data != null) {
                Text(
                    text = data.headerTitle,
                    style = TextStyle(
                        color = foreground,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    data == null -> CircularProgressIndicator(color = foreground)
                    data.covers.isEmpty() -> Text(
                        text = context.stringResource(MR.strings.krold_widget_category_empty),
                        style = TextStyle(
                            color = foreground,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        ),
                    )
                    else -> {
                        Column(
                            modifier = GlanceModifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            (0..<rowCount).forEach { i ->
                                val coverRow = (0..<columnCount).mapNotNull { j ->
                                    data.covers.getOrNull(j + (i * columnCount))
                                }
                                if (coverRow.isNotEmpty()) {
                                    Row(
                                        modifier = GlanceModifier
                                            .padding(vertical = 3.dp)
                                            .fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        coverRow.forEach { (mangaId, cover) ->
                                            Box(
                                                modifier = GlanceModifier.padding(horizontal = 3.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                val intent = KroldWidgetUtils.buildMangaIntent(context, mangaId)
                                                UpdatesMangaCover(
                                                    cover = cover,
                                                    modifier = GlanceModifier.clickable(actionStartActivity(intent)),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private val HEADER_PADDING = 30.dp

        suspend fun updateWidget(context: Context, appWidgetId: Int) {
            val manager = GlanceAppWidgetManager(context)
            runCatching {
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                CategoryGridGlanceWidget().update(context, glanceId)
            }
        }
    }
}

class CategoryGridGlanceReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget
        get() = CategoryGridGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetManager.onWidgetEnabled(glanceAppWidget)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetManager.onWidgetDisabled(glanceAppWidget)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        runCatching {
            context.metroGraph<PresentationWidgetGraph>().kroldWidgetPreferences.removeWidgets(appWidgetIds)
        }
    }
}
