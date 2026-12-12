package com.example.scanpro.feature.tools

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A bare Hilt activity, registered with Robolectric's package manager only for these tests (no manifest entry). */
@AndroidEntryPoint
class HiltHostActivity : ComponentActivity()

/**
 * Renders the whole Tools screen with its real [PdfToolsViewModel] from Hilt (`hiltViewModel()`), which the
 * stateless overload's tests cannot reach.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = HiltTestApplication::class)
class PdfToolsScreenHiltTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
        }
    }
    private val compose = createAndroidComposeRule<HiltHostActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(compose)

    @Test
    fun wholeScreenRendersTheToolListWithItsRealViewModel() {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { PdfToolsScreen(onOpenPdfViewer = { _, _ -> }) }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tools-list").assertIsDisplayed()
        val merge = compose.activity.getString(R.string.tools_card_merge)
        // Merge shows under Popular and again in its own section.
        assertTrue(compose.onAllNodesWithText(merge, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }
}
