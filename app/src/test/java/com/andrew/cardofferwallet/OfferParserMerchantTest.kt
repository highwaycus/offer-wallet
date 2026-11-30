package com.andrew.cardofferwallet

import org.junit.Assert.assertEquals
import org.junit.Test

class OfferParserMerchantTest {
    // Transcribed layout with synthetic card details; no personal screenshots.
    private fun citiOffer(reward: String) = listOf(
        OcrLine("8:04", 24),
        OcrLine("Products & Offers", 18),
        OcrLine("Chipotle Mexican Grill", 20),
        OcrLine("Enrolled", 18),
        OcrLine(reward, 42),
        OcrLine("Expires Dec 31, 2026", 18),
        OcrLine("In-Store & Online", 18),
        OcrLine("Citi / AAdvantage Executive World Legend", 20),
        OcrLine("Mastercard - 0000", 20),
        OcrLine("Offer Details", 22),
        OcrLine("Earn $5 Back on a purchase of $20 or more.", 20),
        OcrLine("Terms of Use", 24),
        OcrLine("Valid for purchases at Chipotle Mexican", 20),
        OcrLine("Grill. Valid only for U.S. purchases.", 20)
    )

    private fun parse(lines: List<OcrLine>) = OfferParser.parse(
        text = lines.joinToString("\n") { it.text }, uri = "", ocrLines = lines
    )

    @Test fun citiRewardIsNotMerchant() {
        val offer = parse(citiOffer("$5 Back"))
        assertEquals("Chipotle Mexican Grill", offer.merchant)
        assertEquals("$5 Back", offer.reward)
        assertEquals("2026-12-31", offer.expiresOn)
    }

    @Test fun rewardWithoutCurrencyIsNotMerchant() {
        assertEquals("Chipotle Mexican Grill", parse(citiOffer("5 Back")).merchant)
    }

    @Test fun worksWithoutFontHeightsOrRepeatedMerchant() {
        assertEquals("Chipotle Mexican Grill", OfferParser.parse(
            "Products & Offers\nChipotle Mexican Grill\nEnrolled\n$5 Back\nTerms of Use", ""
        ).merchant)
    }

    @Test fun rejectsRewardOnlyScreens() {
        for (reward in listOf("$5 Back", "5 Back", "10% Back", "$5", "Earn $5", "5 statement credit")) {
            assertEquals(reward, "", OfferParser.parse(reward, "").merchant)
        }
    }

    @Test fun doesNotChooseCitiLabelsWhenMerchantMissing() {
        val lines = citiOffer("$5 Back").take(12).filterNot { it.text == "Chipotle Mexican Grill" }
        assertEquals("", parse(lines).merchant)
    }

    @Test fun rewardWithBulletDoesNotOutrankAnotherMerchant() {
        assertEquals("Sample Market", parse(listOf(
            OcrLine("Sample Market", 18), OcrLine("• $10 Back", 48),
            OcrLine("Expires Dec 31, 2026", 18), OcrLine("Terms of Use", 24)
        )).merchant)
    }

    @Test fun preservesMerchantNamesWithNumbersAndBack() {
        for (merchant in listOf("7-Eleven", "Five Below", "Back Market", "Backcountry", "99 Ranch Market")) {
            assertEquals(merchant, parse(listOf(
                OcrLine(merchant, 24), OcrLine("$5 Back", 48), OcrLine("Offer Details", 20)
            )).merchant)
        }
    }

    @Test fun preservesOtherIssuerLayouts() {
        for (text in listOf(
            "Chase Offers\nMarathon Fuel\nAdded to card\n5% cash back\nExpires on Dec 02",
            "American Express\nMarathon Fuel\nGet $5 back\nOffer Details",
            "Capital One Offers\nMarathon Fuel\nShop online\n10% back\nView all offer terms"
        )) assertEquals("Marathon Fuel", OfferParser.parse(text, "").merchant)
    }

    @Test fun preservesMerchantFromExclusionClause() {
        assertEquals("Sample Store", OfferParser.parse(
            "Featured\n10% back\nOrders deemed by Sample Store to be ineligible are excluded.", ""
        ).merchant)
    }
}
