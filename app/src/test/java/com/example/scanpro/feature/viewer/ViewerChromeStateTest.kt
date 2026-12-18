package com.example.scanpro.feature.viewer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The immersive-reading rule: scrolling hides the controls, a tap brings them back, scrolling hides them again. */
class ViewerChromeStateTest {
    @Test
    fun scrollHidesTapShowsScrollHidesAgain() {
        val chrome = ViewerChromeState()
        assertTrue("controls are up when a PDF opens", chrome.visible)
        chrome.onUserScroll()
        assertFalse(chrome.visible)
        chrome.onTap()
        assertTrue(chrome.visible)
        chrome.onUserScroll()
        assertFalse(chrome.visible)
        chrome.onUserScroll()
        assertFalse("more scrolling keeps them away", chrome.visible)
    }

    @Test
    fun tapOnHiddenControlsShowsAndTapOnShownHides() {
        val chrome = ViewerChromeState(visible = false)
        chrome.onTap()
        assertTrue(chrome.visible)
        chrome.onTap()
        assertFalse(chrome.visible)
    }

    @Test
    fun showControlsActionAlwaysShows() {
        val chrome = ViewerChromeState(visible = false)
        chrome.show()
        assertTrue(chrome.visible)
        chrome.show()
        assertTrue(chrome.visible)
    }
}
