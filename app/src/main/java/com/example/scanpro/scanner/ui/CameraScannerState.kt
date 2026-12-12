package com.example.scanpro.scanner.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * C3 (2026-12-12): the camera screen's UI state, moved out of [CameraScannerScreen] into a plain state holder
 * (Android's "plain state holder class" pattern), so the screen reads as wiring and the state rules can be tested
 * without a camera. Side effects (camera binding, the analyser, coroutines, haptics, navigation) stay in the screen.
 *
 * What [CameraScannerScreen] kept in `rememberSaveable` is written by [saver] and nothing else: the other fields start
 * again from their first values after a rotation or process death, exactly as their `remember` did.
 */
@Stable
internal class CameraScannerState(initialFolder: String = "") {

    // Capture and review flow.

    /** A shot is in flight (shutter pressed, photo not yet in [pages]). Not saved. */
    var capturing by mutableStateOf(false)

    /** Saving or preparing the pages (Done, fast save, the ID card composite). Not saved. */
    var processing by mutableStateOf(false)

    /** The pages were handed over; the session folder is no longer this screen's to delete. Not saved. */
    var completed by mutableStateOf(false)

    /** The review step after capture: crop, rotate, reorder and add pages before saving. Saved. */
    var reviewing by mutableStateOf(false)

    /** The page the review shows. Saved. */
    var reviewIndex by mutableIntStateOf(0)

    /** Page the next capture replaces, when the review step asked to retake one; -1 otherwise. Saved. */
    var retakeIndex by mutableIntStateOf(-1)

    /**
     * Set when the review was left to add a page or to go back to the camera: the next Done returns to it rather
     * than saving at once, whatever "Check pages before saving" says. Saved.
     */
    var returnToReview by mutableStateOf(false)

    /** Closing with captured pages would discard them, so the screen asks first. Saved. */
    var confirmQuit by mutableStateOf(false)

    /** The name typed on the review screen; blank leaves it to the automatic title. Saved. */
    var documentName by mutableStateOf("")

    /** The folder chosen on the review screen; starts as the folder Files was showing. Saved. */
    var documentFolder by mutableStateOf(initialFolder)

    /** Whether the next capture replaces a page of the [pageCount] taken so far. */
    fun isRetaking(pageCount: Int): Boolean = retakeIndex in 0 until pageCount

    /** Opens the review on page [index]. */
    fun openReviewAt(index: Int) {
        reviewIndex = index
        reviewing = true
    }

    /** "Add page" or Back on the review: to the camera, and the next Done comes back to the review. */
    fun leaveReviewForCamera() {
        retakeIndex = -1
        returnToReview = true
        reviewing = false
    }

    /** Back while retaking a page: the retake is dropped and the review shows again. */
    fun backToReviewFromRetake() {
        retakeIndex = -1
        reviewing = true
    }

    /**
     * The page at [index] was removed from the strip. The page being retaken keeps its place: deleting one before it
     * used to make the next shot overwrite (and delete) the page after it (F293).
     */
    fun shiftRetakeAfterRemoval(index: Int) {
        retakeIndex = when {
            retakeIndex == index -> -1
            retakeIndex > index -> retakeIndex - 1
            else -> retakeIndex
        }
    }

    /** A removed page came back (Undo) at [index]: the page being retaken moves along with the pages after it. */
    fun shiftRetakeAfterInsert(index: Int) {
        if (retakeIndex >= index) retakeIndex++
    }

    companion object {
        private const val REVIEWING = "reviewing"
        private const val REVIEW_INDEX = "reviewIndex"
        private const val RETAKE_INDEX = "retakeIndex"
        private const val RETURN_TO_REVIEW = "returnToReview"
        private const val CONFIRM_QUIT = "confirmQuit"
        private const val DOCUMENT_NAME = "documentName"
        private const val DOCUMENT_FOLDER = "documentFolder"

        /** The keys [saver] writes: exactly the fields the screen kept in `rememberSaveable` before C3. */
        internal val SAVED_KEYS: Set<String> = setOf(
            REVIEWING, REVIEW_INDEX, RETAKE_INDEX, RETURN_TO_REVIEW, CONFIRM_QUIT, DOCUMENT_NAME, DOCUMENT_FOLDER
        )

        /**
         * Saves what survives rotation and process death. [fresh] makes the holder the restored values are put into,
         * so the unsaved fields start from their first values, as they did with `remember`.
         */
        fun saver(fresh: () -> CameraScannerState): Saver<CameraScannerState, Any> = mapSaver(
            save = { state ->
                mapOf(
                    REVIEWING to state.reviewing,
                    REVIEW_INDEX to state.reviewIndex,
                    RETAKE_INDEX to state.retakeIndex,
                    RETURN_TO_REVIEW to state.returnToReview,
                    CONFIRM_QUIT to state.confirmQuit,
                    DOCUMENT_NAME to state.documentName,
                    DOCUMENT_FOLDER to state.documentFolder,
                )
            },
            restore = { saved ->
                fresh().apply {
                    reviewing = saved[REVIEWING] as Boolean
                    reviewIndex = saved[REVIEW_INDEX] as Int
                    retakeIndex = saved[RETAKE_INDEX] as Int
                    returnToReview = saved[RETURN_TO_REVIEW] as Boolean
                    confirmQuit = saved[CONFIRM_QUIT] as Boolean
                    documentName = saved[DOCUMENT_NAME] as String
                    documentFolder = saved[DOCUMENT_FOLDER] as String
                }
            }
        )
    }
}

/**
 * The camera screen's state holder, kept across rotation and process death for the fields [CameraScannerState.saver]
 * saves. [initialFolder] is only the first value: like the `rememberSaveable` it replaces, a later change is ignored.
 */
@Composable
internal fun rememberCameraScannerState(initialFolder: String): CameraScannerState {
    val saver = remember { CameraScannerState.saver(fresh = { CameraScannerState() }) }
    return rememberSaveable(saver = saver) { CameraScannerState(initialFolder = initialFolder) }
}
