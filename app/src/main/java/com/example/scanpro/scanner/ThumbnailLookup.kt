package com.example.scanpro.scanner

import android.graphics.Bitmap
import android.util.LruCache

/**
 * The thumbnail for [key]: from [cache], else drawn by [render] and remembered. R102: the strips' `produceState` keeps
 * its previous value when its key changes (an outline or a rotation arrived), and they only drew when that value was
 * null, so a thumbnail was never redrawn in place. Looking the new key up every time fixes that; the caller keeps the
 * old picture on screen until this returns, so there is no blank frame in between.
 */
internal suspend fun cachedThumbnail(cache: LruCache<String, Bitmap>, key: String, render: suspend () -> Bitmap?): Bitmap? {
    cache.get(key)?.let { return it }
    return render()?.also { cache.put(key, it) }
}
