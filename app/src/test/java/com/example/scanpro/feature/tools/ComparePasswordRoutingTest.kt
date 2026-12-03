package com.example.scanpro.feature.tools

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Compare PDFs (R100): which file the password typed in answer to a question belongs to. */
@RunWith(RobolectricTestRunner::class)
class ComparePasswordRoutingTest {
    private val original = Uri.parse("content://docs/original.pdf")
    private val changed = Uri.parse("content://docs/changed.pdf")

    @Test
    fun theAnswerGoesToTheOriginalWhenItAsked() {
        val (forOriginal, forChanged) = comparePasswordsAfterAnswer(original, original, changed, "a", null, null)
        assertEquals("a", forOriginal)
        assertNull(forChanged)
    }

    @Test
    fun theAnswerGoesToTheChangedFileAndTheOriginalKeepsItsPassword() {
        val (forOriginal, forChanged) = comparePasswordsAfterAnswer(changed, original, changed, "b", "a", null)
        assertEquals("a", forOriginal)
        assertEquals("b", forChanged)
    }

    @Test
    fun aWrongPasswordIsReplacedByTheNewAnswer() {
        val (forOriginal, _) = comparePasswordsAfterAnswer(original, original, changed, "right", "wrong", null)
        assertEquals("right", forOriginal)
    }

    @Test
    fun theSameFilePickedTwiceGetsTheAnswerForBothSlots() {
        val (forOriginal, forChanged) = comparePasswordsAfterAnswer(original, original, original, "s", null, null)
        assertEquals("s", forOriginal)
        assertEquals("s", forChanged)
    }

    @Test
    fun theLockNoticeShowsOnlyWhenTheTwoPasswordsDiffer() {
        assertEquals(
            com.example.scanpro.R.string.tools_compare_locked_with_changed,
            compareLockNoticeRes("secret", "other")
        )
        assertNull("Same password for both: nothing to say", compareLockNoticeRes("secret", "secret"))
        assertNull("Only the original protected", compareLockNoticeRes("secret", null))
        assertNull("Only the changed file protected", compareLockNoticeRes(null, "secret"))
        assertNull("Neither protected", compareLockNoticeRes(null, null))
    }
}
