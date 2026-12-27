package com.example.scanpro.work

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Data
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.utils.taskexecutor.WorkManagerTaskExecutor
import com.example.scanpro.backup.ScheduledBackupStatus
import com.example.scanpro.backup.ScheduledBackupStore
import com.example.scanpro.backup.SecretBox
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * oem-security-5: the worker with a Keystore that does not answer. The JVM has no Android Keystore, so the worker's own
 * secret box always fails here, exactly as on a phone whose Keystore is down.
 */
class ScheduledBackupWorkerTest : RepositoryTestBase() {
    private val folder = Uri.parse("content://tree/x")
    private val store get() = ScheduledBackupStore(context)

    @Before fun turnOn() {
        context.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        ScheduledBackupStore(context, object : SecretBox {
            override fun seal(plain: String) = "c2VhbGVk:c2VhbGVk"
            override fun open(sealed: String): String? = null
        }).enable(folder, "correct horse")
        store.record(ScheduledBackupStatus.OK, 1234L)
    }

    private val noFactory = object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? = null
    }

    private fun run(attempt: Int): Result {
        val executor = Executor { it.run() }
        val params = WorkerParameters(
            UUID.randomUUID(), Data.EMPTY, emptyList(), WorkerParameters.RuntimeExtras(), attempt, 0, executor, EmptyCoroutineContext,
            WorkManagerTaskExecutor(executor), noFactory,
            ProgressUpdater { _, _, _ -> error("no progress expected") }, ForegroundUpdater { _, _, _ -> error("no foreground expected") }
        )
        val settings = SettingsStore(context)
        return runBlocking { ScheduledBackupWorker(context, params, repository, settings, AppNotifications(context, settings)).doWork() }
    }

    @Test fun aKeystoreThatDoesNotAnswerIsTriedAgainAndNotReported() {
        for (attempt in 0 until ScheduledBackupWorker.MAX_KEYSTORE_RETRIES) {
            assertEquals(Result.retry(), run(attempt))
            assertEquals(ScheduledBackupStatus.OK, store.state().status)
        }
    }

    @Test fun afterTheLastAttemptThePasswordIsReportedAsLost() {
        assertEquals(Result.success(), run(ScheduledBackupWorker.MAX_KEYSTORE_RETRIES))
        assertEquals(ScheduledBackupStatus.PASSWORD_LOST, store.state().status)
    }

    @Test fun aPasswordThatIsGoneIsReportedAtOnce() {
        context.getSharedPreferences("scheduled_backup", Context.MODE_PRIVATE).edit().remove("sealed_password").commit()
        assertEquals(Result.success(), run(0))
        assertEquals(ScheduledBackupStatus.PASSWORD_LOST, store.state().status)
    }

    /** F911: said in the settings row, also for a run that was stopped and went on; the next run starts from none. */
    @Test fun documentsWithoutTheirOriginalPhotosAreCountedOverTheWholeRun() {
        store.run().apply { started(this@ScheduledBackupWorkerTest.folder); leftOutOriginals() }
        store.run().leftOutOriginals()
        val count = store.run().withoutOriginals
        store.clearRun()
        store.record(ScheduledBackupStatus.OK, 5L, withoutOriginals = count)
        assertEquals(2, store.state().withoutOriginals)
        store.run().started(folder)
        assertEquals(0, store.run().withoutOriginals)
        store.record(ScheduledBackupStatus.OK, 6L)
        assertEquals(0, store.state().withoutOriginals)
    }
}
