package com.muz.sdprobe.feature.format

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muz.sdprobe.core.storage.ShizukuManager
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.core.storage.StorageSnapshot
import com.muz.sdprobe.feature.audit.AuditStateBus
import com.muz.sdprobe.feature.test.TestStateBus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FormatViewModel(application: Application) : AndroidViewModel(application) {

    val storageSnapshot: StateFlow<StorageSnapshot> = StorageRepository.snapshot
    val runState: StateFlow<FormatRunState> = FormatStateBus.state

    private val _pendingConfirmation = MutableStateFlow<PendingFormatConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingFormatConfirmation?> = _pendingConfirmation.asStateFlow()

    fun requestAction(action: DestructiveAction) {
        if (FormatStateBus.isRunning()) return
        if (TestStateBus.isRunning() || AuditStateBus.isScanning()) {
            FormatStateBus.update(
                FormatRunState.Failed("Sila hentikan ujian atau imbasan Audit yang sedang berjalan dahulu.")
            )
            return
        }

        val snap = storageSnapshot.value
        val card = snap.selectedCard
        if (card == null) {
            FormatStateBus.update(FormatRunState.Failed("Tiada kad SD luaran dikesan."))
            return
        }

        val targetId = when (action) {
            DestructiveAction.SHIZUKU_FORMAT -> snap.diagnostics?.smVolumeId.orEmpty().ifBlank { "Auto-sahkan public:" }
            DestructiveAction.SHIZUKU_REBUILD_PARTITION -> snap.diagnostics?.smDiskId.orEmpty().ifBlank { "Auto-sahkan disk:" }
            DestructiveAction.STANDARD_DEEP_WIPE -> card.mountPath ?: "SAF Tree"
        }

        _pendingConfirmation.value = PendingFormatConfirmation(
            action = action,
            cardLabel = card.label,
            cardUuid = card.uuid ?: "-",
            cardTotalBytes = card.totalBytes,
            targetVolumeOrDiskId = targetId
        )
    }

    fun dismissConfirmation() {
        _pendingConfirmation.value = null
    }

    fun confirmAndExecute() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null

        when (pending.action) {
            DestructiveAction.STANDARD_DEEP_WIPE -> {
                WipeForegroundService.start(getApplication())
            }
            DestructiveAction.SHIZUKU_FORMAT,
            DestructiveAction.SHIZUKU_REBUILD_PARTITION -> {
                runShizukuFormat(pending.action)
            }
        }
    }

    fun cancelActiveWipe() {
        WipeForegroundService.cancel(getApplication())
    }

    fun requestShizukuPermission() {
        ShizukuManager.requestPermission()
    }

    fun openAndroidStorageSettings() {
        val ctx = getApplication<Application>()
        val candidates = listOf(
            Intent(Settings.ACTION_MEMORY_CARD_SETTINGS),
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(intent)
                return
            } catch (_: Throwable) {
                // Cuba intent sandaran
            }
        }
    }

    private fun runShizukuFormat(action: DestructiveAction) {
        if (!FormatStateBus.tryAcquireLock()) return
        val snap = storageSnapshot.value
        val card = snap.selectedCard
        if (card == null) {
            FormatStateBus.releaseLock()
            FormatStateBus.update(FormatRunState.Failed("Tiada kad SD luaran dikesan."))
            return
        }

        viewModelScope.launch {
            try {
                FormatStateBus.update(
                    FormatRunState.Running(
                        action = action,
                        stageTitle = action.title,
                        detailText = "Menghantar arahan rasmi pengurus storan Android (sm)...",
                        progressFraction = null,
                        isCancellable = false
                    )
                )

                val result = when (action) {
                    DestructiveAction.SHIZUKU_FORMAT ->
                        ShizukuFormatter.formatPublicVolume(card, snap.diagnostics)
                    DestructiveAction.SHIZUKU_REBUILD_PARTITION ->
                        ShizukuFormatter.rebuildPublicPartition(card, snap.diagnostics)
                    DestructiveAction.STANDARD_DEEP_WIPE ->
                        ShizukuFormatter.FormatExecutionResult(false, "Tindakan tidak sah.", "")
                }

                if (result.success) {
                    // Beri masa kepada Android mount semula volume baharu
                    FormatStateBus.update(
                        FormatRunState.Running(
                            action = action,
                            stageTitle = "Memasang Semula Kad SD...",
                            detailText = "Menunggu Android mount semula filesystem baharu...",
                            progressFraction = 0.85f,
                            isCancellable = false
                        )
                    )
                    delay(2500L)
                    StorageRepository.refresh(getApplication())

                    FormatStateBus.update(
                        FormatRunState.Completed(
                            action = action,
                            title = "Format Sebenar Berjaya",
                            details = result.message
                        )
                    )
                } else {
                    FormatStateBus.update(FormatRunState.Failed(result.message))
                }
            } catch (t: Throwable) {
                FormatStateBus.update(
                    FormatRunState.Failed(t.message ?: "Ralat semasa melaksanakan format Shizuku.")
                )
            } finally {
                FormatStateBus.releaseLock()
            }
        }
    }
}
