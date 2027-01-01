package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4, the formatting bar on the real screen at 360 by 640 dp (pattern: FilesTopBarLayoutTest): absent until a block is
 * focused, then one bounded row (48 dp high, never taller at text size 2) with every button on screen without scrolling,
 * each at least 48 dp square with a description. Size, colour, and alignment and lists open their choices in the bar's
 * place, which hold to the same sizes; the selected states follow the model.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocFormatBarLayoutTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }

    private fun show(fontScale: Float) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages())
                }
            }
        }
        rule.waitForIdle()
        val scale = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().size.width / 595f
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(73f * scale, 107f * scale)) }
        rule.waitForIdle()
    }

    private fun tap(id: Int) { rule.onNodeWithContentDescription(context.getString(id)).performClick(); rule.waitForIdle() }

    /** Each of [names] whole inside the bar and at least 48 dp square, none on top of another, with no scrolling. */
    private fun allInTheBar(what: String, names: List<String>) {
        val density = 3f
        val bar = rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).fetchSemanticsNode().boundsInRoot
        val boxes = names.map { name ->
            val b = rule.onNodeWithContentDescription(name).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$what: $name ${b.width} x ${b.height}", b.width >= 48f * density - 1f && b.height >= 48f * density - 1f)
            assertTrue("$what: $name $b inside the bar $bar", b.left >= bar.left - 1f && b.right <= bar.right + 1f && b.top >= bar.top - 1f && b.bottom <= bar.bottom + 1f)
            b
        }.sortedBy { it.left }
        boxes.zipWithNext { a, b -> assertTrue("$what: $a over $b", a.right <= b.left + 1f) }
    }

    private fun text(id: Int) = context.getString(id)
    private fun fontAndSize(size: String, font: Int = R.string.tools_edit_font_same) = context.getString(R.string.doc_fmt_font_size, text(font), size)

    protected fun barHolds(fontScale: Float) {
        show(fontScale)
        val bar = rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).fetchSemanticsNode().boundsInRoot
        val screen = rule.onNodeWithTag(DOC_SCREEN_TAG).fetchSemanticsNode().boundsInRoot
        val density = 3f
        assertEquals("bar height ${bar.height}", 48f * density, bar.height, 1f)
        assertTrue("bar $bar in $screen", bar.left >= screen.left && bar.right <= screen.right && bar.bottom <= screen.bottom)
        val size = fontAndSize("12")
        allInTheBar("everyday", listOf(R.string.doc_fmt_bold, R.string.doc_fmt_italic).map(::text) + size +
            listOf(R.string.doc_fmt_colour, R.string.doc_fmt_paragraph, R.string.doc_insert, R.string.common_done).map(::text))
        rule.onNodeWithContentDescription(size).performClick()
        rule.waitForIdle()
        allInTheBar("font and size", listOf(R.string.doc_fmt_other_buttons, R.string.doc_fmt_underline, R.string.doc_fmt_size_down, R.string.doc_fmt_size_up).map(::text))
        // The PDF's own font is on screen at once, the others a swipe away; each a whole 48 dp target in the bar.
        val open = rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).fetchSemanticsNode().boundsInRoot
        val same = rule.onNodeWithText(text(R.string.tools_edit_font_same)).assertIsDisplayed().assertIsSelected().fetchSemanticsNode().boundsInRoot
        assertTrue("same as PDF $same in $open", same.left < open.right - 40f * density && same.height >= 48f * density - 1f && same.bottom <= open.bottom + 1f)
        for (name in listOf("Roboto", "Montserrat", text(R.string.tools_edit_font_mono))) {
            val b = rule.onNodeWithText(name).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$name $b in $open", b.width >= 48f * density - 1f && b.height >= 48f * density - 1f && b.top >= open.top - 1f && b.bottom <= open.bottom + 1f)
        }
        tap(R.string.doc_fmt_other_buttons)
        tap(R.string.doc_fmt_colour)
        allInTheBar("colour", listOf(text(R.string.doc_fmt_other_buttons)) + DOC_PALETTE.map { text(it.second) })
        tap(R.string.doc_fmt_other_buttons)
        tap(R.string.doc_fmt_paragraph)
        allInTheBar("alignment and lists", listOf(
            R.string.doc_fmt_other_buttons, R.string.doc_fmt_align_left, R.string.doc_fmt_align_centre, R.string.doc_fmt_align_right,
            R.string.doc_fmt_align_justify, R.string.doc_fmt_bullets, R.string.doc_fmt_numbers
        ).map(::text))
        // A swipe away on a narrow phone, and half of it in sight: that there is more can be seen.
        val spacing = rule.onNodeWithContentDescription(text(R.string.doc_fmt_spacing)).fetchSemanticsNode().boundsInRoot
        assertTrue("$spacing", spacing.left < bar.right - 16f * density)
        rule.onNodeWithContentDescription(text(R.string.doc_fmt_spacing)).performScrollTo().performClick()
        rule.waitForIdle()
        allInTheBar("spacing and indent", listOf(R.string.doc_fmt_other_buttons, R.string.doc_fmt_indent_less, R.string.doc_fmt_indent_more).map(::text) +
            listOf("1", "1.15", "1.5", "2").map { context.getString(R.string.doc_fmt_spacing_value, it) })
        val after = rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("the bar keeps its height with choices open", bar.height, after.height, 0.5f)
    }

    /** F1052: the paragraph follows the buttons, the bar shows what it has now and stays open. */
    @Test fun spacingAndIndentChangeTheParagraphAndStayOpen() {
        show(1f)
        fun now() = vm.model!!.textBlock(0, 1)!!.paragraphs.first()
        fun spacing(n: String) = rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_spacing_value, n))
        tap(R.string.doc_fmt_paragraph)
        rule.onNodeWithContentDescription(text(R.string.doc_fmt_spacing)).performScrollTo().performClick()
        rule.waitForIdle()
        spacing("1").assertIsSelected()
        spacing("1.5").performClick()
        rule.waitForIdle()
        spacing("1.5").assertIsSelected()
        assertEquals(1.8f, now().lineSpacing, 0.001f)
        rule.onNodeWithContentDescription(text(R.string.doc_fmt_indent_less)).assertIsNotEnabled()
        tap(R.string.doc_fmt_indent_more); tap(R.string.doc_fmt_indent_more)
        assertEquals(36f, now().indentLeft, 0f)
        // The cursor is still in the text, and the field is where its words are now.
        assertTrue(vm.focus != null)
        tap(R.string.doc_fmt_indent_less); tap(R.string.doc_fmt_indent_less)
        rule.onNodeWithContentDescription(text(R.string.doc_fmt_indent_less)).assertIsNotEnabled()
        assertEquals(0f, now().indentLeft, 0f)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xxhdpi") fun theNarrowestPhoneHasSpacingAndIndentToo() {
        show(2f)
        tap(R.string.doc_fmt_paragraph)
        rule.onNodeWithContentDescription(text(R.string.doc_fmt_spacing)).performScrollTo().performClick()
        rule.waitForIdle()
        allInTheBar("320 dp", listOf(R.string.doc_fmt_other_buttons, R.string.doc_fmt_indent_less, R.string.doc_fmt_indent_more).map(::text) +
            listOf("1", "1.15").map { context.getString(R.string.doc_fmt_spacing_value, it) })
        val two = rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_spacing_value, "2")).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("$two", two.width >= 143f && two.height >= 143f)
    }

    @Test @Config(qualifiers = "w480dp-h1000dp-xxhdpi") fun aWidePhoneHasSpacingWithTheAlignmentsInOneView() {
        show(1f)
        tap(R.string.doc_fmt_align)
        allInTheBar("480 dp", listOf(R.string.doc_fmt_other_buttons, R.string.doc_fmt_align_left, R.string.doc_fmt_align_centre, R.string.doc_fmt_align_right,
            R.string.doc_fmt_align_justify, R.string.doc_fmt_spacing, R.string.common_done).map(::text))
    }

    /** Wider phones have Underline on the bar, and wider still alignment and lists apart; a tablet or a phone on its side has the size steps on the bar too. */
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun alignmentAndListsAreApartWhereTheyFit() {
        show(1f)
        allInTheBar("412 dp", listOf(R.string.doc_fmt_bold, R.string.doc_fmt_italic, R.string.doc_fmt_underline, R.string.doc_fmt_colour,
            R.string.doc_fmt_paragraph, R.string.doc_insert, R.string.common_done).map(::text) + fontAndSize("12"))
    }

    @Test @Config(qualifiers = "w480dp-h1000dp-xxhdpi") fun aVeryWidePhoneHasThemAll() {
        show(1f)
        allInTheBar("480 dp", listOf(R.string.doc_fmt_bold, R.string.doc_fmt_italic, R.string.doc_fmt_underline, R.string.doc_fmt_colour,
            R.string.doc_fmt_align, R.string.doc_fmt_list, R.string.doc_insert, R.string.common_done).map(::text) + fontAndSize("12"))
    }

    @Test @Config(qualifiers = "w804dp-h360dp-land-xxhdpi") fun everyStepIsOnTheBarInLandscape() {
        show(1f)
        allInTheBar("804 dp", listOf(R.string.doc_fmt_bold, R.string.doc_fmt_italic, R.string.doc_fmt_underline, R.string.doc_fmt_size_down,
            R.string.doc_fmt_size_up, R.string.doc_fmt_colour, R.string.doc_fmt_align, R.string.doc_fmt_list, R.string.doc_insert, R.string.common_done).map(::text) +
            context.getString(R.string.doc_fmt_font_value, text(R.string.tools_edit_font_same)))
    }

    @Test fun aFontIsChosenFromTheBarAndSameAsPdfTakesItBack() {
        show(1f)
        val before = vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style
        rule.onNodeWithContentDescription(fontAndSize("12")).performClick()
        rule.onNodeWithText(text(R.string.tools_edit_font_serif)).performScrollTo().performClick().assertIsSelected()
        assertEquals(PdfTextEditor.Family.SERIF, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.family)
        rule.onNodeWithText(text(R.string.tools_edit_font_same)).performScrollTo().performClick().assertIsSelected()
        assertEquals(before, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style)
    }

    @Test fun theSevenNewFontsAreOfferedAndChosenFromTheBar() {
        show(1f)
        rule.onNodeWithContentDescription(fontAndSize("12")).performClick()
        val added = listOf(
            "Arimo" to PdfTextEditor.Family.ARIMO,
            "Tinos" to PdfTextEditor.Family.TINOS,
            "Carlito" to PdfTextEditor.Family.CARLITO,
            "Caladea" to PdfTextEditor.Family.CALADEA,
            "Open Sans" to PdfTextEditor.Family.OPEN_SANS,
            "Poppins" to PdfTextEditor.Family.POPPINS,
            "Dancing Script" to PdfTextEditor.Family.DANCING_SCRIPT,
        )
        for ((label, family) in added) {
            rule.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
            assertEquals(family, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.family)
        }
    }

    @Test fun theSizeStepsChangeTheSizeAndStayOpen() {
        show(1f)
        rule.runOnIdle { vm.focusBlock(0, 1, selection = androidx.compose.ui.text.TextRange(0, 5)) }
        rule.onNodeWithContentDescription(fontAndSize("12")).performClick()
        tap(R.string.doc_fmt_size_up)
        tap(R.string.doc_fmt_size_up)
        tap(R.string.doc_fmt_size_down)
        assertEquals(13f, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.size)
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_size_value, "13")).assertIsDisplayed()
    }

    @Test fun tappingTheSizeOpensNumericInputAndAppliesTypedValue() {
        show(1f)
        rule.runOnIdle { vm.focusBlock(0, 1, selection = androidx.compose.ui.text.TextRange(0, 5)) }
        rule.onNodeWithContentDescription(fontAndSize("12")).performClick()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_size_value, "12")).performClick()
        rule.waitForIdle()
        val field = rule.onNodeWithTag(DOC_SIZE_FIELD_TAG)
        field.assertIsDisplayed().assertIsFocused()
        field.performTextReplacement("50.7")
        field.performImeAction()
        rule.waitForIdle()
        assertEquals(50.7f, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.size, 0.01f)
        rule.onNodeWithTag(DOC_SIZE_FIELD_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_SIZE_FIELD_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_FIELD_TAG).assertIsFocused()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_size_value, "50.7")).assertIsDisplayed()
        // Plus and minus still work afterwards, and tapping plus while editing commits and steps.
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_size_value, "50.7")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_SIZE_FIELD_TAG).performTextReplacement("50")
        tap(R.string.doc_fmt_size_up)
        assertEquals(51f, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.size, 0.01f)
        tap(R.string.doc_fmt_size_down)
        assertEquals(50f, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.size, 0.01f)
    }

    @Test @Config(qualifiers = "w804dp-h360dp-land-xxhdpi") fun tappingInlineSizeInLandscapeAppliesTypedValue() {
        show(1f)
        rule.runOnIdle { vm.focusBlock(0, 1, selection = androidx.compose.ui.text.TextRange(0, 5)) }
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_size_value, "12")).performClick()
        rule.waitForIdle()
        val field = rule.onNodeWithTag(DOC_SIZE_FIELD_TAG)
        field.assertIsDisplayed().assertIsFocused()
        field.performTextReplacement("28")
        field.performImeAction()
        rule.waitForIdle()
        assertEquals(28f, vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.size, 0.01f)
        rule.onNodeWithTag(DOC_FIELD_TAG).assertIsFocused()
    }

    @Test fun doneEndsTypingAndKeepsTheText() {
        show(1f)
        rule.runOnIdle { vm.typed(0, 1, "Kept") }
        tap(R.string.common_done)
        assertEquals(null, vm.focus)
        assertEquals("Kept", vm.model!!.textBlock(0, 1)!!.text)
    }

    @Test fun barHoldsAtTextSize1() = barHolds(1f)
    @Test fun barHoldsAtTextSize2() = barHolds(2f)

    @Test fun theBarIsOnlyThereWhileABlockIsFocused() {
        show(1f)
        rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).assertExists()
        rule.runOnIdle { vm.blur() }
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).assertDoesNotExist()
    }

    @Test fun buttonsDescribeThemselvesAndShowTheirStateFromTheModel() {
        show(1f)
        val bold = context.getString(R.string.doc_fmt_bold)
        fun selected() = rule.onNodeWithContentDescription(bold).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        assertEquals(false, selected())
        rule.runOnIdle { vm.focusBlock(0, 1, selection = androidx.compose.ui.text.TextRange(0, 5)) }
        rule.onNodeWithContentDescription(bold).performClick()
        rule.waitForIdle()
        assertTrue(vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.bold)
        assertEquals(true, selected())
        tap(R.string.doc_fmt_paragraph)
        tap(R.string.doc_fmt_align_centre)
        // The choice closes the choices; opened again, they show it.
        tap(R.string.doc_fmt_paragraph)
        assertEquals(true, rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_align_centre)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_align_left)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
    }

    @Test fun theColourButtonOffersThePaletteAndTheBlocksOwnColour() {
        show(1f)
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour)).performClick()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_red)).assertIsDisplayed()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_green)).assertIsDisplayed()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_red)).performClick()
        rule.waitForIdle()
        // Nothing selected: the colour is the typing style, so the model has not changed yet.
        assertEquals(0xC62828, vm.focus!!.pendingAtCursor()!!.colour)
    }
}

/** The same in Tamil (the longest descriptions and the tallest script). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocFormatBarTamilLayoutTest : DocFormatBarLayoutTest()
