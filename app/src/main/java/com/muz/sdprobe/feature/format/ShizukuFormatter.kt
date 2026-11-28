package com.muz.sdprobe.feature.format

import com.muz.sdprobe.core.storage.SdCardInfo
import com.muz.sdprobe.core.storage.SdHardwareDiagnostics
import com.muz.sdprobe.core.storage.ShizukuManager

/**
 * Menjalankan arahan format sistem Android rasmi melalui Shizuku (`sm format` / `sm partition`)
 * dengan pengesahan ketat supaya MUSTAHIL menyentuh storan dalaman peranti.
 * Menyokong kedua-dua format pemisah Android: titik bertindih (public:179:1) dan koma (public:179,1).
 */
object ShizukuFormatter {

    private val SAFE_VOLUME_REGEX = Regex("^public:[0-9]+[,:][0-9]+$")
    private val SAFE_DISK_REGEX = Regex("^disk:[0-9]+[,:][0-9]+$")

    data class FormatExecutionResult(
        val success: Boolean,
        val message: String,
        val rawOutput: String
    )

    suspend fun formatPublicVolume(
        card: SdCardInfo,
        diagnostics: SdHardwareDiagnostics?
    ): FormatExecutionResult {
        if (!ShizukuManager.isServiceReady()) {
            return FormatExecutionResult(false, "Shizuku UserService tidak aktif.", "")
        }

        val volumeId = resolveVerifiedPublicVolumeId(card.uuid, diagnostics?.smVolumeId)
            ?: return FormatExecutionResult(
                false,
                "ID volume public: yang sah tidak ditemui untuk kad '${card.label}'. Operasi dihentikan demi keselamatan.",
                ""
            )

        // Semakan keselamatan mandatori: hanya benarkan format volume public boleh alih
        if (!SAFE_VOLUME_REGEX.matches(volumeId)) {
            return FormatExecutionResult(
                false,
                "ID volume '$volumeId' ditolak oleh penapis keselamatan (mesti berbentuk public:X:Y atau public:X,Y).",
                ""
            )
        }

        val cmdResult = ShizukuManager.runShellCommand("sm format $volumeId")
        val output = cmdResult.getOrElse { err ->
            return FormatExecutionResult(false, "Gagal melaksanakan sm format: ${err.message.orEmpty()}", "")
        }.trim()

        if (output.contains("Error", ignoreCase = true) ||
            output.contains("Exception", ignoreCase = true) ||
            output.contains("Permission denied", ignoreCase = true)
        ) {
            return FormatExecutionResult(
                false,
                "Android menolak arahan sm format: $output",
                output
            )
        }

        return FormatExecutionResult(
            success = true,
            message = "Format sebenar selesai untuk $volumeId. Sistem Android telah membina semula filesystem kad SD.",
            rawOutput = output
        )
    }

    suspend fun rebuildPublicPartition(
        card: SdCardInfo,
        diagnostics: SdHardwareDiagnostics?
    ): FormatExecutionResult {
        if (!ShizukuManager.isServiceReady()) {
            return FormatExecutionResult(false, "Shizuku UserService tidak aktif.", "")
        }

        val diskId = resolveVerifiedDiskId(card.uuid, diagnostics?.smVolumeId, diagnostics?.smDiskId)
            ?: return FormatExecutionResult(
                false,
                "ID disk: boleh alih yang sah tidak ditemui untuk kad '${card.label}'. Operasi dihentikan demi keselamatan.",
                ""
            )

        if (!SAFE_DISK_REGEX.matches(diskId)) {
            return FormatExecutionResult(
                false,
                "ID disk '$diskId' ditolak oleh penapis keselamatan (mesti berbentuk disk:X:Y atau disk:X,Y).",
                ""
            )
        }

        val cmdResult = ShizukuManager.runShellCommand("sm partition $diskId public")
        val output = cmdResult.getOrElse { err ->
            return FormatExecutionResult(false, "Gagal melaksanakan sm partition: ${err.message.orEmpty()}", "")
        }.trim()

        if (output.contains("Error", ignoreCase = true) ||
            output.contains("Exception", ignoreCase = true) ||
            output.contains("Permission denied", ignoreCase = true)
        ) {
            return FormatExecutionResult(
                false,
                "Android menolak arahan sm partition: $output",
                output
            )
        }

        return FormatExecutionResult(
            success = true,
            message = "Partition $diskId telah dibina semula sebagai storan boleh alih (public) dengan filesystem baharu.",
            rawOutput = output
        )
    }

    private suspend fun resolveVerifiedPublicVolumeId(
        uuid: String?,
        cachedVolumeId: String?
    ): String? {
        val listOut = ShizukuManager.runShellCommand("sm list-volumes public").getOrNull().orEmpty()
        val lines = listOut.lines().map { it.trim() }.filter { it.startsWith("public:") }
        if (lines.isEmpty()) return null

        // 1. Utamakan padanan tepat UUID kad SD yang dipilih
        if (!uuid.isNullOrBlank()) {
            val matchedByUuid = lines.firstOrNull { it.contains(uuid, ignoreCase = true) }
            if (matchedByUuid != null) {
                val id = matchedByUuid.substringBefore(" ").trim()
                if (SAFE_VOLUME_REGEX.matches(id)) return id
            }
        }

        // 2. Padankan dengan ID sedia ada jika masih wujud dalam senarai rasmi `sm`
        if (!cachedVolumeId.isNullOrBlank() && SAFE_VOLUME_REGEX.matches(cachedVolumeId)) {
            if (lines.any { it.startsWith("$cachedVolumeId ") || it == cachedVolumeId }) {
                return cachedVolumeId
            }
        }

        // 3. Jika hanya ada 1 kad public wujud (cth: unmountable tanpa UUID)
        if (lines.size == 1) {
            val single = lines.first().substringBefore(" ").trim()
            if (SAFE_VOLUME_REGEX.matches(single)) return single
        }

        return null
    }

    private suspend fun resolveVerifiedDiskId(
        uuid: String?,
        cachedVolumeId: String?,
        cachedDiskId: String?
    ): String? {
        val disksOut = ShizukuManager.runShellCommand("sm list-disks").getOrNull().orEmpty()
        val disks = disksOut.lines().map { it.trim() }.filter { SAFE_DISK_REGEX.matches(it) }
        if (disks.isEmpty()) return null

        // Cuba padankan nombor major daripada public volume ID (cth: public:179:1 -> 179)
        val volId = resolveVerifiedPublicVolumeId(uuid, cachedVolumeId)
        if (!volId.isNullOrBlank()) {
            val major = volId.removePrefix("public:").split(Regex("[,:]")).firstOrNull().orEmpty()
            if (major.isNotBlank()) {
                val matched = disks.firstOrNull {
                    it.startsWith("disk:$major:") || it.startsWith("disk:$major,")
                }
                if (matched != null) return matched
            }
        }

        if (!cachedDiskId.isNullOrBlank() && cachedDiskId in disks) {
            return cachedDiskId
        }

        if (disks.size == 1) {
            return disks.first()
        }

        return null
    }
}
