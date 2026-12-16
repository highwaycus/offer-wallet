package com.andrew.cardofferwallet

import org.junit.Assert.*
import org.junit.Test

class OfferParserSpendPanelTest {
    private val rows = listOf(
        OcrLine("TurboTax - Do It Yourself", 26, 310, 185),
        OcrLine("turbotax", 18, 410, 60),
        OcrLine("Earn 30% back on purchases", 29, 386, 185),
        OcrLine("Expires Jan 15, 2027", 19, 420, 180),
        OcrLine("Enterprise Rent-a-Car - US & Select", 27, 654, 50),
        OcrLine("International Locations", 26, 690, 50),
        OcrLine("Spend $300 or more, earn $60", 37, 730, 50),
        OcrLine("back", 37, 778, 50),
        OcrLine("Expires 12/31/26", 26, 831, 50),
        OcrLine("Online & In-store Travel", 22, 875, 50),
        OcrLine("Added to Card (••••00000)", 25, 948, 80),
        OcrLine("Earn a one-time $60 statement credit", 29, 1050, 50),
        OcrLine("Offer Terms", 27, 1420, 50)
    )

    private fun parse(input: List<OcrLine>) = OfferParser.parse(
        input.joinToString("\n") { it.text }, "", ocrLines = input
    )

    @Test fun foregroundFieldsStayTogether() {
        val offer = parse(rows)
        assertEquals("Enterprise Rent-a-Car", offer.merchant)
        assertEquals("$60 back", offer.reward)
        assertEquals("$300", offer.minimumSpend)
        assertEquals("2026-12-31", offer.expiresOn)
        assertFalse(offer.terms.contains("TurboTax", true))
        assertTrue(offer.terms.contains("International Locations"))
        assertTrue(offer.rawText.contains("TurboTax"))
    }

    @Test fun blockOrderAndScaleDoNotMatter() {
        val offer = parse(rows.reversed().map { it.copy(height = it.height * 2, top = it.top!! * 2) })
        assertEquals("Enterprise Rent-a-Car", offer.merchant)
        assertEquals("$60 back", offer.reward)
    }

    @Test fun plainTextAndWrappedReward() {
        val offer = OfferParser.parse(rows.joinToString("\n") { it.text }, "")
        assertEquals("Enterprise Rent-a-Car", offer.merchant)
        assertEquals("$60 back", offer.reward)
    }

    @Test fun otherBrandsAndAmountsWithoutForegroundExpiry() {
        val offer = parse(rows.take(4) + listOf(
            OcrLine("Sample Travel", 25, 600, 50),
            OcrLine("Spend $1,000+, get $125 back", 36, 640, 50),
            OcrLine("Added to Card", 26, 900, 50)
        ))
        assertEquals("Sample Travel", offer.merchant)
        assertEquals("$125 back", offer.reward)
        assertEquals("$1,000", offer.minimumSpend)
        assertEquals("", offer.expiresOn)
    }

    @Test fun missingTitleCannotPickBackgroundMerchant() {
        val offer = parse(rows.take(4) + rows.drop(6))
        assertEquals("", offer.merchant)
        assertEquals("$60 back", offer.reward)
    }
}
