package com.example.scanpro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingQueueTest {
    @Test
    fun `a second item waits behind the first instead of replacing it (audit R287)`() {
        val queue = IncomingQueue<String>()
        queue.add("a.pdf")
        queue.add("b.pdf")
        assertEquals("a.pdf", queue.head)
        queue.pop()
        assertEquals("b.pdf", queue.head)
        queue.pop()
        assertNull(queue.head)
    }

    @Test
    fun `popping an empty queue is harmless`() {
        val queue = IncomingQueue<String>()
        queue.pop()
        assertNull(queue.head)
    }

    @Test
    fun `photo batches that arrive before the review opens are joined, without repeats`() {
        assertEquals(listOf("1", "2", "3"), mergePhotoBatches(listOf("1", "2"), listOf("2", "3")))
        assertEquals(listOf("1"), mergePhotoBatches(null, listOf("1")))
    }
}
