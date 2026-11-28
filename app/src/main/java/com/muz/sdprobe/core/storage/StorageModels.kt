package com.muz.sdprobe.core.storage

import android.net.Uri

enum class ShizukuStatus(val badgeLabel: String, val detailLabel: String) {
    NOT_INSTALLED("Standard", "Shizuku tidak dipasang / tidak aktif"),
    NEEDS_PERMISSION("Shizuku (Izin)", "Shizuku aktif — perlu kebenaran"),
    CONNECTING("Menyambung...", "Menyambung ke Shizuku UserService..."),
    ACTIVE_SHELL("Shizuku Aktif", "Mod Shizuku Boost aktif (ADB Shell UID 2000)"),
    ACTIVE_ROOT("Shizuku (Root)", "Mod Shizuku Boost aktif (UID 0 / Root)"),
    UNSUPPORTED_VERSION("Standard", "Versi Shizuku terlalu lama (perlu v10+)"),
    ERROR("Standard", "Sambungan Shizuku terganggu")
}

enum class MountAccessState(val label: String) {
    READ_WRITE("Read-Write (Normal)"),
    READ_ONLY("Read-Only (Amaran: Kad mungkin rosak/dikunci)"),
    UNMOUNTED("Tidak Dimount"),
    UNKNOWN("Tidak Diketahui")
}

enum class CidReadStatus(val label: String) {
    NOT_CHECKED("Perlukan Mod Shizuku Boost"),
    AVAILABLE("Berjaya Dibaca"),
    SELINUX_BLOCKED("Disekat SELinux"),
    NOT_FOUND("Laluan /sys/block/mmcblk tidak ditemui"),
    ERROR("Ralat bacaan perkakasan")
}

data class CidInfo(
    val status: CidReadStatus = CidReadStatus.NOT_CHECKED,
    val blockDevice: String = "",
    val cardType: String = "",
    val cidRaw: String = "",
    val manufacturerId: String = "",
    val manufacturerName: String = "",
    val oemId: String = "",
    val productName: String = "",
    val manufacturingDate: String = "",
    val serialHex: String = "",
    val rawHardwareBytes: Long = -1L,
    val preferredEraseBytes: Long = -1L,
    val note: String = ""
)

data class SdHardwareDiagnostics(
    val uid: Int = -1,
    val filesystemType: String = "",
    val mountState: MountAccessState = MountAccessState.UNKNOWN,
    val mountOptions: String = "",
    val blockDevicePath: String = "",
    val smVolumeId: String = "",
    val smDiskId: String = "",
    val clusterSizeBytes: Long = -1L,
    val cid: CidInfo = CidInfo()
)

data class SdCardInfo(
    val id: String,
    val uuid: String?,
    val label: String,
    val state: String,
    val mountPath: String?,
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val statFsBlockSize: Long,
    val safTreeUri: Uri?,
    val hasAllFilesAccess: Boolean,
    val mountStateFallback: MountAccessState
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val hasWritableAccess: Boolean
        get() = hasAllFilesAccess || safTreeUri != null
}
