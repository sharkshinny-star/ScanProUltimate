package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_SIDE_BRIGHTNESS_TAG
import com.example.scanpro.scanner.ui.REVIEW_UNDO_BURST_MS
import com.example.scanpro.scanner.ui.REVIEW_UNDO_CHIP_MS
import com.example.scanpro.scanner.ui.REVIEW_UNDO_CHIP_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The review's Undo chip (W2-A) and what review round 2 found about it: Rotate all turns the chip's outline (R1), a single
 * Rotate lets the chip go on time (R2), the app's own changes raise no chip (R3), and one tap undoes the latest burst only (R4).
 * Real screen, no OpenCV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewUndoChipTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private val quads = mutableStateMapOf<String, CropQuad>()
    private val autoChanged = mutableSetOf<String>()
    private lateinit var first: Uri
    private lateinit var key: String

    /** A detected (not full-frame) outline: a full-frame one is the same after a turn and would hide R1 and R2. */
    private val outline = CropQuad(
        topLeft = NormalizedPoint(0.1f, 0.2f), topRight = NormalizedPoint(0.8f, 0.1f),
        bottomRight = NormalizedPoint(0.9f, 0.8f), bottomLeft = NormalizedPoint(0.2f, 0.9f)
    )

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun show() {
        val pages = (0 until 2).map { photo("p$it") }
        first = pages.first()
        key = first.toString()
        pages.forEach { quads[it.toString()] = outline }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = androidx.compose.runtime.remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = quads,
                    filters = filters,
                    adjustments = androidx.compose.runtime.remember { mutableStateMapOf<String, PageAdjustments>() },
                    autoChanged = autoChanged,
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                    name = "", onNameChange = {}, folder = "Work", folders = listOf("Work"), onFolderChange = {}
                )
            }
        }
        compose.waitForIdle()
        compose.openReviewEditor()
        // Let the first outline settle, so nothing below is mistaken for the page coming up.
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
    }

    private fun chip() = compose.onAllNodes(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true)
    private fun chipShown() = chip().fetchSemanticsNodes().isNotEmpty()

    private fun pickFilterTile(i: Int) {
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[i].performClick()
        compose.waitForIdle()
    }

    private fun tapChip() {
        compose.onNode(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true).performClick()
        compose.waitForIdle()
    }

    @Test
    fun rotateAllTurnsTheChipsOutlineSoUndoNeverWritesAnUnturnedOutlineBack() {
        show()
        pickFilterTile(1)
        assertEquals(1, chip().fetchSemanticsNodes().size)
        // The chip belongs to the Filters editor; rotating happens on the main review, and the chip is still there on return.
        compose.closeReviewEditor()
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        compose.onNode(hasText(app.getString(R.string.tools_organizer_rotate_all))).performClick()
        val turned = rotateQuad(outline, clockwise = true)
        compose.waitUntil(10_000) { quads[key] == turned }
        compose.waitForIdle()
        assertEquals("the outline turned with the photo", turned, quads[key])
        compose.openReviewEditor()
        // The chip is still offered for the filter, and what it writes back fits the turned photo.
        compose.waitUntil(5_000) { chipShown() }
        tapChip()
        assertNull("the filter change is taken back", filters[key])
        assertEquals("the outline stays turned", turned, quads[key])
    }

    @Test
    fun aSingleRotateLetsTheChipGoAfterItsTime() {
        show()
        pickFilterTile(1)
        chip().assertCountEquals(1)
        compose.closeReviewEditor()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNode(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_ROTATE_TAG)).performClick()
        compose.waitUntil(10_000) { quads[key] == rotateQuad(outline, clockwise = true) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(REVIEW_UNDO_CHIP_MS + 500)
        compose.waitForIdle()
        compose.openReviewEditor()
        chip().assertCountEquals(0)
        assertNotNull("the filter itself stays", filters[key])
    }

    @Test
    fun aChangeTheAppMakesByItselfRaisesNoChipButTheNextUserChangeDoes() {
        show()
        compose.runOnIdle {
            autoChanged += key
            filters[key] = PageFilter.WHITEBOARD
        }
        compose.waitForIdle()
        chip().assertCountEquals(0)
        assertEquals(setOf<String>(), autoChanged)
        pickFilterTile(2)
        chip().assertCountEquals(1)
        tapChip()
        assertEquals("Undo goes back to the automatic look, not past it", PageFilter.WHITEBOARD, filters[key])
    }

    @Test
    fun oneUndoTakesBackTheLatestBurstOnly() {
        show()
        pickFilterTile(1)
        val firstLook = filters[key]
        // Four seconds on: inside the chip's five seconds but long past a burst.
        compose.mainClock.advanceTimeBy(REVIEW_UNDO_CHIP_MS - 1_000)
        assertNotNull(chip().fetchSemanticsNodes().firstOrNull())
        pickFilterTile(2)
        compose.mainClock.advanceTimeBy(REVIEW_UNDO_BURST_MS / 3)
        pickFilterTile(3)
        // The second and third picks are one burst; the first is not part of it.
        tapChip()
        assertEquals(firstLook, filters[key])
    }
}
