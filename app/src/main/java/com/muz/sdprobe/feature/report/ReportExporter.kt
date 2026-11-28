package com.muz.sdprobe.feature.report

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.muz.sdprobe.BuildConfig
import com.muz.sdprobe.core.storage.CidReadStatus
import com.muz.sdprobe.core.storage.MountAccessState
import com.muz.sdprobe.core.storage.StorageRepository
import com.muz.sdprobe.feature.audit.AuditStateBus
import com.muz.sdprobe.feature.info.formatSize
import com.muz.sdprobe.feature.test.TestStateBus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    TXT("Teks Laporan (.txt)", "txt", "text/plain"),
    CSV("Jadual Data (.csv)", "csv", "text/csv")
}

/**
 * Menjana laporan diagnostik bukti lengkap (TXT / CSV) daripada keputusan Tab Info, Uji & Audit.
 * Sesuai dijadikan bukti tuntutan refund/waranti jika SD card didapati palsu atau bermasalah.
 */
object ReportExporter {

    private const val REPORT_CACHE_DIR = "reports"

    fun suggestedFileName(format: ReportFormat): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "SDProbe_Laporan_$stamp.${format.extension}"
    }

    fun buildReportContent(format: ReportFormat): String {
        return when (format) {
            ReportFormat.TXT -> buildTextReport()
            ReportFormat.CSV -> buildCsvReport()
        }
    }

    fun writeToSafUri(context: Context, uri: Uri, format: ReportFormat): Result<Unit> {
        return runCatching {
            val content = buildReportContent(format)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Gagal membuka aliran simpanan SAF.")
        }
    }

    fun shareReport(context: Context, format: ReportFormat): Result<Unit> {
        return runCatching {
            val dir = File(context.cacheDir, REPORT_CACHE_DIR).apply {
                if (!exists()) mkdirs()
            }
            // Bersihkan laporan cache terdahulu
            dir.listFiles()?.forEach { it.delete() }

            val file = File(dir, suggestedFileName(format))
            file.writeText(buildReportContent(format), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Diagnostik SDProbe (${file.name})")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Kongsi Laporan SDProbe").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    private fun buildTextReport(): String {
        val snap = StorageRepository.snapshot.value
        val card = snap.selectedCard
        val diag = snap.diagnostics
        val verify = TestStateBus.lastVerifyResult.value
        val bench = TestStateBus.lastBenchmarkResult.value
        val audit = AuditStateBus.lastSummary.value
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val sb = StringBuilder()
        sb.appendLine("============================================================")
        sb.appendLine("             LAPORAN DIAGNOSTIK KAD SD — SDPROBE            ")
        sb.appendLine("============================================================")
        sb.appendLine("Tarikh Dijana  : $nowStr")
        sb.appendLine("Versi Aplikasi : SDProbe v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
        sb.appendLine("Peranti        : ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("Mod Akses      : ${snap.shizukuStatus.badgeLabel}")
        sb.appendLine()

        sb.appendLine("[1] MAKLUMAT KAD SD & PERKAKASAN")
        sb.appendLine("------------------------------------------------------------")
        if (card == null) {
            sb.appendLine("Status         : Tiada kad SD luaran dikesan.")
        } else {
            val mountState = diag?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
                ?: card.mountStateFallback
            sb.appendLine("Label Kad      : ${card.label}")
            sb.appendLine("UUID           : ${card.uuid ?: "-"}")
            sb.appendLine("Laluan Mount   : ${card.mountPath ?: "-"}")
            sb.appendLine("Kapasiti Dilapor : ${formatSize(card.totalBytes)} (${card.totalBytes} B)")
            sb.appendLine("Digunakan      : ${formatSize(card.usedBytes)}")
            sb.appendLine("Ruang Kosong   : ${formatSize(card.availableBytes)}")
            sb.appendLine("Status Mount   : ${mountState.label}")
            sb.appendLine("Filesystem     : ${diag?.filesystemType?.ifBlank { "-" } ?: "-"}")
            val cluster = diag?.clusterSizeBytes?.takeIf { it > 0L } ?: card.statFsBlockSize
            sb.appendLine("Saiz Kluster   : ${if (cluster > 0L) "$cluster B" else "-"}")
            if (diag != null) {
                val cid = diag.cid
                sb.appendLine("Status CID     : ${cid.status.label}")
                if (cid.status == CidReadStatus.AVAILABLE) {
                    sb.appendLine("Pengilang (MID): ${cid.manufacturerName} (${cid.manufacturerId})")
                    sb.appendLine("Nama Produk    : ${cid.productName}")
                    sb.appendLine("OEM ID         : ${cid.oemId}")
                    sb.appendLine("Tarikh Kilang  : ${cid.manufacturingDate}")
                    sb.appendLine("No. Siri       : ${cid.serialHex}")
                    if (cid.rawHardwareBytes > 0L) {
                        sb.appendLine("Kapasiti NAND  : ${formatSize(cid.rawHardwareBytes)} (${cid.rawHardwareBytes} B)")
                    }
                    sb.appendLine("CID Mentah     : ${cid.cidRaw}")
                } else if (cid.note.isNotBlank()) {
                    sb.appendLine("Nota CID       : ${cid.note}")
                }
            }
        }
        sb.appendLine()

        sb.appendLine("[2] UJIAN KETULENAN (FAKE CAPACITY & BAD BLOCK)")
        sb.appendLine("------------------------------------------------------------")
        if (verify == null) {
            sb.appendLine("Belum dijalankan dalam sesi ini.")
        } else {
            sb.appendLine("Keputusan      : ${verify.verdict.title}")
            sb.appendLine("Mod Ujian      : ${verify.accessMode}")
            sb.appendLine("Data Ditulis   : ${formatSize(verify.totalWrittenBytes)} (${verify.totalWrittenBytes} B)")
            sb.appendLine("Data Disemak   : ${formatSize(verify.totalVerifiedBytes)} (${verify.totalVerifiedBytes} B)")
            sb.appendLine("Data Sah (CRC) : ${formatSize(verify.validBytes)} (${verify.validBytes} B)")
            if (verify.estimatedRealBytes != null) {
                sb.appendLine("Anggaran Sebenar: ~${formatSize(verify.estimatedRealBytes)} (Dilapor: ${formatSize(verify.reportedTotalBytes)})")
            }
            sb.appendLine("Blok Looping   : ${verify.loopingBlocks}")
            sb.appendLine("Blok Black Hole: ${verify.blackHoleBlocks}")
            sb.appendLine("Blok Korup     : ${verify.corruptBlocks}")
            sb.appendLine(String.format(Locale.US, "Purata Kelajuan: Read %.2f MB/s | Write %.2f MB/s", verify.avgReadMbps, verify.avgWriteMbps))
            sb.appendLine("Tempoh         : ${(verify.elapsedMillis / 1000L).coerceAtLeast(1L)} saat")
        }
        sb.appendLine()

        sb.appendLine("[3] UJIAN KELAJUAN (SPEED BENCHMARK)")
        sb.appendLine("------------------------------------------------------------")
        if (bench == null) {
            sb.appendLine("Belum dijalankan dalam sesi ini.")
        } else {
            sb.appendLine("Saiz Sampel    : ${formatSize(bench.testSizeBytes)} (${bench.accessMode})")
            sb.appendLine(String.format(Locale.US, "Sequential Read : %.2f MB/s", bench.seqReadMbps))
            sb.appendLine(String.format(Locale.US, "Sequential Write: %.2f MB/s (Min %.2f / Maks %.2f)", bench.seqWriteMbps, bench.seqWriteMinMbps, bench.seqWriteMaxMbps))
            sb.appendLine(String.format(Locale.US, "Random 4K Read  : %.2f MB/s (%.0f IOPS)", bench.rand4kReadMbps, bench.rand4kReadIops))
            sb.appendLine(String.format(Locale.US, "Random 4K Write : %.2f MB/s (%.0f IOPS)", bench.rand4kWriteMbps, bench.rand4kWriteIops))
            sb.appendLine("Amaran Drop >60%: ${if (bench.speedDropDetected) "YA (Tanda throttling/NAND lemah)" else "TIDAK"}")
        }
        sb.appendLine()

        sb.appendLine("[4] AUDIT FAIL & KESIHATAN DATA")
        sb.appendLine("------------------------------------------------------------")
        if (audit == null) {
            sb.appendLine("Belum dijalankan dalam sesi ini.")
        } else {
            sb.appendLine("Fail / Folder  : ${audit.totalFilesScanned} fail / ${audit.totalFoldersScanned} folder (${formatSize(audit.totalBytesScanned)})")
            sb.appendLine("Duplikat BLAKE3: ${audit.totalDuplicateCopies} salinan (${formatSize(audit.totalDuplicateWasteBytes)} boleh dijimat)")
            sb.appendLine("Fail 0-Byte    : ${audit.zeroByteFiles.size}")
            sb.appendLine("Media Rosak    : ${audit.corruptMedia.size}")
            if (audit.corruptMedia.isNotEmpty()) {
                sb.appendLine("Senarai Media Rosak (maks 25 dipaparkan):")
                audit.corruptMedia.take(25).forEach { item ->
                    sb.appendLine("  - ${item.file.relativePath} (${formatSize(item.file.sizeBytes)}) -> ${item.reason}")
                }
            }
        }

        return sb.toString()
    }

    private fun buildCsvReport(): String {
        val snap = StorageRepository.snapshot.value
        val card = snap.selectedCard
        val diag = snap.diagnostics
        val verify = TestStateBus.lastVerifyResult.value
        val bench = TestStateBus.lastBenchmarkResult.value
        val audit = AuditStateBus.lastSummary.value
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val sb = StringBuilder()
        sb.appendLine("Bahagian,Medan,Nilai,Catatan")

        fun row(section: String, field: String, value: String, note: String = "") {
            sb.append(csvCell(section)).append(',')
                .append(csvCell(field)).append(',')
                .append(csvCell(value)).append(',')
                .append(csvCell(note)).append('\n')
        }

        row("Meta", "Tarikh Dijana", nowStr)
        row("Meta", "Versi App", "SDProbe v${BuildConfig.VERSION_NAME}", "Build ${BuildConfig.VERSION_CODE}")
        row("Meta", "Peranti", "${Build.MANUFACTURER} ${Build.MODEL}", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        row("Meta", "Mod Shizuku", snap.shizukuStatus.badgeLabel, snap.shizukuStatus.detailLabel)

        if (card != null) {
            val mountState = diag?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
                ?: card.mountStateFallback
            row("Info", "Label Kad", card.label)
            row("Info", "UUID", card.uuid ?: "-")
            row("Info", "Laluan Mount", card.mountPath ?: "-")
            row("Info", "Kapasiti Dilapor (Bytes)", card.totalBytes.toString(), formatSize(card.totalBytes))
            row("Info", "Digunakan (Bytes)", card.usedBytes.toString(), formatSize(card.usedBytes))
            row("Info", "Kosong (Bytes)", card.availableBytes.toString(), formatSize(card.availableBytes))
            row("Info", "Status Mount", mountState.label)
            row("Info", "Filesystem", diag?.filesystemType?.ifBlank { "-" } ?: "-")
            if (diag != null) {
                row("CID", "Status Bacaan", diag.cid.status.label, diag.cid.note)
                if (diag.cid.status == CidReadStatus.AVAILABLE) {
                    row("CID", "Pengilang", diag.cid.manufacturerName, diag.cid.manufacturerId)
                    row("CID", "Nama Produk", diag.cid.productName)
                    row("CID", "OEM ID", diag.cid.oemId)
                    row("CID", "Tarikh Kilang", diag.cid.manufacturingDate)
                    row("CID", "No. Siri", diag.cid.serialHex)
                    row("CID", "CID Mentah", diag.cid.cidRaw)
                }
            }
        }

        if (verify != null) {
            row("Ketulenan", "Keputusan", verify.verdict.title, verify.accessMode)
            row("Ketulenan", "Ditulis (Bytes)", verify.totalWrittenBytes.toString(), formatSize(verify.totalWrittenBytes))
            row("Ketulenan", "Sah CRC32 (Bytes)", verify.validBytes.toString(), formatSize(verify.validBytes))
            if (verify.estimatedRealBytes != null) {
                row("Ketulenan", "Anggaran Kapasiti Sebenar (Bytes)", verify.estimatedRealBytes.toString(), formatSize(verify.estimatedRealBytes))
            }
            row("Ketulenan", "Blok Looping", verify.loopingBlocks.toString())
            row("Ketulenan", "Blok Black Hole", verify.blackHoleBlocks.toString())
            row("Ketulenan", "Blok Korup", verify.corruptBlocks.toString())
            row("Ketulenan", "Purata Read (MB/s)", String.format(Locale.US, "%.2f", verify.avgReadMbps))
            row("Ketulenan", "Purata Write (MB/s)", String.format(Locale.US, "%.2f", verify.avgWriteMbps))
        }

        if (bench != null) {
            row("Speed", "Saiz Ujian (Bytes)", bench.testSizeBytes.toString(), bench.accessMode)
            row("Speed", "Sequential Read (MB/s)", String.format(Locale.US, "%.2f", bench.seqReadMbps))
            row("Speed", "Sequential Write (MB/s)", String.format(Locale.US, "%.2f", bench.seqWriteMbps), String.format(Locale.US, "Min %.2f / Maks %.2f", bench.seqWriteMinMbps, bench.seqWriteMaxMbps))
            row("Speed", "Random 4K Read (MB/s)", String.format(Locale.US, "%.2f", bench.rand4kReadMbps), String.format(Locale.US, "%.0f IOPS", bench.rand4kReadIops))
            row("Speed", "Random 4K Write (MB/s)", String.format(Locale.US, "%.2f", bench.rand4kWriteMbps), String.format(Locale.US, "%.0f IOPS", bench.rand4kWriteIops))
            row("Speed", "Speed Drop >60%", if (bench.speedDropDetected) "YA" else "TIDAK")
        }

        if (audit != null) {
            row("Audit", "Jumlah Fail", audit.totalFilesScanned.toString(), "${audit.totalFoldersScanned} folder")
            row("Audit", "Jumlah Saiz Diimbas (Bytes)", audit.totalBytesScanned.toString(), formatSize(audit.totalBytesScanned))
            row("Audit", "Salinan Duplikat", audit.totalDuplicateCopies.toString(), "Jimat ${formatSize(audit.totalDuplicateWasteBytes)}")
            row("Audit", "Fail 0-Byte", audit.zeroByteFiles.size.toString())
            row("Audit", "Media Rosak", audit.corruptMedia.size.toString())
            audit.corruptMedia.take(50).forEach { item ->
                row("Media Rosak", item.file.relativePath, formatSize(item.file.sizeBytes), item.reason)
            }
        }

        return sb.toString()
    }

    private fun csvCell(raw: String): String {
        val cleaned = raw.replace('\n', ' ').replace('\r', ' ')
        return if (cleaned.contains(',') || cleaned.contains('"')) {
            val escaped = cleaned.replace("\"", "\"\"")
            "\"$escaped\""
        } else {
            cleaned
        }
    }
}
