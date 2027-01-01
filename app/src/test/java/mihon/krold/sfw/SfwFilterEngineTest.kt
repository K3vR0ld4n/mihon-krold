package mihon.krold.sfw

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.ContentRating

class SfwFilterEngineTest {

    @Test
    fun `disabled SFW mode never hides any manga`() {
        val rules = SfwFilterEngine.SfwRules(
            enabled = false,
            hiddenCategoryIds = setOf(5L),
            hiddenMangaIds = setOf(10L),
            hideNsfwSources = true,
            hideByMetadata = true,
            hideEcchiTags = true,
            nsfwSourceIds = setOf(99L),
        )
        SfwFilterEngine.isMangaHidden(
            mangaId = 10L,
            sourceId = 99L,
            categoryIds = listOf(5L),
            contentRating = ContentRating.Adults,
            genres = listOf("Hentai", "Ecchi"),
            rules = rules,
        ) shouldBe false
    }

    @Test
    fun `hides manga by manual id, hidden category, or NSFW source`() {
        val baseRules = SfwFilterEngine.SfwRules(
            enabled = true,
            hiddenCategoryIds = setOf(7L),
            hiddenMangaIds = setOf(42L),
            hideNsfwSources = true,
            hideByMetadata = false,
            hideEcchiTags = false,
            nsfwSourceIds = setOf(500L),
        )

        SfwFilterEngine.isMangaHidden(42L, 1L, emptyList(), ContentRating.Everyone, listOf("Comedy"), baseRules)
            .shouldBe(true)

        SfwFilterEngine.isMangaHidden(1L, 1L, listOf(2L, 7L), ContentRating.Everyone, listOf("Comedy"), baseRules)
            .shouldBe(true)

        SfwFilterEngine.isMangaHidden(1L, 500L, emptyList(), ContentRating.Everyone, listOf("Comedy"), baseRules)
            .shouldBe(true)

        SfwFilterEngine.isMangaHidden(
            1L,
            500L,
            emptyList(),
            ContentRating.Everyone,
            listOf("Comedy"),
            baseRules.copy(hideNsfwSources = false),
        ) shouldBe false
    }

    @Test
    fun `metadata filter catches Adults and explicit tags without false positives on SFW romance`() {
        val rules = SfwFilterEngine.SfwRules(
            enabled = true,
            hideByMetadata = true,
            hideEcchiTags = false,
        )

        SfwFilterEngine.isMangaHidden(1L, 1L, emptyList(), ContentRating.Adults, emptyList(), rules) shouldBe true
        SfwFilterEngine.isMangaHidden(2L, 1L, emptyList(), null, listOf("Romance", "Hentai"), rules) shouldBe true
        SfwFilterEngine.isMangaHidden(3L, 1L, emptyList(), null, listOf("Erótico", "Drama"), rules) shouldBe true
        SfwFilterEngine.isMangaHidden(4L, 1L, emptyList(), null, listOf("18+", "Action"), rules) shouldBe true

        // Clean SFW romance / Yuri / Slice of Life stays visible
        SfwFilterEngine.isMangaHidden(
            5L,
            1L,
            emptyList(),
            ContentRating.Teen,
            listOf("Romance", "Yuri", "Slice of Life", "Comedy"),
            rules,
        ) shouldBe false

        // Ecchi and Mature stay visible unless hideEcchiTags is enabled
        SfwFilterEngine.isMangaHidden(6L, 1L, emptyList(), ContentRating.Mature, listOf("Ecchi"), rules) shouldBe false

        val strictRules = rules.copy(hideEcchiTags = true)
        SfwFilterEngine.isMangaHidden(6L, 1L, emptyList(), ContentRating.Mature, emptyList(), strictRules)
            .shouldBe(true)
        SfwFilterEngine.isMangaHidden(7L, 1L, emptyList(), ContentRating.Teen, listOf("Ecchi", "Comedy"), strictRules)
            .shouldBe(true)
    }

    @Test
    fun `manual hidden sources and custom tags work independently of auto toggles`() {
        val parsed = SfwFilterEngine.parseCustomTags(" Harem, Gore ; Doujinshi \n , ")
        parsed shouldBe setOf("harem", "gore", "doujinshi")

        val rules = SfwFilterEngine.SfwRules(
            enabled = true,
            manualHiddenSourceIds = setOf(777L),
            customHiddenTags = parsed,
            hideNsfwSources = false,
            hideByMetadata = false,
            hideEcchiTags = false,
            nsfwSourceIds = setOf(888L),
        )

        rules.allHiddenSourceIds() shouldBe setOf(777L)
        SfwFilterEngine.isMangaHidden(1L, 777L, emptyList(), ContentRating.Everyone, emptyList(), rules)
            .shouldBe(true)
        SfwFilterEngine.isMangaHidden(2L, 888L, emptyList(), ContentRating.Everyone, emptyList(), rules)
            .shouldBe(false)
        SfwFilterEngine.isMangaHidden(3L, 1L, emptyList(), ContentRating.Everyone, listOf("Comedy", "Harem"), rules)
            .shouldBe(true)
        SfwFilterEngine.isMangaHidden(4L, 1L, emptyList(), ContentRating.Everyone, listOf("Comedy", "Sports"), rules)
            .shouldBe(false)
    }

    @Test
    fun `grouped hidden source name resolves all language variants and legacy numeric ids`() {
        val byName = mapOf(
            "mangadex" to setOf(101L, 102L, 103L),
            "nhentai" to setOf(201L, 202L),
        )
        val resolved = SfwFilterEngine.resolveManualHiddenSourceIds(
            storedEntries = setOf("mangadex", "999"),
            sourceIdsByName = byName,
        )
        resolved shouldBe setOf(101L, 102L, 103L, 999L)
    }
}
