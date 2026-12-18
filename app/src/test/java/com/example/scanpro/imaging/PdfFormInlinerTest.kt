package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * W2-A (audit problem 1): text inside nested drawings (form XObjects) is cut out, not covered. The forms are drawn into
 * the page's own content first; what they draw must look the same, other pages that use the same form must not change,
 * and a form that can't be drawn in (a transparency group) is covered in the colour behind it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfFormInlinerTest {
    @Before fun setUp() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Application>())

    private fun reload(doc: PDDocument): PDDocument {
        val bytes = ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        doc.close()
        return PDDocument.load(bytes)
    }

    private fun text(doc: PDDocument) = PDFTextStripper().getText(doc)

    private fun operators(page: PDPage): List<String> = PDFStreamParser(page).also { it.parse() }.tokens.filterIsInstance<Operator>().map { it.name }

    private fun form(doc: PDDocument, width: Float, height: Float, draw: (PDPageContentStream) -> Unit): PDFormXObject {
        val form = PDFormXObject(doc)
        form.bBox = PDRectangle(0f, 0f, width, height)
        form.resources = PDResources()
        PDPageContentStream(doc, form, form.stream.createOutputStream(COSName.FLATE_DECODE)).use(draw)
        return form
    }

    /** A letterhead three forms deep: an orange band, "Acme Ltd" and, innermost, the phone number; moved and scaled. */
    private fun letterhead(doc: PDDocument): PDFormXObject {
        val inner = form(doc, 300f, 40f) { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(10f, 15f); cs.showText("Phone 555 1234"); cs.endText()
        }
        val middle = form(doc, 400f, 80f) { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 16f); cs.newLineAtOffset(10f, 50f); cs.showText("Acme Ltd"); cs.endText()
            cs.saveGraphicsState(); cs.transform(Matrix.getTranslateInstance(0f, 5f)); cs.drawForm(inner); cs.restoreGraphicsState()
        }
        // The middle form also has a matrix of its own: drawing it in must apply it.
        middle.cosObject.setItem(COSName.MATRIX, com.tom_roush.pdfbox.cos.COSArray().apply { listOf(1f, 0f, 0f, 1f, 5f, 0f).forEach { add(com.tom_roush.pdfbox.cos.COSFloat(it)) } })
        return form(doc, 500f, 100f) { cs ->
            cs.setNonStrokingColor(1f, 0.6f, 0.2f); cs.addRect(0f, 0f, 500f, 100f); cs.fill()
            cs.setNonStrokingColor(0f, 0f, 0f)
            cs.saveGraphicsState(); cs.transform(Matrix.getTranslateInstance(20f, 10f)); cs.drawForm(middle); cs.restoreGraphicsState()
        }
    }

    private fun pageWith(doc: PDDocument, outer: PDFormXObject, footer: String): PDPage {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.saveGraphicsState(); cs.transform(Matrix(1.1f, 0f, 0f, 1.1f, 30f, 680f)); cs.drawForm(outer); cs.restoreGraphicsState()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(72f, 400f); cs.showText(footer); cs.endText()
        }
        return page
    }

    private fun render(doc: PDDocument, page: Int): Bitmap = PDFRenderer(doc).renderImage(page, 1f)

    /** How many pixels of [a] and [b] differ by more than [tolerance] in any channel. */
    private fun differing(a: Bitmap, b: Bitmap, tolerance: Int = 24): Int {
        assertEquals(a.width, b.width); assertEquals(a.height, b.height)
        var count = 0
        val ra = IntArray(a.width); val rb = IntArray(b.width)
        for (y in 0 until a.height) {
            a.getPixels(ra, 0, a.width, 0, y, a.width, 1); b.getPixels(rb, 0, b.width, 0, y, b.width, 1)
            for (x in ra.indices) {
                val p = ra[x]; val q = rb[x]
                if ((0..2).any { abs(((p shr (it * 8)) and 0xFF) - ((q shr (it * 8)) and 0xFF)) > tolerance }) count++
            }
        }
        return count
    }

    @Test fun deletedTextThreeFormsDeepLeavesTheFileAndTheRestStays() {
        val doc0 = PDDocument()
        pageWith(doc0, letterhead(doc0), "Body text")
        reload(doc0).use { doc ->
            val phone = PdfTextEditor.spans(doc, 0).single { it.text == "Phone 555 1234" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(phone).copy(text = "")))
            assertEquals("cut out, not covered", 0, outcome.covered)
            assertEquals(1, outcome.applied)
            reload(doc).use { after ->
                val all = text(after)
                assertFalse(all, all.contains("1234"))
                assertFalse(all, all.contains("555"))
                assertTrue(all, all.contains("Acme Ltd") && all.contains("Body text"))
                // The band is still drawn (now in the page's own content) and nothing calls a form any more.
                val ops = operators(after.getPage(0))
                assertTrue(ops.contains("re") && ops.contains("f"))
                assertFalse(ops.contains("Do"))
                assertEquals(ops.count { it == "q" }, ops.count { it == "Q" })
                // The phone number's words are nowhere in the saved file, not even in a form left behind unused.
                val bytes = ByteArrayOutputStream().also { after.save(it) }.toByteArray()
                PDDocument.load(bytes).use { again -> assertFalse(text(again).contains("1234")) }
            }
        }
    }

    @Test fun aChangedLineInsideAFormIsCutAndRedrawnInItsPlace() {
        val doc0 = PDDocument()
        pageWith(doc0, letterhead(doc0), "Body text")
        reload(doc0).use { doc ->
            val phone = PdfTextEditor.spans(doc, 0).single { it.text == "Phone 555 1234" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(phone).copy(text = "Phone 555 9876")))
            assertEquals(0, outcome.covered)
            reload(doc).use { after ->
                val spans = PdfTextEditor.spans(after, 0)
                assertFalse(text(after).contains("1234"))
                val changed = spans.single { it.text == "Phone 555 9876" }
                assertEquals(phone.left, changed.left, 0.5f)
                assertEquals(phone.bottom, changed.bottom, 0.5f)
                assertEquals(phone.fontSize, changed.fontSize, 0.1f)
            }
        }
    }

    @Test fun drawingFormsInLooksTheSame() {
        val doc0 = PDDocument()
        pageWith(doc0, letterhead(doc0), "Body text")
        reload(doc0).use { doc ->
            val before = render(doc, 0)
            val textBefore = text(doc)
            assertEquals(3, PdfFormInliner.inline(doc, doc.getPage(0)))
            reload(doc).use { after ->
                assertEquals(textBefore, text(after))
                val changed = differing(before, render(after, 0))
                assertTrue("$changed pixels differ", changed < before.width * before.height / 1000)
            }
        }
    }

    @Test fun aFormUsedOnTwoPagesChangesOnlyThePageEdited() {
        val doc0 = PDDocument()
        val shared = letterhead(doc0)
        pageWith(doc0, shared, "First page")
        pageWith(doc0, shared, "Second page")
        reload(doc0).use { doc ->
            // What the one-page preview asks before Save: which other pages draw the drawings page 1 draws.
            val names = (doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.XOBJECT) as COSDictionary).keySet().map { it.name }.toSet()
            assertEquals(setOf(1), PdfFormInliner.pagesSharing(doc, 0, names, HashMap()))
            val secondBefore = render(doc, 1)
            val phone = PdfTextEditor.spans(doc, 0).single { it.text == "Phone 555 1234" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(phone).copy(text = "")))
            assertEquals(0, outcome.covered)
            assertEquals(setOf(1), outcome.sharedPages)
            reload(doc).use { after ->
                val stripper = PDFTextStripper()
                stripper.startPage = 1; stripper.endPage = 1
                assertFalse(stripper.getText(after).contains("1234"))
                stripper.startPage = 2; stripper.endPage = 2
                val second = stripper.getText(after)
                assertTrue(second, second.contains("Phone 555 1234") && second.contains("Acme Ltd"))
                // The second page still draws the form, and looks as it did; the user is told the words stay there (M2).
                assertTrue(operators(after.getPage(1)).contains("Do"))
                assertEquals(0, differing(secondBefore, render(after, 1)))
            }
        }
    }

    @Test fun aFormsOwnResourceNamesThatClashWithThePagesAreRenamed() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc0.addPage(page)
        // The form calls Times "F1"; the page calls Courier "F1" too.
        val form = PDFormXObject(doc0)
        form.bBox = PDRectangle(0f, 0f, 300f, 60f)
        val formResources = PDResources()
        formResources.put(COSName.getPDFName("F1"), PDType1Font.TIMES_ROMAN)
        form.resources = formResources
        form.stream.createOutputStream(COSName.FLATE_DECODE).use { it.write("BT /F1 14 Tf 10 20 Td (Serif words) Tj ET".toByteArray()) }
        val pageResources = PDResources()
        pageResources.put(COSName.getPDFName("F1"), PDType1Font.COURIER)
        val formName = pageResources.add(form)
        page.resources = pageResources
        val content = com.tom_roush.pdfbox.pdmodel.common.PDStream(doc0)
        content.createOutputStream(COSName.FLATE_DECODE).use {
            it.write("BT /F1 12 Tf 72 700 Td (Mono words) Tj ET q 1 0 0 1 72 600 cm /${formName.name} Do Q".toByteArray())
        }
        page.setContents(content)
        reload(doc0).use { doc ->
            val before = render(doc, 0)
            assertEquals(1, PdfFormInliner.inline(doc, doc.getPage(0)))
            reload(doc).use { after ->
                val spans = PdfTextEditor.spans(after, 0)
                assertEquals("Courier", spans.single { it.text == "Mono words" }.fontName)
                assertEquals("Times-Roman", spans.single { it.text == "Serif words" }.fontName)
                assertTrue(differing(before, render(after, 0)) < before.width * before.height / 1000)
            }
        }
    }

    @Test fun aTransparencyGroupIsCoveredInTheColourBehindItAndSaidSo() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc0.addPage(page)
        val group = form(doc0, 300f, 40f) { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(10f, 15f); cs.showText("Secret 4242"); cs.endText()
        }
        group.cosObject.setItem(COSName.getPDFName("Group"), COSDictionary().apply { setName(COSName.S, "Transparency") })
        PDPageContentStream(doc0, page).use { cs ->
            // A dark blue header with the group's words on it.
            cs.setNonStrokingColor(0.1f, 0.2f, 0.6f); cs.addRect(0f, 650f, 595f, 120f); cs.fill()
            cs.saveGraphicsState(); cs.transform(Matrix.getTranslateInstance(60f, 680f)); cs.drawForm(group); cs.restoreGraphicsState()
        }
        reload(doc0).use { doc ->
            val secret = PdfTextEditor.spans(doc, 0).single { it.text == "Secret 4242" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(secret).copy(text = "")), background = RenderedBackground)
            assertEquals(1, outcome.covered)
            assertEquals(listOf(secret.index), outcome.coveredEdits.map { it.index })
            reload(doc).use { after ->
                // Where the words were is now header blue, not a white patch.
                val bitmap = render(after, 0)
                val p = bitmap.getPixel(((secret.left + secret.right) / 2).toInt(), ((secret.top + secret.bottom) / 2).toInt())
                assertTrue("pixel %06x".format(p and 0xFFFFFF), abs(((p shr 16) and 0xFF) - 26) < 20 && abs((p and 0xFF) - 153) < 20)
            }
        }
    }

    @Test fun backgroundAroundReadsTheColourOutsideTheLine() {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF2050A0.toInt())
        // Black "letters" inside the line's box must not count.
        for (x in 50..150) for (y in 40..60) bitmap.setPixel(x, y, 0xFF000000.toInt())
        val colour = backgroundAround(bitmap, floatArrayOf(50f, 40f, 150f, 60f), 1f)
        assertEquals(0x2050A0, colour)
    }

    /** An uncompressed form showing [words] in Helvetica, so the saved file's bytes show whether the words are still in it. */
    private fun plainForm(doc: PDDocument, words: String): PDFormXObject {
        val form = PDFormXObject(doc)
        form.bBox = PDRectangle(0f, 0f, 300f, 40f)
        form.resources = PDResources()
        PDPageContentStream(doc, form, form.stream.createOutputStream()).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(10f, 15f); cs.showText(words); cs.endText()
        }
        return form
    }

    private fun savedBytes(doc: PDDocument): String = String(ByteArrayOutputStream().also { doc.save(it) }.toByteArray(), Charsets.ISO_8859_1)

    @Test fun aFormListedInResourcesAnotherPageSharesButDoesNotDrawLeavesTheFile() {
        for (inherited in listOf(false, true)) {
            val doc0 = PDDocument()
            val form = plainForm(doc0, "Phone 555 1234")
            val first = PDPage(PDRectangle.A4).also(doc0::addPage)
            val second = PDPage(PDRectangle.A4).also(doc0::addPage)
            PDPageContentStream(doc0, first).use { cs ->
                cs.saveGraphicsState(); cs.transform(Matrix.getTranslateInstance(60f, 700f)); cs.drawForm(form); cs.restoreGraphicsState()
            }
            PDPageContentStream(doc0, second).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 12f); cs.newLineAtOffset(72f, 400f); cs.showText("Second page"); cs.endText()
            }
            // One resources dictionary for both pages (or for the page tree, inherited), as some generators write.
            val shared = COSDictionary()
            for (page in listOf(first, second)) {
                val own = page.cosObject.getDictionaryObject(COSName.RESOURCES) as COSDictionary
                for (key in own.keySet()) {
                    val into = shared.getDictionaryObject(key) as? COSDictionary ?: COSDictionary().also { shared.setItem(key, it) }
                    val from = own.getDictionaryObject(key) as? COSDictionary ?: continue
                    for (name in from.keySet()) into.setItem(name, from.getItem(name))
                }
            }
            if (inherited) {
                first.cosObject.removeItem(COSName.RESOURCES); second.cosObject.removeItem(COSName.RESOURCES)
                doc0.pages.cosObject.setItem(COSName.RESOURCES, shared)
            } else {
                first.cosObject.setItem(COSName.RESOURCES, shared); second.cosObject.setItem(COSName.RESOURCES, shared)
            }
            assertTrue(savedBytes(doc0).contains("Phone 555 1234"))
            reload(doc0).use { doc ->
                if (!inherited) assertTrue(doc.getPage(0).cosObject.getDictionaryObject(COSName.RESOURCES) === doc.getPage(1).cosObject.getDictionaryObject(COSName.RESOURCES))
                val names = (doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.XOBJECT) as COSDictionary).keySet().map { it.name }.toSet()
                assertEquals(emptySet<Int>(), PdfFormInliner.pagesSharing(doc, 0, names, HashMap()))
                val phone = PdfTextEditor.spans(doc, 0).single { it.text == "Phone 555 1234" }
                val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(phone).copy(text = "")))
                assertEquals(0, outcome.covered)
                assertEquals("no other page draws it", emptySet<Int>(), outcome.sharedPages)
                assertEquals(names, outcome.drawnIn[0])
                assertFalse(outcome.sharedElsewhere)
                val bytes = savedBytes(doc)
                assertFalse("inherited=$inherited: the deleted words are nowhere in the saved file", bytes.contains("555 1234"))
                reload(doc).use { after ->
                    val stripper = PDFTextStripper()
                    stripper.startPage = 2; stripper.endPage = 2
                    assertTrue("the second page is untouched", stripper.getText(after).contains("Second page"))
                }
            }
        }
    }

    @Test fun aFormThatPaintsWithAPatternIsCoveredNotDrawnIn() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4).also(doc0::addPage)
        val function = COSDictionary().apply {
            setInt(COSName.FUNCTION_TYPE, 2)
            setItem(COSName.DOMAIN, com.tom_roush.pdfbox.cos.COSArray().apply { add(COSInteger.ZERO); add(COSInteger.ONE) })
            setItem(COSName.C0, com.tom_roush.pdfbox.cos.COSArray().apply { add(COSInteger.ONE); add(COSInteger.ZERO); add(COSInteger.ZERO) })
            setItem(COSName.C1, com.tom_roush.pdfbox.cos.COSArray().apply { add(COSInteger.ZERO); add(COSInteger.ZERO); add(COSInteger.ONE) })
            setInt(COSName.N, 1)
        }
        val shading = COSDictionary().apply {
            setInt(COSName.SHADING_TYPE, 2)
            setItem(COSName.COLORSPACE, COSName.DEVICERGB)
            setItem(COSName.COORDS, com.tom_roush.pdfbox.cos.COSArray().apply { listOf(0, 0, 300, 0).forEach { add(COSInteger.get(it.toLong())) } })
            setItem(COSName.FUNCTION, function)
        }
        val pattern = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.PATTERN)
            setInt(COSName.PATTERN_TYPE, 2)
            setItem(COSName.SHADING, shading)
        }
        val form = PDFormXObject(doc0)
        form.bBox = PDRectangle(0f, 0f, 300f, 40f)
        form.resources = PDResources().apply {
            cosObject.setItem(COSName.PATTERN, COSDictionary().apply { setItem(COSName.getPDFName("P0"), pattern) })
            cosObject.setItem(COSName.FONT, COSDictionary().apply { setItem(COSName.getPDFName("F1"), PDType1Font.HELVETICA.cosObject) })
        }
        form.stream.createOutputStream().use {
            it.write("/Pattern cs /P0 scn 0 0 300 40 re f 0 g BT /F1 12 Tf 10 15 Td (Secret 4242) Tj ET".toByteArray())
        }
        PDPageContentStream(doc0, page).use { cs ->
            // Scaled to half, as an N-up tool does: the gradient is placed in the form's space.
            cs.saveGraphicsState(); cs.transform(Matrix(0.5f, 0f, 0f, 0.5f, 100f, 600f)); cs.drawForm(form); cs.restoreGraphicsState()
        }
        reload(doc0).use { doc ->
            val secret = PdfTextEditor.spans(doc, 0).single { it.text == "Secret 4242" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(secret).copy(text = "")))
            assertEquals("covered (and said so), not drawn in where its gradient would move", 1, outcome.covered)
            reload(doc).use { after -> assertTrue(operators(after.getPage(0)).contains("Do")) }
        }
        // Drawn in directly, it is left as it is too.
        reload(PDDocument().also { d ->
            val p = PDPage(PDRectangle.A4).also(d::addPage)
            val f = PDFormXObject(d)
            f.bBox = PDRectangle(0f, 0f, 10f, 10f)
            f.resources = PDResources().apply { cosObject.setItem(COSName.PATTERN, COSDictionary().apply { setItem(COSName.getPDFName("P0"), pattern) }) }
            f.stream.createOutputStream().use { it.write("/Pattern cs /P0 scn 0 0 10 10 re f".toByteArray()) }
            PDPageContentStream(d, p).use { it.drawForm(f) }
        }).use { doc -> assertEquals(0, PdfFormInliner.inline(doc, doc.getPage(0))) }
    }
}
