package com.example.scanpro.imaging

import org.opencv.android.OpenCVLoader

/**
 * Loads OpenCV's native library once. Loading takes a noticeable moment, so the app starts it on a
 * background thread once the main thread is first idle after launch (ScanProApplication.onCreate) instead of
 * blocking the first frame; anything that needs OpenCV calls [ensureLoaded] first. A caller that arrives before
 * that thread does the load itself, and one that arrives while the load is running waits for it (always off the
 * main thread).
 */
object OpenCvRuntime {
    // A load that throws (no library for this CPU, or a desktop JVM in tests where the vendored OpenCV is loaded
    // directly) reports "not loaded" like a failed initLocal(), instead of breaking the class that asked.
    private val loaded: Boolean by lazy { runCatching { OpenCVLoader.initLocal() }.getOrDefault(false) }

    fun ensureLoaded(): Boolean = loaded

    fun preloadInBackground() {
        Thread({ ensureLoaded() }, "opencv-init").start()
    }
}
