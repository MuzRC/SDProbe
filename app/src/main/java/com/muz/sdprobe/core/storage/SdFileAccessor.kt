package com.muz.sdprobe.core.storage

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import java.io.File

data class ResidualTestInfo(
    val exists: Boolean = false,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L
)

/**
 * Mengurus akses fail hibrid untuk ujian SD card (Fake Capacity & Speed Benchmark):
 * 1. Direct I/O pada akar SD card jika kernel/ROM benarkan.
 * 2. Direct I/O pada folder khas aplikasi di SD card (getExternalFilesDirs ->
 *    /storage/<UUID>/Android/data/com.muz.sdprobe/files/sdprobe_test) — sentiasa dibenarkan
 *    pada Android 11–17 tanpa perlu SAF dan menguji ruang bebas partition SD yang sama.
 * 3. SAF (DocumentFile + File Descriptor) sebagai sandaran terakhir.
 */
object SdFileAccessor {

    const val TEST_FOLDER_NAME = ".sdprobe_test"
    private const val APP_TEST_SUBDIR = "sdprobe_test"

    sealed interface TestWorkspace {
        fun openOrCreate(fileName: String, mode: String): ParcelFileDescriptor?
        fun openExistingForRead(fileName: String): ParcelFileDescriptor?
        fun deleteFile(fileName: String): Boolean
        fun cleanupAll(): Boolean
        val accessModeLabel: String
    }

    private class DirectWorkspace(
        private val rootDir: File,
        override val accessModeLabel: String
    ) : TestWorkspace {

        override fun openOrCreate(fileName: String, mode: String): ParcelFileDescriptor? {
            if (!rootDir.exists()) rootDir.mkdirs()
            val target = File(rootDir, fileName)
            val flags = when (mode) {
                "r" -> ParcelFileDescriptor.MODE_READ_ONLY
                "w", "wt" -> ParcelFileDescriptor.MODE_WRITE_ONLY or
                    ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE
                else -> ParcelFileDescriptor.MODE_READ_WRITE or
                    ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            }
            return try {
                ParcelFileDescriptor.open(target, flags)
            } catch (_: Throwable) {
                null
            }
        }

        override fun openExistingForRead(fileName: String): ParcelFileDescriptor? {
            val target = File(rootDir, fileName)
            if (!target.exists()) return null
            return try {
                ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (_: Throwable) {
                null
            }
        }

        override fun deleteFile(fileName: String): Boolean {
            return try {
                File(rootDir, fileName).delete()
            } catch (_: Throwable) {
                false
            }
        }

        override fun cleanupAll(): Boolean {
            return try {
                if (rootDir.exists()) {
                    rootDir.deleteRecursively()
                } else {
                    true
                }
            } catch (_: Throwable) {
                false
            }
        }
    }

    private class SafWorkspace(
        private val context: Context,
        private val testDir: DocumentFile
    ) : TestWorkspace {
        override val accessModeLabel: String = "SAF (File Descriptor)"

        override fun openOrCreate(fileName: String, mode: String): ParcelFileDescriptor? {
            val existing = testDir.findFile(fileName)
            if (existing != null && mode != "r") {
                existing.delete()
            }
            val doc = if (mode == "r") {
                existing
            } else {
                testDir.createFile("application/octet-stream", fileName)
            } ?: return null

            return try {
                context.contentResolver.openFileDescriptor(doc.uri, mode)
            } catch (_: Throwable) {
                null
            }
        }

        override fun openExistingForRead(fileName: String): ParcelFileDescriptor? {
            val existing = testDir.findFile(fileName) ?: return null
            return try {
                context.contentResolver.openFileDescriptor(existing.uri, "r")
            } catch (_: Throwable) {
                null
            }
        }

        override fun deleteFile(fileName: String): Boolean {
            return try {
                testDir.findFile(fileName)?.delete() ?: true
            } catch (_: Throwable) {
                false
            }
        }

        override fun cleanupAll(): Boolean {
            return try {
                testDir.listFiles().forEach { it.delete() }
                testDir.delete()
            } catch (_: Throwable) {
                false
            }
        }
    }

    /**
     * Mencari direktori rasmi milik aplikasi pada kad SD luaran sasaran melalui getExternalFilesDirs(null).
     * Direktori ini sentiasa boleh ditulis secara Direct POSIX oleh aplikasi walaupun ROM menyekat akar SD.
     */
    fun findAppSpecificSdDir(context: Context, card: SdCardInfo): File? {
        val dirs = try {
            context.getExternalFilesDirs(null)
        } catch (_: Throwable) {
            return null
        }

        val mountPrefix = card.mountPath?.trimEnd('/')
        val uuid = card.uuid

        for (dir in dirs) {
            if (dir == null) continue
            val path = dir.absolutePath
            // Abaikan storan dalaman (/storage/emulated/0/...)
            if (path.startsWith("/storage/emulated/", ignoreCase = true)) continue

            val matchesMount = !mountPrefix.isNullOrBlank() &&
                path.startsWith("$mountPrefix/", ignoreCase = true)
            val matchesUuid = !uuid.isNullOrBlank() &&
                path.contains("/$uuid/", ignoreCase = true)

            if (matchesMount || matchesUuid) {
                return dir
            }
        }
        return null
    }

    fun openWorkspace(context: Context, card: SdCardInfo): Result<TestWorkspace> {
        // 1. Cuba Direct I/O pada akar kad SD dahulu jika All Files Access aktif
        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val rootTestDir = File(card.mountPath, TEST_FOLDER_NAME)
            if (probeDirectWrite(rootTestDir)) {
                return Result.success(DirectWorkspace(rootTestDir, "Direct I/O (All Files)"))
            }
        }

        // 2. Sandaran Direct I/O pada folder khas aplikasi di atas kad SD yang sama
        //    (selamat merentas sekatan FUSE akar SD pada ColorOS / RealmeUI / MIUI / Android 11-17)
        val appSdBase = findAppSpecificSdDir(context, card)
        if (appSdBase != null) {
            val appTestDir = File(appSdBase, APP_TEST_SUBDIR)
            if (probeDirectWrite(appTestDir)) {
                return Result.success(DirectWorkspace(appTestDir, "Direct I/O (App SD Dir)"))
            }
        }

        // 3. Sandaran SAF jika pengguna telah memilih sub-folder pada kad SD
        val safUri: Uri? = card.safTreeUri
        if (safUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, safUri)
            if (rootDoc != null && rootDoc.exists() && rootDoc.canWrite()) {
                val testDir = rootDoc.findFile(TEST_FOLDER_NAME)
                    ?: rootDoc.createDirectory(TEST_FOLDER_NAME)
                if (testDir != null && testDir.isDirectory) {
                    return Result.success(SafWorkspace(context, testDir))
                }
            }
        }

        return Result.failure(
            IllegalStateException(
                "ROM menyekat penulisan langsung pada akar kad SD dan direktori aplikasi SD tidak tersedia. Sila pilih satu folder (cth: cipta folder SDProbe) melalui butang 'Pilih SAF' di Tab Info."
            )
        )
    }

    fun inspectResidualTestFolder(context: Context, card: SdCardInfo?): ResidualTestInfo {
        if (card == null) return ResidualTestInfo()
        var totalFiles = 0
        var totalBytes = 0L
        var anyExists = false

        // Semak akar kad SD
        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val dir = File(card.mountPath, TEST_FOLDER_NAME)
            if (dir.exists() && dir.isDirectory) {
                val children = dir.listFiles().orEmpty()
                if (children.isNotEmpty()) {
                    anyExists = true
                    totalFiles += children.size
                    totalBytes += children.sumOf { if (it.isFile) it.length() else 0L }
                }
            }
        }

        // Semak folder khas aplikasi di kad SD
        val appSdBase = findAppSpecificSdDir(context, card)
        if (appSdBase != null) {
            val appTestDir = File(appSdBase, APP_TEST_SUBDIR)
            if (appTestDir.exists() && appTestDir.isDirectory) {
                val children = appTestDir.listFiles().orEmpty()
                if (children.isNotEmpty()) {
                    anyExists = true
                    totalFiles += children.size
                    totalBytes += children.sumOf { if (it.isFile) it.length() else 0L }
                }
            }
        }

        // Semak SAF
        val safUri = card.safTreeUri
        if (safUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, safUri)
            val dir = rootDoc?.findFile(TEST_FOLDER_NAME)
            if (dir != null && dir.exists()) {
                val children = dir.listFiles()
                if (children.isNotEmpty()) {
                    anyExists = true
                    totalFiles += children.size
                    totalBytes += children.sumOf { if (it.isFile) it.length() else 0L }
                }
            }
        }

        return ResidualTestInfo(
            exists = anyExists,
            fileCount = totalFiles,
            totalBytes = totalBytes
        )
    }

    fun cleanResidualTestFolder(context: Context, card: SdCardInfo?): Boolean {
        if (card == null) return false
        var cleaned = false

        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val dir = File(card.mountPath, TEST_FOLDER_NAME)
            if (dir.exists() && dir.deleteRecursively()) {
                cleaned = true
            }
        }

        val appSdBase = findAppSpecificSdDir(context, card)
        if (appSdBase != null) {
            val appTestDir = File(appSdBase, APP_TEST_SUBDIR)
            if (appTestDir.exists() && appTestDir.deleteRecursively()) {
                cleaned = true
            }
        }

        val safUri = card.safTreeUri
        if (safUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, safUri)
            val dir = rootDoc?.findFile(TEST_FOLDER_NAME)
            if (dir != null && dir.exists()) {
                dir.listFiles().forEach { it.delete() }
                if (dir.delete()) cleaned = true
            }
        }

        return cleaned
    }

    private fun probeDirectWrite(testDir: File): Boolean {
        return try {
            if (!testDir.exists() && !testDir.mkdirs()) return false
            val probe = File(testDir, "probe_rw.tmp")
            probe.writeBytes(byteArrayOf(1, 2, 3, 4))
            val ok = probe.exists() && probe.length() == 4L
            probe.delete()
            ok
        } catch (_: Throwable) {
            false
        }
    }
}
