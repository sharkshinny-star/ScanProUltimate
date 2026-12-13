package com.example.scanpro.scanner

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.scanner.ui.PermissionPanel
import com.example.scanpro.scanner.ui.cameraPermissionAskable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * first-run-permissions-1: a remembered camera refusal, and the panel still offering the system dialog.
 * first-run-permissions-5: the panel asks for the camera in plain words, naming the app rather than the "Pro scanner".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class CameraPermissionAskTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun askableUnlessRefusedBeforeWithNoRationale() {
        assertTrue(cameraPermissionAskable(askedBefore = false, rationale = false))
        assertTrue(cameraPermissionAskable(askedBefore = false, rationale = true))
        assertTrue(cameraPermissionAskable(askedBefore = true, rationale = true))
        assertFalse(cameraPermissionAskable(askedBefore = true, rationale = false))
    }

    @Test fun refusedPanelOffersSettingsAndAllowCameraEachAtLeast48dpAtLargeFont() {
        var requests = 0
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 2f)) {
                MaterialTheme { PermissionPanel(askable = false, onRequest = { requests++ }, onFallback = null, onClose = {}) }
            }
        }
        rule.onNodeWithText(app.getString(R.string.scan_permission_denied_body)).assertExists()
        for (label in listOf(R.string.scan_permission_open_settings, R.string.scan_permission_allow)) {
            val nodes = rule.onAllNodesWithText(app.getString(label)).fetchSemanticsNodes()
            assertEquals(1, nodes.size)
            val h = rule.onNodeWithText(app.getString(label)).getUnclippedBoundsInRoot().let { it.bottom - it.top }
            assertTrue("${app.getString(label)} is $h tall", h >= 48.dp)
        }
        rule.onNodeWithText(app.getString(R.string.scan_permission_allow)).performClick()
        assertEquals(1, requests)
    }

    @Test fun askablePanelStillLeadsWithAllowCamera() {
        rule.setContent { MaterialTheme { PermissionPanel(askable = true, onRequest = {}, onFallback = null, onClose = {}) } }
        rule.onNodeWithText(app.getString(R.string.scan_permission_body)).assertExists()
        assertEquals(1, rule.onAllNodesWithText(app.getString(R.string.scan_permission_allow)).fetchSemanticsNodes().size)
        rule.onNodeWithText(app.getString(R.string.scan_permission_open_settings)).assertExists()
    }

    @Test fun permissionCopyAsksPlainlyAndNamesTheAppInEveryLanguage() {
        assertEquals("Allow the camera to scan", app.getString(R.string.scan_permission_title))
        val en = app.getString(R.string.scan_permission_body)
        assertFalse(en, en.contains("Pro scanner") || en.contains("by default"))
        for (tag in listOf("en", "hi", "kn", "ml", "ta", "te")) {
            val conf = android.content.res.Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            val body = app.createConfigurationContext(conf).getString(R.string.scan_permission_body)
            assertTrue("$tag: $body", body.contains("Document Scanner-PDF Converter"))
            assertFalse("$tag: $body", body.contains("Pro scanner") || body.contains("Pro स्कैनर"))
        }
    }
}
