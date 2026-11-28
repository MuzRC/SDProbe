package com.muz.sdprobe.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Mengurus penyimpanan dan pengesahan kebenaran SAF (Storage Access Framework)
 * yang diikat pada UUID SD card tertentu.
 */
object SafGrantStore {

    private const val PREF_NAME = "sdprobe_saf_grants"
    private const val KEY_PREFIX = "tree_uri_"

    fun persistTreeUri(context: Context, uri: Uri, uuidHint: String? = null) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Sesetengah penyedia hanya benarkan baca
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
                return
            }
        }

        val extractedUuid = extractUuidFromTreeUri(uri) ?: uuidHint ?: "default"
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFIX + extractedUuid, uri.toString())
            .apply()
    }

    fun findValidTreeUri(context: Context, uuid: String?): Uri? {
        val persisted = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri }

        if (persisted.isEmpty()) return null

        // 1. Semak padanan tepat dalam SharedPreferences dahulu
        if (!uuid.isNullOrBlank()) {
            val savedStr = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PREFIX + uuid, null)
            if (savedStr != null) {
                val savedUri = Uri.parse(savedStr)
                if (persisted.any { it == savedUri }) {
                    return savedUri
                }
            }
        }

        // 2. Padankan terus berdasarkan UUID dalam URI SAF yang masih sah
        if (!uuid.isNullOrBlank()) {
            val matched = persisted.firstOrNull { uri ->
                val docUuid = extractUuidFromTreeUri(uri)
                docUuid.equals(uuid, ignoreCase = true)
            }
            if (matched != null) return matched
        }

        return null
    }

    fun extractUuidFromTreeUri(uri: Uri): String? {
        val decoded = Uri.decode(uri.toString())
        val treePart = decoded.substringAfter("/tree/", "")
        if (treePart.isBlank()) return null
        val rootId = treePart.substringBefore(":")
        if (rootId.isBlank() || rootId.equals("primary", ignoreCase = true)) {
            return null // Abaikan storan dalaman
        }
        return rootId
    }
}
