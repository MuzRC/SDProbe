package com.muz.sdprobe.core.nativebridge

/**
 * Jambatan tunggal Kotlin <-> Rust (JNI).
 * Semua fungsi berat I/O & hashing pada fasa seterusnya akan melalui kelas ini.
 */
object NativeBridge {

    val isLoaded: Boolean
    val loadError: String?

    init {
        var loaded = false
        var errorMsg: String? = null
        try {
            System.loadLibrary("sdprobe_core")
            loaded = true
        } catch (t: Throwable) {
            errorMsg = t.message ?: t.javaClass.simpleName
        }
        isLoaded = loaded
        loadError = errorMsg
    }

    fun engineInfo(): String {
        if (!isLoaded) {
            return "Enjin Rust gagal dimuatkan: ${loadError ?: "Tidak diketahui"}"
        }
        return try {
            nativeEngineInfo()
        } catch (t: Throwable) {
            "Ralat JNI: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    fun requestCancel() {
        if (isLoaded) nativeRequestCancel()
    }

    fun resetCancel() {
        if (isLoaded) nativeResetCancel()
    }

    fun isCancelled(): Boolean {
        return if (isLoaded) nativeIsCancelled() else false
    }

    private external fun nativeEngineInfo(): String
    private external fun nativeRequestCancel()
    private external fun nativeResetCancel()
    private external fun nativeIsCancelled(): Boolean
}
