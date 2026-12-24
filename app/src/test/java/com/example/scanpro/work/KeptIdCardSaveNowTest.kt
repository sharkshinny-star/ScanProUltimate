package com.example.scanpro.work

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_ID_SIDES
import com.example.scanpro.scanner.SESSION_ID_SIDES_CROPS
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.SessionPageReview
import com.example.scanpro.scanner.SessionReviewState
import com.example.scanpro.scanner.idSideCrops
import com.example.scanpro.scanner.idSidePhotos
import com.example.scanpro.scanner.readSessionReviewState
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.scanner.sessionPhotos
import com.example.scanpro.scanner.writeSessionPageOrder
import com.example.scanpro.scanner.writeSessionReviewState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R366: Save now of a two-sided ID card makes the one page the camera makes, front left and back right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class KeptIdCardSaveNowTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val id = UUID.randomUUID().toString()
    private val session get() = File(scannerSessionRoot(app), id)
    private val names = listOf("raw_front.jpg", "raw_back.jpg")

    /** The whole photo as good as: a real outline (not [CropQuad.DEFAULT]) that a cut can be told apart by. */
    private fun outline(inset: Float) = CropQuad(
        NormalizedPoint(inset, inset), NormalizedPoint(1 - inset, inset), NormalizedPoint(1 - inset, 1 - inset), NormalizedPoint(inset, 1 - inset)
    )
    private val outlines = listOf(outline(0.05f), outline(0.1f))

    private fun kept(
        state: SessionReviewState = SessionReviewState(mode = ScanMode.ID_CARD, idKind = "BOTH_SIDES", name = "Licence"),
        looks: List<PageFilter?> = listOf(PageFilter.ORIGINAL, PageFilter.ORIGINAL),
        readable: Boolean = true
    ): List<File> {
        session.mkdirs()
        names.forEachIndexed { i, name ->
            val file = File(session, name)
            if (i == 1 && !readable) { file.writeText("not a photo"); return@forEachIndexed }
            val bitmap = Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).apply { eraseColor(if (i == 0) Color.RED else Color.BLUE) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        writeSessionPageOrder(session, names)
        writeSessionReviewState(session, state.copy(pages = names.indices.associate { names[it] to SessionPageReview(outlines[it], looks[it]) }))
        return sessionPhotos(session)
    }

    private fun sent(photos: List<File>) = KeptScanStore.retryInput(session, KeptScanStore.idCardOnOnePage(session, photos))
    private fun ImportRequest.names() = getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(it!!).name }
    private fun composites() = session.listFiles().orEmpty().filter { it.name.startsWith("id_") && it.isFile }

    @Test
    fun `both sides are sent as one page and the photos are kept beside it`() {
        val input = sent(kept())
        val page = composites().single()
        assertEquals(listOf(page.name), input.names())
        assertEquals("the page is kept whole", listOf(CropQuad.DEFAULT), input.getNullableStringArray(ImportScanWorker.KEY_CROPS)!!.map { JsonCodec.decodeCrop(it) })
        assertNull("nothing left to outline", input.getString(ImportScanWorker.KEY_DETECT_CROPS))
        assertEquals(listOf(PageFilter.ORIGINAL.name), input.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.toList())
        assertEquals("Licence", input.getString(ImportScanWorker.KEY_TITLE))
        assertEquals(ScanMode.ID_CARD.name, input.getString(ImportScanWorker.KEY_MODE))
        // A failed import, or Continue, finds the page alone, with the sides where "Card layout" looks for them.
        assertEquals(listOf(page.name), sessionPhotos(session).map { it.name })
        assertEquals(page.name, readSessionReviewState(session)!!.idComposite)
        assertEquals(names, idSidePhotos(session)!!.map { it.name })
        assertEquals(outlines, idSideCrops(session))
        assertTrue(File(File(session, SESSION_ID_SIDES), SESSION_ID_SIDES_CROPS).isFile)
        // Front left, back right, white below.
        val drawn = BitmapFactory.decodeFile(page.path)
        assertEquals(IdShare.pagePixels(IdShare.SIDE_BY_SIDE_DPI), drawn.width to drawn.height)
        val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, copies = 1, edges = false)
        val (front, back) = IdShare.place(sheet, listOf(856f / 540, 856f / 540)).map { IdShare.toPx(it.rect, IdShare.pxPerMm(IdShare.SIDE_BY_SIDE_DPI)) }
        drawn.getPixel(front.centerX(), front.centerY()).let { assertTrue(Color.red(it) > 200 && Color.blue(it) < 60) }
        drawn.getPixel(back.centerX(), back.centerY()).let { assertTrue(Color.blue(it) > 200 && Color.red(it) < 60) }
        drawn.getPixel(drawn.width / 2, drawn.height * 9 / 10).let { assertTrue(Color.red(it) > 250 && Color.blue(it) > 250) }
        // Saving once more sends the same page, not a page made of it.
        assertEquals(listOf(page.name), sent(sessionPhotos(session)).names())
    }

    @Test
    fun `looks that differ between the sides are not put on the page`() {
        val input = sent(kept(
            SessionReviewState(mode = ScanMode.ID_CARD, idKind = "BOTH_SIDES", fallbackFilter = PageFilter.BW), looks = listOf(PageFilter.ORIGINAL, PageFilter.BW)
        ))
        assertEquals(listOf(PageFilter.BW.name), input.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.toList())
        assertNull(readSessionReviewState(session)!!.pages[composites().single().name]!!.filter)
    }

    @Test
    fun `a side that cannot be read leaves two pages and no half-made page`() {
        assertEquals(names, sent(kept(readable = false)).names())
        assertEquals(emptyList<File>(), composites())
        assertEquals(names, sessionPhotos(session).map { it.name })
        assertFalse(File(session, SESSION_ID_SIDES).exists())
        assertNull(readSessionReviewState(session)!!.idComposite)
    }

    @Test
    fun `other scans are sent as they were`() {
        listOf(
            SessionReviewState(mode = ScanMode.ID_CARD, idKind = "BOTH_SIDES", idComposite = names[0]),
            SessionReviewState(mode = ScanMode.ID_CARD, idKind = "ONE_SIDE"),
            SessionReviewState(mode = ScanMode.ID_CARD, idKind = "PASSPORT"),
            SessionReviewState(mode = ScanMode.DOCUMENT, idKind = "BOTH_SIDES"),
        ).forEach { state ->
            assertEquals("$state", names, sent(kept(state)).names())
            assertEquals("$state", emptyList<File>(), composites())
        }
    }

    /** Stands in for the saving work: started, never finished. */
    private class Waiting(context: Context, params: WorkerParameters) : ListenableWorker(context, params) {
        override fun startWork() = CallbackToFutureAdapter.getFuture<Result> { "waiting" }
    }

    @Test
    fun `two taps on Save now make one page and queue one import`() {
        kept()
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) = Waiting(appContext, workerParameters)
        }
        runCatching { WorkManager.initialize(app, Configuration.Builder().setWorkerFactory(factory).build()) }
        val store = KeptScanStore(app)
        runBlocking(Dispatchers.Default) { List(2) { async { store.retry(id) } }.awaitAll() }
        val page = composites().single()
        assertEquals(listOf(page.name), ImportRequest.readFile(File(session, SESSION_IMPORT_REQUEST))!!.names())
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosByTag(ImportScanWorker.SESSION_TAG_PREFIX + id).get().size)
        assertFalse("let go once handed over", ScanSessionClaims.isHeld(id))
    }
}
