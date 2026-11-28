package com.muz.sdprobe.feature.format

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
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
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
import java.io.File
import java.util.Locale

/**
 * Servis latar belakang untuk Deep Wipe (Zero-Fill) dalam Mod Standard:
 * 1. Memadam semua fail & folder sedia ada pada kad SD (Direct I/O atau SAF).
 * 2. Menulis blok sifar (0x00) melalui enjin Rust native dalam pecahan 512 MiB (selamat FAT32)
 *    sehingga seluruh ruang kosong ditimpa + fsync().
 * 3. Memadam folder sementara `.sdprobe_wipe` di dalam blok finally.
 */
class WipeForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            NativeBridge.requestCancel()
            FormatStateBus.markCancelling()
            return START_NOT_STICKY
        }

        // WAJIB: Panggil startForeground() serta-merta (selamat untuk Android 14/15/16/17)
        promoteToForeground(buildNotification("Menyediakan Deep Wipe (Zero-Fill)...", 0, true))

        if (!FormatStateBus.tryAcquireLock()) {
            return START_NOT_STICKY
        }

        NativeBridge.resetCancel()

        serviceScope.launch {
            val wakeLock = acquireWakeLock()
            try {
                executeDeepWipe()
            } catch (t: Throwable) {
                FormatStateBus.update(
                    FormatRunState.Failed(t.message ?: "Ralat tidak dijangka semasa Deep Wipe.")
                )
            } finally {
                releaseWakeLock(wakeLock)
                FormatStateBus.releaseLock()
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

    private fun executeDeepWipe() {
        val snap = StorageRepository.snapshot.value
        val card = snap.selectedCard
        if (card == null) {
            FormatStateBus.update(FormatRunState.Failed("Tiada kad SD luaran dikesan."))
            return
        }

        val mountState = snap.diagnostics?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
            ?: card.mountStateFallback
        if (mountState == MountAccessState.READ_ONLY) {
            FormatStateBus.update(
                FormatRunState.Failed("Kad SD berada dalam mod Read-Only. Deep Wipe tidak boleh dijalankan.")
            )
            return
        }

        if (!NativeBridge.isLoaded) {
            FormatStateBus.update(
                FormatRunState.Failed("Enjin Rust Native tidak dimuatkan (${NativeBridge.loadError ?: "-"}). ")
            )
            return
        }

        val startMs = System.currentTimeMillis()

        // Tentukan laluan akses (Direct I/O akar -> App SD Dir -> SAF)
        val canWriteRoot = canWriteDirectly(card)
        val appSdBase = SdFileAccessor.findAppSpecificSdDir(applicationContext, card)
        val canWriteAppSd = appSdBase != null && canWriteDir(File(appSdBase, WIPE_FOLDER_NAME))
        val useDirect = canWriteRoot || canWriteAppSd

        if (!useDirect && card.safTreeUri == null) {
            FormatStateBus.update(
                FormatRunState.Failed(
                    "ROM menyekat akses tulis ke kad SD. Sila pilih folder kad SD melalui 'Pilih SAF' di Tab Info atau guna Format Shizuku."
                )
            )
            return
        }

        // =====================================================================
        // LANGKAH 1: PADAM SEMUA FAIL SEDIA ADA DI KAD SD
        // =====================================================================
        FormatStateBus.update(
            FormatRunState.Running(
                action = DestructiveAction.STANDARD_DEEP_WIPE,
                stageTitle = "Langkah 1/3: Memadam Fail Sedia Ada",
                detailText = "Membersihkan fail & folder pada ${card.label}...",
                progressFraction = null,
                isCancellable = true
            )
        )
        updateNotification(buildNotification("Langkah 1/3: Memadam fail sedia ada...", 0, true))

        var deletedCount = 0
        if (canWriteRoot && !card.mountPath.isNullOrBlank()) {
            val root = File(card.mountPath)
            deletedCount = deleteChildrenDirect(root)
        } else if (card.safTreeUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(applicationContext, card.safTreeUri!!)
            if (rootDoc == null || !rootDoc.canWrite()) {
                FormatStateBus.update(
                    FormatRunState.Failed("Izin tulis SAF tidak sah. Sila pilih semula kad SD di Tab Info.")
                )
                return
            }
            deletedCount = deleteChildrenSaf(rootDoc)
        } else if (!card.mountPath.isNullOrBlank()) {
            // Cuba padam melalui laluan akar jika sebahagian fail dibenarkan
            deletedCount = deleteChildrenDirect(File(card.mountPath))
        }

        if (NativeBridge.isCancelled()) {
            FormatStateBus.update(FormatRunState.Cancelled("Deep Wipe dibatalkan semasa fasa pemadaman fail."))
            return
        }

        // Semak semula ruang kosong selepas fail dipadam
        val currentFreeBytes = readFreshAvailableBytes(card)
        val plannedZeroBytes = (currentFreeBytes - HEADROOM_BYTES).coerceAtLeast(0L)
        if (plannedZeroBytes <= 0L) {
            FormatStateBus.update(
                FormatRunState.Completed(
                    action = DestructiveAction.STANDARD_DEEP_WIPE,
                    title = "Pembersihan Fail Selesai",
                    details = "$deletedCount item telah dipadam daripada ${card.label}."
                )
            )
            return
        }

        // =====================================================================
        // LANGKAH 2: ZERO-FILL (0x00) SEHINGGA PENUH MENGGUNAKAN RUST NATIVE
        // =====================================================================
        val wipeDirDirect = when {
            canWriteRoot && !card.mountPath.isNullOrBlank() -> File(card.mountPath, WIPE_FOLDER_NAME)
            canWriteAppSd && appSdBase != null -> File(appSdBase, WIPE_FOLDER_NAME)
            else -> null
        }
        val wipeDirSaf = if (wipeDirDirect == null) {
            val rootDoc = DocumentFile.fromTreeUri(applicationContext, card.safTreeUri!!)
            rootDoc?.findFile(WIPE_FOLDER_NAME) ?: rootDoc?.createDirectory(WIPE_FOLDER_NAME)
        } else {
            null
        }

        var totalZeroWritten = 0L
        var lastNotifPush = 0L

        try {
            if (useDirect && wipeDirDirect != null && !wipeDirDirect.exists()) {
                wipeDirDirect.mkdirs()
            }
            if (wipeDirDirect == null && wipeDirSaf == null) {
                throw IllegalStateException("Gagal mencipta folder sementara .sdprobe_wipe melalui SAF.")
            }

            var chunkIdx = 1
            while (totalZeroWritten < plannedZeroBytes) {
                if (NativeBridge.isCancelled()) {
                    FormatStateBus.update(
                        FormatRunState.Cancelled("Deep Wipe dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }

                val fileName = String.format(Locale.US, "zero_%03d.bin", chunkIdx)
                val chunkTarget = (plannedZeroBytes - totalZeroWritten).coerceAtMost(MAX_CHUNK_BYTES)

                val pfd = if (wipeDirDirect != null) {
                    val targetFile = File(wipeDirDirect, fileName)
                    ParcelFileDescriptor.open(
                        targetFile,
                        ParcelFileDescriptor.MODE_READ_WRITE or
                            ParcelFileDescriptor.MODE_CREATE or
                            ParcelFileDescriptor.MODE_TRUNCATE
                    )
                } else {
                    val existing = wipeDirSaf!!.findFile(fileName)
                    existing?.delete()
                    val doc = wipeDirSaf.createFile("application/octet-stream", fileName)
                        ?: throw IllegalStateException("Gagal mencipta fail zero-fill $fileName.")
                    contentResolver.openFileDescriptor(doc.uri, "rw")
                        ?: throw IllegalStateException("Gagal membuka FD untuk $fileName.")
                }

                val baseWritten = totalZeroWritten
                val resultJsonStr = pfd.use { descriptor ->
                    NativeBridge.zeroFillFile(
                        fd = descriptor.fd,
                        targetBytes = chunkTarget,
                        callback = NativeProgressCallback { done, _, mbps ->
                            val curTotal = baseWritten + done
                            val frac = (curTotal.toDouble() / plannedZeroBytes.toDouble())
                                .toFloat()
                                .coerceIn(0f, 0.99f)
                            val stage = "Langkah 2/3: Zero-Fill ($fileName)"
                            val detail = "${formatSizeShort(curTotal)} / ${formatSizeShort(plannedZeroBytes)} ditimpa 0x00"
                            FormatStateBus.update(
                                FormatRunState.Running(
                                    action = DestructiveAction.STANDARD_DEEP_WIPE,
                                    stageTitle = stage,
                                    detailText = detail,
                                    progressFraction = frac,
                                    speedMbps = mbps,
                                    isCancellable = true
                                )
                            )
                            val now = System.currentTimeMillis()
                            if (now - lastNotifPush >= 600L) {
                                lastNotifPush = now
                                updateNotification(
                                    buildNotification(
                                        "$stage • ${(frac * 100).toInt()}% (${String.format(Locale.US, "%.1f MB/s", mbps)})",
                                        (frac * 100).toInt(),
                                        false
                                    )
                                )
                            }
                        }
                    )
                }

                val json = JSONObject(resultJsonStr)
                val err = json.optString("error", "")
                val cancelled = json.optBoolean("cancelled", false)
                val hitEnospc = json.optBoolean("hitEnospc", false)
                val written = json.optLong("bytesWritten", 0L)

                if (cancelled || NativeBridge.isCancelled()) {
                    FormatStateBus.update(
                        FormatRunState.Cancelled("Deep Wipe dibatalkan. Fail sementara telah dibersihkan.")
                    )
                    return
                }
                if (err.isNotBlank()) {
                    throw IllegalStateException(err)
                }

                totalZeroWritten += written
                if (hitEnospc || written < chunkTarget) {
                    break
                }
                chunkIdx++
            }

            // =====================================================================
            // LANGKAH 3: BERSIHKAN FAIL ZERO-FILL
            // =====================================================================
            FormatStateBus.update(
                FormatRunState.Running(
                    action = DestructiveAction.STANDARD_DEEP_WIPE,
                    stageTitle = "Langkah 3/3: Membersihkan Sisa Zero-Fill",
                    detailText = "Memulangkan ruang kosong bersih pada ${card.label}...",
                    progressFraction = 0.99f,
                    isCancellable = false
                )
            )
            updateNotification(buildNotification("Langkah 3/3: Membersihkan sisa zero-fill...", 99, false))

            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(1L)
            FormatStateBus.update(
                FormatRunState.Completed(
                    action = DestructiveAction.STANDARD_DEEP_WIPE,
                    title = "Deep Wipe (Zero-Fill) Selesai",
                    details = "$deletedCount item asal dipadam & ${formatSizeShort(totalZeroWritten)} ruang ditimpa sifar (0x00) dalam ${elapsedSec}s."
                )
            )
        } finally {
            // Wajib bersihkan semua fail sementara zero-fill
            if (wipeDirDirect != null && wipeDirDirect.exists()) {
                wipeDirDirect.deleteRecursively()
            }
            if (wipeDirDirect == null && wipeDirSaf != null && wipeDirSaf.exists()) {
                wipeDirSaf.listFiles().forEach { it.delete() }
                wipeDirSaf.delete()
            }
        }
    }

    private fun deleteChildrenDirect(root: File): Int {
        var count = 0
        val children = root.listFiles().orEmpty()
        for (child in children) {
            if (NativeBridge.isCancelled()) break
            // Elak menyentuh folder sistem khas Android/LOST.DIR jika gagal dipadam
            try {
                if (child.isDirectory) {
                    if (child.deleteRecursively()) count++
                } else {
                    if (child.delete()) count++
                }
            } catch (_: Throwable) {
                // Teruskan ke fail seterusnya
            }
        }
        return count
    }

    private fun deleteChildrenSaf(rootDoc: DocumentFile): Int {
        var count = 0
        for (child in rootDoc.listFiles()) {
            if (NativeBridge.isCancelled()) break
            try {
                if (child.delete()) count++
            } catch (_: Throwable) {
                // Teruskan ke fail seterusnya
            }
        }
        return count
    }

    private fun canWriteDirectly(card: SdCardInfo): Boolean {
        if (!card.hasAllFilesAccess || card.mountPath.isNullOrBlank()) return false
        return canWriteDir(File(card.mountPath, WIPE_FOLDER_NAME))
    }

    private fun canWriteDir(dir: File): Boolean {
        return try {
            if (!dir.exists() && !dir.mkdirs()) return false
            val probe = File(dir, "probe_wipe.tmp")
            probe.writeBytes(byteArrayOf(0))
            val ok = probe.exists()
            probe.delete()
            dir.delete()
            ok
        } catch (_: Throwable) {
            false
        }
    }

    private fun readFreshAvailableBytes(card: SdCardInfo): Long {
        if (!card.mountPath.isNullOrBlank()) {
            try {
                return StatFs(card.mountPath).availableBytes
            } catch (_: Throwable) {
                // Guna nilai cache
            }
        }
        return card.availableBytes.coerceAtLeast(0L)
    }

    private fun acquireWakeLock(): PowerManager.WakeLock? {
        return try {
            val pm = getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SDProbe:DeepWipeWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(12L * 60L * 60L * 1000L)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseWakeLock(wl: PowerManager.WakeLock?) {
        try {
            if (wl != null && wl.isHeld) wl.release()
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
            "Deep Wipe SDProbe",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Paparan progres Deep Wipe (Zero-Fill) kad SD"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String, percent: Int, indeterminate: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            401,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, WipeForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this,
            402,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle("SDProbe — Deep Wipe Berjalan")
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

    companion object {
        private const val CHANNEL_ID = "sdprobe_wipe_channel"
        private const val NOTIFICATION_ID = 2301

        private const val ACTION_START = "com.muz.sdprobe.action.START_DEEP_WIPE"
        private const val ACTION_CANCEL = "com.muz.sdprobe.action.CANCEL_DEEP_WIPE"

        private const val WIPE_FOLDER_NAME = ".sdprobe_wipe"
        private const val MAX_CHUNK_BYTES = 512L * 1024L * 1024L // 512 MiB (selamat FAT32)
        private const val HEADROOM_BYTES = 16L * 1024L * 1024L // 16 MiB penampan selamat

        fun start(context: Context) {
            if (FormatStateBus.isRunning()) return
            val intent = Intent(context, WipeForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            NativeBridge.requestCancel()
            FormatStateBus.markCancelling()
            val intent = Intent(context, WipeForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
                // Servis telah tamat
            }
        }

        private fun formatSizeShort(bytes: Long): String {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) {
                String.format(Locale.US, "%.2f GB", gb)
            } else {
                String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            }
        }
    }
}
