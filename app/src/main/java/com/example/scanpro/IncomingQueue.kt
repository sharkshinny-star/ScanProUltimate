package com.example.scanpro

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Things other apps sent that wait to be shown, one at a time (audit R287). A single slot let a second share replace the
 * first before it had been opened; here the second waits behind it. [flow] holds the one to show now; [pop] finishes it.
 */
internal class IncomingQueue<T : Any> {
    private val items = ArrayDeque<T>()
    private val current = MutableStateFlow<T?>(null)
    val flow: StateFlow<T?> = current.asStateFlow()
    val head: T? get() = current.value

    fun add(item: T) = synchronized(this) {
        items.addLast(item)
        if (current.value == null) current.value = items.first()
    }

    fun pop() = synchronized(this) {
        if (items.isNotEmpty()) items.removeFirst()
        current.value = items.firstOrNull()
    }
}

/** Photo shares that arrive before the review has opened are one batch, without repeats (audit R287). */
internal fun mergePhotoBatches(waiting: List<String>?, arriving: List<String>): List<String> = (waiting.orEmpty() + arriving).distinct()
