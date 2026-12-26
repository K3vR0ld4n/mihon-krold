package mihon.krold.extras.provider

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.krold.extras.model.CoverLocaleFilter
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraPageResult
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.network.ExtrasHttpClient
import mihon.krold.extras.network.runSuspendCatching
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class MangaDexCoversProvider(
    private val http: ExtrasHttpClient,
) {

    suspend fun fetchCovers(
        mangaDexId: String?,
        displayTitle: String? = null,
        localeFilter: CoverLocaleFilter = CoverLocaleFilter.ORIGINAL_JA,
    ): ExtraPageResult {
        val cleanId = mangaDexId?.trim()
        if (cleanId.isNullOrBlank() || cleanId.contains('/') || cleanId.contains("..")) {
            return ExtraPageResult(
                items = emptyList(),
                noteRes = MR.strings.krold_extras_note_no_mangadex,
            )
        }

        val url = "https://api.mangadex.org/cover".toHttpUrl().newBuilder()
            .addQueryParameter("manga[]", cleanId)
            .addQueryParameter("limit", "100")
            .addQueryParameter("order[volume]", "asc")
            .build()
            .toString()

        val mangaBrowseUrl = "https://mangadex.org/title".toHttpUrl().newBuilder()
            .addPathSegment(cleanId)
            .addQueryParameter("tab", "art")
            .build()
            .toString()

        val body = runSuspendCatching { http.getString(url) }.getOrNull()
            ?: return ExtraPageResult(
                browseUrl = mangaBrowseUrl,
                noteRes = MR.strings.krold_extras_note_mangadex_error,
            )

        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return ExtraPageResult(browseUrl = mangaBrowseUrl)
        val data = root["data"] as? JsonArray ?: return ExtraPageResult(
            browseUrl = mangaBrowseUrl,
        )

        val rawCovers = data.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
            val fileName = attrs["fileName"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') && !it.contains("..") }
                ?: return@mapNotNull null
            val volume = attrs["volume"]?.jsonPrimitive?.contentOrNull
            val locale = attrs["locale"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val full = "https://uploads.mangadex.org/covers".toHttpUrl().newBuilder()
                .addPathSegment(cleanId)
                .addPathSegment(fileName)
                .build()
                .toString()
            val thumb = "$full.512.jpg"
            RawCover(
                image = ExtraImage(
                    id = id,
                    source = ExtraSourceTab.COVERS,
                    thumbUrl = thumb,
                    fullUrl = full,
                    originalUrl = full,
                    postUrl = mangaBrowseUrl,
                    title = if (!volume.isNullOrBlank()) "Vol. $volume" else "Cover",
                    subtitle = locale.uppercase(),
                    rating = "g",
                ),
                locale = locale.lowercase(),
                volumeNumber = volume?.toDoubleOrNull() ?: Double.MAX_VALUE,
            )
        }

        val filtered = when (localeFilter) {
            CoverLocaleFilter.ALL -> rawCovers
            CoverLocaleFilter.ORIGINAL_JA -> {
                rawCovers.filter { it.locale == "ja" }.ifEmpty { rawCovers }
            }
            CoverLocaleFilter.EN -> rawCovers.filter { it.locale == "en" }
            CoverLocaleFilter.ES -> rawCovers.filter { it.locale == "es" || it.locale == "es-la" }
        }

        val sorted = filtered.sortedWith(
            compareByDescending<RawCover> { it.locale == "ja" }
                .thenBy { it.volumeNumber },
        ).map { it.image }

        return ExtraPageResult(
            items = sorted,
            hasMore = false,
            matchedTag = displayTitle?.takeIf { it.isNotBlank() } ?: cleanId,
            totalPosts = sorted.size,
            browseUrl = mangaBrowseUrl,
            noteRes = if (sorted.isEmpty() && rawCovers.isNotEmpty()) {
                MR.strings.krold_extras_note_covers_lang_empty
            } else {
                null
            },
        )
    }

    private data class RawCover(
        val image: ExtraImage,
        val locale: String,
        val volumeNumber: Double,
    )
}
