package com.muz.sdprobe.feature.audit

import android.net.Uri

enum class AuditCategory(val label: String) {
    OVERVIEW("Ringkasan"),
    LARGEST("Fail Besar"),
    DUPLICATES("Duplikat"),
    ZERO_BYTE("0-Byte"),
    CORRUPT("Media Rosak")
}

data class AuditedFile(
    val id: String,
    val name: String,
    val relativePath: String,
    val parentFolder: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val directPath: String? = null,
    val safUri: Uri? = null
)

data class FolderUsage(
    val folderPath: String,
    val totalBytes: Long,
    val fileCount: Int
)

data class DuplicateGroup(
    val blake3Hash: String,
    val sizePerFile: Long,
    val files: List<AuditedFile>
) {
    val reclaimableBytes: Long
        get() = sizePerFile * (files.size - 1).coerceAtLeast(0)
}

data class CorruptMediaItem(
    val file: AuditedFile,
    val reason: String
)

data class AuditSummary(
    val cardLabel: String,
    val accessMode: String,
    val totalFilesScanned: Int,
    val totalFoldersScanned: Int,
    val totalBytesScanned: Long,
    val largestFiles: List<AuditedFile>,
    val largestFolders: List<FolderUsage>,
    val duplicateGroups: List<DuplicateGroup>,
    val zeroByteFiles: List<AuditedFile>,
    val corruptMedia: List<CorruptMediaItem>,
    val elapsedMillis: Long,
    val completedAtMillis: Long = System.currentTimeMillis()
) {
    val totalDuplicateCopies: Int
        get() = duplicateGroups.sumOf { (it.files.size - 1).coerceAtLeast(0) }

    val totalDuplicateWasteBytes: Long
        get() = duplicateGroups.sumOf { it.reclaimableBytes }
}

sealed interface AuditRunState {
    data object Idle : AuditRunState

    data class Scanning(
        val stageTitle: String,
        val detailText: String,
        val progressFraction: Float? = null,
        val isCancelling: Boolean = false
    ) : AuditRunState

    data class Completed(val summary: AuditSummary) : AuditRunState
    data class Cancelled(val message: String) : AuditRunState
    data class Failed(val message: String) : AuditRunState
}
