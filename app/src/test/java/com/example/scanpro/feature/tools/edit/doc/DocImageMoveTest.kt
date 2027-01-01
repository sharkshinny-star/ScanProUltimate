package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.ImageLock
import com.example.scanpro.imaging.doc.TextBlock
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import com.example.scanpro.imaging.doc.changedImages
import com.example.scanpro.imaging.doc.image
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A picture in hand, without the screen: where a drag may take it ([DocImageMove]), and the steps the view model keeps
 * for it (each move, resize, replacement and deletion is one Undo step, kept with the text's steps in [DocSnapshot]).
 */
class DocImageMoveTest {
    private val box = DocRect(100f, 300f, 300f, 450f)
    private val w = 595f
    private val h = 842f

    private fun modelWithPictures(): DocModel = DocEditTestKit.model().let { m ->
        m.copy(pages = m.pages.map { p ->
            if (p.index != 0) p
            else p.copy(images = listOf(DocImage(0, box), DocImage(1, DocRect(350f, 300f, 450f, 380f), ImageLock.CLIPPED), DocImage(2, DocRect(72f, 500f, 172f, 560f))))
        })
    }

    private fun vm() = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(modelWithPictures()) }

    @Test fun aMoveKeepsThePictureWholeOnThePage() {
        assertEquals(DocRect(130f, 280f, 330f, 430f), DocImageMove.moved(box, 30f, -20f, w, h))
        assertEquals(DocRect(0f, 0f, 200f, 150f), DocImageMove.moved(box, -500f, -900f, w, h))
        assertEquals(DocRect(395f, 692f, 595f, 842f), DocImageMove.moved(box, 900f, 900f, w, h))
    }

    @Test fun aCornerDragResizesWithTheProportionsKeptAndTheOppositeCornerStill() {
        for (corner in 0..3) {
            val left = corner == DocImageMove.TOP_LEFT || corner == DocImageMove.BOTTOM_LEFT
            val top = corner == DocImageMove.TOP_LEFT || corner == DocImageMove.TOP_RIGHT
            // Outwards by a quarter of the diagonal.
            val r = DocImageMove.resized(box, corner, if (left) -50f else 50f, if (top) -37.5f else 37.5f, w, h)
            assertEquals("corner $corner", 250f, r.width, 0.01f); assertEquals(187.5f, r.height, 0.01f)
            assertEquals(box.width / box.height, r.width / r.height, 0.0001f)
            assertEquals(if (left) box.right else box.left, if (left) r.right else r.left, 0.01f)
            assertEquals(if (top) box.bottom else box.top, if (top) r.bottom else r.top, 0.01f)
        }
        // A drag across the diagonal changes nothing; one straight along a side counts for its share of the diagonal.
        assertEquals(box, DocImageMove.resized(box, DocImageMove.BOTTOM_RIGHT, 30f, -40f, w, h))
        val wider = DocImageMove.resized(box, DocImageMove.BOTTOM_RIGHT, 100f, 0f, w, h)
        assertEquals(box.width / box.height, wider.width / wider.height, 0.0001f)
        assertTrue(wider.width > box.width && wider.width < box.width + 100f)
    }

    @Test fun aResizeStopsAtThePagesEdgeAndAtTwelvePoints() {
        val big = DocImageMove.resized(box, DocImageMove.BOTTOM_RIGHT, 5000f, 5000f, w, h)
        assertEquals(box.width / box.height, big.width / big.height, 0.0001f)
        assertTrue(big.right <= w + 0.01f && big.bottom <= h + 0.01f)
        assertEquals(w, big.right, 0.01f)
        val small = DocImageMove.resized(box, DocImageMove.BOTTOM_RIGHT, -5000f, -5000f, w, h)
        assertEquals(DocImageMove.MIN_SIDE, small.height, 0.01f)
        assertEquals(box.width / box.height, small.width / small.height, 0.0001f)
        assertEquals(box.left, small.left, 0.01f); assertEquals(box.top, small.top, 0.01f)
    }

    @Test fun aReplacementIsFittedInTheOldPicturesBoxWithItsOwnProportions() {
        assertEquals(DocRect(125f, 300f, 275f, 450f), DocImageMove.fitted(box, 1f))
        assertEquals(DocRect(100f, 325f, 300f, 425f), DocImageMove.fitted(box, 2f))
        assertEquals(box, DocImageMove.fitted(box, box.width / box.height))
    }

    @Test fun onlyAPictureThatCanBeChangedIsTakenInHand() {
        val vm = vm()
        assertTrue(vm.selectImage(0, 0)); assertEquals(0 to 0, vm.picture)
        assertFalse("clipped", vm.selectImage(0, 1)); assertEquals(0 to 0, vm.picture)
        assertFalse("not there", vm.selectImage(0, 9))
        vm.focusBlock(0, 1)
        assertNull("typing lets the picture go", vm.picture)
        assertTrue(vm.selectImage(0, 2)); assertNull("and a picture in hand ends the typing", vm.focus)
        vm.dropImage(); assertNull(vm.picture)
    }

    @Test fun everyStepWithAPictureIsUndoneAndRedone() {
        val vm = vm()
        assertFalse(vm.hasChanges)
        vm.selectImage(0, 0)
        val moved = DocRect(120f, 320f, 320f, 470f)
        vm.placeImage(0, 0, moved)
        val smaller = DocRect(120f, 320f, 220f, 395f)
        vm.placeImage(0, 0, smaller)
        vm.replaceImage(0, 0, "/tmp/new.jpg", DocRect(120f, 320f, 195f, 395f))
        vm.deleteImage(0, 0)
        assertTrue(vm.model!!.image(0, 0)!!.deleted); assertNull("a deleted picture is let go", vm.picture)
        assertTrue(vm.hasChanges)
        vm.undo(); assertEquals("/tmp/new.jpg", vm.model!!.image(0, 0)!!.replacement); assertFalse(vm.model!!.image(0, 0)!!.deleted)
        vm.undo(); assertEquals(smaller, vm.model!!.image(0, 0)!!.rect); assertNull(vm.model!!.image(0, 0)!!.replacement)
        vm.undo(); assertEquals(moved, vm.model!!.image(0, 0)!!.rect)
        vm.undo(); assertEquals(box, vm.model!!.image(0, 0)!!.rect); assertFalse(vm.hasChanges); assertFalse(vm.canUndo)
        repeat(4) { vm.redo() }
        assertTrue(vm.model!!.image(0, 0)!!.deleted); assertFalse(vm.canRedo)
        // Putting it down where it already is, or changing one that is locked or gone, is no step.
        vm.undo()
        val steps = vm.snapshot()!!.models.size
        vm.placeImage(0, 0, vm.model!!.image(0, 0)!!.rect); vm.placeImage(0, 1, moved); vm.deleteImage(0, 1)
        assertEquals(steps, vm.snapshot()!!.models.size)
    }

    @Test fun pictureStepsAreKeptWithTheTextsAndComeBack() {
        val vm = vm()
        vm.focusBlock(0, 1); vm.typed(0, 1, "Typed first"); vm.blur()
        vm.placeImage(0, 0, DocRect(120f, 320f, 320f, 470f))
        vm.replaceImage(0, 2, "/data/pictures/new.png", DocRect(72f, 500f, 132f, 560f))
        vm.deleteImage(0, 0)
        vm.undo()
        val kept = vm.snapshot()!!
        assertFalse(kept.isEmpty)
        val back = DocSnapshot.decode(kept.encode(), modelWithPictures())!!
        assertEquals(kept.index, back.index); assertEquals(kept.models.size, back.models.size)
        kept.models.zip(back.models).forEach { (a, b) -> assertEquals(a.pages.map { it.images }, b.pages.map { it.images }) }
        assertEquals("Typed first", back.current.textBlock(0, 1)!!.text)
        assertEquals("/data/pictures/new.png", back.current.image(0, 2)!!.replacement)
        assertTrue(back.models.last().image(0, 0)!!.deleted)
        assertEquals(listOf(0 to 0, 0 to 2), back.current.changedImages(back.original).map { it.first to it.second.id })
        // A change to a picture alone is something to save.
        val only = vm().also { it.placeImage(0, 0, DocRect(120f, 320f, 320f, 470f)) }.snapshot()!!
        assertFalse(only.isEmpty)
        assertFalse(DocSnapshot.decode(only.encode(), modelWithPictures())!!.isEmpty)
    }

    @Test fun aKeptPictureStepIsLeftOutWhenThePagesPictureIsNoLongerTheSameOne() {
        val kept = vm().also { it.deleteImage(0, 0) }.snapshot()!!.encode()
        assertTrue(DocSnapshot.decode(kept, modelWithPictures())!!.current.image(0, 0)!!.deleted)
        fun withPictureAt(rect: DocRect) = modelWithPictures().let { m ->
            m.copy(pages = m.pages.map { p -> if (p.index != 0) p else p.copy(images = p.images.map { if (it.id == 0) it.copy(rect = rect) else it }) })
        }
        // The PDF was changed since: the page's first picture is another one, somewhere else. It is not deleted.
        val other = DocSnapshot.decode(kept, withPictureAt(DocRect(300f, 600f, 400f, 700f)))!!
        assertFalse(other.current.image(0, 0)!!.deleted); assertTrue(other.isEmpty)
        // Within a point it is the same picture.
        assertTrue(DocSnapshot.decode(kept, withPictureAt(DocRect(box.left + 0.6f, box.top - 0.6f, box.right + 0.6f, box.bottom - 0.6f)))!!.current.image(0, 0)!!.deleted)
        // A step kept without where the picture was cannot be checked: left out too.
        assertFalse(DocSnapshot.decode(kept.replace("\"was\"", "\"wasnt\""), modelWithPictures())!!.current.image(0, 0)!!.deleted)
    }

    @Test fun stepsKeptBeforeTheBlocksWereRenumberedFindTheirBlocksByTheirWords() {
        // The page as it was numbered when the steps were kept (blocks 1 and 2), and as it is numbered now that the cells
        // of a table before them have numbers: the same words are blocks 3 and 7.
        val then = DocEditTestKit.model()
        fun numbered(m: DocModel, first: Int, second: Int) =
            m.copy(pages = m.pages.map { p -> p.copy(blocks = p.blocks.map { b -> (b as TextBlock).copy(id = if (b.id == 1) first else second) }) })
        val now = numbered(then, 3, 7)
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(then) }
        vm.typed(0, 2, "Second block, changed")
        // A block the person added: it had the number 3, which is now the first block's.
        val added = vm.newBlock(0, 72f, 300f, 200f, DocEditTestKit.body)!!
        assertEquals(3, added)
        vm.typed(0, added, "Added words"); vm.blur()
        val current = vm.snapshot()!!.encode()
        val old = DocEditTestKit.stepsOfOldVersion(current, 2)
        val back = DocSnapshot.decode(old, now)!!
        assertEquals("Second block, changed", back.current.textBlock(0, 7)!!.text)
        assertEquals("the first block is not written over", DocEditTestKit.FIRST, back.current.textBlock(0, 3)!!.text)
        val addedNow = back.current.pages[0].editBlocks.single { it.text == "Added words" }
        assertTrue("a number nothing else has: ${addedNow.id}", addedNow.id > 7)
        assertEquals(3, back.current.pages[0].editBlocks.size)
        assertEquals(kept(back), kept(DocSnapshot.decode(old, now)!!))
        // A block whose words the PDF no longer has is left out, not put on another block.
        val changed = now.copy(pages = now.pages.map { p -> p.copy(blocks = p.blocks.map { b -> (b as TextBlock).let { if (it.id == 7) it.copy(sourceSpans = listOf(99)) else it } }) })
        val skipped = DocSnapshot.decode(old, changed)!!
        assertEquals("Second block", skipped.current.textBlock(0, 7)!!.text)
        assertEquals(DocEditTestKit.FIRST, skipped.current.textBlock(0, 3)!!.text)
        // Steps kept by this version go by number, as before.
        val same = DocSnapshot.decode(current, then)!!
        assertEquals("Second block, changed", same.current.textBlock(0, 2)!!.text); assertEquals("Added words", same.current.textBlock(0, 3)!!.text)
        // But not when the PDF was read in another way since (F1054): nothing is written over, and nothing typed is lost.
        val other = DocSnapshot.decode(current, now)!!.current
        assertEquals(DocEditTestKit.FIRST, other.textBlock(0, 3)!!.text); assertEquals("Second block, changed", other.textBlock(0, 7)!!.text)
        assertTrue(other.pages[0].editBlocks.single { it.text == "Added words" }.id > 7)
    }

    private fun kept(s: DocSnapshot) = s.models.map { m -> m.pages.map { p -> p.editBlocks.map { it.id to it.text } } }

    /** F1058: text that ran past its page is put on the next one while the chooser is open; the copy read then takes the steps' place. */
    @Test fun aPictureChosenWhileAWorkingCopyIsWrittenWaitsForThatToo() = runBlocking {
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(modelWithPictures()) }
        val chosen = File.createTempFile("chosen", ".jpg").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        val writing = java.util.concurrent.atomic.AtomicBoolean(true)
        val put = async(Dispatchers.Default) { DocImagePick.put(vm, 0, 0, chosen to 2f) { writing.get() } }
        delay(250)
        assertFalse("it waits for the copy", put.isCompleted)
        vm.rebuilt("file:///step_1.pdf", modelWithPictures(), null)
        writing.set(false)
        assertTrue(put.await())
        assertEquals("in the document that is there now", chosen.path, vm.model!!.image(0, 0)!!.replacement)
        assertTrue(vm.hasChanges)
        chosen.delete()
        kotlin.Unit
    }

    @Test fun aPictureChosenWhileTheDocumentIsStillBeingReadWaitsForIt() = runBlocking {
        // The app was ended while the phone's picture chooser was open: the choice arrives before the PDF is read again.
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf") }
        val chosen = File.createTempFile("chosen", ".jpg").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        val put = async(Dispatchers.Default) { DocImagePick.put(vm, 0, 0, chosen to 2f) }
        delay(250)
        assertFalse("it waits for the document", put.isCompleted)
        vm.loaded(modelWithPictures())
        assertTrue(put.await())
        assertEquals(chosen.path, vm.model!!.image(0, 0)!!.replacement)
        assertEquals(DocImageMove.fitted(box, 2f), vm.model!!.image(0, 0)!!.rect)
        assertTrue(chosen.exists())
        // No such picture, one that cannot be changed, or a document that could not be read: nothing is put, and the copy does not stay.
        for ((who, id) in listOf(vm to 9, vm to 1, DocEditViewModel().also { it.begin("file:///b.pdf"); it.loadFailed() } to 0)) {
            val copy = File.createTempFile("chosen", ".jpg")
            assertFalse(DocImagePick.put(who, 0, id, copy to 1f, waitMs = 500))
            assertFalse(copy.exists())
        }
        assertFalse(DocImagePick.put(vm, 0, 0, null))
        chosen.delete()
        kotlin.Unit
    }

    @Test fun aPictureAsLargeAsThePageIsNotUnderATouchWhateverElseLocksIt() {
        val page = modelWithPictures().pages[0].let { it.copy(images = it.images + DocImage(3, DocRect(0f, 0f, 595f, 842f), ImageLock.WHOLE_PAGE)) }
        assertNull(imageAt(page, 500f, 700f))
        assertEquals(0, imageAt(page, box.centreX, box.centreY)?.id)
        assertEquals("a locked picture is found, to say so", 1, imageAt(page, 400f, 340f)?.id)
    }

    @Suppress("unused") private val family = PdfTextEditor.Family.SANS
}
