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

/** m5: the format sheet's letter-spacing preview is the line's own spacing plus the extra. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LetterSpacingPreviewTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun theLetterSpacingPreviewIsTheLinesOwnSpacingPlusTheExtra() {
        val edit = PdfTextEditor.Edit(0, 3, "Line", bold = false, italic = false, size = 12f, letterSpacing = 1f)
        assertEquals("a line with no spacing of its own previews as before", 1f.sp, sampleStyle(edit, 0).letterSpacing)
        assertEquals("a tracked line (Tc 0.5) with 1 added", 1.5f.sp, sampleStyle(edit, 0, ownSpacing = 0.5f).letterSpacing)
        assertEquals("no extra keeps the line's own look", 0.5f.sp, sampleStyle(edit.copy(letterSpacing = 0f), 0, ownSpacing = 0.5f).letterSpacing)
        assertEquals("tighter than the line's own", -0.5f.sp, sampleStyle(edit.copy(letterSpacing = -1f), 0, ownSpacing = 0.5f).letterSpacing)
    }


}
