package com.example.scanpro.feature.feedback

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import kotlinx.coroutines.CancellationException

/**
 * The automatic rating ask (U3, F391): Google Play's own in-app review card, never a custom star question first, so
 * no rating is filtered before it reaches Play (Play's policy). Play decides whether the card actually shows (it has
 * its own quota) and nothing is reported back. Without Play (a sideload build, no Play Store) nothing happens.
 * The rating sheet in Settings stays for people who want to write to the developer.
 *
 * @return whether Play's flow ran to the end (not whether a card was shown or a rating given).
 */
suspend fun requestPlayReview(activity: Activity): Boolean = try {
    val manager = ReviewManagerFactory.create(activity)
    val info = manager.requestReview()
    manager.launchReview(activity, info)
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
