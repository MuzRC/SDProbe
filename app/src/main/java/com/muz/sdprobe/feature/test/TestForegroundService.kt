package com.muz.sdprobe.feature.test

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.muz.sdprobe.MainActivity
import com.muz.sdprobe.core.nativebridge.NativeBridge
import com.muz.sdprobe.core.nativebridge.NativeProgressCallback
import com.muz.sdprobe.core.storage.MountAccessState
import com.muz.sdprobe.core.storage.SdCardInfo
import com.muz.sdprobe.core.storage.SdFileAccessor
import com.muz.sdprobe.core.storage.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * Servis latar belakang untuk ujian berat SD card (Fake Capacity & Speed Benchmark).
 * - Memanggil startForeground() serta-merta (selamat untuk Android 14/15/16/17).
 * - Memegang PARTIAL_WAKE_LOCK supaya CPU tidak tidur ketika skrin padam.
 * - Sentiasa membersihkan folder `.sdprobe_test` di dalam blok finally.
 */
class TestForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            NativeBridge.requestCancel()
            TestStateBus.markCancelling()
            return START_NOT_STICKY
        }

        // WAJIB dipanggil segera untuk mematuhi kontrak Foreground Service Android 14+
        promoteToForeground(buildNotification("Menyediakan ujian SD card...", 0, true))

        val modeName = intent?.getStringExtra(EXTRA_MODE)
        val targetBytes = intent?.getLongExtra(EXTRA_TARGET_BYTES, -1L) ?: -1L
        val mode = TestTabMode.entries.firstOrNull { it.name == modeName }

        if (mode == null) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        if (!TestStateBus.tryAcquireLock()) {
            return START_NOT_STICKY
        }

        NativeBridge.resetCancel()

        serviceScope.launch {
            val wakeLock = acquireWakeLock()
            try {
                when (mode) {
                    TestTabMode.VERIFY -> runFakeCapacityTest(targetBytes)
                    TestTabMode.BENCHMARK -> runSpeedBenchmarkTest(targetBytes)
                }
            } catch (t: Throwable) {
                TestStateBus.update(
                    TestRunState.Failed(
                        mode = mode,
                        message = t.message ?: "Ralat tidak dijangka semasa ujian."
                    )
                )
            } finally {
                releaseWakeLock(wakeLock)
                TestStateBus.releaseLock()
                // Kemaskini semula baki ruang storan pada repositori
                try {
                    StorageRepository.refresh(applicationContext)
                } catch (_: Throwable) {
                    // Abaikan jika refresh latar gagal
                }
                stopSelfSafely()
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        NativeBridge.requestCancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun runFakeCapacityTest(requestedBytes: Long) {
        val card = resolveTargetCard(TestTabMode.VERIFY) ?: return
        val workspace = SdFileAccessor.openWorkspace(applicationContext, card).getOrElse { err ->
            TestStateBus.update(TestRunState.Failed(TestTabMode.VERIFY, err.message ?: "Gagal akses SD card."))
            return
        }

        val overallStart = System.currentTimeMillis()
        val sessionSeed = System.nanoTime() xor System.currentTimeMillis()

        // Tinggalkan 32 MiB penampan keselamatan supaya metadata filesystem tidak sesak
        val safeFree = (card.availableBytes - SAFETY_HEADROOM_BYTES).coerceAtLeast(0L)
        if (safeFree < MIN_VERIFY_BYTES) {
            TestStateBus.update(
                TestRunState.Failed(
                    TestTabMode.VERIFY,
                    "Ruang kosong terlalu sedikit (minimum 64 MB ruang bebas diperlukan)."
                )
            )
            return
        }

        val plannedBytes = if (requestedBytes <= 0L) {
            safeFree
        } else {
            requestedBytes.coerceAtMost(safeFree)
        }

        val writtenFiles = mutableListOf<WrittenChunkMeta>()
        var totalWritten = 0L
        var writeSpeedSum = 0.0
        var writeSpeedCount = 0
        var lastNotifPush = 0L

        try {
            // =====================================================================
            // FASA 1: TULIS SEMUA FAIL 512 MiB DAHULU (ELAK RAM CACHE)
            // =====================================================================
            var fileIdx = 1
            while (totalWritten < plannedBytes) {
                if (NativeBridge.isCancelled()) {
                    TestStateBus.update(
                        TestRunState.Cancelled(TestTabMode.VERIFY, "Ujian ketulenan dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }

                val fileName = String.format(Locale.US, "%03d.bin", fileIdx)
                val chunkTarget = (plannedBytes - totalWritten).coerceAtMost(MAX_CHUNK_FILE_BYTES)
                val pfd = workspace.openOrCreate(fileName, "rw")
                    ?: throw IllegalStateException("Gagal mencipta fail ujian $fileName pada kad SD.")

                val baseWritten = totalWritten
                val writeJsonStr = pfd.use { descriptor ->
                    NativeBridge.writeVerifyFile(
                        fd = descriptor.fd,
                        fileIndex = fileIdx,
                        targetBytes = chunkTarget,
                        sessionSeed = sessionSeed,
                        callback = NativeProgressCallback { done, _, mbps ->
                            val currentTotal = baseWritten + done
                            // Fasa Tulis mewakili 0%..50% bar keseluruhan
                            val fraction = ((currentTotal.toDouble() / plannedBytes.toDouble()) * 0.5)
                                .toFloat()
                                .coerceIn(0f, 0.5f)
                            val stageText = "Fasa 1/2: Menulis $fileName"
                            val detail = "${formatMb(currentTotal)} / ${formatMb(plannedBytes)} (${workspace.accessModeLabel})"
                            TestStateBus.update(
                                TestRunState.Running(
                                    mode = TestTabMode.VERIFY,
                                    stageTitle = stageText,
                                    detailText = detail,
                                    progressFraction = fraction,
                                    currentSpeedMbps = mbps,
                                    processedBytes = currentTotal,
                                    totalBytes = plannedBytes
                                )
                            )
                            val now = System.currentTimeMillis()
                            if (now - lastNotifPush >= 600L) {
                                lastNotifPush = now
                                updateNotification(
                                    buildNotification(
                                        "$stageText • ${(fraction * 100).toInt()}% (${formatSpeed(mbps)})",
                                        (fraction * 100).toInt(),
                                        false
                                    )
                                )
                            }
                        }
                    )
                }

                val wJson = JSONObject(writeJsonStr)
                val wError = wJson.optString("error", "")
                val wCancelled = wJson.optBoolean("cancelled", false)
                val wEnospc = wJson.optBoolean("hitEnospc", false)
                val wBytes = wJson.optLong("bytesWritten", 0L)
                val wMbps = wJson.optDouble("avgSpeedMbps", 0.0)

                if (wCancelled || NativeBridge.isCancelled()) {
                    TestStateBus.update(
                        TestRunState.Cancelled(TestTabMode.VERIFY, "Ujian ketulenan dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }
                if (wError.isNotBlank()) {
                    throw IllegalStateException(wError)
                }

                if (wBytes > 0L) {
                    writtenFiles.add(WrittenChunkMeta(fileIdx, fileName, wBytes))
                    totalWritten += wBytes
                    if (wMbps > 0.0) {
                        writeSpeedSum += wMbps
                        writeSpeedCount++
                    }
                }

                // Jika storan penuh mengejut (ENOSPC), tamat fasa tulis dengan tenang dan terus ke semakan
                if (wEnospc || wBytes < chunkTarget) {
                    break
                }

                fileIdx++
            }

            if (writtenFiles.isEmpty() || totalWritten <= 0L) {
                throw IllegalStateException("Tiada data ujian berjaya ditulis ke kad SD.")
            }

            // =====================================================================
            // FASA 2: BACA & SEMAK SEMUA FAIL DARI 001.bin (ANTI-LOOPING & CHECKSUM)
            // =====================================================================
            var totalVerified = 0L
            var totalValidBytes = 0L
            var totalCorruptBlocks = 0L
            var totalLoopingBlocks = 0L
            var totalBlackHoleBlocks = 0L
            var firstGlobalErrorByte: Long? = null
            var readSpeedSum = 0.0
            var readSpeedCount = 0

            for (meta in writtenFiles) {
                if (NativeBridge.isCancelled()) {
                    TestStateBus.update(
                        TestRunState.Cancelled(TestTabMode.VERIFY, "Semakan dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }

                val pfd = workspace.openExistingForRead(meta.fileName)
                if (pfd == null) {
                    // Fail hilang terus selepas ditulis = tanda jelas kapasiti palsu / korup
                    totalBlackHoleBlocks++
                    if (firstGlobalErrorByte == null) {
                        firstGlobalErrorByte = totalVerified
                    }
                    totalVerified += meta.bytesWritten
                    continue
                }

                val baseVerified = totalVerified
                val verifyJsonStr = pfd.use { descriptor ->
                    NativeBridge.verifyFile(
                        fd = descriptor.fd,
                        fileIndex = meta.fileIndex,
                        expectedBytes = meta.bytesWritten,
                        sessionSeed = sessionSeed,
                        callback = NativeProgressCallback { done, _, mbps ->
                            val currentVerified = baseVerified + done
                            // Fasa Semak mewakili 50%..100% bar keseluruhan
                            val fraction = (0.5 + (currentVerified.toDouble() / totalWritten.toDouble()) * 0.5)
                                .toFloat()
                                .coerceIn(0.5f, 1f)
                            val stageText = "Fasa 2/2: Menyemak ${meta.fileName}"
                            val detail = "${formatMb(currentVerified)} / ${formatMb(totalWritten)} (CRC32 + Corak Unik)"
                            TestStateBus.update(
                                TestRunState.Running(
                                    mode = TestTabMode.VERIFY,
                                    stageTitle = stageText,
                                    detailText = detail,
                                    progressFraction = fraction,
                                    currentSpeedMbps = mbps,
                                    processedBytes = currentVerified,
                                    totalBytes = totalWritten
                                )
                            )
                            val now = System.currentTimeMillis()
                            if (now - lastNotifPush >= 600L) {
                                lastNotifPush = now
                                updateNotification(
                                    buildNotification(
                                        "$stageText • ${(fraction * 100).toInt()}% (${formatSpeed(mbps)})",
                                        (fraction * 100).toInt(),
                                        false
                                    )
                                )
                            }
                        }
                    )
                }

                val vJson = JSONObject(verifyJsonStr)
                val vError = vJson.optString("error", "")
                val vCancelled = vJson.optBoolean("cancelled", false)
                val vBytes = vJson.optLong("bytesVerified", 0L)
                val vValid = vJson.optLong("validBytes", 0L)
                val vCorrupt = vJson.optLong("corruptBlocks", 0L)
                val vLooping = vJson.optLong("loopingBlocks", 0L)
                val vBlackHole = vJson.optLong("blackHoleBlocks", 0L)
                val vFirstErr = vJson.optLong("firstErrorOffset", -1L)
                val vMbps = vJson.optDouble("avgSpeedMbps", 0.0)

                if (vCancelled || NativeBridge.isCancelled()) {
                    TestStateBus.update(
                        TestRunState.Cancelled(TestTabMode.VERIFY, "Semakan dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }
                if (vError.isNotBlank()) {
                    throw IllegalStateException(vError)
                }

                if (vFirstErr >= 0L && firstGlobalErrorByte == null) {
                    firstGlobalErrorByte = baseVerified + vFirstErr
                }

                totalVerified += vBytes
                totalValidBytes += vValid
                totalCorruptBlocks += vCorrupt
                totalLoopingBlocks += vLooping
                totalBlackHoleBlocks += vBlackHole
                if (vMbps > 0.0) {
                    readSpeedSum += vMbps
                    readSpeedCount++
                }
            }

            val verdict = when {
                totalLoopingBlocks > 0L -> VerifyVerdict.FAKE_LOOPING
                totalBlackHoleBlocks > 0L -> VerifyVerdict.FAKE_BLACK_HOLE
                totalCorruptBlocks > 0L -> VerifyVerdict.BAD_BLOCKS
                else -> VerifyVerdict.GENUINE
            }

            // Anggaran kapasiti sebenar: data sedia ada + bait sah sebelum ralat pertama
            val estimatedReal = if (verdict == VerifyVerdict.GENUINE) {
                null
            } else {
                val baseUsed = card.usedBytes.coerceAtLeast(0L)
                val safeWritten = firstGlobalErrorByte ?: totalValidBytes
                baseUsed + safeWritten
            }

            val avgWrite = if (writeSpeedCount > 0) writeSpeedSum / writeSpeedCount else 0.0
            val avgRead = if (readSpeedCount > 0) readSpeedSum / readSpeedCount else 0.0

            TestStateBus.update(
                TestRunState.VerifyCompleted(
                    VerifyResult(
                        cardLabel = card.label,
                        accessMode = workspace.accessModeLabel,
                        reportedTotalBytes = card.totalBytes,
                        totalWrittenBytes = totalWritten,
                        totalVerifiedBytes = totalVerified,
                        validBytes = totalValidBytes,
                        corruptBlocks = totalCorruptBlocks,
                        loopingBlocks = totalLoopingBlocks,
                        blackHoleBlocks = totalBlackHoleBlocks,
                        estimatedRealBytes = estimatedReal,
                        avgWriteMbps = avgWrite,
                        avgReadMbps = avgRead,
                        verdict = verdict,
                        elapsedMillis = System.currentTimeMillis() - overallStart
                    )
                )
            )
        } finally {
            // Auto-Cuci sentiasa dijalankan walaupun ujian siap, batal atau ralat
            workspace.cleanupAll()
        }
    }

    private fun runSpeedBenchmarkTest(requestedBytes: Long) {
        val card = resolveTargetCard(TestTabMode.BENCHMARK) ?: return
        val workspace = SdFileAccessor.openWorkspace(applicationContext, card).getOrElse { err ->
            TestStateBus.update(TestRunState.Failed(TestTabMode.BENCHMARK, err.message ?: "Gagal akses SD card."))
            return
        }

        val testSize = requestedBytes.coerceAtLeast(64L * 1024L * 1024L)
        if (card.availableBytes in 1L until (testSize + SAFETY_HEADROOM_BYTES)) {
            TestStateBus.update(
                TestRunState.Failed(
                    TestTabMode.BENCHMARK,
                    "Ruang kosong tidak mencukupi untuk saiz benchmark ${formatMb(testSize)}."
                )
            )
            return
        }

        val startTime = System.currentTimeMillis()
        var lastNotifPush = 0L

        try {
            val pfd = workspace.openOrCreate(BENCHMARK_FILE_NAME, "rw")
                ?: throw IllegalStateException("Gagal mencipta fail benchmark pada kad SD.")

            val resultJsonStr = pfd.use { descriptor ->
                NativeBridge.runSpeedBenchmark(
                    fd = descriptor.fd,
                    testBytes = testSize,
                    callback = NativeProgressCallback { permille, _, mbps ->
                        val fraction = (permille.toFloat() / 1000f).coerceIn(0f, 1f)
                        val stageTitle = when {
                            permille < 350L -> "1/4: Sequential Write"
                            permille < 650L -> "2/4: Sequential Read"
                            permille < 820L -> "3/4: Random 4K Write"
                            else -> "4/4: Random 4K Read"
                        }
                        TestStateBus.update(
                            TestRunState.Running(
                                mode = TestTabMode.BENCHMARK,
                                stageTitle = stageTitle,
                                detailText = "${(fraction * 100).toInt()}% • ${workspace.accessModeLabel}",
                                progressFraction = fraction,
                                currentSpeedMbps = mbps,
                                processedBytes = (testSize * fraction).toLong(),
                                totalBytes = testSize
                            )
                        )
                        val now = System.currentTimeMillis()
                        if (now - lastNotifPush >= 600L) {
                            lastNotifPush = now
                            updateNotification(
                                buildNotification(
                                    "$stageTitle • ${(fraction * 100).toInt()}% (${formatSpeed(mbps)})",
                                    (fraction * 100).toInt(),
                                    false
                                )
                            )
                        }
                    }
                )
            }

            val json = JSONObject(resultJsonStr)
            if (json.optBoolean("cancelled", false) || NativeBridge.isCancelled()) {
                TestStateBus.update(
                    TestRunState.Cancelled(TestTabMode.BENCHMARK, "Speed Benchmark dibatalkan. Fail sementara dibersihkan.")
                )
                return
            }

            val err = json.optString("error", "")
            if (err.isNotBlank()) {
                throw IllegalStateException(err)
            }

            TestStateBus.update(
                TestRunState.BenchmarkCompleted(
                    BenchmarkResult(
                        cardLabel = card.label,
                        accessMode = workspace.accessModeLabel,
                        testSizeBytes = testSize,
                        seqWriteMbps = json.optDouble("seqWriteMbps", 0.0),
                        seqWriteMinMbps = json.optDouble("seqWriteMinMbps", 0.0),
                        seqWriteMaxMbps = json.optDouble("seqWriteMaxMbps", 0.0),
                        seqReadMbps = json.optDouble("seqReadMbps", 0.0),
                        rand4kWriteMbps = json.optDouble("rand4kWriteMbps", 0.0),
                        rand4kWriteIops = json.optDouble("rand4kWriteIops", 0.0),
                        rand4kReadMbps = json.optDouble("rand4kReadMbps", 0.0),
                        rand4kReadIops = json.optDouble("rand4kReadIops", 0.0),
                        speedDropDetected = json.optBoolean("speedDropDetected", false),
                        elapsedMillis = System.currentTimeMillis() - startTime
                    )
                )
            )
        } finally {
            workspace.cleanupAll()
        }
    }

    private fun resolveTargetCard(mode: TestTabMode): SdCardInfo? {
        val snap = StorageRepository.snapshot.value
        val card = snap.selectedCard
        if (card == null) {
            TestStateBus.update(TestRunState.Failed(mode, "Tiada kad SD luaran dikesan."))
            return null
        }
        val mountState = snap.diagnostics?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
            ?: card.mountStateFallback
        if (mountState == MountAccessState.READ_ONLY) {
            TestStateBus.update(
                TestRunState.Failed(
                    mode,
                    "Kad SD berada dalam mod Read-Only. Ujian tulis tidak dapat dijalankan."
                )
            )
            return null
        }
        if (!NativeBridge.isLoaded) {
            TestStateBus.update(
                TestRunState.Failed(
                    mode,
                    "Enjin Rust Native tidak berjaya dimuatkan (${NativeBridge.loadError ?: "-"})."
                )
            )
            return null
        }
        return card
    }

    private fun acquireWakeLock(): PowerManager.WakeLock? {
        return try {
            val pm = getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SDProbe:DeepTestWakeLock")?.apply {
                setReferenceCounted(false)
                // Had keselamatan 12 jam untuk kad berkapasiti besar
                acquire(12L * 60L * 60L * 1000L)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseWakeLock(wl: PowerManager.WakeLock?) {
        try {
            if (wl != null && wl.isHeld) {
                wl.release()
            }
        } catch (_: Throwable) {
            // Abaikan
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopSelfSafely() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ujian SD Card SDProbe",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Paparan progres ujian ketulenan & kelajuan SD card"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String, percent: Int, indeterminate: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            301,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, TestForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this,
            302,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("SDProbe — Ujian Berjalan")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, indeterminate)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Batal", cancelPi)
            .build()
    }

    private fun updateNotification(notification: Notification) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        mgr.notify(NOTIFICATION_ID, notification)
    }

    private data class WrittenChunkMeta(
        val fileIndex: Int,
        val fileName: String,
        val bytesWritten: Long
    )

    companion object {
        private const val CHANNEL_ID = "sdprobe_test_channel"
        private const val NOTIFICATION_ID = 2201

        private const val ACTION_START = "com.muz.sdprobe.action.START_SD_TEST"
        private const val ACTION_CANCEL = "com.muz.sdprobe.action.CANCEL_SD_TEST"
        private const val EXTRA_MODE = "extra_test_mode"
        private const val EXTRA_TARGET_BYTES = "extra_target_bytes"

        private const val MAX_CHUNK_FILE_BYTES = 512L * 1024L * 1024L // 512 MiB (selamat FAT32)
        private const val SAFETY_HEADROOM_BYTES = 32L * 1024L * 1024L // 32 MiB penampan
        private const val MIN_VERIFY_BYTES = 64L * 1024L * 1024L // Minimum 64 MiB
        private const val BENCHMARK_FILE_NAME = "bench.bin"

        fun startVerify(context: Context, targetBytes: Long) {
            if (TestStateBus.isRunning()) return
            val intent = Intent(context, TestForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, TestTabMode.VERIFY.name)
                putExtra(EXTRA_TARGET_BYTES, targetBytes)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startBenchmark(context: Context, testBytes: Long) {
            if (TestStateBus.isRunning()) return
            val intent = Intent(context, TestForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, TestTabMode.BENCHMARK.name)
                putExtra(EXTRA_TARGET_BYTES, testBytes)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            NativeBridge.requestCancel()
            TestStateBus.markCancelling()
            val intent = Intent(context, TestForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
                // Servis telah tamat
            }
        }

        private fun formatMb(bytes: Long): String {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) {
                String.format(Locale.US, "%.2f GB", gb)
            } else {
                String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            }
        }

        private fun formatSpeed(mbps: Double): String {
            return String.format(Locale.US, "%.1f MB/s", mbps)
        }
    }
}
