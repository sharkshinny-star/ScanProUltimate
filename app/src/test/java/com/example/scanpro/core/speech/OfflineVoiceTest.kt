package com.example.scanpro.core.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineVoiceTest {
    @Test fun anOnDeviceVoiceMaySpeak() = assertTrue(isOfflineVoice(false))
    @Test fun aNetworkVoiceIsRefused() = assertFalse(isOfflineVoice(true))
    @Test fun anUnknownVoiceKeepsTheOldBehaviour() = assertTrue(isOfflineVoice(null))
}
