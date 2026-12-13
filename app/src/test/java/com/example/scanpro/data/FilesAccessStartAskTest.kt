package com.example.scanpro.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one-time "All files access" dialog respects the one-ask-per-session budget (first-run-permissions-2). */
class FilesAccessStartAskTest {
    private fun allowed(
        due: Boolean = true,
        welcomeSeen: Boolean = true,
        feedbackOpen: Boolean = false,
        launchSettled: Boolean = true,
        onMainTab: Boolean = true,
        askedThisSession: Boolean = false,
        alreadyOpen: Boolean = false
    ) = FilesAccessPrompts.startAskAllowed(due, welcomeSeen, feedbackOpen, launchSettled, onMainTab, askedThisSession, alreadyOpen)

    @Test fun showsOnMainTabWhenNothingElseAsked() = assertTrue(allowed())

    @Test fun waitsForLaterSessionAfterNotificationsAsk() = assertFalse(allowed(askedThisSession = true))

    @Test fun staysOpenAfterItsOwnShowingSpentTheBudget() =
        assertTrue(allowed(askedThisSession = true, alreadyOpen = true))

    @Test fun notOffAMainTabOrBeforeTheWelcome() {
        assertFalse(allowed(onMainTab = false))
        assertFalse(allowed(welcomeSeen = false))
        assertFalse(allowed(onMainTab = false, alreadyOpen = true, askedThisSession = true))
    }

    @Test fun notWhenNotDueOrOverOtherSheets() {
        assertFalse(allowed(due = false))
        assertFalse(allowed(feedbackOpen = true))
        assertFalse(allowed(launchSettled = false))
    }
}
