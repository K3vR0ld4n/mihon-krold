package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraOrientationFilter
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.TagSuggestion
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import mihon.krold.extras.resolver.TitleCleaner
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.i18n.MR
import kotlin.math.abs

@Inject
@SingleIn(AppScope::class)
class YandereProvider(
    private val http: ExtrasHttpClient,
) {

    suspend fun resolveTag(
        candidates: List<String>,
        danbooruTag: String? = null,
        overrideTag: String? = null,
    ): Pair<String, Int>? {
        val forced = overrideTag?.trim()?.takeIf { it.isNotBlank() }
        if (forced != null) return forced to 0

        val ordered = linkedSetOf<String>()
        if (!danbooruTag.isNullOrBlank()) ordered.add(danbooruTag)
        ordered.addAll(candidates)

        for (cand in ordered) {
            val query = cand.take(24)
            val url = "https://yande.re/tag.json".toHttpUrl().newBuilder()
                .addQueryParameter("type", "3")
                .addQueryParameter("name", query)
                .addQueryParameter("order", "count")
                .addQueryParameter("limit", "6")
                .build()
                .toString()
            val tags = parseTagList(runSuspendCatching { http.getString(url) }.getOrNull())
            val exact = tags.firstOrNull { it.name.equals(cand, ignoreCase = true) && it.count > 0 }
            if (exact != null) return exact.name to exact.count

            val fuzzy = tags.firstOrNull { it.count > 0 && TitleCleaner.f1Similarity(cand, it.name) >= 0.65 }
            if (fuzzy != null) return fuzzy.name to fuzzy.count
        }
        return null
    }

    suspend fun fetchPosts(
        tag: String,
        totalTagPosts: Int?,
        page: Int,
        ratingFilter: ExtraRatingFilter,
        sortOrder: ExtraSortOrder,
        orientation: ExtraOrientationFilter = ExtraOrientationFilter.ALL,
        hdOnly: Boolean = false,
    ): ExtraPageResult {
        val tagParts = mutableListOf(tag.trim())
        when (ratingFilter) {
            ExtraRatingFilter.SFW, ExtraRatingFilter.GENERAL_ONLY, ExtraRatingFilter.SENSITIVE_ONLY -> {
                tagParts.add("rating:s")
            }
            ExtraRatingFilter.NSFW -> tagParts.add("-rating:s")
            ExtraRatingFilter.EXPLICIT_ONLY -> tagParts.add("rating:e")
            ExtraRatingFilter.ALL -> Unit
        }
        if (hdOnly) {
            tagParts.add("width:>=1500")
        }
        if (sortOrder == ExtraSortOrder.SCORE) {
            tagParts.add("order:score")
        }
        val queryTags = tagParts.joinToString(" ")

        val limit = if (orientation == ExtraOrientationFilter.ALL) 30 else 50
        val url = "https://yande.re/post.json".toHttpUrl().newBuilder()
            .addQueryParameter("tags", queryTags)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", limit.toString())
            .build()
            .toString()

        val browseUrl = "https://yande.re/post".toHttpUrl().newBuilder()
            .addQueryParameter("tags", queryTags)
            .build()
            .toString()

        val body = runSuspendCatching { http.getString(url) }.getOrNull()
            ?: return ExtraPageResult(
                matchedTag = tag,
                totalPosts = totalTagPosts,
                browseUrl = browseUrl,
                noteRes = MR.strings.krold_extras_note_yandere_error,
            )

        val arr = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull()
            ?: return ExtraPageResult(
                matchedTag = tag,
                totalPosts = totalTagPosts,
                browseUrl = browseUrl,
            )

        val rawItems = arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val preview = obj["preview_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val sample = obj["sample_url"]?.jsonPrimitive?.contentOrNull
            val file = obj["file_url"]?.jsonPrimitive?.contentOrNull
            val rating = obj["rating"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val width = obj["width"]?.jsonPrimitive?.intOrNull ?: 0
            val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
            val score = obj["score"]?.jsonPrimitive?.intOrNull ?: 0
            val source = obj["source"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }

            ExtraImage(
                id = id,
                source = ExtraSourceTab.YANDERE,
                thumbUrl = preview,
                fullUrl = sample ?: file ?: preview,
                originalUrl = file ?: sample ?: preview,
                postUrl = "https://yande.re/post/show/$id",
                externalSourceUrl = source,
                title = "#$id",
                subtitle = if (width > 0 && height > 0) "${width}x$height" else "",
                width = width,
                height = height,
                rating = rating,
                score = score,
            )
        }

        val items = when (orientation) {
            ExtraOrientationFilter.ALL -> rawItems
            ExtraOrientationFilter.PORTRAIT -> rawItems.filter { it.height > it.width }
            ExtraOrientationFilter.LANDSCAPE -> rawItems.filter { it.width > it.height }
            ExtraOrientationFilter.SQUARE -> rawItems.filter {
                it.width > 0 && it.height > 0 && abs(it.width - it.height) <= it.width * 0.15
            }
        }

        val emptyNote = if (items.isEmpty() && (rawItems.isNotEmpty() || (totalTagPosts ?: 0) > 0)) {
            MR.strings.krold_extras_note_filtered_empty
        } else {
            null
        }

        return ExtraPageResult(
            items = items,
            hasMore = arr.size >= limit,
            matchedTag = tag,
            totalPosts = totalTagPosts,
            browseUrl = browseUrl,
            noteRes = emptyNote,
        )
    }

    suspend fun autocompleteTags(query: String, artistMode: Boolean): List<TagSuggestion> {
        val slug = TitleCleaner.toBooruSlug(query)
        if (slug.length < 2) return emptyList()
        val type = if (artistMode) "1" else "3"
        val url = "https://yande.re/tag.json".toHttpUrl().newBuilder()
            .addQueryParameter("type", type)
            .addQueryParameter("name", slug)
            .addQueryParameter("order", "count")
            .addQueryParameter("limit", "12")
            .build()
            .toString()
        return parseTagList(runSuspendCatching { http.getString(url) }.getOrNull(), artistMode)
            .filter { it.count > 0 }
    }

    private fun parseTagList(body: String?, isArtist: Boolean = false): List<TagSuggestion> {
        if (body.isNullOrBlank()) return emptyList()
        val arr = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = obj["count"]?.jsonPrimitive?.intOrNull ?: 0
            TagSuggestion(name = name, count = count, isArtist = isArtist)
        }
    }
}
