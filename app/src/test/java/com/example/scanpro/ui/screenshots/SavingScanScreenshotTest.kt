package com.example.scanpro.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.document.SavingScanScreen
import com.example.scanpro.feature.document.SavingScanState
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders "Saving your scan" to PNG files (saving, failed, dark).
 * Run with: ./gradlew :app:testDebugUnitTest --tests '*SavingScanScreenshotTest*' -Pscanpro.screenshots=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class SavingScanScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("user.dir"), "build/screenshots")

    @Before fun setUp() {
        assumeTrue("Pass -Pscanpro.screenshots=true to render screenshots", System.getProperty("scanpro.screenshots") == "true")
        outDir.mkdirs()
    }

    private fun shoot(name: String, state: SavingScanState, dark: Boolean = false, label: String? = "Saving scan: page 3 of 5…") {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                SavingScanScreen(pages = 5, state = state, progressLabel = label, onBack = {}, onOpenUnsavedScans = {})
            }
        }
        compose.mainClock.advanceTimeBy(700)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "saving_scan_$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun saving() = shoot("saving", SavingScanState.SAVING)
    @Test fun savingDark() = shoot("saving-dark", SavingScanState.SAVING, dark = true)
    @Test fun failed() = shoot("failed", SavingScanState.FAILED)
}
