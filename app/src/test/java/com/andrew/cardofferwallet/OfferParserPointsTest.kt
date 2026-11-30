package com.andrew.cardofferwallet

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferParserPointsTest {
    // Synthetic text matching the layout; no real card identifiers or screenshots.
    private val campaign = """
        AMERICAN EXPRESS
        Membership Rewards® Bonus Points Offer
        Spend $2,500+, earn 2,500
        Membership Rewards® points,
        up to 3 times
        Online & In-Store Shopping
        Added to Card (••••00000)
        Earn 2,500 additional Membership
        Rewards® points after using your
        enrolled eligible Card to spend a
        minimum of $2,500+ in one or more
        qualifying purchases within 90 days
        after adding the offer, up to 3 times. See
        terms.
        Offer Terms
    """.trimIndent()

    @Test fun recognizesAmexCampaignAndFullAmounts() {
        val offer = OfferParser.parse(campaign, "", today = LocalDate.of(2026, 11, 29))
        assertEquals("Membership Rewards Bonus Points Offer", offer.merchant)
        assertEquals("2,500 Membership Rewards points", offer.reward)
        assertEquals("$2,500", offer.minimumSpend)
        assertEquals("", offer.maximumReward)
        assertEquals("", offer.expiresOn) // Enrollment date is not known.
        assertTrue(offer.terms.contains("up to 3 times"))
        assertTrue(offer.terms.contains("within 90 days"))
        assertEquals(25.0, offer.rewardScore, 0.001)
    }

    @Test fun readsSpendAndPointsFromBodyAlone() {
        val offer = OfferParser.parse("""
            Membership Rewards® Bonus Points Offer
            Earn 2,500 additional Membership
            Rewards® points after using your eligible Card to spend a
            minimum of $2,500+ in one or more purchases.
        """.trimIndent(), "")
        assertEquals("$2,500", offer.minimumSpend)
        assertEquals("2,500 Membership Rewards points", offer.reward)
    }

    @Test fun acceptsSplitCampaignHeading() {
        val offer = OfferParser.parse(campaign.replace("Rewards® Bonus", "Rewards®\nBonus"), "")
        assertEquals("Membership Rewards Bonus Points Offer", offer.merchant)
    }

    @Test fun handlesCommaAmountsForCashOffers() {
        val offer = OfferParser.parse("Sample Store\nSpend $2,500.50, get $1,000 back\nUp to $1,000", "")
        assertEquals("$2,500.50", offer.minimumSpend)
        assertEquals("$1,000 back", offer.reward)
        assertEquals("$1,000", offer.maximumReward)
        assertEquals(100.0, offer.rewardScore, 0.001)
    }

    @Test fun preservesSimpleSpendEarnAndMerchant() {
        val offer = OfferParser.parse("Sample Market\nSpend $20, earn $5", "")
        assertEquals("Sample Market", offer.merchant)
        assertEquals("$20", offer.minimumSpend)
        assertEquals("earn $5", offer.reward)
    }

    @Test fun doesNotTruncateMalformedThousands() {
        val offer = OfferParser.parse("Sample Market\nSpend $2,50+\nearn 2,50 points", "")
        assertEquals("", offer.minimumSpend)
        assertEquals("", offer.reward)
    }

    @Test fun repeatLimitIsNotMerchant() {
        assertEquals("", OfferParser.parse("up to 3 times", "").merchant)
    }

    @Test fun genericPointsKeepTheMerchant() {
        val offer = OfferParser.parse("Sample Hotel\nSpend $500, earn 1,000 bonus points", "")
        assertEquals("Sample Hotel", offer.merchant)
        assertEquals("1,000 points", offer.reward)
        assertEquals("$500", offer.minimumSpend)
    }
}
