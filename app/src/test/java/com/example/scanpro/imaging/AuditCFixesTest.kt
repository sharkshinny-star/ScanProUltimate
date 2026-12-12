package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Audit C fixes (T42): each test failed before its fix. IDs are in audit/C-findings.md. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class AuditCFixesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        dir = File(context.cacheDir, "auditc").apply { deleteRecursively(); mkdirs() }
    }

    private fun noisyJpeg(w: Int, h: Int, name: String): File {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rnd = java.util.Random(5)
        val row = IntArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) row[x] = Color.rgb(((x / 5 + y / 7) + rnd.nextInt(40)) % 256, (x * 2 + rnd.nextInt(40)) % 256, (y + rnd.nextInt(40)) % 256)
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        val file = File(dir, name)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        return file
    }

    // C-A: a tall screenshot loses horizontal resolution because the cap is on the longer side.
    @Test
    fun tallScreenshotKeepsItsWidthInImagesToPdf() {
        val bmp = Bitmap.createBitmap(1080, 8000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.BLACK; textSize = 28f }
        for (i in 0 until 200) canvas.drawText("Line $i of a long chat or web page screenshot", 20f, 40f + i * 38f, paint)
        val png = File(dir, "long.png")
        FileOutputStream(png).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        val decoded = PdfExporter.decodePicture(png.absolutePath, PdfQuality.BALANCED.maxImageDimension)!!
        println("AUDITC tall decode: ${decoded.width} x ${decoded.height} (source 1080 x 8000, Balanced cap ${PdfQuality.BALANCED.maxImageDimension})")
        val layout = PdfExporter.layoutPage(PdfPageSize.AUTO, null, decoded.width, decoded.height, false)
        println("AUDITC tall layout: page ${layout.pageWidth} x ${layout.pageHeight} pt, picture ${layout.width} x ${layout.height} pt")
        assertEquals("a 1080 px wide screenshot must keep its 1080 px width", 1080, decoded.width)
    }

    // C-B: XFA (scripts) is dropped only under Form data, not under Scripts.
    @Test
    fun xfaScriptsAreRemovedWhenScriptsIsChosen() {
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            val xfa = doc.document.createCOSStream()
            xfa.createOutputStream().use { it.write("<xdp><template><script>app.alert('hi')</script></template></xdp>".toByteArray()) }
            form.cosObject.setItem(COSName.getPDFName("XFA"), xfa)
            val before = PdfSanitiseTools.scan(doc)
            PdfSanitiseTools.remove(doc, setOf(PdfSanitiseTools.Category.SCRIPTS))
            val kept = form.cosObject.containsKey(COSName.getPDFName("XFA"))
            println("AUDITC xfa: scripts counted=${before[PdfSanitiseTools.Category.SCRIPTS]}, formData counted=${before[PdfSanitiseTools.Category.FORM_DATA]}, XFA still present after removing Scripts=$kept")
            assertFalse("the XFA script container must go when Scripts is chosen", kept)
        }
    }

    // C-C: EXIF (GPS, camera) inside an embedded JPEG survives "remove metadata".
    @Test
    fun embeddedJpegExifIsRemovedWithMetadata() {
        val jpg = noisyJpeg(400, 300, "photo.jpg")
        ExifInterface(jpg.absolutePath).apply {
            setAttribute(ExifInterface.TAG_MAKE, "TestCamMaker")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "51/1,30/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "0/1,7/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            saveAttributes()
        }
        val pdf = File(dir, "photo.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val image = jpg.inputStream().use { JPEGFactory.createFromStream(doc, it) }
            PDPageContentStream(doc, page).use { it.drawImage(image, 50f, 400f, 300f, 225f) }
            PdfSanitiseTools.remove(doc, setOf(PdfSanitiseTools.Category.METADATA))
            doc.save(pdf)
        }
        PDDocument.load(pdf).use { doc ->
            val res = doc.getPage(0).resources
            val image = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>().first()
            val raw = image.cosObject.createRawInputStream().use { it.readBytes() }
            val text = String(raw, Charsets.ISO_8859_1)
            val hasExif = text.contains("Exif")
            val hasMaker = text.contains("TestCamMaker")
            println("AUDITC exif: raw JPEG ${raw.size} bytes, 'Exif' marker=$hasExif, camera maker string=$hasMaker")
            assertFalse("EXIF (camera, GPS) must not survive remove metadata", hasMaker)
        }
    }

    // C-D: the compress estimate ignores pictures that live inside form XObjects, the real pass shrinks them.
    @Test
    fun compressEstimateCountsPicturesInsideForms() {
        val jpg = noisyJpeg(1600, 1200, "formphoto.jpg")
        val file = File(dir, "form.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also(doc::addPage)
            val image = jpg.inputStream().use { JPEGFactory.createFromStream(doc, it) }
            val form = PDFormXObject(doc)
            form.bBox = PDRectangle(0f, 0f, 468f, 351f)
            form.resources = PDResources().also { it.put(COSName.getPDFName("Im1"), image) }
            PDPageContentStream(doc, form, form.stream.createOutputStream()).use { it.drawImage(image, 0f, 0f, 468f, 351f) }
            PDPageContentStream(doc, page).use { content ->
                content.beginText(); content.setFont(PDType1Font.HELVETICA, 14f); content.newLineAtOffset(72f, 740f)
                content.showText("A report with a photo placed through a form"); content.endText()
                content.saveGraphicsState()
                content.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(72f, 200f))
                content.drawForm(form)
                content.restoreGraphicsState()
            }
            doc.save(file)
        }
        val estimate = runBlocking { CompressPdfEngine.estimate(context, Uri.fromFile(file)) }
        val out = File(dir, "form_out.pdf")
        val real = runBlocking { CompressPdfEngine.compressPdf(context, Uri.fromFile(file), CompressionPreset.MAXIMUM, out) }
        println("AUDITC compress: original=${file.length()} B, estimate imageBytes=${estimate.imageBytes}, estimate(MAXIMUM)=${estimate.bytes[CompressionPreset.MAXIMUM]}, real result=${real.compressedSizeBytes}")
        assertTrue("estimate must see the picture inside the form (imageBytes=${estimate.imageBytes})", estimate.imageBytes > 0)
    }

    // Evidence for the sound side: Protect uses AES-256 and the password is the owner password too.
    @Test
    fun protectUsesAes256() {
        val src = File(dir, "plain.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(src) }
        val out = File(dir, "locked.pdf")
        PdfSecurity.protect(src, out, "correct horse battery")
        PDDocument.load(out, "correct horse battery").use { d ->
            val enc = d.encryption
            println("AUDITC protect: V=${enc.version} R=${enc.revision} keyLength=${enc.length} filter=${enc.filter} ownerPermission=${d.currentAccessPermission.isOwnerPermission}")
            assertEquals(256, enc.length)
            assertTrue(d.currentAccessPermission.isOwnerPermission)
        }
        val wrong = runCatching { PDDocument.load(out, "wrong password").close() }
        assertTrue("a wrong password must not open it", wrong.isFailure)
    }

    // C-E: a PDF 2.0 associated file on a page (/AF) is not an attachment to the tool.
    @Test
    fun pageLevelAssociatedFilesGoWithAttachments() {
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            val data = doc.document.createCOSStream()
            data.createOutputStream().use { it.write("confidential invoice data".toByteArray()) }
            val spec = COSDictionary()
            spec.setItem(COSName.TYPE, COSName.getPDFName("Filespec"))
            spec.setString(COSName.F, "invoice.xml")
            spec.setItem(COSName.getPDFName("EF"), COSDictionary().also { it.setItem(COSName.F, data) })
            page.cosObject.setItem(COSName.getPDFName("AF"), COSArray().also { it.add(spec) })
            val before = PdfSanitiseTools.scan(doc)[PdfSanitiseTools.Category.ATTACHMENTS]
            PdfSanitiseTools.remove(doc, setOf(PdfSanitiseTools.Category.ATTACHMENTS))
            val kept = page.cosObject.containsKey(COSName.getPDFName("AF"))
            println("AUDITC af: attachments counted=$before, page /AF with an embedded file still present after removing Attachments=$kept")
            assertFalse("a page's associated file must go with Attachments", kept)
        }
    }

    // Sound side: JavaScript actions are removed from the open action, page triggers and links.
    @Test
    fun javascriptActionsAreRemoved() {
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            fun js(code: String) = COSDictionary().also { it.setItem(COSName.S, COSName.getPDFName("JavaScript")); it.setString(COSName.getPDFName("JS"), code) }
            doc.documentCatalog.cosObject.setItem(COSName.OPEN_ACTION, js("app.alert(1)"))
            page.cosObject.setItem(COSName.AA, COSDictionary().also { it.setItem(COSName.getPDFName("O"), js("app.alert(2)")) })
            val link = COSDictionary()
            link.setItem(COSName.TYPE, COSName.ANNOT); link.setItem(COSName.SUBTYPE, COSName.getPDFName("Link")); link.setItem(COSName.A, js("app.alert(3)"))
            page.cosObject.setItem(COSName.ANNOTS, COSArray().also { it.add(link) })
            val before = PdfSanitiseTools.scan(doc)[PdfSanitiseTools.Category.SCRIPTS]
            PdfSanitiseTools.remove(doc, setOf(PdfSanitiseTools.Category.SCRIPTS))
            val after = PdfSanitiseTools.scan(doc)[PdfSanitiseTools.Category.SCRIPTS]
            println("AUDITC js: scripts before=$before after=$after")
            assertEquals(3, before)
            assertEquals(0, after)
        }
    }

    // C12 (proved NOT a bug, no code change): readers normalise a typed password (SASLprep) before the AES-256 key is made.
    // Typed as "e" + combining accent here, the file opens with the single-character "é", as another reader would send it.
    @Test
    fun aPasswordTypedInDecomposedFormOpensWithTheComposedForm() {
        val src = File(dir, "plain2.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(src) }
        val decomposed = "cafe\u0301-secret"
        val composed = "caf\u00e9-secret"
        val out = File(dir, "locked2.pdf")
        PdfSecurity.protect(src, out, decomposed)
        val opened = runCatching { PDDocument.load(out, composed).close() }
        assertTrue("a reader that normalises the typed password must open the file", opened.isSuccess)
        // Typed the same way again (as this app's unlock does) it still opens.
        val unlocked = File(dir, "unlocked2.pdf")
        PdfSecurity.unlock(out, unlocked, decomposed)
        PDDocument.load(unlocked).use { assertFalse(it.isEncrypted) }
    }

    // C12: a Hindi password locks and unlocks, with the same text.
    @Test
    fun aHindiPasswordRoundTrips() {
        val src = File(dir, "plain3.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(src) }
        val out = File(dir, "locked3.pdf")
        val password = "\u092a\u093e\u0938\u0935\u0930\u094d\u0921-\u0967\u0968\u0969" // hygiene-allow: test fixture
        PdfSecurity.protect(src, out, password)
        PDDocument.load(out, password).use { assertTrue(it.currentAccessPermission.isOwnerPermission) }
    }

    // D03 / C10: a long narrow picture with page size Auto keeps its shape.
    @Test
    fun anAutoPageForANarrowReceiptKeepsItsWidth() {
        val layout = PdfExporter.layoutPage(PdfPageSize.AUTO, null, 84, 842, false)
        println("AUDITC auto: page ${layout.pageWidth} x ${layout.pageHeight}")
        assertTrue("page width ${layout.pageWidth} should follow the 84:842 shape", layout.pageWidth <= 100)
        assertEquals("the picture keeps its shape", 84f / 842f, layout.width / layout.height, 0.01f)
    }

    // C04: the JPEG segment walker keeps JFIF, ICC and Adobe markers and drops Exif, IPTC and comments.
    @Test
    fun jpegSegmentsDropsOnlyPersonalSegments() {
        fun seg(marker: Int, size: Int) = byteArrayOf(0xFF.toByte(), marker.toByte(), ((size + 2) shr 8).toByte(), ((size + 2) and 0xFF).toByte()) + ByteArray(size) { 7 }
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + seg(0xE0, 14) + seg(0xE1, 30) + seg(0xE2, 20) + seg(0xED, 10) + seg(0xFE, 5) + seg(0xEE, 12) +
            byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0, 4, 0, 0, 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        assertTrue(JpegSegments.hasPersonalData(jpeg))
        val stripped = JpegSegments.strip(jpeg)
        assertEquals(jpeg.size - (4 + 30) - (4 + 10) - (4 + 5), stripped.size)
        assertFalse(JpegSegments.hasPersonalData(stripped))
        assertTrue("an already clean file is returned as it is", JpegSegments.strip(stripped) === stripped)
    }

    // C08: "text may be lost" only where the engine really rebuilds the pages from pictures.
    @Test
    fun textWarningOnlyBelowWhatThePicturePassCanReach() {
        fun est(imageBytes: Long) = CompressPdfEngine.CompressEstimate(1_000_000L, 4, true, imageBytes, emptyMap(), 300_000L)
        val withPictures = est(800_000L)
        assertFalse("reachable by the picture pass: the text stays", com.example.scanpro.feature.tools.convert.compressTextMayGo(withPictures, 400_000L))
        assertTrue("below what pictures can give: pages are rebuilt", com.example.scanpro.feature.tools.convert.compressTextMayGo(withPictures, 200_000L))
        assertTrue("no pictures to shrink: any smaller target rebuilds the pages", com.example.scanpro.feature.tools.convert.compressTextMayGo(est(0L), 500_000L))
    }

    // C09: the size chips use the same kilobyte as the phone shows (1024 on Android 7).
    @Test
    fun sizeChipsFollowTheDisplayedKilobyte() {
        assertEquals(listOf(100_000L, 200_000L, 500_000L, 1_000_000L, 2_000_000L, 5_000_000L), com.example.scanpro.feature.tools.convert.compressSizeSuggestions(1000.0))
        assertEquals(1_048_576L, com.example.scanpro.feature.tools.convert.compressSizeSuggestions(1024.0)[3])
    }
}
