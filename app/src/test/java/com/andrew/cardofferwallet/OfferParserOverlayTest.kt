package com.andrew.cardofferwallet

import org.junit.Assert.assertEquals
import org.junit.Test

class OfferParserOverlayTest {
    // Synthetic OCR text/layout only. Do not include users' screenshots or card details.
    private fun offer(rate: String) = """
        Budget
        Shop Online
        $rate
        Review exclusions: Only eligible for completed rentals.
        Avoid ad blockers, cash back websites and extensions.
        View all offer terms
        Payouts are usually issued within 45 days after a completed stay.
        Shop Online
    """.trimIndent()

    @Test fun clippedCashbackLabel() {
        for (rate in listOf("12% ba", "12% bac", "12%", "12 % b")) {
            assertEquals(rate, "12% back", OfferParser.parse(offer(rate), "").reward)
        }
    }

    @Test fun noInventedDatesOrSpendingThreshold() {
        val parsed = OfferParser.parse(offer("12% ba"), "")
        assertEquals("", parsed.expiresOn)
        assertEquals("", parsed.minimumSpend)
    }

    @Test fun doesNotTreatUnrelatedPercentagesAsCashback() {
        for (text in listOf("Battery 12%", "Shop Online\n12% tax", "Budget\n12%", offer("Save 12%"), offer("12% tax"), offer("120%"), offer("12% off"))) {
            val parsed = OfferParser.parse(text, "")
            if (text.contains("12% off")) assertEquals("12% off", parsed.reward)
            else assertEquals(text, "", parsed.reward)
        }
    }

    @Test fun fullAndDecimalRewardsStillWork() {
        assertEquals("12% back", OfferParser.parse(offer("12% back"), "").reward)
        assertEquals("2.5% back", OfferParser.parse(offer("2.5% ba"), "").reward)
    }

    private fun layout(merchant: String = "Budget") = listOf(
        OcrLine("BUD Best Western.", 32, 108, 28),
        OcrLine("Hotels & Resorts", 18, 141, 145),
        OcrLine("electrify america", 30, 110, 430),
        OcrLine(merchant, 78, 242, 232),
        OcrLine("Shop Online", 28, 430, 18),
        OcrLine("12% ba", 28, 431, 538),
        OcrLine("Review exclusions: Only eligible for completed rentals.", 24, 484, 80),
        OcrLine("Avoid ad blockers, cash back websites and extensions.", 24, 644, 80),
        OcrLine("View all offer terms", 28, 740, 18),
        OcrLine("Payouts are usually issued within 45 days.", 24, 808, 18),
        OcrLine("Shop Online", 30, 1340, 265)
    )

    private fun parseLayout(lines: List<OcrLine>) = OfferParser.parse(
        lines.joinToString("\n") { it.text }, "", ocrLines = lines
    )

    @Test fun popupHeadingBeatsBackgroundBrands() {
        val result = parseLayout(layout())
        assertEquals("Budget", result.merchant)
        assertEquals("12% back", result.reward)
        assertEquals("", result.expiresOn)
    }

    @Test fun notHardcodedToBudget() {
        assertEquals("Sample Rentals", parseLayout(layout("Sample Rentals")).merchant)
    }

    @Test fun geometryWorksDespiteOcrBlockOrderAndImageScale() {
        val lines = layout()
        val reordered = listOf(lines[5], lines[0], lines[1], lines[2], lines[4], lines[3]) + lines.drop(6)
        for (scale in listOf(1, 2, 3)) {
            val parsed = parseLayout(reordered.map { it.copy(
                height = it.height * scale, top = it.top!! * scale, left = it.left!! * scale
            ) })
            assertEquals("Budget", parsed.merchant)
            assertEquals("12% back", parsed.reward)
        }
    }

    @Test fun percentageElsewhereIsNotRecovered() {
        val moved = layout().map { if (it.text == "12% ba") it.copy(top = 950) else it }
        assertEquals("", parseLayout(moved).reward)
    }

    @Test fun mergedShopAndRewardLine() {
        val lines = layout().filterNot { it.text == "12% ba" }.map {
            if (it.top == 430) it.copy(text = "Shop Online 12% ba") else it
        }
        val result = parseLayout(lines)
        assertEquals("Budget", result.merchant)
        assertEquals("12% back", result.reward)
    }
}
