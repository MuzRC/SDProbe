package com.muz.sdprobe.feature.test

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.storage.ResidualTestInfo
import com.muz.sdprobe.feature.info.InfoKeyValueRow
import com.muz.sdprobe.feature.info.formatSize
import java.util.Locale

@Composable
fun ResidualCleanupBanner(
    info: ResidualTestInfo,
    isCleaning: Boolean,
    onCleanClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "Sisa Fail Ujian Terdahulu Dikesan",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = "Folder .sdprobe_test mengandungi ${info.fileCount} fail (${formatSize(info.totalBytes)}) daripada ujian yang terhenti.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Button(
                onClick = onCleanClick,
                enabled = !isCleaning,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isCleaning) "Membersihkan..." else "Cuci Sisa Fail Sekarang")
            }
        }
    }
}

@Composable
fun VerifyConfigCard(
    selectedPreset: VerifySizePreset,
    availableBytes: Long,
    canStart: Boolean,
    onSelectPreset: (VerifySizePreset) -> Unit,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Fake Capacity & Bad Block Test",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Menulis fail 512 MB berpola unik (anti-mampatan + fsync) sehingga selesai, kemudian menyemak semua blok dari awal dengan CRC32. Fail ujian dipadam automatik selepas tamat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VerifySizePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = preset == selectedPreset,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }

            val estText = if (selectedPreset == VerifySizePreset.FULL) {
                "Sasaran: ~${formatSize((availableBytes - 32L * 1024L * 1024L).coerceAtLeast(0L))} (seluruh ruang kosong)"
            } else {
                val capped = selectedPreset.targetBytes.coerceAtMost(
                    (availableBytes - 32L * 1024L * 1024L).coerceAtLeast(0L)
                )
                "Sasaran: ${formatSize(capped)} (ruang bebas semasa: ${formatSize(availableBytes)})"
            }
            Text(
                text = estText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onStart,
                enabled = canStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text("Mula Ujian Ketulenan")
            }
        }
    }
}

@Composable
fun BenchmarkConfigCard(
    selectedPreset: BenchmarkSizePreset,
    canStart: Boolean,
    onSelectPreset: (BenchmarkSizePreset) -> Unit,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Speed Benchmark (Sequential & Random 4K)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Mengukur kelajuan Sequential Read/Write (fail besar + pengesan drop kelajuan) dan Random 4K Read/Write (MB/s & IOPS) terus melalui Rust native.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BenchmarkSizePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = preset == selectedPreset,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }

            Button(
                onClick = onStart,
                enabled = canStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text("Mula Speed Benchmark")
            }
        }
    }
}

@Composable
fun RunningProgressCard(
    running: TestRunState.Running,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = running.stageTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = String.format(Locale.US, "%.1f MB/s", running.currentSpeedMbps),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LinearProgressIndicator(
                progress = { running.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = running.detailText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(running.progressFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = onCancel,
                enabled = !running.isCancelling,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text(if (running.isCancelling) "Membatalkan..." else "Batal Serta-Merta")
            }
        }
    }
}

@Composable
fun VerifyResultCard(result: VerifyResult) {
    val isHealthy = result.verdict.isHealthy
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isHealthy) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isHealthy) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (isHealthy) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
                Text(
                    text = result.verdict.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isHealthy) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
            }

            InfoKeyValueRow("Kad Diuji", "${result.cardLabel} (${result.accessMode})")
            InfoKeyValueRow("Data Ditulis & Disemak", formatSize(result.totalVerifiedBytes))
            InfoKeyValueRow("Data Sah (Lulus Checksum)", formatSize(result.validBytes))

            if (result.estimatedRealBytes != null) {
                InfoKeyValueRow(
                    label = "Anggaran Kapasiti Sebenar",
                    value = "~${formatSize(result.estimatedRealBytes)} (Dilapor: ${formatSize(result.reportedTotalBytes)})",
                    highlightError = true
                )
            }
            if (result.loopingBlocks > 0L) {
                InfoKeyValueRow("Blok Looping (Tindih)", "${result.loopingBlocks} blok (1 MB)", highlightError = true)
            }
            if (result.blackHoleBlocks > 0L) {
                InfoKeyValueRow("Blok Black Hole (Kosong)", "${result.blackHoleBlocks} blok (1 MB)", highlightError = true)
            }
            if (result.corruptBlocks > 0L) {
                InfoKeyValueRow("Blok Bad Block / Korup", "${result.corruptBlocks} blok (1 MB)", highlightError = true)
            }

            InfoKeyValueRow(
                "Purata Read / Write",
                String.format(Locale.US, "%.1f MB/s / %.1f MB/s", result.avgReadMbps, result.avgWriteMbps)
            )
            InfoKeyValueRow("Tempoh Ujian", formatElapsed(result.elapsedMillis))
        }
    }
}

@Composable
fun BenchmarkResultCard(result: BenchmarkResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Keputusan Speed Benchmark (${formatSize(result.testSizeBytes)})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            InfoKeyValueRow(
                "Sequential Read",
                String.format(Locale.US, "%.2f MB/s", result.seqReadMbps)
            )
            InfoKeyValueRow(
                "Sequential Write",
                String.format(Locale.US, "%.2f MB/s", result.seqWriteMbps)
            )
            InfoKeyValueRow(
                "Julat Write (Min / Maks)",
                String.format(Locale.US, "%.1f / %.1f MB/s", result.seqWriteMinMbps, result.seqWriteMaxMbps)
            )
            InfoKeyValueRow(
                "Random 4K Read",
                String.format(Locale.US, "%.2f MB/s (%.0f IOPS)", result.rand4kReadMbps, result.rand4kReadIops)
            )
            InfoKeyValueRow(
                "Random 4K Write",
                String.format(Locale.US, "%.2f MB/s (%.0f IOPS)", result.rand4kWriteMbps, result.rand4kWriteIops)
            )
            InfoKeyValueRow("Tempoh / Mod", "${formatElapsed(result.elapsedMillis)} • ${result.accessMode}")

            if (result.speedDropDetected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Amaran: Kelajuan tulis jatuh mendadak (>60%). Tanda kad panas (throttling) atau cip NAND mula lemah.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(1L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hrs > 0L -> "${hrs}j ${mins}m ${secs}s"
        mins > 0L -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}
