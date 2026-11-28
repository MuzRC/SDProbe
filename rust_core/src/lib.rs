mod cancel;

use jni::objects::JClass;
use jni::sys::{jboolean, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeEngineInfo(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let arch = std::env::consts::ARCH;
    let info = format!("Rust Core v{} ({}, 16KB-ready)", env!("CARGO_PKG_VERSION"), arch);
    match env.new_string(info) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeRequestCancel(
    _env: JNIEnv,
    _class: JClass,
) {
    cancel::request_cancel();
}

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeResetCancel(
    _env: JNIEnv,
    _class: JClass,
) {
    cancel::reset_cancel();
}

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeIsCancelled(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    if cancel::is_cancelled() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
