package com.muz.sdprobe.core.updater

import com.muz.sdprobe.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    suspend fun checkNow() {
        if (UpdateStateBus.isDownloadActive()) return

        UpdateStateBus.setState(UpdateState.Checking)
        val result = withContext(Dispatchers.IO) { fetchLatestInfo() }

        result.fold(
            onSuccess = { remote ->
                if (remote.versionCode > BuildConfig.VERSION_CODE && remote.apkUrl.isNotBlank()) {
                    UpdateStateBus.setState(UpdateState.Available(remote))
                } else {
                    UpdateStateBus.setState(UpdateState.UpToDate(BuildConfig.VERSION_NAME))
                }
            },
            onFailure = { err ->
                UpdateStateBus.setState(
                    UpdateState.Error(err.message ?: "Gagal menyemak kemaskini dari GitHub.")
                )
            }
        )
    }

    private fun fetchLatestInfo(): Result<UpdateInfo> {
        var conn: HttpURLConnection? = null
        return try {
            val freshUrl = "${UpdateConfig.VERSION_JSON_URL}?t=${System.currentTimeMillis()}"
            conn = (URL(freshUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "SDProbe-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return Result.failure(IllegalStateException("Pelayan GitHub memulangkan kod HTTP $code"))
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)

            val versionCode = json.optInt("versionCode", -1)
            val versionName = json.optString("versionName", json.optString("latestVersion", ""))
            val apkUrl = json.optString("apkUrl", json.optString("downloadUrl", ""))
            val size = json.optLong("size", -1L)
            val sha256 = json.optString("sha256", "").trim().lowercase()
            val notes = json.optString("releaseNotes", "Tiada nota kemaskini.")
            val updatedAt = json.optString("updatedAt", "")

            if (versionCode <= 0 || versionName.isBlank()) {
                return Result.failure(IllegalStateException("Format version.json tidak sah."))
            }

            Result.success(
                UpdateInfo(
                    versionCode = versionCode,
                    versionName = versionName,
                    apkUrl = apkUrl,
                    expectedSizeBytes = size,
                    sha256 = sha256,
                    releaseNotes = notes,
                    updatedAt = updatedAt
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            conn?.disconnect()
        }
    }
}
