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
import com.example.scanpro.scanner.ui.REVIEW_REDO_TAG
import com.example.scanpro.scanner.ui.REVIEW_UNDO_TAG
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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
 * The review's Undo (W2-A; since the 2026-12-19 UX pass a top-bar button with Redo, not a pill over the page) and what
 * review round 2 found about it: Rotate all turns the outlines Undo holds (R1), a single Rotate is not an Undo step (R2),
 * the app's own changes are no step either (R3), and one tap undoes the latest burst only (R4).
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

    private fun chipShown() = compose.reviewBarButtonEnabled(REVIEW_UNDO_TAG)

    private fun pickFilterTile(i: Int) {
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[i].performClick()
        compose.waitForIdle()
    }

    private fun tapChip() {
        compose.onNode(hasTestTag(REVIEW_UNDO_TAG)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun rotateAllTurnsTheUndoOutlinesSoUndoNeverWritesAnUnturnedOutlineBack() {
        show()
        pickFilterTile(1)
        assertTrue(chipShown())
        // Undo belongs to the Filters editor; rotating happens on the main review, and Undo is still offered on return.
        compose.closeReviewEditor()
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        compose.onNode(hasText(app.getString(R.string.tools_organizer_rotate_all))).performClick()
        val turned = rotateQuad(outline, clockwise = true)
        compose.waitUntil(10_000) { quads[key] == turned }
        compose.waitForIdle()
        assertEquals("the outline turned with the photo", turned, quads[key])
        compose.openReviewEditor()
        // Undo is still offered for the filter, and what it writes back fits the turned photo.
        compose.waitUntil(5_000) { chipShown() }
        tapChip()
        assertNull("the filter change is taken back", filters[key])
        assertEquals("the outline stays turned", turned, quads[key])
    }

    @Test
    fun aSingleRotateIsNotAnUndoStepAndUndoStillTakesBackTheFilter() {
        show()
        pickFilterTile(1)
        assertTrue(chipShown())
        compose.closeReviewEditor()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNode(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_ROTATE_TAG)).performClick()
        val turned = rotateQuad(outline, clockwise = true)
        compose.waitUntil(10_000) { quads[key] == turned }
        compose.waitForIdle()
        // Undo no longer goes away after five seconds (it is a button in the top bar, not a pill over the page).
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        compose.openReviewEditor()
        assertNotNull("the filter itself stays", filters[key])
        assertTrue(chipShown())
        tapChip()
        assertNull("one Undo takes back the filter, not the turn", filters[key])
        assertEquals("the outline stays turned", turned, quads[key])
        assertFalse("nothing further to undo: the turn is not a step", chipShown())
    }

    @Test
    fun aChangeTheAppMakesByItselfIsNoUndoStepButTheNextUserChangeIs() {
        show()
        compose.runOnIdle {
            autoChanged += key
            filters[key] = PageFilter.WHITEBOARD
        }
        compose.waitForIdle()
        assertFalse(chipShown())
        assertEquals(setOf<String>(), autoChanged)
        pickFilterTile(2)
        assertTrue(chipShown())
        tapChip()
        assertEquals("Undo goes back to the automatic look, not past it", PageFilter.WHITEBOARD, filters[key])
    }

    @Test
    fun oneUndoTakesBackTheLatestBurstOnlyAndRedoBringsItBack() {
        show()
        pickFilterTile(1)
        val firstLook = filters[key]
        // Four seconds on: long past a burst.
        compose.mainClock.advanceTimeBy(4_000)
        assertTrue(chipShown())
        assertFalse("nothing to redo yet", compose.reviewBarButtonEnabled(REVIEW_REDO_TAG))
        pickFilterTile(2)
        compose.mainClock.advanceTimeBy(REVIEW_UNDO_BURST_MS / 3)
        pickFilterTile(3)
        val lastLook = filters[key]
        // The second and third picks are one burst; the first is not part of it.
        tapChip()
        assertEquals(firstLook, filters[key])
        // Redo brings the burst back; a second Undo and then another go all the way to the page as it came.
        compose.onNode(hasTestTag(REVIEW_REDO_TAG)).performClick()
        compose.waitForIdle()
        assertEquals(lastLook, filters[key])
        tapChip()
        tapChip()
        assertNull(filters[key])
        assertFalse(chipShown())
    }

    @Test
    fun undoAndRedoAre48dpButtonsInTheTopBarAndNoPillCoversThePage() {
        show()
        pickFilterTile(1)
        val page = compose.onNode(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG)).getUnclippedBoundsInRoot()
        listOf(REVIEW_UNDO_TAG, REVIEW_REDO_TAG).forEach { tag ->
            val b = compose.onNode(hasTestTag(tag)).getUnclippedBoundsInRoot()
            assertEquals("$tag width", 48f, (b.right - b.left).value, 0.5f)
            assertEquals("$tag height", 48f, (b.bottom - b.top).value, 0.5f)
            assertTrue("$tag is in the top bar, above the page", b.bottom <= page.top + 1.dp)
        }
    }
}
