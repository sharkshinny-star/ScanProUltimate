package com.example.scanpro.core.designsystem

import com.example.scanpro.core.designsystem.scenes.HeaderScene
import com.example.scanpro.core.designsystem.scenes.art
import com.example.scanpro.core.designsystem.scenes.sceneAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.scanpro.core.designsystem.scenes.header.HeaderScene as ArtScene

/** The header strip's fades and the logo's scan sweep (owner's request, 2026-12-10). */
class HeaderSceneMotionTest {
    @Test fun scenesFadeInAndOutAtTheEnds() {
        assertEquals(0f, sceneAlpha(0f), 0.001f)
        assertEquals(0f, sceneAlpha(1f), 0.001f)
        assertEquals(1f, sceneAlpha(0.5f), 0.001f)
        assertEquals(1f, sceneAlpha(0.1f), 0.001f)
        val early = sceneAlpha(0.03f)
        assertTrue(early > 0f && early < 1f)
    }

    @Test fun aTappedSceneFadesOutAsItHurriesOff() {
        assertEquals(0.5f, sceneAlpha(0.5f, exit = 0.5f), 0.001f)
        assertEquals(0f, sceneAlpha(0.5f, exit = 1f), 0.001f)
    }

    @Test fun everyLargerSceneIsPlayedAndTheTigerIsGone() {
        val mapped = HeaderScene.entries.mapNotNull { it.art }
        assertEquals(ArtScene.entries.toSet(), mapped.toSet())
        assertEquals(mapped.size, mapped.toSet().size)
        assertFalse(HeaderScene.entries.any { it.name.contains("TIGER") })
        assertFalse(ArtScene.entries.any { it.name.contains("Tiger") })
    }

    @Test fun scanLineSweepsDownThenSettlesInTheMiddle() {
        assertEquals(55.5f, scanLineY(1f), 0.001f)
        assertEquals(28f, scanLineY(0f), 0.001f)
        assertEquals(80f, scanLineY(0.65f), 0.001f)
        assertTrue(scanLineY(0.3f) in 28f..80f)
        assertEquals(55.5f, scanLineY(0.999f), 0.5f)
    }

    @Test fun sweepPlaysOnLaunchThenOnlyWhenTheCountRises() {
        BrandSweep.reset()
        try {
            assertTrue(BrandSweep.shouldPlay(null)) // first showing after launch, library not loaded yet
            assertFalse(BrandSweep.shouldPlay(4)) // the first load is not a new scan
            assertFalse(BrandSweep.shouldPlay(4))
            assertTrue(BrandSweep.shouldPlay(5)) // a scan was saved
            assertFalse(BrandSweep.shouldPlay(3)) // deleting does not sweep
            assertFalse(BrandSweep.shouldPlay(null))
            assertTrue(BrandSweep.shouldPlay(4))
        } finally {
            BrandSweep.reset()
        }
    }
}
