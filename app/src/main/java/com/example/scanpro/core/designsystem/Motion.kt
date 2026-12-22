package com.example.scanpro.core.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/**
 * ScanPro's motion language (U7, F397): three durations and one emphasised easing, so screens, their parts and small
 * changes move alike. Every use honours "Remove animations" (see [rememberMotionEnabled]).
 */
object MotionTokens {
    /** Small changes: a fade between tabs, a chip, the camera closing. */
    const val SMALL_MS = 150
    /** Parts of a screen: a panel, a sheet's content. */
    const val MEDIUM_MS = 250
    /** Whole screens: a screen pushed on top, the shared document title. */
    const val LARGE_MS = 350
    /** Material 3's emphasised decelerate: a quick start that settles softly. */
    val Emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Material 3's emphasised accelerate: a slow start that leaves quickly, for a screen going out. */
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/** The navigation host's shared-transition scope, or null where there is none (previews, tests, other hosts). */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The animated scope of the navigation destination being drawn, or null outside a destination. */
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * A document's title travels from its Files card to the document screen's title bar and back (U7). Nothing changes
 * when there is no shared scope or animations are off: the screens then change at once, as before.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedDocumentTitle(documentId: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val animated = LocalNavAnimatedScope.current ?: return this
    if (!rememberMotionEnabled()) return this
    return with(shared) {
        this@sharedDocumentTitle.sharedBounds(
            sharedContentState = rememberSharedContentState(sharedDocumentTitleKey(documentId)),
            animatedVisibilityScope = animated,
            boundsTransform = { _, _ -> tween(MotionTokens.LARGE_MS, easing = MotionTokens.Emphasized) },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds()
        )
    }
}

/**
 * A document's thumbnail on its Files or Home card grows into the first page on the document screen, and shrinks back
 * on return. Shared bounds, as the two pictures are the same page at different sizes: one fades into the other while
 * the frame travels. As [sharedDocumentTitle]: nothing changes with no shared scope or with animations off.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedDocumentThumbnail(documentId: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val animated = LocalNavAnimatedScope.current ?: return this
    if (!rememberMotionEnabled()) return this
    return with(shared) {
        this@sharedDocumentThumbnail.sharedBounds(
            sharedContentState = rememberSharedContentState(sharedDocumentThumbnailKey(documentId)),
            animatedVisibilityScope = animated,
            boundsTransform = { _, _ -> tween(MotionTokens.LARGE_MS, easing = MotionTokens.Emphasized) },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds()
        )
    }
}

/** The key both ends of the shared thumbnail use. */
fun sharedDocumentThumbnailKey(documentId: String) = "doc-thumb-$documentId"

/** The key both ends of the shared title use. */
fun sharedDocumentTitleKey(documentId: String) = "doc-title-$documentId"
