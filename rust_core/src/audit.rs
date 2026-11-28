use crate::cancel;
use rayon::prelude::*;
use std::fs::File;
use std::mem::ManuallyDrop;
use std::os::unix::fs::FileExt;
use std::os::unix::io::FromRawFd;
use std::path::Path;

const QUICK_SAMPLE_BYTES: usize = 64 * 1024; // 64 KiB awal + 64 KiB akhir
const FULL_STREAM_BUF: usize = 256 * 1024; // 256 KiB penampan strim

fn escape_json(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '"' => out.push_str("\\\""),
            '\n' => out.push(' '),
            '\r' => out.push(' '),
            '\t' => out.push(' '),
            c => out.push(c),
        }
    }
    out
}

fn read_exact_at_best(file: &File, offset: u64, buf: &mut [u8]) -> Result<usize, std::io::Error> {
    let mut done = 0usize;
    while done < buf.len() {
        match file.read_at(&mut buf[done..], offset + done as u64) {
            Ok(0) => break,
            Ok(n) => done += n,
            Err(e) => return Err(e),
        }
    }
    Ok(done)
}

fn compute_blake3_file(file: &File, file_size: u64, quick_only: bool) -> Result<Option<String>, String> {
    if cancel::is_cancelled() {
        return Ok(None);
    }

    let mut hasher = blake3::Hasher::new();

    if quick_only && file_size > (QUICK_SAMPLE_BYTES as u64 * 2) {
        hasher.update(&file_size.to_le_bytes());

        let mut head = vec![0u8; QUICK_SAMPLE_BYTES];
        let n_head = read_exact_at_best(file, 0, &mut head).map_err(|e| e.to_string())?;
        hasher.update(&head[..n_head]);

        if cancel::is_cancelled() {
            return Ok(None);
        }

        let tail_offset = file_size - QUICK_SAMPLE_BYTES as u64;
        let mut tail = vec![0u8; QUICK_SAMPLE_BYTES];
        let n_tail = read_exact_at_best(file, tail_offset, &mut tail).map_err(|e| e.to_string())?;
        hasher.update(&tail[..n_tail]);

        return Ok(Some(hasher.finalize().to_hex().to_string()));
    }

    let mut buf = vec![0u8; FULL_STREAM_BUF];
    let mut offset: u64 = 0;

    while offset < file_size {
        if cancel::is_cancelled() {
            return Ok(None);
        }
        let to_read = (file_size - offset).min(FULL_STREAM_BUF as u64) as usize;
        let n = read_exact_at_best(file, offset, &mut buf[..to_read]).map_err(|e| e.to_string())?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
        offset += n as u64;
    }

    Ok(Some(hasher.finalize().to_hex().to_string()))
}

/// Mengira hash BLAKE3 (quick atau penuh) daripada File Descriptor (SAF atau Direct).
/// Meminjam FD menggunakan ManuallyDrop supaya tiada isu double-close.
pub fn hash_fd_blake3(fd: i32, file_size: u64, quick_only: bool) -> String {
    if fd < 0 {
        return r#"{"hash":"","cancelled":false,"error":"FD tidak sah"}"#.to_string();
    }
    let file = ManuallyDrop::new(unsafe { File::from_raw_fd(fd) });
    match compute_blake3_file(&file, file_size, quick_only) {
        Ok(Some(hex)) => format!(r#"{{"hash":"{}","cancelled":false,"error":""}}"#, hex),
        Ok(None) => r#"{"hash":"","cancelled":true,"error":""}"#.to_string(),
        Err(e) => format!(
            r#"{{"hash":"","cancelled":false,"error":"{}"}}"#,
            escape_json(&e)
        ),
    }
}

/// Mengira hash BLAKE3 secara selari (multi-thread Rayon) untuk kelompok laluan Direct I/O.
/// Memulangkan tatasusunan JSON ["hex", ...] mengikut urutan indeks asal.
pub fn batch_hash_paths_blake3(paths: &[String], quick_only: bool) -> String {
    let hashes: Vec<String> = paths
        .par_iter()
        .map(|path| {
            if cancel::is_cancelled() || path.is_empty() {
                return String::new();
            }
            let file = match File::open(path) {
                Ok(f) => f,
                Err(_) => return String::new(),
            };
            let size = match file.metadata() {
                Ok(m) => m.len(),
                Err(_) => return String::new(),
            };
            match compute_blake3_file(&file, size, quick_only) {
                Ok(Some(hex)) => hex,
                _ => String::new(),
            }
        })
        .collect();

    let mut json = String::with_capacity(hashes.len() * 68 + 4);
    json.push('[');
    for (i, h) in hashes.iter().enumerate() {
        if i > 0 {
            json.push(',');
        }
        json.push('"');
        json.push_str(&escape_json(h));
        json.push('"');
    }
    json.push(']');
    json
}

fn contains_subslice(haystack: &[u8], needle: &[u8]) -> bool {
    if needle.is_empty() || haystack.len() < needle.len() {
        return false;
    }
    haystack.windows(needle.len()).any(|w| w == needle)
}

/// Menyemak struktur fail media sebenar (magic bytes + trailer / atom ISO BMFF),
/// bukan sekadar melihat sambungan nama fail.
fn inspect_media_file(file: &File, file_size: u64, ext_lower: &str) -> (bool, String) {
    if file_size == 0 {
        return (true, "Fail media kosong (0-byte)".to_string());
    }

    let head_len = file_size.min(1024) as usize;
    let mut head = vec![0u8; head_len];
    let n_head = match read_exact_at_best(file, 0, &mut head) {
        Ok(n) => n,
        Err(e) => return (true, format!("Gagal membaca header: {}", e)),
    };
    let head = &head[..n_head];

    if n_head >= 16 && head.iter().all(|&b| b == 0x00 || b == 0xFF) {
        return (true, "Header fail dipenuhi data kosong (tanda bad block/fake SD)".to_string());
    }

    match ext_lower {
        "jpg" | "jpeg" => inspect_jpeg(file, file_size, head),
        "png" => inspect_png(file, file_size, head),
        "webp" => inspect_webp(file_size, head),
        "gif" => inspect_gif(file, file_size, head),
        "mp4" | "mov" | "m4v" | "3gp" => inspect_isobmff(file, file_size, head),
        "mkv" | "webm" => inspect_mkv(file_size, head),
        "pdf" => inspect_pdf(file, file_size, head),
        _ => (false, String::new()),
    }
}

fn inspect_jpeg(file: &File, file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 128 || head.len() < 3 {
        return (true, "Saiz fail JPEG terlalu kecil / terpotong".to_string());
    }
    if !(head[0] == 0xFF && head[1] == 0xD8 && head[2] == 0xFF) {
        return (true, "Header JPEG tidak sah (bukan SOI FF D8 FF)".to_string());
    }

    let tail_len = file_size.min(4096) as usize;
    let tail_off = file_size - tail_len as u64;
    let mut tail = vec![0u8; tail_len];
    let n_tail = match read_exact_at_best(file, tail_off, &mut tail) {
        Ok(n) => n,
        Err(e) => return (true, format!("Gagal membaca penghujung JPEG: {}", e)),
    };
    let tail = &tail[..n_tail];

    // Terima penamat rasmi EOI (FF D9) atau Motion Photo (mengandungi atom MP4/XMP di ekor)
    let has_eoi = contains_subslice(tail, &[0xFF, 0xD9]);
    let is_motion_photo = contains_subslice(tail, b"moov")
        || contains_subslice(tail, b"ftyp")
        || contains_subslice(tail, b"MotionPhoto");

    if !has_eoi && !is_motion_photo {
        return (true, "Penamat JPEG (EOI FF D9) hilang — gambar mungkin terpotong".to_string());
    }
    (false, String::new())
}

fn inspect_png(file: &File, file_size: u64, head: &[u8]) -> (bool, String) {
    const PNG_SIG: [u8; 8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];
    if file_size < 45 || head.len() < 8 || head[..8] != PNG_SIG {
        return (true, "Header PNG tidak sah (signature rosak)".to_string());
    }

    let tail_len = file_size.min(256) as usize;
    let tail_off = file_size - tail_len as u64;
    let mut tail = vec![0u8; tail_len];
    let n_tail = match read_exact_at_best(file, tail_off, &mut tail) {
        Ok(n) => n,
        Err(e) => return (true, format!("Gagal membaca penghujung PNG: {}", e)),
    };
    if !contains_subslice(&tail[..n_tail], b"IEND") {
        return (true, "Blok penamat PNG (IEND) hilang — fail terpotong".to_string());
    }
    (false, String::new())
}

fn inspect_webp(file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 20 || head.len() < 12 {
        return (true, "Saiz fail WEBP terlalu kecil".to_string());
    }
    if &head[0..4] != b"RIFF" || &head[8..12] != b"WEBP" {
        return (true, "Header RIFF/WEBP tidak sah".to_string());
    }
    let declared_size = u32::from_le_bytes([head[4], head[5], head[6], head[7]]) as u64 + 8;
    if declared_size > file_size + 16 {
        return (true, "Saiz fail WEBP lebih pendek daripada header RIFF (terpotong)".to_string());
    }
    (false, String::new())
}

fn inspect_gif(file: &File, file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 20 || head.len() < 6 {
        return (true, "Saiz fail GIF terlalu kecil".to_string());
    }
    if &head[0..6] != b"GIF87a" && &head[0..6] != b"GIF89a" {
        return (true, "Header GIF tidak sah".to_string());
    }
    let tail_len = file_size.min(32) as usize;
    let mut tail = vec![0u8; tail_len];
    if let Ok(n) = read_exact_at_best(file, file_size - tail_len as u64, &mut tail) {
        if !tail[..n].contains(&0x3B) {
            return (true, "Penamat GIF (0x3B) hilang — fail terpotong".to_string());
        }
    }
    (false, String::new())
}

/// Berjalan merentasi kotak aras-atas ISO BMFF (MP4/MOV/M4V/3GP) dengan sangat pantas
/// untuk mengesahkan kewujudan header `ftyp` dan indeks video `moov`.
fn inspect_isobmff(file: &File, file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 24 || head.len() < 12 {
        return (true, "Fail video terlalu kecil / kosong".to_string());
    }

    let mut offset: u64 = 0;
    let mut has_ftyp = false;
    let mut has_moov = false;
    let mut box_hdr = [0u8; 16];

    for _ in 0..512 {
        if offset >= file_size || cancel::is_cancelled() {
            break;
        }
        let rem = file_size - offset;
        if rem < 8 {
            return (true, "Sisa bait di hujung kotak MP4 tidak lengkap".to_string());
        }

        let to_read = rem.min(16) as usize;
        let n = match read_exact_at_best(file, offset, &mut box_hdr[..to_read]) {
            Ok(n) if n >= 8 => n,
            _ => return (true, "Gagal membaca kotak atom MP4".to_string()),
        };

        let size32 = u32::from_be_bytes([box_hdr[0], box_hdr[1], box_hdr[2], box_hdr[3]]) as u64;
        let btype = &box_hdr[4..8];

        // Jenis kotak mesti aksara ASCII boleh cetak (atau 0xA9 hak cipta)
        if !btype.iter().all(|&b| (0x20..=0x7E).contains(&b) || b == 0xA9) {
            return (true, "Struktur kotak atom MP4 rosak (box type tidak sah)".to_string());
        }

        let box_size = if size32 == 1 {
            if n < 16 {
                return (true, "Kotak 64-bit MP4 terpotong".to_string());
            }
            u64::from_be_bytes([
                box_hdr[8],
                box_hdr[9],
                box_hdr[10],
                box_hdr[11],
                box_hdr[12],
                box_hdr[13],
                box_hdr[14],
                box_hdr[15],
            ])
        } else if size32 == 0 {
            file_size - offset
        } else {
            size32
        };

        if box_size < 8 || offset.saturating_add(box_size) > file_size {
            return (true, "Kotak atom MP4 terpotong (saiz kotak melebihi fail)".to_string());
        }

        if btype == b"ftyp" {
            has_ftyp = true;
        } else if btype == b"moov" {
            has_moov = true;
        }

        if has_ftyp && has_moov {
            return (false, String::new());
        }

        offset = offset.saturating_add(box_size);
    }

    if !has_ftyp {
        return (true, "Header ftyp MP4 tidak ditemui".to_string());
    }
    if !has_moov {
        return (true, "Atom moov MP4 hilang — video tidak siap dirakam atau korup".to_string());
    }
    (false, String::new())
}

fn inspect_mkv(file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 64 || head.len() < 4 {
        return (true, "Fail MKV/WEBM terlalu kecil".to_string());
    }
    if head[0..4] != [0x1A, 0x45, 0xDF, 0xA3] {
        return (true, "Header EBML MKV/WEBM tidak sah".to_string());
    }
    (false, String::new())
}

fn inspect_pdf(file: &File, file_size: u64, head: &[u8]) -> (bool, String) {
    if file_size < 32 || !contains_subslice(head, b"%PDF-") {
        return (true, "Header %PDF- tidak ditemui".to_string());
    }
    let tail_len = file_size.min(1024) as usize;
    let mut tail = vec![0u8; tail_len];
    if let Ok(n) = read_exact_at_best(file, file_size - tail_len as u64, &mut tail) {
        if !contains_subslice(&tail[..n], b"%%EOF") {
            return (true, "Penamat PDF (%%EOF) hilang — dokumen terpotong".to_string());
        }
    }
    (false, String::new())
}

pub fn inspect_media_fd(fd: i32, file_size: u64, ext: &str) -> String {
    if fd < 0 {
        return r#"{"corrupt":false,"reason":""}"#.to_string();
    }
    let file = ManuallyDrop::new(unsafe { File::from_raw_fd(fd) });
    let ext_lower = ext.trim().trim_start_matches('.').to_lowercase();
    let (corrupt, reason) = inspect_media_file(&file, file_size, &ext_lower);
    format!(
        r#"{{"corrupt":{},"reason":"{}"}}"#,
        corrupt,
        escape_json(&reason)
    )
}

/// Menyemak kelompok fail media secara selari (Rayon) bagi mod Direct I/O.
/// Memulangkan tatasusunan JSON ["", "sebab rosak", ...] mengikut indeks asal (kosong = sihat).
pub fn batch_inspect_media_paths(paths: &[String]) -> String {
    let reasons: Vec<String> = paths
        .par_iter()
        .map(|path| {
            if cancel::is_cancelled() || path.is_empty() {
                return String::new();
            }
            let ext_lower = Path::new(path)
                .extension()
                .and_then(|e| e.to_str())
                .unwrap_or("")
                .to_lowercase();
            let file = match File::open(path) {
                Ok(f) => f,
                Err(_) => return String::new(),
            };
            let size = match file.metadata() {
                Ok(m) => m.len(),
                Err(_) => return String::new(),
            };
            let (corrupt, reason) = inspect_media_file(&file, size, &ext_lower);
            if corrupt {
                reason
            } else {
                String::new()
            }
        })
        .collect();

    let mut json = String::with_capacity(reasons.len() * 32 + 4);
    json.push('[');
    for (i, r) in reasons.iter().enumerate() {
        if i > 0 {
            json.push(',');
        }
        json.push('"');
        json.push_str(&escape_json(r));
        json.push('"');
    }
    json.push(']');
    json
}
