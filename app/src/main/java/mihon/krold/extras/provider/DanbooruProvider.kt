package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.DanbooruOfficialSubtype
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.TagSuggestion
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import mihon.krold.extras.resolver.TitleCleaner
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class DanbooruProvider(
    private val http: ExtrasHttpClient,
) {

    data class AuthTestResult(
        val valid: Boolean,
        val username: String = "",
        val levelName: String = "",
        val tagLimit: Int = 2,
    )

    suspend fun verifyCredentials(username: String, apiKey: String): AuthTestResult {
        val u = sanitizeHeaderPart(username)
        val k = sanitizeHeaderPart(apiKey)
        if (u.isBlank() || k.isBlank()) return AuthTestResult(valid = false)
        val headers = mapOf("Authorization" to Credentials.basic(u, k))
        val body = runSuspendCatching {
            http.getString("https://danbooru.donmai.us/profile.json", headers, noCache = true)
        }.getOrNull() ?: return AuthTestResult(valid = false)
        val obj = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return AuthTestResult(valid = false)
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return AuthTestResult(valid = false)
        if (id <= 0) return AuthTestResult(valid = false)
        val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { u }
        val level = obj["level"]?.jsonPrimitive?.intOrNull ?: 20
        val levelName = obj["level_string"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: when {
                level >= 31 -> "Platinum"
                level >= 30 -> "Gold"
                else -> "Member"
            }
        val tagLimit = obj["tag_query_limit"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(2) ?: 2
        return AuthTestResult(
            valid = true,
            username = name,
            levelName = levelName,
            tagLimit = tagLimit,
        )
    }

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
            val exact = parseTagList(getWithAuthFallback(exactUrl, headers))
                .firstOrNull { it.count > 0 }
            if (exact != null) return exact.name to exact.count

            val aliasUrl = "https://danbooru.donmai.us/tag_aliases.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[antecedent_name]", cand)
                .addQueryParameter("search[status]", "active")
                .addQueryParameter("limit", "3")
                .build()
                .toString()
            val aliasBody = getWithAuthFallback(aliasUrl, headers)
            val consequent = parseFirstAliasConsequent(aliasBody)
            if (consequent != null) {
                val cUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                    .addQueryParameter("search[category]", "3")
                    .addQueryParameter("search[name]", consequent)
                    .addQueryParameter("limit", "1")
                    .build()
                    .toString()
                val aliased = parseTagList(getWithAuthFallback(cUrl, headers))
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
                val best = parseTagList(getWithAuthFallback(wildUrl, headers))
                    .firstOrNull {
                        it.count > 0 && maxOf(
                            TitleCleaner.f1Similarity(cand, it.name),
                            TitleCleaner.compactSimilarity(cand, it.name),
                        ) >= 0.60
                    }
                if (best != null) return best.name to best.count
            }
        }

        // Second pass: split distinctive tokens with wildcards so romaji variations
        // (e.g. "7-nin_no_nemuri_hime" / "shichinin_no_nemurihime" -> "shichinin_no_nemuri_hime") match.
        val triedPatterns = mutableSetOf<String>()
        for (cand in candidates.take(4)) {
            for (pattern in TitleCleaner.buildDanbooruTokenWildcards(cand)) {
                if (triedPatterns.size >= 4 || !triedPatterns.add(pattern)) continue
                val wildUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                    .addQueryParameter("search[category]", "3")
                    .addQueryParameter("search[name_matches]", pattern)
                    .addQueryParameter("search[order]", "count")
                    .addQueryParameter("limit", "10")
                    .build()
                    .toString()
                val best = parseTagList(getWithAuthFallback(wildUrl, headers))
                    .filter { it.count > 0 }
                    .maxByOrNull { tag ->
                        candidates.maxOf { ref ->
                            maxOf(
                                TitleCleaner.f1Similarity(ref, tag.name),
                                TitleCleaner.compactSimilarity(ref, tag.name),
                            )
                        }
                    }
                if (best != null) {
                    val bestScore = candidates.maxOf { ref ->
                        maxOf(
                            TitleCleaner.f1Similarity(ref, best.name),
                            TitleCleaner.compactSimilarity(ref, best.name),
                        )
                    }
                    if (bestScore >= 0.72) {
                        return best.name to best.count
                    }
                }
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
        staticOnly: Boolean,
        officialSubtype: DanbooruOfficialSubtype,
        settings: ExtrasSettings,
    ): ExtraPageResult {
        val tagLimit = settings.effectiveDanbooruTagLimit
        val queryTags = buildDanbooruTags(
            tag = tag,
            contentType = contentType,
            ratingFilter = ratingFilter,
            sortOrder = sortOrder,
            staticOnly = staticOnly,
            officialSubtype = officialSubtype,
            tagLimit = tagLimit,
        )
        // Browser opens without Danbooru cookies, so cap browseUrl at 2 counted tags + free rating metatag.
        val browseTags = buildDanbooruTags(
            tag = tag,
            contentType = contentType,
            ratingFilter = ratingFilter,
            sortOrder = sortOrder,
            staticOnly = staticOnly,
            officialSubtype = officialSubtype,
            tagLimit = 2,
        )

        val limit = if (tagLimit <= 2 && (staticOnly || sortOrder == ExtraSortOrder.SCORE)) {
            60
        } else {
            30
        }
        val url = "https://danbooru.donmai.us/posts.json".toHttpUrl().newBuilder()
            .addQueryParameter("tags", queryTags)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", limit.toString())
            .build()
            .toString()

        val browseUrl = "https://danbooru.donmai.us/posts".toHttpUrl().newBuilder()
            .addQueryParameter("tags", browseTags)
            .build()
            .toString()

        val authHdrs = authHeaders(settings)
        val body = runSuspendCatching { http.getString(url, authHdrs) }.getOrNull()
            ?: if (authHdrs.isNotEmpty()) {
                // Retry unauthenticated with 2-tag limit if stored credentials failed (e.g. revoked key).
                val fallbackUrl = "https://danbooru.donmai.us/posts.json".toHttpUrl().newBuilder()
                    .addQueryParameter("tags", browseTags)
                    .addQueryParameter("page", page.toString())
                    .addQueryParameter("limit", limit.toString())
                    .build()
                    .toString()
                runSuspendCatching { http.getString(fallbackUrl) }.getOrNull()
            } else {
                null
            }
            ?: return ExtraPageResult(
                matchedTag = tag,
                totalPosts = totalTagPosts,
                browseUrl = browseUrl,
                noteRes = MR.strings.krold_extras_note_danbooru_error,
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
            val displayableLarge = large?.takeIf { isDisplayableImageUrl(it) }
            val displayableFile = file?.takeIf { isDisplayableImageUrl(it) }
            val isVideoOrArchive = (file != null && displayableFile == null) ||
                (large != null && displayableLarge == null)
            val full = displayableLarge ?: displayableFile ?: preview ?: return@mapNotNull null
            val original = displayableFile ?: displayableLarge ?: preview ?: return@mapNotNull null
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
                isVideoOrArchive = isVideoOrArchive,
            )
        }

        val filtered = applyClientFilters(
            items = rawItems,
            ratingFilter = ratingFilter,
            sortOrder = sortOrder,
            staticOnly = staticOnly,
            appliedServerSide = tagLimit > 2,
        )

        val emptyNote = when {
            filtered.isNotEmpty() -> null
            rawItems.isNotEmpty() -> MR.strings.krold_extras_note_filtered_empty
            contentType == ExtraContentType.OFFICIAL && (totalTagPosts ?: 0) > 0 -> {
                MR.strings.krold_extras_note_official_empty
            }
            (totalTagPosts ?: 0) > 0 -> MR.strings.krold_extras_note_filtered_empty
            else -> null
        }

        return ExtraPageResult(
            items = filtered,
            hasMore = array.size >= limit,
            matchedTag = tag,
            totalPosts = totalTagPosts,
            browseUrl = browseUrl,
            noteRes = emptyNote,
        )
    }

    suspend fun autocompleteTags(
        query: String,
        artistMode: Boolean,
        settings: ExtrasSettings = ExtrasSettings(),
    ): List<TagSuggestion> {
        val slug = TitleCleaner.toBooruSlug(query)
        if (slug.length < 2) return emptyList()
        val headers = authHeaders(settings)
        val category = if (artistMode) "1" else "3"
        val url = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
            .addQueryParameter("search[category]", category)
            .addQueryParameter("search[name_matches]", "*$slug*")
            .addQueryParameter("search[order]", "count")
            .addQueryParameter("limit", "10")
            .build()
            .toString()
        val direct = parseTagList(getWithAuthFallback(url, headers), artistMode)
            .filter { it.count > 0 }

        if (artistMode || direct.size >= 6) return direct

        val merged = direct.toMutableList()
        val existingNames = merged.mapTo(mutableSetOf()) { it.name }

        val tokenPattern = TitleCleaner.buildDanbooruTokenWildcards(slug).firstOrNull()
        if (tokenPattern != null && merged.size < 4) {
            val tokenUrl = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[category]", category)
                .addQueryParameter("search[name_matches]", tokenPattern)
                .addQueryParameter("search[order]", "count")
                .addQueryParameter("limit", "8")
                .build()
                .toString()
            parseTagList(getWithAuthFallback(tokenUrl, headers), artistMode)
                .filter { it.count > 0 && existingNames.add(it.name) }
                .forEach { merged.add(it) }
        }

        val aliasPattern = "*" + slug.replace('_', '*') + "*"
        val aliasUrl = "https://danbooru.donmai.us/tag_aliases.json".toHttpUrl().newBuilder()
            .addQueryParameter("search[antecedent_name_matches]", aliasPattern)
            .addQueryParameter("search[status]", "active")
            .addQueryParameter("limit", "6")
            .build()
            .toString()
        val aliasSuggestions = parseAliasSuggestions(getWithAuthFallback(aliasUrl, headers))
        aliasSuggestions.filter { existingNames.add(it.name) }.forEach { merged.add(it) }
        return merged
    }

    private suspend fun getWithAuthFallback(url: String, headers: Map<String, String>): String? {
        return runSuspendCatching { http.getString(url, headers) }.getOrNull()
            ?: if (headers.isNotEmpty()) runSuspendCatching { http.getString(url) }.getOrNull() else null
    }

    private fun authHeaders(settings: ExtrasSettings): Map<String, String> {
        if (!settings.hasDanbooruCredentials) return emptyMap()
        val u = sanitizeHeaderPart(settings.danbooruUsername)
        val k = sanitizeHeaderPart(settings.danbooruApiKey)
        if (u.isBlank() || k.isBlank()) return emptyMap()
        return mapOf(
            "Authorization" to Credentials.basic(u, k),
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

    private fun parseAliasSuggestions(body: String?): List<TagSuggestion> {
        if (body.isNullOrBlank()) return emptyList()
        val arr = runCatching { http.json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val consequent = obj["consequent_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val antecedent = obj["antecedent_name"]?.jsonPrimitive?.contentOrNull
            TagSuggestion(name = consequent, count = 0, isArtist = false, aliasHint = antecedent)
        }.distinctBy { it.name }
    }

    companion object {
        fun sanitizeHeaderPart(value: String): String {
            return value.trim().filter { ch -> ch >= ' ' && ch != '\u007F' }
        }

        private fun isDisplayableImageUrl(url: String): Boolean {
            val lower = url.lowercase().substringBefore('?')
            return !lower.endsWith(".mp4") && !lower.endsWith(".webm") && !lower.endsWith(".zip")
        }

        fun buildDanbooruTags(
            tag: String,
            contentType: ExtraContentType,
            ratingFilter: ExtraRatingFilter,
            sortOrder: ExtraSortOrder,
            staticOnly: Boolean = false,
            officialSubtype: DanbooruOfficialSubtype = DanbooruOfficialSubtype.ANY,
            tagLimit: Int = 2,
        ): String {
            val countedParts = mutableListOf(tag.trim())
            val maxTags = tagLimit.coerceAtLeast(2)

            val secondTag = when {
                contentType == ExtraContentType.OFFICIAL && officialSubtype != DanbooruOfficialSubtype.ANY -> {
                    when (officialSubtype) {
                        DanbooruOfficialSubtype.MANGA_COVER -> "manga_cover"
                        DanbooruOfficialSubtype.MAGAZINE_COVER -> "magazine_cover"
                        DanbooruOfficialSubtype.SCAN -> "scan"
                        DanbooruOfficialSubtype.ANY -> "official_art"
                    }
                }
                contentType == ExtraContentType.OFFICIAL -> "official_art"
                contentType == ExtraContentType.UNOFFICIAL -> "-official_art"
                else -> null
            }
            if (secondTag != null && countedParts.size < maxTags) {
                countedParts.add(secondTag)
            }

            if (contentType == ExtraContentType.OFFICIAL &&
                officialSubtype != DanbooruOfficialSubtype.ANY &&
                countedParts.size < maxTags
            ) {
                countedParts.add("official_art")
            }

            if (staticOnly && countedParts.size < maxTags) {
                countedParts.add("-animated")
            }

            if (sortOrder == ExtraSortOrder.SCORE && countedParts.size < maxTags) {
                countedParts.add("order:score")
            }

            // rating: is a free metatag on Danbooru and does not count toward tag_query_limit.
            val ratingTag = when (ratingFilter) {
                ExtraRatingFilter.ALL -> null
                ExtraRatingFilter.SFW -> "rating:g,s"
                ExtraRatingFilter.GENERAL_ONLY -> "rating:g"
                ExtraRatingFilter.SENSITIVE_ONLY -> "rating:s"
                ExtraRatingFilter.NSFW -> "rating:q,e"
                ExtraRatingFilter.EXPLICIT_ONLY -> "rating:e"
            }
            if (ratingTag != null) {
                countedParts.add(ratingTag)
            }

            return countedParts.joinToString(" ")
        }

        fun applyClientFilters(
            items: List<ExtraImage>,
            ratingFilter: ExtraRatingFilter,
            sortOrder: ExtraSortOrder,
            staticOnly: Boolean = false,
            appliedServerSide: Boolean = false,
        ): List<ExtraImage> {
            var list = items.filter { it.matchesRating(ratingFilter) }
            if (staticOnly) {
                list = list.filter { it.isStaticImage }
            }
            return if (!appliedServerSide && sortOrder == ExtraSortOrder.SCORE) {
                list.sortedByDescending { it.score }
            } else {
                list
            }
        }
    }
}
