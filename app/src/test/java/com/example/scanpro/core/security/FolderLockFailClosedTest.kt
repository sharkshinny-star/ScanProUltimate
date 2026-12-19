package com.example.scanpro.core.security

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.failClosedOnReadError
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review 2026-12-19 #1 and #2: locked folders fail closed, and a rename never leaves documents under an unlocked name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FolderLockFailClosedTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    @Test fun aReadErrorEmitsNoEmptyListAndTheNextGoodReadIsUsed() = runBlocking {
        var reads = 0
        val source = flow {
            reads++
            if (reads == 1) throw IOException("settings unreadable")
            emit(setOf("vault"))
        }
        val values = withTimeout(5_000) { source.failClosedOnReadError(retryDelayMs = 1).toList() }
        assertEquals("no empty set in between", listOf(setOf("vault")), values)
    }

    @Test fun aLockListThatNeverReadsKeepsEveryFolderHidden() = runBlocking {
        val failing = flow<Set<String>> { throw IOException("settings unreadable") }.failClosedOnReadError(retryDelayMs = 1)
        val hidden = kotlinx.coroutines.flow.combine(failing, kotlinx.coroutines.flow.flowOf(Unit)) { l, _ -> l }
        val first = kotlinx.coroutines.withTimeoutOrNull(300) { hidden.first() }
        assertEquals("nothing emitted, so FolderLock stays at its hide-everything start", null, first)
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) { check(System.currentTimeMillis() < deadline) { "timed out" }; Thread.sleep(20) }
    }

    private fun lockedFolderLock(name: String): FolderLock {
        val lock = FolderLock(SettingsStore(ApplicationProvider.getApplicationContext()), scope)
        lock.setLocked(name, true)
        waitUntil { lock.isLocked(name) }
        return lock
    }

    @Test fun aLockThatCannotBeSavedRefusesTheRenameBeforeAnythingMoves() = runBlocking {
        val lock = lockedFolderLock("Vault")
        lock.writeLock = { _, _ -> throw IOException("No space left on device") }
        var moved = false
        try {
            lock.rename("Vault", "Safe") { moved = true }
            fail("the rename must be refused")
        } catch (refused: UserFacingException) {
            // shown as a message, not a crash
        }
        assertFalse("documents not moved", moved)
        assertTrue(lock.isLocked("Vault"))
    }

    @Test fun theNewLockIsSavedBeforeTheDocumentsMoveAndTheOldOneAfter() = runBlocking {
        val lock = lockedFolderLock("Vault")
        val real = lock.writeLock
        val steps = mutableListOf<String>()
        lock.writeLock = { key, locked -> steps += "$key=$locked"; real(key, locked) }
        lock.rename("Vault", "Safe") { steps += "move" }
        assertEquals(listOf("safe=true", "move", "vault=false"), steps)
        waitUntil { lock.isLocked("Safe") && !lock.isLocked("Vault") }
    }

    @Test fun aFailedMoveLeavesBothNamesLocked() = runBlocking {
        val lock = lockedFolderLock("Vault")
        runCatching { lock.rename("Vault", "Safe") { throw IOException("move failed") } }
        waitUntil { lock.isLocked("Safe") }
        assertTrue(lock.isLocked("Vault"))
    }
}
