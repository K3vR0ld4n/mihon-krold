package mihon.krold.extras.model

import androidx.compose.runtime.Immutable
import dev.icerock.moko.resources.StringResource
import kotlinx.serialization.Serializable

enum class ExtraSourceTab {
    COVERS,
    DANBOORU,
    YANDERE,
    PIXIV,
    ZEROCHAN,
    PINTEREST,
}

enum class ExtraContentType {
    OFFICIAL,
    UNOFFICIAL,
    ALL,
}

enum class ExtraRatingFilter {
    ALL,
    SFW,
    GENERAL_ONLY,
    SENSITIVE_ONLY,
    NSFW,
    EXPLICIT_ONLY,
}

enum class ExtraSortOrder {
    RECENT,
    SCORE,
}

enum class CoverLocaleFilter {
    ORIGINAL_JA,
    ALL,
    EN,
    ES,
}

enum class ExtraOrientationFilter {
    ALL,
    PORTRAIT,
    LANDSCAPE,
    SQUARE,
}

enum class DanbooruOfficialSubtype {
    ANY,
    MANGA_COVER,
    MAGAZINE_COVER,
    SCAN,
}

enum class PixivWorkType {
    ALL,
    ILLUST_ONLY,
    MANGA_ONLY,
}

enum class PixivSortOrder {
    NEWEST,
    OLDEST,
}

enum class ZerochanSizeFilter {
    ALL,
    LARGE,
    HUGE,
}

enum class PinterestQueryFocus {
    OFFICIAL_ART,
    COVERS,
    ALL,
}

enum class ManualSearchMode {
    MANGA_NAME,
    SERIES_TAG,
    ARTIST_TAG,
}

enum class RatingBadgeTone {
    SAFE,
    ECCHI,
    NSFW,
    EXPLICIT,
}

@Immutable
data class ExtrasFilterState(
    val contentType: ExtraContentType = ExtraContentType.OFFICIAL,
    val ratingFilter: ExtraRatingFilter = ExtraRatingFilter.SFW,
    val sortOrder: ExtraSortOrder = ExtraSortOrder.RECENT,
    val coverLocale: CoverLocaleFilter = CoverLocaleFilter.ORIGINAL_JA,
    val orientation: ExtraOrientationFilter = ExtraOrientationFilter.ALL,
    val yandereHdOnly: Boolean = false,
    val danbooruStaticOnly: Boolean = false,
    val danbooruOfficialSubtype: DanbooruOfficialSubtype = DanbooruOfficialSubtype.ANY,
    val pixivWorkType: PixivWorkType = PixivWorkType.ALL,
    val pixivSortOrder: PixivSortOrder = PixivSortOrder.NEWEST,
    val zerochanSize: ZerochanSizeFilter = ZerochanSizeFilter.ALL,
    val pinterestFocus: PinterestQueryFocus = PinterestQueryFocus.OFFICIAL_ART,
    val pinterestHdOnly: Boolean = false,
) {
    fun hasAdvancedFilters(tab: ExtraSourceTab): Boolean = when (tab) {
        ExtraSourceTab.COVERS -> coverLocale != CoverLocaleFilter.ORIGINAL_JA
        ExtraSourceTab.DANBOORU -> {
            ratingFilter in setOf(
                ExtraRatingFilter.GENERAL_ONLY,
                ExtraRatingFilter.SENSITIVE_ONLY,
                ExtraRatingFilter.EXPLICIT_ONLY,
            ) ||
                sortOrder != ExtraSortOrder.RECENT ||
                danbooruStaticOnly ||
                danbooruOfficialSubtype != DanbooruOfficialSubtype.ANY
        }
        ExtraSourceTab.YANDERE -> {
            ratingFilter == ExtraRatingFilter.EXPLICIT_ONLY ||
                sortOrder != ExtraSortOrder.RECENT ||
                orientation != ExtraOrientationFilter.ALL ||
                yandereHdOnly
        }
        ExtraSourceTab.PIXIV -> {
            pixivWorkType != PixivWorkType.ALL || pixivSortOrder != PixivSortOrder.NEWEST
        }
        ExtraSourceTab.ZEROCHAN -> {
            sortOrder != ExtraSortOrder.RECENT ||
                orientation != ExtraOrientationFilter.ALL ||
                zerochanSize != ZerochanSizeFilter.ALL
        }
        ExtraSourceTab.PINTEREST -> {
            orientation != ExtraOrientationFilter.ALL || pinterestHdOnly
        }
    }

    fun cacheKeyFor(tab: ExtraSourceTab): String = when (tab) {
        ExtraSourceTab.COVERS -> "cov:$coverLocale"
        ExtraSourceTab.DANBOORU -> {
            "db:$contentType|$ratingFilter|$sortOrder|$danbooruStaticOnly|$danbooruOfficialSubtype"
        }
        ExtraSourceTab.YANDERE -> "yd:$ratingFilter|$sortOrder|$orientation|$yandereHdOnly"
        ExtraSourceTab.PIXIV -> "px:$ratingFilter|$pixivWorkType|$pixivSortOrder"
        ExtraSourceTab.ZEROCHAN -> "zc:$contentType|$sortOrder|$orientation|$zerochanSize"
        ExtraSourceTab.PINTEREST -> "pt:$pinterestFocus|$orientation|$pinterestHdOnly"
    }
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
    val isVideoOrArchive: Boolean = false,
) {
    val isSfw: Boolean
        get() = rating.isEmpty() || rating.equals("g", ignoreCase = true) || rating.equals("s", ignoreCase = true)

    val isNsfw: Boolean
        get() = rating.equals("q", ignoreCase = true) || rating.equals("e", ignoreCase = true)

    val isGeneral: Boolean
        get() = if (source == ExtraSourceTab.DANBOORU) {
            rating.equals("g", ignoreCase = true)
        } else {
            isSfw
        }

    val isSensitive: Boolean
        get() = source == ExtraSourceTab.DANBOORU && rating.equals("s", ignoreCase = true)

    val isExplicit: Boolean
        get() = rating.equals("e", ignoreCase = true)

    val isStaticImage: Boolean
        get() {
            if (isVideoOrArchive) return false
            val lower = originalUrl.lowercase()
            return !lower.endsWith(".mp4") && !lower.endsWith(".webm") && !lower.endsWith(".zip")
        }

    fun matchesRating(filter: ExtraRatingFilter): Boolean = when (filter) {
        ExtraRatingFilter.ALL -> true
        ExtraRatingFilter.SFW -> isSfw
        ExtraRatingFilter.GENERAL_ONLY -> isGeneral
        ExtraRatingFilter.SENSITIVE_ONLY -> isSensitive
        ExtraRatingFilter.NSFW -> isNsfw
        ExtraRatingFilter.EXPLICIT_ONLY -> isExplicit
    }

    fun readableRatingLabel(): String? {
        if (source == ExtraSourceTab.COVERS || rating.isBlank()) return null
        return when (rating.lowercase()) {
            "g" -> "SFW"
            "s" -> if (source == ExtraSourceTab.DANBOORU) "Ecchi" else "SFW"
            "q" -> "NSFW"
            "e" -> "18+"
            else -> rating.uppercase()
        }
    }

    fun ratingBadgeTone(): RatingBadgeTone = when (rating.lowercase()) {
        "g" -> RatingBadgeTone.SAFE
        "s" -> if (source == ExtraSourceTab.DANBOORU) RatingBadgeTone.ECCHI else RatingBadgeTone.SAFE
        "q" -> RatingBadgeTone.NSFW
        "e" -> RatingBadgeTone.EXPLICIT
        else -> RatingBadgeTone.SAFE
    }
}

@Immutable
data class ExtraPageResult(
    val items: List<ExtraImage> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
    val matchedTag: String? = null,
    val totalPosts: Int? = null,
    val browseUrl: String? = null,
    val noteRes: StringResource? = null,
)

@Immutable
@Serializable
data class ResolvedIdentity(
    val mangaDexId: String? = null,
    val romaji: String = "",
    val english: String = "",
    val japanese: String = "",
    val altTitles: List<String> = emptyList(),
) {
    fun displayTitle(fallback: String): String {
        return romaji.ifBlank { english }.ifBlank { fallback }
    }

    fun candidateTitles(originalTitle: String): List<String> {
        return buildList {
            if (romaji.isNotBlank()) add(romaji)
            if (english.isNotBlank()) add(english)
            if (originalTitle.isNotBlank()) add(originalTitle)
            addAll(altTitles)
        }.distinct()
    }

    fun pixivCandidateTitles(originalTitle: String): List<String> {
        return buildList {
            if (japanese.isNotBlank()) add(japanese)
            if (romaji.isNotBlank()) add(romaji)
            if (english.isNotBlank()) add(english)
            if (originalTitle.isNotBlank()) add(originalTitle)
            addAll(altTitles)
        }.distinct()
    }
}

@Serializable
data class CachedIdentityEntry(
    val identity: ResolvedIdentity,
    val cachedAtEpochMs: Long,
)

@Immutable
data class TagSuggestion(
    val name: String,
    val count: Int,
    val isArtist: Boolean = false,
    val aliasHint: String? = null,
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
    val pixivQuery: String? = null,
    val zerochanQuery: String? = null,
    val pinterestQuery: String? = null,
)

@Serializable
data class ExtrasSettings(
    val enableCovers: Boolean = true,
    val enableDanbooru: Boolean = true,
    val enableYandere: Boolean = true,
    val enablePixiv: Boolean = true,
    val enableZerochan: Boolean = true,
    val enablePinterest: Boolean = true,
    val showRatingBadges: Boolean = true,
    val danbooruUsername: String = "",
    val danbooruApiKey: String = "",
    val danbooruTagLimit: Int = 2,
    val pixivSessionCookie: String = "",
    val defaultContentType: ExtraContentType = ExtraContentType.OFFICIAL,
    val defaultRatingFilter: ExtraRatingFilter = ExtraRatingFilter.SFW,
    val sfwDefaultMigrated: Boolean = false,
) {
    val hasDanbooruCredentials: Boolean
        get() = danbooruUsername.isNotBlank() && danbooruApiKey.isNotBlank()

    val effectiveDanbooruTagLimit: Int
        get() = if (hasDanbooruCredentials) danbooruTagLimit.coerceAtLeast(2) else 2

    val hasPixivSession: Boolean
        get() = pixivSessionCookie.isNotBlank()

    fun authCacheKeyFor(tab: ExtraSourceTab): String = when (tab) {
        ExtraSourceTab.DANBOORU -> {
            if (hasDanbooruCredentials) {
                "db:${danbooruUsername.hashCode()}:${danbooruApiKey.hashCode()}:$effectiveDanbooruTagLimit"
            } else {
                "db:anon"
            }
        }
        ExtraSourceTab.PIXIV -> {
            if (hasPixivSession) "px:${pixivSessionCookie.hashCode()}" else "px:anon"
        }
        else -> "none"
    }

    fun enabledTabs(): List<ExtraSourceTab> {
        val list = buildList {
            if (enableCovers) add(ExtraSourceTab.COVERS)
            if (enableDanbooru) add(ExtraSourceTab.DANBOORU)
            if (enableYandere) add(ExtraSourceTab.YANDERE)
            if (enablePixiv) add(ExtraSourceTab.PIXIV)
            if (enableZerochan) add(ExtraSourceTab.ZEROCHAN)
            if (enablePinterest) add(ExtraSourceTab.PINTEREST)
        }
        return list.ifEmpty { listOf(ExtraSourceTab.COVERS) }
    }
}
