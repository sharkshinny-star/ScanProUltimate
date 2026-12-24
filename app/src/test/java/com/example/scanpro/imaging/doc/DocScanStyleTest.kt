package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.doc.DocScanStyle.Face
import com.example.scanpro.imaging.doc.ScanPrint.Wear
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * [DocScanStyle] on print of known fonts ([ScanPrint]): the carried sans faces (Roboto, Inter, Montserrat) and the
 * carried serif (Gelasio), regular, bold and italic, from 33 to 67 pixels to the em (12-point print scanned at 200 to
 * 400 dpi), clean, blurred and as a grainy JPEG.
 *
 * Two promises are checked apart. **Never wrong**: at any size and wear, sans print is never called serif nor serif
 * sans, regular never bold, upright never italic (when unsure it says nothing, and the save keeps the font it used
 * before). **Found**: at the sizes and wear listed in each test the family, weight and slant are named.
 */
class DocScanStyleTest {
    private class Print(val file: String, val serif: Boolean, val bold: Boolean, val italic: Boolean)

    private val prints = listOf(
        Print("roboto_regular", serif = false, bold = false, italic = false), Print("roboto_bold", false, true, false),
        Print("roboto_italic", false, false, true), Print("roboto_bold_italic", false, true, true),
        Print("inter_regular", false, false, false), Print("inter_bold", false, true, false),
        Print("montserrat_regular", false, false, false), Print("montserrat_bold", false, true, false),
        Print("gelasio_regular", true, false, false), Print("gelasio_bold", true, true, false),
        Print("gelasio_italic", true, false, true), Print("gelasio_bold_italic", true, true, true)
    )
    private val lines = listOf("Please pay the full amount by Friday", "Invoice number 4471 is due", "Total amount payable within thirty days")
    private val capitals = listOf("PRIVATE AND CONFIDENTIAL", "TOTAL AMOUNT PAYABLE")
    private val clean = Wear("clean")
    private val blurred = Wear("blurred", blur = 0.8f)
    private val jpeg = Wear("grainy JPEG", blur = 0.5f, noise = 3, jpeg = 0.55f)
    private val soft = Wear("soft", blur = 1.2f, noise = 4)
    private val poorJpeg = Wear("poor JPEG", blur = 0.9f, noise = 5, jpeg = 0.35f)

    private fun look(p: Print, px: Int, text: String, wear: Wear) = ScanPrint.look(ScanPrint.raster(ScanPrint.image(ScanPrint.carried(p.file), px, text, wear)), text)

    @Test fun nothingIsEverNamedThatThePrintIsNot() {
        val wrong = ArrayList<String>()
        var seen = 0
        for (p in prints) for (px in listOf(20, 25, 33, 42, 50, 67)) for (wear in listOf(clean, blurred, jpeg, soft, poorJpeg)) for (text in lines + capitals) {
            val look = look(p, px, text, wear) ?: continue
            seen++
            if (look.face == Face.SERIF && !p.serif) wrong += "${p.file} $px ${wear.name} '$text': serif"
            if (look.face == Face.SANS && p.serif) wrong += "${p.file} $px ${wear.name} '$text': sans"
            if (look.bold == true && !p.bold) wrong += "${p.file} $px ${wear.name} '$text': bold"
            if (look.italic == true && !p.italic) wrong += "${p.file} $px ${wear.name} '$text': italic"
        }
        assertTrue("measured $seen prints", seen > 1000)
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    /** 42 pixels to the em is 12-point print at 250 dpi (10-point at 300). Blurred regular print may get no answer: that is regular too. */
    @Test fun boldIsFoundFromTwoHundredAndFiftyDpiCleanBlurredAndAsJpeg() {
        val missed = ArrayList<String>()
        for (p in prints) for (px in listOf(42, 50, 67)) for (wear in listOf(clean, blurred, jpeg)) for (text in lines + capitals) {
            val look = look(p, px, text, wear)
            val ok = if (p.bold) look?.bold == true else if (wear == blurred) look?.bold != true else look?.bold == false
            if (!ok) missed += "${p.file} $px ${wear.name} '$text': ${look?.bold}"
        }
        assertEquals(missed.joinToString("\n"), 0, missed.size)
    }

    @Test fun serifAndSansAreFoundOnUprightPrintFromTwoHundredAndFiftyDpi() {
        val missed = ArrayList<String>()
        for (p in prints.filter { !it.italic }) for (px in listOf(42, 50, 67)) for (wear in listOf(clean, jpeg)) for (text in lines + capitals) {
            val look = look(p, px, text, wear)
            if (look?.face != (if (p.serif) Face.SERIF else Face.SANS)) missed += "${p.file} $px ${wear.name} '$text': ${look?.face}"
        }
        // Blurred: the serif is still found from 300 dpi; thin sans print may get no answer.
        for (p in prints.filter { !it.italic }) for (px in listOf(50, 67)) for (text in lines + capitals) {
            val look = look(p, px, text, blurred)
            if (p.serif && look?.face != Face.SERIF || !p.serif && look?.face == Face.SERIF) missed += "${p.file} $px blurred '$text': ${look?.face}"
        }
        assertEquals(missed.joinToString("\n"), 0, missed.size)
    }

    @Test fun italicIsFoundAndABoldSerifItalicIsStillSerif() {
        val missed = ArrayList<String>()
        for (p in prints) for (px in listOf(42, 50, 67)) for (wear in listOf(clean, jpeg)) for (text in lines) {
            val look = look(p, px, text, wear)
            if (look?.italic != p.italic) missed += "${p.file} $px ${wear.name} '$text': italic ${look?.italic}"
            if (p.file == "gelasio_bold_italic" && look?.face != Face.SERIF) missed += "${p.file} $px ${wear.name} '$text': ${look?.face}"
        }
        assertEquals(missed.joinToString("\n"), 0, missed.size)
    }

    @Test fun printTooSmallOrTooBlurredGetsNoAnswer() {
        val bold = prints.first { it.file == "gelasio_bold" }
        val regular = prints.first { it.file == "roboto_regular" }
        // 12-point print at 72 dpi: letters five pixels high.
        for (p in listOf(bold, regular)) {
            val tiny = look(p, 12, lines[0], clean)
            assertNull("${p.file} tiny", tiny?.face); assertNull("${p.file} tiny", tiny?.bold); assertNull("${p.file} tiny", tiny?.italic)
        }
        // A blur as wide as the stems themselves.
        for (p in listOf(bold, regular)) {
            val smeared = look(p, 33, lines[0], Wear("smeared", blur = 2.2f))
            assertNull("${p.file} smeared", smeared?.face); assertNull("${p.file} smeared", smeared?.bold); assertNull("${p.file} smeared", smeared?.italic)
        }
    }

    /**
     * A page scanned about 6 degrees askew: every stem leans as an italic's does. Sharp, that is all the pixels of one
     * line say; blurred, nothing is said at all, so the save keeps what the OCR layer said about the slant.
     */
    @Test fun blurredPrintIsNotCalledItalicHoweverItLeans() {
        val leaning = DocScanStyle.Measure(band = 20f, xHeight = 20f, stem = 3.4f, raw = 3.6f, sharp = false, slant = 0.105f, feet = 0, footed = 12, thin = 3f, stems = 20)
        assertEquals(DocScanStyle.Look(null, null, null), DocScanStyle.judge(leaning))
        assertEquals(true, DocScanStyle.judge(leaning.copy(sharp = true)).italic)
        // The same on print: upright Roboto with its rows shifted as a turn of 6 degrees shifts them, then blurred.
        val font = ScanPrint.carried("roboto_regular")
        for (text in lines) {
            val upright = ScanPrint.image(font, 42, text)
            val askew = java.awt.image.BufferedImage(upright.width + upright.height, upright.height, java.awt.image.BufferedImage.TYPE_BYTE_GRAY)
            for (y in 0 until askew.height) for (x in 0 until askew.width) {
                val from = x - ((askew.height - 1 - y) * 0.105f).toInt()
                askew.raster.setSample(x, y, 0, if (from in 0 until upright.width) upright.raster.getSample(from, y, 0) else ScanPrint.PAPER)
            }
            assertEquals("sharp, it leans: $text", true, ScanPrint.look(ScanPrint.raster(askew), text)?.italic)
            val blurred = ScanPrint.look(ScanPrint.raster(ScanPrint.worn(askew, Wear("blurred", blur = 2f))), text)
            assertNull("blurred: $text", blurred?.italic); assertNull(blurred?.bold); assertNull(blurred?.face)
        }
    }

    @Test fun linesItCannotReadTheHeightOfAreLeftAlone() {
        assertEquals(DocScanStyle.Letters.LOWER, DocScanStyle.letters("Please pay the full amount"))
        assertEquals(DocScanStyle.Letters.CAPS, DocScanStyle.letters("TOTAL DUE 2024"))
        assertNull("mostly digits", DocScanStyle.letters("4471 2024 118 9056"))
        assertNull("capitals and small letters mixed evenly", DocScanStyle.letters("Ref INV-2024 NO AB"))
        assertNull("too short", DocScanStyle.letters("of"))
        assertNull("not Latin", DocScanStyle.letters("भुगतान शुक्रवार तक करें"))
        assertNull("Tamil", DocScanStyle.letters("வெள்ளிக்கிழமைக்குள் செலுத்தவும்"))
        assertEquals("accents are Latin", DocScanStyle.Letters.LOWER, DocScanStyle.letters("café déjà réglé entièrement"))
    }

    @Test fun aOneBitScanIsReadToo() {
        val text = lines[0]
        for (p in prints.filter { !it.italic && it.file.startsWith("gelasio") || it.file.startsWith("roboto_") && !it.italic }) {
            val grey = ScanPrint.raster(ScanPrint.image(ScanPrint.carried(p.file), 50, text))
            val bits = DocScanPatch.Raster(grey.width, grey.height, 1, 1, ByteArray((grey.width + 7) / 8 * grey.height))
            for (y in 0 until grey.height) for (x in 0 until grey.width) bits.set(x, y, 0, if (grey.get(x, y) < 134) 0 else 1)
            val look = ScanPrint.look(bits, text)
            assertEquals(p.file, if (p.serif) Face.SERIF else Face.SANS, look?.face)
            assertEquals(p.file, p.bold, look?.bold)
        }
    }

    @Test fun severalLinesAreJudgedTogetherAndBlurredOnesAreLeftOut() {
        val font = ScanPrint.carried("gelasio_bold")
        val sharp = lines.map { ScanPrint.measure(ScanPrint.raster(ScanPrint.image(font, 50, it)), it)!! }
        val smeared = ScanPrint.measure(ScanPrint.raster(ScanPrint.image(font, 50, lines[0], Wear("smeared", blur = 3f))), lines[0])
        val look = DocScanStyle.judge(sharp + listOfNotNull(smeared))!!
        assertEquals(Face.SERIF, look.face); assertEquals(true, look.bold); assertEquals(false, look.italic)
        assertNull(DocScanStyle.judge(emptyList<DocScanStyle.Measure>()))
        assertFalse("a regular line among them does not turn bold", DocScanStyle.judge(lines.map {
            ScanPrint.measure(ScanPrint.raster(ScanPrint.image(ScanPrint.carried("gelasio_regular"), 50, it)), it)!!
        })!!.bold!!)
    }

    /**
     * Fonts the app does not carry, where this machine has them (Liberation, DejaVu and FreeFont on Linux; Arial, Times
     * New Roman, Georgia and Verdana on a Mac): nothing is named wrongly, and nine in ten are named in full. Skipped
     * where none is installed.
     */
    @Test fun otherFontsOnThisMachineAreToldApartToo() {
        val found = listOf(
            Triple("/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf", false, false), Triple("/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf", false, true),
            Triple("/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf", true, false), Triple("/usr/share/fonts/truetype/liberation/LiberationSerif-Bold.ttf", true, true),
            Triple("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", false, false), Triple("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", false, true),
            Triple("/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf", true, false), Triple("/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf", true, true),
            Triple("/usr/share/fonts/truetype/freefont/FreeSerif.ttf", true, false), Triple("/usr/share/fonts/truetype/freefont/FreeSerifBold.ttf", true, true),
            Triple("/System/Library/Fonts/Supplemental/Arial.ttf", false, false), Triple("/System/Library/Fonts/Supplemental/Arial Bold.ttf", false, true),
            Triple("/System/Library/Fonts/Supplemental/Times New Roman.ttf", true, false), Triple("/System/Library/Fonts/Supplemental/Times New Roman Bold.ttf", true, true),
            Triple("/System/Library/Fonts/Supplemental/Georgia.ttf", true, false), Triple("/System/Library/Fonts/Supplemental/Georgia Bold.ttf", true, true),
            Triple("/System/Library/Fonts/Supplemental/Verdana.ttf", false, false), Triple("/System/Library/Fonts/Supplemental/Verdana Bold.ttf", false, true)
        ).filter { File(it.first).canRead() }
        assumeTrue("no other fonts on this machine", found.isNotEmpty())
        val wrong = ArrayList<String>()
        var seen = 0
        var right = 0
        for ((path, serif, bold) in found) {
            val font = runCatching { ScanPrint.font(File(path)) }.getOrNull() ?: continue
            for (px in listOf(42, 50, 67)) for (wear in listOf(clean, jpeg)) for (text in lines) {
                val look = ScanPrint.look(ScanPrint.raster(ScanPrint.image(font, px, text, wear)), text)
                seen++
                if (look?.face == (if (serif) Face.SERIF else Face.SANS) && look.bold == bold) right++
                if (look?.face == (if (serif) Face.SANS else Face.SERIF) || look?.bold == true && !bold) wrong += "${File(path).name} $px ${wear.name} '$text': ${look?.face} bold ${look?.bold}"
            }
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertTrue("named $right of $seen", right * 10 >= seen * 9)
    }
}
