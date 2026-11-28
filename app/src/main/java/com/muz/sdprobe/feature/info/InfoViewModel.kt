package com.muz.sdprobe.feature.info

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muz.sdprobe.core.storage.ShizukuManager
import com.muz.sdprobe.core.storage.ShizukuStatus
import com.muz.sdprobe.core.storage.StorageLocator
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.core.storage.StorageSnapshot
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class InfoViewModel(application: Application) : AndroidViewModel(application) {

    val snapshot: StateFlow<StorageSnapshot> = StorageRepository.snapshot

    init {
        ShizukuManager.initIfNeeded()
        observeShizukuChanges()
        refreshAll()
    }

    private fun observeShizukuChanges() {
        viewModelScope.launch {
            ShizukuManager.status.collectLatest { status ->
                StorageRepository.syncShizukuStatus(status)
                if (status == ShizukuStatus.ACTIVE_SHELL || status == ShizukuStatus.ACTIVE_ROOT) {
                    StorageRepository.refresh(getApplication())
                }
            }
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            StorageRepository.refresh(getApplication())
        }
    }

    fun selectCard(cardId: String) {
        viewModelScope.launch {
            StorageRepository.selectCard(getApplication(), cardId)
        }
    }

    fun requestShizukuPermission() {
        ShizukuManager.requestPermission()
    }

    fun onSafUriSelected(uri: Uri) {
        viewModelScope.launch {
            StorageRepository.onSafTreeGranted(getApplication(), uri)
        }
    }

    fun buildAllFilesIntent(): Intent {
        return StorageLocator.buildAllFilesAccessIntent(getApplication())
    }

    fun buildSafPickerIntent(): Intent {
        val uuid = snapshot.value.selectedCard?.uuid
        return StorageLocator.buildSafPickerIntent(getApplication(), uuid)
    }
}
