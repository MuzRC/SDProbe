package com.muz.sdprobe.feature.audit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.muz.sdprobe.feature.info.InfoKeyValueRow
import com.muz.sdprobe.feature.info.formatSize

@Composable
fun AuditProgressCard(
    scanning: AuditRunState.Scanning,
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
            Text(
                text = scanning.stageTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            if (scanning.progressFraction != null) {
                LinearProgressIndicator(
                    progress = { scanning.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = scanning.detailText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (scanning.progressFraction != null) {
                    Text(
                        text = "${(scanning.progressFraction * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            OutlinedButton(
                onClick = onCancel,
                enabled = !scanning.isCancelling,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text(if (scanning.isCancelling) "Membatalkan..." else "Batal Imbasan")
            }
        }
    }
}

@Composable
fun AuditOverviewSection(
    summary: AuditSummary,
    onJumpCategory: (AuditCategory) -> Unit
) {
    val hasIssues = summary.duplicateGroups.isNotEmpty() ||
        summary.zeroByteFiles.isNotEmpty() ||
        summary.corruptMedia.isNotEmpty()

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
                    imageVector = if (hasIssues) Icons.Rounded.FileCopy else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Ringkasan Audit (${summary.cardLabel})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            InfoKeyValueRow("Jumlah Fail / Folder", "${summary.totalFilesScanned} fail • ${summary.totalFoldersScanned} folder")
            InfoKeyValueRow("Jumlah Data Diimbas", formatSize(summary.totalBytesScanned))
            InfoKeyValueRow(
                "Fail Duplikat (BLAKE3)",
                "${summary.totalDuplicateCopies} salinan (${formatSize(summary.totalDuplicateWasteBytes)})",
                highlightError = summary.totalDuplicateCopies > 0
            )
            InfoKeyValueRow(
                "Fail Kosong (0-Byte)",
                "${summary.zeroByteFiles.size} fail",
                highlightError = summary.zeroByteFiles.isNotEmpty()
            )
            InfoKeyValueRow(
                "Fail Media Rosak",
                "${summary.corruptMedia.size} fail",
                highlightError = summary.corruptMedia.isNotEmpty()
            )
            InfoKeyValueRow("Mod / Masa", "${summary.accessMode} • ${(summary.elapsedMillis / 1000L).coerceAtLeast(1L)}s")
        }
    }

    // Folder Terbesar (Peta Storan)
    if (summary.largestFolders.isNotEmpty()) {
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
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Folder Paling Banyak Makan Ruang",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                summary.largestFolders.take(8).forEachIndexed { idx, folder ->
                    if (idx > 0) HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = folder.folderPath,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.fileCount} fail",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = formatSize(folder.totalBytes),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    // Pintasan Pantas jika ada isu
    if (hasIssues) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (summary.duplicateGroups.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onJumpCategory(AuditCategory.DUPLICATES) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Lihat Duplikat")
                }
            }
            if (summary.corruptMedia.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onJumpCategory(AuditCategory.CORRUPT) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Lihat Rosak")
                }
            }
        }
    }
}

@Composable
fun LargestFilesSection(
    files: List<AuditedFile>,
    onDeleteSingle: (AuditedFile) -> Unit
) {
    if (files.isEmpty()) {
        EmptyAuditNotice("Tiada fail bersaiz besar ditemui.")
        return
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Top ${files.size} Fail Terbesar",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            files.forEachIndexed { idx, file ->
                if (idx > 0) HorizontalDivider()
                FileActionRow(
                    file = file,
                    subtitle = "${file.relativePath} • ${formatSize(file.sizeBytes)}",
                    onDelete = { onDeleteSingle(file) }
                )
            }
        }
    }
}

@Composable
fun DuplicateGroupsSection(
    groups: List<DuplicateGroup>,
    onDeleteAllCopies: (List<AuditedFile>, Long) -> Unit,
    onDeleteGroupCopies: (DuplicateGroup) -> Unit,
    onDeleteSingle: (AuditedFile) -> Unit
) {
    if (groups.isEmpty()) {
        EmptyAuditNotice("Tiada fail duplikat dikesan (semakan hash BLAKE3 bersih).")
        return
    }

    val allExtraCopies = groups.flatMap { it.files.drop(1) }
    val totalWaste = groups.sumOf { it.reclaimableBytes }

    Button(
        onClick = { onDeleteAllCopies(allExtraCopies, totalWaste) },
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteSweep,
            contentDescription = null,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text("Padam Semua ${allExtraCopies.size} Salinan (Jimat ${formatSize(totalWaste)})")
    }

    groups.forEach { group ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${group.files.size} fail sama • ${formatSize(group.sizePerFile)} setiap satu",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "BLAKE3: ${group.blake3Hash.take(16)}...",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = { onDeleteGroupCopies(group) }) {
                        Text("Simpan 1")
                    }
                }

                group.files.forEachIndexed { idx, file ->
                    HorizontalDivider()
                    val tag = if (idx == 0) "[Asal Disimpan] " else "[Salinan] "
                    FileActionRow(
                        file = file,
                        subtitle = "$tag${file.relativePath}",
                        onDelete = { onDeleteSingle(file) }
                    )
                }
            }
        }
    }
}

@Composable
fun ZeroByteSection(
    files: List<AuditedFile>,
    onDeleteAll: (List<AuditedFile>) -> Unit,
    onDeleteSingle: (AuditedFile) -> Unit
) {
    if (files.isEmpty()) {
        EmptyAuditNotice("Tiada fail kosong (0-byte) ditemui.")
        return
    }

    Button(
        onClick = { onDeleteAll(files) },
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteSweep,
            contentDescription = null,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text("Padam Semua ${files.size} Fail 0-Byte")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            files.take(100).forEachIndexed { idx, file ->
                if (idx > 0) HorizontalDivider()
                FileActionRow(
                    file = file,
                    subtitle = "${file.relativePath} (0 B)",
                    onDelete = { onDeleteSingle(file) }
                )
            }
        }
    }
}

@Composable
fun CorruptMediaSection(
    items: List<CorruptMediaItem>,
    onDeleteAll: (List<AuditedFile>) -> Unit,
    onDeleteSingle: (AuditedFile) -> Unit
) {
    if (items.isEmpty()) {
        EmptyAuditNotice("Semua fail media (JPG/PNG/WEBP/GIF/MP4/MOV/MKV/PDF) lulus semakan header.")
        return
    }

    val totalSize = items.sumOf { it.file.sizeBytes }
    Button(
        onClick = { onDeleteAll(items.map { it.file }) },
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Rounded.BrokenImage,
            contentDescription = null,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text("Padam Semua ${items.size} Media Rosak (${formatSize(totalSize)})")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEachIndexed { idx, item ->
                if (idx > 0) HorizontalDivider()
                FileActionRow(
                    file = item.file,
                    subtitle = "${item.file.relativePath} (${formatSize(item.file.sizeBytes)})\nSebab: ${item.reason}",
                    highlightSubtitleError = true,
                    onDelete = { onDeleteSingle(item.file) }
                )
            }
        }
    }
}

@Composable
private fun FileActionRow(
    file: AuditedFile,
    subtitle: String,
    highlightSubtitleError: Boolean = false,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.InsertDriveFile,
            contentDescription = null,
            tint = if (highlightSubtitleError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlightSubtitleError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "Padam fail",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun EmptyAuditNotice(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
