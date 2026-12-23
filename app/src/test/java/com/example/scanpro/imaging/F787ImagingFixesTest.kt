package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F787: Remove hidden data, Redact and the CSV reader on files the earlier checks did not cover. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class F787ImagingFixesTest {
    @get:Rule val folder = TemporaryFolder()

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    private fun name(text: String) = COSName.getPDFName(text)

    /** A form drawing [operators]; without [resources] it draws from the list of the page that shows it. */
    private fun form(doc: PDDocument, operators: String, resources: COSDictionary? = null): COSStream = doc.document.createCOSStream().apply {
        setItem(COSName.TYPE, COSName.XOBJECT)
        setItem(COSName.SUBTYPE, COSName.FORM)
        setItem(COSName.BBOX, PDRectangle(200f, 200f).cosArray)
        if (resources != null) setItem(COSName.RESOURCES, resources)
        createOutputStream().use { it.write(operators.toByteArray()) }
    }

    private fun page(doc: PDDocument, operators: String, xobjects: Map<String, COSStream>, layer: PDOptionalContentGroup? = null): PDPage {
        val page = PDPage(PDRectangle(200f, 200f))
        page.resources = PDResources().apply {
            cosObject.setItem(COSName.XOBJECT, COSDictionary().apply { xobjects.forEach { (k, v) -> setItem(name(k), v) } })
            if (layer != null) cosObject.setItem(COSName.PROPERTIES, COSDictionary().apply { setItem(name("L"), layer) })
        }
        page.setContents(PDStream(doc).apply { createOutputStream().use { it.write(operators.toByteArray()) } })
        doc.addPage(page)
        return page
    }

    private fun PDDocument.hiddenLayer(): PDOptionalContentGroup {
        val group = PDOptionalContentGroup("Draft")
        documentCatalog.ocProperties = PDOptionalContentProperties().apply { addGroup(group); setGroupEnabled(group, false) }
        return group
    }

    private fun xobjectNames(page: PDPage) = page.resources.xObjectNames.map { it.name }.toSet()

    @Test fun aFormWithoutItsOwnListDoesNotKeepTheHiddenPicture() {
        PDDocument().use { doc ->
            val layer = doc.hiddenLayer()
            val page = page(
                doc, "/OC /L BDC /Secret Do EMC /Plain Do",
                mapOf("Secret" to form(doc, "0 0 5 5 re f", COSDictionary()), "Plain" to form(doc, "/Logo Do"), "Logo" to form(doc, "1 1 5 5 re f", COSDictionary())),
                layer
            )
            assertEquals(1, PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))[Category.HIDDEN_LAYERS])
            assertEquals("the hidden picture goes, what the plain form draws stays", setOf("Plain", "Logo"), xobjectNames(page))
        }
    }

    @Test fun aFormHiddenOnOnePageAndShownOnAnotherKeepsItsPictureThere() {
        PDDocument().use { doc ->
            val layer = doc.hiddenLayer()
            val shared = form(doc, "/Logo Do")
            val logo = form(doc, "1 1 5 5 re f", COSDictionary())
            val hiddenHere = page(doc, "/OC /L BDC /Plain Do EMC", mapOf("Plain" to shared, "Logo" to logo), layer)
            val shownHere = page(doc, "/Plain Do", mapOf("Plain" to shared, "Logo" to logo))
            PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))
            assertEquals(emptySet<String>(), xobjectNames(hiddenHere))
            assertEquals(setOf("Plain", "Logo"), xobjectNames(shownHere))
        }
    }

    @Test fun hiddenPartsInsideAFormSharedByTwoPagesGoFromBoth() {
        PDDocument().use { doc ->
            val layer = doc.hiddenLayer()
            val shared = form(doc, "/OC /L BDC /Secret Do EMC 2 2 3 3 re f")
            val secret = form(doc, "0 0 5 5 re f", COSDictionary())
            val pages = List(2) { page(doc, "/Plain Do", mapOf("Plain" to shared, "Secret" to secret), layer) }
            PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))
            pages.forEach { assertEquals(setOf("Plain"), xobjectNames(it)) }
            val left = shared.createInputStream().use { it.readBytes() }.toString(Charsets.ISO_8859_1)
            assertFalse(left, left.contains("Secret"))
            assertTrue(left, left.contains("re"))
        }
    }

    @Test fun aHiddenPartThatIsNeverClosedGoesToo() {
        PDDocument().use { doc ->
            val layer = doc.hiddenLayer()
            val page = page(doc, "1 1 2 2 re f /OC /L BDC /Secret Do", mapOf("Secret" to form(doc, "0 0 5 5 re f", COSDictionary())), layer)
            PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))
            assertEquals(emptySet<String>(), xobjectNames(page))
        }
    }

    @Test fun aBlankPageDoesNotStopTheRemoval() {
        PDDocument().use { doc ->
            doc.hiddenLayer()
            doc.addPage(PDPage())
            assertEquals(1, PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))[Category.HIDDEN_LAYERS])
        }
    }

    @Test fun anUnreadableStreamStopsTheRemovalInsteadOfClaimingIt() {
        PDDocument().use { doc ->
            val layer = doc.hiddenLayer()
            val broken = form(doc, "0 0 5 5 re f", COSDictionary())
            // Says it is packed, but is not: it cannot be read, so nobody knows what it draws.
            broken.createRawOutputStream().use { it.write("not packed".toByteArray()) }
            broken.setItem(COSName.FILTER, name("NoSuchFilter"))
            page(doc, "/Broken Do", mapOf("Broken" to broken), layer)
            assertThrows(UserFacingException::class.java) { PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS)) }
        }
    }

    @Test fun aPageThatIsNotRedactedKeepsWhatAFormWithoutItsOwnListDraws() {
        PDDocument().use { doc ->
            val page = page(
                doc, "/Plain Do",
                mapOf("Plain" to form(doc, "/Inner Do"), "Inner" to form(doc, "/Logo Do"), "Logo" to form(doc, "1 1 5 5 re f", COSDictionary()), "Other" to form(doc, "f", COSDictionary()))
            )
            val kept = PdfRedactTools.cleanResources(page.resources, page, HashSet())!!
            assertEquals("a picture only another page shows still goes", setOf("Plain", "Inner", "Logo"), kept.xObjectNames.map { it.name }.toSet())
        }
    }

    @Test fun aMatchCaseRedactionAllowsTheSameWordInOtherCapitals() = runBlocking {
        val out = File(folder.root, "case.pdf")
        PDDocument().use { doc ->
            listOf("Written by Mark today", "Leave no mark here").forEach { line ->
                val page = PDPage(PDRectangle(300f, 200f)).also(doc::addPage)
                PDPageContentStream(doc, page).use {
                    it.beginText(); it.setFont(PDType1Font.HELVETICA, 14f); it.newLineAtOffset(20f, 100f); it.showText(line); it.endText()
                }
            }
            val found = PdfRedactTools.findMatches(doc, listOf("Mark"), matchCase = true)
            assertEquals(listOf(0), found.map { it.page })
            PdfRedactTools.writeRedacted(
                source = doc, matches = found, pageSize = { 300f to 200f }, draw = { _, target -> target.eraseColor(Color.WHITE) },
                outputFile = out, terms = listOf("Mark"), matchCase = true
            )
        }
        PDDocument.load(out).use { assertTrue(PDFTextStripper().getText(it).contains("mark")) }
        PdfRedactTools.verifyRedacted(out, listOf("Mark"), matchCase = true)
        assertThrows("the exact word is still refused", UserFacingException::class.java) {
            PdfRedactTools.verifyRedacted(out, listOf("mark"), matchCase = true)
        }
        assertThrows("without Match case any capitals are refused", UserFacingException::class.java) {
            PdfRedactTools.verifyRedacted(out, listOf("Mark"))
        }
        Unit
    }

    @Test fun theBoxesOfSlantedWordsCoverTheirLetters() {
        val size = 20f
        for (turn in listOf(0, 90, 180, 270)) for (degrees in listOf(20.0, 30.0, 45.0, 60.0, 120.0, 210.0, 330.0)) PDDocument().use { doc ->
            val page = PDPage(PDRectangle(400f, 400f)).also(doc::addPage)
            page.rotation = turn
            val a = Math.toRadians(degrees)
            val (c, s) = cos(a).toFloat() to sin(a).toFloat()
            PDPageContentStream(doc, page).use {
                it.beginText(); it.setFont(PDType1Font.HELVETICA, size)
                it.setTextMatrix(Matrix(c, s, -s, c, 200f, 200f)); it.showText("H"); it.endText()
            }
            val box = PdfRedactTools.findMatches(doc, listOf("H"), matchCase = true, wholeWords = false).map { it.rect }.single()
            val width = PDType1Font.HELVETICA.getStringWidth("H") / 1000f * size
            // The corners of the capital, turned with the text: from its baseline to its height of about 0.72 em.
            for (along in listOf(0f, width)) for (up in listOf(0f, size * 0.72f)) {
                val x = 200f + c * along - s * up
                val y = 200f + s * along + c * up
                val seen = PdfCropTools.userRectToDisplay(x, y, x, y, turn, 400f, 400f)
                val where = "turn $turn, $degrees degrees: $seen in $box"
                assertTrue(where, seen.left >= box.left - 0.1f && seen.left <= box.right + 0.1f)
                assertTrue(where, seen.top >= box.top - 0.1f && seen.top <= box.bottom + 0.1f)
            }
            assertTrue("$box stays close to the letter", box.width() < 3 * size && box.height() < 3 * size)
        }
    }

    @Test fun oneVeryWideCsvRowDoesNotPadEveryOther() {
        val csv = ",".repeat(5_000) + "\n" + "a\n".repeat(10_000)
        val html = OfficeToHtml.convert(OfficeToHtml.Kind.CSV, ByteArrayInputStream(csv.toByteArray()), "T")
        assertTrue("length ${html.length}", html.length < 10_000_000)
        assertEquals("every row is there", 10_000, Regex("<td>a</td>").findAll(html).count())
        val small = OfficeToHtml.convert(OfficeToHtml.Kind.CSV, ByteArrayInputStream("a,b,c\nd".toByteArray()), "T")
        assertTrue("a short row is still filled up", small.contains("<td>d</td><td></td><td></td>"))
    }
}
