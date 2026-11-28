package com.muz.sdprobe.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.Settings
import java.io.File

/**
 * Mengesan kad SD luaran fizikal sahaja (isRemovable == true & bukan storan utama),
 * supaya SDProbe mustahil tersilap menguji atau memformat storan dalaman peranti.
 */
object StorageLocator {

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val writeOk = context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            val readOk = context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            writeOk && readOk
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    fun buildSafPickerIntent(context: Context, uuid: String?): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sm = context.getSystemService(StorageManager::class.java)
            val vol = sm?.storageVolumes?.firstOrNull {
                it.isRemovable && !it.isPrimary && (uuid == null || it.uuid == uuid)
            }
            if (vol != null) {
                return vol.createOpenDocumentTreeIntent()
            }
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
    }

    fun scanRemovableSdCards(context: Context): List<SdCardInfo> {
        val sm = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        val allFilesOk = hasAllFilesAccess(context)

        return sm.storageVolumes
            .filter { volume -> volume.isRemovable && !volume.isPrimary }
            .mapIndexed { index, volume ->
                buildCardInfo(context, volume, index, allFilesOk)
            }
    }

    private fun buildCardInfo(
        context: Context,
        volume: StorageVolume,
        index: Int,
        allFilesOk: Boolean
    ): SdCardInfo {
        val uuid = volume.uuid
        val label = volume.getDescription(context).orEmpty().ifBlank { "Kad SD Luaran #${index + 1}" }
        val state = volume.state
        val mountPath = resolveMountPath(context, volume, uuid)

        val statMetrics = readStatFsSafe(mountPath)
        val safUri = SafGrantStore.findValidTreeUri(context, uuid)

        val fallbackMountState = when (state) {
            Environment.MEDIA_MOUNTED -> MountAccessState.READ_WRITE
            Environment.MEDIA_MOUNTED_READ_ONLY -> MountAccessState.READ_ONLY
            Environment.MEDIA_UNMOUNTED,
            Environment.MEDIA_REMOVED,
            Environment.MEDIA_BAD_REMOVAL,
            Environment.MEDIA_EJECTING -> MountAccessState.UNMOUNTED
            else -> MountAccessState.UNKNOWN
        }

        return SdCardInfo(
            id = uuid ?: "removable_$index",
            uuid = uuid,
            label = label,
            state = state,
            mountPath = mountPath,
            totalBytes = statMetrics.totalBytes,
            availableBytes = statMetrics.availableBytes,
            usedBytes = statMetrics.usedBytes,
            statFsBlockSize = statMetrics.blockSize,
            safTreeUri = safUri,
            hasAllFilesAccess = allFilesOk,
            mountStateFallback = fallbackMountState
        )
    }

    private fun resolveMountPath(
        context: Context,
        volume: StorageVolume,
        uuid: String?
    ): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val dir = volume.directory
            if (dir != null) return dir.absolutePath
        }

        if (!uuid.isNullOrBlank()) {
            // Cuba padankan daripada getExternalFilesDirs untuk API 26-29
            val appDirs = context.getExternalFilesDirs(null)
            val matched = appDirs.firstOrNull { dir ->
                dir != null && dir.absolutePath.contains(uuid, ignoreCase = true)
            }
            if (matched != null) {
                val idx = matched.absolutePath.indexOf("/Android/")
                if (idx > 0) return matched.absolutePath.substring(0, idx)
            }

            val standardPath = "/storage/$uuid"
            if (File(standardPath).exists()) return standardPath
        }

        return null
    }

    private data class StatMetrics(
        val totalBytes: Long = -1L,
        val availableBytes: Long = -1L,
        val usedBytes: Long = -1L,
        val blockSize: Long = -1L
    )

    private fun readStatFsSafe(mountPath: String?): StatMetrics {
        if (mountPath.isNullOrBlank()) return StatMetrics()
        return try {
            val stat = StatFs(mountPath)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            val used = (total - avail).coerceAtLeast(0L)
            StatMetrics(
                totalBytes = total,
                availableBytes = avail,
                usedBytes = used,
                blockSize = stat.blockSizeLong
            )
        } catch (_: Throwable) {
            StatMetrics()
        }
    }
}
