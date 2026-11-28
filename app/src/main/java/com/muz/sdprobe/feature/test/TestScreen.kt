package com.muz.sdprobe.feature.test

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.storage.MountAccessState

@Composable
fun TestScreen(
    viewModel: TestViewModel
) {
    val storage by viewModel.storageSnapshot.collectAsState()
    val runState by viewModel.runState.collectAsState()
    val selectedMode by viewModel.selectedMode.collectAsState()
    val verifyPreset by viewModel.verifyPreset.collectAsState()
    val benchmarkPreset by viewModel.benchmarkPreset.collectAsState()
    val residual by viewModel.residualInfo.collectAsState()
    val isCleaning by viewModel.isCleaningResidual.collectAsState()

    val card = storage.selectedCard
    val isRunning = runState is TestRunState.Running

    LaunchedEffect(card?.id, isRunning) {
        if (!isRunning) {
            viewModel.checkResidualFiles()
        }
    }

    val mountState = storage.diagnostics?.mountState?.takeIf { it != MountAccessState.UNKNOWN }
        ?: card?.mountStateFallback
        ?: MountAccessState.UNKNOWN

    val readinessIssue: String? = when {
        card == null -> "Tiada kad SD luaran dikesan. Sila pastikan kad dimasukkan dan imbas semula di Tab Info."
        mountState == MountAccessState.READ_ONLY -> "Kad SD dikunci dalam mod Read-Only. Ujian tulis tidak boleh dijalankan."
        !card.hasWritableAccess -> "Belum ada izin tulis ke kad SD. Sila beri izin SAF atau All Files Access di Tab Info terlebih dahulu."
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Pemilih Mod Ujian (Ketulenan vs Kelajuan)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TestTabMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedMode == mode,
                    onClick = { if (!isRunning) viewModel.selectMode(mode) },
                    enabled = !isRunning,
                    label = { Text(mode.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Amaran jika ada sisa folder `.sdprobe_test` daripada ujian terputus
        if (residual.exists && !isRunning) {
            ResidualCleanupBanner(
                info = residual,
                isCleaning = isCleaning,
                onCleanClick = { viewModel.cleanResidualFiles() }
            )
        }

        // Amaran kesediaan kad SD
        if (readinessIssue != null && !isRunning) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = readinessIssue,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Kad Progres Semasa ATAU Kad Konfigurasi
        when (val current = runState) {
            is TestRunState.Running -> {
                RunningProgressCard(
                    running = current,
                    onCancel = { viewModel.cancelRunningTest() }
                )
            }
            else -> {
                val canStart = readinessIssue == null
                when (selectedMode) {
                    TestTabMode.VERIFY -> VerifyConfigCard(
                        selectedPreset = verifyPreset,
                        availableBytes = card?.availableBytes ?: 0L,
                        canStart = canStart,
                        onSelectPreset = { viewModel.selectVerifyPreset(it) },
                        onStart = { viewModel.startSelectedTest() }
                    )
                    TestTabMode.BENCHMARK -> BenchmarkConfigCard(
                        selectedPreset = benchmarkPreset,
                        canStart = canStart,
                        onSelectPreset = { viewModel.selectBenchmarkPreset(it) },
                        onStart = { viewModel.startSelectedTest() }
                    )
                }
            }
        }

        // Paparan Keputusan / Status Terkini
        when (val current = runState) {
            is TestRunState.VerifyCompleted -> VerifyResultCard(result = current.result)
            is TestRunState.BenchmarkCompleted -> BenchmarkResultCard(result = current.result)
            is TestRunState.Cancelled -> StatusNoticeCard(
                title = "Ujian Dibatalkan",
                message = current.message,
                isError = false
            )
            is TestRunState.Failed -> StatusNoticeCard(
                title = "Ujian Gagal",
                message = current.message,
                isError = true
            )
            else -> Unit
        }
    }
}

@Composable
private fun StatusNoticeCard(
    title: String,
    message: String,
    isError: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
