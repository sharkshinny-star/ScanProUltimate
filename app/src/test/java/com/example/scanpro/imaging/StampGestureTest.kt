package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The gesture-to-transform arithmetic, and a stamp turned 30 degrees and scaled 1.5 saved with the matrix shown. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class StampGestureTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test fun aTurnClingsToStraightAndQuarterTurnsWithinFourDegrees() {
        assertEquals(0f, StampGesture.snap(3.9f), 0f)
        assertEquals(4.1f, StampGesture.snap(4.1f), 0.001f)
        assertEquals(90f, StampGesture.snap(86.2f), 0f)
        assertEquals(-90f, StampGesture.snap(272f), 0f)
        assertEquals(180f, StampGesture.snap(178f), 0f)
        assertEquals(-180f, StampGesture.snap(-177f), 0f)
        assertNull(StampGesture.snapTarget(45f))
        assertEquals(-170f, StampGesture.normalise(190f), 0.001f)
    }

    @Test fun oneStepPansZoomsAndTwistsAtOnce() {
        val start = StampGesture.Pose(0.5f, 0.5f, 0.2f, 0f)
        val s = StampGesture.step(start, 0f, 0.1f, -0.2f, 1.5f, 30f, 0.05f, 0.9f)
        assertEquals(0.6f, s.pose.centreX, 1e-5f)
        assertEquals(0.3f, s.pose.centreY, 1e-5f)
        assertEquals(0.3f, s.pose.width, 1e-5f)
        assertEquals(30f, s.pose.rotation, 1e-5f)
        // Width and centre stay within bounds.
        val big = StampGesture.step(start, 0f, 2f, 2f, 100f, 0f, 0.05f, 0.9f)
        assertEquals(0.9f, big.pose.width, 0f)
        assertEquals(1f, big.pose.centreX, 0f)
    }

    @Test fun theTwistCanLeaveASnapAndTicksOnlyWhenEnteringOne() {
        var pose = StampGesture.Pose(0.5f, 0.5f, 0.2f, 0f)
        var raw = 0f
        var ticks = 0
        // Twisting 1 degree at a time out of the 0 degree snap: held at 0 for 4 steps, then free.
        val shown = mutableListOf<Float>()
        repeat(8) {
            val s = StampGesture.step(pose, raw, 0f, 0f, 1f, 1f, 0.05f, 0.9f)
            pose = s.pose; raw = s.raw; if (s.ticked) ticks++; shown += pose.rotation
        }
        assertEquals(listOf(0f, 0f, 0f, 0f, 5f, 6f, 7f, 8f), shown)
        assertEquals(0, ticks)
        // Twisting on to 90: one tick on entering.
        repeat(80) { val s = StampGesture.step(pose, raw, 0f, 0f, 1f, 1f, 0.05f, 0.9f); pose = s.pose; raw = s.raw; if (s.ticked) ticks++ }
        assertEquals(88f, raw, 1e-3f)
        assertEquals(90f, pose.rotation, 0f)
        assertEquals(1, ticks)
        assertFalse(abs(pose.rotation - raw) > StampGesture.SNAP_DEGREES)
    }

    /** The product of the page's `cm` matrices before its first Do, in the order PDF concatenates them. */
    private fun transformBeforeDo(page: PDPage): Matrix {
        var total = Matrix()
        val operands = ArrayList<Any>()
        for (token in PDFStreamParser(page).also { it.parse() }.tokens) {
            if (token is Operator) {
                if (token.name == "cm") {
                    val n = operands.map { (it as COSNumber).floatValue() }
                    total = Matrix(n[0], n[1], n[2], n[3], n[4], n[5]).multiply(total)
                }
                if (token.name == "Do") return total
                operands.clear()
            } else operands += token
        }
        error("no image drawn")
    }

    private fun picture() = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }

    private fun assertTurned30Scaled(total: Matrix, widthPt: Float, heightPt: Float, centreX: Float, centreY: Float) {
        // The unit image's bottom edge and left edge, and its middle, in page points (y up).
        val o = total.transformPoint(0f, 0f)
        val right = total.transformPoint(1f, 0f)
        val up = total.transformPoint(0f, 1f)
        val mid = total.transformPoint(0.5f, 0.5f)
        val c = cos(Math.toRadians(30.0)).toFloat()
        val s = sin(Math.toRadians(30.0)).toFloat()
        // Clockwise as seen is anticlockwise reversed: the picture's x axis points down to the right.
        assertEquals(widthPt * c, right.x - o.x, 0.05f)
        assertEquals(-widthPt * s, right.y - o.y, 0.05f)
        assertEquals(heightPt * s, up.x - o.x, 0.05f)
        assertEquals(heightPt * c, up.y - o.y, 0.05f)
        assertEquals(centreX, mid.x, 0.05f)
        assertEquals(centreY, mid.y, 0.05f)
        assertEquals(widthPt, hypot(right.x - o.x, right.y - o.y), 0.05f)
    }

    @Test fun aSignStampTurned30AndScaledBy1point5IsSavedWithThatMatrix() = runBlocking {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "stamp-gesture").apply { deleteRecursively(); mkdirs() }
        val source = File(dir, "a4.pdf").also { f -> PDDocument().use { d -> d.addPage(PDPage(PDRectangle.A4)); d.save(f) } }
        val png = File(dir, "stamp.png").also { ImageProcessor.saveSignature(picture(), it) }
        val output = File(dir, "out.pdf")
        // 0.2 of the page width, made 1.5 times bigger by a pinch: 0.3.
        SignPdfEngine.stamp(source, listOf(SignPlacement(0, png, 0.4f, 0.6f, 0.2f * 1.5f, 30f)), output)
        PDDocument.load(output).use { doc ->
            val w = 0.3f * 595.276f
            assertTurned30Scaled(transformBeforeDo(doc.getPage(0)), w, w * 0.5f, 0.4f * 595.276f, (1f - 0.6f) * 841.89f)
        }
    }

    @Test fun anAddImagePictureTurned30AndScaledBy1point5IsSavedWithThatMatrix() {
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val options = PdfAddImageTools.Options(
                PdfAddImageTools.Mark.Picture(Uri.EMPTY), PdfAddImageTools.Placement(0.4f, 0.4f, 0.2f * 1.5f, 30f)
            )
            PdfAddImageTools.addToDocument(doc, options, picture())
            val w = 0.3f * 595.276f
            // Drawn through the unit image box: scale by the picture's size is part of the matrix chain; check its shape.
            val total = transformBeforeDo(doc.getPage(0))
            assertTurned30Scaled(total, w, w * 0.5f, 0.4f * 595.276f, (1f - 0.4f) * 841.89f)
        }
    }
}
