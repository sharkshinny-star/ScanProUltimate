package com.example.scanpro.feature.tools

import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.model.OcrScript
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * oem-background-2: a tool that ended together with the whole app (Android's "Active apps > Stop", a battery manager, a
 * crash) used to leave no word at all. The next start says so once; a run that ended any other way leaves nothing behind.
 */
class ToolRunMarkerTest : RepositoryTestBase() {
    private val folder get() = File(context.noBackupFilesDir, ToolRunMarker.FOLDER)
    private fun markers(): List<String> = folder.listFiles().orEmpty().map { it.readText() }

    private fun viewModel(): PdfToolsViewModel {
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        val operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications)
        return PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, operations, notifications)
    }

    private fun picture(): Uri {
        val file = File(context.cacheDir, "marker_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 60_000
        while (!done() && System.currentTimeMillis() < deadline) {
            idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what", done())
    }

    /** Starts a tool and returns once it is held in the middle of its work, where its marker must be on disk. */
    private fun heldTool(): Pair<PdfToolsViewModel, CompletableDeferred<Unit>> {
        val gate = CompletableDeferred<Unit>()
        ocr.gate = gate
        val vm = viewModel()
        vm.imageToText(picture(), OcrScript.LATIN)
        waitFor("the tool to be at work") { ocr.started.isCompleted }
        assertEquals(listOf(context.getString(R.string.tools_progress_img2text)), markers())
        return vm to gate
    }

    @Test fun aRunOfAnEarlierProcessIsReportedOnce_aRunOfThisOneNever() {
        val before = ToolRunMarker(folder, "before")
        before.begin("Compressing PDF…")
        assertNull("still running in its own process", before.recover())
        val now = ToolRunMarker(folder, "now")
        assertEquals("Compressing PDF…", now.recover())
        assertNull("said once", now.recover())
    }

    @Test fun endClearsOnlyItsOwnRun() {
        val before = ToolRunMarker(folder, "before")
        val first = before.begin("Splitting PDF…")
        before.begin("Reading text…")
        before.end(first)
        assertEquals("Reading text…", ToolRunMarker(folder, "now").recover())
    }

    @Test fun aFolderThatCannotBeWrittenStopsNoTool() {
        val blocked = File(context.cacheDir, "not_a_folder").apply { writeText("x") }
        val marker = ToolRunMarker(blocked, "before")
        marker.end(marker.begin("Splitting PDF…"))
        assertNull(ToolRunMarker(blocked, "now").recover())
    }

    @Test fun theNextStartSaysWhichToolDidNotFinish_onceAndRunsNothing() {
        ToolRunMarker(folder, "before").begin("Compressing PDF…")
        val vm = viewModel()
        waitFor("the message") { vm.message.value != null }
        assertEquals(context.getString(R.string.r3_tool_ended_with_app, "Compressing PDF"), vm.message.value)
        assertNull("nothing is started again by itself", vm.progress.value)
        assertNull(vm.currentJob.value)
        assertEquals(emptyList<String>(), markers())

        val again = viewModel()
        repeat(10) { idle(); Thread.sleep(20) }
        assertNull("said once", again.message.value)
    }

    @Test fun aFinishedToolLeavesNoMarker() {
        val (vm, gate) = heldTool()
        gate.complete(Unit)
        waitFor("the tool to end") { vm.progress.value == null }
        assertNotNull(vm.failure.value, vm.result.value)
        assertEquals(emptyList<String>(), markers())
    }

    @Test fun aFailedToolLeavesNoMarker() {
        ocr.failing = true
        val (vm, gate) = heldTool()
        gate.complete(Unit)
        waitFor("the tool to end") { vm.progress.value == null }
        assertNotNull(vm.failure.value)
        assertEquals(emptyList<String>(), markers())
    }

    @Test fun aCancelledToolLeavesNoMarker() {
        val (vm, _) = heldTool()
        vm.cancel()
        waitFor("the tool to end") { vm.progress.value == null }
        assertEquals(context.getString(R.string.msg_tools_operation_cancelled), vm.message.value)
        assertEquals(emptyList<String>(), markers())
    }
}
