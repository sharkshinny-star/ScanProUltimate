package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.kind
import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Review of F297: hundreds of pen strokes in Annotate made the saved state too large to hand over, which crashes the
 * app when the user switches away. Small sessions stay in the saved state; a large one goes to a private file, and
 * both come back after the system closed the app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AnnotateSessionTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val missing = Uri.fromFile(File(context.cacheDir, "annotate-session-missing.pdf"))

    // Real time: the large-session write waits a moment after the last change, then writes on a background thread.
    @Before fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun stroke(n: Int) = PageAnnotation(page = 0, kind = Kind.INK, colour = 0xFF0000FF.toInt(), width = 2f,
        points = List(80) { i -> ((n * 31 + i * 7) % 1000) / 1000f + 0.000123f })

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < until) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }

    @Test fun aSmallSessionStaysInTheSavedState() {
        val handle = SavedStateHandle()
        val vm = AnnotatePdfViewModel(context, handle)
        vm.open(missing)
        repeat(3) { vm.add(stroke(it)) }
        // Opening ends on another thread, which may be the one that hands the last change on here.
        waitFor { handle.get<ArrayList<String>>(AnnotatePdfViewModel.KEY_ITEMS)?.size == 3 }
        assertEquals(3, handle.get<ArrayList<String>>(AnnotatePdfViewModel.KEY_ITEMS)?.size)
        assertNull(handle.get<Boolean>(AnnotatePdfViewModel.KEY_IN_FILE))

        val restored = AnnotatePdfViewModel(context, handle)
        assertEquals(3, restored.state.value.annotations.size)
    }

    @Test fun aLargeSessionGoesToAFileAndComesBack() {
        val handle = SavedStateHandle()
        val vm = AnnotatePdfViewModel(context, handle)
        vm.open(missing)
        repeat(400) { vm.add(stroke(it)) }
        waitFor { handle.get<Boolean>(AnnotatePdfViewModel.KEY_IN_FILE) == true }
        assertEquals(true, handle.get<Boolean>(AnnotatePdfViewModel.KEY_IN_FILE))
        assertNull(handle.get<ArrayList<String>>(AnnotatePdfViewModel.KEY_ITEMS))

        val restored = AnnotatePdfViewModel(context, handle)
        val back = restored.state.value.annotations
        assertEquals(400, back.size)
        // Points come back to five places: what the editor draws and saves is unchanged at that precision.
        back.zip(vm.state.value.annotations).forEach { (b, a) ->
            assertEquals(a.kind, b.kind)
            a.points.zip(b.points).forEach { (x, y) -> assertTrue("$x vs $y", kotlin.math.abs(x - y) < 1e-5f) }
        }

        // Closing the editor forgets the session, file and all.
        restored.close()
        waitFor { handle.get<Boolean>(AnnotatePdfViewModel.KEY_IN_FILE) == null }
        assertNull(handle.get<Uri>(AnnotatePdfViewModel.KEY_URI))
    }
}
