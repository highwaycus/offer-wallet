package com.andrew.cardofferwallet

import java.time.LocalDate
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.format.DateTimeParseException
import java.util.Locale

data class OcrLine(
    val text: String,
    val height: Int,
    val top: Int? = null,
    val left: Int? = null
)

object OfferParser {
    private val duplicateUber = Regex("""(?i)Uber[®™]?\s+Uber[®™]?""")
    private val duplicateUberEats = Regex("""(?i)Uber(?:\s+Eats)?[®™]?\s+Uber\s+Eats[®™]?""")
    private val noise = Regex(
        "(?i)^(new(?: offer)?|limited time|featured|offers?|added|eligible|enrolled|details?|terms?|" +
            "shop now|shop online|visit website|photo|health|dining|activity|completed hotel stay|" +
            "completed car rental|completed vacation package|completed flight|activate|activated|" +
            "expires?|expiration|cash back|rewards?)$"
    )
    private val merchantBoilerplate = Regex(
        "(?i)[%$]|\\boffers?\\b|cash back|expires?|spend|purchase|use your card|added to card|" +
            "shop online|visit website|click the button|go to the merchant|website|review exclusions|" +
            "avoid ad blockers|view all offer terms|payouts? (?:are|is)|about this deal|how to get this deal|offer details"
    )
    private val nonMerchantCardText = Regex(
        "(?i)^(visa|mastercard|american express|amerikam|anerikam|[oq0]?uicksilver|sapphire|preferred|platinum|gold)$"
    )
    private val merchantRewardText = Regex(
        """(?i)^(?:(?:up\s+to|earn|get|save)\s+)?\$?\s*\d+(?:\.\d+)?\s*%?\s*(?:back|cash\s*back|off|statement\s+credit|rewards?)\b.*$"""
    )
    private val merchantUiLabel = Regex(
        """(?i)^(?:terms\s+of\s+use|in[- ]store(?:\s*&\s*online)?|online|shop\s+in[- ]store(?:\s*&\s*in[- ]app)?)$"""
    )
    private val merchantCardLabel = Regex(
        """(?i)^(?:citi.*\baadvantage\b.*|(?:visa|mastercard)[®™]?\s*[-•*]+\s*\d{4,5})$"""
    )
    private val statusBarText = Regex("^\\d{1,2}:\\d{2}\\b")
    // Keep grouped thousands intact, and never accept the prefix of a malformed amount.
    private const val amount =
        """(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?(?![0-9]|[,.][0-9])"""
    private val pointsReward = Regex(
        """(?i)\b(?:earn|get)\s+($amount)\s+(?:(?:additional|bonus)\s+)?(?:(Membership\s+Rewards)[®™]?\s+)?points\b"""
    )
    private val pointsCampaignTitle = Regex(
        """(?i)\bMembership\s+Rewards[®™]?\s+Bonus\s+Points\s+Offer\b"""
    )
    private val repeatLimit = Regex("""(?i)^(?:up\s+to\s+)?\d+\s+times[.!]?$""")
    private val rewardPatterns = listOf(
        Regex("""(?i)(?:up to\s+)?($amount)\s*%\s*(back|cash back|off)"""),
        Regex("""(?i)(up to\s+)?\$\s?($amount)\s*(back|cash back|statement credit)"""),
        Regex("""(?i)\b(earn|get|save)\s+\$?($amount)(?!\s*%)""")
    )
    private const val expirationLabel =
        """\b(?:expires?(?:\s+on)?|expiration(?:\s+date)?|valid\s+(?:through|until)|use\s+by|offer\s+ends?)[:\s-]*"""
    private const val optionalWeekday =
        """(?:(?:Mon(?:day)?|Tue(?:sday)?|Wed(?:nesday)?|Thu(?:rsday)?|Fri(?:day)?|Sat(?:urday)?|Sun(?:day)?)\.?[,]?\s+)?"""
    private const val monthName =
        """(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)"""
    private val datePatterns = listOf(
        Regex("(?i)$expirationLabel$optionalWeekday" +
            """($monthName\.?\s+\d{1,2}(?:st|nd|rd|th)?\b(?:[,\s]+20\d{2}\b)?)"""),
        Regex("(?i)$expirationLabel$optionalWeekday" +
            """(\d{1,2}[/-]\d{1,2}[/-](?:20)?\d{2})\b"""),
        Regex("""(?i)\bby\s+(\d{1,2}[/-]\d{1,2}[/-](?:20)?\d{2})\b""")
    )

    private data class SpendPanel(val rows: List<OcrLine>, val merchant: String, val reward: String)

    // A bottom sheet can leave other offers visible above it. Locate the spend
    // headline immediately before enrollment, then walk up its wrapped title.
    private fun spendPanel(ocr: List<OcrLine>): SpendPanel? {
        val rows = ocr.filter { it.text.isNotBlank() }
        val positioned = rows.all { it.top != null && it.height > 0 }
        val ordered = if (positioned) rows.sortedWith(compareBy({ it.top }, { it.left })) else rows
        val added = ordered.indexOfLast { it.text.contains("Added to Card", true) }
        if (added < 1) return null
        val start = (added - 1 downTo maxOf(0, added - 12)).firstOrNull {
            Regex("""(?i)^\s*spend\b""").containsMatchIn(ordered[it].text)
        } ?: return null
        val header = ordered.subList(start, added).joinToString(" ") { it.text.trim() }
        val match = Regex(
            """(?i)^spend\s+\$\s*$amount(?:\s+or\s+more|\s*\+)?[,\s]+(?:earn|get)\s+\$\s*($amount)\s+(?:cash\s+)?back\b"""
        ).find(header) ?: return null

        var first = start
        while (first > 0 && start - first < 3) {
            val row = ordered[first - 1]
            val next = ordered[first]
            val title = row.text.trim()
            if (positioned && next.top!! - row.top!! - row.height > maxOf(row.height, next.height) * 1.5) break
            if (title.count(Char::isLetter) < 2 || merchantBoilerplate.containsMatchIn(title) ||
                noise.matches(title) || statusBarText.containsMatchIn(title) ||
                title.contains("Added to Card", true)) break
            first--
            if (!positioned && ordered.getOrNull(first - 1)?.text?.contains(" - ") != true) break
        }
        val title = ordered.subList(first, start).joinToString(" ") { it.text.trim() }
        val merchant = title.replace(
            Regex("""(?i)\s+[-–—]\s+U\.?S\.?\s*(?:&|and)\s+Select\s+International\s+Locations$"""), ""
        ).trim()
        return SpendPanel(ordered.drop(first), merchant, "$" + match.groupValues[1] + " back")
    }

    fun parse(
        text: String,
        uri: String,
        cards: List<CardProfile> = emptyList(),
        ocrLines: List<OcrLine> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): OfferDraft {
        val panel = spendPanel(ocrLines.ifEmpty { text.lines().map { OcrLine(it, 0) } })
        val activeRows = panel?.rows ?: ocrLines
        val activeText = panel?.rows?.joinToString("\n") { it.text } ?: text
        val normalized = activeText.replace('•', ' ').replace(Regex("[ \\t]+"), " ").trim()
        val lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
        val pointsMatch = pointsReward.find(normalized)
        val rewardMatch = pointsMatch ?: rewardPatterns.firstNotNullOfOrNull { it.find(normalized) }
        val reward = panel?.reward ?: if (pointsMatch != null) {
            val program = if (pointsMatch.groupValues[2].isNotBlank()) "Membership Rewards " else ""
            "${pointsMatch.groupValues[1]} ${program}points"
        } else correctCapitalOneReward(
            rewardMatch?.value?.trim().orEmpty().ifBlank { clippedOnlineCashback(lines, activeRows) }, normalized
        )
        val merchant = panel?.merchant ?: detectMerchant(lines, rewardMatch?.range?.first ?: Int.MAX_VALUE, activeRows)
        val minSpend = Regex(
            """(?i)(?:spend(?:\s+(?:a\s+)?minimum\s+of)?|purchase(?:s)?\s+(?:of|totaling)|when\s+you\s+spend)\s+\$\s*($amount)"""
        ).find(normalized)?.let { "\$${it.groupValues[1]}" }.orEmpty()
        val maxReward = Regex(
            """(?i)(?:maximum|max(?:imum)?\s+(?:cash back|reward)|up to(?:\s+a)?\s+total\s+of|up to)[:\s]*\$\s*($amount)"""
        ).find(normalized)?.let { "\$${it.groupValues[1]}" }.orEmpty()
        val card = detectCard(activeText, cards)
        val expiration = datePatterns.asSequence()
            .flatMap { it.findAll(normalized) }
            .map { parseDate(it.groupValues[1], today) }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .ifBlank { parseRelativeDate(normalized, today) }
        return OfferDraft(
            merchant = merchant,
            cardName = card,
            reward = reward,
            rewardScore = score(reward),
            expiresOn = expiration,
            minimumSpend = minSpend,
            maximumReward = maxReward,
            terms = normalized.take(4000),
            screenshotUri = uri,
            rawText = if (panel == null) normalized else text.replace('•', ' ').replace(Regex("[ \\t]+"), " ").trim()
        )
    }

    // Only recover a clipped percentage on the online cashback offer's reward row.
    // A percentage in a battery indicator, tax clause, or generic discount is not enough.
    private fun clippedOnlineCashback(lines: List<String>, ocrLines: List<OcrLine>): String {
        val text = lines.joinToString(" ")
        if (!text.contains("review exclusions", true) ||
            !text.contains("cash back", true) || !text.contains("payout", true)) return ""
        val shop = Regex("(?i)^shop\\s+online$")
        val rate = Regex("""(?i)^(?:shop\s+online\s+)?([0-9]{1,2}(?:\.[0-9]{1,2})?)\s*%\s*(?:b|ba|bac|back)?$""")
        for ((index, line) in lines.withIndex()) {
            val match = rate.matchEntire(line) ?: continue
            val value = match.groupValues[1].toDoubleOrNull() ?: continue
            if (value <= 0) continue
            val boxes = ocrLines.filter { it.text.trim() == line && it.top != null }
            val anchors = ocrLines.filter { shop.matches(it.text.trim()) && it.top != null }
            val isRewardRow = if (line.startsWith("shop online", true)) {
                true
            } else if (boxes.isNotEmpty() && anchors.isNotEmpty()) {
                boxes.any { box -> anchors.any { anchor ->
                    kotlin.math.abs(box.top!! - anchor.top!!) <= maxOf(box.height, anchor.height) &&
                        (box.left == null || anchor.left == null || box.left >= anchor.left)
                } }
            } else {
                index > 0 && shop.matches(lines[index - 1])
            }
            if (isRewardRow) return "${match.groupValues[1]}% back"
        }
        return ""
    }

    private fun detectCard(text: String, cards: List<CardProfile>): String {
        fun has(value: String) = text.contains(value, ignoreCase = true)
        fun hasWord(value: String) = Regex("(?i)(?<![A-Za-z0-9])${Regex.escape(value)}(?![A-Za-z0-9])").containsMatchIn(text)
        val ending = extractCardEnding(text)
        val issuer = detectIssuer(text, ending)
        val suffixMatches = cards.filter { card ->
            ending != null && (
                card.ending == ending ||
                    (normalizeIssuer(card.issuer) == "amex" &&
                        (card.ending.endsWith(ending) || ending.endsWith(card.ending)))
                )
        }
        val issuerMatches = suffixMatches.filter { normalizeIssuer(it.issuer) == normalizeIssuer(issuer) }
        val profile = when {
            issuerMatches.size == 1 -> issuerMatches.single()
            suffixMatches.size == 1 -> suffixMatches.single()
            else -> null
        }
        if (profile != null) return profile.displayName()
        if (suffixMatches.size > 1) return ""

        fun label(name: String) = if (ending.isNullOrBlank()) name else "$name ••$ending"

        return when {
            has("Sapphire") && has("Preferred") -> label("Chase Sapphire Preferred")
            has("Sapphire") && has("Reserve") -> label("Chase Sapphire Reserve")
            has("Freedom Unlimited") -> label("Chase Freedom Unlimited")
            has("Freedom Flex") -> label("Chase Freedom Flex")
            has("Amazon Prime") || has("Prime Visa") -> label("Amazon Prime Visa")
            has("United Explorer") -> label("Chase United Explorer")
            has("Blue Cash Everyday") -> label("Amex Blue Cash Everyday")
            (has("American Express") && has("Platinum")) || has("Amex Platinum") -> label("Amex Platinum")
            (has("American Express") && has("Gold")) || has("Amex Gold") -> label("Amex Gold")
            has("AAdvantage") && has("Platinum") -> label("Citi AAdvantage Platinum")
            Regex("(?i)\\b[oq0]?uick\\s*silver\\b").containsMatchIn(text) -> label("Capital One Quicksilver")
            hasWord("Savor") -> label("Capital One Savor")
            has("Fry's") && has("Elite") -> label("Fry's Elite Mastercard")
            has("American Express") || has("Amex") -> label("American Express")
            Regex("(?i)\\bcapital\\s*one\\b").containsMatchIn(text) || has("capitaloneoffers.com") -> label("Capital One")
            hasWord("Chase") -> label("Chase")
            hasWord("Citi") -> label("Citi")
            else -> ""
        }
    }

    private fun extractCardEnding(text: String): String? {
        val insideCardLabel = Regex("(?is)added\\s+to\\s+card\\s*\\(([^)]{1,30})\\)")
            .find(text)?.groupValues?.getOrNull(1)?.filter(Char::isDigit)
        if (insideCardLabel != null && insideCardLabel.length in 4..5) return insideCardLabel

        return Regex("(?:\\.{2,}|•{2,}|\\*{2,})\\s*((?:\\d[\\s-]*){4,5})")
            .find(text)?.groupValues?.getOrNull(1)?.filter(Char::isDigit)?.takeIf { it.length in 4..5 }
    }

    private fun detectIssuer(text: String, ending: String?): String = when {
        text.contains("American Express", true) || text.contains("Amex", true) || ending?.length == 5 -> "Amex"
        Regex("(?i)\\bcapital\\s*one\\b").containsMatchIn(text) || text.contains("capitaloneoffers.com", true) -> "Capital One"
        Regex("(?i)\\bchase\\b").containsMatchIn(text) -> "Chase"
        Regex("(?i)\\bciti\\b").containsMatchIn(text) -> "Citi"
        else -> ""
    }

    private fun normalizeIssuer(value: String?): String = when {
        value.isNullOrBlank() -> ""
        value.contains("American Express", true) || value.contains("Amex", true) -> "amex"
        else -> value.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun correctCapitalOneReward(reward: String, text: String): String {
        val isCapitalOne = text.contains("capitaloneoffers.com", true) ||
            Regex("(?i)\\bcapital\\s*one(?:\\s+offers)?\\b").containsMatchIn(text)
        if (!isCapitalOne || !reward.contains('%')) return reward

        val detected = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*%")
            .find(reward)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return reward
        if (detected <= 30.0) return reward

        val plausibleRates = Regex("(?<![0-9])([0-9]{1,2}(?:\\.[0-9]+)?)\\s*%")
            .findAll(text)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .filter { it in 0.1..30.0 }
            .toList()
        val corrected = plausibleRates.maxOrNull() ?: return reward
        val display = if (corrected % 1.0 == 0.0) corrected.toInt().toString() else corrected.toString()
        return if (reward.contains("up to", true)) "Up to $display% back" else "$display% back"
    }

    private fun detectMerchant(lines: List<String>, rewardPosition: Int, ocrLines: List<OcrLine>): String {
        val combinedText = lines.joinToString(" ")
        // Issuer-wide bonus campaigns have an offer title rather than a merchant.
        if (pointsCampaignTitle.containsMatchIn(combinedText) && pointsReward.containsMatchIn(combinedText)) {
            return "Membership Rewards Bonus Points Offer"
        }
        val merchantFromExclusions = Regex(
            "(?i)orders? deemed by\\s+([A-Za-z0-9&'. -]{2,40}?)\\s+to be\\b"
        ).find(combinedText)?.groupValues?.getOrNull(1)?.trim()
        if (!merchantFromExclusions.isNullOrBlank()) return merchantFromExclusions

        val heights = ocrLines.mapNotNull { it.height.takeIf { value -> value > 0 } }.sorted()
        val medianHeight = if (heights.isEmpty()) 0.0 else heights[heights.size / 2].toDouble()
        fun lineKey(value: String) = value.trim().trimStart { !it.isLetterOrDigit() }
            .lowercase().replace(Regex("\\s+"), " ")
        val heightByText = ocrLines.groupBy { lineKey(it.text) }
            .mapValues { (_, matches) -> matches.maxOfOrNull { it.height } ?: 0 }
        val shopOnlineIndex = lines.indexOfFirst { it.contains("shop online", true) }
        val shopTop = ocrLines.filter {
            Regex("(?i)^shop\\s+online(?:\\s+.*)?$").matches(it.text.trim()) && it.top != null
        }.minOfOrNull { it.top!! }
        val overlayHeading = if (shopTop != null && medianHeight > 0) {
            ocrLines.filter {
                it.top != null && it.height >= medianHeight * 1.35 &&
                    it.top + it.height <= shopTop &&
                    shopTop - (it.top + it.height) <= medianHeight * 8 &&
                    !merchantBoilerplate.containsMatchIn(it.text) &&
                    !statusBarText.containsMatchIn(it.text)
            }.maxByOrNull { it.top!! + it.height }
        } else null


        fun meaningfulOccurrences(candidate: String): Int {
            val escaped = Regex.escape(candidate.trim())
            return Regex("(?i)(?<![A-Za-z0-9])$escaped(?![A-Za-z0-9])")
                .findAll(combinedText)
                .count()
        }

        var offset = 0
        val candidates = lines.mapIndexedNotNull { index, originalLine ->
            val position = offset
            offset += originalLine.length + 1
            val line = originalLine.trim().trimStart { !it.isLetterOrDigit() }.trim()
            val letters = line.filter(Char::isLetter)
            val wordCount = line.split(Regex("\\s+")).size
            if (
                line.length !in 2..50 || letters.length < 2 || noise.matches(line) ||
                // Check the original text before trimming symbols such as the dollar sign.
                merchantBoilerplate.containsMatchIn(originalLine) ||
                merchantBoilerplate.containsMatchIn(line) || merchantRewardText.matches(line) ||
                merchantUiLabel.matches(line) || merchantCardLabel.matches(line) ||
                repeatLimit.matches(line) ||
                nonMerchantCardText.matches(line) ||
                statusBarText.containsMatchIn(line) ||
                Regex("(?i)https?://|www\\.|\\.com\\b|capital\\s*one").containsMatchIn(line)
            ) return@mapIndexedNotNull null

            var score = 0
            if (overlayHeading != null && lineKey(line) == lineKey(overlayHeading.text)) score += 30
            if (letters.all(Char::isUpperCase)) score += 5
            if (wordCount <= 3) score += 3
            if (position <= rewardPosition) score += 4
            if (index < 12) score += 2
            if (line.length <= 25) score += 1
            if (letters.length >= 3) score += 2
            // A merchant often appears once as the heading and again in the offer terms.
            // Repeated brand text is stronger evidence than a one-off UI badge.
            if (meaningfulOccurrences(line) >= 2) score += 8
            if (shopOnlineIndex >= 0 && index < shopOnlineIndex && shopOnlineIndex - index <= 3) score += 6
            if (medianHeight > 0) {
                val ratio = (heightByText[lineKey(line)] ?: 0) / medianHeight
                score += when {
                    ratio >= 1.8 -> 10
                    ratio >= 1.35 -> 5
                    ratio >= 1.15 -> 2
                    else -> 0
                }
            }
            line to score
        }
        val heading = candidates.maxByOrNull { it.second }?.first.orEmpty()
        // OCR can merge the Uber wordmark and its adjacent label. Match the entire
        // heading only, since repetition can be part of a real name (e.g. Me Me).
        return when {
            duplicateUber.matches(heading) -> "Uber"
            duplicateUberEats.matches(heading) -> "Uber Eats"
            else -> heading
        }
    }

    fun score(reward: String): Double {
        val number = Regex(amount).find(reward)?.value?.replace(",", "")?.toDoubleOrNull() ?: 0.0
        return when {
            reward.contains('%') -> number
            reward.contains('$') -> number / 10.0
            else -> number / 100.0
        }
    }

    private fun parseDate(value: String?, today: LocalDate): String {
        if (value.isNullOrBlank()) return ""
        val cleaned = value.replace(Regex("(?i)(\\d)(st|nd|rd|th)\\b"), "$1")
            .replace(Regex("[,.]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        val formats = listOf("MMMM d uuuu", "MMM d uuuu", "M/d/uuuu", "M-d-uuuu", "M/d/uu", "M-d-uu")
        for (format in formats) {
            try {
                return LocalDate.parse(cleaned, dateFormatter(format)).toString()
            } catch (_: DateTimeParseException) { }
        }

        for (format in listOf("MMMM d", "MMM d")) {
            try {
                var inferred = LocalDate.parse("$cleaned ${today.year}", dateFormatter("$format uuuu"))
                if (inferred.isBefore(today.minusMonths(2))) inferred = inferred.plusYears(1)
                return inferred.toString()
            } catch (_: DateTimeParseException) { }
        }
        return ""
    }

    private fun dateFormatter(pattern: String) = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern(pattern)
        .toFormatter(Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    private fun parseRelativeDate(text: String, today: LocalDate): String {
        val days = Regex("(?i)expires?\\s+in\\s+(\\d{1,3})\\s+days?")
            .find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: return ""
        return today.plusDays(days).toString()
    }
}
