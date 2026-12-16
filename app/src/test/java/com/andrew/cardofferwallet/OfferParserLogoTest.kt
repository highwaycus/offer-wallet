package com.andrew.cardofferwallet

import org.junit.Assert.assertEquals
import org.junit.Test

class OfferParserLogoTest {
    private fun parse(title: String) = OfferParser.parse(
        """
        $title
        $10 Back
        Expires Dec 31, 2026
        Online
        Offer Details
        Earn $10 Back on a purchase of $15 or more.
        """.trimIndent(), ""
    )

    @Test fun mergedLogoAndMerchantInRideOffer() {
        val lines = listOf(
            OcrLine("Uber Uber", 30), OcrLine("$10 Back", 42),
            OcrLine("Expires Dec 31, 2026", 18), OcrLine("Online", 18),
            OcrLine("Offer Details", 20),
            OcrLine("Earn $10 Back on a purchase of $15 or more.", 20),
            OcrLine("Spend $15 or more on Uber Rides, earn up to $10.", 20),
            OcrLine("Redeem by 12/31/2026. Enroll by 12/24/2026.", 20),
            OcrLine("Exclusions include Uber Eats and Uber One.", 20)
        )
        val text = lines.joinToString("\n") { it.text }
        val offer = OfferParser.parse(text, "", ocrLines = lines)
        assertEquals("Uber", offer.merchant)
        assertEquals("$10 Back", offer.reward)
        assertEquals("$15", offer.minimumSpend)
        assertEquals("2026-12-31", offer.expiresOn)
        assertEquals(text, offer.rawText)
    }

    @Test fun mixedCaseAndSpacing() {
        for (title in listOf("uber uber", "UBER   Uber", "Uber®\tUber", "Uber\nUber")) {
            assertEquals(title, "Uber", parse(title).merchant)
        }
    }

    @Test fun preservesServiceName() {
        for (title in listOf("Uber Eats", "Uber Uber Eats", "Uber Eats Uber Eats")) {
            assertEquals(title, "Uber Eats", parse(title).merchant)
        }
    }

    @Test fun preservesOtherHeadings() {
        for (title in listOf("Uber", "Uber One", "Uber Black", "Me Me", "Bora Bora", "Uber & Uber Black")) {
            assertEquals(title, title, parse(title).merchant)
        }
    }
}
