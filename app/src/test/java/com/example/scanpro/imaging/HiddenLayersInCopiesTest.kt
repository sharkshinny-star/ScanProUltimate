package com.example.scanpro.imaging

import android.content.Context
import android.graphics.RectF
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.DrawObject
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.OperatorProcessor
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * pdfout-12: a layer that is switched off stays off in the copies made by several pages on one sheet, Redact, Crop
 * and the Edit PDF preview. Each part drawn is a rectangle with its own width, which says which layer it is in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HiddenLayersInCopiesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule val folder = TemporaryFolder()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val hiddenPart = 11
    private val shownPart = 12
    private val plainPart = 13
    private val stampPart = 14
    private val fieldPart = 15
    private val shownFieldPart = 16

    /**
     * Two pages, each with a part in a layer of its own that is off, one in a layer that is on and one in no layer.
     * With [startsOff] the file says "all layers off" and names the one that is on; [stamped] puts a stamp in the
     * hidden layer of the first page.
     */
    private fun layered(name: String, startsOff: Boolean = false, stamped: Boolean = false): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            fun group(title: String) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.OCG)
                setString(COSName.NAME, title)
            }
            fun list(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }
            val shown = group("Shown")
            val hidden = listOf(group("Draft 1"), group("Draft 2"))
            for (layer in hidden) {
                val page = PDPage(PDRectangle(200f, 200f)).also(doc::addPage)
                page.resources = PDResources().apply {
                    cosObject.setItem(COSName.PROPERTIES, COSDictionary().apply {
                        setItem(COSName.getPDFName("MC0"), layer)
                        setItem(COSName.getPDFName("MC1"), shown)
                    })
                }
                val drawing = "/OC /MC0 BDC 0 0 $hiddenPart 9 re f EMC /OC /MC1 BDC 0 0 $shownPart 9 re f EMC 0 0 $plainPart 9 re f"
                page.setContents(PDStream(doc, drawing.byteInputStream()))
            }
            if (stamped) {
                val look = PDAppearanceStream(doc).apply {
                    bBox = PDRectangle(50f, 50f)
                    resources = PDResources()
                    cosObject.createOutputStream().use { it.write("0 0 $stampPart 9 re f".toByteArray()) }
                }
                doc.getPage(0).annotations = listOf(PDAnnotationRubberStamp().apply {
                    rectangle = PDRectangle(20f, 20f, 50f, 50f)
                    appearance = PDAppearanceDictionary().apply { setNormalAppearance(look) }
                    cosObject.setItem(COSName.OC, hidden[0])
                })
            }
            doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, COSDictionary().apply {
                setItem(COSName.OCGS, list(shown, *hidden.toTypedArray()))
                setItem(COSName.D, COSDictionary().apply {
                    setItem(COSName.ORDER, list(shown, *hidden.toTypedArray()))
                    if (startsOff) {
                        setItem(COSName.BASE_STATE, COSName.OFF)
                        setItem(COSName.ON, list(shown))
                    } else {
                        setItem(COSName.OFF, list(*hidden.toTypedArray()))
                    }
                    setItem(COSName.AS, list(COSDictionary().apply {
                        setName("Event", "View")
                        setItem("Category", list(COSName.getPDFName("View")))
                        setItem(COSName.OCGS, list(*hidden.toTypedArray()))
                    }))
                })
            })
            doc.save(file)
        }
        return file
    }

    private fun items(list: COSArray?): List<COSBase> = (0 until (list?.size() ?: 0)).map { list!!.getObject(it) }

    private fun config(doc: PDDocument): COSDictionary? =
        doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)?.getCOSDictionary(COSName.D)

    /** The widths of the parts of [page] a reader draws, going by the file's layer list, in the order they are drawn. */
    private fun drawn(doc: PDDocument, page: PDPage): List<Int> {
        val settings = config(doc)
        val startsOff = settings?.getCOSName(COSName.BASE_STATE) == COSName.OFF
        fun isOff(group: COSBase?): Boolean =
            if (startsOff) items(settings?.getCOSArray(COSName.ON)).none { it === group }
            else items(settings?.getCOSArray(COSName.OFF)).any { it === group }
        val widths = ArrayList<Int>()
        val open = ArrayList<Boolean>()
        object : PDFStreamEngine() {
            init {
                addOperator(object : OperatorProcessor() {
                    private val draw = DrawObject()
                    override fun getName() = "Do"
                    override fun process(operator: Operator, operands: List<COSBase>) {
                        // A form drawn into the page can name its layer itself.
                        val form = resources.getXObject(operands[0] as COSName) as? PDFormXObject
                        val layer = form?.cosObject?.getDictionaryObject(COSName.OC)
                        if (layer != null && isOff(layer)) return
                        draw.setContext(context)
                        draw.process(operator, operands)
                    }
                })
                addOperator(Save()); addOperator(Restore()); addOperator(Concatenate())
                addOperator(object : OperatorProcessor() {
                    override fun getName() = "BDC"
                    override fun process(operator: Operator, operands: List<COSBase>) {
                        val group = resources.cosObject.getCOSDictionary(COSName.PROPERTIES)?.getDictionaryObject(operands[1] as COSName)
                        open += operands[0] == COSName.OC && isOff(group)
                    }
                })
                addOperator(object : OperatorProcessor() {
                    override fun getName() = "BMC"
                    override fun process(operator: Operator, operands: List<COSBase>) { open += false }
                })
                addOperator(object : OperatorProcessor() {
                    override fun getName() = "EMC"
                    override fun process(operator: Operator, operands: List<COSBase>) { open.removeAt(open.lastIndex) }
                })
                addOperator(object : OperatorProcessor() {
                    override fun getName() = "re"
                    override fun process(operator: Operator, operands: List<COSBase>) {
                        if (open.none { it }) widths += (operands[2] as COSNumber).intValue()
                    }
                })
            }
        }.processPage(page)
        return widths
    }

    private fun layerNames(doc: PDDocument): List<String> =
        items(doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)?.getCOSArray(COSName.OCGS))
            .map { (it as COSDictionary).getString(COSName.NAME) }

    @Test fun severalPagesOnOneSheetKeepAHiddenLayerHidden() = runBlocking {
        for (startsOff in listOf(false, true)) {
            val out = File(folder.root, "sheet-$startsOff.pdf")
            PdfNupTools.nup(context, Uri.fromFile(layered("nup-$startsOff.pdf", startsOff)), 2, out)
            PDDocument.load(out).use {
                assertEquals(listOf(shownPart, plainPart, shownPart, plainPart), drawn(it, it.getPage(0)))
            }
        }
    }

    @Test fun aStampInAHiddenLayerStaysHiddenOnTheSheet() = runBlocking {
        val out = File(folder.root, "stamped-sheet.pdf")
        PdfNupTools.nup(context, Uri.fromFile(layered("stamped.pdf", stamped = true)), 2, out)
        PDDocument.load(out).use {
            assertEquals(listOf(shownPart, plainPart, shownPart, plainPart), drawn(it, it.getPage(0)))
        }
    }

    /** Two answers on the first page share one look: one shows only in the hidden layer, the other in the one that is on. */
    @Test fun aFieldInAHiddenLayerStaysHiddenAfterFlatten() {
        for (chosen in listOf(null, setOf(0))) PDDocument.load(layered("fields-${chosen != null}.pdf")).use { doc ->
            val groups = items(doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)?.getCOSArray(COSName.OCGS))
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            fun look(width: Int) = PDAppearanceStream(doc).apply {
                bBox = PDRectangle(50f, 50f)
                resources = PDResources()
                cosObject.createOutputStream().use { it.write("0 0 $width 9 re f".toByteArray()) }
            }
            val fields = listOf(fieldPart to groups[1], shownFieldPart to groups[0]).map { (width, layer) ->
                PDTextField(form).apply {
                    partialName = "f$width"
                    widgets.single().run {
                        rectangle = PDRectangle(20f, 20f, 50f, 50f)
                        page = doc.getPage(0)
                        appearance = PDAppearanceDictionary().apply { setNormalAppearance(look(width)) }
                        cosObject.setItem(COSName.OC, layer)
                    }
                }
            }
            form.fields = fields
            doc.getPage(0).annotations = fields.map { it.widgets.single() }

            assertEquals(2, PdfCleanupTools.flattenDocument(doc, chosen).fields)

            // PDFBox's own box for the answer's text (48 wide) is a clip, not a part.
            assertEquals(listOf(shownPart, plainPart, shownFieldPart), drawn(doc, doc.getPage(0)).filter { it != 48 })
        }
    }

    @Test fun redactKeepsAHiddenLayerHiddenOnThePagesItCopies() = runBlocking {
        for (startsOff in listOf(false, true)) {
            val out = File(folder.root, "redacted-$startsOff.pdf")
            PDDocument.load(layered("redact-$startsOff.pdf", startsOff)).use { source ->
                PdfRedactTools.writeRedacted(
                    source = source,
                    matches = listOf(PdfRedactTools.Match(0, RectF(10f, 10f, 40f, 40f))),
                    pageSize = { 200f to 200f },
                    draw = { _, _ -> },
                    outputFile = out
                )
            }
            PDDocument.load(out).use { doc ->
                assertEquals(listOf(shownPart, plainPart), drawn(doc, doc.getPage(1)))
                // The layer of the page that is a picture now is not named anywhere in the copy.
                assertEquals(listOf("Shown", "Draft 2"), layerNames(doc))
                val rule = items(config(doc)!!.getCOSArray(COSName.AS)).single() as COSDictionary
                assertEquals(listOf("Draft 2"), items(rule.getCOSArray(COSName.OCGS)).map { (it as COSDictionary).getString(COSName.NAME) })
            }
        }
    }

    @Test fun aRedactedCopyWithoutLayersGetsNoLayerList() = runBlocking {
        val out = File(folder.root, "all-pictures.pdf")
        PDDocument.load(layered("all.pdf")).use { source ->
            PdfRedactTools.writeRedacted(
                source = source,
                matches = List(2) { PdfRedactTools.Match(it, RectF(10f, 10f, 40f, 40f)) },
                pageSize = { 200f to 200f },
                draw = { _, _ -> },
                outputFile = out
            )
        }
        PDDocument.load(out).use { assertNull(it.documentCatalog.cosObject.getDictionaryObject(COSName.OCPROPERTIES)) }
    }

    @Test fun cropKeepsAHiddenLayerHidden() = runBlocking {
        val out = File(folder.root, "cropped.pdf")
        PdfCropTools.cropPdfPlan(context, Uri.fromFile(layered("crop.pdf")), CropPlan(CropFraction(0.1f, 0.1f, 0.9f, 0.9f)), out)
        PDDocument.load(out).use { assertEquals(listOf(shownPart, plainPart), drawn(it, it.getPage(0))) }
    }

    @Test fun theEditPdfPreviewKeepsAHiddenLayerHidden() = runBlocking {
        PdfTextEditSession.open(context, Uri.fromFile(layered("edit.pdf"))).use { session ->
            PDDocument.load(session.pageCopy(1)).use { assertEquals(listOf(shownPart, plainPart), drawn(it, it.getPage(0))) }
        }
    }
}
