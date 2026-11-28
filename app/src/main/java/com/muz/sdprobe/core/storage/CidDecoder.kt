package com.muz.sdprobe.core.storage

/**
 * Penyahkod Manufacturer ID (MID) dan OEM ID rasmi SD Association
 * untuk membantu mengesahkan pengilang asal cip memori SD card.
 */
object CidDecoder {

    private val manufacturerMap: Map<Int, String> = mapOf(
        0x01 to "Panasonic",
        0x02 to "Toshiba / Kioxia",
        0x03 to "SanDisk / Western Digital",
        0x06 to "Ritek",
        0x08 to "Silicon Power",
        0x09 to "ATP Electronics",
        0x12 to "Samsung (Legacy)",
        0x13 to "Kingmax",
        0x15 to "Samsung (eMMC)",
        0x1A to "PQI",
        0x1B to "Samsung",
        0x1C to "Transcend",
        0x1D to "ADATA",
        0x1E to "Fujifilm",
        0x27 to "Phison (OEM / Pelbagai Jenama)",
        0x28 to "Lexar",
        0x30 to "SanDisk (OEM)",
        0x31 to "Silicon Power",
        0x33 to "STMicroelectronics",
        0x41 to "Kingston",
        0x45 to "TeamGroup / SanDisk",
        0x5D to "Swissbit",
        0x6F to "STMicro / Strontium",
        0x73 to "Sandisk / Generic",
        0x74 to "Transcend / Jiaelec",
        0x76 to "Patriot",
        0x82 to "Sony / Jiang Bolong (Longsys)",
        0x88 to "Foresee / Longsys",
        0x89 to "Netac / Generic",
        0x9C to "Barun / Longsys / Generik",
        0x9F to "Shared OEM / Generik",
        0xAD to "Longsys / Lexar"
    )

    fun decodeManufacturer(manfIdRaw: String): String {
        val cleaned = manfIdRaw.trim().removePrefix("0x").removePrefix("0X")
        val id = cleaned.toIntOrNull(16) ?: return "Tidak Diketahui"
        return manufacturerMap[id] ?: "OEM Tidak Tersenarai (0x${cleaned.uppercase().padStart(2, '0')})"
    }

    fun decodeOemId(oemIdRaw: String): String {
        val trimmed = oemIdRaw.trim()
        if (trimmed.isBlank()) return "-"
        val hex = trimmed.removePrefix("0x").removePrefix("0X")
        val value = hex.toIntOrNull(16) ?: return trimmed
        val c1 = ((value shr 8) and 0xFF).toChar()
        val c2 = (value and 0xFF).toChar()
        val ascii = buildString {
            if (c1.code in 32..126) append(c1)
            if (c2.code in 32..126) append(c2)
        }
        return if (ascii.length == 2) {
            "$ascii ($trimmed)"
        } else {
            trimmed
        }
    }

    fun formatDate(rawDate: String): String {
        val cleaned = rawDate.trim()
        if (cleaned.isBlank()) return "-"
        // Kernel Linux lazimnya memulangkan "MM/YYYY" (cth: "08/2025")
        return cleaned
    }
}
