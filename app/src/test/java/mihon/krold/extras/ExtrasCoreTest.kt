package mihon.krold.extras

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraImage
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.provider.DanbooruProvider
import mihon.krold.extras.provider.ZerochanProvider
import mihon.krold.extras.resolver.TitleCleaner
import org.junit.jupiter.api.Test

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
    fun `danbooru tag builder respects anonymous 2-tag limit and expands with API key`() {
        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.SFW,
            sortOrder = ExtraSortOrder.SCORE,
            hasCredentials = false,
        ) shouldBe "bocchi_the_rock! official_art"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.UNOFFICIAL,
            ratingFilter = ExtraRatingFilter.NSFW,
            sortOrder = ExtraSortOrder.RECENT,
            hasCredentials = false,
        ) shouldBe "bocchi_the_rock! -official_art"

        DanbooruProvider.buildDanbooruTags(
            tag = "bocchi_the_rock!",
            contentType = ExtraContentType.OFFICIAL,
            ratingFilter = ExtraRatingFilter.SFW,
            sortOrder = ExtraSortOrder.SCORE,
            hasCredentials = true,
        ) shouldBe "bocchi_the_rock! official_art rating:g,s order:score"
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
}
