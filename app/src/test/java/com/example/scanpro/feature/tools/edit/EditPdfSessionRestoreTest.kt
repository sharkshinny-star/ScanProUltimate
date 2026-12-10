package com.example.scanpro.feature.tools.edit

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** R222: a session that cannot be brought back says so, and one from a protected PDF is never continued without its password. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditPdfSessionRestoreTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun folder() = File(context.cacheDir, "pdfedit_session_test_${System.nanoTime()}").also { it.mkdirs() }

    @Test
    fun aSweptSessionFolderIsReportedNotSilentlyDropped() {
        val dir = folder().also { it.deleteRecursively() }
        val vm = EditPdfSessionViewModel(context, SavedStateHandle(mapOf(EditPdfSessionViewModel.KEY_DIR to dir.path)))
        assertNull(vm.state.value)
        assertEquals(R.string.edit_session_lost_swept, vm.notice.value)
    }

    @Test
    fun aSessionFromAProtectedPdfIsNotContinuedAfterProcessDeath() {
        val dir = folder()
        val handle = SavedStateHandle(mapOf(EditPdfSessionViewModel.KEY_DIR to dir.path, EditPdfSessionViewModel.KEY_LOCKED to true))
        val vm = EditPdfSessionViewModel(context, handle)
        assertNull(vm.state.value)
        assertEquals(R.string.edit_session_lost_locked, vm.notice.value)
        assertNull(handle.get<String>(EditPdfSessionViewModel.KEY_DIR))
    }
}
