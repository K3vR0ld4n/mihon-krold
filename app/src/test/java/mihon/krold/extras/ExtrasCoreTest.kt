package mihon.krold.extras

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import mihon.krold.extras.model.CoverLocaleFilter
import mihon.krold.extras.model.DanbooruOfficialSubtype
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraOrientationFilter
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasFilterState
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.PinterestQueryFocus
import mihon.krold.extras.model.RatingBadgeTone
import mihon.krold.extras.model.ResolvedIdentity
import mihon.krold.extras.network.runSuspendCatching
import mihon.krold.extras.provider.DanbooruProvider
import mihon.krold.extras.provider.PinterestProvider
import mihon.krold.extras.provider.PixivProvider
import mihon.krold.extras.provider.ZerochanProvider
import mihon.krold.extras.resolver.TitleCleaner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

class ExtrasCoreTest {

    @Test
    fun `cleanTitle strips noise brackets but preserves legitimate parentheticals`() {
        TitleCleaner.cleanTitle("[YURI] Hana Ni Arashi") shouldBe "Hana Ni Arashi"
        TitleCleaner.cleanTitle("Meika-san Wa Oshi Korosenai (Manga)") shouldBe "Meika-san Wa Oshi Korosenai"
        TitleCleaner.cleanTitle("Bakemonogatari (Nishio Ishin)", author = "Oh! Great, Nishio Ishin") shouldBe
            "Bakemonogatari"
        TitleCleaner.cleanTitle("HIMAWARI-SAN (SUGANO MANAMI)", author = "Author(s): Sugano Manami") shouldBe
            "HIMAWARI-SAN"
        TitleCleaner.cleanTitle("Karakai Jouzu No (Moto) Takagi-san", author = "Inaba Mifumi") shouldBe
            "Karakai Jouzu No (Moto) Takagi-san"
        TitleCleaner.cleanTitle("Kubo-san wa Boku (Mobu) wo Yurusanai", author = "Yukimori Nene") shouldBe
            "Kubo-san wa Boku (Mobu) wo Yurusanai"
        TitleCleaner.cleanTitle("¿¡Te gusto yo, no mi hija!?") shouldBe "Te gusto yo, no mi hija!?"
    }

    @Test
    fun `f1Similarity rejects long unrelated isekai titles sharing few words`() {
        val exact = TitleCleaner.f1Similarity("Yagate Kimi Ni Naru", "Yagate Kimi ni Naru")
        val unrelated = TitleCleaner.f1Similarity(
            "Yagate Kimi Ni Naru",
            "Yagate Eiyuu ni naru Saikyou Shujinkou ni Tensei Shitakedo, Boku ni wa ni ga Omokatta You desu",
        )
        exact shouldBeGreaterThan 0.95
        unrelated shouldBeLessThan 0.45
    }

    @Test
    fun `detects fan colored and anthology entries`() {
        TitleCleaner.isSpinOffOrFanVariant("Kaguya-sama wa Kokurasetai (Fan Colored)") shouldBe true
        TitleCleaner.isSpinOffOrFanVariant("Bungo stray dogs Comic Anthology") shouldBe true
        TitleCleaner.isSpinOffOrFanVariant("Sono Bisque Doll wa Koi wo Suru") shouldBe false
    }

    @Test
    fun `extracts MangaDex UUID from source url`() {
        TitleCleaner.extractMangaDexUuid("/manga/f40eeb3a-c3a8-404d-a067-ca1831e60088") shouldBe
            "f40eeb3a-c3a8-404d-a067-ca1831e60088"
        TitleCleaner.extractMangaDexUuid("/manga/sono-bisque-doll/") shouldBe null
    }

    @Test
    fun `builds booru candidates from romaji and english titles`() {
        val cands = TitleCleaner.buildBooruCandidates(
            listOf("Bocchi the Rock!", "ぼっち・ざ・ろっく！", "Kaguya-sama: Love is War"),
        )
        cands shouldContain "bocchi_the_rock!"
        cands shouldContain "bocchi_the_rock"
        cands shouldContain "kaguya-sama"
    }

    @Test
    fun `danbooru tag builder respects tag limit and appends free rating metatag`() {
        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.SFW,
            sortOrder = ExtraSortOrder.SCORE,
            tagLimit = 2,
        ) shouldBe "bocchi_the_rock! official_art rating:g,s"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.UNOFFICIAL,
            ratingFilter = ExtraRatingFilter.NSFW,
            sortOrder = ExtraSortOrder.RECENT,
            tagLimit = 2,
        ) shouldBe "bocchi_the_rock! -official_art rating:q,e"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.SFW,
            sortOrder = ExtraSortOrder.SCORE,
            tagLimit = 6,
        ) shouldBe "bocchi_the_rock! official_art order:score rating:g,s"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.GENERAL_ONLY,
            sortOrder = ExtraSortOrder.RECENT,
            staticOnly = true,
            officialSubtype = DanbooruOfficialSubtype.MANGA_COVER,
            tagLimit = 2,
        ) shouldBe "bocchi_the_rock! manga_cover rating:g"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.SENSITIVE_ONLY,
            sortOrder = ExtraSortOrder.SCORE,
            staticOnly = true,
            officialSubtype = DanbooruOfficialSubtype.SCAN,
            tagLimit = 6,
        ) shouldBe "bocchi_the_rock! scan official_art -animated order:score rating:s"
    }

    @Test
    fun `readable rating labels distinguish Danbooru Ecchi from Yandere SFW`() {
        val dbG = ExtraImage("1", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#1", rating = "g")
        val dbS = ExtraImage("2", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#2", rating = "s")
        val dbQ = ExtraImage("3", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#3", rating = "q")
        val dbE = ExtraImage("4", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#4", rating = "e")
        val ydS = ExtraImage("5", ExtraSourceTab.YANDERE, "", "", "", "", null, "#5", rating = "s")
        val cov = ExtraImage("6", ExtraSourceTab.COVERS, "", "", "", "", null, "Vol. 1", rating = "g")

        dbG.readableRatingLabel() shouldBe "SFW"
        dbG.ratingBadgeTone() shouldBe RatingBadgeTone.SAFE
        dbS.readableRatingLabel() shouldBe "Ecchi"
        dbS.ratingBadgeTone() shouldBe RatingBadgeTone.ECCHI
        dbQ.readableRatingLabel() shouldBe "NSFW"
        dbQ.ratingBadgeTone() shouldBe RatingBadgeTone.NSFW
        dbE.readableRatingLabel() shouldBe "18+"
        dbE.ratingBadgeTone() shouldBe RatingBadgeTone.EXPLICIT
        ydS.readableRatingLabel() shouldBe "SFW"
        ydS.ratingBadgeTone() shouldBe RatingBadgeTone.SAFE
        cov.readableRatingLabel() shouldBe null
    }

    @Test
    fun `static image check filters out mp4 and webm posts`() {
        val jpg = ExtraImage("1", ExtraSourceTab.DANBOORU, "", "", "https://a/1.jpg", "", null, "#1")
        val mp4 = ExtraImage("2", ExtraSourceTab.DANBOORU, "", "", "https://a/2.mp4", "", null, "#2")
        val webm = ExtraImage("3", ExtraSourceTab.DANBOORU, "", "", "https://a/3.webm", "", null, "#3")
        val archivedPreview = ExtraImage(
            "4",
            ExtraSourceTab.DANBOORU,
            "",
            "",
            "https://a/4_preview.jpg",
            "",
            null,
            "#4",
            isVideoOrArchive = true,
        )

        val onlyStatic = DanbooruProvider.applyClientFilters(
            listOf(jpg, mp4, webm, archivedPreview),
            ExtraRatingFilter.ALL,
            ExtraSortOrder.RECENT,
            staticOnly = true,
        )
        onlyStatic.map { it.id } shouldBe listOf("1")
    }

    @Test
    fun `hasAdvancedFilters detects per-tab advanced options`() {
        val defaults = ExtrasFilterState()
        defaults.ratingFilter shouldBe ExtraRatingFilter.SFW
        ExtraSourceTab.entries.forEach { tab ->
            defaults.hasAdvancedFilters(tab) shouldBe false
        }

        defaults.copy(coverLocale = CoverLocaleFilter.EN).hasAdvancedFilters(ExtraSourceTab.COVERS) shouldBe true
        defaults.copy(danbooruStaticOnly = true).hasAdvancedFilters(ExtraSourceTab.DANBOORU) shouldBe true
        defaults.copy(orientation = ExtraOrientationFilter.LANDSCAPE)
            .hasAdvancedFilters(ExtraSourceTab.YANDERE) shouldBe true
        defaults.copy(sortOrder = ExtraSortOrder.SCORE).hasAdvancedFilters(ExtraSourceTab.ZEROCHAN) shouldBe true
        defaults.copy(pinterestHdOnly = true).hasAdvancedFilters(ExtraSourceTab.PINTEREST) shouldBe true
    }

    @Test
    fun `formatTagForDisplay converts booru underscores into readable capitalized title`() {
        TitleCleaner.formatTagForDisplay("tensei_shitara_slime_datta_ken") shouldBe
            "Tensei Shitara Slime Datta Ken"
        TitleCleaner.formatTagForDisplay("bocchi_the_rock!") shouldBe
            "Bocchi the Rock!"
        TitleCleaner.formatTagForDisplay("kaguya-sama_wa_kokurasetai") shouldBe
            "Kaguya-sama wa Kokurasetai"
        TitleCleaner.formatTagForDisplay("転生したらスライムだった件") shouldBe
            "転生したらスライムだった件"
        TitleCleaner.formatTagForDisplay("A World Wet with My Fingertips") shouldBe
            "A World Wet with My Fingertips"
    }

    @Test
    fun `compactSimilarity and danbooru token wildcards match romaji spacing variants`() {
        TitleCleaner.compactSimilarity("shichinin_no_nemurihime", "shichinin_no_nemuri_hime") shouldBe 1.0
        TitleCleaner.f1Similarity("7-nin_no_nemuri_hime", "shichinin_no_nemuri_hime") shouldBeGreaterThan 0.60
        TitleCleaner.buildDanbooruTokenWildcards("7-nin_no_nemuri_hime") shouldContain "*nemuri*hime*"
        TitleCleaner.buildDanbooruTokenWildcards("shichinin_no_nemurihime") shouldContain "*shichi*nemuri*"
    }

    @Test
    fun `client-side rating filter and score sort work cleanly`() {
        val sample = listOf(
            ExtraImage("1", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#1", rating = "g", score = 10),
            ExtraImage("2", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#2", rating = "e", score = 90),
            ExtraImage("3", ExtraSourceTab.DANBOORU, "", "", "", "", null, "#3", rating = "s", score = 50),
        )
        val sfwSorted = DanbooruProvider.applyClientFilters(
            sample,
            ExtraRatingFilter.SFW,
            ExtraSortOrder.SCORE,
            appliedServerSide = false,
        )
        sfwSorted.map { it.id } shouldBe listOf("3", "1")

        val nsfwOnly = DanbooruProvider.applyClientFilters(
            sample,
            ExtraRatingFilter.NSFW,
            ExtraSortOrder.RECENT,
            appliedServerSide = false,
        )
        nsfwOnly.map { it.id } shouldBe listOf("2")
    }

    @Test
    fun `extractZerochanJsonObject parses malformed Zerochan response wrapper`() {
        val inner = "{\n  \"items\": [{\"id\": \"1\", \"tags\": [\"Bocchi The Rock!\", \"Official Art\"]}]\n}"
        val raw = "{\n$inner\n<!-- html -->\n}"
        val extracted = ZerochanProvider.extractZerochanJsonObject(raw)
        extracted shouldBe inner
    }

    @Test
    fun `enabledTabs never returns empty and respects per-tab toggles`() {
        val noneEnabled = ExtrasSettings(
            enableCovers = false,
            enableDanbooru = false,
            enableYandere = false,
            enablePixiv = false,
            enableZerochan = false,
            enablePinterest = false,
        )
        noneEnabled.enabledTabs() shouldBe listOf(ExtraSourceTab.COVERS)

        val custom = ExtrasSettings(
            enableCovers = true,
            enableDanbooru = true,
            enableYandere = false,
            enablePixiv = true,
            enableZerochan = false,
            enablePinterest = true,
        )
        custom.enabledTabs() shouldBe listOf(
            ExtraSourceTab.COVERS,
            ExtraSourceTab.DANBOORU,
            ExtraSourceTab.PIXIV,
            ExtraSourceTab.PINTEREST,
        )
    }

    @Test
    fun `resolved identity prefers readable display title and Japanese first for Pixiv`() {
        val id = ResolvedIdentity(
            mangaDexId = "77b76e14-681c-4310-86e7-481ab4637618",
            romaji = "Ore no Yubisaki de Nureru Sekai",
            english = "A World Wet with My Fingertips",
            japanese = "俺の指先で濡れる世界",
        )
        id.displayTitle("Fallback") shouldBe "Ore no Yubisaki de Nureru Sekai"
        id.pixivCandidateTitles("Fallback").first() shouldBe "俺の指先で濡れる世界"
    }

    @Test
    fun `authCacheKeyFor never exposes plaintext credentials and scopes per tab`() {
        val secretKey = "SuperSecretApiKey_98765"
        val secretCookie = "999999_secretPixivSessionToken"
        val settings = ExtrasSettings(
            danbooruUsername = "krold_user",
            danbooruApiKey = secretKey,
            danbooruTagLimit = 6,
            pixivSessionCookie = secretCookie,
        )

        val dbKey = settings.authCacheKeyFor(ExtraSourceTab.DANBOORU)
        val pxKey = settings.authCacheKeyFor(ExtraSourceTab.PIXIV)

        (secretKey in dbKey) shouldBe false
        ("krold_user" in dbKey) shouldBe false
        (secretCookie in pxKey) shouldBe false
        settings.authCacheKeyFor(ExtraSourceTab.COVERS) shouldBe "none"
        settings.authCacheKeyFor(ExtraSourceTab.YANDERE) shouldBe "none"
        settings.authCacheKeyFor(ExtraSourceTab.ZEROCHAN) shouldBe "none"
    }

    @Test
    fun `credential sanitizers strip control chars and prevent header injection`() {
        PixivProvider.sanitizeCookieValue(" 12345_abc\r\nX-Injected: evil\u0000 ") shouldBe
            "12345_abcX-Injected: evil"
        PixivProvider.sanitizeCookieValue("PHPSESSID=abc_123\n") shouldBe "PHPSESSID=abc_123"
        DanbooruProvider.sanitizeHeaderPart("  my_key\r\n ") shouldBe "my_key"
    }

    @Test
    fun `runSuspendCatching rethrows CancellationException and wraps regular errors`() {
        assertThrows<CancellationException> {
            runSuspendCatching { throw CancellationException("cancelled") }
        }
        val failed = runSuspendCatching { throw IOException("network error") }
        failed.isFailure shouldBe true
    }

    @Test
    fun `pinterest query builder applies focus suffixes without duplicating keywords`() {
        PinterestProvider.selectBaseTitle(
            listOf("ぼっち・ざ・ろっく", "Bocchi the Rock!"),
            overrideQuery = null,
        ) shouldBe "Bocchi the Rock!"

        PinterestProvider.buildSearchQuery("Frieren", PinterestQueryFocus.OFFICIAL_ART) shouldBe
            "Frieren official art"
        PinterestProvider.buildSearchQuery("Frieren official art", PinterestQueryFocus.OFFICIAL_ART) shouldBe
            "Frieren official art"
        PinterestProvider.buildSearchQuery("Frieren", PinterestQueryFocus.COVERS) shouldBe
            "Frieren manga cover"
        PinterestProvider.buildSearchQuery("Frieren", PinterestQueryFocus.ALL) shouldBe
            "Frieren manga"
        PinterestProvider.buildSearchQuery("Frieren fanart", PinterestQueryFocus.ALL, isManualOverride = true) shouldBe
            "Frieren fanart"
    }

    @Test
    fun `pinterest parser skips ads and videos extracts orig urls and respects hd filter`() {
        val sampleJson = """
            {
              "resource_response": {
                "bookmark": "NEXT_BM_123",
                "data": {
                  "results": [
                    {
                      "id": "pin_ok_hd",
                      "type": "pin",
                      "is_promoted": false,
                      "grid_title": "Frieren Vol 1",
                      "images": {
                        "474x": {"url": "https://i.pinimg.com/474x/a.jpg", "width": 474, "height": 680},
                        "orig": {"url": "https://i.pinimg.com/originals/a.jpg", "width": 1200, "height": 1700}
                      }
                    },
                    {
                      "id": "pin_small",
                      "type": "pin",
                      "is_promoted": false,
                      "grid_title": "Tiny",
                      "images": {
                        "orig": {"url": "https://i.pinimg.com/originals/b.jpg", "width": 400, "height": 600}
                      }
                    },
                    {
                      "id": "pin_ad",
                      "type": "pin",
                      "is_promoted": true,
                      "images": {
                        "orig": {"url": "https://i.pinimg.com/originals/c.jpg", "width": 1500, "height": 1500}
                      }
                    },
                    {
                      "id": "pin_vid",
                      "type": "pin",
                      "is_promoted": false,
                      "videos": {"video_list": {}},
                      "images": {
                        "orig": {"url": "https://i.pinimg.com/originals/d.jpg", "width": 1500, "height": 1500}
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val allRes = PinterestProvider.parseSearchResponse(
            json = json,
            body = sampleJson,
            searchQuery = "Frieren official art",
            browseUrl = "https://www.pinterest.com/search/pins/?q=Frieren",
            hdOnly = false,
        )
        allRes.items.map { it.id } shouldBe listOf("pin_ok_hd", "pin_small")
        allRes.items.first().thumbUrl shouldBe "https://i.pinimg.com/474x/a.jpg"
        allRes.items.first().originalUrl shouldBe "https://i.pinimg.com/originals/a.jpg"
        allRes.nextCursor shouldBe "NEXT_BM_123"
        allRes.hasMore shouldBe true

        val hdOnlyRes = PinterestProvider.parseSearchResponse(
            json = json,
            body = sampleJson,
            searchQuery = "Frieren official art",
            browseUrl = "https://www.pinterest.com/search/pins/?q=Frieren",
            hdOnly = true,
        )
        hdOnlyRes.items.map { it.id } shouldBe listOf("pin_ok_hd")
    }
}
