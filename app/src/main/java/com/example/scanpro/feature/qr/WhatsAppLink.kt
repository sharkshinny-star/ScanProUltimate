package com.example.scanpro.feature.qr

import com.example.scanpro.core.text.takeWhole
import java.util.Locale

/** A country for the WhatsApp number: its two-letter code and calling code (digits only). */
data class DialCountry(val region: String, val dial: String) {
    /** The flag, from the two letters. */
    val flag: String get() = region.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    fun name(locale: Locale): String = Locale.Builder().setRegion(region).build().getDisplayCountry(locale).ifBlank { region }
}

/** Calling codes, kept in the app so nothing is looked up online. */
object DialCountries {
    private const val TABLE =
        "AF93 AL355 DZ213 AS1684 AD376 AO244 AI1264 AG1268 AR54 AM374 AW297 AU61 AT43 AZ994 BS1242 BH973 BD880 BB1246 BY375 " +
            "BE32 BZ501 BJ229 BM1441 BT975 BO591 BA387 BW267 BR55 IO246 VG1284 BN673 BG359 BF226 BI257 KH855 CM237 CA1 CV238 " +
            "KY1345 CF236 TD235 CL56 CN86 CO57 KM269 CK682 CR506 CI225 HR385 CU53 CW599 CY357 CZ420 CD243 DK45 DJ253 DM1767 " +
            "DO1809 EC593 EG20 SV503 GQ240 ER291 EE372 SZ268 ET251 FK500 FO298 FJ679 FI358 FR33 GF594 PF689 GA241 GM220 GE995 " +
            "DE49 GH233 GI350 GR30 GL299 GD1473 GP590 GU1671 GT502 GN224 GW245 GY592 HT509 HN504 HK852 HU36 IS354 IN91 ID62 " +
            "IR98 IQ964 IE353 IL972 IT39 JM1876 JP81 JO962 KZ7 KE254 KI686 XK383 KW965 KG996 LA856 LV371 LB961 LS266 LR231 " +
            "LY218 LI423 LT370 LU352 MO853 MG261 MW265 MY60 MV960 ML223 MT356 MH692 MQ596 MR222 MU230 MX52 FM691 MD373 MC377 " +
            "MN976 ME382 MS1664 MA212 MZ258 MM95 NA264 NR674 NP977 NL31 NC687 NZ64 NI505 NE227 NG234 NU683 KP850 MK389 MP1670 " +
            "NO47 OM968 PK92 PW680 PS970 PA507 PG675 PY595 PE51 PH63 PL48 PT351 PR1787 QA974 CG242 RE262 RO40 RU7 RW250 SH290 " +
            "KN1869 LC1758 PM508 VC1784 WS685 SM378 ST239 SA966 SN221 RS381 SC248 SL232 SG65 SX1721 SK421 SI386 SB677 SO252 " +
            "ZA27 KR82 SS211 ES34 LK94 SD249 SR597 SE46 CH41 SY963 TW886 TJ992 TZ255 TH66 TL670 TG228 TK690 TO676 TT1868 TN216 " +
            "TR90 TM993 TC1649 TV688 VI1340 UG256 UA380 AE971 GB44 US1 UY598 UZ998 VU678 VA379 VE58 VN84 WF681 YE967 ZM260 ZW263"

    val all: List<DialCountry> = TABLE.split(' ').map { DialCountry(it.take(2), it.drop(2)) }
    private val byRegion = all.associateBy { it.region }

    fun of(region: String?): DialCountry? = byRegion[region?.trim()?.uppercase(Locale.ROOT)]

    /** The country a full international number starts with: the longest calling code that fits; US before Canada, Russia before Kazakhstan. */
    fun ofNumber(digits: String): DialCountry? {
        val best = all.filter { digits.startsWith(it.dial) }.maxOfOrNull { it.dial.length } ?: return null
        val same = all.filter { it.dial.length == best && digits.startsWith(it.dial) }
        return same.firstOrNull { it.region == "US" || it.region == "RU" } ?: same.first()
    }

    /** Matches a typed name, code or calling code ("ind", "IN", "+91"). */
    fun search(query: String, locale: Locale): List<DialCountry> {
        val q = query.trim()
        val digits = q.removePrefix("+")
        return all.map { it to it.name(locale) }.filter { (country, name) ->
            q.isEmpty() || name.contains(q, ignoreCase = true) || country.name(Locale.ENGLISH).contains(q, ignoreCase = true) ||
                country.region.equals(q, ignoreCase = true) || (digits.isNotEmpty() && digits.all { it.isDigit() } && country.dial.startsWith(digits))
        }
            // Names that begin with what was typed come first: "india" is India, not the British Indian Ocean Territory.
            .sortedWith(compareBy({ !it.second.startsWith(q, ignoreCase = true) }, { it.second.lowercase(locale) })).map { it.first }
    }
}

/** A typed number, tidied: [country] (which a pasted "+…" number can change) and the digits after the calling code. */
data class WhatsAppNumber(val country: DialCountry, val national: String) {
    val digits: String get() = country.dial + national

    /** "+91 98450 12345": the calling code apart, the rest in groups that are easy to compare with a card or a shop sign. */
    val formatted: String get() = "+${country.dial} " + (if (national.length == 10) national.chunked(5) else national.chunked(4)).joinToString(" ")
}

/** Everything about a wa.me link, as pure functions. */
object WhatsAppLink {
    const val MAX_MESSAGE = 700

    /** National lengths that are certain; a different length gets a gentle hint, never a refusal. */
    private val LENGTHS = mapOf("IN" to 10, "US" to 10, "CA" to 10, "GB" to 10, "AE" to 9, "SA" to 9, "SG" to 8, "AU" to 9, "BD" to 10, "PK" to 10, "LK" to 9, "NP" to 10)

    /** ASCII digits of [text], reading other scripts' digits (९, ౯) too. */
    private fun digitsOf(text: String): String = text.mapNotNull { ch -> Character.digit(ch, 10).takeIf { it >= 0 }?.digitToChar() }.joinToString("")

    /**
     * [typed] as a WhatsApp number: spaces and symbols go; "+44…" or "0044…" sets the country by itself; one leading 0
     * (dialled only inside the country) goes, except in the [KEEPS_ZERO] countries (Italy and others), where it belongs to the
     * number; a calling code typed again in front goes. Null when no number of 7 to 15 digits is left.
     */
    fun number(typed: String, country: DialCountry): WhatsAppNumber? {
        val plain = typed.trim()
        var digits = digitsOf(plain)
        var chosen = country
        val international = plain.startsWith("+") || plain.startsWith("(+") || digits.startsWith("00")
        if (international) {
            digits = digits.removePrefix("00")
            // The chosen country wins when it fits: +1 is Canada for someone who chose Canada.
            if (!digits.startsWith(country.dial) || DialCountries.ofNumber(digits)?.dial != country.dial) {
                chosen = DialCountries.ofNumber(digits) ?: return null
            }
            digits = digits.removePrefix(chosen.dial)
        } else {
            val usual = LENGTHS[country.region]
            if (usual != null && digits.length == country.dial.length + usual && digits.startsWith(country.dial)) digits = digits.removePrefix(country.dial)
        }
        if (chosen.region !in KEEPS_ZERO) digits = digits.removePrefix("0")
        val total = chosen.dial.length + digits.length
        return if (digits.length < 4 || total !in 7..15) null else WhatsAppNumber(chosen, digits)
    }

    /** True when the number's length is unusual for its country: worth another look, still allowed. */
    fun unusualLength(number: WhatsAppNumber): Boolean = LENGTHS[number.country.region]?.let { it != number.national.length } == true

    /** The link WhatsApp opens: digits only after wa.me/, the message percent-encoded UTF-8. */
    fun link(typed: String, country: DialCountry, message: String): String? {
        val number = number(typed, country) ?: return null
        val text = message.trim().takeWhole(MAX_MESSAGE)
        return "https://wa.me/${number.digits}" + if (text.isEmpty()) "" else "?text=" + QrPayloads.percentEncode(text)
    }

    /** True for a scanned link that opens a WhatsApp chat. */
    fun isChat(url: String): Boolean =
        Regex("^https?://(www\\.)?(wa\\.me/(\\+?\\d|message/|qr/)|api\\.whatsapp\\.com/send)", RegexOption.IGNORE_CASE).containsMatchIn(url.trim())

    /**
     * Puts WhatsApp's [mark] (*bold*, _italic_, ~struck~, ```code```) round the selected text and returns the new text
     * with the new selection. Spaces at the ends stay outside, or WhatsApp shows the marks as they are; text already
     * marked is unmarked; with nothing selected the cursor lands between two marks.
     */
    fun mark(text: String, from: Int, to: Int, mark: String): Triple<String, Int, Int> {
        var start = minOf(from, to).coerceIn(0, text.length)
        var end = maxOf(from, to).coerceIn(0, text.length)
        while (start < end && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        val before = text.substring(0, start)
        val inside = text.substring(start, end)
        val after = text.substring(end)
        if (inside.isNotEmpty() && before.endsWith(mark) && after.startsWith(mark)) {
            return Triple(before.removeSuffix(mark) + inside + after.removePrefix(mark), start - mark.length, end - mark.length)
        }
        return Triple(before + mark + inside + mark + after, start + mark.length, end + mark.length)
    }

    // F933: Ivory Coast (since 2021), Congo-Brazzaville and Benin (since 2024) numbers also start with a 0 that belongs to them.
    private val KEEPS_ZERO = setOf("IT", "SM", "VA", "CI", "CG", "BJ")
}

/** Reads coordinates out of pasted text, for the Location code. */
object PlaceText {
    private const val N = "([+-]?\\d{1,3}\\.\\d+)"
    private val PATTERNS = listOf(
        Regex("!3d$N!4d$N"),
        Regex("[?&](?:q|query|ll|destination|daddr)=(?:loc:)?$N(?:,|%2C)\\+?(?:%20)?$N", RegexOption.IGNORE_CASE),
        Regex("@$N,$N"),
        Regex("^geo:$N,$N", RegexOption.IGNORE_CASE),
        Regex("^\\(?$N°?\\s*[,;\\s]\\s*$N°?\\)?$")
    )

    /** Latitude and longitude in "12.97, 77.59", a geo: address or a full maps link; null when there are none. */
    fun coordinates(text: String): Pair<String, String>? {
        val clean = text.trim()
        for (pattern in PATTERNS) {
            val (lat, lng) = pattern.find(clean)?.destructured ?: continue
            if (QrPayloads.isValidLatitude(lat) && QrPayloads.isValidLongitude(lng)) return lat to lng
        }
        return null
    }

    /** A shortened maps link: it holds no coordinates, and following it would need the internet. */
    fun isShortLink(text: String): Boolean = Regex("(maps\\.app\\.goo\\.gl|goo\\.gl/maps)", RegexOption.IGNORE_CASE).containsMatchIn(text)
}
