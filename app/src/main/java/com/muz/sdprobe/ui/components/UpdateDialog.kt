package com.muz.sdprobe.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.BuildConfig
import com.muz.sdprobe.core.updater.UpdateInfo
import com.muz.sdprobe.core.updater.UpdateState
import java.io.File
import java.util.Locale

@Composable
fun UpdateDialog(
    state: UpdateState,
    onCheckAgain: () -> Unit,
    onStartDownload: (UpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (File) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Kemaskini SDProbe",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Versi dipasang: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (state) {
                    is UpdateState.Idle -> {
                        Text("Tekan butang di bawah untuk menyemak versi terkini di GitHub.")
                    }
                    is UpdateState.Checking -> {
                        Text("Menyemak version.json di GitHub...")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is UpdateState.UpToDate -> {
                        Text(
                            text = "Aplikasi sudah menggunakan versi terkini (v${state.currentVersion}).",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    is UpdateState.Available -> {
                        val sizeText = formatBytes(state.info.expectedSizeBytes)
                        Text(
                            text = "Versi baharu ditemui: v${state.info.versionName} ($sizeText)",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (state.info.releaseNotes.isNotBlank()) {
                            Text(
                                text = state.info.releaseNotes,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    is UpdateState.Downloading -> {
                        val doneStr = formatBytes(state.downloadedBytes)
                        val totalStr = formatBytes(state.totalBytes)
                        Text(
                            text = "Memuat turun v${state.info.versionName} — ${state.percent}%",
                            fontWeight = FontWeight.Medium
                        )
                        if (state.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (state.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "$doneStr / $totalStr (berjalan di latar belakang)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "$doneStr dimuat turun...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is UpdateState.Verifying -> {
                        Text("Mengesahkan saiz & integriti SHA-256 APK...")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text(
                            text = "Muat turun v${state.info.versionName} siap & disahkan (${formatBytes(state.apkFile.length())}).",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tekan Pasang jika tetingkap pemasangan tidak terbuka secara automatik.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is UpdateState.Error -> {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Idle,
                is UpdateState.UpToDate,
                is UpdateState.Error -> {
                    Button(onClick = onCheckAgain) {
                        Text("Semak Sekarang")
                    }
                }
                is UpdateState.Available -> {
                    Button(onClick = { onStartDownload(state.info) }) {
                        Text("Muat Turun")
                    }
                }
                is UpdateState.Downloading -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCancelDownload) {
                            Text("Batal")
                        }
                        Button(onClick = onDismiss) {
                            Text("Jalan Latar")
                        }
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstallApk(state.apkFile) }) {
                        Text("Pasang APK")
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (state !is UpdateState.Downloading) {
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }
        }
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Saiz tidak dinyatakan"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.2f MB", mb)
    } else {
        String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    }
}
