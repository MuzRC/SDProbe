package com.muz.sdprobe.feature.format

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

object FormatStateBus {

    private val _state = MutableStateFlow<FormatRunState>(FormatRunState.Idle)
    val state: StateFlow<FormatRunState> = _state.asStateFlow()

    private val activeLock = AtomicBoolean(false)

    fun tryAcquireLock(): Boolean = activeLock.compareAndSet(false, true)

    fun releaseLock() {
        activeLock.set(false)
    }

    fun isRunning(): Boolean = activeLock.get()

    fun update(newState: FormatRunState) {
        _state.value = newState
    }

    fun markCancelling() {
        val current = _state.value
        if (current is FormatRunState.Running && current.isCancellable && !current.isCancelling) {
            _state.value = current.copy(
                isCancelling = true,
                detailText = "Membatalkan Deep Wipe & membersihkan fail sementara..."
            )
        }
    }
}
