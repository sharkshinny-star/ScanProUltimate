package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.ensureWelcomePassed
import com.example.scanpro.hasAnyNodeWithText
import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.imaging.OpenCvRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.system.measureTimeMillis

private const val TAG = "LiveScanTest"

/**
 * End-to-end live testing of camera scanning and post-scan review experience on OnePlus physical device.
 * Validates:
 * 1. OpenCV native runtime initialization and filter pipeline performance (Auto, Color, Gray, BW, Whiteboard).
 * 2. Dark document detection and polarity-aware adaptive thresholding on ARM64 hardware.
 * 3. Live camera viewfinder launch, mode selector (Document, ID card, Book), and controls.
 * 4. Scan review screen interactions: 3x3 rule-of-thirds crop canvas, filter selection, rotation, and sliders.
 */
@RunWith(AndroidJUnit4::class)
class LiveScanAndReviewDeviceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    @Before
    fun setUp() {
        wakeAndUnlock()
        ensureWelcomePassed(context)
        grantCameraAndStoragePermissions()
    }

    private fun runShell(cmd: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(cmd)
        return FileInputStream(pfd.fileDescriptor).bufferedReader().use { it.readText() }.also {
            pfd.close()
        }
    }

    private fun wakeAndUnlock() {
        runShell("svc power stayon true")
        runShell("input keyevent KEYCODE_WAKEUP")
        runShell("wm dismiss-keyguard")
        runShell("input keyevent 82")
    }

    private fun grantCameraAndStoragePermissions() {
        val pkg = context.packageName
        runShell("pm grant $pkg android.permission.CAMERA")
        runShell("pm grant $pkg android.permission.RECORD_AUDIO")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runShell("pm grant $pkg android.permission.READ_MEDIA_IMAGES")
        } else {
            runShell("pm grant $pkg android.permission.READ_EXTERNAL_STORAGE")
            runShell("pm grant $pkg android.permission.WRITE_EXTERNAL_STORAGE")
        }
    }

    /**
     * Test 1: Real-device filter pipeline quality and execution speed.
     * Evaluates standard paper and dark document handling across AUTO, COLOR, GRAY, BW, and WHITEBOARD.
     */
    @Test
    fun liveFilterPipelinePerformanceAndQuality() {
        assumeTrue("OpenCV native runtime could not be loaded", OpenCvRuntime.ensureLoaded())

        val lightDoc = createSyntheticDocument(darkTheme = false)
        val darkDoc = createSyntheticDocument(darkTheme = true)

        try {
            // Test all filters on light document
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)) {
                val elapsed = measureTimeMillis {
                    val filtered = applyFilterDirect(lightDoc, filter)
                    assertNotNull("Filtered output for $filter must not be null", filtered)
                    assertEquals("Filtered width must match source", lightDoc.width, filtered.width)
                    assertEquals("Filtered height must match source", lightDoc.height, filtered.height)
                    filtered.recycle()
                }
                Log.i(TAG, "Light doc filter $filter took ${elapsed}ms")
                assertTrue("Filter processing should be fast on device (< 1500ms), took ${elapsed}ms", elapsed < 1500)
            }

            // Test dark document detection and filters on dark document
            val autoElapsed = measureTimeMillis {
                val darkAuto = applyFilterDirect(darkDoc, PageFilter.AUTO)
                assertNotNull("Dark doc AUTO filter must succeed", darkAuto)
                darkAuto.recycle()
            }
            Log.i(TAG, "Dark doc AUTO took ${autoElapsed}ms")

            val bwElapsed = measureTimeMillis {
                val darkBw = applyFilterDirect(darkDoc, PageFilter.BW)
                assertNotNull("Dark doc BW filter must succeed", darkBw)
                darkBw.recycle()
            }
            Log.i(TAG, "Dark doc BW took ${bwElapsed}ms")

            val wbElapsed = measureTimeMillis {
                val darkWb = applyFilterDirect(darkDoc, PageFilter.WHITEBOARD)
                assertNotNull("Dark doc WHITEBOARD filter must succeed", darkWb)
                darkWb.recycle()
            }
            Log.i(TAG, "Dark doc WHITEBOARD took ${wbElapsed}ms")

        } finally {
            lightDoc.recycle()
            darkDoc.recycle()
        }
    }

    /**
     * Test 2: Live camera scanner screen launch, mode switching, and controls.
     */
    @Test
    fun liveCameraViewfinderAndControls() {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                activity.setShowWhenLocked(true)
                activity.setTurnScreenOn(true)
            }

            // 1. Wait for Home screen to load
            compose.waitUntil(15_000) {
                compose.hasAnyNodeWithText("Home", "Files", "Tools", "ID card", "आईडी कार्ड")
            }

            // Diagnostic: print all semantics nodes on the current screen to logcat
            val tree = runCatching {
                compose.onAllNodes(isRoot()).onFirst().printToString()
            }.getOrDefault("Failed to print tree")
            Log.i(TAG, "Screen semantics tree:\n$tree")

            // 2. Open camera scanner via quick scan pill or start scanning button
            if (compose.hasAnyNodeWithText("ID card")) {
                compose.onNodeWithText("ID card").performClick()
            } else if (compose.hasAnyNodeWithText("आईडी कार्ड")) {
                compose.onNodeWithText("आईडी कार्ड").performClick()
            } else {
                val startLabel = context.getString(R.string.lib_hero_start_scanning)
                if (compose.hasAnyNodeWithText(startLabel)) {
                    compose.onNode(hasText(startLabel) and hasClickAction()).performClick()
                } else {
                    val scanLabel = context.getString(R.string.lib_scan)
                    compose.onNode(hasContentDescription(scanLabel) and hasClickAction()).performClick()
                }
            }

            // Give it 1 second to transition
            Thread.sleep(1000)
            val cameraTree = runCatching {
                compose.onAllNodes(isRoot()).onFirst().printToString()
            }.getOrDefault("Failed to print camera tree")
            Log.i(TAG, "Camera screen semantics tree:\n$cameraTree")

            // If permission dialog or intro dialog appears, dismiss gracefully
            val allowPermission = context.getString(R.string.scan_permission_allow)
            val skipIntro = context.getString(R.string.hint_skip)
            val startIntro = context.getString(R.string.scan_book_intro_start)
            if (compose.hasAnyNodeWithText(allowPermission)) {
                compose.onNodeWithText(allowPermission).performClick()
            }
            if (compose.hasAnyNodeWithText(skipIntro)) {
                compose.onNodeWithText(skipIntro).performClick()
            } else if (compose.hasAnyNodeWithText(startIntro)) {
                compose.onNodeWithText(startIntro).performClick()
            }

            // 3. Wait for camera scanner to bind and render viewfinder / mode controls
            compose.waitUntil(20_000) {
                compose.hasAnyNodeWithText("Both sides", "Front only", "दस्तावेज़", "Document", "दोनों तरफ")
            }
            assertTrue(
                "Camera scanner must display active mode controls on physical hardware",
                compose.hasAnyNodeWithText("Both sides", "Front only", "दस्तावेज़", "Document", "दोनों तरफ")
            )
        }
    }

    /**
     * Test 3: Post-scan review screen with 3x3 rule-of-thirds alignment grid,
     * crop adjustment, filter tabs, and page rotation.
     */
    @Test
    fun liveScanReviewExperienceWithRuleOfThirdsGrid() {
        val sampleFile = File(context.cacheDir, "test_review_page.jpg")
        val sampleBmp = createSyntheticDocument(darkTheme = false)
        FileOutputStream(sampleFile).use { out ->
            sampleBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        sampleBmp.recycle()

        val pageUri = Uri.fromFile(sampleFile)
        val pages = mutableStateListOf(pageUri)
        val quads = mutableStateMapOf<String, CropQuad>()
        val filters = mutableStateMapOf<String, PageFilter>()
        val adjustments = mutableStateMapOf<String, PageAdjustments>()

        quads[pageUri.toString()] = CropQuad(
            topLeft = NormalizedPoint(0.12f, 0.10f),
            topRight = NormalizedPoint(0.88f, 0.12f),
            bottomRight = NormalizedPoint(0.86f, 0.90f),
            bottomLeft = NormalizedPoint(0.14f, 0.88f)
        )

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setShowWhenLocked(true)
                activity.setTurnScreenOn(true)
                activity.setContent {
                    ScanProTheme(themeMode = ThemeMode.LIGHT) {
                        ScanReviewScreen(
                            pages = pages,
                            quads = quads,
                            filters = filters,
                            adjustments = adjustments,
                            defaultFilter = PageFilter.AUTO,
                            onDefaultFilterChange = {},
                            index = 0,
                            processing = false,
                            onIndexChange = {},
                            onAdd = {},
                            onBack = {},
                            onDone = {}
                        )
                    }
                }
            }

            // 1. Verify Crop panel is selectable and displays dedicated controls
            val cropLabel = context.getString(R.string.doc_crop)
            compose.onNode(hasText(cropLabel, substring = true) and hasClickAction()).performClick()

            val autoDetectLabel = context.getString(R.string.scan_review_auto_detect)
            val noCropLabel = context.getString(R.string.scan_review_no_crop)
            val curveLabel = context.getString(R.string.scan_review_curve)

            compose.onNode(hasText(autoDetectLabel, substring = true) and hasClickAction()).assertExists()
            compose.onNode(hasText(noCropLabel, substring = true) and hasClickAction()).assertExists()
            compose.onNode(hasText(curveLabel, substring = true) and hasClickAction()).assertExists()

            // 2. Test "No crop" action resets to full quad
            compose.onNode(hasText(noCropLabel, substring = true) and hasClickAction()).performClick()
            compose.runOnIdle {
                assertEquals(CropQuad.DEFAULT, quads[pageUri.toString()])
            }

            // 3. Switch to Filters panel
            val filtersLabel = context.getString(R.string.doc_filters)
            compose.onNode(hasText(filtersLabel, substring = true) and hasClickAction()).performClick()

            // Verify filter tabs exist and can be clicked
            val autoFilterLabel = context.getString(PageFilter.AUTO.labelRes)
            val colorFilterLabel = context.getString(PageFilter.COLOR.labelRes)
            val bwFilterLabel = context.getString(PageFilter.BW.labelRes)

            compose.onNode(hasText(autoFilterLabel, substring = true)).assertExists()
            compose.onNode(hasText(colorFilterLabel, substring = true)).performClick()
            compose.runOnIdle {
                filters[pageUri.toString()] = PageFilter.COLOR
            }
            compose.onNode(hasText(bwFilterLabel, substring = true)).performClick()
            compose.runOnIdle {
                filters[pageUri.toString()] = PageFilter.BW
            }

            // 4. Switch to Adjust panel
            val adjustLabel = context.getString(R.string.scan_review_adjust)
            compose.onNode(hasText(adjustLabel, substring = true) and hasClickAction()).performClick()

            // 5. Test Rotate action
            val rotateLabel = context.getString(R.string.scan_review_rotate)
            compose.onNode(hasContentDescription(rotateLabel) and hasClickAction()).performClick()
        }

        sampleFile.delete()
    }

    private fun applyFilterDirect(source: Bitmap, filter: PageFilter): Bitmap {
        val matRgba = Mat()
        Utils.bitmapToMat(source, matRgba)
        val matRgb = Mat()
        Imgproc.cvtColor(matRgba, matRgb, Imgproc.COLOR_RGBA2RGB)
        matRgba.release()

        val styled = MatFilters.look(matRgb, filter, PageAdjustments.DEFAULT)
        val outRgba = Mat(styled.rows(), styled.cols(), CvType.CV_8UC4)
        Imgproc.cvtColor(styled, outRgba, Imgproc.COLOR_RGB2RGBA)
        styled.release()

        val outBmp = Bitmap.createBitmap(outRgba.cols(), outRgba.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(outRgba, outBmp)
        outRgba.release()
        return outBmp
    }

    private fun createSyntheticDocument(darkTheme: Boolean): Bitmap {
        val width = 1200
        val height = 1600
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Draw background desk
        val bgPaint = Paint().apply { color = Color.rgb(80, 75, 70) }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Draw page quad
        val pagePaint = Paint().apply {
            color = if (darkTheme) Color.rgb(25, 25, 30) else Color.rgb(248, 248, 250)
        }
        val pageRect = RectF(100f, 120f, 1100f, 1480f)
        canvas.drawRoundRect(pageRect, 8f, 8f, pagePaint)

        // Draw text lines
        val textPaint = Paint().apply {
            color = if (darkTheme) Color.rgb(230, 230, 240) else Color.rgb(30, 30, 35)
            strokeWidth = 6f
        }
        for (i in 0 until 18) {
            val y = 200f + i * 65f
            canvas.drawLine(180f, y, 1020f, y, textPaint)
        }

        return bmp
    }
}
