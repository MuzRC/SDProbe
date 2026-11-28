package com.muz.sdprobe.feature.report

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.feature.audit.AuditStateBus
import com.muz.sdprobe.feature.test.TestStateBus

@Composable
fun ReportExportDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val storage by StorageRepository.snapshot.collectAsState()
    val lastVerify by TestStateBus.lastVerifyResult.collectAsState()
    val lastBench by TestStateBus.lastBenchmarkResult.collectAsState()
    val lastAudit by AuditStateBus.lastSummary.collectAsState()

    var selectedFormat by remember { mutableStateOf(ReportFormat.TXT) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            val res = ReportExporter.writeToSafUri(context, uri, selectedFormat)
            res.fold(
                onSuccess = {
                    isError = false
                    statusMessage = "Laporan ${selectedFormat.extension.uppercase()} berjaya disimpan."
                },
                onFailure = { err ->
                    isError = true
                    statusMessage = err.message ?: "Gagal menyimpan fail laporan."
                }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Eksport Laporan Diagnostik",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Data sedia disertakan dalam laporan:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SectionAvailabilityRow("Info Kad SD & Perkakasan", storage.selectedCard != null)
                SectionAvailabilityRow("Ujian Ketulenan (Fake Capacity)", lastVerify != null)
                SectionAvailabilityRow("Speed Benchmark (Seq + 4K)", lastBench != null)
                SectionAvailabilityRow("Audit Fail (BLAKE3 & Media)", lastAudit != null)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt.extension.uppercase()) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        saveDocumentLauncher.launch(ReportExporter.suggestedFileName(selectedFormat))
                    }
                ) {
                    Text("Simpan Fail")
                }
                Button(
                    onClick = {
                        val res = ReportExporter.shareReport(context, selectedFormat)
                        res.onFailure { err ->
                            isError = true
                            statusMessage = err.message ?: "Gagal membuka menu kongsi."
                        }
                    }
                ) {
                    Text("Kongsi")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

@Composable
private fun SectionAvailabilityRow(label: String, available: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (available) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
