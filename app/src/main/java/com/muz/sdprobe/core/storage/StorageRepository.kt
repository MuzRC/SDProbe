package com.muz.sdprobe.core.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

data class StorageSnapshot(
    val cards: List<SdCardInfo> = emptyList(),
    val selectedCardId: String? = null,
    val diagnostics: SdHardwareDiagnostics? = null,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val hasAllFilesAccess: Boolean = false,
    val isRefreshing: Boolean = false
) {
    val selectedCard: SdCardInfo?
        get() = cards.firstOrNull { it.id == selectedCardId } ?: cards.firstOrNull()
}

/**
 * Repositori tunggal untuk keadaan SD card & Shizuku supaya Tab 1, 2, 3, dan 4
 * sentiasa merujuk kepada kad sasaran dan mod akses yang sama.
 */
object StorageRepository {

    private val _snapshot = MutableStateFlow(StorageSnapshot())
    val snapshot: StateFlow<StorageSnapshot> = _snapshot.asStateFlow()

    suspend fun refresh(context: Context) {
        val appContext = context.applicationContext
        ShizukuManager.initIfNeeded()
        ShizukuManager.refreshStatus()

        _snapshot.update { it.copy(isRefreshing = true) }

        val cards = withContext(Dispatchers.IO) {
            StorageLocator.scanRemovableSdCards(appContext)
        }
        val allFilesOk = StorageLocator.hasAllFilesAccess(appContext)
        val currentSelectedId = _snapshot.value.selectedCardId
        val nextSelected = cards.firstOrNull { it.id == currentSelectedId } ?: cards.firstOrNull()
        val shizukuStatus = ShizukuManager.status.value

        val diag = if (nextSelected != null && ShizukuManager.isServiceReady()) {
            ShizukuManager.collectDiagnostics(nextSelected.uuid, nextSelected.mountPath)
        } else {
            null
        }

        _snapshot.value = StorageSnapshot(
            cards = cards,
            selectedCardId = nextSelected?.id,
            diagnostics = diag,
            shizukuStatus = shizukuStatus,
            hasAllFilesAccess = allFilesOk,
            isRefreshing = false
        )
    }

    suspend fun selectCard(context: Context, cardId: String) {
        _snapshot.update { it.copy(selectedCardId = cardId) }
        refresh(context)
    }

    suspend fun onSafTreeGranted(context: Context, uri: Uri) {
        val selectedUuid = _snapshot.value.selectedCard?.uuid
        SafGrantStore.persistTreeUri(context.applicationContext, uri, selectedUuid)
        refresh(context)
    }

    fun syncShizukuStatus(status: ShizukuStatus) {
        _snapshot.update { it.copy(shizukuStatus = status) }
    }
}
