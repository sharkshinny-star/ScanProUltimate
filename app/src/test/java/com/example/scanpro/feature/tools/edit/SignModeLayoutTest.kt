package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * W2-C: Sign mode on a 360 x 740 dp phone at 100 % and 200 % text, in English and Tamil. The real page, with a stamp
 * placed and selected so every row of the bottom bar is showing: the mode bar stays its fixed 56 dp, every control is a
 * 48 dp target inside the screen's width, the tool row scrolls sideways instead of growing, and the page keeps room.
 * The page picture is a drawing (PdfRenderer does not render under Robolectric). Pictures go to the folder named by the
 * environment variable `SCANPRO_SIGN_RENDERS` when it is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SignModeLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stamps = File(context.cacheDir, "signlayout_${System.nanoTime()}")

    @After fun tearDown() { scope.cancel(); stamps.deleteRecursively() }

    private fun drawnPage(): Bitmap = Bitmap.createBitmap(1100, 1556, Bitmap.Config.ARGB_8888).also { bmp ->
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 42, 74) }
        ink.textSize = 56f; ink.isFakeBoldText = true
        c.drawText("Rental agreement", 100f, 160f, ink)
        ink.textSize = 30f; ink.isFakeBoldText = false
        repeat(14) { i -> c.drawText("The tenant agrees to pay the rent on the first day of each month.", 100f, 260f + i * 56f, ink) }
        ink.color = Color.rgb(160, 160, 170)
        c.drawLine(100f, 1250f, 600f, 1250f, ink)
    }

    /** A signature-like squiggle on transparent. */
    private fun signature(): File {
        val file = File(context.cacheDir, "signlayout_sig_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(500, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 63, 184); strokeWidth = 7f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val path = android.graphics.Path().apply {
            moveTo(20f, 110f); cubicTo(60f, 10f, 110f, 10f, 130f, 100f); cubicTo(150f, 150f, 200f, 20f, 250f, 90f)
            cubicTo(290f, 140f, 330f, 30f, 380f, 80f); lineTo(470f, 60f)
        }
        c.drawPath(path, p)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private fun dp(px: Float) = px / rule.density.density

    private fun show(fontScale: Float, name: String) {
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
        draft.addSaved(signature())
        val until = System.currentTimeMillis() + 30_000
        while (draft.state.value.armed == null) {
            check(System.currentTimeMillis() < until) { "no stamp" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
        draft.place(0, 0.62f, 0.78f, 1556f / 1100f)
        var page by mutableIntStateOf(0)
        val page0 = drawnPage()
        val source = SignPageSource(3) { _, _ -> page0 }
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme {
                    SignModePage(
                        uri = android.net.Uri.parse("file:///none.pdf"),
                        draft = draft,
                        pageIndex = page,
                        onClose = {},
                        host = EditHost(
                            bar = { undo ->
                                EditModeBar(EditMode.SIGN, onMode = {}, canUndo = undo.canUndo, canRedo = undo.canRedo, onUndo = undo.undo, onRedo = undo.redo, canSave = true, onSave = {})
                            },
                            onClose = {},
                            onPage = { page = it }
                        ),
                        pages = source
                    )
                }
            }
        }
        rule.waitUntil(30_000) { rule.onAllNodesWithTagCount(SIGN_PAGE_TAG) > 0 }
        rule.waitForIdle()
        System.getenv("SCANPRO_SIGN_RENDERS")?.let { dir ->
            File(dir).mkdirs()
            val image = rule.onNodeWithTag(SIGN_MODE_TAG).captureToImage().asAndroidBitmap()
            File(dir, "sign-mode-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    private fun check(fontScale: Float, name: String) {
        show(fontScale, name)
        val screenWidth = 360.5f
        val bar = rule.onNodeWithTag(EDIT_MODE_BAR_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("mode bar is a fixed 56 dp at $name", 56f, dp(bar.height), 0.6f)
        assertTrue("mode bar inside the screen at $name", dp(bar.left) >= -0.5f && dp(bar.right) <= screenWidth)
        rule.onNodeWithTag("edit_mode_SIGN").assertIsDisplayed()
        rule.onNodeWithTag("edit_mode_SIGN").assertIsSelected()
        val save = rule.onNodeWithTag(EDIT_SAVE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Save inside the bar at $name", save.top >= bar.top - 0.5f && save.bottom <= bar.bottom + 0.5f && save.right <= bar.right + 0.5f)

        val tools = rule.onNodeWithTag(SIGN_TOOLS_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("tool row inside the screen's width at $name: $tools", dp(tools.left) >= -0.5f && dp(tools.right) <= screenWidth)
        for (tag in listOf("edit_sign_signature", "edit_sign_type", "edit_sign_initials", "edit_sign_date", "edit_sign_picture")) {
            // Unclipped: a button scrolled out of the row's window still has its full size.
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag is at least 48 dp tall at $name (${b.bottom - b.top})", (b.bottom - b.top).value >= 47.5f)
        }
        // One row: every button starts at the same height, so the row did not wrap into a taller block.
        val tops = listOf("edit_sign_signature", "edit_sign_date", "edit_sign_picture").map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot().top.value }
        assertEquals("the tool row is one line at $name", tops.min(), tops.max(), 0.5f)

        val size = rule.onNodeWithTag(SIGN_SIZE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("size slider (Material draws it 44 dp tall, with a 48 dp touch target) is inside the width at $name: $size", dp(size.height) >= 43.5f && dp(size.left) >= -0.5f && dp(size.right) <= screenWidth)

        val bottom = rule.onNodeWithTag(SIGN_BOTTOM_TAG).fetchSemanticsNode().boundsInRoot
        val pageArea = rule.onNodeWithTag(SIGN_PAGE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("bottom bar inside the screen at $name: $bottom", dp(bottom.right) <= screenWidth && dp(bottom.bottom) <= 740.5f)
        assertTrue("the page keeps at least 160 dp of height at $name, has ${dp(pageArea.height)}", dp(pageArea.height) >= 160f)
        assertTrue("the page area ends where the bottom bar starts at $name", pageArea.bottom <= bottom.top + 0.5f)
    }

    @Test fun portraitAtNormalText() = check(1f, "en-100")

    @Test fun portraitAtTwoHundredPercentText() = check(2f, "en-200")

    @Test @Config(qualifiers = "ta-w360dp-h740dp-xxhdpi")
    fun tamilAtNormalText() = check(1f, "ta-100")

    @Test @Config(qualifiers = "ta-w360dp-h740dp-xxhdpi")
    fun tamilAtTwoHundredPercentText() = check(2f, "ta-200")
}
