package com.muz.sdprobe.core.updater

import java.io.File

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val expectedSizeBytes: Long,
    val sha256: String,
    val releaseNotes: String,
    val updatedAt: String
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(
        val info: UpdateInfo,
        val percent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateState
    data class Verifying(val info: UpdateInfo) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}
