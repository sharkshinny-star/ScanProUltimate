package com.example.scanpro.feature.tools

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** tools-edit-image-2: a stamp copied to every page with Undo, Undo for Remove, and rotation that snaps straight. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignPdfStampCopyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A three-page session with one text stamp on page 1 (index 0), as the saved state brings it back. */
    private fun threePageSession(): SignPdfViewModel {
        val work = File(context.cacheDir, "sign_copy_test.pdf").apply { writeText("%PDF-1.4") }
        val stamp = File(context.cacheDir, "sign_stamps/stamp_copy.png").apply { parentFile?.mkdirs(); writeText("png") }
        val handle = SavedStateHandle(
            mapOf(
                "sign_file" to work.absolutePath,
                "sign_name" to "Contract",
                "sign_pages" to 3,
                "sign_signed" to false,
                "sign_page" to 0,
                "sign_stamps" to arrayListOf(stamp.absolutePath),
                "sign_geometry" to floatArrayOf(0f, 0.7f, 0.9f, 0.2f, 0f),
            )
        )
        return SignPdfViewModel(context, SignatureLibrary(context), handle)
    }

    @Test fun copyingPutsTheStampOnEveryPageOnceAndUndoTakesTheCopiesOff() = runBlocking {
        val vm = threePageSession()
        val copied = vm.copyToAllPages(0)!!
        val placements = vm.state.value.placements
        assertEquals(listOf(0, 1, 2), placements.map { it.pageIndex })
        placements.forEach {
            assertEquals(0.7f, it.centerX, 0f)
            assertEquals(0.9f, it.centerY, 0f)
            assertEquals(0.2f, it.widthFraction, 0f)
        }
        assertEquals(setOf(1, 2), copied.pages)
        // Again: every page already carries it, so nothing is added.
        assertEquals(emptySet<Int>(), vm.copyToAllPages(0)!!.pages)
        assertEquals(3, vm.state.value.placements.size)
        vm.undoCopy(copied)
        assertEquals(listOf(0), vm.state.value.placements.map { it.pageIndex })
    }

    @Test fun undoAfterRemovePutsTheStampBackInItsPlace() = runBlocking {
        val vm = threePageSession()
        vm.copyToAllPages(0)
        val before = vm.state.value.placements
        val removed = vm.remove(1)!!
        assertEquals(2, vm.state.value.placements.size)
        vm.restoreRemoved(removed)
        assertEquals(before, vm.state.value.placements)
        // The stamp picture is shared by the copies and is never deleted by Remove.
        assertEquals(true, before[1].imageFile.isFile)
    }

    @Test fun rotationSnapsToStraightAndQuarterTurns() {
        val vm = threePageSession()
        vm.rotate(0, 2f)
        assertEquals(0f, vm.state.value.placements[0].rotationDegrees, 0f)
        vm.rotate(0, -88f)
        assertEquals(-90f, vm.state.value.placements[0].rotationDegrees, 0f)
        vm.rotate(0, 12f)
        assertEquals(12f, vm.state.value.placements[0].rotationDegrees, 0f)
        assertEquals(180f, SignPdfViewModel.snapRotation(178.5f), 0f)
    }
}
