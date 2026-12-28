package com.example.scanpro.diagnostics

import android.graphics.BitmapFactory
import java.io.FileDescriptor
import java.util.concurrent.atomic.AtomicBoolean
import javax.annotation.Priority
import org.robolectric.nativeruntime.DefaultNativeRuntimeLoader

/**
 * Robolectric's own loader of its native Android library, which also has the library look up its Java classes at once,
 * on the thread that loads it and under the loader's lock (F879). Found through `META-INF/services`; tests only.
 *
 * Left alone, the library does that when it is first handed a file descriptor or a buffer, and it puts the calling
 * thread's JNI handle in one shared variable without a lock. Two background threads that decoded their first picture at
 * the same moment ran the look-up with each other's handle: the JVM judged one thread's stack by the other's limits,
 * threw a StackOverflowError in the look-up, and the library ended the whole test process with "Class not found:
 * java/nio/FloatBuffer". Every class still to come in that process was left without a result.
 */
@Priority(1)
class NativeStartOnOneThread : DefaultNativeRuntimeLoader() {
    @Synchronized
    override fun ensureLoaded() {
        super.ensureLoaded()
        if (!loaded.get() || !lookedUp.compareAndSet(false, true)) return
        // An invalid descriptor: the library looks at it, and so at its classes; there is no picture to read.
        runCatching {
            BitmapFactory::class.java.getDeclaredMethod("nativeIsSeekable", FileDescriptor::class.java)
                .apply { isAccessible = true }
                .invoke(null, FileDescriptor())
        }.onFailure { failure = it }
    }

    companion object {
        /** One library, and one of these, for each Android version under test. */
        val lookedUp = AtomicBoolean(false)

        /** Why the look-up could not be asked for: a new Robolectric or Android version may have moved the method. */
        @Volatile var failure: Throwable? = null
    }
}
