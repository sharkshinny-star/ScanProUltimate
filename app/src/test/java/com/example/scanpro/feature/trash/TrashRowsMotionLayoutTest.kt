package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real Recycle bin at 360 x 640: when a document is restored the rows below close the gap (they slide with the
 * phone's animations on and jump with "Remove animations" on), every row stays inside the screen and Restore keeps
 * its 48 dp, at the normal and twice the text size.
 */
internal fun ComposeContentTestRule.assertBinRowsCloseUp(fontScale: Float, motion: Boolean) {
    val now = System.currentTimeMillis()
    val all = (1..3).map { i ->
        DocumentSummary(
            id = "d$i", title = "Acme Supplies invoice number $i", createdAt = now, updatedAt = now, pdfPath = "", pageCount = 2,
            coverPath = null, sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000L * i
        )
    }
    var docs by mutableStateOf(all)
    setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale), LocalMotionEnabled provides motion) {
            MaterialTheme {
                TrashScreen(
                    documents = docs, busy = false, snackbarHostState = remember { SnackbarHostState() }, onBack = {},
                    onRestore = { id -> docs = docs.filterNot { it.id == id } }, onDeleteForever = {}, onEmptyTrash = {}
                )
            }
        }
    }
    val dp = density.density
    fun row(id: String) = onNodeWithTag(TRASH_ROW_TAG_PREFIX + id).fetchSemanticsNode().boundsInRoot
    // The rows on screen, top to bottom (the bin sorts them itself; at a large text size not all three fit).
    val shown = all.map { it.id }.filter { onAllNodes(hasTestTag(TRASH_ROW_TAG_PREFIX + it)).fetchSemanticsNodes().isNotEmpty() }.sortedBy { row(it).top }
    assertTrue("at least one row is shown", shown.isNotEmpty())
    shown.forEach { id ->
        val r = row(id)
        assertTrue("row $id is inside the screen: $r", r.left >= 0f && r.right / dp <= 360.01f)
    }
    val top = shown.first()
    // Its own size (the list may cut a row off at the bottom of the screen, which is not the button being small).
    val restore = onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + top).fetchSemanticsNode()
    assertTrue("Restore is a 48 dp target: ${restore.size}", restore.size.width / dp >= 47.5f && restore.size.height / dp >= 47.5f)
    assertTrue("Restore is inside the screen: ${restore.boundsInRoot}", restore.boundsInRoot.right / dp <= 360.01f)
    val place = row(top).top
    onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + top).performClick()
    waitForIdle()
    onNodeWithTag(TRASH_ROW_TAG_PREFIX + top).assertDoesNotExist()
    // The next row has moved up into the place of the restored one.
    val next = all.map { it.id }.filter { it != top && onAllNodes(hasTestTag(TRASH_ROW_TAG_PREFIX + it)).fetchSemanticsNodes().isNotEmpty() }.minBy { row(it).top }
    assertEquals("the next row closes the gap", place, row(next).top, 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TrashRowsMotionLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun rowsCloseUpWithAnimations() = rule.assertBinRowsCloseUp(1f, motion = true)

    @Test fun rowsCloseUpWithAnimationsRemoved() = rule.assertBinRowsCloseUp(1f, motion = false)

    @Test fun rowsCloseUpAtTwiceTheTextSize() = rule.assertBinRowsCloseUp(2f, motion = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class TrashRowsMotionTamilLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun rowsCloseUpInTamil() = rule.assertBinRowsCloseUp(1f, motion = true)

    @Test fun rowsCloseUpInTamilAtTwiceTheTextSize() = rule.assertBinRowsCloseUp(2f, motion = false)
}
