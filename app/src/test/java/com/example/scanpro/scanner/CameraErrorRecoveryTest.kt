package com.example.scanpro.scanner

import androidx.camera.core.CameraState
import org.junit.Assert.assertEquals
import org.junit.Test

/** R109: a passing stream error no longer drops live page detection for the rest of the process. */
class CameraErrorRecoveryTest {
    private val stream = CameraState.ERROR_STREAM_CONFIG

    @Test
    fun theFirstStreamErrorBindsTheSameSetupAgain() {
        val recovery = CameraErrorRecovery()
        assertEquals(CameraErrorRecovery.Step.RetrySame, recovery.onStateError(CameraSetup.FULL, hdCapture = false, errorCode = stream))
    }

    @Test
    fun aSecondStreamErrorStepsDown() {
        val recovery = CameraErrorRecovery()
        recovery.onStateError(CameraSetup.FULL, hdCapture = true, errorCode = stream)
        assertEquals(
            CameraErrorRecovery.Step.StepDown(CameraSetup.STANDARD_PHOTO),
            recovery.onStateError(CameraSetup.FULL, hdCapture = true, errorCode = stream)
        )
        // The smaller setup gets its own retry before stepping down again.
        assertEquals(CameraErrorRecovery.Step.RetrySame, recovery.onStateError(CameraSetup.STANDARD_PHOTO, hdCapture = true, errorCode = stream))
        assertEquals(
            CameraErrorRecovery.Step.StepDown(CameraSetup.TWO_STREAMS),
            recovery.onStateError(CameraSetup.STANDARD_PHOTO, hdCapture = true, errorCode = stream)
        )
    }

    @Test
    fun nothingSmallerOrAnotherErrorShowsTheError() {
        val recovery = CameraErrorRecovery()
        recovery.onStateError(CameraSetup.TWO_STREAMS, hdCapture = false, errorCode = stream)
        assertEquals(CameraErrorRecovery.Step.ShowError, recovery.onStateError(CameraSetup.TWO_STREAMS, hdCapture = false, errorCode = stream))
        assertEquals(
            CameraErrorRecovery.Step.ShowError,
            CameraErrorRecovery().onStateError(CameraSetup.FULL, hdCapture = false, errorCode = CameraState.ERROR_CAMERA_IN_USE)
        )
    }
}
