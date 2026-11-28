# Kekalkan kaedah JNI untuk enjin Rust
-keep class com.muz.sdprobe.core.nativebridge.NativeBridge {
    *;
}

# Kekalkan kelas Shizuku API & Binder
-keep class rikka.shizuku.** { *; }
-keep class dev.rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn dev.rikka.shizuku.**

# Kekalkan model kemaskini
-keep class com.muz.sdprobe.core.updater.** { *; }
