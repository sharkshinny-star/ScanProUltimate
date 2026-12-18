package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Redact areas must remove what is under a box, not cover it (owner's report, 2026-12-18). A page holding the secret
 * as text, as marked-content ActualText, inside a form, in a link, in the structure tree and in a picture that the box
 * half covers is redacted by a box over its top half; then no stream (inflated) and no string anywhere in the file
 * holds the secret, the picture's pixels under the box are black and those outside are as drawn, and the untouched
 * page keeps its text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class RedactAreasPrivacyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val grey = Color.rgb(128, 128, 128)
    private val red = Color.rgb(220, 20, 20)

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "redact-areas-privacy").apply { deleteRecursively(); mkdirs() }
    }

    /** Page 1 (400 x 300): the secret in every form, a red picture at display y 100..200. Page 2: nothing secret. */
    private fun secretDocument(): PDDocument {
        val doc = PDDocument()
        val font = PDType1Font.HELVETICA
        val page = PDPage(PDRectangle(400f, 300f))
        doc.addPage(page)
        val resources = PDResources()
        val fontName = resources.add(font)
        val picture = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(red) }
        val image = LosslessFactory.createFromImage(doc, picture)
        val imageName = resources.add(image)
        val form = PDFormXObject(doc).apply {
            bBox = PDRectangle(400f, 300f)
            this.resources = PDResources().also { it.put(fontName, font) }
            contentStream.createOutputStream().use {
                it.write("BT /${fontName.name} 12 Tf 50 260 Td (Alice Formtext) Tj ET".toByteArray(Charsets.ISO_8859_1))
            }
        }
        val formName = resources.add(form)
        page.resources = resources
        val content = """
            /Span <</ActualText (Alice Secret) /Alt (Alice Secret)>> BDC
            BT /${fontName.name} 18 Tf 50 230 Td (Alice Secret) Tj ET
            EMC
            BT /${fontName.name} 12 Tf 50 40 Td (Visible footer) Tj ET
            q 100 0 0 100 250 100 cm /${imageName.name} Do Q
            q /${formName.name} Do Q
        """.trimIndent()
        page.setContents(PDStream(doc, content.byteInputStream(Charsets.ISO_8859_1)))
        page.annotations = listOf(PDAnnotationLink().apply {
            rectangle = PDRectangle(40f, 220f, 200f, 30f)
            action = PDActionURI().apply { uri = "https://secret.example/Alice" }
        })
        // A tagged PDF: the structure tree carries the words as ActualText and Alt.
        val element = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("StructElem"))
            setItem(COSName.S, COSName.getPDFName("P"))
            setItem(COSName.getPDFName("ActualText"), COSString("Alice Secret"))
            setItem(COSName.getPDFName("Alt"), COSString("Alice Secret"))
            setItem(COSName.PG, page.cosObject)
        }
        val root = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("StructTreeRoot"))
            setItem(COSName.K, COSArray().also { it.add(element) })
        }
        doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)
        doc.documentInformation.title = "Alice Secret"

        val second = PDPage(PDRectangle(400f, 300f))
        doc.addPage(second)
        second.resources = PDResources().also { it.put(fontName, font) }
        second.setContents(PDStream(doc, "BT /${fontName.name} 12 Tf 50 150 Td (Nothing to hide) Tj ET".byteInputStream(Charsets.ISO_8859_1)))
        return doc
    }

    /** Stands in for PdfRenderer: the page as grey, with the red picture where page 1 draws it. */
    private fun draw(index: Int, target: Bitmap) {
        target.eraseColor(grey)
        if (index != 0) return
        val s = target.width / 400f
        Canvas(target).drawRect(250f * s, 100f * s, 350f * s, 200f * s, Paint().apply { color = red })
    }

    private fun redact(): File = runBlocking {
        val out = File(dir, "redacted.pdf")
        secretDocument().use { doc ->
            val matches = PdfRedactTools.boxesToMatches(listOf(PdfRedactTools.DrawnBox(0, 0f, 0f, 1f, 0.5f)), doc.numberOfPages) { 400f to 300f }
            PdfRedactTools.writeRedacted(doc, matches, { 400f to 300f }, ::draw, out)
        }
        out
    }

    /** Every string and every stream's decoded bytes (pictures as stored) in [doc], walked from every object. */
    private fun everything(doc: PDDocument): List<String> {
        val found = ArrayList<String>()
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(value: COSBase?) {
            val v = if (value is COSObject) value.getObject() else value
            if (v == null || !seen.add(v)) return
            when (v) {
                is COSString -> found += v.string
                is COSStream -> {
                    val filters = v.filters
                    val dct = filters == COSName.DCT_DECODE || (filters as? COSArray)?.contains(COSName.DCT_DECODE) == true
                    val bytes = (if (dct) v.createRawInputStream() else v.createInputStream()).use { it.readBytes() }
                    found += String(bytes, Charsets.ISO_8859_1)
                    found += String(bytes, Charsets.UTF_16BE)
                    v.entrySet().forEach { walk(it.value) }
                }
                is COSDictionary -> v.entrySet().forEach { walk(it.value) }
                is COSArray -> v.forEach { walk(it) }
                else -> Unit
            }
        }
        doc.document.objects.forEach { walk(it) }
        walk(doc.document.trailer)
        return found
    }

    @Test
    fun noStreamOrStringHoldsTheRedactedWords() {
        val out = redact()
        assertFalse("raw file", String(out.readBytes(), Charsets.ISO_8859_1).contains("Alice"))
        PDDocument.load(out).use { doc ->
            val all = everything(doc)
            assertTrue("the walk saw the file's streams (${all.size})", all.size > 3)
            assertTrue("the walk reads inflated streams", all.any { it.contains("Nothing to hide") })
            for (word in listOf("Alice", "Formtext", "secret.example")) {
                assertFalse("'$word' left in the file", all.any { it.contains(word) })
            }
            // Untouched page: still real text.
            val stripper = PDFTextStripper().apply { startPage = 2; endPage = 2 }
            assertTrue(stripper.getText(doc).contains("Nothing to hide"))
        }
    }

    @Test
    fun linksStructureTreeAndActualTextAreGone() {
        PDDocument.load(redact()).use { doc ->
            assertTrue("no links on the redacted page", doc.getPage(0).annotations.isEmpty())
            val catalog = doc.documentCatalog.cosObject
            assertNull("no structure tree", catalog.getDictionaryObject(COSName.STRUCT_TREE_ROOT))
            assertNull("no document information", doc.document.trailer.getDictionaryObject(COSName.INFO))
            val stripper = PDFTextStripper().apply { startPage = 1; endPage = 1 }
            assertFalse(stripper.getText(doc).contains("Alice"))
        }
    }

    @Test
    fun picturePixelsUnderTheBoxAreBlackAndTheRestAsDrawn() {
        PDDocument.load(redact()).use { doc ->
            val page = doc.getPage(0)
            val names = page.resources.xObjectNames.toList()
            assertEquals("the redacted page is one picture", 1, names.size)
            val image = page.resources.getXObject(names[0]) as PDImageXObject
            val bitmap = image.image
            val w = bitmap.width
            val h = bitmap.height
            fun near(actual: Int, expected: Int) =
                Math.abs(Color.red(actual) - Color.red(expected)) < 24 &&
                    Math.abs(Color.green(actual) - Color.green(expected)) < 24 &&
                    Math.abs(Color.blue(actual) - Color.blue(expected)) < 24
            // The red picture at display x 250..350, y 100..200; the box covers y 0..150 (plus its 1.5 pt margin).
            assertTrue("picture under the box is black", near(bitmap.getPixel((300f / 400f * w).toInt(), (125f / 300f * h).toInt()), Color.BLACK))
            assertTrue("picture outside the box is unchanged", near(bitmap.getPixel((300f / 400f * w).toInt(), (185f / 300f * h).toInt()), red))
            assertTrue("text under the box is black", near(bitmap.getPixel((80f / 400f * w).toInt(), (70f / 300f * h).toInt()), Color.BLACK))
            assertTrue("the footer outside the box is as drawn", near(bitmap.getPixel((80f / 400f * w).toInt(), (260f / 300f * h).toInt()), grey))
            // The whole box: every sampled pixel inside is black.
            for (x in 0 until w step 37) for (y in 0 until (h * 0.49f).toInt() step 29) {
                assertTrue("($x, $y) under the box", near(bitmap.getPixel(x, y), Color.BLACK))
            }
        }
    }
}
