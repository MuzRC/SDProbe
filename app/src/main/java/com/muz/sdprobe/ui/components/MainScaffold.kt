package com.muz.sdprobe.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muz.sdprobe.core.updater.ApkInstaller
import com.muz.sdprobe.core.updater.UpdateChecker
import com.muz.sdprobe.core.updater.UpdateDownloadService
import com.muz.sdprobe.core.updater.UpdateState
import com.muz.sdprobe.core.updater.UpdateStateBus
import com.muz.sdprobe.feature.placeholder.Phase1InfoDashboard
import com.muz.sdprobe.feature.placeholder.PhasePlaceholderTab
import com.muz.sdprobe.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    openUpdateSignal: Int,
    autoInstallSignal: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updateState by UpdateStateBus.state.collectAsState()

    var selectedTab by remember { mutableStateOf(NavigationTab.INFO) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var lastAutoInstalledPath by remember { mutableStateOf<String?>(null) }

    // Buka dialog update jika ditekan dari notifikasi
    LaunchedEffect(openUpdateSignal) {
        if (openUpdateSignal > 0) {
            showUpdateDialog = true
        }
    }

    // Auto-buka pemasang APK sebaik sahaja muat turun & pengesahan selesai
    LaunchedEffect(updateState, autoInstallSignal) {
        val ready = updateState as? UpdateState.ReadyToInstall
        if (ready != null && lastAutoInstalledPath != ready.apkFile.absolutePath) {
            lastAutoInstalledPath = ready.apkFile.absolutePath
            ApkInstaller.launchInstall(context, ready.apkFile)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "SDProbe",
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Standard",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        showUpdateDialog = true
                        if (updateState is UpdateState.Idle) {
                            scope.launch { UpdateChecker.checkNow() }
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Semak Kemaskini"
                        )
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Menu"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Semak Kemaskini Manual") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    showUpdateDialog = true
                                    scope.launch { UpdateChecker.checkNow() }
                                }
                            )
                            HorizontalDivider()
                            ThemeMode.entries.forEach { mode ->
                                val prefix = if (mode == themeMode) "✓ " else "   "
                                DropdownMenuItem(
                                    text = { Text("${prefix}Tema: ${mode.label}") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.DarkMode, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onThemeChange(mode)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Bar ringkas jika muat turun berjalan di latar belakang
            val dl = updateState as? UpdateState.Downloading
            if (dl != null && !showUpdateDialog) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showUpdateDialog = true }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(
                            text = "Memuat turun kemaskini v${dl.info.versionName} (${dl.percent}%) — tekan untuk lihat",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        LinearProgressIndicator(
                            progress = { (dl.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    NavigationTab.INFO -> Phase1InfoDashboard(
                        onOpenUpdater = {
                            showUpdateDialog = true
                            scope.launch { UpdateChecker.checkNow() }
                        }
                    )
                    NavigationTab.TEST -> PhasePlaceholderTab(
                        title = "Ujian Ketulenan & Kelajuan",
                        phaseLabel = "Dijadualkan untuk Fasa 3",
                        description = "Fake Capacity Test (Write & Verify anti-cache) serta Speed Benchmark Sequential & Random 4K menerusi enjin Rust."
                    )
                    NavigationTab.AUDIT -> PhasePlaceholderTab(
                        title = "Audit Fail Mendalam",
                        phaseLabel = "Dijadualkan untuk Fasa 4",
                        description = "Pengesan fail terbesar, fail duplikat (BLAKE3), fail 0-byte dan semakan header media JPG/MP4 yang rosak."
                    )
                    NavigationTab.FORMAT -> PhasePlaceholderTab(
                        title = "Format & Deep Wipe",
                        phaseLabel = "Dijadualkan untuk Fasa 5",
                        description = "Format sebenar melalui Shizuku (sm format) atau Deep Wipe Zero-Fill dengan pengesahan keselamatan berganda."
                    )
                }
            }
        }
    }

    if (showUpdateDialog) {
        UpdateDialog(
            state = updateState,
            onCheckAgain = { scope.launch { UpdateChecker.checkNow() } },
            onStartDownload = { info ->
                lastAutoInstalledPath = null
                UpdateDownloadService.start(context, info)
            },
            onCancelDownload = { UpdateDownloadService.cancel(context) },
            onInstallApk = { apk -> ApkInstaller.launchInstall(context, apk) },
            onDismiss = { showUpdateDialog = false }
        )
    }
}
