package com.example.scanpro.scanner.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.sidePanelFits
import com.example.scanpro.model.CAMERA_SCAN_MODES
import com.example.scanpro.scanner.Guidance
import com.example.scanpro.ui.Sweep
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
 * The owner's camera report: buttons that looked missing, a mode cut at the edge ("Extract tex"), the hint half on the bar
 * and half on the picture, and a black clock on the black camera. The parts are the ones the camera screen draws (the
 * screen itself needs CameraX), at 360 x 640 dp, in English and Tamil, at 100% and 200% font size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class CameraClearLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = rule.activity.getString(id)
    private fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun DpRect.w(): Dp = right - left
    private fun DpRect.h(): Dp = bottom - top

    // ---- B: the top bar -------------------------------------------------------------------------------------------

    private fun checkTopBar() {
        var auto by mutableStateOf(true)
        rule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(CameraBackdrop)) {
                    CameraTopBar(
                        onClose = {}, modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp),
                        detectSwitch = { DetectModeChip(auto, "On", "Off", onClick = { auto = !auto }) }
                    ) {
                        CameraBarButton(onClick = {}, modifier = Modifier.semantics { contentDescription = "HD capture" }) { Text("HD") }
                        CameraBarButton(onClick = {}) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Google") }
                        FlashCycleButton(FlashMode.OFF, hasFlash = true, onClick = {})
                        CameraBarButton(onClick = {}) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
                    }
                }
            }
        }
        rule.waitForIdle()
        val whenAuto = bounds(CAMERA_DETECT_MODE_TAG)
        assertEquals("48 dp tall", 48f, whenAuto.h().value, 0.5f)
        assertTrue("wide enough to read: $whenAuto", whenAuto.w() >= 56.dp)
        rule.onNodeWithText(text(R.string.scan_detect_auto), useUnmergedTree = true).assertIsDisplayed()
        // The word lies whole inside the switch, under its icon.
        val word = rule.onNodeWithText(text(R.string.scan_detect_auto), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("word $word inside $whenAuto", word.left >= whenAuto.left && word.right <= whenAuto.right && word.bottom <= whenAuto.bottom)

        rule.onNodeWithTag(CAMERA_DETECT_MODE_TAG).performClick()
        rule.waitForIdle()
        assertEquals("the same place and size in both states", whenAuto, bounds(CAMERA_DETECT_MODE_TAG))
        rule.onNodeWithText(text(R.string.scan_detect_manual), useUnmergedTree = true).assertIsDisplayed()

        // Every button keeps its 48 dp, none runs over the next, all on the screen.
        val row = listOf(text(R.string.common_close), null, "HD capture", "Google", text(R.string.scan_flash), "More")
            .map { if (it == null) bounds(CAMERA_DETECT_MODE_TAG) else rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(it))).getUnclippedBoundsInRoot() }
        row.zipWithNext { a, b -> assertTrue("$a runs over $b", a.right <= b.left + 0.5.dp) }
        assertTrue("inside 360 dp: ${row.last()}", row.first().left >= 0.dp && row.last().right <= 360.dp)
        row.forEach { assertTrue("a full touch target: $it", it.h() >= 47.5.dp && it.w() >= 47.5.dp) }
    }

    @Test fun theTopBarKeepsEveryButtonWholeAndTheSwitchOneSize() = checkTopBar()
    @Test @Config(fontScale = 2f) fun theTopBarAt200Percent() = checkTopBar()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theTopBarInTamil() = checkTopBar()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2f) fun theTopBarInTamilAt200Percent() = checkTopBar()

    @Test fun anOffButtonIsOutlinedAtThreeToOneAgainstTheBarAndThePanel() {
        fun contrast(a: Color, b: Color): Float {
            val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
            return (hi + 0.05f) / (lo + 0.05f)
        }
        for (behind in listOf(CameraBackdrop, CameraPanel, CameraButtonOff)) assertTrue(contrast(CameraButtonEdge, behind) >= 3f)
        assertTrue("white on the fill", contrast(Color.White, CameraButtonOff) >= 7f)
        assertEquals("the edge is drawn only while off", null, cameraButtonBorder(on = true))
        assertTrue(cameraButtonBorder(on = false) != null)
    }

    // ---- R61: held sideways, the navigation buttons (48 dp) and a camera cut-out (40 dp) are at the sides ---------------

    /** The bar and the panel with the screen's own modifiers; the panel holds one control as wide as it allows. */
    private fun showSideways() {
        Sweep.edgeToEdge(rule)
        rule.setContent {
            MaterialTheme {
                val landscape = sidePanelFits()
                val panel = if (landscape) cameraSidePanelWidth() else 0.dp
                Box(Modifier.fillMaxSize().background(CameraBackdrop)) {
                    CameraTopBar(
                        onClose = {}, modifier = Modifier.cameraTopBarPadding(if (landscape) panel + CAMERA_PANEL_GAP else 0.dp),
                        detectSwitch = { DetectModeChip(true, "On", "Off", onClick = {}) }
                    ) {
                        CameraBarButton(onClick = {}, modifier = Modifier.semantics { contentDescription = "HD capture" }) { Text("HD") }
                        CameraBarButton(onClick = {}) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Google") }
                        FlashCycleButton(FlashMode.OFF, hasFlash = true, onClick = {})
                        CameraBarButton(onClick = {}) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
                    }
                    if (landscape) Box(Modifier.align(Alignment.CenterEnd).testTag("panel").cameraSidePanel(panel).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Box(Modifier.fillMaxSize().testTag("controls"))
                    }
                }
            }
        }
    }

    private fun close() = rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.common_close)))).getUnclippedBoundsInRoot()

    /** Everything whole and clear of [left] and [right] dp at the sides, with [controls] dp left for the panel's controls. */
    private fun checkSideways(width: Int, left: Int, right: Int, controls: Float) {
        val row = listOf(null, "HD capture", "Google", text(R.string.scan_flash), "More")
            .map { if (it == null) bounds(CAMERA_DETECT_MODE_TAG) else rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(it))).getUnclippedBoundsInRoot() }
        val whole = listOf(close()) + row
        assertTrue("Close ${whole.first()} is under what covers $left dp", whole.first().left >= left.dp)
        whole.zipWithNext { a, b -> assertTrue("$a runs over $b", a.right <= b.left + 0.5.dp) }
        whole.forEach { assertTrue("a full touch target: $it", it.h() >= 47.5.dp && it.w() >= 47.5.dp) }
        val panel = bounds("panel"); val inside = bounds("controls")
        assertTrue("the bar ${whole.last()} is clear of the panel $panel", whole.last().right <= panel.left - 12.dp)
        assertEquals("the panel's colour reaches the edge", width.toFloat(), panel.right.value, 0.5f)
        assertEquals("the controls are clear of what covers $right dp", width - right - 16f, inside.right.value, 0.5f)
        assertEquals("the controls' width", controls, inside.w().value, 1f)
    }

    @Test @Config(qualifiers = "w804dp-h360dp-land-xhdpi") fun sidewaysNothingIsUnderTheButtonsOrTheCutOut() {
        showSideways()
        Sweep.applyInsets(rule, 24, 0)
        assertEquals("nothing at the side: 12 dp", 12f, close().left.value, 0.5f)
        checkSideways(804, 0, 0, controls = 200f)
        Sweep.applyInsets(rule, 24, 0, navLeft = 48)
        checkSideways(804, 48, 0, controls = 200f)
        Sweep.applyInsets(rule, 24, 0, cutoutLeft = 40)
        checkSideways(804, 40, 0, controls = 200f)
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 40)
        checkSideways(804, 40, 48, controls = 200f)
    }

    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun sidewaysOnAShortPhone() {
        showSideways()
        Sweep.applyInsets(rule, 24, 0, navLeft = 48)
        checkSideways(640, 48, 0, controls = 200f)
        Sweep.applyInsets(rule, 24, 0, navRight = 48)
        checkSideways(640, 0, 48, controls = 200f)
        // Both at once: the panel's controls give way, not the buttons.
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 40)
        checkSideways(640, 40, 48, controls = 166f)
    }

    @Test fun theSidePanelNeverLeavesLessThan152DpForItsControls() {
        assertEquals(232f, cameraSidePanelWidth(804.dp, 0.dp, 0.dp).value, 0.01f)
        assertEquals(280f, cameraSidePanelWidth(804.dp, 0.dp, 48.dp).value, 0.01f)
        assertEquals(48f + 32f + 152f, cameraSidePanelWidth(480.dp, 0.dp, 48.dp).value, 0.01f)
    }

    /** Split screen on a small phone: wider than tall, but with no room for a panel at the side (oem-display-2). */
    @Test @Config(qualifiers = "w360dp-h320dp-land-xhdpi") fun aSmallWindowWiderThanTallKeepsEveryButtonWhole() {
        showSideways()
        Sweep.applyInsets(rule, 24, 0)
        rule.onNodeWithTag("panel").assertDoesNotExist()
        val row = listOf(text(R.string.common_close), "HD capture", "Google", text(R.string.scan_flash), "More")
            .map { rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(it))).getUnclippedBoundsInRoot() }
        row.zipWithNext { a, b -> assertTrue("$a runs over $b", a.right <= b.left + 0.5.dp) }
        row.forEach { assertTrue("whole and in the window: $it", it.w() >= 47.5.dp && it.h() >= 47.5.dp && it.left >= 0.dp && it.right <= 360.dp) }
    }

    @Test fun uprightTheTopBarStaysWhereItWas() {
        showSideways()
        Sweep.applyInsets(rule, 24, 48, cutoutTop = 24)
        assertEquals(12f, close().left.value, 0.5f)
        assertEquals(32f, close().top.value, 0.5f)
    }

    // ---- D: the mode strip and the hint ---------------------------------------------------------------------------

    private fun checkModeStrip() {
        val labels = CAMERA_SCAN_MODES.map { text(it.labelRes) } + text(R.string.scan_qr_code)
        var chosen by mutableStateOf(0)
        rule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(CameraPanel).padding(horizontal = 16.dp), contentAlignment = Alignment.BottomCenter) {
                    CameraModeStrip(Modifier.testTag("strip")) {
                        labels.forEachIndexed { i, label -> ModeTab(label, selected = i == chosen, enabled = true) { chosen = i } }
                    }
                }
            }
        }
        val strip = bounds("strip")
        assertTrue("one row, bounded: $strip", strip.h() in 48.dp..110.dp && strip.w() <= 328.5.dp)
        val middle = (strip.left + strip.right) / 2
        labels.indices.forEach { i ->
            chosen = i
            rule.waitForIdle()
            val tab = rule.onNodeWithText(labels[i], useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("\"${labels[i]}\" $tab whole inside $strip", tab.left >= strip.left - 0.5.dp && tab.right <= strip.right + 0.5.dp)
            // In the middle, unless the strip has no more to scroll at that end.
            val first = rule.onNodeWithText(labels.first(), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val last = rule.onNodeWithText(labels.last(), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val atAnEnd = first.left >= strip.left || last.right <= strip.right
            val off = (tab.left + tab.right) / 2 - middle
            assertTrue("\"${labels[i]}\" is $off from the middle", atAnEnd || off in (-2).dp..2.dp)
        }
    }

    @Test fun theChosenModeIsWholeAndCentred() = checkModeStrip()
    @Test @Config(fontScale = 2f) fun theChosenModeAt200Percent() = checkModeStrip()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theChosenModeInTamil() = checkModeStrip()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2f) fun theChosenModeInTamilAt200Percent() = checkModeStrip()

    /** The hint on a screen of [height] dp with a [panel] dp panel, under a 24 dp status bar: on the picture and below the buttons. */
    private fun checkHint(hint: String, height: Int, panel: Int) {
        val insets = portraitPreviewInsets(360, height, panel, PREVIEW_MAX_RISE.value)
        val picture = cameraPictureTop(360, height, insets).dp
        val statusBar = 24.dp
        val top = cameraHintTop(picture, statusBar)
        rule.setContent {
            MaterialTheme {
                Box(Modifier.wrapContentSize(unbounded = true, align = Alignment.TopStart).requiredWidth(360.dp).requiredHeight(height.dp).background(CameraBackdrop)) {
                    Box(Modifier.offset(y = statusBar + 8.dp).fillMaxWidth().requiredHeight(48.dp).testTag("bar"))
                    CameraHintStack(
                        showPill = true, levelShowing = false, panelClearance = 0.dp, retakeLabel = null, top = top,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = statusBar)
                    ) {
                        CameraHintPill(tapTurnsOnTorch = false, found = false, onTurnOnTorch = {}) {
                            Box(Modifier.testTag("pill").padding(horizontal = 14.dp, vertical = 7.dp)) { GuidancePillRow(Icons.Default.MoreVert, hint) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val pill = bounds("pill"); val bar = bounds("bar")
        assertTrue("pill $pill starts on the picture, which starts at $picture", pill.top >= picture)
        assertTrue("pill $pill is clear of the buttons $bar", pill.top >= bar.bottom)
        // The drawn pill stands 7 dp inside its 48 dp touch target, so 8 dp of space reads as 15.
        assertTrue("just under the edge, not lower than it needs to be: $pill", pill.top <= maxOf(picture, bar.bottom) + 16.dp)
        assertTrue("inside the screen's width: $pill", pill.left >= 0.dp && pill.right <= 360.dp)
        assertTrue("and clear of the panel: $pill", pill.bottom <= (height - panel).dp)
    }

    private fun longest() = Guidance.entries.map { text(it.labelRes) }.maxBy { it.length }

    // The owner's phone: 360 x 804 dp with a 200 dp panel. The pill used to start 19 dp above the picture's edge.
    @Test @Config(qualifiers = "w360dp-h804dp-xhdpi") fun theHintLiesOnThePictureOnATallPhone() = checkHint(text(R.string.scan_guidance_unsure_page), 804, 200)
    @Test fun theHintOnAShortPhone() = checkHint(longest(), 640, 170)
    @Test @Config(fontScale = 2f) fun theHintAt200Percent() = checkHint(longest(), 640, 200)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theHintInTamil() = checkHint(longest(), 640, 170)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2f) fun theHintInTamilAt200Percent() = checkHint(longest(), 640, 200)

    // ---- C: the clock ---------------------------------------------------------------------------------------------

    private fun darkIcons() = WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars

    @Test fun theClockIsLightOverTheCameraAndGoesBackWithTheTheme() {
        var camera by mutableStateOf(true)
        var dark by mutableStateOf(false)
        rule.runOnUiThread { WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars = true }
        rule.setContent { MaterialTheme(if (dark) darkColorScheme() else lightColorScheme()) { if (camera) LightBarIcons() } }
        rule.runOnIdle { assertFalse("light icons on the dark camera", darkIcons()) }
        camera = false
        rule.runOnIdle { assertTrue("the light theme's dark icons are back", darkIcons()) }
        camera = true; dark = true
        rule.runOnIdle { assertFalse(darkIcons()) }
        camera = false
        rule.runOnIdle { assertFalse("a dark theme keeps light icons", darkIcons()) }
    }
}
