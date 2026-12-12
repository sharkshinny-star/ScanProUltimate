package com.example.scanpro.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeBodyTest {
    @Test
    fun appLockHidesTheDetailUnlessTheNoticeIsOptedOut() {
        assertEquals("Open to see", noticeBody("3 documents", "Open to see", neutralWhenLocked = true, appLockOn = true))
        assertEquals("3 documents", noticeBody("3 documents", "Open to see", neutralWhenLocked = true, appLockOn = false))
        assertEquals("3 documents", noticeBody("3 documents", "Open to see", neutralWhenLocked = false, appLockOn = true))
    }
}
