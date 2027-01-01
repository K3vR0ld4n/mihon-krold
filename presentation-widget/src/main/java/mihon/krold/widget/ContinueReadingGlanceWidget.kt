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
import androidx.glance.Image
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
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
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
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.i18n.MR
import tachiyomi.presentation.widget.R
import tachiyomi.presentation.widget.WidgetManager
import tachiyomi.presentation.widget.components.LockedWidget
import tachiyomi.presentation.widget.util.appWidgetBackgroundRadius
import tachiyomi.presentation.widget.util.appWidgetInnerRadius

@HasMemberInjections
class ContinueReadingGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getHistory: GetHistory

    @Inject private lateinit var securityPreferences: SecurityPreferences

    @Inject private lateinit var sfwWidgetFilter: SfwWidgetFilter

    override val sizeMode = SizeMode.Exact

    @SuppressLint("RestrictedApi")
    private val foreground = ColorProvider(R.color.appwidget_on_secondary_container)

    @SuppressLint("RestrictedApi")
    private val pillTextColor = ColorProvider(R.color.appwidget_secondary_container)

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
        val maxHeightDp = manager.getGlanceIds(javaClass)
            .flatMap { manager.getAppWidgetSizes(it) }
            .maxOfOrNull { it.height.value }
            ?: 110f
        val maxItemsToPrepare = KroldWidgetUtils.calculateContinueReadingMaxItems(maxHeightDp)

        provideContent {
            if (locked) {
                LockedWidget(
                    foreground = foreground,
                    modifier = containerModifier,
                )
                return@provideContent
            }

            val flow = remember(maxItemsToPrepare) {
                combine(
                    getHistory.subscribe(""),
                    sfwWidgetFilter.sfwStateRevisionFlow,
                ) { rawHistory, _ ->
                    val visible = sfwWidgetFilter.filterHistory(rawHistory)
                    withContext(Dispatchers.Default) {
                        visible
                            .distinctBy { it.mangaId }
                            .take(maxItemsToPrepare)
                            .map { entry ->
                                val coverW = if (maxItemsToPrepare == 1) 66 else 46
                                val coverH = if (maxItemsToPrepare == 1) 98 else 68
                                ContinueItem(
                                    mangaId = entry.mangaId,
                                    chapterId = entry.chapterId,
                                    title = entry.title,
                                    chapterFormatted = KroldWidgetUtils.formatChapterNumber(entry.chapterNumber),
                                    cover = KroldWidgetUtils.loadCoverBitmap(
                                        context = context,
                                        cover = entry.coverData,
                                        widthDp = coverW,
                                        heightDp = coverH,
                                    ),
                                )
                            }
                    }
                }
            }

            val items by flow.collectAsState(initial = null)
            ContinueReadingContent(
                items = items,
                foreground = foreground,
                pillTextColor = pillTextColor,
                modifier = containerModifier,
            )
        }
    }

    private data class ContinueItem(
        val mangaId: Long,
        val chapterId: Long,
        val title: String,
        val chapterFormatted: String,
        val cover: Bitmap?,
    )

    @Composable
    private fun ContinueReadingContent(
        items: List<ContinueItem>?,
        foreground: ColorProvider,
        pillTextColor: ColorProvider,
        modifier: GlanceModifier,
    ) {
        val context = LocalContext.current
        val size = LocalSize.current
        val visibleCount = KroldWidgetUtils.calculateContinueReadingMaxItems(size.height.value)

        Box(
            modifier = modifier.padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                items == null -> CircularProgressIndicator(color = foreground)
                items.isEmpty() -> Text(
                    text = context.stringResource(MR.strings.krold_widget_continue_empty),
                    style = TextStyle(
                        color = foreground,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
                visibleCount <= 1 || items.size == 1 -> {
                    val item = items.first()
                    HeroContinueCard(
                        item = item,
                        foreground = foreground,
                        pillTextColor = pillTextColor,
                    )
                }
                else -> {
                    val shown = items.take(visibleCount)
                    Column(
                        modifier = GlanceModifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        shown.forEachIndexed { index, item ->
                            if (index > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                            CompactContinueRow(
                                item = item,
                                foreground = foreground,
                                pillTextColor = pillTextColor,
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun HeroContinueCard(
        item: ContinueItem,
        foreground: ColorProvider,
        pillTextColor: ColorProvider,
    ) {
        val context = LocalContext.current
        val mangaIntent = KroldWidgetUtils.buildMangaIntent(context, item.mangaId)
        val readerIntent = KroldWidgetUtils.buildReaderIntent(context, item.mangaId, item.chapterId)

        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .clickable(actionStartActivity(mangaIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetCoverThumb(
                cover = item.cover,
                widthDp = 64,
                heightDp = 94,
            )
            Spacer(modifier = GlanceModifier.width(12.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = context.stringResource(MR.strings.krold_widget_continue_label),
                    style = TextStyle(
                        color = foreground,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = item.title,
                    style = TextStyle(
                        color = foreground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 2,
                )
                if (item.chapterFormatted.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = context.stringResource(MR.strings.krold_widget_continue_chapter, item.chapterFormatted),
                        style = TextStyle(
                            color = foreground,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }
                Spacer(modifier = GlanceModifier.height(8.dp))
                Box(
                    modifier = GlanceModifier
                        .background(ImageProvider(R.drawable.appwidget_action_pill))
                        .clickable(actionStartActivity(readerIntent))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "▶ ${context.stringResource(MR.strings.krold_widget_continue_read_btn)}",
                        style = TextStyle(
                            color = pillTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun CompactContinueRow(
        item: ContinueItem,
        foreground: ColorProvider,
        pillTextColor: ColorProvider,
    ) {
        val context = LocalContext.current
        val mangaIntent = KroldWidgetUtils.buildMangaIntent(context, item.mangaId)
        val readerIntent = KroldWidgetUtils.buildReaderIntent(context, item.mangaId, item.chapterId)

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(mangaIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetCoverThumb(
                cover = item.cover,
                widthDp = 42,
                heightDp = 62,
            )
            Spacer(modifier = GlanceModifier.width(10.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        color = foreground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                if (item.chapterFormatted.isNotEmpty()) {
                    Text(
                        text = context.stringResource(MR.strings.krold_widget_continue_chapter, item.chapterFormatted),
                        style = TextStyle(
                            color = foreground,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .background(ImageProvider(R.drawable.appwidget_action_pill))
                    .clickable(actionStartActivity(readerIntent))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "▶",
                    style = TextStyle(
                        color = pillTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun WidgetCoverThumb(
        cover: Bitmap?,
        widthDp: Int,
        heightDp: Int,
    ) {
        Box(
            modifier = GlanceModifier
                .size(width = widthDp.dp, height = heightDp.dp)
                .appWidgetInnerRadius(),
        ) {
            if (cover != null) {
                Image(
                    provider = ImageProvider(cover),
                    contentDescription = null,
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetInnerRadius(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Image(
                    provider = ImageProvider(R.drawable.appwidget_cover_error),
                    contentDescription = null,
                    modifier = GlanceModifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

class ContinueReadingGlanceReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget
        get() = ContinueReadingGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetManager.onWidgetEnabled(glanceAppWidget)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetManager.onWidgetDisabled(glanceAppWidget)
    }
}
