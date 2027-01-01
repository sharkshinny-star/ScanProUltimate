package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.example.scanpro.feature.tools.image.loadPdfFactsFor
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** m11: Image on the current page does not fall back to page 1's picture and size when the PDF cannot be opened for its preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ImageOnCurrentPageFallbackTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun anUnreadablePdfGivesNoPicturePageOneInItsPlaceForALaterPage() {
        val facts = runBlocking { loadPdfFactsFor(context, Uri.parse("file:///nowhere/x.pdf"), page = 4, open = { _, _ -> null }) }
        assertNull("cannot be read", facts.pageCount)
        assertNull("no stand-in picture of page 1", facts.firstPage)
    }

    @Test fun withNoPreviewThePlacementIsOffWithTheUnreadableMessage() {
        val facts = PdfFacts(null, 0L, null, 0, 0)
        rule.setContent { MaterialTheme { AddImagePageContent(Uri.parse("file:///nowhere/x.pdf"), facts, onDismiss = {}, onConfirm = {}, pageIndex = 4) } }
        rule.waitForIdle()
        rule.onNode(hasText("Add to PDF") and hasClickAction()).assertIsNotEnabled()
        rule.onNodeWithText(context.getString(R.string.edit_err_cannot_read)).assertExists()
    }
}
