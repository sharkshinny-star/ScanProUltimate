package com.example.scanpro.feature.tools

import java.util.concurrent.TimeUnit
import org.junit.rules.ExternalResource
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.unit.Density
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [LayoutAudit] over [TOOL_SCREENS], every tool page and options page that offers choices: 360 x 640 and 412 x 915 dp,
 * text at 100 % and 200 %, English and Tamil. Each page is checked as it opens, with "More options" open, after its own
 * extra steps (a mode with more controls), and at its end.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi", shadows = [ThreePagePdfRenderer::class])
internal class ToolPagesLayoutSweepTest(private val screen: String, private val size: String, private val fontScale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} font={2} {3}")
        fun params(): List<Array<Any>> {
            val only = System.getenv("SCANPRO_SWEEP_ONLY")?.split(",")
            return TOOL_SCREENS.keys.filter { only == null || it in only }.flatMap { screen ->
                listOf(1f, 2f).flatMap { font -> listOf("en", "ta").map { arrayOf<Any>(screen, "w360dp-h640dp", font, it) } } + listOf(arrayOf<Any>(screen, "w412dp-h915dp", 1f, "en"))
            }
        }
    }

    /** Before the activity starts, so its window has the size under test. */
    @get:Rule(order = 0) val window = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("$language-$size-xhdpi")
            // A page that never settles fails after 15 s, not 60.
            Class.forName("androidx.test.espresso.IdlingPolicies").getMethod("setMasterPolicyTimeout", Long::class.java, TimeUnit::class.java).invoke(null, 15L, TimeUnit.SECONDS)
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    @Test fun layoutIsInOrder() {
        val fixture = ToolScreenFixture(rule)
        PDFBoxResourceLoader.init(fixture.app)
        val shown = TOOL_SCREENS.getValue(screen)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { Surface { Box(Modifier.fillMaxSize()) { shown.content(fixture) } } }
            }
        }
        shown.ready?.let { id -> rule.waitUntil(20_000) { fixture.has(id) } }
        // The page's files are read in the background: a moment for the rest of it to arrive.
        rule.waitForIdle(); Thread.sleep(150); rule.waitForIdle()
        val audit = LayoutAudit(rule, mayShorten = { text -> listOf("Lease", "Annex", "Garden", "Beach", "Minutes", "Invoice", "Receipt").any { it in text } })
        val found = linkedSetOf<String>()
        fun check(state: String) { shoot(state); audit.defects().forEach { found += "[$state] $it" } }
        check("opened")
        if (fixture.has(R.string.tools_more_options)) {
            fixture.tap(R.string.tools_more_options)
            check("more options")
        }
        shown.steps.forEachIndexed { i, step -> fixture.step(); check("step ${i + 1}") }
        audit.endDefects().forEach { found += "[end] $it" }
        shoot("end")
        val seen = mutableSetOf<String>()
        val defects = found.filter { seen.add(it.substringAfter("] ")) }
        System.getenv("SCANPRO_SWEEP_OUT")?.let { out ->
            if (defects.isNotEmpty()) File(out).appendText(defects.joinToString("") { "$screen\t$size\t$fontScale\t$language\t${it.replace('\n', ' ')}\n" })
        }
        assertTrue("$screen, $size, text ${fontScale}x, $language:\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    /** Pictures to look at, with SCANPRO_SWEEP_SHOTS naming a folder. */
    private fun shoot(state: String) {
        val dir = System.getenv("SCANPRO_SWEEP_SHOTS") ?: return
        runCatching {
            val image = rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
            File(dir).mkdirs()
            File(dir, "$screen-${size.take(5)}-$fontScale-$language-${state.replace(' ', '_')}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
