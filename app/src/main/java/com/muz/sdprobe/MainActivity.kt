package com.muz.sdprobe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.muz.sdprobe.core.updater.UpdateConfig
import com.muz.sdprobe.ui.components.MainScaffold
import com.muz.sdprobe.ui.theme.SDProbeTheme
import com.muz.sdprobe.ui.theme.ThemeMode
import com.muz.sdprobe.ui.theme.ThemePrefs

class MainActivity : ComponentActivity() {

    private var openUpdateSignal by mutableIntStateOf(0)
    private var autoInstallSignal by mutableIntStateOf(0)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Pilihan pengguna */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        val initialTheme = ThemePrefs.load(this)
        setContent {
            var themeMode by remember { mutableStateOf(initialTheme) }

            SDProbeTheme(themeMode = themeMode) {
                MainScaffold(
                    themeMode = themeMode,
                    onThemeChange = { nextMode: ThemeMode ->
                        themeMode = nextMode
                        ThemePrefs.save(this@MainActivity, nextMode)
                    },
                    openUpdateSignal = openUpdateSignal,
                    autoInstallSignal = autoInstallSignal
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(UpdateConfig.EXTRA_OPEN_UPDATE_DIALOG, false)) {
            openUpdateSignal++
        }
        if (intent.getBooleanExtra(UpdateConfig.EXTRA_AUTO_INSTALL_READY, false)) {
            autoInstallSignal++
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
