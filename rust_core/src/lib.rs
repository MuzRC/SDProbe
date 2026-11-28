mod benchmark;
mod cancel;
mod verify;

use jni::objects::{JClass, JObject};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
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

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeWriteVerifyFile(
    mut env: JNIEnv,
    _class: JClass,
    fd: jint,
    file_index: jint,
    target_bytes: jlong,
    session_seed: jlong,
    callback: JObject,
) -> jstring {
    let json = verify::write_verify_file(
        &mut env,
        fd as i32,
        file_index as u32,
        target_bytes.max(0) as u64,
        session_seed as u64,
        &callback,
    );
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeVerifyFile(
    mut env: JNIEnv,
    _class: JClass,
    fd: jint,
    file_index: jint,
    expected_bytes: jlong,
    session_seed: jlong,
    callback: JObject,
) -> jstring {
    let json = verify::verify_file(
        &mut env,
        fd as i32,
        file_index as u32,
        expected_bytes.max(0) as u64,
        session_seed as u64,
        &callback,
    );
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_muz_sdprobe_core_nativebridge_NativeBridge_nativeRunSpeedBenchmark(
    mut env: JNIEnv,
    _class: JClass,
    fd: jint,
    test_bytes: jlong,
    callback: JObject,
) -> jstring {
    let json = benchmark::run_speed_benchmark(
        &mut env,
        fd as i32,
        test_bytes.max(0) as u64,
        &callback,
    );
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
