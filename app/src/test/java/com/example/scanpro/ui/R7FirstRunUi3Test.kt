package com.example.scanpro.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.activity.ComponentActivity
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.settings.PrivacyDialog
import com.example.scanpro.feature.settings.PrivacyPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R7-b (H14, H22, H23, H24): first run is at most two screens before the camera; UI-3 (360 x 640, text size 1 and 2,
 * English and Tamil) for the intro's last page and the privacy page and dialog.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class R7FirstRunUi3Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun aFreshInstallPicksTheLanguageThenSeesTheIntroThenAllowAccess() {
        val seen = generateSequence(FirstRunStep.start(needsPicker = true, welcomeSeen = false, cameraHintSeen = false)) { FirstRunStep.next(it) }
            .takeWhile { it != FirstRunStep.APP }.toList()
        assertEquals("the language, the intro and the camera permission only", listOf(FirstRunStep.LANGUAGE, FirstRunStep.INTRO, FirstRunStep.PERMISSIONS), seen)
    }

    private fun withScale(scale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { content() }
            }
        }
        compose.waitForIdle()
    }

    private fun introLastPageFits(scale: Float) {
        var scanned = 0
        withScale(scale) { IntroPagerScreen(onDone = {}, onScanFirst = { scanned++ }) }
        val next = compose.activity.getString(R.string.hint_next)
        repeat(2) {
            compose.onNodeWithText(next).performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
        val cta = compose.onNodeWithText(compose.activity.getString(R.string.welcome_scan_first))
        val d = compose.density.density
        val b = cta.fetchSemanticsNode().boundsInRoot
        assertTrue("button inside the screen: $b", b.left >= 0f && b.right <= 360f * d + 1 && b.bottom <= 640f * d + 1 && b.top >= 0f)
        assertTrue("button at least 48 dp tall", b.height / d >= 47.5f)
        cta.performClick()
        assertEquals(1, scanned)
    }

    @Test fun introEndsWithScanYourFirstPageAtScaleOne() = introLastPageFits(1f)

    @Test fun introEndsWithScanYourFirstPageAtScaleTwo() = introLastPageFits(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun introFitsInTamilAtScaleTwo() = introLastPageFits(2f)

    private fun privacyDialogFits(scale: Float) {
        withScale(scale) { PrivacyDialog(onDismiss = {}) }
        val d = compose.density.density
        val b = compose.onNode(isDialog()).fetchSemanticsNode().boundsInRoot
        assertTrue("dialog inside 640 dp: $b", b.bottom <= 640f * d + 1 && b.right <= 360f * d + 1)
        for (id in listOf(R.string.r7_privacy_account_title, R.string.r7_privacy_storage_title, R.string.r7_privacy_translation_title, R.string.r7_privacy_camera_title)) {
            compose.onNodeWithText(compose.activity.getString(id)).assertExists()
        }
        val ok = compose.onNodeWithText(compose.activity.getString(R.string.settings_privacy_dialog_ok)).fetchSemanticsNode().boundsInRoot
        assertTrue("OK reachable on screen: $ok", ok.bottom <= 640f * d + 1 && ok.height / d >= 47.5f)
        // Large text: the rows scroll, so the longest one and the last one can be read to the end, above the OK button.
        for (id in listOf(R.string.r7_privacy_translation_body, R.string.r7_privacy_camera_body)) {
            val row = compose.onNodeWithText(compose.activity.getString(id)).performScrollTo()
            val layouts = mutableListOf<TextLayoutResult>()
            row.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("text is not cut", layouts.single().hasVisualOverflow)
            row.performTouchInput { swipeUp() }
        }
        val last = compose.onNodeWithText(compose.activity.getString(R.string.r7_privacy_camera_body)).fetchSemanticsNode()
        val lastBottom = last.positionInRoot.y + last.size.height
        assertTrue("last row ends above OK: $lastBottom / $ok", lastBottom <= ok.top + 1)
    }

    @Test fun privacyDialogFitsAtScaleOne() = privacyDialogFits(1f)

    @Test fun privacyDialogFitsAtScaleTwo() = privacyDialogFits(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun privacyDialogFitsInTamilAtScaleTwo() = privacyDialogFits(2f)

    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi") fun privacyDialogFitsInMalayalamAtScaleTwo() = privacyDialogFits(2f)

    /** The dialog must agree with the privacy policy: Google's ML Kit may send diagnostic data. */
    private fun privacyDialogNamesMlKit(vararg downloads: String) {
        withScale(1f) { PrivacyDialog(onDismiss = {}) }
        compose.onNodeWithText("ML Kit", substring = true).assertExists()
        // The same row names everything Google downloads: text recognition, the scanner and translation.
        for (word in downloads) compose.onNode(hasText("ML Kit", substring = true) and hasText(word, substring = true)).assertExists(word)
    }

    @Test fun privacyDialogNamesMlKitInEnglish() {
        privacyDialogNamesMlKit("text recognition", "scanner", "translation", "download")
        compose.onNodeWithText("used only to download a language pack", substring = true).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "hi-w360dp-h640dp-xxhdpi") fun privacyDialogNamesMlKitInHindi() =
        privacyDialogNamesMlKit("टेक्स्ट पहचान", "स्कैनर", "अनुवाद", "डाउनलोड")

    @Test @Config(qualifiers = "kn-w360dp-h640dp-xxhdpi") fun privacyDialogNamesMlKitInKannada() =
        privacyDialogNamesMlKit("ಪಠ್ಯ ಗುರುತಿಸುವಿಕೆ", "ಸ್ಕ್ಯಾನರ್", "ಅನುವಾದ", "ಡೌನ್‌ಲೋಡ್")

    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi") fun privacyDialogNamesMlKitInMalayalam() =
        privacyDialogNamesMlKit("ടെക്സ്റ്റ് തിരിച്ചറിയൽ", "സ്കാനർ", "വിവർത്തനം", "ഡൗൺലോഡ്")

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun privacyDialogNamesMlKitInTamil() =
        privacyDialogNamesMlKit("உரை அறிதல்", "ஸ்கேனர்", "மொழிபெயர்ப்பு", "பதிவிறக்க")

    @Test @Config(qualifiers = "te-w360dp-h640dp-xxhdpi") fun privacyDialogNamesMlKitInTelugu() =
        privacyDialogNamesMlKit("టెక్స్ట్ గుర్తింపు", "స్కానర్", "అనువాదం", "డౌన్‌లోడ్")

    private fun privacyPageFits(scale: Float) {
        var remember = true
        withScale(scale) { PrivacyPage(appLock = false, onAppLockChange = {}, rememberSearches = remember, onRememberSearchesChange = { remember = it }) }
        val row = compose.onNodeWithText(compose.activity.getString(R.string.r7_remember_searches_title)).fetchSemanticsNode().boundsInRoot
        assertTrue("row inside the width: $row", row.left >= 0f && row.right <= 360f * compose.density.density + 1)
    }

    @Test fun privacyPageFitsAtScaleOne() = privacyPageFits(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun privacyPageFitsInTamilAtScaleTwo() = privacyPageFits(2f)
}
