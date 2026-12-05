package com.example.scanpro.core.security

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.scanner.ui.upiPayee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

    @Test fun aUpiCodeAlwaysShowsItsAddress() {
        assertEquals("shop@okbank (State Bank)", upiPayee("upi://pay?pa=shop@okbank&pn=State%20Bank&am=10"))
        assertEquals("shop@okbank", upiPayee("upi://pay?pa=shop@okbank"))
        assertEquals("shop@okbank", upiPayee("upi://pay?pa=shop@okbank&pn=SHOP@okbank"))
        assertEquals("Only A Name", upiPayee("upi://pay?pn=Only%20A%20Name"))
    }
}
