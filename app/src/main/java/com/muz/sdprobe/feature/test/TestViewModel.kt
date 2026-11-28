package com.muz.sdprobe.feature.test

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muz.sdprobe.core.storage.ResidualTestInfo
import com.muz.sdprobe.core.storage.SdFileAccessor
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.core.storage.StorageSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TestViewModel(application: Application) : AndroidViewModel(application) {

    val storageSnapshot: StateFlow<StorageSnapshot> = StorageRepository.snapshot
    val runState: StateFlow<TestRunState> = TestStateBus.state

    private val _selectedMode = MutableStateFlow(TestTabMode.VERIFY)
    val selectedMode: StateFlow<TestTabMode> = _selectedMode.asStateFlow()

    private val _verifyPreset = MutableStateFlow(VerifySizePreset.SIZE_4GB)
    val verifyPreset: StateFlow<VerifySizePreset> = _verifyPreset.asStateFlow()

    private val _benchmarkPreset = MutableStateFlow(BenchmarkSizePreset.SIZE_128MB)
    val benchmarkPreset: StateFlow<BenchmarkSizePreset> = _benchmarkPreset.asStateFlow()

    private val _residualInfo = MutableStateFlow(ResidualTestInfo())
    val residualInfo: StateFlow<ResidualTestInfo> = _residualInfo.asStateFlow()

    private val _isCleaningResidual = MutableStateFlow(false)
    val isCleaningResidual: StateFlow<Boolean> = _isCleaningResidual.asStateFlow()

    fun selectMode(mode: TestTabMode) {
        _selectedMode.value = mode
    }

    fun selectVerifyPreset(preset: VerifySizePreset) {
        _verifyPreset.value = preset
    }

    fun selectBenchmarkPreset(preset: BenchmarkSizePreset) {
        _benchmarkPreset.value = preset
    }

    fun checkResidualFiles() {
        if (TestStateBus.isRunning()) return
        val card = storageSnapshot.value.selectedCard
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                SdFileAccessor.inspectResidualTestFolder(getApplication(), card)
            }
            _residualInfo.value = info
        }
    }

    fun cleanResidualFiles() {
        if (TestStateBus.isRunning()) return
        val card = storageSnapshot.value.selectedCard
        viewModelScope.launch {
            _isCleaningResidual.value = true
            withContext(Dispatchers.IO) {
                SdFileAccessor.cleanResidualTestFolder(getApplication(), card)
            }
            StorageRepository.refresh(getApplication())
            _residualInfo.value = ResidualTestInfo()
            _isCleaningResidual.value = false
        }
    }

    fun startSelectedTest() {
        val ctx = getApplication<Application>()
        when (_selectedMode.value) {
            TestTabMode.VERIFY -> {
                TestForegroundService.startVerify(ctx, _verifyPreset.value.targetBytes)
            }
            TestTabMode.BENCHMARK -> {
                TestForegroundService.startBenchmark(ctx, _benchmarkPreset.value.bytes)
            }
        }
    }

    fun cancelRunningTest() {
        TestForegroundService.cancel(getApplication())
    }
}
