package com.example.scanpro.feature.settings

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import java.io.File
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.data.BackupOutcome
import com.example.scanpro.data.UnfinishedImports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U20 (2026-12-17): the real Backup page on a 360 x 640 dp phone. Every card has a heading; Restore is in plain words;
 * half-finished imports show their size, and Delete asks first: nothing is deleted until the user confirms (O15).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class BackupPageLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var deletes = 0
    private val snackbar = SnackbarHostState()

    private fun show(leftovers: UnfinishedImports?, documents: Int = 3, toolResults: Int = 0) {
        compose.setContent {
            ScanProTheme {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    BackupPage(
                        busy = false, lastBackupAt = 0L, documentCount = documents, toolResultCount = toolResults, snackbarHostState = snackbar,
                        onBackupAll = { _, _ -> }, onRestoreBackup = { _, _ -> }, onRecoverLibrary = {},
                        unfinishedImports = leftovers, onDeleteUnfinishedImports = { deletes++ },
                        notifications = NotificationSettings(canPost = true)
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun everyCardHasAHeading() {
        show(null)
        val headings = listOf(
            R.string.settings_ux3_group_backup_restore, R.string.settings_ux3_group_automatic,
            R.string.settings_ux3_group_reminder, R.string.settings_group_advanced
        )
        headings.forEach { compose.onNodeWithText(context.getString(it)).performScrollTo() }
        assertEquals(headings.size, compose.onAllNodesWithTag(SETTINGS_GROUP_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText(context.getString(R.string.settings_ux3_restore_subtitle)).performScrollTo()
        // No leftovers, no row.
        assertTrue(compose.onAllNodesWithTag(SETTINGS_ROW_TEXT_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText(context.getString(R.string.settings_ux3_leftovers_title)).assertDoesNotExistCompat()
    }

    @Test fun leftoversShowTheirSizeAndDeleteAsksFirst() {
        show(UnfinishedImports(count = 2, bytes = 12_000_000L))
        val size = formatBytes(context, 12_000_000L)
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.settings_ux3_leftovers_summary, 2, 2, size)).performScrollTo()
        // For a person to look at: build/screenshots/settings_backup_leftovers.png.
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        File(File("build/screenshots").apply { mkdirs() }, "settings_backup_leftovers.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText(context.getString(R.string.settings_ux3_leftovers_delete)).performScrollTo().performClick()
        compose.waitForIdle()
        // The dialog is open and nothing has been deleted yet.
        compose.onNode(isDialog()).fetchSemanticsNode()
        assertEquals(0, deletes)
        compose.onNodeWithText(context.getString(R.string.settings_ux3_leftovers_confirm_body, size)).fetchSemanticsNode()
        // Cancel deletes nothing.
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        assertEquals(0, deletes)
        // Delete, then Delete in the dialog: once.
        compose.onNodeWithText(context.getString(R.string.settings_ux3_leftovers_delete)).performScrollTo().performClick()
        compose.waitForIdle()
        val buttons = compose.onAllNodesWithText(context.getString(R.string.settings_ux3_leftovers_delete))
        buttons[buttons.fetchSemanticsNodes().size - 1].performClick()
        compose.waitForIdle()
        assertEquals(1, deletes)
    }

    @Test fun filesMadeWithToolsAloneCanBeBackedUp() {
        show(null, documents = 0, toolResults = 2)
        compose.onNodeWithText(context.getString(R.string.settings_backup_all)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(isDialog()).fetchSemanticsNode()
        assertEquals(null, snackbar.currentSnackbarData)
    }

    @Test fun nothingAtAllIsRefusedWithoutBlamingTools() {
        show(null, documents = 0)
        compose.onNodeWithText(context.getString(R.string.settings_backup_all)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals("There is nothing to back up yet.", snackbar.currentSnackbarData?.visuals?.message)
    }

    @Test fun theDoneMessageNamesToolResultsOnTheirOwn() {
        val res = context.resources
        assertEquals("Backed up 2 files made with the tools", backupDoneMessage(res, BackupOutcome(written = 0, skipped = 0, toolResults = 2)))
        assertEquals("Backed up 1 document 2 files made with the tools too.", backupDoneMessage(res, BackupOutcome(written = 1, skipped = 0, toolResults = 2)))
    }

    @Test fun theDoneMessageTellsLeftOutPhotosTooLargeAndDamagedApart() {
        val res = context.resources
        assertEquals("Backed up 3 documents", backupDoneMessage(res, BackupOutcome(written = 3, skipped = 0)))
        assertEquals(
            "Backed up 3 documents 1 document was backed up without its original photos, which made it too large.",
            backupDoneMessage(res, BackupOutcome(written = 3, skipped = 0, withoutOriginals = 1))
        )
        assertEquals(
            "Backed up 3 documents 1 item is too large for a backup and was left out (Atlas).",
            backupDoneMessage(res, BackupOutcome(written = 3, skipped = 1, tooLarge = listOf("Atlas")))
        )
        assertEquals(
            "Backed up 3 documents 4 items are too large for a backup and were left out (A, B, C, …). " +
                "1 document could not be backed up: its pages are missing or damaged.",
            backupDoneMessage(res, BackupOutcome(written = 3, skipped = 5, tooLarge = listOf("A", "B", "C", "D")))
        )
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()
}
