package com.muz.sdprobe.feature.info

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.nativebridge.NativeBridge

@Composable
fun InfoScreen(
    viewModel: InfoViewModel
) {
    val context = LocalContext.current
    val state by viewModel.snapshot.collectAsState()
    val rustLoaded = remember { NativeBridge.isLoaded }
    val rustInfo = remember { NativeBridge.engineInfo() }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                viewModel.onSafUriSelected(uri)
            }
        }
    }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshAll()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.isRefreshing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        // Pemilih kad jika lebih daripada 1 kad luaran / OTG dikesan
        if (state.cards.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.cards.forEach { card ->
                    FilterChip(
                        selected = card.id == state.selectedCard?.id,
                        onClick = { viewModel.selectCard(card.id) },
                        label = { Text(card.label) },
                        leadingIcon = {
                            Icon(Icons.Rounded.SdCard, contentDescription = null)
                        }
                    )
                }
            }
        }

        val selected = state.selectedCard
        if (selected == null) {
            NoSdCardDetectedCard(onRefresh = { viewModel.refreshAll() })
        } else {
            CapacitySummaryCard(card = selected)
            FilesystemMountCard(
                card = selected,
                diagnostics = state.diagnostics
            )
        }

        HardwareCidCard(
            shizukuStatus = state.shizukuStatus,
            cid = state.diagnostics?.cid,
            onRequestShizuku = { viewModel.requestShizukuPermission() }
        )

        AccessAndEngineCard(
            hasAllFilesAccess = state.hasAllFilesAccess,
            hasSafGrant = selected?.safTreeUri != null,
            rustLoaded = rustLoaded,
            rustInfo = rustInfo,
            onOpenAllFiles = {
                try {
                    allFilesLauncher.launch(viewModel.buildAllFilesIntent())
                } catch (_: Throwable) {
                    context.startActivity(viewModel.buildAllFilesIntent())
                }
            },
            onOpenSafPicker = {
                safLauncher.launch(viewModel.buildSafPickerIntent())
            }
        )
    }
}

@Composable
private fun NoSdCardDetectedCard(
    onRefresh: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SdCard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = "Tiada Kad SD Luaran Dikesan",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "SDProbe hanya mengimbas storan boleh alih (SD card / pembaca kad OTG) dan tidak akan menyentuh storan dalaman fon.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text("Imbas Semula Kad SD")
            }
        }
    }
}
