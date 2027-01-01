package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W1-D: the Edit PDF page for TalkBack (one node per line with Edit, Move and Delete), tap targets round small lines,
 * and the editor's top area and tabs on a 360 dp phone at 100 % and 200 % text and in Tamil.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfEditorAccessibilityTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)
    private fun dp(px: Float) = px / compose.density.density

    private val first = EditTarget(0, 0, 0)
    private val second = EditTarget(0, 1, 0)
    private val third = EditTarget(0, 2, 0)
    private val added = EditTarget(0, PdfTextEditor.NEW, 7)

    private val boxes = listOf(
        PageBox(first, 48f, 100f, 300f, 111f, changed = false, text = "Invoice 4521"),
        PageBox(second, 48f, 114f, 300f, 125f, changed = true, text = "Total ₹4,500"),
        PageBox(third, 48f, 128f, 300f, 139f, changed = false, text = ""),
        PageBox(added, 48f, 300f, 200f, 320f, changed = true, text = "Paid")
    )

    private fun pageBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.DKGRAY }
        for (box in boxes) canvas.drawRect(box.left, box.top + 2f, box.right - 40f, box.bottom - 2f, paint)
        return bitmap
    }

    private class Log {
        val selected = mutableListOf<EditTarget?>()
        val sheets = mutableListOf<EditorSheet?>()
        var deleted = 0
    }

    private fun show(
        log: Log, fontScale: Float = 1f, selected: EditTarget? = null, hosted: Boolean = false,
        lines: List<PageBox> = boxes
    ) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme {
                    val edit = PdfTextEditor.Edit(0, 1, "Total ₹4,500", bold = false, italic = false, size = 11f, wrap = false)
                    val host = if (hosted) EditHost(
                        bar = { undo -> EditModeBar(EditMode.EDIT_TEXT, {}, canUndo = false, canRedo = false, onUndo = {}, onRedo = {}, canSave = true, onSave = {}, lead = undo.lead) },
                        onClose = {}
                    ) else null
                    EditPdfWorkspace(
                        EditorState(
                            fileName = "Quarterly Report.pdf", edits = listOf(edit), pageIndex = 0, pageCount = 1,
                            page = pageBitmap(), pageSize = 595f to 842f, boxes = lines,
                            selected = selected, current = if (selected != null) edit else null, originalColour = 0x1E2A4A
                        ),
                        EditorCalls(
                            onSelect = { log.selected += it }, onPick = { log.selected += it }, onSheet = { log.sheets += it }, onDelete = { log.deleted++ }
                        ),
                        host = host
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private val lineNodes get() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))

    // ---- TalkBack

    @Test fun everyLineIsOneNodeWithEditDeleteAndMoveActions() {
        show(Log())
        val nodes = lineNodes.fetchSemanticsNodes()
        assertEquals("one node per line on the page", boxes.size, nodes.size)
        for (node in nodes) {
            val labels = node.config[SemanticsActions.CustomActions].map { it.label }
            assertEquals(listOf(text(R.string.tools_edit_edit), text(R.string.common_delete), text(R.string.tools_edit_move)), labels)
            assertTrue("default action is Edit", node.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.tools_edit_edit))
        }
    }

    @Test fun eachNodeReadsItsNumberAndWords() {
        show(Log(), selected = second)
        val descriptions = lineNodes.fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
        assertEquals("Line 1 of 4: Invoice 4521", descriptions[0])
        assertEquals("Line 2 of 4: Total ₹4,500", descriptions[1])
        assertEquals("a deleted line says so", "Line 3 of 4, deleted", descriptions[2])
        assertEquals("Line 4 of 4: Paid", descriptions[3])
        val nodes = lineNodes.fetchSemanticsNodes()
        assertEquals(true, nodes[1].config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, nodes[0].config.getOrNull(SemanticsProperties.Selected))
        assertEquals(text(R.string.ep1_a11y_changed), nodes[1].config.getOrNull(SemanticsProperties.StateDescription))
        assertNull(nodes[0].config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test fun theActionsReachTheEditor() {
        val log = Log()
        show(log)
        val actions = lineNodes.fetchSemanticsNodes()[1].config[SemanticsActions.CustomActions]
        compose.runOnUiThread { actions[0].action() }
        compose.runOnUiThread { actions[2].action() }
        compose.runOnUiThread { actions[1].action() }
        compose.waitForIdle()
        assertEquals(listOf<EditTarget?>(second, second, second), log.selected)
        assertEquals(listOf<EditorSheet?>(EditorSheet.TEXT, EditorSheet.POSITION), log.sheets)
        assertEquals(1, log.deleted)
        // The default action (a double tap in TalkBack) opens the words.
        compose.runOnUiThread { lineNodes.fetchSemanticsNodes()[0].config[SemanticsActions.OnClick].action?.invoke() }
        compose.waitForIdle()
        assertEquals(EditorSheet.TEXT, log.sheets.last())
        assertEquals(first, log.selected.last())
    }

    // ---- tap targets

    @Test fun aTapJustOutsideASmallLineStillSelectsIt() {
        val log = Log()
        show(log, lines = listOf(PageBox(first, 48f, 100f, 300f, 109f, changed = false, text = "Invoice 4521")))
        val line = lineNodes.fetchSemanticsNodes()[0].boundsInRoot
        val height = dp(line.height)
        assertTrue("the first line is only $height dp tall at fit zoom", height < 20f)
        // 12 dp under the line: outside the box, inside the 48 dp it counts as.
        compose.onRoot().performTouchInput { click(Offset(line.center.x, line.bottom + 12f * compose.density.density)) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertEquals(first, log.selected.single())
    }

    @Test fun aTapFarFromEveryLineLetsGo() {
        val log = Log()
        show(log)
        val line = lineNodes.fetchSemanticsNodes()[3].boundsInRoot
        compose.onRoot().performTouchInput { click(Offset(line.center.x, line.bottom + 60f * compose.density.density)) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertNull(log.selected.single())
    }

    @Test fun pickBoxGrowsEveryLineByTheSlackAndToTheMinimumSize() {
        val lines = listOf(
            PageBox(first, 100f, 100f, 300f, 109f, changed = false),
            PageBox(second, 100f, 112f, 300f, 121f, changed = false)
        )
        // Inside a line: that line. In the gap, nearer the second line: the second.
        assertEquals(first, pickBox(lines, 150f, 104f, 8f, 48f))
        assertEquals(second, pickBox(lines, 150f, 111.5f, 8f, 48f))
        // Above the first by more than its slack but within the 48-point minimum: still the first.
        assertEquals(first, pickBox(lines, 150f, 85f, 8f, 48f))
        // Further than that, or beside the line by more than the slack: nothing.
        assertNull(pickBox(lines, 150f, 60f, 8f, 48f))
        assertNull(pickBox(lines, 50f, 104f, 8f, 48f))
        // Slack alone (the minimum is smaller than the box): 8 points.
        assertEquals(first, pickBox(listOf(PageBox(first, 100f, 100f, 300f, 200f, changed = false)), 150f, 207f, 8f, 48f))
        assertNull(pickBox(listOf(PageBox(first, 100f, 100f, 300f, 200f, changed = false)), 150f, 209f, 8f, 48f))
    }

    @Test fun inTheOverlapOfTwoBoxesTheSmallerOneWins() {
        val lines = listOf(
            PageBox(first, 100f, 100f, 400f, 200f, changed = false),
            PageBox(second, 150f, 140f, 250f, 150f, changed = false)
        )
        assertEquals(second, pickBox(lines, 200f, 145f, 8f, 48f))
        assertEquals(first, pickBox(lines, 120f, 120f, 8f, 48f))
    }

    // ---- layout: the top area and the tabs

    private fun checkTopAreaAndTabs(fontScale: Float, tamil: Boolean) {
        show(Log(), fontScale = fontScale, selected = second, hosted = true)
        val label = "at x$fontScale" + if (tamil) " in Tamil" else ""
        val tabs = compose.onNodeWithTag("edit_panel_tabs").fetchSemanticsNode().boundsInRoot
        assertTrue("tabs leave the width $label: $tabs", tabs.left >= 0f && dp(tabs.right) <= 360.5f)
        val tabIds = listOf(R.string.r5_edit_tab_text, R.string.tools_edit_tab_insert, R.string.r5_edit_tab_page, R.string.r5_edit_tab_changes)
        for (id in tabIds) {
            val words = compose.onAllNodesWithText(text(id), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals("tab ${text(id)} $label", 1, words.size)
        }
        // Each tab is a target of at least 48 dp, and the row does not grow past it with large text.
        val tabNodes = compose.onAllNodes(SemanticsMatcher("is a tab") { it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Tab })
            // The five modes in the bar above are tabs too.
            .fetchSemanticsNodes().filterNot { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().startsWith("edit_mode_") }
        assertEquals(4, tabNodes.size)
        // No tab name is cut short: each name sits inside its own tab (a name too long for its share widens the tab and
        // the row scrolls sideways).
        for (id in tabIds) {
            val word = compose.onAllNodesWithText(text(id), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
            val tab = tabNodes.single { it.boundsInRoot.left <= word.left + 0.5f && it.boundsInRoot.right >= word.right - 0.5f }.boundsInRoot
            assertTrue("${text(id)} at $word is wider than its tab $tab $label", word.width <= tab.width + 0.5f)
        }
        for (node in tabNodes) assertTrue("tab is ${dp(node.boundsInRoot.height)} dp tall $label", dp(node.boundsInRoot.height) in 47.5f..64f)
        // The top area (header, mode bar, mode row) leaves the page most of the screen.
        val pageArea = compose.onNodeWithTag("edit_page_area").fetchSemanticsNode().boundsInRoot
        val top = dp(pageArea.top)
        assertTrue("top area is $top dp tall $label", top <= if (fontScale > 1f) 230f else 190f)
        val pageHeight = dp(pageArea.height)
        assertTrue("the page area is only $pageHeight dp tall $label", pageHeight >= 300f)
        // The mode bar (Edit text, Add text, Mark up, Image, Undo, Redo, Save) is one bounded row inside the width.
        val bar = compose.onNodeWithTag(EDIT_MODE_BAR_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("mode bar height $label", 56f, dp(bar.height), 0.6f)
        assertTrue("mode bar inside the width $label", bar.left >= 0f && dp(bar.right) <= 360.5f)
        val save = compose.onNodeWithTag(EDIT_SAVE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Save inside the bar $label", save.right <= bar.right + 0.5f && save.left >= bar.left)
        // The floating bar by the selection stays inside the screen, with its labels giving way.
        val floating = compose.onNodeWithTag("edit_floating_actions").fetchSemanticsNode().boundsInRoot
        assertTrue("floating bar $floating leaves the width $label", floating.left >= 0f && dp(floating.right) <= 360.5f)
        assertTrue("Save is ${dp(save.height)} dp tall $label", dp(save.height) in 39.5f..56.5f)
        shoot("editor_${if (tamil) "ta" else "en"}_x${fontScale.toInt()}")
    }

    private fun shoot(name: String) {
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun topAreaAndTabsFit360dp() = checkTopAreaAndTabs(1f, tamil = false)
    @Test fun topAreaAndTabsFit360dpAtDoubleText() = checkTopAreaAndTabs(2f, tamil = false)
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun topAreaAndTabsFit360dpInTamil() = checkTopAreaAndTabs(1f, tamil = true)
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun topAreaAndTabsFit360dpInTamilAtDoubleText() = checkTopAreaAndTabs(2f, tamil = true)

    @Test fun thePageTabIsNamedForItsContents() {
        assertEquals("Layout", text(R.string.r5_edit_tab_page))
    }

    // ---- round 2 (m6, m7)

    @Test fun aHiddenOcrLineIsReadButOffersNoActions() {
        val hidden = EditTarget(0, 4, 0)
        show(Log(), lines = boxes + PageBox(hidden, 48f, 400f, 300f, 411f, changed = false, text = "Scanned words", readOnly = true))
        // The four editable lines keep their actions; the hidden one is read out with none.
        assertEquals(boxes.size, lineNodes.fetchSemanticsNodes().size)
        val description = ApplicationProvider.getApplicationContext<Application>().getString(R.string.ep2_a11y_line_hidden, 5, 5, "Scanned words")
        val node = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description))).fetchSemanticsNodes().single()
        assertNull(node.config.getOrNull(SemanticsActions.OnClick))
        assertNull(node.config.getOrNull(SemanticsActions.CustomActions))
    }

    @Test fun aTapInBlankSpaceFurtherThanTheReachFromEveryLineLetsGo() {
        val lines = listOf(PageBox(first, 100f, 100f, 300f, 109f, changed = false))
        // 15 points above a 9-point line: inside the 48-point box it counts as, within a 24-point reach.
        assertEquals(first, pickBox(lines, 150f, 85f, 8f, 48f, 24f))
        // The same tap with a 12-point reach (a denser zoom) lets go.
        assertNull(pickBox(lines, 150f, 85f, 8f, 48f, 12f))
        // Within the 8-point slack always counts, whatever the reach.
        assertEquals(first, pickBox(lines, 150f, 94f, 8f, 48f, 4f))
        // At a corner of the grown box: 17 points across and 19 up is more than 24 from the line itself.
        assertNull(pickBox(listOf(PageBox(first, 100f, 100f, 110f, 109f, changed = false)), 127f, 81f, 8f, 48f, 24f))
    }
}
