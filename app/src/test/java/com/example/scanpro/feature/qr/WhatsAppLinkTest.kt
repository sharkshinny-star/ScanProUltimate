package com.example.scanpro.feature.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.net.URLDecoder
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The WhatsApp link, the pasted map places and the SVG drawing, as pure functions. */
class WhatsAppLinkTest {
    private val india = DialCountries.of("IN")!!
    private fun digits(typed: String, country: DialCountry = india) = WhatsAppLink.number(typed, country)?.digits

    @Test fun everyWayOfTypingTheSameNumberGivesOneLink() {
        for (typed in listOf("98450 12345", "098450-12345", "+91 98450 12345", "0091 9845012345", "919845012345", "(98450) 12345", "९८४५०१२३४५")) {
            assertEquals(typed, "919845012345", digits(typed))
        }
        assertEquals("+91 98450 12345", WhatsAppLink.number("9845012345", india)!!.formatted)
    }

    @Test fun aPastedInternationalNumberBringsItsCountry() {
        assertEquals("GB", WhatsAppLink.number("+44 7911 123456", india)!!.country.region)
        assertEquals("447911123456", digits("+44 (0)7911 123456".replace("(0)", "")))
        assertEquals("CA", WhatsAppLink.number("+1 416 555 0123", DialCountries.of("CA")!!)!!.country.region)
        assertEquals("US", WhatsAppLink.number("+1 416 555 0123", india)!!.country.region)
        assertEquals("JM", WhatsAppLink.number("+1 876 555 0123", DialCountries.of("US")!!)!!.country.region)
    }

    @Test fun italyKeepsItsZeroAndShortNumbersAreNoNumber() {
        assertEquals("390612345678", digits("06 1234 5678", DialCountries.of("IT")!!))
        assertNull(digits("12"))
        assertNull(digits(""))
        assertNull(digits("1234567890123456"))
        assertTrue(WhatsAppLink.unusualLength(WhatsAppLink.number("98450", india)!!))
        assertFalse(WhatsAppLink.unusualLength(WhatsAppLink.number("9845012345", india)!!))
    }

    @Test fun theMessageSurvivesTheLinkAndTheCode() {
        val message = "నమస్తే 🙏\n*ఆర్డర్* & 50% + #1?"
        val link = WhatsAppLink.link("9845012345", india, message)!!
        assertTrue(link, link.startsWith("https://wa.me/919845012345?text="))
        assertFalse("a plus would be read as a space", link.substringAfter("text=").contains('+'))
        assertEquals(message, URLDecoder.decode(link.substringAfter("text="), "UTF-8"))
        val image = QrEncoder.encode(link)!!
        val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, image.pixels))))
        assertEquals(link, read.text)
        assertEquals("https://wa.me/919845012345", WhatsAppLink.link("9845012345", india, "  "))
    }

    @Test fun marksGoRoundTheWordsAndComeOffAgain() {
        val (text, start, end) = WhatsAppLink.mark("say hello now", 3, 10, "*")
        assertEquals("say *hello* now", text)
        assertEquals("hello", text.substring(start, end))
        assertEquals("say hello now", WhatsAppLink.mark(text, start, end, "*").first)
        assertEquals(Triple("``````", 3, 3), WhatsAppLink.mark("", 0, 0, "```"))
    }

    @Test fun chatLinksAreKnown() {
        for (chat in listOf("https://wa.me/919845012345", "https://wa.me/message/ABC", "https://api.whatsapp.com/send?phone=91", "HTTPS://WA.ME/91?text=x")) assertTrue(chat, WhatsAppLink.isChat(chat))
        for (other in listOf("https://wa.me.example.com/91", "https://example.com/wa.me/91", "https://wa.me/")) assertFalse(other, WhatsAppLink.isChat(other))
    }

    @Test fun theCountryListIsWhole() {
        assertEquals(DialCountries.all.size, DialCountries.all.map { it.region }.toSet().size)
        assertTrue(DialCountries.all.all { it.region.length == 2 && it.dial.length in 1..4 && it.dial.all(Char::isDigit) })
        val known = Locale.getISOCountries().toSet() + "XK"
        assertEquals(emptyList<String>(), DialCountries.all.map { it.region }.filter { it !in known })
        assertEquals("IN", DialCountries.search("+91", Locale.ENGLISH).single().region)
        assertEquals("IN", DialCountries.search("indi", Locale.ENGLISH).first().region.takeIf { it == "IN" } ?: DialCountries.search("india", Locale.ENGLISH).first().region)
    }

    @Test fun pastedPlacesFillBothFields() {
        val place = "12.9716" to "77.5946"
        for (text in listOf(
            "12.9716, 77.5946", "(12.9716,77.5946)", "geo:12.9716,77.5946?q=12.9716,77.5946",
            "https://www.google.com/maps/@12.9716,77.5946,15z", "https://maps.google.com/?q=12.9716,77.5946",
            "https://www.google.com/maps/search/?api=1&query=12.9716%2C77.5946"
        )) assertEquals(text, place, PlaceText.coordinates(text))
        // The pin, not the middle of the screen.
        assertEquals(place, PlaceText.coordinates("https://www.google.com/maps/place/X/@12.9000,77.5000,15z/data=!3d12.9716!4d77.5946"))
        assertNull("a decimal comma is one number", PlaceText.coordinates("12,97"))
        assertNull(PlaceText.coordinates("12.9716"))
        assertNull(PlaceText.coordinates("120.5, 77.5"))
        val values = QrForm.typed(emptyMap(), QrForm.LONGITUDE, "12.9716, 77.5946")
        assertEquals(place, values[QrForm.LATITUDE] to values[QrForm.LONGITUDE])
        assertEquals(FieldProblem.SHORT_MAP_LINK, QrForm.problem(QrForm.LATITUDE, mapOf(QrForm.LATITUDE to "https://maps.app.goo.gl/abc")))
    }

    @Test fun readingsAreWrittenPlainly() {
        assertEquals("12.971599", coordinateText(12.9715987))
        assertEquals("-0.000012", coordinateText(-0.0000123))
        assertEquals("77.0", coordinateText(77.0))
        assertEquals(listOf(5, 20, 100, 350, 2000), listOf(3f, 18f, 98f, 360f, 2_100f).map(::accuracyMetresShown))
    }

    @Test fun theSvgHasTheSameModulesAsTheCode() {
        val style = CodeStyle()
        for ((content, format) in listOf("https://wa.me/919845012345" to CodeFormat.QR, "4006381333931" to CodeFormat.EAN_13)) {
            val svg = QrEncoder.svg(content, format, style)!!
            val image = QrEncoder.encode(content, format, style.copy(size = 1))!!
            val dark = image.pixels.take(if (format.isLinear) image.width else image.pixels.size).count { it == style.foreground }
            val drawn = Regex("h(\\d+)v").findAll(svg).sumOf { it.groupValues[1].toInt() }
            assertEquals(dark, drawn)
            assertTrue(svg.startsWith("<svg ") && svg.endsWith("</svg>") && svg.contains("fill=\"#000000\""))
        }
        assertNull(QrEncoder.svg("", CodeFormat.QR))
    }

    /** F933: in these countries the 0 is part of the number since their renumbering, abroad too. */
    @Test fun ivoryCoastCongoAndBeninKeepTheirZero() {
        assertEquals("2250701234567", digits("07 01 23 45 67", DialCountries.of("CI")!!))
        assertEquals("242061234567", digits("06 123 4567", DialCountries.of("CG")!!))
        assertEquals("2290197123456", digits("01 97 12 34 56", DialCountries.of("BJ")!!))
        assertEquals("2250701234567", digits("+225 07 01 23 45 67"))
    }
}
