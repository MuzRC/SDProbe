package com.muz.sdprobe.feature.audit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muz.sdprobe.core.nativebridge.NativeBridge
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.core.storage.StorageSnapshot
import com.muz.sdprobe.feature.test.TestStateBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingDeleteRequest(
    val title: String,
    val description: String,
    val targets: List<AuditedFile>
)

class AuditViewModel(application: Application) : AndroidViewModel(application) {

    val storageSnapshot: StateFlow<StorageSnapshot> = StorageRepository.snapshot
    val runState: StateFlow<AuditRunState> = AuditStateBus.state

    private val _selectedCategory = MutableStateFlow(AuditCategory.OVERVIEW)
    val selectedCategory: StateFlow<AuditCategory> = _selectedCategory.asStateFlow()

    private val _pendingDelete = MutableStateFlow<PendingDeleteRequest?>(null)
    val pendingDelete: StateFlow<PendingDeleteRequest?> = _pendingDelete.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun selectCategory(category: AuditCategory) {
        _selectedCategory.value = category
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun startAudit() {
        if (AuditStateBus.isScanning()) return
        if (TestStateBus.isRunning()) {
            AuditStateBus.update(
                AuditRunState.Failed("Sila tunggu ujian di Tab Uji selesai sebelum memulakan audit fail.")
            )
            return
        }

        val card = storageSnapshot.value.selectedCard
        if (card == null) {
            AuditStateBus.update(AuditRunState.Failed("Tiada kad SD luaran dikesan."))
            return
        }

        if (!AuditStateBus.tryAcquireLock()) return

        val appCtx = getApplication<Application>()
        auditWorkerScope.launch {
            try {
                AuditEngine.runAudit(appCtx, card)
            } catch (t: Throwable) {
                AuditStateBus.update(
                    AuditRunState.Failed(t.message ?: "Ralat tidak dijangka semasa audit fail.")
                )
            } finally {
                AuditStateBus.releaseLock()
            }
        }
    }

    fun cancelAudit() {
        NativeBridge.requestCancel()
        AuditStateBus.markCancelling()
    }

    fun promptDeleteFiles(title: String, description: String, targets: List<AuditedFile>) {
        if (targets.isEmpty()) return
        _pendingDelete.value = PendingDeleteRequest(title, description, targets)
    }

    fun dismissDeletePrompt() {
        _pendingDelete.value = null
    }

    fun confirmDelete() {
        val req = _pendingDelete.value ?: return
        _pendingDelete.value = null

        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val deletedIds = HashSet<String>()
            var freedBytes = 0L

            withContext(Dispatchers.IO) {
                for (file in req.targets) {
                    if (AuditStorageWalker.deleteFile(ctx, file)) {
                        deletedIds.add(file.id)
                        freedBytes += file.sizeBytes
                    }
                }
            }

            if (deletedIds.isNotEmpty()) {
                pruneDeletedFromSummary(deletedIds)
                StorageRepository.refresh(ctx)
                _actionMessage.value =
                    "${deletedIds.size} daripada ${req.targets.size} fail berjaya dipadam."
            } else {
                _actionMessage.value =
                    "Gagal memadam fail. Pastikan kad SD tidak dalam mod Read-Only dan izin tulis aktif."
            }
        }
    }

    private fun pruneDeletedFromSummary(deletedIds: Set<String>) {
        val current = (AuditStateBus.state.value as? AuditRunState.Completed)?.summary ?: return

        val nextLargest = current.largestFiles.filterNot { it.id in deletedIds }
        val nextZero = current.zeroByteFiles.filterNot { it.id in deletedIds }
        val nextCorrupt = current.corruptMedia.filterNot { it.file.id in deletedIds }
        val nextDupes = current.duplicateGroups.mapNotNull { group ->
            val rem = group.files.filterNot { it.id in deletedIds }
            if (rem.size > 1) group.copy(files = rem) else null
        }

        val updated = current.copy(
            largestFiles = nextLargest,
            zeroByteFiles = nextZero,
            corruptMedia = nextCorrupt,
            duplicateGroups = nextDupes
        )
        AuditStateBus.update(AuditRunState.Completed(updated))
    }

    companion object {
        // Kekal hidup apabila pengguna bertukar tab atau pusing skrin
        private val auditWorkerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
