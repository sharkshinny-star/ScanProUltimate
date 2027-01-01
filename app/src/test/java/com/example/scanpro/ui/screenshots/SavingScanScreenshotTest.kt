package com.example.scanpro.ui.screenshots

import com.example.scanpro.work.SavingProgress
import com.example.scanpro.feature.document.SavingPicture
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

    private fun shoot(name: String, state: SavingScanState, dark: Boolean = false, label: String? = null, progress: SavingProgress? = SavingProgress(3, 5), picture: SavingPicture? = null, at: Long = 1_300) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                SavingScanScreen(pages = 5, state = state, progressLabel = label, onBack = {}, onOpenUnsavedScans = {}, progress = progress, picture = picture)
            }
        }
        compose.mainClock.advanceTimeBy(at)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "saving_scan_$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun saving() = shoot("saving", SavingScanState.SAVING)
    @Test fun savingDark() = shoot("saving-dark", SavingScanState.SAVING, dark = true)
    @Test fun saved() = shoot("saved", SavingScanState.SAVED)
    @Test fun savedDark() = shoot("saved-dark", SavingScanState.SAVED, dark = true)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun tamilLarge() = shoot("ta-2x", SavingScanState.SAVING)
    /** A made-up invoice as it was shot (yellow light, a shadow) and as it is saved. */
    private fun invoice(clean: Boolean): Bitmap = Bitmap.createBitmap(500, 700, Bitmap.Config.ARGB_8888).also { page ->
        val c = android.graphics.Canvas(page)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        c.drawColor(if (clean) 0xFFFFFFFF.toInt() else 0xFFD8CBB0.toInt())
        p.color = if (clean) 0xFF15181E.toInt() else 0xFF5A5140.toInt(); p.textSize = 40f; p.isFakeBoldText = true
        c.drawText("Invoice 2041", 45f, 90f, p); p.textSize = 22f; p.isFakeBoldText = false
        listOf("Notebooks x 20" to "900.00", "Blue pens x 50" to "500.00", "Paper, A4 x 4" to "1,240.00", "Stapler x 2" to "360.00").forEachIndexed { i, (a, b) ->
            c.drawText(a, 45f, 220f + i * 55, p); c.drawText(b, 360f, 220f + i * 55, p); c.drawLine(45f, 235f + i * 55, 455f, 235f + i * 55, p)
        }
        if (!clean) { p.shader = android.graphics.LinearGradient(0f, 0f, 500f, 700f, 0x00000000, 0x80302818.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 500f, 700f, p) }
    }
    private val scan by lazy { SavingPicture(invoice(false).asImageBitmap(), invoice(true).asImageBitmap()) }
    @Test fun realPage() = shoot("page", SavingScanState.SAVING, picture = scan)
    @Test fun realPageDark() = shoot("page-dark", SavingScanState.SAVING, dark = true, picture = scan)
    @Test fun realPageSaved() = shoot("page-saved", SavingScanState.SAVED, picture = scan)
    @Test fun failed() = shoot("failed", SavingScanState.FAILED)
}
