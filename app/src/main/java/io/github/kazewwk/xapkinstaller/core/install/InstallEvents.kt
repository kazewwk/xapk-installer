package io.github.kazewwk.xapkinstaller.core.install

import android.content.Intent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class InstallEvent(
    val sessionId: Int,
    val code: Int,
    val message: String?,
    val confirmation: Intent?,
)

object InstallEvents {
    private val mutableEvents = MutableSharedFlow<InstallEvent>(
        replay = 1,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = mutableEvents.asSharedFlow()

    fun publish(event: InstallEvent) {
        mutableEvents.tryEmit(event)
    }
}
