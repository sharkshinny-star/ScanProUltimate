package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Merge: pages left out and turned survive a screen turn (the editor's two maps use these savers). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MergeEditorStateTest {
    @get:Rule val rule = createComposeRule()

    private val a = Uri.parse("content://docs/a.pdf")
    private val b = Uri.parse("content://docs/b%20x.pdf")

    @Test fun encodingRoundTripsExclusionsAndTurns() {
        val excluded = mapOf(a to setOf(3, 0), b to emptySet())
        assertEquals(mapOf(a to setOf(0, 3)), decodeMergeExcluded(encodeMergeExcluded(excluded)))
        val turns = mapOf(a to mapOf(1 to 90, 4 to 270), b to mapOf(0 to 180))
        assertEquals(turns, decodeMergeTurns(encodeMergeTurns(turns)))
    }

    @Test fun exclusionsAndTurnsSurviveAScreenTurn() {
        val tester = StateRestorationTester(rule)
        lateinit var excluded: SnapshotStateMap<Uri, Set<Int>>
        lateinit var turns: SnapshotStateMap<Uri, Map<Int, Int>>
        tester.setContent {
            excluded = rememberSaveable(saver = mergeExcludedSaver) { mutableStateMapOf() }
            turns = rememberSaveable(saver = mergeTurnsSaver) { mutableStateMapOf() }
        }
        rule.runOnIdle { excluded[a] = setOf(2, 5); turns[b] = mapOf(1 to 90) }
        tester.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(setOf(2, 5), excluded[a])
            assertEquals(mapOf(1 to 90), turns[b])
        }
    }
}
