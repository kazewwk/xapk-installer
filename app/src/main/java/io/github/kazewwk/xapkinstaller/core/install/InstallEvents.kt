package io.github.kazewwk.xapkinstaller.core.install

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal object InstallEvents {
    private val mutableEvents = MutableSharedFlow<Int>(
        replay = 1,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = mutableEvents.asSharedFlow()

    fun publish(sessionId: Int) {
        mutableEvents.tryEmit(sessionId)
    }
}
