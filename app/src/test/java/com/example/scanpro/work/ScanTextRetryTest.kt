package com.example.scanpro.work

import com.example.scanpro.R
import com.example.scanpro.data.TextFailure
import com.example.scanpro.data.TextReadResult
import com.example.scanpro.work.ScanTextRetry.Action
import com.example.scanpro.work.ScanTextRetry.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the text-reading work does after a run: ordinary failures give up after a few tries, a model still downloading waits much longer. */
class ScanTextRetryTest {
    @Test fun aFinishedReadEnds() = assertEquals(Action.FINISH, ScanTextRetry.decide(Outcome.DONE, 0))

    @Test fun ordinaryFailuresRetryThenGiveUp() {
        assertEquals(Action.RETRY, ScanTextRetry.decide(Outcome.PAGES_FAILED, 0))
        assertEquals(Action.RETRY, ScanTextRetry.decide(Outcome.PAGES_FAILED, ScanTextRetry.PAGE_ATTEMPTS - 2))
        assertEquals(Action.GIVE_UP, ScanTextRetry.decide(Outcome.PAGES_FAILED, ScanTextRetry.PAGE_ATTEMPTS - 1))
    }

    @Test fun aModelStillDownloadingIsWaitedForLongerThanAnOrdinaryFailure() {
        assertEquals(Action.GIVE_UP, ScanTextRetry.decide(Outcome.PAGES_FAILED, ScanTextRetry.PAGE_ATTEMPTS))
        assertEquals(Action.RETRY, ScanTextRetry.decide(Outcome.MODEL_NOT_READY, ScanTextRetry.PAGE_ATTEMPTS))
        assertEquals(Action.RETRY, ScanTextRetry.decide(Outcome.MODEL_NOT_READY, ScanTextRetry.MODEL_ATTEMPTS - 2))
        assertEquals(Action.GIVE_UP, ScanTextRetry.decide(Outcome.MODEL_NOT_READY, ScanTextRetry.MODEL_ATTEMPTS - 1))
        assertEquals(true, ScanTextRetry.MODEL_ATTEMPTS > ScanTextRetry.PAGE_ATTEMPTS)
    }

    @Test fun noPlayServicesStopsAtOnce() = assertEquals(Action.GIVE_UP, ScanTextRetry.decide(Outcome.NO_PLAY_SERVICES, 0))

    @Test fun playServicesTurnedOffStopAtOnceAndSayWhatWouldHelp() {
        assertEquals(Action.GIVE_UP, ScanTextRetry.decide(Outcome.PLAY_SERVICES_OFF, 0))
        assertEquals(R.string.msg_ocr_play_services_off, ScanTextRetry.gaveUpMessageRes(Outcome.PLAY_SERVICES_OFF))
        assertEquals(R.string.msg_ocr_needs_play_services, ScanTextRetry.gaveUpMessageRes(Outcome.NO_PLAY_SERVICES))
        assertEquals(R.string.msg_scan_text_gave_up, ScanTextRetry.gaveUpMessageRes(Outcome.PAGES_FAILED))
        assertEquals(R.string.msg_scan_text_gave_up, ScanTextRetry.gaveUpMessageRes(Outcome.MODEL_NOT_READY))
    }

    @Test fun aTextScanWithoutTextSaysNoTextOnlyWhenItWasReallyRead() {
        assertEquals(R.string.msg_no_text_found_in_scan, ImportScanWorker.noTextMessageRes(null))
        assertEquals(R.string.msg_ocr_model_downloading, ImportScanWorker.noTextMessageRes(TextFailure.MODEL_NOT_READY))
        assertEquals(R.string.msg_ocr_needs_play_services, ImportScanWorker.noTextMessageRes(TextFailure.NO_PLAY_SERVICES))
        assertEquals(R.string.msg_ocr_play_services_off, ImportScanWorker.noTextMessageRes(TextFailure.PLAY_SERVICES_OFF))
        assertEquals(R.string.msg_scan_text_gave_up, ImportScanWorker.noTextMessageRes(TextFailure.OTHER))
    }

    @Test fun theResultOfARunMapsToItsOutcome() {
        assertEquals(Outcome.DONE, ScanTextRetry.outcomeOf(TextReadResult(0)))
        assertEquals(Outcome.PAGES_FAILED, ScanTextRetry.outcomeOf(TextReadResult(2)))
        assertEquals(Outcome.MODEL_NOT_READY, ScanTextRetry.outcomeOf(TextReadResult(1, modelNotReady = true)))
        assertEquals(Outcome.NO_PLAY_SERVICES, ScanTextRetry.outcomeOf(TextReadResult(1, needsPlayServices = true)))
        assertEquals(Outcome.PLAY_SERVICES_OFF, ScanTextRetry.outcomeOf(TextReadResult(1, playServicesOff = true)))
    }
}
