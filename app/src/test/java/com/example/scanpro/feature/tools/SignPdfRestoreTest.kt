package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.example.scanpro.feature.tools.sign.SignUiState
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R94: the Sign PDF session comes back after the system closed the app, except for a file that had a password. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignPdfRestoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun savedSession(): SavedStateHandle {
        val work = File(context.cacheDir, "sign_work_test.pdf").apply { writeText("%PDF-1.4") }
        val stamp = File(context.cacheDir, "sign_stamps/stamp_1.png").apply { parentFile?.mkdirs(); writeText("png") }
        return SavedStateHandle(
            mapOf(
                "sign_file" to work.absolutePath,
                "sign_name" to "Contract",
                "sign_pages" to 3,
                "sign_signed" to false,
                "sign_page" to 2,
                "sign_stamps" to arrayListOf(stamp.absolutePath),
                "sign_geometry" to floatArrayOf(2f, 0.5f, 0.75f, 0.3f, 15f),
            )
        )
    }

    @Test fun theStampsPlacedComeBack() {
        val vm = SignPdfViewModel(context, SignatureLibrary(context), savedSession())
        val state = vm.state.value
        assertTrue(state.visible)
        assertEquals("Contract", state.sourceName)
        assertEquals(3, state.pageCount)
        assertEquals(2, state.page)
        val p = state.placements.single()
        assertEquals(2, p.pageIndex)
        assertEquals(0.5f, p.centerX, 0f)
        assertEquals(0.75f, p.centerY, 0f)
        assertEquals(0.3f, p.widthFraction, 0f)
        assertEquals(15f, p.rotationDegrees, 0f)
    }

    @Test fun nothingComesBackWhenTheWorkingCopyIsGone() {
        val handle = savedSession()
        File(handle.get<String>("sign_file")!!).delete()
        assertFalse(SignPdfViewModel(context, SignatureLibrary(context), handle).state.value.visible)
    }

    @Test fun aProtectedFilesSessionIsNeverSaved() {
        val handle = SavedStateHandle()
        val vm = SignPdfViewModel(context, SignatureLibrary(context), handle)
        // The view model saves only an unprotected session; a protected one leaves nothing to restore.
        val field = SignPdfViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<SignUiState>
        flow.value = SignUiState(visible = true, file = File(context.cacheDir, "sign_work_x.pdf"), pageCount = 1, wasProtected = true)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(null, handle.get<String>("sign_file"))
        flow.value = SignUiState(visible = true, file = File(context.cacheDir, "sign_work_x.pdf"), pageCount = 1, wasProtected = false)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue(handle.get<String>("sign_file") != null)
    }
}
