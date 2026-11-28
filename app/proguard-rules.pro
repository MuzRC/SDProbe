# Kekalkan kaedah JNI dan callback progres untuk enjin Rust
-keep class com.muz.sdprobe.core.nativebridge.NativeBridge {
    *;
}
-keep interface com.muz.sdprobe.core.nativebridge.NativeProgressCallback {
    *;
}
-keep class * implements com.muz.sdprobe.core.nativebridge.NativeProgressCallback {
    void onProgress(long, long, double);
}

# Kekalkan Shizuku API, AIDL & UserService (wajib agar refleksi Shizuku tidak gagal di release)
-keep class rikka.shizuku.** { *; }
-keep class dev.rikka.shizuku.** { *; }
-keep class com.muz.sdprobe.core.storage.IShizukuShellService { *; }
-keep class com.muz.sdprobe.core.storage.IShizukuShellService$** { *; }
-keep class com.muz.sdprobe.core.storage.ShizukuShellService {
    public <init>(...);
    *;
}
-dontwarn rikka.shizuku.**
-dontwarn dev.rikka.shizuku.**

# Kekalkan model kemaskini & servis latar belakang
-keep class com.muz.sdprobe.core.updater.** { *; }
-keep class com.muz.sdprobe.feature.test.TestForegroundService { *; }
-keep class com.muz.sdprobe.feature.format.WipeForegroundService { *; }
