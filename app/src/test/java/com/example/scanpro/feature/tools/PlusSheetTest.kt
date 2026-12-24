package com.example.scanpro.feature.tools

import android.app.Activity
import android.content.ComponentName
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.plan.LocalPlan
import com.example.scanpro.core.plan.Plan
import com.example.scanpro.model.ThemeMode
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F813, on the real Tools screen at 360 x 640 dp: under a plan that does not include a tool, opening it (from its tile or
 * with a file handed over) shows the Plus sheet and the tool stays shut; under the plan the app ships with, the tool opens
 * and no sheet is ever shown. The sheet's three choices are whole and reachable at normal and double text, in English and
 * Tamil, and do what they say.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = HiltTestApplication::class)
class PlusSheetTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
        }
    }
    private val rule = createAndroidComposeRule<HiltHostActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(rule)

    /** A plan under which [paid] need Plus. */
    private class PaidPlan(private val paid: Set<String>, price: String? = "₹249.00") : Plan {
        var bought = 0; var restored = 0
        override val owned = MutableStateFlow(false)
        override val price = MutableStateFlow(price)
        override fun allows(toolId: String) = owned.value || toolId !in paid
        override fun buy(activity: Activity) { bought++ }
        override fun restore() { restored++ }
    }

    @Before fun setUp() { hilt.inject(); ToolLaunchRequest.pending.value = null }
    @After fun tearDown() { ToolLaunchRequest.pending.value = null }

    private fun show(plan: Plan?, language: String = "en", scale: Float = 1f) {
        RuntimeEnvironment.setQualifiers("+$language")
        RuntimeEnvironment.setFontScale(scale)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                if (plan == null) PdfToolsScreen(onOpenPdfViewer = { _, _ -> })
                else CompositionLocalProvider(LocalPlan provides plan) { PdfToolsScreen(onOpenPdfViewer = { _, _ -> }) }
            }
        }
        rule.waitForIdle()
    }

    private fun has(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun press(tag: String) { rule.onAllNodes(hasTestTag(tag)).onFirst().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }
    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun theSheet(language: String, scale: Float) {
        val plan = PaidPlan(setOf("compress"))
        show(plan, language, scale)
        ToolLaunchRequest.pending.value = "compress"
        rule.waitUntil(20_000) { has(PLUS_BUY_TAG) }
        assertTrue("the tool stays shut", !has("tool-page-description"))
        // What it says: the tool's own name, and the price the store gave.
        val tool = text(ALL_TOOLS.first { it.id == "compress" }.title)
        assertTrue(rule.onAllNodes(hasText(text(R.string.plus_body, tool))).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasText(text(R.string.plus_buy_price, "₹249.00"))).fetchSemanticsNodes().isNotEmpty())
        for (tag in listOf(PLUS_BUY_TAG, PLUS_RESTORE_TAG, PLUS_NOT_NOW_TAG)) {
            rule.onNodeWithTag(tag).performScrollTo(); rule.waitForIdle()
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag $b is at least 48 dp high and inside the screen", b.bottom - b.top >= 47.5.dp && b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp && b.bottom <= 640.5.dp)
        }
        press(PLUS_RESTORE_TAG); assertEquals(1, plan.restored)
        press(PLUS_BUY_TAG); assertEquals(1, plan.bought)
        // Bought: the sheet goes by itself, and the tool opens when asked for again.
        plan.owned.value = true
        rule.waitUntil(20_000) { !has(PLUS_BUY_TAG) }
        ToolLaunchRequest.pending.value = "compress"
        rule.waitUntil(20_000) { has("tool-page-description") }
    }

    @Test fun english() = theSheet("en", 1f)
    @Test fun englishAtDoubleText() = theSheet("en", 2f)
    @Test fun tamil() = theSheet("ta", 1f)
    @Test fun tamilAtDoubleText() = theSheet("ta", 2f)

    @Test fun notNowClosesTheSheetAndNothingOpens() {
        val plan = PaidPlan(setOf("compress"), price = null)
        show(plan)
        ToolLaunchRequest.pending.value = "compress"
        rule.waitUntil(20_000) { has(PLUS_NOT_NOW_TAG) }
        // No price yet (offline, the store has not answered): the button still says what it does.
        assertTrue(rule.onAllNodes(hasText(text(R.string.plus_buy))).fetchSemanticsNodes().isNotEmpty())
        press(PLUS_NOT_NOW_TAG)
        rule.waitUntil(20_000) { !has(PLUS_NOT_NOW_TAG) }
        assertTrue(!has("tool-page-description"))
        assertEquals(0, plan.bought)
        // A tool the plan includes opens as always.
        ToolLaunchRequest.pending.value = "split"
        rule.waitUntil(20_000) { has("tool-page-description") }
        assertTrue(!has(PLUS_BUY_TAG))
    }

    @Test fun thePlanTheAppShipsWithNeverShowsTheSheet() {
        show(plan = null)
        ToolLaunchRequest.pending.value = "compress"
        rule.waitUntil(20_000) { has("tool-page-description") }
        assertTrue(!has(PLUS_BUY_TAG))
    }
}
