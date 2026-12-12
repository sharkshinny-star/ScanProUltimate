package com.example.scanpro.data

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit 2026-12-11, P3: the library's storage total (a walk over every file) is worked out only while someone is
 * showing it, and is fresh when they start to.
 */
class StorageTotalOnDemandTest : RepositoryTestBase() {
    @Test fun theTotalIsWorkedOutOnlyWhileItIsShown() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            File(context.filesDir, "documents").apply { mkdirs() }.resolve("probe.bin").writeBytes(ByteArray(4096))
            val library = DocumentLibrary(repository, scope)
            library.refresh()
            Thread.sleep(300)
            assertEquals("nobody is showing the total: it is not worked out", 0L, library.storageBytes.value)
            // Settings opens: the first reader gets a real total.
            val shown = withTimeout(10_000) { library.storageBytes.first { it > 0L } }
            assertTrue("total $shown", shown > 0L)
            // While it is shown, a change refreshes it.
            val watcher = scope.launch { library.storageBytes.collect { } }
            val before = repository.storageBytes()
            library.refresh()
            withTimeout(10_000) { library.storageBytes.first { it == before } }
            watcher.cancel()
        } finally {
            scope.cancel()
        }
    }
}
