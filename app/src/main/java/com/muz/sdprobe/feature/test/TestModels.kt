package com.muz.sdprobe.feature.test

enum class TestTabMode(val label: String) {
    VERIFY("Ketulenan (Fake SD)"),
    BENCHMARK("Kelajuan (Speed)")
}

enum class VerifySizePreset(val label: String, val targetBytes: Long) {
    FULL("Penuh (100% Kosong)", -1L),
    SIZE_1GB("1 GB (Pantas)", 1L * 1024L * 1024L * 1024L),
    SIZE_4GB("4 GB", 4L * 1024L * 1024L * 1024L),
    SIZE_16GB("16 GB", 16L * 1024L * 1024L * 1024L),
    SIZE_32GB("32 GB", 32L * 1024L * 1024L * 1024L)
}

enum class BenchmarkSizePreset(val label: String, val bytes: Long) {
    SIZE_64MB("64 MB", 64L * 1024L * 1024L),
    SIZE_128MB("128 MB", 128L * 1024L * 1024L),
    SIZE_256MB("256 MB", 256L * 1024L * 1024L)
}

enum class VerifyVerdict(val title: String, val isHealthy: Boolean) {
    GENUINE("ASLI & SIHAT", true),
    FAKE_LOOPING("PALSU (Jenis Looping — Tindih Data Lama)", false),
    FAKE_BLACK_HOLE("PALSU (Jenis Black Hole — Data Kosong)", false),
    BAD_BLOCKS("AMARAN: BAD BLOCK / DATA KORUP", false)
}

data class VerifyResult(
    val cardLabel: String,
    val accessMode: String,
    val reportedTotalBytes: Long,
    val totalWrittenBytes: Long,
    val totalVerifiedBytes: Long,
    val validBytes: Long,
    val corruptBlocks: Long,
    val loopingBlocks: Long,
    val blackHoleBlocks: Long,
    val estimatedRealBytes: Long?,
    val avgWriteMbps: Double,
    val avgReadMbps: Double,
    val verdict: VerifyVerdict,
    val elapsedMillis: Long,
    val completedAtMillis: Long = System.currentTimeMillis()
)

data class BenchmarkResult(
    val cardLabel: String,
    val accessMode: String,
    val testSizeBytes: Long,
    val seqWriteMbps: Double,
    val seqWriteMinMbps: Double,
    val seqWriteMaxMbps: Double,
    val seqReadMbps: Double,
    val rand4kWriteMbps: Double,
    val rand4kWriteIops: Double,
    val rand4kReadMbps: Double,
    val rand4kReadIops: Double,
    val speedDropDetected: Boolean,
    val elapsedMillis: Long,
    val completedAtMillis: Long = System.currentTimeMillis()
)

sealed interface TestRunState {
    data object Idle : TestRunState

    data class Running(
        val mode: TestTabMode,
        val stageTitle: String,
        val detailText: String,
        val progressFraction: Float,
        val currentSpeedMbps: Double,
        val processedBytes: Long,
        val totalBytes: Long,
        val isCancelling: Boolean = false
    ) : TestRunState

    data class VerifyCompleted(val result: VerifyResult) : TestRunState
    data class BenchmarkCompleted(val result: BenchmarkResult) : TestRunState
    data class Cancelled(val mode: TestTabMode, val message: String) : TestRunState
    data class Failed(val mode: TestTabMode, val message: String) : TestRunState
}
