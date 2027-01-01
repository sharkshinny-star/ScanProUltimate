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
import kotlinx.coroutines.async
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

    /** F1016: a turned page shows no "Working on your document" and blocks nothing, but a failure is still said. */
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

    /** F884: the notice went on about the tool that had finished while a translation still waited for its language pack. */
    @Test fun theNoticeNamesWhatStillRuns() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val shown = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        fun notice() = shown.allNotifications.single().extras.run {
            listOf("android.title", "android.text").joinToString(" ") { getCharSequence(it)?.toString().orEmpty() }
        }
        val runner = runner()
        OperationForegroundService.resetForTest()
        OperationForegroundService.inForeground = true
        try {
            kotlinx.coroutines.runBlocking {
                runner.keepAlive("Translating") {
                    assertTrue(notice(), "Translating" in notice())
                    runner.keepAlive("Splitting") { assertTrue(notice(), "Splitting" in notice()) }
                    assertTrue(notice(), "Translating" in notice())
                }
            }
        } finally {
            OperationForegroundService.resetForTest()
        }
    }

    /** F887: text left to be read after an edit is read while nothing else goes on, and never keeps anyone waiting. */
    @Test fun workInAGapIsStoppedByWhatIsAskedFor() = kotlinx.coroutines.runBlocking {
        val runner = runner()
        assertEquals("done", runner.inGap { "done" })

        val begun = kotlinx.coroutines.CompletableDeferred<Unit>()
        var stopped = false
        val gap = async(Dispatchers.Default) {
            runner.inGap<String> {
                begun.complete(Unit)
                try { kotlinx.coroutines.awaitCancellation() } finally { stopped = true }
            }
        }
        begun.await()
        assertFalse("nobody is told", runner.busy.value)
        // An edit asked for meanwhile runs at once; the gap's work gives way to it.
        assertEquals("edited", kotlinx.coroutines.withTimeout(20_000) { runner.perform("Editing") { assertTrue(stopped); "edited" } })
        assertEquals(null, gap.await())
    }

    @Test fun nothingIsDoneInAGapWhileAnOperationRuns() = kotlinx.coroutines.runBlocking {
        val runner = runner()
        var ran = false
        runner.perform("Editing") { assertEquals(null, runner.inGap { ran = true }) }
        assertFalse(ran)
        runner.inGap { ran = true }
        assertTrue(ran)
    }

    /** What goes wrong in the work itself is the caller's to hear of; it is not taken for "try again later". */
    @Test fun aFailureInAGapIsPassedOn() = kotlinx.coroutines.runBlocking {
        val failure = runCatching { runner().inGap<String> { throw IOException("disk full") } }.exceptionOrNull()
        assertTrue("$failure", failure is IOException)
    }

    @Test fun durationFollowsActionAndError() {
        assertEquals(SnackbarDuration.Short, snackbarDurationFor(UiMessage("File restored")))
        assertEquals(SnackbarDuration.Long, snackbarDurationFor(UiMessage("Page removed", actionLabel = "Undo")))
        assertEquals(SnackbarDuration.Long, snackbarDurationFor(UiMessage("Not enough space", isError = true)))
    }
}
