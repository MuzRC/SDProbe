package com.muz.sdprobe.core.updater

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Menyelaraskan status muat turun antara servis latar belakang dan UI,
 * serta menghalang dua proses muat turun bertindih (punca saiz APK berganda).
 */
object UpdateStateBus {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val downloadLock = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)

    fun setState(newState: UpdateState) {
        _state.value = newState
    }

    fun tryAcquireDownloadLock(): Boolean {
        val acquired = downloadLock.compareAndSet(false, true)
        if (acquired) {
            cancelFlag.set(false)
        }
        return acquired
    }

    fun releaseDownloadLock() {
        downloadLock.set(false)
    }

    fun isDownloadActive(): Boolean = downloadLock.get()

    fun requestCancel() {
        cancelFlag.set(true)
    }

    fun isCancelRequested(): Boolean = cancelFlag.get()
}
