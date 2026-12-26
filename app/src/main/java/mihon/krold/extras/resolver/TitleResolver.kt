package mihon.krold.extras.resolver

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.MangaDexSearchCandidate
import mihon.krold.extras.model.MangaExtraOverride
import mihon.krold.extras.model.ResolvedIdentity
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.domain.manga.model.Manga

@Inject
@SingleIn(AppScope::class)
class TitleResolver(
    private val http: ExtrasHttpClient,
) {

    suspend fun resolve(
        manga: Manga,
        override: MangaExtraOverride? = null,
    ): ResolvedIdentity {
        val rawTitle = override?.manualQuery?.takeIf { it.isNotBlank() } ?: manga.title
        val cleaned = TitleCleaner.cleanTitle(rawTitle, manga.author)

        var mdIdentity: ResolvedIdentity? = null

        val forcedMdId = override?.mangaDexId?.takeIf { it.isNotBlank() }
            ?: TitleCleaner.extractMangaDexUuid(manga.url).takeIf { override?.manualQuery.isNullOrBlank() }

        if (forcedMdId != null) {
            mdIdentity = fetchMangaDexById(forcedMdId)
        }

        if (mdIdentity == null) {
            mdIdentity = searchMangaDex(cleaned, manga.author)
        }

        var alRomaji = ""
        var alEnglish = ""
        var alNative = ""
        var alSynonyms = emptyList<String>()

        val needAniList = mdIdentity == null ||
            mdIdentity.romaji.isBlank() ||
            mdIdentity.japanese.isBlank()

        if (needAniList) {
            val query = mdIdentity?.english?.takeIf { it.isNotBlank() } ?: cleaned
            val al = queryAniList(query)
            if (al != null) {
                alRomaji = al.romaji
                alEnglish = al.english
                alNative = al.native
                alSynonyms = al.synonyms

                if (mdIdentity == null && (alRomaji.isNotBlank() || alEnglish.isNotBlank())) {
                    val retryQuery = alRomaji.ifBlank { alEnglish }
                    mdIdentity = searchMangaDex(retryQuery, manga.author)
                }
            }
        }

        val romaji = mdIdentity?.romaji?.ifBlank { alRomaji } ?: alRomaji
        val english = mdIdentity?.english?.ifBlank { alEnglish } ?: alEnglish
        val japanese = mdIdentity?.japanese?.ifBlank { alNative } ?: alNative
        val allAlts = buildList {
            addAll(manga.altTitles)
            mdIdentity?.let { addAll(it.altTitles) }
            addAll(alSynonyms)
        }.distinct()

        return ResolvedIdentity(
            mangaDexId = mdIdentity?.mangaDexId,
            romaji = romaji,
            english = english,
            japanese = japanese,
            altTitles = allAlts,
        )
    }

    suspend fun searchMangaDexCandidates(query: String): List<MangaDexSearchCandidate> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val url = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
            .addQueryParameter("title", trimmed)
            .addQueryParameter("limit", "10")
            .addQueryParameter("contentRating[]", "safe")
            .addQueryParameter("contentRating[]", "suggestive")
            .addQueryParameter("contentRating[]", "erotica")
            .addQueryParameter("contentRating[]", "pornographic")
            .addQueryParameter("order[followedCount]", "desc")
            .build()
            .toString()
        val body = runSuspendCatching { http.getString(url) }.getOrNull() ?: return emptyList()
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()

        return data.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
            val titles = extractTitles(attrs)
            val mainTitle = titles.english.ifBlank { titles.romaji }.ifBlank { titles.all.firstOrNull().orEmpty() }
            val secondary = titles.romaji.takeIf { it.isNotBlank() && !it.equals(mainTitle, ignoreCase = true) }
                ?: titles.japanese
            val year = attrs["year"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            MangaDexSearchCandidate(
                id = id,
                title = mainTitle.ifBlank { id },
                altTitle = secondary,
                year = year,
            )
        }
    }

    private suspend fun fetchMangaDexById(uuid: String): ResolvedIdentity? {
        val validUuid = TitleCleaner.extractMangaDexUuid(uuid) ?: return null
        val url = "https://api.mangadex.org/manga/$validUuid?includes[]=author&includes[]=artist"
        val body = runSuspendCatching { http.getString(url) }.getOrNull() ?: return null
        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: return null
        return parseMangaDexItem(data)
    }

    private suspend fun searchMangaDex(cleanedTitle: String, author: String?): ResolvedIdentity? {
        val cleanAuthor = TitleCleaner.cleanAuthor(author)
        for (variant in TitleCleaner.searchVariants(cleanedTitle)) {
            val url = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
                .addQueryParameter("title", variant)
                .addQueryParameter("limit", "10")
                .addQueryParameter("contentRating[]", "safe")
                .addQueryParameter("contentRating[]", "suggestive")
                .addQueryParameter("contentRating[]", "erotica")
                .addQueryParameter("contentRating[]", "pornographic")
                .addQueryParameter("includes[]", "author")
                .addQueryParameter("includes[]", "artist")
                .addQueryParameter("order[followedCount]", "desc")
                .build()
                .toString()
            val body = runSuspendCatching { http.getString(url) }.getOrNull() ?: continue
            val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: continue
            val data = root["data"] as? JsonArray ?: continue
            if (data.isEmpty()) continue

            var bestObj: JsonObject? = null
            var bestScore = -1.0

            for (elem in data) {
                val obj = elem.jsonObject
                val attrs = obj["attributes"]?.jsonObject ?: continue
                val titles = extractTitles(attrs)

                var score = 0.0
                for (candidateTitle in titles.all) {
                    if (candidateTitle.equals(cleanedTitle, ignoreCase = true)) {
                        score = maxOf(score, 1.3)
                    } else {
                        score = maxOf(score, TitleCleaner.f1Similarity(cleanedTitle, candidateTitle))
                    }
                }

                if (TitleCleaner.isSpinOffOrFanVariant(titles.primaryJoined)) {
                    score -= 0.45
                }

                if (cleanAuthor != null) {
                    val rels = obj["relationships"] as? JsonArray
                    val hasAuthorMatch = rels?.any { rel ->
                        val rObj = rel.jsonObject
                        val type = rObj["type"]?.jsonPrimitive?.contentOrNull
                        val name = rObj["attributes"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                        (type == "author" || type == "artist") &&
                            TitleCleaner.f1Similarity(cleanAuthor, name) >= 0.45
                    } == true
                    if (hasAuthorMatch) score += 0.45
                }

                if (score > bestScore) {
                    bestScore = score
                    bestObj = obj
                }
            }

            if (bestObj != null && bestScore >= 0.55) {
                return parseMangaDexItem(bestObj)
            }
        }
        return null
    }

    private fun parseMangaDexItem(obj: JsonObject): ResolvedIdentity? {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val attrs = obj["attributes"]?.jsonObject ?: return null
        val titles = extractTitles(attrs)
        return ResolvedIdentity(
            mangaDexId = id,
            romaji = titles.romaji,
            english = titles.english,
            japanese = titles.japanese,
            altTitles = titles.all,
        )
    }

    private fun extractTitles(attrs: JsonObject): ExtractedTitles {
        var romaji = ""
        var english = ""
        var japanese = ""
        val all = linkedSetOf<String>()
        val primaryParts = mutableListOf<String>()

        (attrs["title"] as? JsonObject)?.forEach { (lang, value) ->
            val str = value.jsonPrimitive.contentOrNull.orEmpty()
            if (str.isNotBlank()) {
                all.add(str)
                primaryParts.add(str)
                if (lang == "ja-ro" && romaji.isBlank()) romaji = str
                if (lang == "en" && english.isBlank()) english = str
                if (lang == "ja" && japanese.isBlank()) japanese = str
            }
        }

        (attrs["altTitles"] as? JsonArray)?.forEach { altElem ->
            (altElem as? JsonObject)?.forEach { (lang, value) ->
                val str = value.jsonPrimitive.contentOrNull.orEmpty()
                if (str.isNotBlank()) {
                    all.add(str)
                    if (lang == "ja-ro" && romaji.isBlank()) romaji = str
                    if (lang == "en" && english.isBlank()) english = str
                    if (lang == "ja" && japanese.isBlank()) japanese = str
                }
            }
        }

        if (english.isBlank() && primaryParts.isNotEmpty()) {
            english = primaryParts.first()
        }

        return ExtractedTitles(
            romaji = romaji,
            english = english,
            japanese = japanese,
            primaryJoined = primaryParts.joinToString(" "),
            all = all.toList(),
        )
    }

    private suspend fun queryAniList(query: String): AniListTitles? {
        val reqPayload = AniListRequest(
            query = ANILIST_QUERY,
            variables = AniListVariables(search = query),
        )
        val body = runSuspendCatching {
            http.postJson("https://graphql.anilist.co", http.json.encodeToString(reqPayload))
        }.getOrNull() ?: return null

        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val mediaList = root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray ?: return null
        val first = mediaList.firstOrNull()?.jsonObject ?: return null
        val titleObj = first["title"]?.jsonObject ?: return null

        val romaji = titleObj["romaji"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val english = titleObj["english"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val native = titleObj["native"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val synonyms = (first["synonyms"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            .orEmpty()

        return AniListTitles(
            romaji = romaji,
            english = english,
            native = native,
            synonyms = synonyms,
        )
    }

    private data class ExtractedTitles(
        val romaji: String,
        val english: String,
        val japanese: String,
        val primaryJoined: String,
        val all: List<String>,
    )

    private data class AniListTitles(
        val romaji: String,
        val english: String,
        val native: String,
        val synonyms: List<String>,
    )

    @Serializable
    private class AniListRequest(
        val query: String,
        val variables: AniListVariables,
    )

    @Serializable
    private class AniListVariables(
        val search: String,
    )

    companion object {
        private const val ANILIST_QUERY =
            "query(\$search:String){ Page(perPage:3){ media(search:\$search, type:MANGA){ " +
                "title{ romaji english native } synonyms } } }"
    }
}
