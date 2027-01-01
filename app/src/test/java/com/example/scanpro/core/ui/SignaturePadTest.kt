package com.example.scanpro.core.ui

import android.app.Application
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.SignatureBackground
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class SignaturePadTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun noisyLine(): List<Offset> {
        val r = Random(7)
        return List(60) { Offset(20f + it * 10f, 200f + (r.nextFloat() - 0.5f) * 6f) }
    }

    @Test fun smoothingIsAppliedToThePadOutput() {
        val raw = listOf(noisyLine())
        val out = smoothPadStrokes(raw, IntSize(800, 400)).single()
        fun roughness(l: List<Offset>) = (2 until l.size).sumOf { abs(l[it].y - 2 * l[it - 1].y + l[it - 2].y).toDouble() } / l.size
        assertTrue("smoothing should calm the jitter (${roughness(out)} vs ${roughness(raw[0])})", roughness(out) < roughness(raw[0]))
        assertTrue("output is the smoothed curve, not the raw samples", out != raw[0])
        assertEquals(raw[0].first(), out.first())
        assertEquals(raw[0].last(), out.last())
        // The saved line stays within a pixel or two of the finger's own path.
        assertTrue(out.all { abs(it.y - 200f) < 5f })
        val bitmap = signatureBitmap(listOf(out), IntSize(800, 400), 0xFF111111.toInt(), listOf(8f))
        assertTrue(bitmap.width > 300 && bitmap.height < 100)
    }

    @Test fun aQuickStrokeIsACurveNotStraightPieces() {
        // A fast loop on an xxhdpi pad: 12 samples a good 30 dp (90 px) apart. Each gap used to be one straight line.
        val r = 180f
        val raw = List(12) { val a = it / 12.0 * 2 * Math.PI; Offset(400f + (r * Math.cos(a)).toFloat(), 300f + (r * Math.sin(a)).toFloat()) }
        val out = smoothPadStrokes(listOf(raw), IntSize(1000, 600), density = 3f).single()
        fun turn(a: Offset, b: Offset, c: Offset): Double {
            val d = Math.toDegrees(kotlin.math.atan2((c - b).y.toDouble(), (c - b).x.toDouble()) - kotlin.math.atan2((b - a).y.toDouble(), (b - a).x.toDouble()))
            return abs((d + 540) % 360 - 180)
        }
        fun sharpest(l: List<Offset>) = (2 until l.size).maxOf { turn(l[it - 2], l[it - 1], l[it]) }
        assertTrue("raw corners ${sharpest(raw)}", sharpest(raw) > 25)
        assertTrue("smoothed corners ${sharpest(out)}", sharpest(out) < 14)
        // On the circle, not off it.
        assertTrue(out.all { abs((it - Offset(400f, 300f)).getDistance() - r) < 6f })
    }

    private fun drawTwoStrokes() {
        for (y in listOf(0.3f, 0.5f)) rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).performTouchInput {
            swipe(Offset(width * 0.1f, height * y), Offset(width * 0.8f, height * y + 20f), 200)
        }
    }

    @Test fun undoStrokeRemovesOnlyTheLastStroke() {
        var done: Pair<Int, Boolean>? = null
        rule.setContent { MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { b, keep -> done = b.height to keep }) } }
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsNotEnabled()
        rule.onNodeWithText(ctx.getString(R.string.common_done)).assertIsNotEnabled()
        drawTwoStrokes()
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsEnabled().performClick()
        // One stroke is left: Done still works, and "Save for next time" is off by default.
        rule.onNodeWithText(ctx.getString(R.string.common_done)).assertIsEnabled().performClick()
        val (height, keep) = done!!
        assertTrue(height > 0)
        assertEquals(false, keep)
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsNotEnabled()
        rule.onNodeWithText(ctx.getString(R.string.common_done)).assertIsNotEnabled()
    }

    @Test fun clearRemovesEveryStroke() {
        rule.setContent { MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { _, _ -> }) } }
        drawTwoStrokes()
        rule.onNodeWithText(ctx.getString(R.string.doc_clear)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.common_done)).assertIsNotEnabled()
    }

    private fun systemBack() {
        rule.runOnUiThread { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun backAsksBeforeADrawnSignatureIsLost() {
        var dismissed = 0
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalEditedFile provides EditedFile("Report.pdf")) {
                    SignaturePadDialog(onDismiss = { dismissed++ }, onConfirm = { _, _ -> })
                }
            }
        }
        drawTwoStrokes()
        systemBack()
        assertEquals("the pad stays open", 0, dismissed)
        // The signature is at stake, not the file under the pad.
        rule.onNodeWithText(ctx.getString(R.string.unsaved_body)).assertExists()
        rule.onNodeWithTag("decision_keep").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsEnabled()
        // The arrow asks the same.
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_back)).performClick()
        rule.waitForIdle()
        assertEquals(0, dismissed)
        rule.onNodeWithTag("decision_discard").performClick()
        rule.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test fun backWithNothingDrawnReturnsToTheSavedSignatures() {
        val bmp = android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888)
        val file = SignatureLibrary(ctx).save(bmp)
        var dismissed = 0
        rule.setContent { MaterialTheme { SignaturePadDialog(saved = listOf(file), onDismiss = { dismissed++ }, onConfirm = { _, _ -> }) } }
        rule.onNodeWithText(ctx.getString(R.string.sign_lib_draw_new)).performClick()
        rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).assertExists()
        systemBack()
        assertEquals("the dialog stays open", 0, dismissed)
        rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).assertDoesNotExist()
        rule.onNodeWithText(ctx.getString(R.string.sign_lib_draw_new)).assertExists()
        file.delete()
    }

    @Test fun backWithNothingDrawnOrSavedClosesAtOnce() {
        var dismissed = 0
        rule.setContent { MaterialTheme { SignaturePadDialog(onDismiss = { dismissed++ }, onConfirm = { _, _ -> }) } }
        systemBack()
        assertEquals(1, dismissed)
    }

    @Test fun thePadIsKeptOutOfTheBackGesture() {
        lateinit var view: android.view.View
        rule.setContent { view = LocalView.current; MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { _, _ -> }) } }
        rule.waitForIdle()
        val pad = rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).fetchSemanticsNode().boundsInRoot
        val rect = view.systemGestureExclusionRects.single()
        assertEquals(pad.left, rect.left.toFloat(), 1.5f)
        assertEquals(pad.right, rect.right.toFloat(), 1.5f)
        assertEquals(pad.height, rect.height().toFloat(), 1.5f)
    }

    @Test fun libraryAddDeleteAndDefault() {
        val dir = File(ctx.filesDir, "saved_signatures").apply { deleteRecursively() }
        val lib = SignatureLibrary(ctx)
        val bmp = android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888)
        val a = lib.save(bmp)
        val b = lib.save(bmp, typed = true)
        assertEquals(2, lib.items.value.size)
        assertTrue(lib.isTyped(b) && !lib.isTyped(a))
        lib.setDefault(a)
        assertEquals(a.name, lib.items.value.first().name)
        assertEquals(a.name, SignatureLibrary(ctx).defaultFile.value?.name)
        lib.delete(a)
        assertNull(lib.defaultFile.value)
        assertEquals(listOf(b.name), lib.items.value.map { it.name })
        // A file from elsewhere is never deleted.
        val other = File(ctx.cacheDir, "x.png").apply { writeText("x") }
        lib.delete(other)
        assertTrue(other.exists())
        dir.deleteRecursively()
    }

    @Test fun backgroundRemovalKeepsInkAndDropsPaperAndShadow() {
        val w = 200; val h = 100
        // Paper with a shadow gradient (230 on the left to 150 on the right) and a dark blue stroke.
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val paper = 230 - 80 * x / w
            if (y in 48..52 && x in 40..160) 0xFF1A2A80.toInt() else (0xFF shl 24) or (paper shl 16) or (paper shl 8) or paper
        }
        val result = SignatureBackground.remove(px, w, h)!!
        assertTrue("cropped to the stroke: ${result.width}x${result.height}", result.width in 121..135 && result.height in 5..20)
        val alphas = result.pixels.map { it ushr 24 }
        assertTrue("stroke opaque", alphas.count { it > 200 } > 500)
        assertTrue("paper and shadow transparent", alphas.count { it in 1..60 } < 200)
        assertNull(SignatureBackground.remove(IntArray(w * h) { 0xFFEEEEEE.toInt() }, w, h))
    }

    @Test fun padKeepsItsSizeAtNormalFont() = padFits(1f)
    @Test fun padKeepsItsSizeAtDoubleFont() = padFits(2f)

    private fun padFits(fontScale: Float) {
        run {
            rule.setContent {
                val base = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, fontScale)) {
                    MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { _, _ -> }) }
                }
            }
            rule.waitForIdle()
            val pad = rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).fetchSemanticsNode().boundsInRoot
            assertTrue("pad at least 200 dp tall, was ${pad.height / 3f}", pad.height >= 200f * 3f - 1f)
            assertTrue(pad.left >= 0f && pad.right <= 360f * 3f + 1f)
            rule.onNodeWithText(ctx.getString(R.string.common_done)).assertIsDisplayed()
        }
    }
}
