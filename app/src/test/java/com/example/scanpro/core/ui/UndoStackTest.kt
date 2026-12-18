package com.example.scanpro.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** A7: the shared snapshot Undo stack. */
class UndoStackTest {
    private data class Doc(val boxes: List<Int>, val colour: String)

    @Test fun fiftyMixedActionsUndoneReturnTheStartAndRedoneReturnTheEnd() {
        val start = Doc(listOf(1, 2, 3), "black")
        var stack = UndoStack(start)
        val random = Random(7)
        var steps = 0
        // 50 mixed actions: add, remove, recolour, and drags that change many frames and commit as one step.
        repeat(50) { i ->
            val now = stack.current
            stack = when (i % 4) {
                0 -> stack.push(now.copy(boxes = now.boxes + random.nextInt(100) + 100))
                1 -> stack.push(now.copy(boxes = if (now.boxes.size > 1) now.boxes.drop(1) else now.boxes + 7))
                2 -> stack.push(now.copy(colour = "c$i"))
                else -> {
                    val before = now
                    var s = stack
                    repeat(5) { f -> s = s.replace(s.current.copy(boxes = s.current.boxes.map { it + f + 1 })) }
                    s.commitFrom(before)
                }
            }
            steps++
        }
        val end = stack.current
        assertEquals(50, stack.undoSteps)
        repeat(50) { stack = stack.undo() }
        assertEquals(start, stack.current)
        assertFalse(stack.canUndo)
        repeat(50) { stack = stack.redo() }
        assertEquals(end, stack.current)
        assertFalse(stack.canRedo)
        assertEquals(50, steps)
    }

    @Test fun keepsAtMostFiftyStepsAndDropsTheOldest() {
        var stack = UndoStack(0)
        (1..60).forEach { stack = stack.push(it) }
        assertEquals(50, stack.undoSteps)
        repeat(60) { stack = stack.undo() }
        assertEquals(10, stack.current)
    }

    @Test fun aChangeAfterUndoClearsRedoAndNoOpsAddNoStep() {
        var stack = UndoStack("a").push("b").push("c").undo()
        assertTrue(stack.canRedo)
        stack = stack.push("d")
        assertFalse(stack.canRedo)
        assertEquals(2, stack.undoSteps)
        assertEquals(stack, stack.push("d"))
        assertEquals(2, stack.replace("x").replace("d").commitFrom("d").undoSteps)
    }

    @Test fun snapshotsRestoreTheSameStack() {
        val stack = UndoStack(1).push(2).push(3).push(4).undo()
        val (snapshots, index) = stack.snapshots()
        val back = UndoStack.restore(snapshots, index)
        assertEquals(3, back.current)
        assertEquals(stack.undoSteps, back.undoSteps)
        assertEquals(4, back.redo().current)
        assertEquals(1, back.undo().undo().current)
    }
}
