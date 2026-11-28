package com.muz.sdprobe.feature.audit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.feature.info.formatSize

@Composable
fun AuditScreen(
    viewModel: AuditViewModel
) {
    val storage by viewModel.storageSnapshot.collectAsState()
    val runState by viewModel.runState.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val pendingDelete by viewModel.pendingDelete.collectAsState()
    val actionMessage by viewModel.actionMessage.collectAsState()

    val card = storage.selectedCard
    val isScanning = runState is AuditRunState.Scanning

    val readinessIssue: String? = when {
        card == null -> "Tiada kad SD luaran dikesan. Sila semak di Tab Info dahulu."
        !card.hasWritableAccess -> "Tiada izin akses storan kad SD. Sila beri izin SAF atau All Files Access di Tab Info."
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Kad Kawalan Imbasan
        if (runState is AuditRunState.Scanning) {
            AuditProgressCard(
                scanning = runState as AuditRunState.Scanning,
                onCancel = { viewModel.cancelAudit() }
            )
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FindInPage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Audit Fail & Kesihatan Data",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Mengimbas peta storan (fail & folder terbesar), pengesan duplikat tepat guna BLAKE3 (Rust), fail 0-byte, dan semakan header media JPG/PNG/MP4/PDF rosak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { viewModel.startAudit() },
                        enabled = readinessIssue == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (runState is AuditRunState.Completed) {
                                "Imbas Semula Audit Fail"
                            } else {
                                "Mula Imbasan Audit Fail"
                            }
                        )
                    }
                }
            }
        }

        if (readinessIssue != null && !isScanning) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = readinessIssue,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!actionMessage.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = actionMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.clearActionMessage() }) {
                        Text("OK")
                    }
                }
            }
        }

        when (val current = runState) {
            is AuditRunState.Completed -> {
                val summary = current.summary

                // Penapis kategori hasil audit
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuditCategory.entries.forEach { cat ->
                        val countBadge = when (cat) {
                            AuditCategory.OVERVIEW -> ""
                            AuditCategory.LARGEST -> " (${summary.largestFiles.size})"
                            AuditCategory.DUPLICATES -> " (${summary.totalDuplicateCopies})"
                            AuditCategory.ZERO_BYTE -> " (${summary.zeroByteFiles.size})"
                            AuditCategory.CORRUPT -> " (${summary.corruptMedia.size})"
                        }
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { viewModel.selectCategory(cat) },
                            label = { Text("${cat.label}$countBadge") }
                        )
                    }
                }

                when (selectedCategory) {
                    AuditCategory.OVERVIEW -> AuditOverviewSection(
                        summary = summary,
                        onJumpCategory = { viewModel.selectCategory(it) }
                    )
                    AuditCategory.LARGEST -> LargestFilesSection(
                        files = summary.largestFiles,
                        onDeleteSingle = { file ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Fail?",
                                description = "Fail '${file.name}' (${formatSize(file.sizeBytes)}) akan dipadam secara kekal daripada kad SD.",
                                targets = listOf(file)
                            )
                        }
                    )
                    AuditCategory.DUPLICATES -> DuplicateGroupsSection(
                        groups = summary.duplicateGroups,
                        onDeleteAllCopies = { copies, waste ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Semua Salinan Duplikat?",
                                description = "${copies.size} fail salinan akan dipadam (1 fail asal bagi setiap kumpulan kekal disimpan). Ruang dijimatkan: ${formatSize(waste)}.",
                                targets = copies
                            )
                        },
                        onDeleteGroupCopies = { group ->
                            val extras = group.files.drop(1)
                            viewModel.promptDeleteFiles(
                                title = "Simpan 1 Fail Asal?",
                                description = "${extras.size} salinan duplikat akan dipadam (${formatSize(group.reclaimableBytes)}) manakala '${group.files.first().name}' dikekalkan.",
                                targets = extras
                            )
                        },
                        onDeleteSingle = { file ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Fail Duplikat?",
                                description = "Padam '${file.relativePath}' (${formatSize(file.sizeBytes)}) secara kekal?",
                                targets = listOf(file)
                            )
                        }
                    )
                    AuditCategory.ZERO_BYTE -> ZeroByteSection(
                        files = summary.zeroByteFiles,
                        onDeleteAll = { allZero ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Semua Fail 0-Byte?",
                                description = "${allZero.size} fail kosong (0-byte) akan dibersihkan daripada kad SD.",
                                targets = allZero
                            )
                        },
                        onDeleteSingle = { file ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Fail 0-Byte?",
                                description = "Padam '${file.relativePath}'?",
                                targets = listOf(file)
                            )
                        }
                    )
                    AuditCategory.CORRUPT -> CorruptMediaSection(
                        items = summary.corruptMedia,
                        onDeleteAll = { allCorrupt ->
                            val bytes = allCorrupt.sumOf { it.sizeBytes }
                            viewModel.promptDeleteFiles(
                                title = "Padam Semua Media Rosak?",
                                description = "${allCorrupt.size} fail media yang gagal semakan header (${formatSize(bytes)}) akan dipadam secara kekal.",
                                targets = allCorrupt
                            )
                        },
                        onDeleteSingle = { file ->
                            viewModel.promptDeleteFiles(
                                title = "Padam Media Rosak?",
                                description = "Padam '${file.relativePath}' (${formatSize(file.sizeBytes)}) secara kekal?",
                                targets = listOf(file)
                            )
                        }
                    )
                }
            }

            is AuditRunState.Cancelled -> {
                AuditNoticeBanner(title = "Imbasan Dibatalkan", body = current.message, isError = false)
            }

            is AuditRunState.Failed -> {
                AuditNoticeBanner(title = "Audit Gagal", body = current.message, isError = true)
            }

            else -> Unit
        }
    }

    val deleteReq = pendingDelete
    if (deleteReq != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDeletePrompt() },
            title = { Text(deleteReq.title, fontWeight = FontWeight.SemiBold) },
            text = { Text(deleteReq.description) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDelete() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Padam Kekal")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDeletePrompt() }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun AuditNoticeBanner(title: String, body: String, isError: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
