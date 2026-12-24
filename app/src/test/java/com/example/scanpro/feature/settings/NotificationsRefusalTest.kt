package com.example.scanpro.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsRefusalTest {
    @Test
    fun opensSystemSettingsOnlyWhenRefusedWithoutRationaleBeforeOrAfter() {
        for (granted in listOf(false, true)) for (before in listOf(false, true)) for (after in listOf(false, true)) {
            assertEquals(
                "granted=$granted before=$before after=$after",
                !granted && !before && !after,
                shouldOpenSettingsAfterDenial(before, after, granted, tookMillis = 80)
            )
        }
    }

    @Test
    fun secondRefusalInAShownDialogStaysPut() {
        // R259: the dialog was shown (rationale true before); "Don't allow" again leaves no rationale afterwards.
        assertFalse(shouldOpenSettingsAfterDenial(rationaleBefore = true, rationaleAfter = false, granted = false, tookMillis = 80))
    }

    @Test
    fun firstRefusalStaysPut() {
        assertFalse(shouldOpenSettingsAfterDenial(rationaleBefore = false, rationaleAfter = true, granted = false, tookMillis = 80))
    }

    @Test
    fun permanentRefusalWithNoDialogOpensSettings() {
        assertTrue(shouldOpenSettingsAfterDenial(rationaleBefore = false, rationaleAfter = false, granted = false, tookMillis = 80))
    }

    @Test
    fun grantedNeverOpensSettings() {
        assertFalse(shouldOpenSettingsAfterDenial(rationaleBefore = false, rationaleAfter = false, granted = true, tookMillis = 80))
    }

    @Test
    fun firstDialogClosedWithoutAChoiceStaysPut() {
        // Back on the first dialog gives the same three values as a permanent refusal; only the time taken differs.
        assertFalse(shouldOpenSettingsAfterDenial(rationaleBefore = false, rationaleAfter = false, granted = false, tookMillis = 3000))
        assertFalse(
            shouldOpenSettingsAfterDenial(
                rationaleBefore = false, rationaleAfter = false, granted = false, tookMillis = SILENT_REFUSAL_MILLIS
            )
        )
    }
}
