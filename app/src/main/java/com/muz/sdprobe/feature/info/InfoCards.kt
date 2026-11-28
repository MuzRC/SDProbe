package com.muz.sdprobe.feature.info

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.storage.CidInfo
import com.muz.sdprobe.core.storage.CidReadStatus
import com.muz.sdprobe.core.storage.MountAccessState
import com.muz.sdprobe.core.storage.SdCardInfo
import com.muz.sdprobe.core.storage.SdHardwareDiagnostics
import com.muz.sdprobe.core.storage.ShizukuStatus
import java.util.Locale

@Composable
fun CapacitySummaryCard(
    card: SdCardInfo
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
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
                    imageVector = Icons.Rounded.SdCard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "UUID: ${card.uuid ?: "-"} • ${card.mountPath ?: "Tiada laluan mount"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (card.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { card.usedFraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Digunakan: ${formatSize(card.usedBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Kosong: ${formatSize(card.availableBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                InfoKeyValueRow("Jumlah Kapasiti (Partition)", formatSize(card.totalBytes))
            } else {
                Text(
                    text = "Kapasiti tidak dapat dibaca (status: ${card.state}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun FilesystemMountCard(
    card: SdCardInfo,
    diagnostics: SdHardwareDiagnostics?
) {
    val mountState = diagnostics?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
        ?: card.mountStateFallback
    val isReadOnlyWarning = mountState == MountAccessState.READ_ONLY
    val fsLabel = diagnostics?.filesystemType?.ifBlank { null }
        ?: "Aktifkan Shizuku untuk kesan jenis tepat (exFAT/FAT32)"
    val clusterBytes = diagnostics?.clusterSizeBytes?.takeIf { it > 0L }
        ?: card.statFsBlockSize

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                    imageVector = if (isReadOnlyWarning) Icons.Rounded.Warning else Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = if (isReadOnlyWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Filesystem & Status Mount",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            InfoKeyValueRow("Jenis Filesystem", fsLabel)
            InfoKeyValueRow(
                label = "Status Mount",
                value = mountState.label,
                highlightError = isReadOnlyWarning
            )
            InfoKeyValueRow(
                label = "Saiz Blok / Kluster",
                value = if (clusterBytes > 0L) formatClusterSize(clusterBytes) else "-"
            )
            if (diagnostics != null) {
                if (diagnostics.smVolumeId.isNotBlank()) {
                    InfoKeyValueRow("Volume ID (sm)", diagnostics.smVolumeId)
                }
                if (diagnostics.smDiskId.isNotBlank()) {
                    InfoKeyValueRow("Disk ID (sm)", diagnostics.smDiskId)
                }
                if (diagnostics.blockDevicePath.isNotBlank()) {
                    InfoKeyValueRow("Peranti Blok", diagnostics.blockDevicePath)
                }
            }
        }
    }
}

@Composable
fun HardwareCidCard(
    shizukuStatus: ShizukuStatus,
    cid: CidInfo?,
    onRequestShizuku: () -> Unit
) {
    val isShizukuActive = shizukuStatus == ShizukuStatus.ACTIVE_SHELL ||
        shizukuStatus == ShizukuStatus.ACTIVE_ROOT

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Perkakasan CID & Pengilang (Shizuku Boost)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!isShizukuActive) {
                Text(
                    text = shizukuStatus.detailLabel,
                    style = MaterialTheme.typography.bodySmall,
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
                return@Column
            }

            when (cid?.status ?: CidReadStatus.NOT_CHECKED) {
                CidReadStatus.AVAILABLE -> {
                    InfoKeyValueRow("Pengilang (MID)", cid!!.manufacturerName.ifBlank { "-" })
                    InfoKeyValueRow("Nama Produk", cid.productName.ifBlank { "-" })
                    InfoKeyValueRow("OEM ID", cid.oemId.ifBlank { "-" })
                    InfoKeyValueRow("Tarikh Kilang", cid.manufacturingDate.ifBlank { "-" })
                    InfoKeyValueRow("Jenis / Blok", "${cid.cardType.ifBlank { "SD" }} (${cid.blockDevice})")
                    if (cid.rawHardwareBytes > 0L) {
                        InfoKeyValueRow("Kapasiti Mentah (NAND)", formatSize(cid.rawHardwareBytes))
                    }
                    if (cid.serialHex.isNotBlank()) {
                        InfoKeyValueRow("No. Siri", cid.serialHex)
                    }
                    if (cid.cidRaw.isNotBlank()) {
                        Text(
                            text = "CID: ${cid.cidRaw}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                CidReadStatus.SELINUX_BLOCKED -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${CidReadStatus.SELINUX_BLOCKED.label} (Sekatan Biasa ROM)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "${cid?.note?.ifBlank { "ROM menyekat bacaan CID mentah pada mod ADB." } ?: "ROM menyekat bacaan CID mentah pada mod ADB."} Ini bukan kerosakan kad — semua ujian, audit & format tetap berfungsi penuh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    Text(
                        text = cid?.note?.ifBlank { null } ?: (cid?.status?.label ?: "Tiada data CID."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AccessAndEngineCard(
    hasAllFilesAccess: Boolean,
    hasSafGrant: Boolean,
    rustLoaded: Boolean,
    rustInfo: String,
    onOpenAllFiles: () -> Unit,
    onOpenSafPicker: () -> Unit
) {
    val safOkOrOptional = hasSafGrant || hasAllFilesAccess
    val safDetail = when {
        hasSafGrant -> "Folder SAF berdaftar"
        hasAllFilesAccess -> "Pilihan (All Files Access sudah aktif untuk Direct I/O)"
        else -> "Diperlukan jika All Files Access tidak diaktifkan"
    }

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
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Akses Storan & Enjin Native",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            StatusCheckRow("All Files Access", hasAllFilesAccess)
            StatusCheckRow("Izin SAF Kad SD", safOkOrOptional, detail = safDetail)
            StatusCheckRow("Enjin Rust JNI", rustLoaded, detail = rustInfo)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAllFiles,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (hasAllFilesAccess) "All Files ✓" else "Beri All Files",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onOpenSafPicker,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Text(
                        text = if (hasSafGrant) "Tukar SAF" else "Pilih SAF",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCheckRow(label: String, ok: Boolean, detail: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
fun InfoKeyValueRow(
    label: String,
    value: String,
    highlightError: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 10.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (highlightError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

fun formatSize(bytes: Long): String {
    if (bytes < 0L) return "-"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    val tb = gb * 1024.0
    return when {
        bytes >= tb -> String.format(Locale.US, "%.2f TB", bytes / tb)
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

private fun formatClusterSize(bytes: Long): String {
    return if (bytes >= 1024L && bytes % 1024L == 0L) {
        "${bytes / 1024L} KB ($bytes B)"
    } else {
        "$bytes B"
    }
}
