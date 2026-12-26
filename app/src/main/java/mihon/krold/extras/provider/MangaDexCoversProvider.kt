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
        if (mangaDexId.isNullOrBlank()) {
            return ExtraPageResult(
                items = emptyList(),
                noteRes = MR.strings.krold_extras_note_no_mangadex,
            )
        }

        val url = "https://api.mangadex.org/cover".toHttpUrl().newBuilder()
            .addQueryParameter("manga[]", mangaDexId)
            .addQueryParameter("limit", "100")
            .addQueryParameter("order[volume]", "asc")
            .build()
            .toString()

        val body = runCatching { http.getString(url) }.getOrNull()
            ?: return ExtraPageResult(
                browseUrl = "https://mangadex.org/title/$mangaDexId?tab=art",
                noteRes = MR.strings.krold_extras_note_mangadex_error,
            )

        val root = runCatching { http.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return ExtraPageResult(browseUrl = "https://mangadex.org/title/$mangaDexId?tab=art")
        val data = root["data"] as? JsonArray ?: return ExtraPageResult(
            browseUrl = "https://mangadex.org/title/$mangaDexId?tab=art",
        )

        val rawCovers = data.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
            val fileName = attrs["fileName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val volume = attrs["volume"]?.jsonPrimitive?.contentOrNull
            val locale = attrs["locale"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val full = "https://uploads.mangadex.org/covers/$mangaDexId/$fileName"
            val thumb = "$full.512.jpg"
            RawCover(
                image = ExtraImage(
                    id = id,
                    source = ExtraSourceTab.COVERS,
                    thumbUrl = thumb,
                    fullUrl = full,
                    originalUrl = full,
                    postUrl = "https://mangadex.org/title/$mangaDexId?tab=art",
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
            matchedTag = displayTitle?.takeIf { it.isNotBlank() } ?: mangaDexId,
            totalPosts = sorted.size,
            browseUrl = "https://mangadex.org/title/$mangaDexId?tab=art",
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
