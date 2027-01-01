package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.REDO_ACTION_TAG
import com.example.scanpro.core.ui.UNDO_ACTION_TAG
import com.example.scanpro.feature.tools.edit.EDIT_MODES_TAG
import com.example.scanpro.feature.tools.edit.EDIT_MODE_BAR_TAG
import com.example.scanpro.feature.tools.edit.EDIT_PAGE_COUNTER_TAG
import com.example.scanpro.feature.tools.edit.EDIT_SAVE_TAG
import com.example.scanpro.feature.tools.edit.EDIT_TITLE_TAG
import com.example.scanpro.feature.tools.edit.EditLead
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditModeBar
import com.example.scanpro.feature.tools.edit.label
import com.example.scanpro.feature.tools.edit.shortLabel
import com.example.scanpro.feature.tools.edit.EditPdfWorkspace
import com.example.scanpro.feature.tools.edit.EditorCalls
import com.example.scanpro.feature.tools.edit.EditorState
import com.example.scanpro.imaging.doc.ColumnBand
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.textBlock
import java.io.File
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

/**
 * The Edit PDF bars on the real Edit text screen with the insets a phone gives (status bar, navigation bar, keyboard): how
 * much height the page gets while typing (81 dp before this layout), the format bar right on the keyboard, the mode row
 * away while typing, every mode and Save whole on the screen, and the line being typed in view.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h804dp-xxhdpi")
class EditBarsLayoutTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val vm = DocEditViewModel()
    private lateinit var view: View
    private var mode by mutableStateOf(EditMode.EDIT_TEXT)
    private var saves = 0
    private var lead: EditLead? = null
    private var closes = 0
    private val changed get() = vm.stack?.canUndo == true

    private val host = EditHost(
        bar = { undo ->
            lead = undo.lead
            EditModeBar(
                mode, { mode = it }, undo.canUndo, undo.canRedo, undo.undo, undo.redo, canSave = undo.canUndo, onSave = { saves++ },
                lead = undo.lead, typing = undo.typing, onSlide = undo.onSlide
            )
        },
        onClose = { closes++ }
    )

    private val density get() = context.resources.displayMetrics.density
    private fun bounds(tag: String): Rect {
        // The whole node, not only the part that is not clipped.
        val n = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        return Rect(n.positionInRoot.x, n.positionInRoot.y, n.positionInRoot.x + n.size.width, n.positionInRoot.y + n.size.height).let {
            Rect(it.left / density, it.top / density, it.right / density, it.bottom / density)
        }
    }
    private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    /** [ime] is the keyboard's height from the bottom of the screen, as Android reports it: the navigation bar is behind it. */
    private fun insets(status: Int = 36, nav: Int = 48, ime: Int = 0, navSide: Int = 0) {
        fun px(dp: Int) = (dp * density).toInt()
        val all = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(status), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, px(navSide), px(nav)))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(ime)))
            .setVisible(WindowInsetsCompat.Type.ime(), ime > 0)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view.rootView, all) }
        rule.waitForIdle()
    }

    private fun modelAt(vararg tops: Float) = DocModel((0..1).map { i ->
        DocPage(
            i, 595f, 842f, 0, PageKind.VECTOR,
            blocks = tops.mapIndexed { k, top -> DocEditTestKit.block(k + 1, "Sample line ${k + 1} of the page", top) },
            fixed = emptyList(), columns = listOf(ColumnBand(72f, 523f, 72f, 830f))
        )
    })

    private fun show(fontScale: Float = 1f, model: DocModel = modelAt(100f, 160f, 220f, 280f, 340f, 400f)) {
        vm.begin("file:///a.pdf"); vm.loaded(model)
        rule.setContent {
            view = LocalView.current
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme { DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = host, onMoveLine = {}, source = DocEditTestKit.FakePages()) }
            }
        }
        rule.waitForIdle()
        insets()
    }

    private fun tapBlock(top: Float) {
        val scale = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().size.width / 595f
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(90f * scale, (top + 7f) * scale)) }
        rule.waitForIdle()
    }

    private fun shoot(name: String) {
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val image = rule.onNodeWithTag(DOC_SCREEN_TAG).captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun whileTypingThePageHasAtLeast340dpAndTheFormatBarSitsOnTheKeyboard() {
        show()
        shoot("edit-idle")
        // Idle: the page reaches to the navigation bar, which is kept clear once.
        assertEquals(804f - 48f, bounds(DOC_LIST_TAG).bottom, 0.5f)
        tapBlock(100f)
        insets(ime = 300)
        shoot("edit-typing")
        val page = bounds(DOC_LIST_TAG)
        println("PAGE_AREA_DP ${page.height}")
        assertTrue("page area is ${page.height} dp", page.height >= 340f)
        val bar = bounds(DOC_FORMAT_BAR_TAG)
        assertEquals("gap between the format bar and the keyboard", 0f, 804f - 300f - bar.bottom, 0.4f)
        assertEquals("the page ends where the format bar starts", bar.top, page.bottom, 0.4f)
        assertEquals("the page starts under the one top bar", 36f + 56f, page.top, 0.4f)
        // Gesture navigation, and a taller (or split) keyboard: still no gap, whatever the navigation bar's height.
        insets(nav = 16, ime = 340)
        assertEquals(804f - 340f, bounds(DOC_FORMAT_BAR_TAG).bottom, 0.4f)
    }

    @Test fun withAHardwareOrFloatingKeyboardTheFormatBarSitsAboveTheNavigationBar() {
        show()
        tapBlock(100f)
        assertEquals(804f - 48f, bounds(DOC_FORMAT_BAR_TAG).bottom, 0.4f)
        assertEquals("the mode row is away while a block is in hand", 0, count(EDIT_MODES_TAG))
        insets(nav = 16)
        assertEquals(804f - 16f, bounds(DOC_FORMAT_BAR_TAG).bottom, 0.4f)
    }

    @Test fun theModeRowIsAwayWhileTypingAndBackAfterDoneOrWhenTheKeyboardIsPutAway() {
        show()
        assertEquals(1, count(EDIT_MODES_TAG))
        tapBlock(100f)
        insets(ime = 300)
        assertEquals(0, count(EDIT_MODES_TAG))
        assertEquals("the top bar stays", 1, count(EDIT_MODE_BAR_TAG))
        // The keyboard put away with the system's key: the modes are back, the block stays in hand.
        insets()
        assertEquals(1, count(EDIT_MODES_TAG))
        assertNotNull(vm.focus)
        insets(ime = 300)
        assertEquals(0, count(EDIT_MODES_TAG))
        rule.onNodeWithTag(DOC_FIELD_TAG).performTextInput("X")
        rule.onNodeWithTag(DOC_DONE_TAG).performClick()
        insets()
        assertNull(vm.focus)
        assertEquals(1, count(EDIT_MODES_TAG))
        assertEquals(0, count(DOC_FORMAT_BAR_TAG))
        assertTrue("Done keeps the text", "X" in vm.model!!.textBlock(0, 1)!!.text)
    }

    @Test fun thePageStaysWhereItIsWhileTheBarsSlide() {
        show()
        // Somewhere down the document, so there is something above to scroll back to.
        rule.onNodeWithTag(DOC_LIST_TAG).performTouchInput { down(center); moveBy(Offset(0f, -400f)); moveBy(Offset(0f, 0f), 500); up() }
        rule.waitForIdle()
        val before = bounds(DOC_PAGE_TAG + 0).top
        tapBlock(340f)
        assertEquals("the page moved when the mode row went", before, bounds(DOC_PAGE_TAG + 0).top, 1f)
        rule.runOnIdle { vm.blur() }
        rule.waitForIdle()
        assertEquals("the page moved when the mode row came back", before, bounds(DOC_PAGE_TAG + 0).top, 1f)
    }

    private fun assertFieldFootInView(what: String) {
        rule.waitForIdle()
        val field = bounds(DOC_FIELD_TAG)
        val page = bounds(DOC_LIST_TAG)
        assertTrue("$what: the line at ${field.bottom} is below the page area $page", field.bottom <= page.bottom + 0.5f)
        assertTrue("$what: the line at ${field.bottom} is above the page area $page", field.bottom - 8f >= page.top)
    }

    /** The last line of the page (the last of the document too): the keyboard, Enter past the foot, and a taller keyboard. */
    @Test fun theLineTypedInStaysInViewAtThePagesFoot() {
        show(model = DocModel(listOf(modelAt(100f, 780f).pages.first())))
        rule.runOnIdle { vm.focusBlock(0, 2) }
        rule.waitForIdle()
        insets(ime = 300)
        assertFieldFootInView("keyboard opened")
        repeat(8) { rule.onNodeWithTag(DOC_FIELD_TAG).performTextInput("\nnew line"); assertFieldFootInView("Enter ${it + 1}") }
        insets(ime = 380)
        assertFieldFootInView("taller keyboard")
        insets(ime = 250)
        assertFieldFootInView("lower keyboard")
    }

    @Test fun undoRedoSaveBackAndTheModesDoWhatTheyDid() {
        show()
        val before = vm.model!!.textBlock(0, 1)!!.text
        tapBlock(100f)
        insets(ime = 300)
        rule.onNodeWithTag(DOC_FIELD_TAG).performTextInput("Oh ")
        rule.waitForIdle()
        rule.onNodeWithTag(UNDO_ACTION_TAG).performClick()
        assertEquals(before, vm.model!!.textBlock(0, 1)!!.text)
        rule.onNodeWithTag(REDO_ACTION_TAG).performClick()
        rule.waitForIdle()
        assertTrue(changed && "Oh " in vm.model!!.textBlock(0, 1)!!.text)
        rule.onNodeWithTag(EDIT_SAVE_TAG).performClick()
        assertEquals(1, saves)
        rule.onNodeWithTag(DOC_DONE_TAG).performClick()
        insets()
        for (m in EditMode.entries) {
            rule.onNodeWithTag("edit_mode_${m.name}").performClick()
            assertEquals(m, mode)
            rule.onNodeWithTag("edit_mode_${m.name}").assertIsSelected()
        }
        rule.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        assertEquals(1, closes)
    }

    @Test fun aTapOnThePageNumberAsksWhichPageToGoTo() {
        show()
        rule.onNodeWithText("1 / 2", useUnmergedTree = true).assertExists()
        // The dialog it opens holds a text field, which never goes idle in Robolectric (BUILD_AND_TEST.md): what the tap
        // offers is checked, and then what the dialog calls with the page chosen.
        val tap = rule.onNodeWithTag(EDIT_PAGE_COUNTER_TAG).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)
        assertEquals(context.getString(R.string.viewer_go_to_page), tap?.label)
        rule.runOnIdle { lead!!.onPage!!(1) }
        rule.waitForIdle()
        assertEquals(context.getString(R.string.scan_a11y_page_of, 2, 2), rule.onNodeWithTag(EDIT_PAGE_COUNTER_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.first())
    }

    /** The old line editor in the same bars: the navigation bar is kept clear once, by the page when nothing is selected. */
    @Test fun theLineEditorKeepsTheNavigationBarClearOnce() {
        rule.setContent {
            view = LocalView.current
            ScanProTheme {
                EditPdfWorkspace(
                    EditorState("a.pdf", pageCount = 1, page = Bitmap.createBitmap(10, 14, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f, adding = true),
                    EditorCalls(), host = host
                )
            }
        }
        // The snackbar for Add text stays for as long as the tap is waited for.
        rule.waitForIdle()
        insets()
        assertEquals(36f, bounds(EDIT_MODE_BAR_TAG).top, 0.5f)
        val snack = rule.onNodeWithText(context.getString(R.string.tools_edit_add_hint)).fetchSemanticsNode().boundsInRoot.bottom / density
        assertTrue("the message ends at $snack, behind the navigation bar", snack <= 804f - 48f)
    }

    /** A long PDF with a button beside the title (Mark up), the tightest the top bar gets: nothing over anything else. */
    private fun checkLongPdf(fontScale: Float) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    EditModeBar(EditMode.MARK_UP, {}, true, true, {}, {}, canSave = true, onSave = {},
                        lead = EditLead({}, 122, 240, {}, beside = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(48.dp)) }))
                }
            }
        }
        val label = "x$fontScale ${context.resources.configuration.locales[0]}"
        for (tag in listOf(EDIT_PAGE_COUNTER_TAG, EDIT_SAVE_TAG)) assertWhole(tag, 360f, label)
        val order = listOf(UNDO_ACTION_TAG, REDO_ACTION_TAG, EDIT_PAGE_COUNTER_TAG, EDIT_SAVE_TAG).map(::bounds)
        order.zipWithNext { a, b -> assertTrue("$a over $b $label", a.right <= b.left + 0.1f) }
        // Back and the 48 dp button beside the title fit before Undo.
        assertTrue("${order[0].left} dp for Back and the button $label", order[0].left >= 96f - 1f)
    }
    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun aLongPdf() = checkLongPdf(1f)
    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun aLongPdfLarge() = checkLongPdf(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun aLongPdfTamilLarge() = checkLongPdf(2f)
    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi") fun aLongPdfMalayalamLarge() = checkLongPdf(2f)

    // ---- every mode and Save whole on the screen

    private fun assertWhole(tag: String, width: Float, label: String) {
        val b = bounds(tag)
        assertTrue("$tag $b off the screen $label", b.left >= -0.1f && b.right <= width + 0.1f && b.top >= -0.1f)
        val results = ArrayList<TextLayoutResult>()
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { listOf(it) + it.children }.forEach {
            it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        }
        results.forEach {
            // (hasVisualOverflow says true of any text narrower than its room here: the semantics lay it out in the full width.)
            val wide = (0 until it.lineCount).maxOf { l -> it.multiParagraph.getLineWidth(l) }
            assertTrue("\"${it.layoutInput.text}\" is cut $label", wide <= it.size.width + 1f && it.multiParagraph.height <= it.size.height + 1f && !it.multiParagraph.didExceedMaxLines && !it.isLineEllipsized(it.lineCount - 1) && it.getLineEnd(it.lineCount - 1) == it.layoutInput.text.length)
            for (l in 0 until it.lineCount - 1) assertTrue("a word of \"${it.layoutInput.text}\" is broken $label", it.layoutInput.text[it.getLineEnd(l) - 1].isWhitespace())
        }
    }

    private fun checkBars(fontScale: Float, sideNav: Int = 0) {
        show(fontScale)
        if (sideNav > 0) insets(status = 24, nav = 0, navSide = sideNav)
        rule.runOnIdle { vm.typed(0, 1, "Changed") }
        val width = context.resources.configuration.screenWidthDp - sideNav.toFloat()
        val label = "at $width dp x$fontScale ${context.resources.configuration.locales[0]}"
        for (chosen in EditMode.entries) {
            rule.runOnIdle { mode = chosen }
            rule.waitForIdle()
            for (m in EditMode.entries) {
                assertWhole("edit_mode_${m.name}", width, label)
                val b = bounds("edit_mode_${m.name}")
                assertTrue("${m.name} is ${b.width} x ${b.height} dp $label", b.width >= 43.9f && b.height >= 51.9f)
                assertEquals(1, rule.onNodeWithTag("edit_mode_${m.name}").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.size)
            }
            // The title says which mode it is, whole.
            if (count(EDIT_TITLE_TAG) > 0) {
                assertWhole(EDIT_TITLE_TAG, width, label)
                val title = rule.onNodeWithTag(EDIT_TITLE_TAG).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
                assertTrue("title $title for $chosen $label", title == context.getString(chosen.label()) || title == context.getString(chosen.shortLabel()))
            }
            assertEquals("the chosen mode keeps its word $label", 1, rule.onAllNodesWithTag("edit_mode_word_${chosen.name}", useUnmergedTree = true).fetchSemanticsNodes().size)
            EditMode.entries.filter { count(it) > 0 }.forEach { assertWhole("edit_mode_word_${it.name}", width, label) }
        }
        if (fontScale == 1f) for (m in EditMode.entries) assertEquals("${m.name}'s word $label", 1, count(m))
        val row = bounds(EDIT_MODES_TAG)
        assertTrue("mode row is ${row.height} dp $label", row.height in 55.9f..100f)
        // The page is at the right end, just before Save, with the title on the left where there is room for it.
        assertTrue("page before Save $label", bounds(EDIT_PAGE_COUNTER_TAG).left >= bounds(REDO_ACTION_TAG).right - 0.1f && bounds(EDIT_PAGE_COUNTER_TAG).right <= bounds(EDIT_SAVE_TAG).left + 0.1f)
        if (fontScale == 1f) assertEquals("title $label", 1, count(EDIT_TITLE_TAG))
        for (tag in listOf(EDIT_PAGE_COUNTER_TAG, UNDO_ACTION_TAG, REDO_ACTION_TAG, EDIT_SAVE_TAG)) assertWhole(tag, width, label)
        assertEquals(56f, bounds(EDIT_MODE_BAR_TAG).height, 0.4f)
        shoot("bars-${width.toInt()}-x${fontScale.toInt()}-${context.resources.configuration.locales[0]}")
    }

    private fun count(m: EditMode) = rule.onAllNodesWithTag("edit_mode_word_${m.name}", useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun barsAt804() = checkBars(1f)
    @Test fun barsAt804Large() = checkBars(2f)
    @Test @Config(qualifiers = "ta-w360dp-h804dp-xxhdpi") fun barsAt804Tamil() = checkBars(1f)
    @Test @Config(qualifiers = "ta-w360dp-h804dp-xxhdpi") fun barsAt804TamilLarge() = checkBars(2f)
    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun barsAt640() = checkBars(1f)
    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun barsAt640Large() = checkBars(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun barsAt640Tamil() = checkBars(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun barsAt640TamilLarge() = checkBars(2f)
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun barsAt412() = checkBars(1f)
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun barsAt412Large() = checkBars(2f)
    @Test @Config(qualifiers = "ta-w412dp-h915dp-xxhdpi") fun barsAt412Tamil() = checkBars(1f)
    @Test @Config(qualifiers = "ta-w412dp-h915dp-xxhdpi") fun barsAt412TamilLarge() = checkBars(2f)
    @Test @Config(qualifiers = "w804dp-h360dp-land-xxhdpi") fun barsInLandscape() = checkBars(1f, sideNav = 48)
    @Test @Config(qualifiers = "w804dp-h360dp-land-xxhdpi") fun barsInLandscapeLarge() = checkBars(2f, sideNav = 48)
    @Test @Config(qualifiers = "ta-w804dp-h360dp-land-xxhdpi") fun barsInLandscapeTamil() = checkBars(1f, sideNav = 48)
    @Test @Config(qualifiers = "ta-w804dp-h360dp-land-xxhdpi") fun barsInLandscapeTamilLarge() = checkBars(2f, sideNav = 48)
    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi") fun barsInMalayalam() = checkBars(1f)
    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi") fun barsInMalayalamLarge() = checkBars(2f)
    @Test @Config(qualifiers = "te-w360dp-h640dp-xxhdpi") fun barsInTeluguLarge() = checkBars(2f)

    // The widest spread of makes: a small phone or a large "display size" (320 dp), a folded and an open foldable, tablets.
    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun barsOnASmallPhone() = checkBars(1f)
    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun barsOnASmallPhoneLarge() = checkBars(2f)
    @Test @Config(qualifiers = "ta-w320dp-h569dp-xhdpi") fun barsOnASmallPhoneTamilLarge() = checkBars(2f)
    @Test @Config(qualifiers = "w344dp-h882dp-420dpi") fun barsOnAFoldedPhone() = checkBars(1f)
    @Test @Config(qualifiers = "w673dp-h841dp-420dpi") fun barsOnAnOpenFoldable() = checkBars(1f)
    @Test @Config(qualifiers = "w673dp-h841dp-420dpi") fun barsOnAnOpenFoldableLarge() = checkBars(2f)
    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun barsOnATablet() = checkBars(1f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun barsOnATabletOnItsSide() = checkBars(1f)

    /** While typing, on each make's size and keyboard: the format bar whole on the keyboard, and the line typed in seen. */
    private fun checkTyping(ime: Int, fontScale: Float = 1f, status: Int = 24, nav: Int = 16) {
        show(fontScale)
        val height = context.resources.configuration.screenHeightDp.toFloat()
        val width = context.resources.configuration.screenWidthDp.toFloat()
        rule.runOnIdle { vm.focusBlock(0, 6) }
        insets(status = status, nav = nav, ime = ime)
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        val bar = bounds(DOC_FORMAT_BAR_TAG)
        val label = "at $width x $height dp, keyboard $ime, x$fontScale"
        assertEquals("format bar on the keyboard $label", height - ime, bar.bottom, 0.6f)
        assertWhole(DOC_DONE_TAG, width, label)
        val page = bounds(DOC_LIST_TAG)
        assertTrue("page has ${page.height} dp $label", page.height >= 96f)
        val field = bounds(DOC_FIELD_TAG)
        assertTrue("the line typed in (${field.top}..${field.bottom}) is within ${page.top}..${page.bottom} $label", field.top >= page.top - 1f && field.bottom <= page.bottom + 1f)
    }

    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun typingOnASmallPhone() = checkTyping(ime = 250)
    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun typingOnASmallPhoneLarge() = checkTyping(ime = 270, fontScale = 2f)
    @Test @Config(qualifiers = "w360dp-h780dp-xxhdpi") fun typingWithATallKeyboardAndItsToolbar() = checkTyping(ime = 380)
    @Test @Config(qualifiers = "w344dp-h882dp-420dpi") fun typingOnAFoldedPhone() = checkTyping(ime = 320)
    @Test @Config(qualifiers = "w673dp-h841dp-420dpi") fun typingOnAnOpenFoldable() = checkTyping(ime = 330)
    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun typingOnATablet() = checkTyping(ime = 360)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun typingOnATabletOnItsSide() = checkTyping(ime = 380)

    /** On its side the page would have about 30 dp beside a keyboard: the top bar gives way too while typing. */
    @Test @Config(qualifiers = "w804dp-h360dp-land-xxhdpi") fun inLandscapeTheTopBarGivesWayToo() {
        show()
        rule.runOnIdle { vm.focusBlock(0, 1) }
        insets(status = 24, nav = 0, navSide = 48, ime = 200)
        assertEquals(0, count(EDIT_MODE_BAR_TAG))
        assertEquals(360f - 200f, bounds(DOC_FORMAT_BAR_TAG).bottom, 0.4f)
        assertTrue("page area ${bounds(DOC_LIST_TAG).height} dp", bounds(DOC_LIST_TAG).height >= 80f)
        assertFieldFootInView("landscape")
        assertTrue(bounds(DOC_DONE_TAG).right <= 804f - 48f + 0.4f)
        insets(status = 24, nav = 0, navSide = 48)
        assertEquals(1, count(EDIT_MODE_BAR_TAG))
    }
}
