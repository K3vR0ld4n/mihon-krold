package mihon.krold.extras.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class ExtraSourceTab {
    COVERS,
    DANBOORU,
    YANDERE,
    ZEROCHAN,
}

enum class ExtraContentType {
    OFFICIAL,
    UNOFFICIAL,
    ALL,
}

enum class ExtraRatingFilter {
    ALL,
    SFW,
    NSFW,
}

enum class ExtraSortOrder {
    RECENT,
    SCORE,
}

@Immutable
data class ExtraImage(
    val id: String,
    val source: ExtraSourceTab,
    val thumbUrl: String,
    val fullUrl: String,
    val originalUrl: String,
    val postUrl: String,
    val externalSourceUrl: String? = null,
    val title: String,
    val subtitle: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val rating: String = "",
    val score: Int = 0,
    val isThumbOnlyInApp: Boolean = false,
) {
    val isSfw: Boolean
        get() = rating.isEmpty() || rating.equals("g", ignoreCase = true) || rating.equals("s", ignoreCase = true)

    val isNsfw: Boolean
        get() = rating.equals("q", ignoreCase = true) || rating.equals("e", ignoreCase = true)
}

@Immutable
data class ExtraPageResult(
    val items: List<ExtraImage> = emptyList(),
    val hasMore: Boolean = false,
    val matchedTag: String? = null,
    val totalPosts: Int? = null,
    val browseUrl: String? = null,
    val note: String? = null,
)

@Immutable
data class ResolvedIdentity(
    val mangaDexId: String? = null,
    val romaji: String = "",
    val english: String = "",
    val japanese: String = "",
    val altTitles: List<String> = emptyList(),
) {
    fun candidateTitles(originalTitle: String): List<String> {
        return buildList {
            if (romaji.isNotBlank()) add(romaji)
            if (english.isNotBlank()) add(english)
            if (originalTitle.isNotBlank()) add(originalTitle)
            addAll(altTitles)
        }.distinct()
    }
}

@Immutable
data class TagSuggestion(
    val name: String,
    val count: Int,
    val isArtist: Boolean = false,
)

@Immutable
data class MangaDexSearchCandidate(
    val id: String,
    val title: String,
    val altTitle: String = "",
    val year: Int? = null,
)

@Serializable
data class MangaExtraOverride(
    val mangaDexId: String? = null,
    val manualQuery: String? = null,
    val danbooruTag: String? = null,
    val yandereTag: String? = null,
    val zerochanQuery: String? = null,
)

@Serializable
data class ExtrasSettings(
    val enableZerochan: Boolean = true,
    val danbooruUsername: String = "",
    val danbooruApiKey: String = "",
    val defaultContentType: ExtraContentType = ExtraContentType.OFFICIAL,
    val defaultRatingFilter: ExtraRatingFilter = ExtraRatingFilter.ALL,
) {
    val hasDanbooruCredentials: Boolean
        get() = danbooruUsername.isNotBlank() && danbooruApiKey.isNotBlank()
}
