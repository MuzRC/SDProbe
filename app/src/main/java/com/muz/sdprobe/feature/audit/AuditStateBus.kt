package com.muz.sdprobe.feature.audit

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Penyelaras tunggal status imbasan Audit (Tab 3) dan penyimpan hasil terakhir
 * untuk rujukan modul Laporan (Fasa 5).
 */
object AuditStateBus {

    private val _state = MutableStateFlow<AuditRunState>(AuditRunState.Idle)
    val state: StateFlow<AuditRunState> = _state.asStateFlow()

    private val _lastSummary = MutableStateFlow<AuditSummary?>(null)
    val lastSummary: StateFlow<AuditSummary?> = _lastSummary.asStateFlow()

    private val scanLock = AtomicBoolean(false)

    fun tryAcquireLock(): Boolean = scanLock.compareAndSet(false, true)

    fun releaseLock() {
        scanLock.set(false)
    }

    fun isScanning(): Boolean = scanLock.get()

    fun update(newState: AuditRunState) {
        _state.value = newState
        if (newState is AuditRunState.Completed) {
            _lastSummary.value = newState.summary
        }
    }

    fun markCancelling() {
        val current = _state.value
        if (current is AuditRunState.Scanning && !current.isCancelling) {
            _state.value = current.copy(
                isCancelling = true,
                detailText = "Membatalkan imbasan..."
            )
        }
    }
}
