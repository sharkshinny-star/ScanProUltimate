package com.example.scanpro.scanner

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** S36 (#36): a discarded scan is kept for the whole Undo time, whatever happens to the message that offers Undo. */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscardUndoHoldTest {
    @get:Rule val temp = TemporaryFolder()
    @After fun clear() = ScanSessionClaims.clearForTests()

    private fun session(): File = temp.newFolder("session").also { File(it, "raw_1.jpg").writeText("photo") }

    @Test fun thePagesStayUntilTheWindowEndsThenAreDeleted() = runTest {
        val folder = session()
        val hold = DiscardUndoHold(this, 8_000L) { folder.deleteRecursively() }
        hold.hold("s1")
        assertTrue(ScanSessionClaims.isHeld("s1"))
        // A newer message replacing the Undo one changes nothing here: only time deletes the pages.
        advanceTimeBy(7_999L)
        assertTrue("still there just before the window ends", folder.exists())
        assertTrue(ScanSessionClaims.isHeld("s1"))
        advanceTimeBy(2L)
        testScheduler.runCurrent()
        assertFalse("deleted when the window is over", folder.exists())
        assertFalse(ScanSessionClaims.isHeld("s1"))
        assertFalse(hold.isHolding("s1"))
    }

    @Test fun undoKeepsThePagesAndReleasesTheClaim() = runTest {
        val folder = session()
        val hold = DiscardUndoHold(this, 8_000L) { folder.deleteRecursively() }
        hold.hold("s1")
        advanceTimeBy(3_000L)
        hold.undo("s1")
        testScheduler.advanceUntilIdle()
        assertTrue(folder.exists())
        assertEquals(1, folder.listFiles()!!.size)
        assertFalse(ScanSessionClaims.isHeld("s1"))
    }

    @Test fun closingTheAppBeforeTheWindowEndsKeepsThePagesAndFreesTheClaim() {
        val folder = session()
        val dispatcher = StandardTestDispatcher()
        val scope = CoroutineScope(dispatcher)
        val hold = DiscardUndoHold(scope, 8_000L) { folder.deleteRecursively() }
        hold.hold("s1")
        scope.cancel()
        dispatcher.scheduler.advanceUntilIdle()
        // The timer is stopped with the screen's owner: nothing is lost, and the pages show again as "Not finished".
        assertTrue(folder.exists())
        assertFalse(ScanSessionClaims.isHeld("s1"))
    }
}
