package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraOrientationFilter
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.PinterestQueryFocus
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.i18n.MR
import java.net.URLEncoder
import kotlin.math.abs

@Inject
@SingleIn(AppScope::class)
class PinterestProvider(
    private val http: ExtrasHttpClient,
) {

    suspend fun fetchPosts(
        candidateTitles: List<String>,
        overrideQuery: String? = null,
        bookmark: String? = null,
        focus: PinterestQueryFocus = PinterestQueryFocus.OFFICIAL_ART,
        orientation: ExtraOrientationFilter = ExtraOrientationFilter.ALL,
        hdOnly: Boolean = false,
    ): ExtraPageResult {
        val hasManualOverride = !overrideQuery.isNullOrBlank()
        val baseTitle = selectBaseTitle(candidateTitles, overrideQuery)
        if (baseTitle.isBlank()) {
            return ExtraPageResult(
                items = emptyList(),
                noteRes = MR.strings.krold_extras_note_pinterest_empty,
            )
        }

        val searchQuery = buildSearchQuery(baseTitle, focus, isManualOverride = hasManualOverride)
        val browseUrl = buildBrowseUrl(searchQuery)
        val sourceUrl = "/search/pins/?q=${URLEncoder.encode(searchQuery, "UTF-8").replace("+", "%20")}"

        val dataJson = buildJsonObject {
            putJsonObject("options") {
                put("query", searchQuery)
                put("scope", "pins")
                put("page_size", PAGE_SIZE)
                put("rs", "typed")
                if (!bookmark.isNullOrBlank()) {
                    putJsonArray("bookmarks") {
                        add(bookmark)
                    }
                }
            }
            putJsonObject("context") {}
        }.toString()

        val url = "https://www.pinterest.com/resource/BaseSearchResource/get/".toHttpUrl().newBuilder()
            .addQueryParameter("source_url", sourceUrl)
            .addQueryParameter("data", dataJson)
            .build()
            .toString()

        val body = runSuspendCatching { http.getString(url, PINTEREST_HEADERS) }.getOrNull()
            ?: return ExtraPageResult(
                matchedTag = searchQuery,
                browseUrl = browseUrl,
                noteRes = MR.strings.krold_extras_note_pinterest_error,
            )

        return parseSearchResponse(
            json = http.json,
            body = body,
            searchQuery = searchQuery,
            browseUrl = browseUrl,
            orientation = orientation,
            hdOnly = hdOnly,
        )
    }

    companion object {
        private const val PAGE_SIZE = 25
        private const val HD_MIN_DIMENSION = 1000
        private const val PINTEREST_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val PINTEREST_HEADERS = mapOf(
            "User-Agent" to PINTEREST_USER_AGENT,
            "Accept" to "application/json",
            "Accept-Language" to "en-US,en;q=0.9",
            "X-Requested-With" to "XMLHttpRequest",
            "X-Pinterest-AppState" to "active",
            "X-Pinterest-PWS-Handler" to "www/search/[scope].js",
            "Referer" to "https://www.pinterest.com/",
        )

        fun buildBrowseUrl(query: String): String {
            return "https://www.pinterest.com/search/pins/".toHttpUrl().newBuilder()
                .addQueryParameter("q", query.trim())
                .build()
                .toString()
        }

        fun selectBaseTitle(candidateTitles: List<String>, overrideQuery: String?): String {
            val forced = overrideQuery?.trim()?.takeIf { it.isNotBlank() }
            if (forced != null) return forced
            val latin = candidateTitles.firstOrNull { title ->
                title.isNotBlank() &&
                    title.length <= 75 &&
                    title.any { ch -> ch in 'a'..'z' || ch in 'A'..'Z' }
            }
            return (latin ?: candidateTitles.firstOrNull { it.isNotBlank() }).orEmpty().trim()
        }

        fun buildSearchQuery(
            baseTitle: String,
            focus: PinterestQueryFocus,
            isManualOverride: Boolean = false,
        ): String {
            val clean = baseTitle.trim()
            if (clean.isBlank()) return ""
            val lower = clean.lowercase()
            return when (focus) {
                PinterestQueryFocus.OFFICIAL_ART -> {
                    if ("official" in lower) clean else "$clean official art"
                }
                PinterestQueryFocus.COVERS -> {
                    if ("cover" in lower) clean else "$clean manga cover"
                }
                PinterestQueryFocus.ALL -> {
                    if (isManualOverride || "manga" in lower || "anime" in lower) {
                        clean
                    } else {
                        "$clean manga"
                    }
                }
            }
        }

        fun parseSearchResponse(
            json: Json,
            body: String,
            searchQuery: String,
            browseUrl: String,
            orientation: ExtraOrientationFilter = ExtraOrientationFilter.ALL,
            hdOnly: Boolean = false,
        ): ExtraPageResult {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return ExtraPageResult(
                    matchedTag = searchQuery,
                    browseUrl = browseUrl,
                    noteRes = MR.strings.krold_extras_note_pinterest_error,
                )

            val response = root["resource_response"]?.jsonObject
                ?: return ExtraPageResult(
                    matchedTag = searchQuery,
                    browseUrl = browseUrl,
                    noteRes = MR.strings.krold_extras_note_pinterest_error,
                )

            val rawBookmark = response["bookmark"]?.jsonPrimitive?.contentOrNull?.trim()
            val nextBookmark = rawBookmark?.takeIf { it.isNotBlank() && it != "-end-" }
            val results = response["data"]?.jsonObject?.get("results") as? JsonArray
                ?: return ExtraPageResult(
                    matchedTag = searchQuery,
                    browseUrl = browseUrl,
                    noteRes = MR.strings.krold_extras_note_pinterest_empty,
                )

            val rawItems = results.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull
                if (type != null && type != "pin") return@mapNotNull null
                if (obj["is_promoted"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
                if (obj["promoted_is_lead_ad"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
                if (obj["is_video"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
                if (obj["videos"] is JsonObject) return@mapNotNull null

                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains("..") }
                    ?: return@mapNotNull null

                val images = obj["images"] as? JsonObject ?: return@mapNotNull null
                val origObj = images["orig"] as? JsonObject
                val size736Obj = images["736x"] as? JsonObject
                val size474Obj = images["474x"] as? JsonObject
                val size236Obj = images["236x"] as? JsonObject

                val origUrl = origObj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                val url736 = size736Obj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                val url474 = size474Obj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                val url236 = size236Obj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }

                val thumbUrl = url474 ?: url236 ?: url736 ?: origUrl ?: return@mapNotNull null
                val originalUrl = origUrl ?: url736 ?: url474 ?: thumbUrl
                val fullUrl = origUrl ?: url736 ?: thumbUrl

                val width = origObj?.get("width")?.jsonPrimitive?.intOrNull
                    ?: size736Obj?.get("width")?.jsonPrimitive?.intOrNull ?: 0
                val height = origObj?.get("height")?.jsonPrimitive?.intOrNull
                    ?: size736Obj?.get("height")?.jsonPrimitive?.intOrNull ?: 0

                val title = obj["grid_title"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: obj["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                    ?: "Pin"

                val postUrl = "https://www.pinterest.com/pin".toHttpUrl().newBuilder()
                    .addPathSegment(id)
                    .build()
                    .toString()
                val sourceLink = obj["link"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

                ExtraImage(
                    id = id,
                    source = ExtraSourceTab.PINTEREST,
                    thumbUrl = thumbUrl,
                    fullUrl = fullUrl,
                    originalUrl = originalUrl,
                    postUrl = postUrl,
                    externalSourceUrl = sourceLink,
                    title = title.take(60),
                    subtitle = if (width > 0 && height > 0) "${width}x$height" else "",
                    width = width,
                    height = height,
                    rating = "g",
                )
            }

            var filtered = when (orientation) {
                ExtraOrientationFilter.ALL -> rawItems
                ExtraOrientationFilter.PORTRAIT -> rawItems.filter { it.height > it.width }
                ExtraOrientationFilter.LANDSCAPE -> rawItems.filter { it.width > it.height }
                ExtraOrientationFilter.SQUARE -> rawItems.filter {
                    it.width > 0 && it.height > 0 && abs(it.width - it.height) <= it.width * 0.15
                }
            }
            if (hdOnly) {
                filtered = filtered.filter { maxOf(it.width, it.height) >= HD_MIN_DIMENSION }
            }

            val emptyNote = when {
                filtered.isNotEmpty() -> null
                rawItems.isNotEmpty() -> MR.strings.krold_extras_note_filtered_empty
                else -> MR.strings.krold_extras_note_pinterest_empty
            }

            return ExtraPageResult(
                items = filtered,
                hasMore = nextBookmark != null && results.isNotEmpty(),
                nextCursor = nextBookmark,
                matchedTag = searchQuery,
                browseUrl = browseUrl,
                noteRes = emptyNote,
            )
        }
    }
}
