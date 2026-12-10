package com.example.scanpro.navigation

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.feature.tools.ToolScanPages
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Add scan to PDF (NEXT2-add-scan): the camera opened for a tool hands its pages back to the Tools screen's saved state
 * instead of saving them as a document, and they come back out with their outline, filter and sliders.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AddScanHandBackTest {
    private val pages = ToolScanPages(
        uris = listOf(Uri.parse("file:///cache/pro_scanner_session/s1/p1.jpg"), Uri.parse("file:///cache/pro_scanner_session/s1/p2.jpg")),
        crops = listOf(CropQuad.DEFAULT, CropQuad(topLeft = NormalizedPoint(0.1f, 0.1f), bottomRight = NormalizedPoint(0.9f, 0.9f))),
        filters = listOf(PageFilter.ORIGINAL, PageFilter.BW),
        adjustments = listOf(null, PageAdjustments(brightness = 0.25f, contrast = 1.2f))
    )

    @Test
    fun theToolsCameraRouteCarriesTheReturnArgument() {
        val route = ScanProDestinations.cameraForTools()
        assertTrue(route.startsWith("camera?"))
        assertTrue(route, "${ScanProDestinations.CAMERA_RETURN_ARG}=${ScanProDestinations.CAMERA_RETURN_TOOLS}" in route)
        assertTrue("{${ScanProDestinations.CAMERA_RETURN_ARG}}" in ScanProDestinations.CAMERA_ROUTE)
        assertTrue(ScanProDestinations.returnsToTools(ScanProDestinations.CAMERA_RETURN_TOOLS))
        assertFalse(ScanProDestinations.returnsToTools(""))
        assertFalse(ScanProDestinations.returnsToTools(null))
    }

    @Test
    fun pagesGoBackToTheToolsScreenAndSurviveTheBundle() {
        val state = SavedStateHandle()
        assertTrue(handBackToTools(ScanProDestinations.TOOLS, state, returnsToTools = true, pages = pages))
        val bundle = state.get<Bundle>(ScanProDestinations.TOOLS_SCAN_RESULT_KEY)
        assertEquals(pages, ToolScanPages.fromBundle(bundle))
    }

    @Test
    fun anOrdinaryScanOrAnotherScreenBelowIsNotHandedBack() {
        val state = SavedStateHandle()
        assertFalse(handBackToTools(ScanProDestinations.TOOLS, state, returnsToTools = false, pages = pages))
        assertFalse(handBackToTools(ScanProDestinations.HOME, state, returnsToTools = true, pages = pages))
        assertFalse(handBackToTools(ScanProDestinations.TOOLS, null, returnsToTools = true, pages = pages))
        assertNull(state.get<Bundle>(ScanProDestinations.TOOLS_SCAN_RESULT_KEY))
        assertNull(ToolScanPages.fromBundle(null))
        assertNull(ToolScanPages.fromBundle(Bundle()))
    }
}
