package com.example.scanpro.scanner

import androidx.camera.core.CameraState

/**
 * How much the scanner asks of the camera, stepped down when a phone's camera cannot deliver it (F308).
 *
 * The scanner runs three camera streams at once: the preview, the photo, and the frames for live page detection. Android
 * promises that combination on every phone, but some cameras' drivers on budget and older phones from several makers
 * refuse it all the same: CameraX then rejects the request outright, or the camera reports that configuring its streams
 * failed. Before, the scanner showed "Camera couldn't open" and stayed dark. Now it steps down: first without HD's
 * high-resolution photos, then with two streams only (the preview and what the current mode needs). Each step is kept
 * for the rest of the process, so the scanner opens straight into a setup this phone can run the next time.
 */
internal enum class CameraSetup {
    /** Preview, the photo at the chosen size (HD's high-resolution mode when it is on) and live page detection. */
    FULL,

    /** As [FULL], with the standard 12 MP photo: high-resolution photos combine with fewer streams on some cameras. */
    STANDARD_PHOTO,

    /**
     * The preview and one more stream: the photo when scanning pages, the detection frames in QR mode. Pages have no live
     * outline or auto-capture here, but each photo is still searched for its page and cropped once it is taken.
     */
    TWO_STREAMS;

    /** Whether HD's high-resolution photo may be asked for. */
    val highResolution: Boolean get() = this == FULL

    /** Whether the photo, the preview and the detection frames all run together. */
    val allStreams: Boolean get() = this != TWO_STREAMS

    /** The next setup down after this one failed, or null when nothing smaller is left. A step that would change nothing is skipped. */
    fun next(hdCapture: Boolean): CameraSetup? = when (this) {
        FULL -> if (hdCapture) STANDARD_PHOTO else TWO_STREAMS
        STANDARD_PHOTO -> TWO_STREAMS
        TWO_STREAMS -> null
    }

    companion object {
        /** The setup this process found to work; the scanner starts from it each time it opens. */
        @Volatile
        var working: CameraSetup = FULL

        /** Binding failures a smaller setup can get past: CameraX found no stream combination the camera supports. */
        fun canStepDownFrom(error: Throwable): Boolean = error is IllegalArgumentException

        /** Camera errors a smaller setup can get past: the camera's driver refused to configure the streams. */
        fun canStepDownFrom(errorCode: Int): Boolean = errorCode == CameraState.ERROR_STREAM_CONFIG
    }
}
