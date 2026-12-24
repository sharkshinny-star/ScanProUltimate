package com.example.scanpro.core.security

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.scanner.ui.upiPayee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Part of the per-release penetration checklist (THREAT_MODEL.md): what other apps can reach is exactly what is meant,
 * the file provider is private, and a UPI code never shows a name without the address the money goes to (S21).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ManifestSecurityTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun exportedNames(): Set<String> {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = context.packageManager.getPackageInfo(context.packageName, flags)
        val all = (info.activities.orEmpty().toList() + info.services.orEmpty() + info.receivers.orEmpty() + info.providers.orEmpty())
        // Only the app's own components: libraries add theirs (WorkManager's job service and the profile installer are
        // protected by system permissions; the debug build adds LeakCanary and Compose tooling, not in release).
        return all.filter { it.exported && it.name.startsWith("com.example.scanpro.") }.map { it.name.substringAfterLast('.') }.toSet()
    }

    @Test fun onlyTheIntendedComponentsAreExported() {
        // The launcher and share target, the quick-settings tile (guarded by its system permission) and the widget.
        // Anything new in this set needs a line in THREAT_MODEL.md before it is added here.
        val allowed = setOf("MainActivity", "ScanTileService", "ScanWidgetProvider")
        val extra = exportedNames() - allowed
        assertTrue("Unexpected exported components: $extra", extra.isEmpty())
    }

    @Test fun theFileProviderIsNotExported() {
        val provider = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS).providers.orEmpty()
            .first { it.name == "androidx.core.content.FileProvider" }
        assertFalse(provider.exported)
        assertTrue("Access is granted per link, not by the provider", provider.grantUriPermissions)
    }

    @Test fun theTileIsGuardedByTheSystemPermission() {
        val tile = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SERVICES).services.orEmpty()
            .first { it.name.endsWith("ScanTileService") }
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tile.permission)
    }

    @Test fun theAppAsksToSeeSpeechEnginesAndPdfAppsOnly() {
        // Without the TTS_SERVICE query, Android 11 and newer hide every speech engine and Read aloud always fails.
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val queries = manifest.getElementsByTagName("queries").item(0) as Element
        val intents = queries.getElementsByTagName("intent")
        val asked = (0 until intents.length).map { index ->
            val intent = intents.item(index) as Element
            val action = intent.getElementsByTagName("action").item(0) as Element
            val data = intent.getElementsByTagName("data").item(0) as Element?
            action.getAttribute("android:name") to data?.getAttribute("android:mimeType")
        }.toSet()
        assertEquals(setOf(Intent.ACTION_SEND to "application/pdf", TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE to null), asked)
    }

    @Test fun noCameraFeatureIsRequired() {
        // The CAMERA permission alone makes Google Play require a back camera, and hide the app from Chromebooks and
        // tablets without one, unless each feature is declared as not required.
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        fun elements(tag: String) = manifest.getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }
        assertTrue(elements("uses-permission").any { it.getAttribute("android:name") == Manifest.permission.CAMERA })
        val camera = elements("uses-feature").filter { it.getAttribute("android:name").startsWith("android.hardware.camera") }
            .associate { it.getAttribute("android:name") to it.getAttribute("android:required") }
        val expected = listOf(
            PackageManager.FEATURE_CAMERA_ANY,
            PackageManager.FEATURE_CAMERA,
            PackageManager.FEATURE_CAMERA_AUTOFOCUS,
            PackageManager.FEATURE_CAMERA_FLASH,
        ).associateWith { "false" }
        assertEquals(expected, camera)
    }

    @Test fun aUpiCodeAlwaysShowsItsAddress() {
        assertEquals("shop@okbank (State Bank)", upiPayee("upi://pay?pa=shop@okbank&pn=State%20Bank&am=10"))
        assertEquals("shop@okbank", upiPayee("upi://pay?pa=shop@okbank"))
        assertEquals("shop@okbank", upiPayee("upi://pay?pa=shop@okbank&pn=SHOP@okbank"))
        assertEquals("Only A Name", upiPayee("upi://pay?pn=Only%20A%20Name"))
    }
}
