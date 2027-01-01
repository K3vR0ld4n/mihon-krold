package mihon.krold.widget

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class KroldWidgetTest {

    @Test
    fun `formatChapterNumber formats whole and decimal chapter numbers cleanly`() {
        KroldWidgetUtils.formatChapterNumber(42.0) shouldBe "42"
        KroldWidgetUtils.formatChapterNumber(0.0) shouldBe "0"
        KroldWidgetUtils.formatChapterNumber(12.5) shouldBe "12.5"
        KroldWidgetUtils.formatChapterNumber(12.50) shouldBe "12.5"
        KroldWidgetUtils.formatChapterNumber(-1.0) shouldBe ""
        KroldWidgetUtils.formatChapterNumber(Double.NaN) shouldBe ""
    }

    @Test
    fun `calculateContinueReadingMaxItems scales smoothly with widget height`() {
        KroldWidgetUtils.calculateContinueReadingMaxItems(110f) shouldBe 1
        KroldWidgetUtils.calculateContinueReadingMaxItems(169f) shouldBe 1
        KroldWidgetUtils.calculateContinueReadingMaxItems(190f) shouldBe 2
        KroldWidgetUtils.calculateContinueReadingMaxItems(280f) shouldBe 3
        KroldWidgetUtils.calculateContinueReadingMaxItems(380f) shouldBe 4
    }

    @Test
    fun `widget category assignments round-trip and ignore malformed entries`() {
        val raw = setOf("101:5", "202:-1", "bad_entry", "abc:12", "303:")
        val parsed = KroldWidgetPreferences.parseAssignments(raw)
        parsed shouldBe mapOf(101 to 5L, 202 to -1L)

        val encoded = KroldWidgetPreferences.encodeAssignments(parsed)
        encoded shouldBe setOf("101:5", "202:-1")
    }
}
