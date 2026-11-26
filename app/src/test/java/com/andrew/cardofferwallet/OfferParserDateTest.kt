package com.andrew.cardofferwallet

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class OfferParserDateTest(private val text: String, private val expected: String) {
    @Test
    fun extractsExpiration() {
        assertEquals(expected, OfferParser.parse(
            text = text,
            uri = "",
            today = LocalDate.of(2026, 11, 26)
        ).expiresOn)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{index}: {0}")
        fun cases(): List<Array<String>> = listOf(
            // Synthetic offer text; never include personal screenshots or card details.
            arrayOf("Sample Market\nSpend $20, earn $5\nUse by Thursday, December 3rd\nPayouts within 45 days", "2026-12-03"),
            arrayOf("Sample Online Purchase\nUse by Thursday, December 3rd\nEligible for one purchase", "2026-12-03"),
            arrayOf("Sample Cafe\nShop In-Store & In-App\nUse by Thursday, December 3rd", "2026-12-03"),
            arrayOf("Use by\nThursday,\nDecember\n3rd", "2026-12-03"),
            arrayOf("Use\nby Thursday, December 3rd, 2027", "2027-12-03"),
            arrayOf("USE BY THURSDAY, DECEMBER 3RD", "2026-12-03"),
            arrayOf("Use by Thu., Dec. 3rd", "2026-12-03"),
            arrayOf("Use by Thursday December 3", "2026-12-03"),
            arrayOf("Use by December 1st", "2026-12-01"),
            arrayOf("Use by December 2nd", "2026-12-02"),
            arrayOf("Use by December 4th", "2026-12-04"),
            arrayOf("Expires on Dec 02", "2026-12-02"),
            arrayOf("Expiration date: December 3, 2026", "2026-12-03"),
            arrayOf("Valid through DEC 31, 2026", "2026-12-31"),
            arrayOf("Valid until 12/3/2026", "2026-12-03"),
            arrayOf("Offer ends: 12-03-2026", "2026-12-03"),
            arrayOf("Expires 12/03/26", "2026-12-03"),
            arrayOf("Expires 12-3-26", "2026-12-03"),
            arrayOf("Redeem by 12/3/26", "2026-12-03"),
            arrayOf("Use by Thursday, 12/3/2026", "2026-12-03"),
            arrayOf("Expires in 7 days", "2026-12-03"),
            arrayOf("Use by January 3rd", "2027-01-03"),
            arrayOf("Use by October 3rd", "2026-10-03"),
            arrayOf("Use by December 3rd, 2025", "2025-12-03"),
            arrayOf("Use by February 29th, 2028", "2028-02-29"),
            arrayOf("Use by February 30th, 2026", ""),
            arrayOf("Expires 2/29/2026", ""),
            arrayOf("Use by December 32nd", ""),
            arrayOf("Use by December 333", ""),
            arrayOf("Payouts within 45 days of a purchase on December 3rd", ""),
            arrayOf("Use by Thursday\nPayouts within 45 days", ""),
            arrayOf("Expires February 30, 2026\nUse by December 3rd", "2026-12-03")
        )
    }
}
