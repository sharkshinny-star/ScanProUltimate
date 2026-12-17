package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.SplitMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * U30 (W3-D): "Keep using the app" shrinks the running tool's card to the task banner. It is still the one and only job
 * (a second request is refused, minimised or not), the banner's Stop stops it, and when it ends away from the Tools
 * screen a "... ready - Open" message says so.
 */
class KeepUsingTheAppTest : RepositoryTestBase() {
    private lateinit var operations: OperationRunner

    private fun viewModel(): PdfToolsViewModel {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications)
        return PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, operations, notifications)
    }

    private fun pdf(pages: Int = 3): Uri {
        val file = File(context.cacheDir, "keep_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 60_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what", done())
    }

    @Test fun aSecondToolWhileOneRunsIsRefused_andStaysRefusedWhenMinimised() {
        val vm = viewModel()
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        assertNotNull("the first job is running", vm.progress.value)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        assertEquals(context.getString(com.example.scanpro.R.string.msg_tools_still_working), vm.message.value)
        vm.clearMessage()

        vm.keepUsingTheApp()
        assertTrue(vm.minimised.value)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        assertEquals("still one at a time while minimised", context.getString(com.example.scanpro.R.string.msg_tools_still_working), vm.message.value)
        waitFor("the one job to end") { vm.progress.value == null }
        assertNotNull("only the first job's result exists", vm.result.value)
    }

    @Test fun minimisingShowsTheBannerEverywhereAndItEndsWithTheJob() {
        val vm = viewModel()
        assertNull(operations.backgroundTool.value)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        vm.keepUsingTheApp()
        assertNotNull("the banner's words and Stop are published for the tabs", operations.backgroundTool.value)
        waitFor("the job to end") { vm.progress.value == null }
        assertFalse(vm.minimised.value)
        assertNull("the banner goes with the job", operations.backgroundTool.value)
    }

    @Test fun keepUsingDoesNothingWhenNothingRuns() {
        val vm = viewModel()
        vm.keepUsingTheApp()
        assertFalse(vm.minimised.value)
        assertNull(operations.backgroundTool.value)
    }

    @Test fun aBackgroundJobThatEndsAwayFromToolsSaysReadyWithOpen_andOpenAsksForTheToolsTab() {
        val vm = viewModel()
        vm.toolsScreenShown(false)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        vm.keepUsingTheApp()
        waitFor("the job to end") { vm.progress.value == null }
        val message = operations.message.value
        assertNotNull("a message says the file is ready", message)
        assertTrue("it names the file and says ready: ${message!!.text}", message.text.endsWith(" ready"))
        assertEquals("Open", message.actionLabel)
        assertFalse(operations.openToolsRequest.value)
        message.onAction!!.invoke()
        assertTrue("Open asks the shell for the Tools tab", operations.openToolsRequest.value)
        assertNotNull("the result waits there", vm.result.value)
    }

    @Test fun aBackgroundJobThatEndsWhileToolsIsOnScreenNeedsNoMessage() {
        val vm = viewModel()
        vm.toolsScreenShown(true)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        vm.keepUsingTheApp()
        waitFor("the job to end") { vm.progress.value == null }
        assertNull(operations.message.value)
        assertNotNull(vm.result.value)
    }

    @Test fun aJobThatWasNeverMinimisedMakesNoMessageEither() {
        val vm = viewModel()
        vm.toolsScreenShown(false)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        waitFor("the job to end") { vm.progress.value == null }
        assertNull(operations.message.value)
    }

    @Test fun stopOnTheBannerCancelsTheJobAndSaysSo() {
        val vm = viewModel()
        vm.toolsScreenShown(false)
        vm.split(pdf(30), SplitMode.SINGLE_PAGES, "", 1)
        vm.keepUsingTheApp()
        operations.backgroundTool.value!!.stop()
        waitFor("the job to stop") { vm.progress.value == null }
        assertNull(vm.result.value)
        assertEquals(context.getString(com.example.scanpro.R.string.msg_tools_operation_cancelled), operations.message.value?.text)
        assertNull(operations.backgroundTool.value)
        assertFalse(vm.minimised.value)
    }

    /** What clearing the view model does (the Tools entry popped, or the app closed): its scope is cancelled, then onCleared runs. */
    private fun clearViewModel(vm: PdfToolsViewModel, scopeFirst: Boolean = true) {
        val onCleared = PdfToolsViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }
        if (scopeFirst) vm.viewModelScope.cancel()
        onCleared.invoke(vm)
        vm.viewModelScope.cancel()
    }

    // R3-M1: the banner used to disappear and the job stop with no word when the view model was cleared.
    @Test fun aBackgroundJobStoppedByClearingTheViewModelSaysSo_onceAndWithANotice() {
        listOf(true, false).forEach { scopeFirst ->
            val vm = viewModel()
            vm.toolsScreenShown(false)
            vm.split(pdf(30), SplitMode.SINGLE_PAGES, "", 1)
            vm.keepUsingTheApp()
            operations.message.value?.let(operations::clearMessage)
            clearViewModel(vm, scopeFirst)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(300)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "scopeFirst=$scopeFirst",
                context.getString(com.example.scanpro.R.string.r3_tool_stopped_in_background), operations.message.value?.text
            )
            assertNull(operations.backgroundTool.value)
        }
    }

    @Test fun aJobThatWasNotMinimisedIsNotAnnouncedWhenTheViewModelGoes() {
        val vm = viewModel()
        vm.split(pdf(30), SplitMode.SINGLE_PAGES, "", 1)
        operations.message.value?.let(operations::clearMessage)
        clearViewModel(vm)
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(200)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(operations.message.value)
    }
}
