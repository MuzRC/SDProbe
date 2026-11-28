package com.muz.sdprobe.core.nativebridge

import androidx.annotation.Keep

@Keep
fun interface NativeProgressCallback {
    @Keep
    fun onProgress(done: Long, total: Long, speedMbps: Double)
}

/**
 * Jambatan tunggal Kotlin <-> Rust (JNI).
 * Rust hanya meminjam File Descriptor (ManuallyDrop) tanpa menutupnya;
 * Kotlin menutup ParcelFileDescriptor dengan selamat dalam blok .use {}.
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

    fun writeVerifyFile(
        fd: Int,
        fileIndex: Int,
        targetBytes: Long,
        sessionSeed: Long,
        callback: NativeProgressCallback?
    ): String {
        if (!isLoaded) {
            return """{"error":"Enjin Rust tidak dimuatkan"}"""
        }
        return nativeWriteVerifyFile(fd, fileIndex, targetBytes, sessionSeed, callback)
    }

    fun verifyFile(
        fd: Int,
        fileIndex: Int,
        expectedBytes: Long,
        sessionSeed: Long,
        callback: NativeProgressCallback?
    ): String {
        if (!isLoaded) {
            return """{"error":"Enjin Rust tidak dimuatkan"}"""
        }
        return nativeVerifyFile(fd, fileIndex, expectedBytes, sessionSeed, callback)
    }

    fun runSpeedBenchmark(
        fd: Int,
        testBytes: Long,
        callback: NativeProgressCallback?
    ): String {
        if (!isLoaded) {
            return """{"error":"Enjin Rust tidak dimuatkan"}"""
        }
        return nativeRunSpeedBenchmark(fd, testBytes, callback)
    }

    fun hashFdBlake3(fd: Int, fileSize: Long, quickOnly: Boolean): String {
        if (!isLoaded) {
            return """{"hash":"","cancelled":false,"error":"Enjin Rust tidak dimuatkan"}"""
        }
        return nativeHashFdBlake3(fd, fileSize, quickOnly)
    }

    fun batchHashPathsBlake3(paths: Array<String>, quickOnly: Boolean): String {
        if (!isLoaded) return "[]"
        return nativeBatchHashPathsBlake3(paths, quickOnly)
    }

    fun inspectMediaFd(fd: Int, fileSize: Long, ext: String): String {
        if (!isLoaded) {
            return """{"corrupt":false,"reason":""}"""
        }
        return nativeInspectMediaFd(fd, fileSize, ext)
    }

    fun batchInspectMediaPaths(paths: Array<String>): String {
        if (!isLoaded) return "[]"
        return nativeBatchInspectMediaPaths(paths)
    }

    fun zeroFillFile(
        fd: Int,
        targetBytes: Long,
        callback: NativeProgressCallback?
    ): String {
        if (!isLoaded) {
            return """{"bytesWritten":0,"hitEnospc":false,"cancelled":false,"avgSpeedMbps":0.0,"error":"Enjin Rust tidak dimuatkan"}"""
        }
        return nativeZeroFillFile(fd, targetBytes, callback)
    }

    private external fun nativeEngineInfo(): String
    private external fun nativeRequestCancel()
    private external fun nativeResetCancel()
    private external fun nativeIsCancelled(): Boolean

    private external fun nativeWriteVerifyFile(
        fd: Int,
        fileIndex: Int,
        targetBytes: Long,
        sessionSeed: Long,
        callback: NativeProgressCallback?
    ): String

    private external fun nativeVerifyFile(
        fd: Int,
        fileIndex: Int,
        expectedBytes: Long,
        sessionSeed: Long,
        callback: NativeProgressCallback?
    ): String

    private external fun nativeRunSpeedBenchmark(
        fd: Int,
        testBytes: Long,
        callback: NativeProgressCallback?
    ): String

    private external fun nativeHashFdBlake3(
        fd: Int,
        fileSize: Long,
        quickOnly: Boolean
    ): String

    private external fun nativeBatchHashPathsBlake3(
        paths: Array<String>,
        quickOnly: Boolean
    ): String

    private external fun nativeInspectMediaFd(
        fd: Int,
        fileSize: Long,
        ext: String
    ): String

    private external fun nativeBatchInspectMediaPaths(
        paths: Array<String>
    ): String

    private external fun nativeZeroFillFile(
        fd: Int,
        targetBytes: Long,
        callback: NativeProgressCallback?
    ): String
}
