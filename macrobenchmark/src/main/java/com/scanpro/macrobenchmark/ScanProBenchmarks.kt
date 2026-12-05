package com.scanpro.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three numbers of T88, on the release app (com.scanpro.android). Needs a connected phone; the document scan must not be
 * mid-way and the phone should be charged and idle. The app is compiled the way a Play install is
 * ([CompilationMode.Partial] with the shipped baseline profile) so figures match what users get.
 */
@RunWith(AndroidJUnit4::class)
class ScanProBenchmarks {
    @get:Rule
    val rule = MacrobenchmarkRule()

    /** 1. Cold start: process start to first frame (timeToInitialDisplayMs), 5 iterations. */
    @Test
    fun coldStart() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = SHIPPED,
        startupMode = StartupMode.COLD,
        iterations = 5,
        setupBlock = { pressHome() }
    ) {
        startActivityAndWait()
    }

    /** 2. Files scroll: frame times (frameDurationCpuMs, frameOverrunMs percentiles) while the list is flung both ways. */
    @Test
    fun filesScroll() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = SHIPPED,
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            tapIfShown("Skip")
            tapIfShown("Files")
            device.waitForIdle()
        }
    ) {
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(3) {
            device.swipe(width / 2, height * 3 / 4, width / 2, height / 4, 20)
            device.swipe(width / 2, height / 4, width / 2, height * 3 / 4, 20)
        }
    }

    /**
     * 3. Shutter to review: the app's trace section `ScanPro.shutterToReview` (shutter press until the review screen is
     * composed). The journey takes one page and taps Done straight away, so the section includes the photo being saved
     * and the tap on Done (a few tens of ms of UiAutomator). `ScanPro.shutterToPage` (shutter until the page is added) is
     * reported as well. Needs a camera that can see something: aim the phone at a page before starting.
     */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun shutterToReview() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(
            TraceSectionMetric("ScanPro.shutterToReview", TraceSectionMetric.Mode.First),
            TraceSectionMetric("ScanPro.shutterToPage", TraceSectionMetric.Mode.First),
        ),
        compilationMode = SHIPPED,
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            device.executeShellCommand("pm grant $packageName android.permission.CAMERA")
            startActivityAndWait()
            tapIfShown("Skip")
            tapIfShown("Start scanning")
            tapIfShown("Got it")
            // The viewfinder is ready when the shutter button is there.
            device.wait(Until.hasObject(By.desc(SHUTTER)), TIMEOUT)
        }
    ) {
        device.findObject(By.desc(SHUTTER))?.click()
        // Done appears once the page is counted; it is the pill with the tick.
        device.wait(Until.hasObject(By.desc(DONE)), TIMEOUT)
        device.findObject(By.desc(DONE))?.click()
        // The review screen's own Save button shows when it is up.
        device.wait(Until.hasObject(By.text("Save")), TIMEOUT)
    }
}

private const val PACKAGE = "com.scanpro.android"
private const val TIMEOUT = 5_000L
private val SHIPPED = CompilationMode.Partial()
private const val SHUTTER = "Take photo"
private const val DONE = "Done"

private fun MacrobenchmarkScope.tapIfShown(text: String) {
    if (device.wait(Until.hasObject(By.text(text)), TIMEOUT)) {
        device.findObject(By.text(text))?.click()
        device.waitForIdle()
    }
}
