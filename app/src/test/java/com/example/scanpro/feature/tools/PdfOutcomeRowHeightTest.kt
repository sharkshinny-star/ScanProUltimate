package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1053: the Now and After box of the PDF tools is as tall with the result as without, so the choices under it stay put. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w640dp-h640dp-xhdpi")
class PdfOutcomeRowHeightTest {
    @get:Rule val rule = createComposeRule()
    private val before = PdfFacts(12, 4_000_000, null, 595, 842)

    private var after by mutableStateOf<PdfOutcome?>(null)
    private var width by mutableIntStateOf(288)
    private var sized by mutableStateOf(true)

    private fun show() = rule.setContent {
        MaterialTheme { key(width, sized) { Box(Modifier.width(width.dp).testTag("row")) { PdfOutcomeRow(before, after, sized) } } }
    }
    private fun height() = rule.onNodeWithTag("row").getUnclippedBoundsInRoot().height

    private fun keepsItsHeight() {
        show()
        for (w in listOf(288, 328, 380, 560)) {
            after = null; sized = true; width = w
            val waiting = height()
            for (result in listOf(PdfOutcome(12, 1_500_000), PdfOutcome(12, 4_000_100), PdfOutcome(12, 4_000_000), PdfOutcome(6, 2_000_000), PdfOutcome(12, null))) {
                after = result
                assertEquals("${result.pages} pages, ${result.bytes} in $w dp", waiting, height())
            }
        }
    }

    @Test fun theChoicesUnderItStayPut() = keepsItsHeight()

    @Config(qualifiers = "ta-rIN-w640dp-h640dp-xhdpi")
    @Test fun inTamilToo() = keepsItsHeight()

    @Config(qualifiers = "ml-rIN-w640dp-h640dp-xhdpi")
    @Test fun andInMalayalam() = keepsItsHeight()

    /** A tool that never says a size (PDF to text) has no empty room for how much smaller it gets. */
    @Test fun noGapWhereTheSizeIsNeverKnown() {
        show()
        width = 328; after = null
        val withBadge = height()
        sized = false
        val without = height()
        assertTrue("$without, $withBadge", without < withBadge)
        after = PdfOutcome(12, null)
        assertEquals(without, height())
    }

    /** Nor one whose result is as large as the file (Flatten). */
    @Test fun noGapWhereNothingChanges() {
        after = PdfOutcome(12, before.sizeBytes)
        show()
        width = 328
        val same = height()
        after = null
        assertTrue(height() > same)
    }
}
