package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.PixivSortOrder
import mihon.krold.extras.model.PixivWorkType
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.i18n.MR
import java.net.URLEncoder

@Inject
@SingleIn(AppScope::class)
class PixivProvider(
    private val http: ExtrasHttpClient,
) {

    data class SessionTestResult(
        val valid: Boolean,
        val userName: String = "",
    )

    suspend fun verifySession(cookie: String): SessionTestResult {
        val clean = sanitizeCookieValue(cookie)
        if (clean.isBlank()) return SessionTestResult(valid = false)
        val headers = pixivHeaders(ExtrasSettings(pixivSessionCookie = clean))
        val body = runSuspendCatching {
            http.getString(
                "https://www.pixiv.net/touch/ajax/user/self/status",
                headers,
                noCache = true,
            )
        }.getOrNull() ?: return SessionTestResult(valid = false)
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return SessionTestResult(valid = false)
        val userStatus = root["body"]?.jsonObject?.get("user_status")?.jsonObject
            ?: return SessionTestResult(valid = false)
        val loggedIn = userStatus["is_logged_in"]?.jsonPrimitive?.booleanOrNull == true
        if (!loggedIn) return SessionTestResult(valid = false)
        val name = userStatus["user_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return SessionTestResult(valid = true, userName = name)
    }

    suspend fun fetchPosts(
        candidateTitles: List<String>,
        overrideQuery: String? = null,
        page: Int,
        ratingFilter: ExtraRatingFilter,
        workType: PixivWorkType = PixivWorkType.ALL,
        sortOrder: PixivSortOrder = PixivSortOrder.NEWEST,
        settings: ExtrasSettings,
    ): ExtraPageResult {
        val queries = buildList {
            if (!overrideQuery.isNullOrBlank()) add(overrideQuery.trim())
            candidateTitles
                .filter { it.isNotBlank() && it.length <= 60 }
                .take(4)
                .forEach { add(it) }
        }.distinct()

        val headers = pixivHeaders(settings)
        val effectiveRating = when (ratingFilter) {
            ExtraRatingFilter.GENERAL_ONLY, ExtraRatingFilter.SENSITIVE_ONLY -> ExtraRatingFilter.SFW
            ExtraRatingFilter.EXPLICIT_ONLY -> ExtraRatingFilter.NSFW
            else -> ratingFilter
        }
        val isNsfwFilter = effectiveRating == ExtraRatingFilter.NSFW
        val mode = when {
            !settings.hasPixivSession -> "safe"
            isNsfwFilter -> "r18"
            effectiveRating == ExtraRatingFilter.ALL -> "all"
            else -> "safe"
        }
        val orderParam = if (sortOrder == PixivSortOrder.OLDEST) "date" else "date_d"
        val (endpointType, typeParam) = when (workType) {
            PixivWorkType.ALL -> "artworks" to "all"
            PixivWorkType.ILLUST_ONLY -> "illustrations" to "illust_and_ugoira"
            PixivWorkType.MANGA_ONLY -> "manga" to "manga"
        }

        for (query in queries) {
            val encodedPath = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            val browseUrl = "https://www.pixiv.net/tags/$encodedPath/$endpointType"

            val searchModes = if (page == 1) listOf("s_tag", "s_tc") else listOf("s_tag")
            for (sMode in searchModes) {
                val url = "https://www.pixiv.net/ajax/search/$endpointType/$encodedPath".toHttpUrl().newBuilder()
                    .addQueryParameter("word", query)
                    .addQueryParameter("order", orderParam)
                    .addQueryParameter("mode", mode)
                    .addQueryParameter("p", page.toString())
                    .addQueryParameter("s_mode", sMode)
                    .addQueryParameter("type", typeParam)
                    .build()
                    .toString()

                val body = runSuspendCatching { http.getString(url, headers) }.getOrNull() ?: continue
                val parsed = parseSearchResponse(body, effectiveRating) ?: continue
                if (parsed.items.isNotEmpty()) {
                    val noteRes = if (isNsfwFilter && !settings.hasPixivSession) {
                        MR.strings.krold_extras_note_pixiv_r18_auth
                    } else {
                        null
                    }
                    return ExtraPageResult(
                        items = parsed.items,
                        hasMore = parsed.items.size >= 40,
                        matchedTag = query,
                        totalPosts = parsed.total,
                        browseUrl = browseUrl,
                        noteRes = noteRes,
                    )
                }
            }
        }

        val fallbackNoteRes = if (isNsfwFilter && !settings.hasPixivSession) {
            MR.strings.krold_extras_note_pixiv_r18_auth
        } else {
            MR.strings.krold_extras_note_pixiv_empty
        }
        return ExtraPageResult(
            items = emptyList(),
            noteRes = fallbackNoteRes,
        )
    }

    suspend fun resolveFullUrls(
        illustId: String,
        settings: ExtrasSettings,
    ): Pair<String, String>? {
        val cleanId = illustId.trim()
        if (cleanId.isBlank() || !cleanId.all { it.isDigit() }) return null
        val url = "https://www.pixiv.net/ajax/illust/$cleanId"
        val body = runSuspendCatching { http.getString(url, pixivHeaders(settings)) }.getOrNull() ?: return null
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val urls = root["body"]?.jsonObject?.get("urls")?.jsonObject ?: return null
        val regular = urls["regular"]?.jsonPrimitive?.contentOrNull
        val original = urls["original"]?.jsonPrimitive?.contentOrNull
        val bestFull = regular ?: original ?: return null
        val bestOriginal = original ?: regular ?: return null
        return bestFull to bestOriginal
    }

    private fun pixivHeaders(settings: ExtrasSettings): Map<String, String> {
        val map = mutableMapOf(
            "Referer" to "https://www.pixiv.net/",
            "User-Agent" to ExtrasHttpClient.PIXIV_USER_AGENT,
        )
        if (settings.hasPixivSession) {
            val clean = sanitizeCookieValue(settings.pixivSessionCookie)
            if (clean.isNotBlank()) {
                val cookie = if (clean.contains("PHPSESSID=")) clean else "PHPSESSID=$clean"
                map["Cookie"] = cookie
            }
        }
        return map
    }

    private fun parseSearchResponse(body: String, ratingFilter: ExtraRatingFilter): ParsedPixivPage? {
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val bodyObj = root["body"]?.jsonObject ?: return null
        val container = bodyObj["illust"]?.jsonObject
            ?: bodyObj["illustManga"]?.jsonObject
            ?: bodyObj["manga"]?.jsonObject
            ?: return null
        val total = container["total"]?.jsonPrimitive?.intOrNull ?: 0
        val data = container["data"] as? JsonArray ?: return null

        val items = data.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val thumb = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "#$id" }
            val userName = obj["userName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val width = obj["width"]?.jsonPrimitive?.intOrNull ?: 0
            val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
            val xRestrict = obj["xRestrict"]?.jsonPrimitive?.intOrNull ?: 0
            val rating = if (xRestrict == 0) "s" else "e"

            ExtraImage(
                id = id,
                source = ExtraSourceTab.PIXIV,
                thumbUrl = thumb,
                fullUrl = thumb,
                originalUrl = thumb,
                postUrl = "https://www.pixiv.net/artworks/$id",
                title = title,
                subtitle = userName.ifBlank { if (width > 0 && height > 0) "${width}x$height" else "" },
                width = width,
                height = height,
                rating = rating,
            )
        }

        val filtered = items.filter { it.matchesRating(ratingFilter) }
        return ParsedPixivPage(total = total, items = filtered)
    }

    private data class ParsedPixivPage(
        val total: Int,
        val items: List<ExtraImage>,
    )

    companion object {
        fun sanitizeCookieValue(raw: String): String {
            return raw.trim().filter { ch -> ch in '\u0020'..'\u007E' }
        }
    }
}
