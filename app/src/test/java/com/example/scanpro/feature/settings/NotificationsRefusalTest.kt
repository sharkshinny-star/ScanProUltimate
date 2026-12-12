package com.example.scanpro.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationsRefusalTest {
    @Test
    fun opensSystemSettingsOnlyForRowTapRefusedWithoutRationale() {
        for (granted in listOf(false, true)) for (rationale in listOf(false, true)) for (fromRow in listOf(false, true)) {
            val expected = fromRow && !granted && !rationale
            assertEquals(
                "granted=$granted rationale=$rationale fromRow=$fromRow",
                expected,
                notificationsAfterRefusal(granted, rationale, fromRow)
            )
        }
        assertEquals(true, notificationsAfterRefusal(granted = false, rationale = false, fromRow = true))
    }
}
