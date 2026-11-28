package com.muz.sdprobe.core.storage

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.muz.sdprobe.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Menguruskan auto-detect Shizuku, permintaan izin, dan kitar hayat UserService AIDL.
 */
object ShizukuManager {

    private const val REQ_CODE_SHIZUKU = 7401

    private val initialized = AtomicBoolean(false)
    private val isBinding = AtomicBoolean(false)

    @Volatile
    private var shellService: IShizukuShellService? = null

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(
                BuildConfig.APPLICATION_ID,
                ShizukuShellService::class.java.name
            )
        )
            .daemon(false)
            .processNameSuffix("sdprobe_shizuku")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            isBinding.set(false)
            if (service != null && service.pingBinder()) {
                val bound = IShizukuShellService.Stub.asInterface(service)
                shellService = bound
                val uid = try {
                    Shizuku.getUid()
                } catch (_: Throwable) {
                    2000
                }
                _status.value = if (uid == 0) {
                    ShizukuStatus.ACTIVE_ROOT
                } else {
                    ShizukuStatus.ACTIVE_SHELL
                }
            } else {
                shellService = null
                _status.value = ShizukuStatus.ERROR
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBinding.set(false)
            shellService = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        isBinding.set(false)
        _status.value = ShizukuStatus.NOT_INSTALLED
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserServiceIfReady()
                } else {
                    _status.value = ShizukuStatus.NEEDS_PERMISSION
                }
            }
        }

    fun initIfNeeded() {
        if (!initialized.compareAndSet(false, true)) return
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
            // Selamat jika Shizuku belum wujud
        }
        refreshStatus()
    }

    fun refreshStatus() {
        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }

        if (!alive) {
            shellService = null
            isBinding.set(false)
            _status.value = ShizukuStatus.NOT_INSTALLED
            return
        }

        val versionOk = try {
            !Shizuku.isPreV11() && Shizuku.getVersion() >= 10
        } catch (_: Throwable) {
            false
        }

        if (!versionOk) {
            _status.value = ShizukuStatus.UNSUPPORTED_VERSION
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        if (!granted) {
            shellService = null
            _status.value = ShizukuStatus.NEEDS_PERMISSION
            return
        }

        val activeSvc = shellService
        if (activeSvc != null && activeSvc.asBinder().pingBinder()) {
            val uid = try {
                Shizuku.getUid()
            } catch (_: Throwable) {
                2000
            }
            _status.value = if (uid == 0) {
                ShizukuStatus.ACTIVE_ROOT
            } else {
                ShizukuStatus.ACTIVE_SHELL
            }
        } else {
            bindUserServiceIfReady()
        }
    }

    fun requestPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                _status.value = ShizukuStatus.NOT_INSTALLED
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindUserServiceIfReady()
            } else {
                Shizuku.requestPermission(REQ_CODE_SHIZUKU)
            }
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.ERROR
        }
    }

    fun isServiceReady(): Boolean {
        val svc = shellService ?: return false
        return try {
            svc.asBinder().pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun runShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        val svc = shellService
        if (svc == null || !svc.asBinder().pingBinder()) {
            return@withContext Result.failure(IllegalStateException("Shizuku UserService tidak aktif."))
        }
        try {
            Result.success(svc.runShellCommand(command).orEmpty())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun collectDiagnostics(uuid: String?, mountPath: String?): SdHardwareDiagnostics? =
        withContext(Dispatchers.IO) {
            val svc = shellService ?: return@withContext null
            if (!svc.asBinder().pingBinder()) return@withContext null
            return@withContext try {
                val rawJson = svc.collectCardDiagnostics(uuid.orEmpty(), mountPath.orEmpty())
                parseDiagnosticsJson(rawJson)
            } catch (_: Throwable) {
                null
            }
        }

    private fun bindUserServiceIfReady() {
        if (!isBinding.compareAndSet(false, true)) return
        _status.value = ShizukuStatus.CONNECTING
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (_: Throwable) {
            isBinding.set(false)
            _status.value = ShizukuStatus.ERROR
        }
    }

    private fun parseDiagnosticsJson(rawJson: String): SdHardwareDiagnostics {
        val json = JSONObject(rawJson)
        val mountStateStr = json.optString("mountState", "UNKNOWN")
        val mountState = when (mountStateStr) {
            "READ_WRITE" -> MountAccessState.READ_WRITE
            "READ_ONLY" -> MountAccessState.READ_ONLY
            else -> MountAccessState.UNKNOWN
        }

        val cidObj = json.optJSONObject("cid")
        val cidInfo = if (cidObj != null) {
            val cidStatus = when (cidObj.optString("status")) {
                "AVAILABLE" -> CidReadStatus.AVAILABLE
                "SELINUX_BLOCKED" -> CidReadStatus.SELINUX_BLOCKED
                "NOT_FOUND" -> CidReadStatus.NOT_FOUND
                else -> CidReadStatus.ERROR
            }
            val manfRaw = cidObj.optString("manfid", "")
            val oemRaw = cidObj.optString("oemid", "")
            CidInfo(
                status = cidStatus,
                blockDevice = cidObj.optString("blockDevice", ""),
                cardType = cidObj.optString("cardType", ""),
                cidRaw = cidObj.optString("cid", ""),
                manufacturerId = manfRaw,
                manufacturerName = if (manfRaw.isNotBlank()) CidDecoder.decodeManufacturer(manfRaw) else "",
                oemId = if (oemRaw.isNotBlank()) CidDecoder.decodeOemId(oemRaw) else "",
                productName = cidObj.optString("name", ""),
                manufacturingDate = CidDecoder.formatDate(cidObj.optString("date", "")),
                serialHex = cidObj.optString("serial", ""),
                rawHardwareBytes = cidObj.optLong("rawBytes", -1L),
                preferredEraseBytes = cidObj.optLong("eraseBytes", -1L),
                note = cidObj.optString("note", "")
            )
        } else {
            CidInfo(status = CidReadStatus.ERROR)
        }

        return SdHardwareDiagnostics(
            uid = json.optInt("uid", -1),
            filesystemType = json.optString("fsType", ""),
            mountState = mountState,
            mountOptions = json.optString("mountOptions", ""),
            blockDevicePath = json.optString("blockDevicePath", ""),
            smVolumeId = json.optString("smVolumeId", ""),
            smDiskId = json.optString("smDiskId", ""),
            clusterSizeBytes = json.optLong("clusterSize", -1L),
            cid = cidInfo
        )
    }
}
