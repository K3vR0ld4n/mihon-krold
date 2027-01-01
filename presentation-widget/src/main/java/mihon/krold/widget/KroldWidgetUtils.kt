package mihon.krold.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.transform.RoundedCornersTransformation
import eu.kanade.tachiyomi.util.system.dpToPx
import tachiyomi.core.common.Constants
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.presentation.widget.R

object KroldWidgetUtils {

    fun formatChapterNumber(chapterNumber: Double): String {
        if (chapterNumber < 0.0 || chapterNumber.isNaN() || chapterNumber.isInfinite()) return ""
        return if (chapterNumber % 1.0 == 0.0) {
            chapterNumber.toLong().toString()
        } else {
            chapterNumber.toBigDecimal().stripTrailingZeros().toPlainString()
        }
    }

    fun calculateContinueReadingMaxItems(heightDp: Float): Int {
        return when {
            heightDp < 170f -> 1
            heightDp < 255f -> 2
            heightDp < 340f -> 3
            else -> 4
        }
    }

    fun buildMangaIntent(context: Context, mangaId: Long): Intent {
        return Intent(context, Class.forName(Constants.MAIN_ACTIVITY)).apply {
            action = Constants.SHORTCUT_MANGA
            putExtra(Constants.MANGA_EXTRA, mangaId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addCategory("manga_$mangaId")
        }
    }

    fun buildReaderIntent(context: Context, mangaId: Long, chapterId: Long): Intent {
        return Intent(context, Class.forName(Constants.READER_ACTIVITY)).apply {
            putExtra("manga", mangaId)
            putExtra("chapter", chapterId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addCategory("reader_${mangaId}_$chapterId")
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun loadCoverBitmap(
        context: Context,
        cover: MangaCover,
        widthDp: Int,
        heightDp: Int,
    ): Bitmap? {
        val widthPx = widthDp.dpToPx
        val heightPx = heightDp.dpToPx
        val roundPx = context.resources.getDimension(R.dimen.appwidget_inner_radius)
        val request = ImageRequest.Builder(context)
            .data(cover)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .precision(Precision.EXACT)
            .size(widthPx, heightPx)
            .scale(Scale.FILL)
            .let {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    it.transformations(RoundedCornersTransformation(roundPx))
                } else {
                    it
                }
            }
            .build()
        return context.imageLoader.execute(request)
            .image
            ?.asDrawable(context.resources)
            ?.toBitmap()
    }
}
