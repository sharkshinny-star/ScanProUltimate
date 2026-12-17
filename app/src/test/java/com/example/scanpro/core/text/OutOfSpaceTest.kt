package com.example.scanpro.core.text

import com.example.scanpro.R
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A full phone is told plainly in tools and background jobs, not with the system's English line. */
class OutOfSpaceTest {
    private val full = IOException("write failed: ENOSPC (No space left on device)")

    @Test
    fun theSystemsFullDiskErrorIsRecognisedAnywhereInTheChain() {
        assertTrue(isOutOfSpace(full))
        assertTrue(isOutOfSpace(IOException("No space left on device")))
        assertTrue(isOutOfSpace(RuntimeException("could not save", IOException("copy failed", full))))
    }

    @Test
    fun aFullDatabaseIsRecognisedToo() {
        assertTrue(isOutOfSpace(android.database.sqlite.SQLiteFullException("database or disk is full")))
        assertTrue(isOutOfSpace(RuntimeException("database or disk is full (code 13 SQLITE_FULL)")))
        assertTrue(isOutOfSpace(IllegalStateException("save failed", android.database.sqlite.SQLiteFullException())))
        assertEquals(R.string.err_no_space, outOfSpaceMessageRes(android.database.sqlite.SQLiteFullException()))
    }

    @Test
    fun otherErrorsAreNotMistakenForIt() {
        assertFalse(isOutOfSpace(IOException("Backup is damaged")))
        assertFalse(isOutOfSpace(IllegalStateException("Index 3 out of bounds for length 3")))
        assertFalse(isOutOfSpace(IllegalStateException()))
    }

    @Test
    fun theMessageIsThePlainOneOnlyForAFullPhone() {
        assertEquals(R.string.err_no_space, outOfSpaceMessageRes(full))
        assertNull(outOfSpaceMessageRes(IOException("Backup is damaged")))
    }
}

/** Running out of memory shows the plain message instead of the runtime's "Failed to allocate" line (T3). */
class OutOfMemoryMessageTest {
    @Test
    fun outOfMemoryAnywhereInTheChainGetsThePlainMessage() {
        val oom = OutOfMemoryError("Failed to allocate a 268435468 byte allocation with 25165824 free bytes")
        assertTrue(isOutOfMemory(oom))
        assertTrue(isOutOfMemory(java.io.IOException("could not read page 3", oom)))
        assertEquals(R.string.msg_tools_out_of_memory, outOfSpaceMessageRes(oom))
        assertEquals(R.string.msg_tools_out_of_memory, outOfSpaceMessageRes(RuntimeException("render failed", oom)))
    }

    @Test
    fun aFullPhoneStillWinsAndOtherErrorsKeepTheirOwnText() {
        val full = java.io.IOException("write failed: ENOSPC (No space left on device)")
        assertEquals(R.string.err_no_space, outOfSpaceMessageRes(RuntimeException(full)))
        assertFalse(isOutOfMemory(IllegalStateException("Index 3 out of bounds for length 3")))
        assertNull(outOfSpaceMessageRes(IllegalStateException("Index 3 out of bounds for length 3")))
    }
}
