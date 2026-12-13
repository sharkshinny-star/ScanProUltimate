package com.example.scanpro.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R214: a deleted result waits for Undo outside the screen, so a rotation keeps it and leaving the app still deletes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingResultDeleteTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = ToolResultsStore(context)
    // Unconfined runs each step at once, in call order, like the one-at-a-time worker the app uses.
    private val pending = PendingResultDelete(store, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    private fun result(name: String): File =
        store.keep(File(context.cacheDir, "exports").apply { mkdirs() }.let { File(it, name).apply { writeText("%PDF-1.4") } })

    private fun listed() = store.items.value.map { it.name }

    @Test fun deleteHidesAtOnceAndUndoBringsItBack() {
        val a = result("a.pdf")
        pending.start(a)
        assertEquals(emptyList<String>(), listed())
        assertTrue("deleted before Undo had its chance", a.exists())
        pending.undo(a)
        assertNull(pending.pending.value)
        assertEquals(listOf("a.pdf"), listed())
    }

    @Test fun settlingAfterTheMessageDeletesTheFile() {
        val a = result("a.pdf")
        pending.start(a)
        pending.settle(a)
        assertFalse(a.exists())
        store.refresh()
        assertEquals(emptyList<String>(), listed())
    }

    @Test fun aSecondDeleteSettlesTheFirstAndALateAnswerCannotSettleTheSecond() {
        val a = result("a.pdf")
        val b = result("b.pdf")
        pending.start(a)
        pending.start(b)
        assertFalse("the first delete was not settled", a.exists())
        pending.settle(a) // the first message's answer arriving late
        assertTrue("a late answer deleted the newer result", b.exists())
        assertEquals(b, pending.pending.value)
        pending.undo(b)
        assertEquals(listOf("b.pdf"), listed())
    }
}
