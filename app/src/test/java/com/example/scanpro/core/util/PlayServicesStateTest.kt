package com.example.scanpro.core.util

import com.google.android.gms.common.ConnectionResult
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only a phone without Play services is told that it does not have them. */
class PlayServicesStateTest {
    @Test fun everyAnswerOfGooglesCheckHasItsState() {
        assertEquals(PlayServicesState.READY, playServicesStateOf(ConnectionResult.SUCCESS))
        assertEquals(PlayServicesState.MISSING, playServicesStateOf(ConnectionResult.SERVICE_MISSING))
        assertEquals(PlayServicesState.NEEDS_USER, playServicesStateOf(ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED))
        assertEquals(PlayServicesState.NEEDS_USER, playServicesStateOf(ConnectionResult.SERVICE_DISABLED))
        assertEquals(PlayServicesState.MISSING, playServicesStateOf(ConnectionResult.SERVICE_INVALID))
        assertEquals(PlayServicesState.UPDATING, playServicesStateOf(ConnectionResult.SERVICE_UPDATING))
    }
}
