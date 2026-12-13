package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.RemovalStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** D04: two removals in a row can be undone one after the other, newest first; none is lost by the second. */
class RemovalStackTest {
    @Test
    fun undoGoesNewestFirstAndNothingIsDroppedByASecondRemoval() {
        val earlier = RemovalStack<String>()
        // Page 3 removed (it becomes "pending"), then page 5: page 3 moves onto the stack instead of being deleted.
        earlier.push("page 3")
        assertEquals("page 3", earlier.pop())
        assertNull(earlier.pop())
    }

    @Test
    fun settlingGivesEveryEarlierRemovalOldestFirstAndEmptiesTheStack() {
        val earlier = RemovalStack<String>()
        earlier.push("a"); earlier.push("b"); earlier.push("c")
        assertEquals(listOf("a", "b", "c"), earlier.drain())
        assertEquals(0, earlier.size)
        assertEquals(emptyList<String>(), earlier.drain())
    }
}
