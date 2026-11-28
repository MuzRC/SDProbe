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
 * Mengurus akses fail hibrid untuk folder ujian `.sdprobe_test` di kad SD:
 * - Mengutamakan fail langsung (All Files Access) untuk kelajuan maksimum jika dibenarkan kernel.
 * - Beralih automatik ke SAF (DocumentFile + ContentResolver) apabila menggunakan mod Standard.
 */
object SdFileAccessor {

    const val TEST_FOLDER_NAME = ".sdprobe_test"

    sealed interface TestWorkspace {
        fun openOrCreate(fileName: String, mode: String): ParcelFileDescriptor?
        fun openExistingForRead(fileName: String): ParcelFileDescriptor?
        fun deleteFile(fileName: String): Boolean
        fun cleanupAll(): Boolean
        val accessModeLabel: String
    }

    private class DirectWorkspace(
        private val rootDir: File
    ) : TestWorkspace {
        override val accessModeLabel: String = "Direct I/O (All Files)"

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

    fun openWorkspace(context: Context, card: SdCardInfo): Result<TestWorkspace> {
        // 1. Cuba Direct I/O dahulu jika ada All Files Access dan laluan boleh tulis
        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val testDir = File(card.mountPath, TEST_FOLDER_NAME)
            if (probeDirectWrite(testDir)) {
                return Result.success(DirectWorkspace(testDir))
            }
        }

        // 2. Beralih kepada SAF jika izin TreeUri telah diberikan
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
                "Tiada akses tulis ke kad SD. Sila beri izin SAF atau All Files Access di Tab Info terlebih dahulu."
            )
        )
    }

    fun inspectResidualTestFolder(context: Context, card: SdCardInfo?): ResidualTestInfo {
        if (card == null) return ResidualTestInfo()

        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val dir = File(card.mountPath, TEST_FOLDER_NAME)
            if (dir.exists() && dir.isDirectory) {
                val children = dir.listFiles().orEmpty()
                val total = children.sumOf { if (it.isFile) it.length() else 0L }
                return ResidualTestInfo(
                    exists = true,
                    fileCount = children.size,
                    totalBytes = total
                )
            }
        }

        val safUri = card.safTreeUri
        if (safUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, safUri)
            val dir = rootDoc?.findFile(TEST_FOLDER_NAME)
            if (dir != null && dir.exists()) {
                val children = dir.listFiles()
                val total = children.sumOf { if (it.isFile) it.length() else 0L }
                return ResidualTestInfo(
                    exists = true,
                    fileCount = children.size,
                    totalBytes = total
                )
            }
        }

        return ResidualTestInfo()
    }

    fun cleanResidualTestFolder(context: Context, card: SdCardInfo?): Boolean {
        if (card == null) return false
        var cleaned = false

        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val dir = File(card.mountPath, TEST_FOLDER_NAME)
            if (dir.exists()) {
                cleaned = dir.deleteRecursively()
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
            val probe = File(testDir, ".probe_rw")
            probe.writeBytes(byteArrayOf(1, 2, 3, 4))
            val ok = probe.exists() && probe.length() == 4L
            probe.delete()
            ok
        } catch (_: Throwable) {
            false
        }
    }
}
