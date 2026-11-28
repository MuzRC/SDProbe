package com.muz.sdprobe.feature.format

enum class DestructiveAction(
    val title: String,
    val requiredKeyword: String,
    val warningSummary: String
) {
    SHIZUKU_FORMAT(
        title = "Format Sebenar (Shizuku — sm format)",
        requiredKeyword = "FORMAT",
        warningSummary = "SEMUA data pada kad SD akan dipadam kekal dan sistem fail (exFAT/FAT32) akan dibina semula oleh Android."
    ),
    SHIZUKU_REBUILD_PARTITION(
        title = "Bina Semula Partition (Shizuku — sm partition)",
        requiredKeyword = "FORMAT",
        warningSummary = "Jadual partition kad SD akan dibina semula sepenuhnya sebagai storan mudah alih (public) dan semua data akan lenyap."
    ),
    STANDARD_DEEP_WIPE(
        title = "Deep Wipe / Zero-Fill (Mod Standard)",
        requiredKeyword = "WIPE",
        warningSummary = "Semua fail pada kad SD akan dipadam, kemudian seluruh ruang kosong akan ditimpa dengan data sifar (0x00) supaya sukar dipulihkan."
    )
}

data class PendingFormatConfirmation(
    val action: DestructiveAction,
    val cardLabel: String,
    val cardUuid: String,
    val cardTotalBytes: Long,
    val targetVolumeOrDiskId: String
)

sealed interface FormatRunState {
    data object Idle : FormatRunState

    data class Running(
        val action: DestructiveAction,
        val stageTitle: String,
        val detailText: String,
        val progressFraction: Float? = null,
        val speedMbps: Double = 0.0,
        val isCancellable: Boolean = false,
        val isCancelling: Boolean = false
    ) : FormatRunState

    data class Completed(
        val action: DestructiveAction,
        val title: String,
        val details: String
    ) : FormatRunState

    data class Cancelled(val message: String) : FormatRunState
    data class Failed(val message: String) : FormatRunState
}
