use crate::cancel;
use jni::objects::{JObject, JValue};
use jni::JNIEnv;
use std::fs::File;
use std::mem::ManuallyDrop;
use std::os::unix::fs::FileExt;
use std::os::unix::io::FromRawFd;
use std::time::{Duration, Instant};

const ZERO_CHUNK_SIZE: usize = 1024 * 1024; // 1 MiB blok sifar (0x00)
const PROGRESS_INTERVAL: Duration = Duration::from_millis(200);

fn escape_json(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '"' => out.push_str("\\\""),
            '\n' => out.push(' '),
            '\r' => out.push(' '),
            c => out.push(c),
        }
    }
    out
}

fn push_progress(env: &mut JNIEnv, callback: &JObject, done: u64, total: u64, speed_mbps: f64) {
    if callback.is_null() {
        return;
    }
    let _ = env.call_method(
        callback,
        "onProgress",
        "(JJD)V",
        &[
            JValue::Long(done as i64),
            JValue::Long(total as i64),
            JValue::Double(speed_mbps),
        ],
    );
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
}

/// Menulis bait kosong (0x00) sehingga `target_bytes` atau sehingga storan penuh (`ENOSPC`)
/// diikuti dengan `fsync()` untuk menimpa sisa blok data lama secara fizikal.
/// Meminjam `fd` melalui ManuallyDrop supaya tiada isu double-close.
pub fn zero_fill_file(
    env: &mut JNIEnv,
    fd: i32,
    target_bytes: u64,
    callback: &JObject,
) -> String {
    if fd < 0 || target_bytes == 0 {
        return r#"{"bytesWritten":0,"hitEnospc":false,"cancelled":false,"avgSpeedMbps":0.0,"error":"FD atau saiz sasaran tidak sah"}"#.to_string();
    }

    let file = ManuallyDrop::new(unsafe { File::from_raw_fd(fd) });
    let zero_buf = vec![0u8; ZERO_CHUNK_SIZE];

    let mut offset: u64 = 0;
    let mut hit_enospc = false;
    let mut cancelled = false;
    let mut error_msg = String::new();

    let start_time = Instant::now();
    let mut last_tick = start_time;

    while offset < target_bytes {
        if cancel::is_cancelled() {
            cancelled = true;
            break;
        }

        let to_write = (target_bytes - offset).min(ZERO_CHUNK_SIZE as u64) as usize;
        let mut written_chunk = 0usize;

        while written_chunk < to_write {
            match file.write_at(&zero_buf[written_chunk..to_write], offset + written_chunk as u64) {
                Ok(0) => {
                    hit_enospc = true;
                    break;
                }
                Ok(n) => written_chunk += n,
                Err(e) => {
                    if e.raw_os_error() == Some(libc::ENOSPC) {
                        hit_enospc = true;
                    } else {
                        error_msg = format!("Ralat zero-fill pada offset {}: {}", offset, e);
                    }
                    break;
                }
            }
        }

        offset += written_chunk as u64;

        if hit_enospc || !error_msg.is_empty() {
            break;
        }

        let now = Instant::now();
        if now.duration_since(last_tick) >= PROGRESS_INTERVAL {
            let elapsed = now.duration_since(start_time).as_secs_f64().max(0.001);
            let mbps = (offset as f64 / (1024.0 * 1024.0)) / elapsed;
            push_progress(env, callback, offset, target_bytes, mbps);
            last_tick = now;
        }
    }

    // Paksa masuk ke cip memori fizikal sebelum fail sementara dipadam
    if offset > 0 && !cancelled {
        if let Err(e) = file.sync_all() {
            if e.raw_os_error() == Some(libc::ENOSPC) {
                hit_enospc = true;
            } else if error_msg.is_empty() {
                error_msg = format!("Ralat fsync zero-fill: {}", e);
            }
        }
    }

    let total_secs = start_time.elapsed().as_secs_f64().max(0.001);
    let avg_mbps = (offset as f64 / (1024.0 * 1024.0)) / total_secs;
    push_progress(env, callback, offset, target_bytes, avg_mbps);

    format!(
        r#"{{"bytesWritten":{},"hitEnospc":{},"cancelled":{},"avgSpeedMbps":{:.2},"error":"{}"}}"#,
        offset,
        hit_enospc,
        cancelled,
        avg_mbps,
        escape_json(&error_msg)
    )
}
