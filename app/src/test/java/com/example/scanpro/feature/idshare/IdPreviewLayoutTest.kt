package com.example.scanpro.feature.idshare

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Shared body of the UI-3 checks: the preview and the share options at 360 x 640, text at 100 % and 200 %. */
internal abstract class IdPreviewLayoutChecks {
    @get:Rule
    val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var count = 2
    private val sides get() = List(count) { i ->
        Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).apply { eraseColor(if (i == 0) Color.RED else Color.BLUE) }.asImageBitmap()
    }

    @Composable
    private fun Screen(state: IdPreviewState, share: Boolean, fontScale: Float) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                IdPreviewContent(sides, state, share, context.getString(if (share) R.string.id_preview_share else R.string.id_preview_save), {}, {})
            }
        }
    }

    protected fun checkPreview(fontScale: Float) {
        val state = IdPreviewState()
        rule.setContent { Screen(state, share = false, fontScale = fontScale) }
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(640f, root.height.value, 1f)
        // The pages keep their fixed height; the Save button stays on screen, full width and at least 48 dp tall.
        val pages = rule.onNodeWithTag("idPreviewPages").getUnclippedBoundsInRoot()
        assertEquals(300f, pages.height.value, 0.5f)
        val confirm = rule.onNodeWithTag("idPreviewConfirm").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(confirm.bottom <= root.bottom + 0.5.dp && confirm.height >= 48.dp && confirm.width >= 300.dp)
        rule.onNodeWithTag("idPreviewTitle").assertIsDisplayed()
        // The page is A4 and fits the width; the card's two sides start side by side, front left, together as wide as fits.
        val page = rule.onNodeWithTag("idPreviewPage0").getUnclippedBoundsInRoot()
        assertEquals(297f / 210f, page.height.value / page.width.value, 0.01f)
        val side = rule.onNodeWithTag("idPreviewSide0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val back = rule.onNodeWithTag("idPreviewSide1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(IdShare.Layout.SIDE_BY_SIDE, state.sheet.layout)
        assertEquals(IdShare.sideSizeMm(856f / 540, state.sheet, 2).first / 210f, side.width.value / page.width.value, 0.01f)
        assertEquals(side.width.value, back.width.value, 0.5f)
        assertEquals(side.top.value, back.top.value, 0.5f)
        assertTrue(side.right < back.left && back.right <= page.right)
        // Two copies: the same pair again below, on the same page; the switch is a whole 48 dp row.
        val copies = rule.onNodeWithTag("idPreviewCopies").performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("copies row $copies", copies.height >= 48.dp && copies.right <= 360.dp + 0.5.dp)
        rule.onNodeWithTag("idPreviewCopies").performClick()
        rule.waitForIdle()
        val pageNow = rule.onNodeWithTag("idPreviewPage0").performScrollTo().getUnclippedBoundsInRoot()
        val below = rule.onNodeWithTag("idPreviewSide1_copy1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(back.left.value, below.left.value, 0.5f)
        assertEquals(back.width.value, below.width.value, 0.5f)
        assertTrue(below.top - pageNow.top > page.height / 2 && below.bottom <= pageNow.bottom)
        rule.onNodeWithTag("idPreviewCopies").performScrollTo().performClick()
        rule.onNodeWithTag("idPreviewPage0").performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag("idPreviewSide1_copy1", useUnmergedTree = true).assertDoesNotExist()
        // Dragging a side moves it on the page model that the saved page is drawn from.
        rule.onNodeWithTag("idPreviewPage0").performTouchInput {
            val start = Offset((side.left - page.left + side.width / 2).toPx(), (side.top - page.top + side.height / 2).toPx())
            swipe(start, start + Offset(40f, 60f), 300)
        }
        rule.waitForIdle()
        assertTrue(state.sheet.moved.containsKey(0))
        // Front above back, as before; the copies switch belongs to side by side only.
        rule.onNodeWithText(context.getString(R.string.id_preview_front_above_back)).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(IdShare.Layout.ONE_PAGE, state.sheet.layout)
        rule.onNodeWithTag("idPreviewCopies").assertDoesNotExist()
        // Separate pages: two A4 pages side by side, both inside the screen width.
        rule.onNodeWithText(context.getString(R.string.id_preview_separate)).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(IdShare.Layout.SEPARATE, state.sheet.layout)
        val second = rule.onNodeWithTag("idPreviewPage1").getUnclippedBoundsInRoot()
        assertTrue(second.right <= root.right + 0.5.dp)
        rule.onNodeWithText(context.getString(R.string.id_preview_fill)).performScrollTo().performClick()
        assertEquals(IdShare.Size.FILL, state.sheet.size)
    }

    /** One side (ID card or passport page): no layout choice, a real-size passport page is 125 mm wide on the A4 page. */
    protected fun checkSingleSide(fontScale: Float, passport: Boolean) {
        count = 1
        val state = IdPreviewState(sides = 1, passport = passport)
        rule.setContent { Screen(state, share = false, fontScale = fontScale) }
        assertEquals(640f, rule.onRoot().getUnclippedBoundsInRoot().height.value, 1f)
        rule.onNodeWithTag("idPreviewLayout").assertDoesNotExist()
        rule.onNodeWithTag("idPreviewCopies").assertDoesNotExist()
        rule.onNodeWithTag("idPreviewConfirm").assertIsDisplayed()
        val page = rule.onNodeWithTag("idPreviewPage0").getUnclippedBoundsInRoot()
        val side = rule.onNodeWithTag("idPreviewSide0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals((if (passport) 125f else 85.6f) / 210f, side.width.value / page.width.value, 0.01f)
    }

    /** A passport's two pages keep the layouts they had: one page or separate, real size 125 mm, no side by side. */
    protected fun checkPassportPages(fontScale: Float) {
        val state = IdPreviewState(sides = 2, passport = true)
        rule.setContent { Screen(state, share = false, fontScale = fontScale) }
        assertEquals(IdShare.Layout.SEPARATE, state.sheet.layout)
        assertEquals(IdShare.Size.REAL, state.sheet.size)
        rule.onNodeWithText(context.getString(R.string.id_preview_side_by_side)).assertDoesNotExist()
        rule.onNodeWithTag("idPreviewCopies").assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.id_preview_one_page)).performScrollTo().assertIsDisplayed()
    }

    protected fun checkShareOptions(fontScale: Float) {
        val state = IdPreviewState()
        rule.setContent { Screen(state, share = true, fontScale = fontScale) }
        listOf("idShareHide", "idShareWatermark", "idShareStrip").forEach { tag ->
            val row = rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag is ${row.height}", row.height >= 48.dp && row.right <= 360.dp)
        }
        rule.onNodeWithTag("idShareHide").performScrollTo().performClick()
        rule.onNodeWithTag("idShareWatermark").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(state.hideNumbers && state.watermark)
        rule.onNodeWithTag("idSharePurpose").performScrollTo().assertIsDisplayed()
        // A tap on a side adds a box there; a second tap on it removes it.
        val page = rule.onNodeWithTag("idPreviewPage0").performScrollTo().getUnclippedBoundsInRoot()
        val side = rule.onNodeWithTag("idPreviewSide0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val at = Offset((side.left - page.left + side.width / 2).value, (side.top - page.top + side.height / 2).value)
        rule.onNodeWithTag("idPreviewPage0").performTouchInput { click(Offset(at.x * density, at.y * density)) }
        rule.waitForIdle()
        assertEquals(1, state.masks[0].size)
        rule.onNodeWithTag("idMask0_0", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("idPreviewPage0").performTouchInput { click(Offset(at.x * density, at.y * density)) }
        rule.waitForIdle()
        assertEquals(0, state.masks[0].size)
        val confirm = rule.onNodeWithTag("idPreviewConfirm").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(confirm.bottom <= 640.dp)
    }

    /**
     * Review M2: a failed look for numbers fails closed. The notice shows with Retry and "Share with numbers visible",
     * both inside the screen and at least 48 dp tall; Share stays off until a box is added by hand or sharing the numbers
     * visible is chosen; Retry looks again.
     */
    protected fun checkFindFailed(fontScale: Float) {
        val state = IdPreviewState().apply { hideNumbers = true }
        runBlocking { state.findNumbers(2) { throw IllegalStateException("model downloading") } }
        assertTrue(state.findFailed)
        assertEquals(false, state.finding)
        assertFalse(state.canConfirm)
        rule.setContent { Screen(state, share = true, fontScale = fontScale) }
        rule.onNodeWithTag("idShareBoxes").assertDoesNotExist()
        val notice = rule.onNodeWithTag("idShareFindFailed").performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("notice is ${notice.width} wide", notice.right <= 360.dp + 0.5.dp)
        listOf("idShareRetryFind", "idShareUnhidden").forEach { tag ->
            val button = rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag is ${button.height}", button.height >= 48.dp && button.right <= 360.dp + 0.5.dp && button.height < 200.dp)
        }
        rule.onNodeWithTag("idPreviewConfirm").assertIsNotEnabled()
        // A box added by hand is enough to share.
        state.toggleMask(0, 0.5f, 0.5f)
        rule.waitForIdle()
        rule.onNodeWithTag("idPreviewConfirm").assertIsEnabled()
        state.toggleMask(0, 0.5f, 0.5f)
        rule.waitForIdle()
        rule.onNodeWithTag("idPreviewConfirm").assertIsNotEnabled()
        // Or the explicit choice to share the numbers visible.
        rule.onNodeWithTag("idShareUnhidden").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(state.shareUnhiddenConfirmed)
        rule.onNodeWithTag("idPreviewConfirm").assertIsEnabled()
        // Retry clears the failure and asks for a new look.
        rule.onNodeWithTag("idShareRetryFind").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(state.findFailed)
        assertNull(state.finding)
        assertEquals(1, state.findAttempt)
    }

    /** Review M2: turning the switch off mid-look cancels it without storing "0 boxes"; turning it on looks again. */
    protected fun checkFindCancelled() {
        val state = IdPreviewState().apply { hideNumbers = true }
        runBlocking {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    state.findNumbers(2) { awaitCancellation() }
                } catch (_: CancellationException) {
                }
            }
            assertEquals(true, state.finding)
            job.cancel()
            job.join()
        }
        assertNull(state.finding)
        assertFalse(state.findFailed)
        runBlocking { state.findNumbers(2) { emptyList() } }
        assertEquals(false, state.finding)
        assertTrue(state.canConfirm)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
internal class IdPreviewLayoutTest : IdPreviewLayoutChecks() {
    @Test fun previewAtNormalText() = checkPreview(1f)
    @Test fun previewAtDoubleText() = checkPreview(2f)
    @Test fun shareOptionsAtNormalText() = checkShareOptions(1f)
    @Test fun shareOptionsAtDoubleText() = checkShareOptions(2f)
    @Test fun oneSideCardAtNormalAndDoubleText() { checkSingleSide(1f, false) }
    @Test fun findFailedAtNormalText() = checkFindFailed(1f)
    @Test fun findFailedAtDoubleText() = checkFindFailed(2f)
    @Test fun findCancelledLooksAgain() = checkFindCancelled()
    @Test fun passportPagesKeepTheirLayouts() = checkPassportPages(1f)

    /** The share sheet of a saved front and back starts side by side; the layout last shared is remembered, the copies are not. */
    @Test fun theLastSharedLayoutIsRemembered() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertNull(IdSharePrefs.sheet(app))
        assertEquals(IdShare.Layout.SIDE_BY_SIDE, IdPreviewState(sides = 2, initialSheet = IdSharePrefs.sheet(app)).sheet.layout)
        IdSharePrefs.saveSheet(app, IdShare.Sheet(IdShare.Layout.ONE_PAGE, IdShare.Size.REAL, copies = 2))
        assertEquals(IdShare.Sheet(IdShare.Layout.ONE_PAGE, IdShare.Size.REAL), IdSharePrefs.sheet(app))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
internal class IdPreviewTamilLayoutTest : IdPreviewLayoutChecks() {
    @Test fun previewAtNormalText() = checkPreview(1f)
    @Test fun previewAtDoubleText() = checkPreview(2f)
    @Test fun shareOptionsAtNormalText() = checkShareOptions(1f)
    @Test fun shareOptionsAtDoubleText() = checkShareOptions(2f)
    @Test fun passportPageAtDoubleText() { checkSingleSide(2f, true) }
    @Test fun findFailedAtNormalText() = checkFindFailed(1f)
    @Test fun findFailedAtDoubleText() = checkFindFailed(2f)
}
