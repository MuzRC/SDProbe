package com.muz.sdprobe.feature.format

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.muz.sdprobe.core.storage.SdHardwareDiagnostics
import com.muz.sdprobe.core.storage.ShizukuStatus
import com.muz.sdprobe.feature.info.InfoKeyValueRow
import java.util.Locale

@Composable
fun ShizukuFormatCard(
    shizukuStatus: ShizukuStatus,
    diagnostics: SdHardwareDiagnostics?,
    enabled: Boolean,
    onRequestShizuku: () -> Unit,
    onFormatClick: () -> Unit,
    onRebuildPartitionClick: () -> Unit
) {
    val isShizukuActive = shizukuStatus == ShizukuStatus.ACTIVE_SHELL ||
        shizukuStatus == ShizukuStatus.ACTIVE_ROOT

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
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Format Sebenar (Mod Shizuku)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Memanggil pengurus storan rasmi Android (sm format / sm partition) untuk membina semula filesystem exFAT/FAT32 secara bersih tanpa root. Penapis keselamatan hanya membenarkan volume public: boleh alih.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!isShizukuActive) {
                Text(
                    text = shizukuStatus.detailLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (shizukuStatus == ShizukuStatus.NEEDS_PERMISSION) {
                    Button(
                        onClick = onRequestShizuku,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Beri Kebenaran Shizuku")
                    }
                }
            } else {
                InfoKeyValueRow("Volume ID Sasaran", diagnostics?.smVolumeId?.ifBlank { "-" } ?: "-")
                InfoKeyValueRow("Disk ID Sasaran", diagnostics?.smDiskId?.ifBlank { "-" } ?: "-")

                Button(
                    onClick = onFormatClick,
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Format Kad SD (sm format)")
                }

                OutlinedButton(
                    onClick = onRebuildPartitionClick,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Bina Semula Partition (sm partition public)")
                }
            }
        }
    }
}

@Composable
fun StandardWipeCard(
    hasWritableAccess: Boolean,
    enabled: Boolean,
    onDeepWipeClick: () -> Unit,
    onOpenStorageSettings: () -> Unit
) {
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
                    imageVector = Icons.Rounded.CleaningServices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Deep Wipe / Zero-Fill (Mod Standard)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Memadam semua fail dan menimpa seluruh ruang kosong kad SD dengan data sifar (0x00) melalui enjin Rust native (berjalan di latar belakang dengan WakeLock). Sesuai sebelum menjual atau membuang kad SD.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!hasWritableAccess) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Perlukan izin SAF atau All Files Access di Tab Info untuk Deep Wipe.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Button(
                onClick = onDeepWipeClick,
                enabled = enabled && hasWritableAccess,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Mula Deep Wipe (Zero-Fill 0x00)")
            }

            OutlinedButton(
                onClick = onOpenStorageSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text("Pintas ke Storage Settings Android")
            }
        }
    }
}

@Composable
fun FormatRunningCard(
    running: FormatRunState.Running,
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
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (running.speedMbps > 0.0) {
                    Text(
                        text = String.format(Locale.US, "%.1f MB/s", running.speedMbps),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (running.progressFraction != null) {
                LinearProgressIndicator(
                    progress = { running.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Text(
                text = running.detailText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (running.isCancellable) {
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
}

@Composable
fun FormatResultNoticeCard(
    title: String,
    message: String,
    isSuccess: Boolean,
    isError: Boolean
) {
    val bgColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isSuccess -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fgColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isSuccess -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = bgColor)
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
                    imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = fgColor
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = fgColor
            )
        }
    }
}
