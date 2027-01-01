package com.example.scanpro.core.operations

import android.os.Looper
import androidx.compose.material3.SnackbarDuration
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.ui.snackbarDurationFor
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** e2e-ux-3: a failed operation's message is marked as an error and stays up as long as an undoable one. */
class OperationRunnerTest : RepositoryTestBase() {
    private fun runner(): OperationRunner {
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return OperationRunner(context, DocumentLibrary(repository, scope), scope, AppNotifications(context, SettingsStore(context)))
    }

    private fun awaitMessage(runner: OperationRunner): UiMessage {
        val deadline = System.currentTimeMillis() + 30_000
        while (runner.message.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val message = runner.message.value
        assertNotNull(message)
        return message!!
    }

    @Test fun aFailureIsMarkedAsAnError() {
        val runner = runner()
        runner.run(null, "Saved") { throw IOException("disk full") }
        val message = awaitMessage(runner)
        assertTrue(message.isError)
        assertEquals(SnackbarDuration.Long, snackbarDurationFor(message))
    }

    @Test fun aSuccessIsNotAnError() {
        val runner = runner()
        runner.run(null, "Saved") { }
        val message = awaitMessage(runner)
        assertEquals("Saved", message.text)
        assertFalse(message.isError)
        assertEquals(SnackbarDuration.Short, snackbarDurationFor(message))
    }

    /** F973: a turned page shows no "Working on your document" and blocks nothing, but a failure is still said. */
    @Test fun aQuickEditIsNeverBusyAndStillSaysThatItFailed() {
        val runner = runner()
        val seen = java.util.Collections.synchronizedList(mutableListOf<Boolean>())
        var undone = false
        runner.runQuick({ undone = true }) { seen += runner.busy.value; throw IOException("disk full") }
        assertFalse(runner.busy.value)
        assertTrue(awaitMessage(runner).isError)
        assertEquals(listOf(false), seen.toList())
        assertTrue(undone)
    }

    @Test fun durationFollowsActionAndError() {
        assertEquals(SnackbarDuration.Short, snackbarDurationFor(UiMessage("File restored")))
        assertEquals(SnackbarDuration.Long, snackbarDurationFor(UiMessage("Page removed", actionLabel = "Undo")))
        assertEquals(SnackbarDuration.Long, snackbarDurationFor(UiMessage("Not enough space", isError = true)))
    }
}
