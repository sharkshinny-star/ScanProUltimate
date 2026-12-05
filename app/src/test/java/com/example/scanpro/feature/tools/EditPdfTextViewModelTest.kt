package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.EditTarget
import com.example.scanpro.feature.tools.edit.PageBox
import com.example.scanpro.feature.tools.edit.runsPastPageEdge
import com.example.scanpro.feature.tools.edit.target
import android.app.Application
import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R104: the changes and the Undo/Redo steps of Edit PDF text survive the system ending the app (a new view model from the saved state). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditPdfTextViewModelTest {
    private fun edit(index: Int, text: String, wrap: Boolean = false) =
        PdfTextEditor.Edit(page = 0, index = index, text = text, bold = false, italic = false, size = 12f, wrap = wrap, id = index)

    /** Process death: the saved state goes through a Parcel and a new handle is made from it, as the system does. */
    private fun afterProcessDeath(handle: SavedStateHandle): SavedStateHandle {
        val parcel = Parcel.obtain()
        parcel.writeBundle(handle.savedStateProvider().saveState())
        parcel.setDataPosition(0)
        val restored = parcel.readBundle(javaClass.classLoader) ?: Bundle()
        parcel.recycle()
        return SavedStateHandle.createHandle(restored, null)
    }

    @Test
    fun changesUndoAndRedoStepsComeBackInANewViewModel() {
        val handle = SavedStateHandle()
        val first = EditPdfTextViewModel(handle)
        first.begin("content://doc/1")
        first.commit(listOf(edit(0, "one")))
        first.commit(listOf(edit(0, "one"), edit(1, "two")))
        first.commit(listOf(edit(0, "one"), edit(1, "two"), edit(2, "three")))
        assertTrue(first.undo())

        val second = EditPdfTextViewModel(afterProcessDeath(handle))
        second.begin("content://doc/1")

        assertEquals(listOf("one", "two"), second.edits.map { it.text })
        assertEquals(2, second.history.size)
        assertEquals(1, second.undone.size)
        // The restored steps work: Undo goes on back, Redo forward again.
        assertTrue(second.undo())
        assertEquals(listOf("one"), second.edits.map { it.text })
        assertTrue(second.redo())
        assertTrue(second.redo())
        assertEquals(listOf("one", "two", "three"), second.edits.map { it.text })
        assertFalse(second.redo())
    }

    @Test
    fun aDifferentPdfOrAClosedEditorStartsAfresh() {
        val handle = SavedStateHandle()
        val first = EditPdfTextViewModel(handle)
        first.begin("content://doc/1")
        first.commit(listOf(edit(0, "one")))

        val otherHandle = afterProcessDeath(handle)
        val other = EditPdfTextViewModel(otherHandle)
        other.begin("content://doc/2")
        assertTrue(other.edits.isEmpty())
        assertTrue(other.history.isEmpty())

        other.commit(listOf(edit(0, "x")))
        other.clear()
        val closed = EditPdfTextViewModel(afterProcessDeath(otherHandle))
        assertTrue(closed.edits.isEmpty())
        assertTrue(closed.history.isEmpty())
    }

    @Test
    fun theSavedStepsStayWithinABudgetAndKeepTheNewest() {
        val handle = SavedStateHandle()
        val model = EditPdfTextViewModel(handle)
        model.begin("content://doc/1")
        var current = emptyList<PdfTextEditor.Edit>()
        repeat(40) { n ->
            current = current + edit(n, "x".repeat(500))
            model.commit(current)
        }
        val size = Parcel.obtain().let { parcel ->
            parcel.writeBundle(handle.savedStateProvider().saveState())
            parcel.dataSize().also { parcel.recycle() }
        }
        assertTrue("the saved state is $size bytes", size < 600_000)
        val restored = EditPdfTextViewModel(afterProcessDeath(handle))
        restored.begin("content://doc/1")
        assertEquals("the changes themselves are all kept", 40, restored.edits.size)
        assertTrue("the newest steps are kept", restored.history.isNotEmpty() && restored.history.last().size == 39)
    }

    @Test
    fun textThatRunsPastThePageEdgeIsFlaggedOnlyWhenItDoesNotWrap() {
        val target = EditTarget(0, 3, 3)
        val box = PageBox(target, left = 400f, top = 10f, right = 640f, bottom = 30f, changed = true)
        val plain = edit(3, "long text")
        assertTrue(runsPastPageEdge(listOf(box), listOf(plain), pageWidth = 595f))
        assertFalse("wrapping keeps it on the page", runsPastPageEdge(listOf(box), listOf(plain.copy(wrap = true)), 595f))
        assertFalse(runsPastPageEdge(listOf(box.copy(right = 590f)), listOf(plain), 595f))
        assertFalse("a line nobody changed is the PDF's own", runsPastPageEdge(listOf(box.copy(changed = false)), emptyList(), 595f))
    }
}
