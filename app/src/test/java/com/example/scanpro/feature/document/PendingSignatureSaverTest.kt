package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.saveable.SaverScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PLAN-perf-3: the saver of a drawn signature compressed a PNG on save and decoded it on restore, both on the main
 * thread. It now keeps only a flag; the PNG is written when the signature is drawn and read by the placement dialog
 * on the IO dispatcher.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PendingSignatureSaverTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = SaverScope { true }

    private fun signature() = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }

    @Test
    fun savingADrawnSignatureWritesNothing() {
        val scratch = folder.root.resolve("pending_signature.png")
        val saver = pendingSignatureSaver(scratch)
        val saved = with(saver) { scope.save(PendingSignature.Drawn(signature(), keep = true, file = scratch)) }
        assertEquals("D|true", saved)
        assertFalse("save must not compress a PNG on the main thread", scratch.exists())
    }

    @Test
    fun restoreKeepsOnlyThePathAndLoadReadsTheFileLater() {
        val scratch = folder.root.resolve("pending_signature.png")
        assertTrue(runBlocking { writePendingSignature(signature(), scratch) })
        val restored = pendingSignatureSaver(scratch).restore("D|false") as PendingSignature.Drawn
        assertNull("restore must not decode the PNG on the main thread", restored.bitmap)
        assertFalse(restored.keep)
        val loaded = restored.load()
        assertNotNull(loaded)
        assertEquals(40, loaded!!.width)
        assertEquals(loaded, restored.bitmap)
    }

    @Test
    fun restoreWithoutTheScratchFileGivesNothing() {
        val scratch = folder.root.resolve("missing.png")
        assertNull(pendingSignatureSaver(scratch).restore("D|true"))
    }
}
