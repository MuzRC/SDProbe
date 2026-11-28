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

# Kekalkan Shizuku API, Sui, Binder Server AIDL & UserService (wajib untuk release build)
-keep class rikka.shizuku.** { *; }
-keep class rikka.sui.** { *; }
-keep class dev.rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class com.muz.sdprobe.core.storage.IShizukuShellService { *; }
-keep class com.muz.sdprobe.core.storage.IShizukuShellService$** { *; }
-keep class com.muz.sdprobe.core.storage.ShizukuShellService {
    public <init>(...);
    *;
}
-dontwarn rikka.shizuku.**
-dontwarn rikka.sui.**
-dontwarn dev.rikka.shizuku.**
-dontwarn moe.shizuku.**

# Kekalkan model kemaskini & servis latar belakang
-keep class com.muz.sdprobe.core.updater.** { *; }
-keep class com.muz.sdprobe.feature.test.TestForegroundService { *; }
-keep class com.muz.sdprobe.feature.format.WipeForegroundService { *; }
