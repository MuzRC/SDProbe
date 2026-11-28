package com.muz.sdprobe.feature.test

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Penyelaras tunggal status ujian latar belakang (Tab 2) serta penyimpan keputusan terakhir
 * yang juga boleh ditarik oleh modul Laporan (ReportExporter) pada Fasa 5.
 */
object TestStateBus {

    private val _state = MutableStateFlow<TestRunState>(TestRunState.Idle)
    val state: StateFlow<TestRunState> = _state.asStateFlow()

    private val _lastVerifyResult = MutableStateFlow<VerifyResult?>(null)
    val lastVerifyResult: StateFlow<VerifyResult?> = _lastVerifyResult.asStateFlow()

    private val _lastBenchmarkResult = MutableStateFlow<BenchmarkResult?>(null)
    val lastBenchmarkResult: StateFlow<BenchmarkResult?> = _lastBenchmarkResult.asStateFlow()

    private val runningLock = AtomicBoolean(false)

    fun tryAcquireLock(): Boolean = runningLock.compareAndSet(false, true)

    fun releaseLock() {
        runningLock.set(false)
    }

    fun isRunning(): Boolean = runningLock.get()

    fun update(newState: TestRunState) {
        _state.value = newState
        when (newState) {
            is TestRunState.VerifyCompleted -> _lastVerifyResult.value = newState.result
            is TestRunState.BenchmarkCompleted -> _lastBenchmarkResult.value = newState.result
            else -> Unit
        }
    }

    fun markCancelling() {
        val current = _state.value
        if (current is TestRunState.Running && !current.isCancelling) {
            _state.value = current.copy(
                isCancelling = true,
                detailText = "Membatalkan ujian & membersihkan fail sementara..."
            )
        }
    }
}
