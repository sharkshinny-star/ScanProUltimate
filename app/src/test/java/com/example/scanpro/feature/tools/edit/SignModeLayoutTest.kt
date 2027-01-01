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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
 * W2-C and R6-b (UI-3): Sign mode on a 360 x 640 dp phone at 100 % and 200 % text, in English and Tamil. The real page, with a stamp
 * date stamp placed and selected so the action row, the date formats and the colours show: the mode bar stays its fixed
 * 56 dp, every control is a 48 dp target inside the screen's width, the stamp keeps a 48 dp touch halo with its corner
 * handles and delete chip, the rows scroll sideways instead of growing, and the page keeps room. Then with nothing
 * selected (the tool row) and with a stamp waiting for its tap (the suggested places).
 * The page picture is a drawing (PdfRenderer does not render under Robolectric). Pictures go to the folder named by the
 * environment variable `SCANPRO_SIGN_RENDERS` when it is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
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

    private lateinit var draft: EditSignDraft

    private fun waitArmed() {
        val until = System.currentTimeMillis() + 30_000
        while (draft.state.value.armed == null) {
            check(System.currentTimeMillis() < until) { "no stamp" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
    }

    private fun show(fontScale: Float, name: String) {
        draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
        draft.addDate()
        waitArmed()
        draft.place(0, 0.62f, 0.5f, 1556f / 1100f)
        var page by mutableIntStateOf(0)
        val page0 = drawnPage()
        val label = com.example.scanpro.imaging.SignSpots.Word("Signature:", com.example.scanpro.imaging.BlankAreaFinder.Area(0.02f, 0.78f, 0.09f, 0.8f))
        val source = SignPageSource(3, render = { _, _ -> page0 }, words = { listOf(label) })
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
        // The page picture and its facts come from background threads; the placed stamp, its handles and its actions are
        // drawn only once they have arrived, so wait for them rather than for the empty page area alone.
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTagCount(SIGN_STAMP_TAG) > 0 && rule.onAllNodesWithTagCount(SIGN_HANDLE_TAG) == 4 &&
                rule.onAllNodesWithTagCount(SIGN_ACTIONS_TAG) > 0 && rule.onAllNodesWithTagCount(SIGN_DELETE_CHIP_TAG) > 0
        }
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

        fun inWidth(tag: String) {
            val r = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag inside the screen's width at $name: $r", dp(r.left) >= -0.5f && dp(r.right) <= screenWidth)
        }
        fun tall(tag: String, min: Float = 47.5f) {
            val b = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$tag is at least $min dp tall at $name (${b.bottom - b.top})", (b.bottom - b.top).value >= min)
        }
        fun oneLine(vararg tags: String) {
            val tops = tags.map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot().top.value }
            assertEquals("${tags.first()}'s row is one line at $name", tops.min(), tops.max(), 0.5f)
        }
        fun pageKeepsRoom() {
            val bottom = rule.onNodeWithTag(SIGN_BOTTOM_TAG).fetchSemanticsNode().boundsInRoot
            val pageArea = rule.onNodeWithTag(SIGN_PAGE_TAG).fetchSemanticsNode().boundsInRoot
            assertTrue("bottom bar inside the screen at $name: $bottom", dp(bottom.right) <= screenWidth && dp(bottom.bottom) <= 640.5f)
            assertTrue("the page keeps at least 160 dp of height at $name, has ${dp(pageArea.height)}", dp(pageArea.height) >= 160f)
            assertTrue("the page area ends where the bottom bar starts at $name", pageArea.bottom <= bottom.top + 0.5f)
        }

        // A date stamp selected: its actions, its formats and colours (E5, E6, E22).
        inWidth(SIGN_ACTIONS_TAG)
        val actions = listOf(SIGN_PUT_ON_TAG, "edit_sign_duplicate", "edit_sign_turn", "edit_sign_remove")
        actions.forEach { tall(it) }
        oneLine(*actions.toTypedArray())
        inWidth(SIGN_DATE_TAG)
        SignDateFormat.entries.forEach { tall("edit_sign_date_${it.name}") }
        oneLine(*SignDateFormat.entries.map { "edit_sign_date_${it.name}" }.toTypedArray())
        inWidth("edit_sign_date_colour")
        val stamp = rule.onNodeWithTag(SIGN_STAMP_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the stamp's touch area is at least 48 dp each way at $name: $stamp", dp(stamp.width) >= 47.5f && dp(stamp.height) >= 47.5f)
        val handles = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(SIGN_HANDLE_TAG)).fetchSemanticsNodes()
        assertEquals("four corner handles at $name", 4, handles.size)
        handles.forEach { assertTrue("a handle is a 48 dp target at $name", dp(it.boundsInRoot.width) >= 47.5f && dp(it.boundsInRoot.height) >= 47.5f) }
        // F943: between the handles the stamp's own middle stays free to drag, small as it is.
        val (l, t, r, b) = stamp
        val middle = androidx.compose.ui.geometry.Offset((l + r) / 2f, (t + b) / 2f)
        assertTrue("no handle over the stamp's middle at $name", handles.none { it.boundsInRoot.contains(middle) })
        val chip = rule.onNodeWithTag(SIGN_DELETE_CHIP_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the delete chip is a 48 dp target off the stamp at $name", dp(chip.width) >= 47.5f && dp(chip.height) >= 47.5f && (chip.bottom <= stamp.top + 0.5f || chip.top >= stamp.bottom - 0.5f))
        pageKeepsRoom()

        // Nothing selected: the tool row.
        rule.runOnIdle { draft.select(-1) }
        rule.waitUntil(30_000) { rule.onAllNodesWithTagCount(SIGN_TOOLS_TAG) > 0 }
        rule.waitForIdle()
        inWidth(SIGN_TOOLS_TAG)
        val tools = listOf("edit_sign_signature", "edit_sign_type", "edit_sign_initials", "edit_sign_date", "edit_sign_picture")
        tools.forEach { tall(it) }
        oneLine(*tools.toTypedArray())
        pageKeepsRoom()

        // A new signature is on the page at once, selected (it used to wait, unseen, for a tap), with the places the page's
        // "Signature:" label suggests (E23) and what to do with it.
        val before = draft.state.value.placements.size
        rule.runOnIdle { draft.addSaved(signature()) }
        rule.waitUntil(30_000) { ShadowLooper.idleMainLooper(); draft.state.value.placements.size == before + 1 }
        rule.runOnIdle {
            val s = draft.state.value
            assertTrue("it is selected", s.selected == s.placements.lastIndex && s.armed == null)
            assertTrue("it is on the page's signature place: ${s.placements.last()}", s.placements.last().centerY in 0.6f..0.8f && s.placements.last().centerX < 0.5f)
        }
        rule.waitUntil(30_000) { rule.onAllNodesWithTagCount(SIGN_SUGGEST_TAG) > 0 }
        rule.waitForIdle()
        inWidth(SIGN_SUGGEST_TAG)
        tall(SIGN_SUGGEST_TAG, 55.5f)
        pageKeepsRoom()
    }

    /** speed-1: the words were read once before the page's picture was there and again after it. */
    @Test fun aPagesWordsAreReadOnceAndAWaitingSignatureIsStillPlaced() {
        draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
        draft.addSaved(signature())
        waitArmed()
        val picture = drawnPage()
        val label = com.example.scanpro.imaging.SignSpots.Word("Signature:", com.example.scanpro.imaging.BlankAreaFinder.Area(0.02f, 0.78f, 0.09f, 0.8f))
        val read = ConcurrentLinkedQueue<Int>()
        var page by mutableIntStateOf(0)
        val source = SignPageSource(2, render = { _, _ -> delay(300); picture }, words = { read += it; listOf(label) })
        rule.setContent {
            ScanProTheme {
                SignModePage(
                    uri = android.net.Uri.parse("file:///none.pdf"), draft = draft, pageIndex = page, onClose = {},
                    host = EditHost(bar = {}, onClose = {}, onPage = { page = it }), pages = source
                )
            }
        }
        rule.waitUntil(30_000) { ShadowLooper.idleMainLooper(); draft.state.value.placements.size == 1 }
        rule.waitForIdle()
        assertEquals("the first page's words", listOf(0), read.toList())
        val at = draft.state.value.placements.single()
        assertTrue("on the page's signature place: $at", at.centerY in 0.6f..0.8f && at.centerX < 0.5f)
        // The same picture for the next page: its facts are still its own.
        rule.runOnIdle { page = 1; draft.addSaved(signature()) }
        rule.waitUntil(30_000) { ShadowLooper.idleMainLooper(); draft.state.value.placements.size == 2 }
        rule.waitForIdle()
        assertEquals("each page's words once", listOf(0, 1), read.toList())
        assertEquals(1, draft.state.value.placements.last().pageIndex)
    }

    @Test fun portraitAtNormalText() = check(1f, "en-100")

    @Test fun portraitAtTwoHundredPercentText() = check(2f, "en-200")

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun tamilAtNormalText() = check(1f, "ta-100")

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun tamilAtTwoHundredPercentText() = check(2f, "ta-200")
}
