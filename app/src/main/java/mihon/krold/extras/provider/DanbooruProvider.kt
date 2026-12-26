package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.TagSuggestion
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.resolver.TitleCleaner
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl

@Inject
@SingleIn(AppScope::class)
class DanbooruProvider(
    private val http: ExtrasHttpClient,
) {

    suspend fun resolveTag(
        candidates: List<String>,
        overrideTag: String? = null,
        settings: ExtrasSettings = ExtrasSettings(),
    ): Pair<String, Int>? {
        val forced = overrideTag?.trim()?.takeIf { it.isNotBlank() }
        if (forced != null) {
            return forced to 0
        }

        val headers = authHeaders(settings)
        for (cand in candidates) {
            val exactUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[category]", "3")
                .addQueryParameter("search[name]", cand)
                .addQueryParameter("limit", "3")
                .build()
                .toString()
            val exact = parseTagList(runCatching { http.getString(exactUrl, headers) }.getOrNull())
                .firstOrNull { it.count > 0 }
            if (exact != null) return exact.name to exact.count

            val aliasUrl = "https://danbooru.donmai.us/tag_aliases.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[antecedent_name]", cand)
                .addQueryParameter("search[status]", "active")
                .addQueryParameter("limit", "3")
                .build()
                .toString()
            val aliasBody = runCatching { http.getString(aliasUrl, headers) }.getOrNull()
            val consequent = parseFirstAliasConsequent(aliasBody)
            if (consequent != null) {
                val cUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                    .addQueryParameter("search[category]", "3")
                    .addQueryParameter("search[name]", consequent)
                    .addQueryParameter("limit", "1")
                    .build()
                    .toString()
                val aliased = parseTagList(runCatching { http.getString(cUrl, headers) }.getOrNull())
                    .firstOrNull { it.count > 0 }
                if (aliased != null) return aliased.name to aliased.count
            }

            if (cand.length >= 8) {
                val wildcard = "*${cand.take(24)}*"
                val wildUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                    .addQueryParameter("search[category]", "3")
                    .addQueryParameter("search[name_matches]", wildcard)
                    .addQueryParameter("search[order]", "count")
                    .addQueryParameter("limit", "5")
                    .build()
                    .toString()
                val best = parseTagList(runCatching { http.getString(wildUrl, headers) }.getOrNull())
                    .firstOrNull { it.count > 0 && TitleCleaner.f1Similarity(cand, it.name) >= 0.60 }
                if (best != null) return best.name to best.count
            }
        }
        return null
    }

    suspend fun fetchPosts(
        tag: String,
        totalTagPosts: Int?,
        page: Int,
        contentType: ExtraContentType,
        ratingFilter: ExtraRatingFilter,
        sortOrder: ExtraSortOrder,
        settings: ExtrasSettings,
    ): ExtraPageResult {
        val queryTags = buildDanbooruTags(
            tag = tag,
            contentType = contentType,
            ratingFilter = ratingFilter,
            sortOrder = sortOrder,
            hasCredentials = settings.hasDanbooruCredentials,
        )

        val limit = if (!settings.hasDanbooruCredentials && ratingFilter != ExtraRatingFilter.ALL) 60 else 30
        val url = "https://danbooru.donmai.us/posts.json".toHttpUrl().newBuilder()
            .addQueryParameter("tags", queryTags)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", limit.toString())
            .build()
            .toString()

        val browseUrl = "https://danbooru.donmai.us/posts".toHttpUrl().newBuilder()
            .addQueryParameter("tags", queryTags)
            .build()
            .toString()

        val body = runCatching { http.getString(url, authHeaders(settings)) }.getOrNull()
            ?: return ExtraPageResult(
                matchedTag = tag,
                totalPosts = totalTagPosts,
                browseUrl = browseUrl,
                note = "Could not connect to Danbooru.",
            )

        val array = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull()
            ?: return ExtraPageResult(
                matchedTag = tag,
                totalPosts = totalTagPosts,
                browseUrl = browseUrl,
            )

        val rawItems = array.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val preview = obj["preview_file_url"]?.jsonPrimitive?.contentOrNull
            val large = obj["large_file_url"]?.jsonPrimitive?.contentOrNull
            val file = obj["file_url"]?.jsonPrimitive?.contentOrNull
            val thumb = preview ?: large ?: file ?: return@mapNotNull null
            val full = large ?: file ?: preview ?: return@mapNotNull null
            val original = file ?: large ?: preview ?: return@mapNotNull null
            val rating = obj["rating"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val width = obj["image_width"]?.jsonPrimitive?.intOrNull ?: 0
            val height = obj["image_height"]?.jsonPrimitive?.intOrNull ?: 0
            val score = obj["score"]?.jsonPrimitive?.intOrNull ?: 0
            val source = obj["source"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }

            ExtraImage(
                id = id,
                source = ExtraSourceTab.DANBOORU,
                thumbUrl = thumb,
                fullUrl = full,
                originalUrl = original,
                postUrl = "https://danbooru.donmai.us/posts/$id",
                externalSourceUrl = source,
                title = "#$id",
                subtitle = if (width > 0 && height > 0) "${width}x$height" else "",
                width = width,
                height = height,
                rating = rating,
                score = score,
            )
        }

        val filtered = applyClientFilters(
            items = rawItems,
            ratingFilter = ratingFilter,
            sortOrder = sortOrder,
            appliedServerSide = settings.hasDanbooruCredentials,
        )

        return ExtraPageResult(
            items = filtered,
            hasMore = array.size >= limit,
            matchedTag = tag,
            totalPosts = totalTagPosts,
            browseUrl = browseUrl,
        )
    }

    suspend fun autocompleteTags(
        query: String,
        artistMode: Boolean,
        settings: ExtrasSettings = ExtrasSettings(),
    ): List<TagSuggestion> {
        val slug = TitleCleaner.toBooruSlug(query)
        if (slug.length < 2) return emptyList()
        val category = if (artistMode) "1" else "3"
        val url = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
            .addQueryParameter("search[category]", category)
            .addQueryParameter("search[name_matches]", "*$slug*")
            .addQueryParameter("search[order]", "count")
            .addQueryParameter("limit", "12")
            .build()
            .toString()
        return parseTagList(runCatching { http.getString(url, authHeaders(settings)) }.getOrNull(), artistMode)
            .filter { it.count > 0 }
    }

    private fun authHeaders(settings: ExtrasSettings): Map<String, String> {
        if (!settings.hasDanbooruCredentials) return emptyMap()
        return mapOf(
            "Authorization" to Credentials.basic(
                settings.danbooruUsername.trim(),
                settings.danbooruApiKey.trim(),
            ),
        )
    }

    private fun parseTagList(body: String?, isArtist: Boolean = false): List<TagSuggestion> {
        if (body.isNullOrBlank()) return emptyList()
        val arr = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = obj["post_count"]?.jsonPrimitive?.intOrNull ?: 0
            TagSuggestion(name = name, count = count, isArtist = isArtist)
        }
    }

    private fun parseFirstAliasConsequent(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val arr = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return null
        return arr.firstOrNull()?.jsonObject?.get("consequent_name")?.jsonPrimitive?.contentOrNull
    }

    companion object {
        fun buildDanbooruTags(
            tag: String,
            contentType: ExtraContentType,
            ratingFilter: ExtraRatingFilter,
            sortOrder: ExtraSortOrder,
            hasCredentials: Boolean,
        ): String {
            val parts = mutableListOf(tag.trim())
            when (contentType) {
                ExtraContentType.OFFICIAL -> parts.add("official_art")
                ExtraContentType.UNOFFICIAL -> parts.add("-official_art")
                ExtraContentType.ALL -> Unit
            }

            // Anonymous Danbooru requests allow at most 2 tags; with an API key we can push
            // rating and score ordering to the server (up to 6 tags).
            if (hasCredentials) {
                when (ratingFilter) {
                    ExtraRatingFilter.SFW -> parts.add("rating:g,s")
                    ExtraRatingFilter.NSFW -> parts.add("rating:q,e")
                    ExtraRatingFilter.ALL -> Unit
                }
                if (sortOrder == ExtraSortOrder.SCORE) {
                    parts.add("order:score")
                }
            } else if (contentType == ExtraContentType.ALL) {
                when (ratingFilter) {
                    ExtraRatingFilter.SFW -> parts.add("rating:g,s")
                    ExtraRatingFilter.NSFW -> parts.add("rating:q,e")
                    ExtraRatingFilter.ALL -> if (sortOrder == ExtraSortOrder.SCORE) parts.add("order:score")
                }
            }
            return parts.joinToString(" ")
        }

        fun applyClientFilters(
            items: List<ExtraImage>,
            ratingFilter: ExtraRatingFilter,
            sortOrder: ExtraSortOrder,
            appliedServerSide: Boolean,
        ): List<ExtraImage> {
            val byRating = when (ratingFilter) {
                ExtraRatingFilter.ALL -> items
                ExtraRatingFilter.SFW -> items.filter { it.isSfw }
                ExtraRatingFilter.NSFW -> items.filter { it.isNsfw }
            }
            return if (!appliedServerSide && sortOrder == ExtraSortOrder.SCORE) {
                byRating.sortedByDescending { it.score }
            } else {
                byRating
            }
        }
    }
}
