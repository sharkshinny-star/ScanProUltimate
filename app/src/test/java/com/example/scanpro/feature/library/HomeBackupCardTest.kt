package com.example.scanpro.feature.library

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U23 (UX round 3, W2-H): "Your scans live only on this phone" appears once, from the third document, while no backup
 * has been set up; Set up and Not now both end it for good, and so does a backup that already exists.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class HomeBackupCardTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun overview(count: Int) = LibraryOverview(
        recent = (1..count).map {
            DocumentSummary(id = "d$it", title = "Document $it", createdAt = 1000L, updatedAt = 2000L + it, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1024L)
        },
        documentCount = count, favoriteCount = 0, folders = emptyList(), revision = 1L
    )

    private var setUps = 0
    private var lastBackupAt by mutableStateOf<Long?>(0L)

    private fun show(count: Int, fontScale: Float = 1f) = compose.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreenForTest(overview(count), homeBackupCard = rememberHomeBackupCard(count, lastBackupAt, onSetUp = { setUps++ }))
            }
        }
    }

    private fun cardShown() = compose.onAllNodes(hasTestTag("home-backup-card")).fetchSemanticsNodes().isNotEmpty()

    private fun scrollToCard() {
        compose.waitForIdle()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("home-backup-card"))
    }

    @Test fun theRuleIsThreeDocumentsNoBackupAndNotFinished() {
        assertFalse(backupCardDue(documentCount = 2, backupSetUp = false, finished = false))
        assertTrue(backupCardDue(documentCount = 3, backupSetUp = false, finished = false))
        assertTrue(backupCardDue(documentCount = 40, backupSetUp = false, finished = false))
        assertFalse("a backup exists", backupCardDue(3, backupSetUp = true, finished = false))
        assertFalse("closed or used before", backupCardDue(3, backupSetUp = false, finished = true))
    }

    @Test fun notShownBeforeTheThirdDocument() {
        show(2)
        compose.waitForIdle()
        assertFalse(cardShown())
    }

    @Test fun shownAtTheThirdDocumentAndNotNowEndsItForGood() {
        show(3)
        scrollToCard()
        compose.onNodeWithTag("home-backup-card").assertExists()
        compose.onNodeWithTag("home-backup-not-now").assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
        assertFalse(cardShown())
        assertTrue("remembered for good", HomeBackupNudge.finished(app))
        assertEquals(0, setUps)
    }

    @Test fun neverShownAgainAfterNotNowOnALaterVisit() {
        HomeBackupNudge.finish(app)
        show(10)
        compose.waitForIdle()
        assertFalse(cardShown())
    }

    @Test fun setUpOpensBackupSettingsAndEndsItForGood() {
        show(3)
        scrollToCard()
        compose.onNodeWithTag("home-backup-set-up").assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
        assertEquals(1, setUps)
        assertFalse(cardShown())
        assertTrue(HomeBackupNudge.finished(app))
    }

    @Test fun nothingShowsWhileTheLastBackupIsStillUnknownThenTheCardAppearsForSomeoneWhoNeverBackedUp() {
        lastBackupAt = null
        show(5)
        compose.waitForIdle()
        assertFalse("H1: not before the setting has been read", cardShown())
        assertFalse("and nothing is decided yet", HomeBackupNudge.finished(app))
        lastBackupAt = 0L
        compose.waitForIdle()
        scrollToCard()
        assertTrue(cardShown())
    }

    @Test fun anExistingBackupReadLateNeverFlashesTheCard() {
        lastBackupAt = null
        show(5)
        compose.waitForIdle()
        lastBackupAt = 1_700_000_000_000L
        compose.waitForIdle()
        assertFalse(cardShown())
        assertTrue(HomeBackupNudge.finished(app))
    }

    @Test fun anExistingBackupKeepsItAwayAndEndsItForGood() {
        lastBackupAt = 1_700_000_000_000L
        show(5)
        compose.waitForIdle()
        assertFalse(cardShown())
        assertTrue("a backup counts as set up: never again, even if it is turned off later", HomeBackupNudge.finished(app))
    }

    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun theCardAndItsButtonsFitAt360dpWithDoubleText() {
        show(3, fontScale = 2f)
        scrollToCard()
        for (tag in listOf("home-backup-card", "home-backup-set-up", "home-backup-not-now")) {
            val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag inside the window width: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
        compose.onNodeWithTag("home-backup-set-up").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home-backup-not-now").assertHeightIsAtLeast(48.dp)
        save("home-backup-card-2x")
    }

    @Test fun render() {
        show(3)
        scrollToCard()
        save("home-backup-card")
    }

    private fun save(name: String) {
        val dir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
