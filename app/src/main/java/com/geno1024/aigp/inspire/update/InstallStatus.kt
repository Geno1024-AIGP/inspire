package com.geno1024.aigp.inspire.update

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The bridge between [InstallReceiver], which runs outside any screen, and the
 * update view model, which owns the message the user reads.
 *
 * A shared flow rather than a stored value: a result is an event, and an old
 * one must not look like the answer to the next tap.
 */
object InstallStatus {

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    fun publish(status: Int) {
        _events.tryEmit(status)
    }
}
