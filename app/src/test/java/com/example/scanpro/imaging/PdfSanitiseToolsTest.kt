package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDJavascriptNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionLaunch
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Remove hidden data (N7): every kind is found and counted, removed when ticked, and the visible text survives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfSanitiseToolsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    /**
     * One page with body text and a hidden layer's text, carrying one of each kind: details (title, author) and XMP,
     * an attached file and a file-attachment annotation, a document script, an opening script, a launch action and
     * a web link, a sticky note and a highlight with its pop-up, a filled text field, a thumbnail and editing data.
     */
    private fun loaded(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        doc.documentInformation.title = "Secret plans"
        doc.documentInformation.author = "Jane Doe"
        doc.documentCatalog.metadata = PDMetadata(doc).apply { importXMPMetadata("<x:xmpmeta xmlns:x='adobe:ns:meta/'/>".toByteArray()) }

        val names = PDDocumentNameDictionary(doc.documentCatalog)
        val file = PDComplexFileSpecification().apply {
            this.file = "notes.txt"
            embeddedFile = PDEmbeddedFile(doc, "private notes".byteInputStream())
        }
        names.embeddedFiles = PDEmbeddedFilesNameTreeNode().apply { this.names = mapOf("notes.txt" to file) }
        names.setJavascript(PDJavascriptNameTreeNode().apply { this.names = mapOf("init" to PDActionJavaScript("app.alert('hi')")) })
        doc.documentCatalog.names = names
        doc.documentCatalog.openAction = PDActionJavaScript("this.print()")
        page.cosObject.setItem(COSName.AA, COSDictionary().apply { setItem(COSName.O, PDActionLaunch().cosObject) })

        // Layers: "Visible" stays on, "Draft notes" is off when the PDF opens.
        val properties = PDOptionalContentProperties()
        val visible = PDOptionalContentGroup("Visible")
        val hidden = PDOptionalContentGroup("Draft notes")
        properties.addGroup(visible)
        properties.addGroup(hidden)
        properties.setGroupEnabled(hidden, false)
        doc.documentCatalog.ocProperties = properties
        page.resources = PDResources()
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body text stays"); cs.endText()
            cs.beginMarkedContent(COSName.OC, hidden)
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 600f); cs.showText("Hidden layer words"); cs.endText()
            cs.endMarkedContent()
            cs.beginMarkedContent(COSName.OC, visible)
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 500f); cs.showText("Visible layer words"); cs.endText()
            cs.endMarkedContent()
        }

        val link = PDAnnotationLink().apply { rectangle = PDRectangle(72f, 690f, 100f, 20f); action = PDActionURI().apply { uri = "https://example.com" } }
        val attachment = PDAnnotationFileAttachment().apply { rectangle = PDRectangle(300f, 700f, 20f, 20f); this.file = file }
        val note = PDAnnotationText().apply { rectangle = PDRectangle(400f, 700f, 20f, 20f); contents = "Reviewer note" }
        val highlight = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply {
            rectangle = PDRectangle(72f, 695f, 100f, 14f)
            quadPoints = floatArrayOf(72f, 709f, 172f, 709f, 72f, 695f, 172f, 695f)
        }
        val popup = PDAnnotationPopup().apply { rectangle = PDRectangle(400f, 500f, 150f, 100f); cosObject.setItem(COSName.PARENT, highlight) }
        highlight.popup = popup

        val form = PDAcroForm(doc)
        doc.documentCatalog.acroForm = form
        form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
        form.defaultAppearance = "/Helv 0 Tf 0 g"
        val field = PDTextField(form).apply { partialName = "name" }
        val widget = field.widgets.single().apply { rectangle = PDRectangle(72f, 400f, 200f, 20f); this.page = page }
        form.fields = listOf(field)
        page.annotations = listOf(link, attachment, note, highlight, popup, widget as PDAnnotationWidget)
        field.value = "Jane"

        page.cosObject.setItem(COSName.getPDFName("Thumb"), PDStream(doc).cosObject)
        page.cosObject.setItem(COSName.getPDFName("PieceInfo"), COSDictionary())
        doc.documentCatalog.cosObject.setItem(COSName.getPDFName("PieceInfo"), COSDictionary())
        return doc
    }

    private fun saved(doc: PDDocument, name: String = "in_${System.nanoTime()}.pdf"): File =
        File(folder.root, name).also { doc.save(it); doc.close() }

    private fun text(doc: PDDocument) = PDFTextStripper().getText(doc)

    @Test
    fun everyKindIsFoundAndCounted() {
        loaded().use { doc ->
            val counts = PdfSanitiseTools.scan(doc)
            assertEquals(3, counts[Category.METADATA]) // title, author, XMP
            assertEquals(2, counts[Category.ATTACHMENTS]) // the attached file and its annotation
            assertEquals(3, counts[Category.SCRIPTS]) // document script, opening script, launch action
            assertEquals(1, counts[Category.LINKS])
            assertEquals(1, counts[Category.HIDDEN_LAYERS])
            assertEquals(2, counts[Category.COMMENTS]) // the note and the highlight; its pop-up is not counted
            assertEquals(1, counts[Category.FORM_DATA])
            assertEquals(1, counts[Category.THUMBNAILS])
            assertEquals(2, counts[Category.PIECE_INFO])
        }
    }

    @Test
    fun everythingTickedIsRemovedAndTheBodyTextSurvives() {
        val removed: Map<Category, Int>
        val file: File
        loaded().use { doc ->
            assertTrue(text(doc).contains("Hidden layer words"))
            removed = PdfSanitiseTools.remove(doc, Category.values().toSet())
            file = saved(doc, "clean.pdf")
        }
        assertEquals(3, removed[Category.METADATA])
        assertEquals(3, removed[Category.SCRIPTS])
        assertEquals(1, removed[Category.HIDDEN_LAYERS])
        PDDocument.load(file).use { out ->
            assertTrue(PdfSanitiseTools.scan(out).values.all { it == 0 })
            val words = text(out)
            assertTrue(words, words.contains("Body text stays"))
            assertTrue(words, words.contains("Visible layer words"))
            assertFalse("hidden layer text should be gone", words.contains("Hidden layer words"))
            assertNull(out.documentInformation.title)
            assertNull(out.documentCatalog.metadata)
            assertNull(out.documentCatalog.cosObject.getDictionaryObject(COSName.OPEN_ACTION))
            // Only the form's widget is left on the page, its answer cleared.
            assertEquals(listOf("Widget"), out.getPage(0).annotations.map { it.subtype })
            assertEquals("", (out.documentCatalog.acroForm.fields.single() as PDTextField).value)
            // The visible layer is kept, the hidden one is gone.
            assertEquals(listOf("Visible"), out.documentCatalog.ocProperties.groupNames.toList())
        }
    }

    @Test
    fun unTickedKindsAreLeftAlone() {
        loaded().use { doc ->
            val removed = PdfSanitiseTools.remove(doc, PdfSanitiseTools.DEFAULT_ON)
            assertEquals(PdfSanitiseTools.DEFAULT_ON, removed.keys)
            val after = PdfSanitiseTools.scan(doc)
            assertEquals(1, after[Category.LINKS])
            assertEquals(2, after[Category.COMMENTS])
            assertEquals(1, after[Category.FORM_DATA])
            assertEquals(0, after[Category.SCRIPTS])
            assertEquals(0, after[Category.ATTACHMENTS])
        }
    }

    @Test
    fun earlierVersionsAreCountedAndDroppedByTheFullSave() = runBlocking {
        val first = saved(loaded(), "first.pdf")
        val updated = File(folder.root, "updated.pdf")
        PDDocument.load(first).use { doc ->
            doc.documentInformation.subject = "Changed later"
            doc.documentInformation.cosObject.isNeedToBeUpdated = true
            doc.documentCatalog.cosObject.isNeedToBeUpdated = true
            FileOutputStream(updated).use { doc.saveIncremental(it) }
        }
        assertEquals(0, PdfSanitiseTools.earlierVersions(first))
        assertEquals(1, PdfSanitiseTools.earlierVersions(updated))
        val findings = PdfSanitiseTools.inspect(context, Uri.fromFile(updated))
        assertEquals(1, findings.earlierVersions)
        assertEquals(4, findings.count(Category.METADATA))

        val out = File(folder.root, "out.pdf")
        val result = PdfSanitiseTools.sanitise(context, Uri.fromFile(updated), setOf(Category.METADATA), out)
        assertEquals(0, PdfSanitiseTools.earlierVersions(out))
        assertTrue(result.message, result.message.contains("1 earlier version was dropped"))
        PDDocument.load(out).use { assertTrue(text(it).contains("Body text stays")) }
    }

    @Test
    fun aProtectedPdfIsRefused() = runBlocking {
        fun protectedCopy(user: String): File {
            val doc = loaded()
            doc.protect(StandardProtectionPolicy("owner-secret", user, AccessPermission().apply { setCanPrint(false) }).apply { encryptionKeyLength = 128 })
            return saved(doc)
        }
        val withPassword = protectedCopy("user-secret")
        val ownerOnly = protectedCopy("")
        for (file in listOf(withPassword, ownerOnly)) {
            val scan = runCatching { PdfSanitiseTools.inspect(context, Uri.fromFile(file)) }.exceptionOrNull()
            assertTrue("$scan", scan is UserFacingException)
            val run = runCatching { PdfSanitiseTools.sanitise(context, Uri.fromFile(file), Category.values().toSet(), File(folder.root, "x.pdf")) }.exceptionOrNull()
            assertTrue("$run", run is UserFacingException)
        }
    }

    /** The page warns before a cleaned copy makes a digital signature no longer valid. */
    @Test fun signaturesAreCounted() {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4); doc.addPage(page)
            assertEquals(0, PdfSanitiseTools.signatureCount(doc))
            val form = com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            val field = com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField(form)
            field.value = com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature().apply {
                setFilter(com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
            }
            form.fields.add(field)
            assertEquals(1, PdfSanitiseTools.signatureCount(doc))
        }
    }

    // ---- R374: layers inside tiling patterns, Type 3 letters and soft masks --------------------------------------------

    private val cell = "/OC /hid BDC BT /F1 12 Tf (SECRET) Tj ET EMC\n0 0 5 5 re f\n"

    private fun stream(doc: PDDocument, content: String) = doc.document.createCOSStream().apply {
        createOutputStream().use { it.write(content.toByteArray()) }
    }

    private fun dictionary(vararg entries: Pair<String, COSBase>) =
        COSDictionary().apply { entries.forEach { (key, value) -> setItem(COSName.getPDFName(key), value) } }

    private fun box() = PDRectangle(10f, 10f).cosArray

    private fun pattern(doc: PDDocument, content: String, resources: COSDictionary?) = stream(doc, content).apply {
        setInt(COSName.PATTERN_TYPE, 1); setInt(COSName.PAINT_TYPE, 1); setInt(COSName.TILING_TYPE, 1)
        setItem(COSName.BBOX, box()); setInt(COSName.X_STEP, 10); setInt(COSName.Y_STEP, 10)
        if (resources != null) setItem(COSName.RESOURCES, resources)
    }

    /**
     * A page with the resources [build] returns (it is given the /Properties naming the hidden layer /hid and the visible
     * one /vis), cleaned of hidden layers, saved and opened again; [check] gets the page's resources.
     */
    private fun cleaned(build: (PDDocument, COSDictionary) -> COSDictionary, check: (COSDictionary) -> Unit) {
        val file = PDDocument().use { doc ->
            val hidden = PDOptionalContentGroup("Draft notes")
            val visible = PDOptionalContentGroup("Visible")
            doc.documentCatalog.ocProperties = PDOptionalContentProperties().apply {
                addGroup(hidden); addGroup(visible); setGroupEnabled(hidden, false)
            }
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            page.resources = PDResources(build(doc, dictionary("hid" to hidden.cosObject, "vis" to visible.cosObject)))
            page.setContents(PDStream(stream(doc, "/Pattern cs /P1 scn 72 72 200 200 re f\n")))
            assertEquals(1, PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))[Category.HIDDEN_LAYERS])
            saved(doc)
        }
        PDDocument.load(file).use { check(it.getPage(0).resources.cosObject) }
    }

    private fun COSDictionary.at(vararg path: String): COSDictionary =
        path.fold(this) { dict, key -> dict.getDictionaryObject(COSName.getPDFName(key)) as COSDictionary }

    private fun content(stream: COSDictionary) = (stream as COSStream).createInputStream().use { it.readBytes().decodeToString() }

    private fun assertStripped(stream: COSDictionary) {
        val left = content(stream)
        assertFalse(left, left.contains("SECRET"))
        assertTrue(left, Regex("0 0 5 5 re\\s+f").containsMatchIn(left))
    }

    @Test fun hiddenLayersInsideATilingPatternAreRemoved() = cleaned(
        { doc, layers -> dictionary("Pattern" to dictionary("P1" to pattern(doc, cell, dictionary("Properties" to layers)))) },
        { assertStripped(it.at("Pattern", "P1")) },
    )

    @Test fun aPatternWithoutResourcesUsesThePagesLayers() = cleaned(
        { doc, layers -> dictionary("Properties" to layers, "Pattern" to dictionary("P1" to pattern(doc, cell, null))) },
        { assertStripped(it.at("Pattern", "P1")) },
    )

    @Test fun hiddenLayersInsideAType3LetterAreRemoved() = cleaned(
        { doc, layers ->
            val font = dictionary(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to box(),
                "Resources" to dictionary("Properties" to layers),
                "CharProcs" to dictionary("a" to stream(doc, "10 0 d0\n$cell")),
            )
            dictionary("Font" to dictionary("T3" to font))
        },
        { assertStripped(it.at("Font", "T3", "CharProcs", "a")) },
    )

    @Test fun hiddenLayersInsideASoftMaskAreRemoved() = cleaned(
        { doc, layers ->
            val form = stream(doc, cell).apply {
                setItem(COSName.SUBTYPE, COSName.FORM); setItem(COSName.BBOX, box())
                setItem(COSName.RESOURCES, dictionary("Properties" to layers))
            }
            val mask = dictionary("S" to COSName.getPDFName("Luminosity"), "G" to form)
            dictionary("ExtGState" to dictionary("G0" to dictionary("SMask" to COSName.NONE), "G1" to dictionary("SMask" to mask)))
        },
        { assertStripped(it.at("ExtGState", "G1", "SMask", "G")) },
    )

    @Test fun aPatternThatListsItselfEnds() = cleaned(
        { doc, layers ->
            val own = dictionary("Properties" to layers)
            val patterns = dictionary("P1" to pattern(doc, cell, own))
            own.setItem(COSName.PATTERN, patterns)
            dictionary("Pattern" to patterns)
        },
        { assertStripped(it.at("Pattern", "P1")) },
    )

    @Test fun aPatternWithOnlyVisibleLayersIsLeftAsItWas() {
        val drawn = "/OC /vis BDC   0 0 5 5 re f   EMC\n"
        cleaned(
            { doc, layers -> dictionary("Pattern" to dictionary("P1" to pattern(doc, drawn, dictionary("Properties" to layers)))) },
            { assertEquals(drawn, content(it.at("Pattern", "P1"))) },
        )
    }
}
