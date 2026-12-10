package com.example.scanpro.navigation

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.feature.tools.ToolOpenRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * tools-edit-image-3: the viewer's Sign, Fill form and other tool items hand the PDF on screen to the Tools screen's
 * saved state, and it comes back out as the same tool and file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OpenToolHandOffTest {
    private val uri = Uri.parse("content://com.whatsapp.provider.media/item/42")

    @Test
    fun theRequestReachesTheToolsScreenAndSurvivesTheBundle() {
        val state = SavedStateHandle()
        assertTrue(handOpenToolToTools(ScanProDestinations.TOOLS, state, "sign", uri))
        val request = ToolOpenRequest.fromBundle(state.get<Bundle>(ScanProDestinations.TOOLS_OPEN_REQUEST_KEY))
        assertEquals(ToolOpenRequest("sign", uri), request)
    }

    @Test
    fun anotherScreenOrNoSavedStateGetsNothing() {
        val state = SavedStateHandle()
        assertFalse(handOpenToolToTools(ScanProDestinations.HOME, state, "sign", uri))
        assertFalse(handOpenToolToTools(null, state, "sign", uri))
        assertFalse(handOpenToolToTools(ScanProDestinations.TOOLS, null, "sign", uri))
        assertNull(state.get<Bundle>(ScanProDestinations.TOOLS_OPEN_REQUEST_KEY))
    }

    @Test
    fun anEmptyOrPartBundleIsNoRequest() {
        assertNull(ToolOpenRequest.fromBundle(null))
        assertNull(ToolOpenRequest.fromBundle(Bundle()))
        assertNull(ToolOpenRequest.fromBundle(Bundle().apply { putString("tool", "sign") }))
    }
}
