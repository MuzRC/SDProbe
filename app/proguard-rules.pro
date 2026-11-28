# Kekalkan kaedah JNI untuk enjin Rust
-keep class com.muz.sdprobe.core.nativebridge.NativeBridge {
    *;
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

# Kekalkan model kemaskini
-keep class com.muz.sdprobe.core.updater.** { *; }
