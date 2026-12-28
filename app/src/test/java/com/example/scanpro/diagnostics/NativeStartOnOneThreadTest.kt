package com.example.scanpro.diagnostics

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F879: fails when a new Robolectric no longer finds the loader, or Android no longer has the method it asks for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class NativeStartOnOneThreadTest {
    @Test fun theLibraryLooksUpItsClassesAsItIsLoaded() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        assertTrue(NativeStartOnOneThread.lookedUp.get())
        assertEquals(null, NativeStartOnOneThread.failure)
    }
}
