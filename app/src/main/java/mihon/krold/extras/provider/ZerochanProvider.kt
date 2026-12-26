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
import mihon.krold.extras.model.ExtraOrientationFilter
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ZerochanSizeFilter
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import mihon.krold.extras.resolver.TitleCleaner
import tachiyomi.i18n.MR
import java.net.URLEncoder

@Inject
@SingleIn(AppScope::class)
class ZerochanProvider(
    private val http: ExtrasHttpClient,
) {

    suspend fun fetchPosts(
        candidateTitles: List<String>,
        overrideQuery: String? = null,
        page: Int,
        contentType: ExtraContentType,
        sortOrder: ExtraSortOrder = ExtraSortOrder.RECENT,
        orientation: ExtraOrientationFilter = ExtraOrientationFilter.ALL,
        sizeFilter: ZerochanSizeFilter = ZerochanSizeFilter.ALL,
    ): ExtraPageResult {
        val queries = buildList {
            if (!overrideQuery.isNullOrBlank()) add(overrideQuery.trim())
            candidateTitles
                .filter { it.any { ch -> ch in 'a'..'z' || ch in 'A'..'Z' } && it.length <= 65 }
                .take(3)
                .forEach { add(it) }
        }.distinct()

        val sortParam = if (sortOrder == ExtraSortOrder.SCORE) "fav" else "id"
        val dimParam = when {
            orientation == ExtraOrientationFilter.PORTRAIT -> "portrait"
            orientation == ExtraOrientationFilter.LANDSCAPE -> "landscape"
            orientation == ExtraOrientationFilter.SQUARE -> "square"
            sizeFilter == ZerochanSizeFilter.LARGE -> "large"
            sizeFilter == ZerochanSizeFilter.HUGE -> "huge"
            else -> null
        }

        for (raw in queries) {
            val cleanQuery = raw.replace(Regex("[/:?&#\"~]"), " ").replace(Regex("\\s+"), " ").trim()
            if (cleanQuery.length < 2) continue
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val tagPath = if (contentType == ExtraContentType.OFFICIAL) {
                "$encoded,Official+Art"
            } else {
                encoded
            }
            val dimSuffix = if (dimParam != null) "&d=$dimParam" else ""
            val url = "https://www.zerochan.net/$tagPath?json&l=24&p=$page&s=$sortParam$dimSuffix&strict"
            val browseUrl = "https://www.zerochan.net/$tagPath?s=$sortParam$dimSuffix"

            val body = runSuspendCatching {
                http.getString(url, allowNonSuccessBody = true)
            }.getOrNull() ?: continue
            val jsonSlice = extractZerochanJsonObject(body) ?: continue
            val root = runCatching { http.json.parseToJsonElement(jsonSlice).jsonObject }.getOrNull() ?: continue
            val itemsArray = root["items"] as? JsonArray ?: continue
            if (itemsArray.isEmpty()) continue

            val verified = itemsArray.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val thumb = obj["thumbnail"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val primaryTag = obj["tag"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val tagsList = (obj["tags"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
                val allItemTags = tagsList + primaryTag

                val matchesSeries = allItemTags.any { itemTag ->
                    queries.any { ref -> TitleCleaner.f1Similarity(ref, itemTag) >= 0.50 }
                }
                if (!matchesSeries) return@mapNotNull null

                val width = obj["width"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: obj["width"]?.jsonPrimitive?.intOrNull ?: 0
                val height = obj["height"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: obj["height"]?.jsonPrimitive?.intOrNull ?: 0
                val source = obj["source"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }

                ExtraImage(
                    id = id,
                    source = ExtraSourceTab.ZEROCHAN,
                    thumbUrl = thumb,
                    fullUrl = thumb,
                    originalUrl = thumb,
                    postUrl = "https://www.zerochan.net/$id",
                    externalSourceUrl = source,
                    title = primaryTag.ifBlank { "#$id" },
                    subtitle = if (width > 0 && height > 0) "${width}x$height" else "",
                    width = width,
                    height = height,
                    rating = "s",
                    isThumbOnlyInApp = false,
                )
            }

            if (verified.isNotEmpty()) {
                return ExtraPageResult(
                    items = verified,
                    hasMore = itemsArray.size >= 24,
                    matchedTag = cleanQuery,
                    browseUrl = browseUrl,
                )
            }
        }

        return ExtraPageResult(
            items = emptyList(),
            noteRes = MR.strings.krold_extras_note_zerochan_empty,
        )
    }

    /**
     * Resolves display ("large"/"full") and full original ("full") URLs lazily via /<id>?json.
     * Requires a desktop User-Agent (handled by ExtrasHttpClient for zerochan.net).
     */
    suspend fun resolveFullUrls(postId: String): Pair<String, String>? {
        val cleanId = postId.trim()
        if (cleanId.isBlank() || !cleanId.all { it.isDigit() }) return null
        val url = "https://www.zerochan.net/$cleanId?json"
        val body = runSuspendCatching { http.getString(url) }.getOrNull() ?: return null
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val full = root["full"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
        val large = root["large"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
        val bestDisplay = full ?: large ?: return null
        val bestOriginal = full ?: large ?: return null
        return bestDisplay to bestOriginal
    }

    companion object {
        fun extractZerochanJsonObject(body: String): String? {
            val itemsIdx = body.indexOf("\"items\"")
            if (itemsIdx < 0) return null
            val start = body.lastIndexOf('{', itemsIdx)
            if (start < 0) return null

            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until body.length) {
                val ch = body[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\' && inString) {
                    escaped = true
                    continue
                }
                if (ch == '"') {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (ch == '{') {
                        depth++
                    } else if (ch == '}') {
                        depth--
                        if (depth == 0) {
                            return body.substring(start, i + 1)
                        }
                    }
                }
            }
            return null
        }
    }
}
