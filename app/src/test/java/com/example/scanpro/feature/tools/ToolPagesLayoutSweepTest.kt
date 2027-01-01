package com.example.scanpro.feature.tools

import java.util.concurrent.TimeUnit
import org.junit.rules.ExternalResource
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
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
        /** The stand-in PDF has no pictures, form fields or words, so these say, rightly, that there is nothing to do. */
        private val CANNOT_WORK = setOf("extractImages", "flatten", "redact")

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} font={2} {3}")
        fun params(): List<Array<Any>> {
            val only = System.getenv("SCANPRO_SWEEP_ONLY")?.split(",")
            // Every combination with SCANPRO_SWEEP_FULL=1; the suite keeps the plain one and the hardest one.
            val setups = if (System.getenv("SCANPRO_SWEEP_FULL") == "1") listOf(Triple("w360dp-h640dp", 1f, "en"), Triple("w360dp-h640dp", 1f, "ta"), Triple("w360dp-h640dp", 2f, "en"), Triple("w360dp-h640dp", 2f, "ta"), Triple("w412dp-h915dp", 1f, "en"))
            else listOf(Triple("w360dp-h640dp", 1f, "en"), Triple("w360dp-h640dp", 2f, "ta"))
            return TOOL_SCREENS.keys.filter { only == null || it in only }.flatMap { screen -> setups.map { (size, font, language) -> arrayOf<Any>(screen, size, font, language) } }
        }
    }

    /** Before the activity starts, so its window has the size under test. */
    @get:Rule(order = 0) val window = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers((if (language == "en") "en-rUS" else "ta-rIN") + "-$size-xhdpi")
            // The phone's own text size: a size set in the composition alone does not reach a page in a window of its own.
            RuntimeEnvironment.setFontScale(fontScale)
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
            ScanProTheme(themeMode = ThemeMode.LIGHT) { red = MaterialTheme.colorScheme.error; Surface { Box(Modifier.fillMaxSize()) { shown.content(fixture) } } }
        }
        shown.ready?.let { id -> rule.waitUntil(20_000) { fixture.has(id) } }
        // The page's files are read in the background: a moment for the rest of it to arrive.
        rule.waitForIdle(); Thread.sleep(150); rule.waitForIdle()
        val audit = LayoutAudit(rule, mayShorten = { text -> listOf("Lease", "Annex", "Garden", "Beach", "Minutes", "Invoice", "Receipt").any { it in text } })
        val found = linkedSetOf<String>()
        fun check(state: String) { shoot(state); audit.defects().forEach { found += "[$state] $it" } }
        check("opened")
        // F878: a page that only waits for a choice says so in grey; red is for a file the tool can do nothing with.
        if (screen !in CANNOT_WORK && complaintShown()) found += "[opened] a complaint in red before anything was done"
        if (fixture.has(R.string.tools_more_options)) {
            fixture.tap(R.string.tools_more_options)
            check("more options")
        }
        shown.steps.forEachIndexed { i, step -> fixture.step(); check("step ${i + 1}") }
        audit.endDefects().forEach { found += "[end] $it" }
        // A list has only now composed what was below: files, pages, the last options. (Not what lies over what: a list keeps
        // what it scrolled away among its nodes, where it last stood.)
        audit.defects().filterNot { "without a sign" in it || it.startsWith("overlap") }.forEach { found += "[end] $it" }
        shoot("end")
        val seen = mutableSetOf<String>()
        val defects = found.filter { seen.add(it.substringAfter("] ")) }
        System.getenv("SCANPRO_SWEEP_OUT")?.let { out ->
            if (defects.isNotEmpty()) File(out).appendText(defects.joinToString("") { "$screen\t$size\t$fontScale\t$language\t${it.replace('\n', ' ')}\n" })
        }
        assertTrue("$screen, $size, text ${fontScale}x, $language:\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    private var red = Color.Unspecified

    private fun complaintShown(): Boolean = rule.onAllNodesWithTag(TOOL_PAGE_SUPPORT_TAG).fetchSemanticsNodes().any { node ->
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        layouts.single().layoutInput.style.color == red
    }

    /** Pictures to look at, with SCANPRO_SWEEP_SHOTS naming a folder. */
    private fun shoot(state: String) {
        val dir = System.getenv("SCANPRO_SWEEP_SHOTS") ?: return
        runCatching {
            val image = com.example.scanpro.ui.Sweep.picture()
            File(dir).mkdirs()
            File(dir, "$screen-${size.take(5)}-$fontScale-$language-${state.replace(' ', '_')}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
