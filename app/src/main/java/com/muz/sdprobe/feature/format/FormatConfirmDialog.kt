package com.muz.sdprobe.feature.format

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.feature.info.formatSize
import kotlinx.coroutines.delay

/**
 * Dialog pengesahan keselamatan berganda wajib:
 * 1. Memaparkan nama, UUID, saiz dan ID sasaran kad SD.
 * 2. Pengguna wajib menaip kata kunci tepat (`FORMAT` atau `WIPE`).
 * 3. Butang mula dikunci sehingga countdown 3 saat selesai DAN kata kunci sepadan.
 */
@Composable
fun FormatConfirmDialog(
    pending: PendingFormatConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var typedKeyword by remember(pending) { mutableStateOf("") }
    var secondsLeft by remember(pending) { mutableIntStateOf(3) }

    LaunchedEffect(pending) {
        secondsLeft = 3
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
    }

    val expected = pending.action.requiredKeyword
    val keywordMatched = typedKeyword.trim().equals(expected, ignoreCase = false)
    val canProceed = keywordMatched && secondsLeft == 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Pengesahan Keselamatan",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = pending.action.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = pending.action.warningSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = "Sasaran: ${pending.cardLabel}\nUUID: ${pending.cardUuid}\nKapasiti: ${formatSize(pending.cardTotalBytes)}\nID Sasaran: ${pending.targetVolumeOrDiskId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = typedKeyword,
                    onValueChange = { typedKeyword = it.uppercase() },
                    label = { Text("Taip $expected untuk sahkan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = canProceed,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                val label = if (secondsLeft > 0) {
                    "Tunggu (${secondsLeft}s)"
                } else {
                    "Teruskan $expected"
                }
                Text(label)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
