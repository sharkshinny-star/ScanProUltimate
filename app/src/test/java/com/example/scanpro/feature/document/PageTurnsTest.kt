package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1016: a page is seen turned at once, and nothing jumps when its saved picture arrives. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class PageTurnsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    /** White paper with a red top quarter. */
    private fun picture(): File = folder.newFile("page.jpg").also { file ->
        val page = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        Canvas(page).apply { drawColor(Color.WHITE); drawRect(0f, 0f, 300f, 100f, Paint().apply { color = Color.RED }) }
        file.outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }

    /** The side of the card the red part is on, looking from its middle. */
    private fun redSide(): String {
        rule.waitForIdle()
        val shot = rule.onRoot().captureToImage().asAndroidBitmap()
        val dp = rule.density.density
        fun red(x: Float, y: Float) = shot.getPixel((x * dp).toInt(), (y * dp).toInt()).let { Color.red(it) > 180 && Color.green(it) < 90 }
        // The card is 200 x 200 dp; upright the page is 150 x 200 in it, on its side 200 x 150.
        return listOfNotNull("top".takeIf { red(100f, 20f) }, "right".takeIf { red(180f, 100f) }, "bottom".takeIf { red(100f, 180f) }, "left".takeIf { red(20f, 100f) }).joinToString()
    }

    private val turns = PageTurns()
    private lateinit var image: File
    private var page by mutableStateOf<ScanPage?>(null)

    private fun show() {
        image = picture()
        page = ScanPage("p", "d", 0, image.path, image.path)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.size(200.dp)) {
                    LargePageCard(page!!, 0, 1, enabled = true, height = 200.dp, onOpen = {}, onOptions = {}, modifier = Modifier.size(200.dp), turns = turns)
                }
            }
        }
        rule.waitUntil(10_000) { redSide() == "top" }
    }

    /** The saved picture of one more turn comes in. */
    private fun saved() {
        assertTrue(ImageProcessor.turnPage(image))
        rule.runOnIdle { page = page!!.let { it.copy(imageRevision = it.imageRevision + 1, rotationDegrees = (it.rotationDegrees + 90) % 360) } }
        rule.waitForIdle()
        Thread.sleep(300)
    }

    @Test fun aTapTurnsThePageBeforeItsPictureIsSavedAndItStaysThatWay() {
        show()
        rule.runOnIdle { turns.tapped(page!!) }
        assertEquals("right", redSide())
        saved()
        assertEquals("right", redSide())
        rule.runOnIdle { turns.tapped(page!!) }
        assertEquals("bottom", redSide())
        saved()
        assertEquals("bottom", redSide())
    }

    @Test fun quickTapsAddUp() {
        show()
        rule.runOnIdle { repeat(3) { turns.tapped(page!!) } }
        assertEquals("left", redSide())
        repeat(3) { saved(); assertEquals("left", redSide()) }
    }

    @Test fun aTurnThatCouldNotBeSavedTurnsBack() {
        show()
        rule.runOnIdle { turns.tapped(page!!) }
        assertEquals("right", redSide())
        rule.runOnIdle { turns.failed("p") }
        assertEquals("top", redSide())
    }

    @Test fun aLaterEditIsNotTakenForATurn() {
        show()
        rule.runOnIdle { turns.tapped(page!!) }
        saved()
        rule.runOnIdle { page = page!!.let { it.copy(imageRevision = it.imageRevision + 1) } }
        assertEquals("right", redSide())
    }
}
