package com.muz.sdprobe.feature.audit

import android.content.Context
import com.muz.sdprobe.core.nativebridge.NativeBridge
import com.muz.sdprobe.core.storage.SdCardInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Enjin Audit 4-Peringkat (Hibrid Rust BLAKE3 + Rayon):
 * 1. Imbas inventori fail, folder terbesar & fail 0-byte.
 * 2. Penapis pantas BLAKE3 (64KB awal + 64KB akhir) hanya untuk fail bersaiz sama.
 * 3. Pengesahan hash BLAKE3 penuh untuk calon duplikat tepat.
 * 4. Semakan struktur media sebenar (JPG/PNG/WEBP/GIF/MP4/MOV/MKV/PDF) dalam Rust.
 */
object AuditEngine {

    private val MEDIA_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif",
        "mp4", "mov", "m4v", "3gp", "mkv", "webm", "pdf"
    )

    private const val DIRECT_BATCH_SIZE = 64

    fun runAudit(context: Context, card: SdCardInfo) {
        val startMs = System.currentTimeMillis()
        NativeBridge.resetCancel()

        if (!NativeBridge.isLoaded) {
            AuditStateBus.update(
                AuditRunState.Failed("Enjin Rust Native tidak dimuatkan (${NativeBridge.loadError ?: "-"}). ")
            )
            return
        }

        // =====================================================================
        // PERINGKAT 1: IMBAS INVENTORI FAIL & FOLDER
        // =====================================================================
        AuditStateBus.update(
            AuditRunState.Scanning(
                stageTitle = "Peringkat 1/4: Mengimbas Direktori",
                detailText = "Mengumpul senarai fail pada ${card.label}...",
                progressFraction = null
            )
        )

        val walk = AuditStorageWalker.walkCard(
            context = context,
            card = card,
            isCancelled = { NativeBridge.isCancelled() },
            onProgress = { filesFound, foldersFound ->
                AuditStateBus.update(
                    AuditRunState.Scanning(
                        stageTitle = "Peringkat 1/4: Mengimbas Direktori",
                        detailText = "$filesFound fail • $foldersFound folder ditemui",
                        progressFraction = null
                    )
                )
            }
        ).getOrElse { err ->
            AuditStateBus.update(AuditRunState.Failed(err.message ?: "Gagal mengimbas kad SD."))
            return
        }

        if (walk.cancelled || NativeBridge.isCancelled()) {
            AuditStateBus.update(AuditRunState.Cancelled("Imbasan audit dibatalkan."))
            return
        }

        val allFiles = walk.files
        val totalBytes = allFiles.sumOf { it.sizeBytes }
        val zeroByteFiles = allFiles.filter { it.sizeBytes == 0L }
            .sortedBy { it.relativePath.lowercase() }

        val largestFiles = allFiles.filter { it.sizeBytes > 0L }
            .sortedByDescending { it.sizeBytes }
            .take(40)

        val largestFolders = computeTopFolders(allFiles)

        // =====================================================================
        // PERINGKAT 2: PENAPIS PANTAS BLAKE3 (SAIZ SAMA SAHAJA)
        // =====================================================================
        val sameSizeCandidates = allFiles
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }
            .flatten()

        val quickMatchedCandidates = if (sameSizeCandidates.isNotEmpty()) {
            val quickHashes = hashCandidates(
                context = context,
                candidates = sameSizeCandidates,
                quickOnly = true,
                stageTitle = "Peringkat 2/4: Prapisan Duplikat (BLAKE3)",
                baseProgress = 0.20f,
                progressSpan = 0.25f
            )
            if (NativeBridge.isCancelled()) {
                AuditStateBus.update(AuditRunState.Cancelled("Imbasan audit dibatalkan."))
                return
            }
            quickHashes.entries
                .filter { it.value.isNotBlank() }
                .groupBy { "${it.key.sizeBytes}:${it.value}" }
                .values
                .filter { it.size > 1 }
                .flatten()
                .map { it.key }
        } else {
            emptyList()
        }

        // =====================================================================
        // PERINGKAT 3: PENGESAHAN HASH PENUH BLAKE3
        // =====================================================================
        val duplicateGroups = if (quickMatchedCandidates.isNotEmpty()) {
            val fullHashes = hashCandidates(
                context = context,
                candidates = quickMatchedCandidates,
                quickOnly = false,
                stageTitle = "Peringkat 3/4: Sahkan Duplikat Penuh (BLAKE3)",
                baseProgress = 0.45f,
                progressSpan = 0.30f
            )
            if (NativeBridge.isCancelled()) {
                AuditStateBus.update(AuditRunState.Cancelled("Imbasan audit dibatalkan."))
                return
            }
            fullHashes.entries
                .filter { it.value.isNotBlank() }
                .groupBy { it.value }
                .filter { it.value.size > 1 }
                .map { (hash, entries) ->
                    val sorted = entries.map { it.key }.sortedBy { it.relativePath.lowercase() }
                    DuplicateGroup(
                        blake3Hash = hash,
                        sizePerFile = sorted.first().sizeBytes,
                        files = sorted
                    )
                }
                .sortedByDescending { it.reclaimableBytes }
        } else {
            emptyList()
        }

        // =====================================================================
        // PERINGKAT 4: SEMAKAN HEADER & ATOM MEDIA ROSAK (RUST)
        // =====================================================================
        val mediaCandidates = allFiles.filter { it.extension in MEDIA_EXTENSIONS && it.sizeBytes > 0L }
        val corruptMedia = inspectMediaList(
            context = context,
            mediaFiles = mediaCandidates,
            baseProgress = 0.75f,
            progressSpan = 0.25f
        )

        if (NativeBridge.isCancelled()) {
            AuditStateBus.update(AuditRunState.Cancelled("Imbasan audit dibatalkan."))
            return
        }

        AuditStateBus.update(
            AuditRunState.Completed(
                AuditSummary(
                    cardLabel = card.label,
                    accessMode = walk.accessMode,
                    totalFilesScanned = allFiles.size,
                    totalFoldersScanned = walk.folderCount,
                    totalBytesScanned = totalBytes,
                    largestFiles = largestFiles,
                    largestFolders = largestFolders,
                    duplicateGroups = duplicateGroups,
                    zeroByteFiles = zeroByteFiles,
                    corruptMedia = corruptMedia,
                    elapsedMillis = System.currentTimeMillis() - startMs
                )
            )
        )
    }

    private fun computeTopFolders(files: List<AuditedFile>): List<FolderUsage> {
        val folderTotals = HashMap<String, Long>()
        val folderCounts = HashMap<String, Int>()
        for (f in files) {
            val key = f.parentFolder
            folderTotals[key] = (folderTotals[key] ?: 0L) + f.sizeBytes
            folderCounts[key] = (folderCounts[key] ?: 0) + 1
        }
        return folderTotals.entries
            .sortedByDescending { it.value }
            .take(20)
            .map { (folder, total) ->
                FolderUsage(
                    folderPath = folder,
                    totalBytes = total,
                    fileCount = folderCounts[folder] ?: 0
                )
            }
    }

    private fun hashCandidates(
        context: Context,
        candidates: List<AuditedFile>,
        quickOnly: Boolean,
        stageTitle: String,
        baseProgress: Float,
        progressSpan: Float
    ): Map<AuditedFile, String> {
        val result = LinkedHashMap<AuditedFile, String>(candidates.size)
        val total = candidates.size.coerceAtLeast(1)
        var done = 0
        var lastPush = 0L

        val directItems = candidates.filter { !it.directPath.isNullOrBlank() }
        val safItems = candidates.filter { it.directPath.isNullOrBlank() && it.safUri != null }

        // Direct I/O: kelompok selari Rayon di Rust
        if (directItems.isNotEmpty()) {
            var idx = 0
            while (idx < directItems.size) {
                if (NativeBridge.isCancelled()) return result
                val end = (idx + DIRECT_BATCH_SIZE).coerceAtMost(directItems.size)
                val slice = directItems.subList(idx, end)
                val pathArr = Array(slice.size) { i -> slice[i].directPath.orEmpty() }
                val rawJson = NativeBridge.batchHashPathsBlake3(pathArr, quickOnly)
                val arr = runCatching { JSONArray(rawJson) }.getOrNull()
                if (arr != null) {
                    for (i in slice.indices) {
                        val h = arr.optString(i, "")
                        if (h.isNotBlank()) {
                            result[slice[i]] = h
                        }
                    }
                }
                done += slice.size
                idx = end
                val frac = baseProgress + (done.toFloat() / total.toFloat()) * progressSpan
                AuditStateBus.update(
                    AuditRunState.Scanning(
                        stageTitle = stageTitle,
                        detailText = "$done / $total fail (Rust Rayon)",
                        progressFraction = frac
                    )
                )
            }
        }

        // SAF: serah File Descriptor selamat satu per satu ke Rust
        for (item in safItems) {
            if (NativeBridge.isCancelled()) return result
            val uri = item.safUri ?: continue
            val raw = try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    NativeBridge.hashFdBlake3(pfd.fd, item.sizeBytes, quickOnly)
                }
            } catch (_: Throwable) {
                null
            }
            if (raw != null) {
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val h = json?.optString("hash", "").orEmpty()
                if (h.isNotBlank()) {
                    result[item] = h
                }
            }
            done++
            val now = System.currentTimeMillis()
            if (now - lastPush >= 200L || done == total) {
                lastPush = now
                val frac = baseProgress + (done.toFloat() / total.toFloat()) * progressSpan
                AuditStateBus.update(
                    AuditRunState.Scanning(
                        stageTitle = stageTitle,
                        detailText = "$done / $total fail (SAF → Rust)",
                        progressFraction = frac
                    )
                )
            }
        }

        return result
    }

    private fun inspectMediaList(
        context: Context,
        mediaFiles: List<AuditedFile>,
        baseProgress: Float,
        progressSpan: Float
    ): List<CorruptMediaItem> {
        if (mediaFiles.isEmpty()) return emptyList()
        val corruptList = mutableListOf<CorruptMediaItem>()
        val total = mediaFiles.size
        var done = 0
        var lastPush = 0L

        val directItems = mediaFiles.filter { !it.directPath.isNullOrBlank() }
        val safItems = mediaFiles.filter { it.directPath.isNullOrBlank() && it.safUri != null }

        if (directItems.isNotEmpty()) {
            var idx = 0
            while (idx < directItems.size) {
                if (NativeBridge.isCancelled()) return corruptList
                val end = (idx + DIRECT_BATCH_SIZE).coerceAtMost(directItems.size)
                val slice = directItems.subList(idx, end)
                val pathArr = Array(slice.size) { i -> slice[i].directPath.orEmpty() }
                val rawJson = NativeBridge.batchInspectMediaPaths(pathArr)
                val arr = runCatching { JSONArray(rawJson) }.getOrNull()
                if (arr != null) {
                    for (i in slice.indices) {
                        val reason = arr.optString(i, "")
                        if (reason.isNotBlank()) {
                            corruptList.add(CorruptMediaItem(slice[i], reason))
                        }
                    }
                }
                done += slice.size
                idx = end
                val frac = baseProgress + (done.toFloat() / total.toFloat()) * progressSpan
                AuditStateBus.update(
                    AuditRunState.Scanning(
                        stageTitle = "Peringkat 4/4: Semak Header Media",
                        detailText = "$done / $total fail media (${corruptList.size} rosak)",
                        progressFraction = frac
                    )
                )
            }
        }

        for (item in safItems) {
            if (NativeBridge.isCancelled()) return corruptList
            val uri = item.safUri ?: continue
            val raw = try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    NativeBridge.inspectMediaFd(pfd.fd, item.sizeBytes, item.extension)
                }
            } catch (_: Throwable) {
                null
            }
            if (raw != null) {
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (json?.optBoolean("corrupt", false) == true) {
                    val reason = json.optString("reason", "Struktur fail media rosak")
                    corruptList.add(CorruptMediaItem(item, reason))
                }
            }
            done++
            val now = System.currentTimeMillis()
            if (now - lastPush >= 200L || done == total) {
                lastPush = now
                val frac = baseProgress + (done.toFloat() / total.toFloat()) * progressSpan
                AuditStateBus.update(
                    AuditRunState.Scanning(
                        stageTitle = "Peringkat 4/4: Semak Header Media",
                        detailText = "$done / $total fail media (${corruptList.size} rosak)",
                        progressFraction = frac
                    )
                )
            }
        }

        return corruptList.sortedByDescending { it.file.sizeBytes }
    }
}
