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
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.muz.sdprobe.core.storage.ShizukuStatus
import com.muz.sdprobe.core.updater.ApkInstaller
import com.muz.sdprobe.core.updater.UpdateChecker
import com.muz.sdprobe.core.updater.UpdateDownloadService
import com.muz.sdprobe.core.updater.UpdateState
import com.muz.sdprobe.core.updater.UpdateStateBus
import com.muz.sdprobe.feature.audit.AuditRunState
import com.muz.sdprobe.feature.audit.AuditScreen
import com.muz.sdprobe.feature.audit.AuditStateBus
import com.muz.sdprobe.feature.audit.AuditViewModel
import com.muz.sdprobe.feature.format.FormatRunState
import com.muz.sdprobe.feature.format.FormatScreen
import com.muz.sdprobe.feature.format.FormatStateBus
import com.muz.sdprobe.feature.format.FormatViewModel
import com.muz.sdprobe.feature.info.InfoScreen
import com.muz.sdprobe.feature.info.InfoViewModel
import com.muz.sdprobe.feature.report.ReportExportDialog
import com.muz.sdprobe.feature.test.TestRunState
import com.muz.sdprobe.feature.test.TestScreen
import com.muz.sdprobe.feature.test.TestStateBus
import com.muz.sdprobe.feature.test.TestViewModel
import com.muz.sdprobe.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    openUpdateSignal: Int,
    autoInstallSignal: Int
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val infoViewModel: InfoViewModel = viewModel()
    val testViewModel: TestViewModel = viewModel()
    val auditViewModel: AuditViewModel = viewModel()
    val formatViewModel: FormatViewModel = viewModel()

    val storageState by infoViewModel.snapshot.collectAsState()
    val updateState by UpdateStateBus.state.collectAsState()
    val testRunState by TestStateBus.state.collectAsState()
    val auditRunState by AuditStateBus.state.collectAsState()
    val formatRunState by FormatStateBus.state.collectAsState()

    var selectedTab by remember { mutableStateOf(NavigationTab.INFO) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var lastAutoInstalledPath by remember { mutableStateOf<String?>(null) }

    // Kemas kini automatik status SD card, kebenaran & Shizuku apabila pulang ke app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                infoViewModel.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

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

    val shizukuStatus = storageState.shizukuStatus
    val isShizukuBoost = shizukuStatus == ShizukuStatus.ACTIVE_SHELL ||
        shizukuStatus == ShizukuStatus.ACTIVE_ROOT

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
                            color = if (isShizukuBoost) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            modifier = Modifier.clickable {
                                if (shizukuStatus == ShizukuStatus.NEEDS_PERMISSION) {
                                    infoViewModel.requestShizukuPermission()
                                } else {
                                    infoViewModel.refreshAll()
                                }
                            }
                        ) {
                            Text(
                                text = shizukuStatus.badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isShizukuBoost) {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { infoViewModel.refreshAll() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Imbas Semula SD Card"
                        )
                    }

                    IconButton(onClick = { showReportDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = "Eksport Laporan"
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
                                text = { Text("Eksport Laporan (TXT / CSV)") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Description, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    showReportDialog = true
                                }
                            )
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
            // Bar ringkas jika muat turun kemaskini berjalan di latar belakang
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

            // Bar ringkas jika ujian SD card sedang berjalan dan pengguna berada di tab lain
            val runningTest = testRunState as? TestRunState.Running
            if (runningTest != null && selectedTab != NavigationTab.TEST) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedTab = NavigationTab.TEST }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "%s (%d%% • %.1f MB/s) — tekan untuk buka",
                                runningTest.stageTitle,
                                (runningTest.progressFraction * 100).toInt(),
                                runningTest.currentSpeedMbps
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        LinearProgressIndicator(
                            progress = { runningTest.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }
                }
            }

            // Bar ringkas jika imbasan Audit sedang berjalan di latar tab lain
            val runningAudit = auditRunState as? AuditRunState.Scanning
            if (runningAudit != null && selectedTab != NavigationTab.AUDIT) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedTab = NavigationTab.AUDIT }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(
                            text = "${runningAudit.stageTitle} (${runningAudit.detailText}) — tekan untuk buka",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        if (runningAudit.progressFraction != null) {
                            LinearProgressIndicator(
                                progress = { runningAudit.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // Bar ringkas jika Deep Wipe / Format sedang berjalan di latar tab lain
            val runningFormat = formatRunState as? FormatRunState.Running
            if (runningFormat != null && selectedTab != NavigationTab.FORMAT) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedTab = NavigationTab.FORMAT }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        val pctText = runningFormat.progressFraction?.let { "${(it * 100).toInt()}%" } ?: "Berjalan..."
                        Text(
                            text = "${runningFormat.stageTitle} ($pctText) — tekan untuk buka",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (runningFormat.progressFraction != null) {
                            LinearProgressIndicator(
                                progress = { runningFormat.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    NavigationTab.INFO -> InfoScreen(viewModel = infoViewModel)
                    NavigationTab.TEST -> TestScreen(viewModel = testViewModel)
                    NavigationTab.AUDIT -> AuditScreen(viewModel = auditViewModel)
                    NavigationTab.FORMAT -> FormatScreen(viewModel = formatViewModel)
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

    if (showReportDialog) {
        ReportExportDialog(
            onDismiss = { showReportDialog = false }
        )
    }
}
