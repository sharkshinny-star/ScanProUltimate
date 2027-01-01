package com.example.scanpro.feature.viewer

import android.app.Application
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class ViewerThumbStripTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun tappingAThumbnailJumpsToThatPageAndTheCurrentOneIsSelected() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Application>())
        val file = folder.newFile("strip.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
        val jumps = mutableListOf<Int>()
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PageThumbStrip(pageCount = 4, currentPage = 1, cacheKey = renderer, thumbnail = { null }, marked = setOf(2), onJump = { jumps += it })
            }
        }
        rule.onNodeWithContentDescription("Page 2 of 4").assertIsSelected()
        rule.onNodeWithContentDescription("Page 3 of 4, has marks").performClick()
        assertEquals(listOf(2), jumps)
        rule.onNodeWithContentDescription("Page 1 of 4").performClick()
        assertEquals(listOf(2, 0), jumps)
    }
}
