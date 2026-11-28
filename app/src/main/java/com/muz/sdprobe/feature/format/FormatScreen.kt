package com.muz.sdprobe.feature.format

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.storage.MountAccessState
import com.muz.sdprobe.feature.info.formatSize

@Composable
fun FormatScreen(
    viewModel: FormatViewModel
) {
    val storage by viewModel.storageSnapshot.collectAsState()
    val runState by viewModel.runState.collectAsState()
    val pendingConfirm by viewModel.pendingConfirmation.collectAsState()

    val card = storage.selectedCard
    val isRunning = runState is FormatRunState.Running

    val mountState = storage.diagnostics?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
        ?: card?.mountStateFallback
        ?: MountAccessState.UNKNOWN

    val isReadOnly = mountState == MountAccessState.READ_ONLY

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Kad Sasaran Aktif (sentiasa jelas sebelum apa-apa tindakan pemadaman)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SdCard,
                    contentDescription = null,
                    tint = if (card != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card?.label ?: "Tiada Kad SD Luaran Dikesan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (card != null) {
                            "UUID: ${card.uuid ?: "-"} • ${formatSize(card.totalBytes)} • ${mountState.label}"
                        } else {
                            "Storan dalaman fon dikunci daripada semua operasi format & wipe."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (isReadOnly && card != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Kad SD dikesan dalam mod Read-Only. Deep Wipe tidak boleh dijalankan; anda masih boleh mencuba Format / Rebuild Partition melalui Shizuku jika masalah berpunca daripada filesystem korup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        when (val current = runState) {
            is FormatRunState.Running -> {
                FormatRunningCard(
                    running = current,
                    onCancel = { viewModel.cancelActiveWipe() }
                )
            }
            else -> {
                ShizukuFormatCard(
                    shizukuStatus = storage.shizukuStatus,
                    diagnostics = storage.diagnostics,
                    enabled = card != null && !isRunning,
                    onRequestShizuku = { viewModel.requestShizukuPermission() },
                    onFormatClick = { viewModel.requestAction(DestructiveAction.SHIZUKU_FORMAT) },
                    onRebuildPartitionClick = {
                        viewModel.requestAction(DestructiveAction.SHIZUKU_REBUILD_PARTITION)
                    }
                )

                StandardWipeCard(
                    hasWritableAccess = card?.hasWritableAccess == true,
                    enabled = card != null && !isReadOnly && !isRunning,
                    onDeepWipeClick = { viewModel.requestAction(DestructiveAction.STANDARD_DEEP_WIPE) },
                    onOpenStorageSettings = { viewModel.openAndroidStorageSettings() }
                )
            }
        }

        when (val current = runState) {
            is FormatRunState.Completed -> FormatResultNoticeCard(
                title = current.title,
                message = current.details,
                isSuccess = true,
                isError = false
            )
            is FormatRunState.Cancelled -> FormatResultNoticeCard(
                title = "Operasi Dibatalkan",
                message = current.message,
                isSuccess = false,
                isError = false
            )
            is FormatRunState.Failed -> FormatResultNoticeCard(
                title = "Operasi Gagal",
                message = current.message,
                isSuccess = false,
                isError = true
            )
            else -> Unit
        }
    }

    val confirm = pendingConfirm
    if (confirm != null) {
        FormatConfirmDialog(
            pending = confirm,
            onConfirm = { viewModel.confirmAndExecute() },
            onDismiss = { viewModel.dismissConfirmation() }
        )
    }
}
