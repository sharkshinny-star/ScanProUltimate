package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fixes from the tools audit, part B (T41): each test failed before its fix. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class EditingToolsAuditFixesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "audit-b-fixes").apply { deleteRecursively(); mkdirs() }
    }

    // ---- B05: a form value must never be flattened in empty ----

    /** A one-field form as another app leaves it: the value stored, NeedAppearances set, no appearance drawn. */
    private fun formWithStoredValue(doc: PDDocument, value: String): PDPage {
        val page = PDPage(PDRectangle.A4).also { doc.addPage(it) }
        val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
        form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
        form.defaultAppearance = "/Helv 0 Tf 0 g"
        val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
        val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
        form.fields.add(field)
        page.annotations = listOf<PDAnnotation>(widget)
        field.cosObject.setString(COSName.V, value)
        form.needAppearances = true
        return page
    }

    @Test
    fun flattenRefusesAValueItCannotDrawInsteadOfLosingIt() {
        PDDocument().use { doc ->
            val page = formWithStoredValue(doc, "नमस्ते")
            try {
                PdfCleanupTools.flattenDocument(doc)
                fail("a value Helvetica cannot draw was flattened (it would have been lost)")
            } catch (expected: UserFacingException) {
            }
            // Nothing was changed: the field and its value are still there for a viewer to show.
            val form = assertNotNull(doc.documentCatalog.acroForm).let { doc.documentCatalog.acroForm!! }
            assertEquals("नमस्ते", form.getField("name").valueAsString)
            assertEquals(1, page.annotations.size)
        }
    }

    @Test
    fun flattenDrawsAStoredValueThatHasNoAppearanceYet() {
        PDDocument().use { doc ->
            formWithStoredValue(doc, "Ada Lovelace")
            val count = PdfCleanupTools.flattenDocument(doc)
            assertEquals(1, count.fields)
            val saved = File(dir, "flat.pdf").also { doc.save(it) }
            PDDocument.load(saved).use { assertTrue(PDFTextStripper().getText(it).contains("Ada Lovelace")) }
        }
    }

    @Test
    fun fillFormsWithFlattenRefusesAStoredValueItCannotDraw() = runBlocking {
        val source = File(dir, "filled-elsewhere.pdf")
        PDDocument().use { doc -> formWithStoredValue(doc, "नमस्ते"); doc.save(source) }
        val out = File(dir, "out.pdf")
        try {
            PdfFormEngine.fill(context, Uri.fromFile(source), emptyMap(), flatten = true, outputFile = out)
            fail("the stored Hindi answer was flattened away")
        } catch (expected: UserFacingException) {
        }
        assertTrue(!out.exists() || out.length() == 0L)
    }
}

