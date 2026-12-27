//! 백업 파일 저장. 손으로 고른 자리에 쓰거나, 정해 둔 폴더에 날짜별로 자동 저장한다.

use std::{fs, path::PathBuf};
use tauri::Manager;

/// 자동 백업은 이 기기의 것만 최근 14개(바뀐 날 기준)를 남긴다.
const KEEP: usize = 14;

/// 저장 위치를 물어 백업 파일을 쓴다. 취소하면 false.
#[tauri::command]
pub async fn save_backup(window: tauri::WebviewWindow, name: String, text: String) -> Result<bool, String> {
    let picked = rfd::AsyncFileDialog::new().set_parent(&window).set_file_name(name).add_filter("JSON", &["json"]).save_file().await;
    match picked {
        Some(file) => file.write(text.as_bytes()).await.map(|_| true).map_err(|e| e.to_string()),
        None => Ok(false),
    }
}

#[tauri::command]
pub async fn pick_folder(window: tauri::WebviewWindow) -> Option<String> {
    rfd::AsyncFileDialog::new().set_parent(&window).pick_folder().await.map(|f| f.path().to_string_lossy().into_owned())
}

/// `soft-schedule-auto-2026-12-27-ab12.json`이면 기기 이름표(`-ab12.json`)를 돌려준다.
fn tail(name: &str) -> Option<&str> {
    let rest = name.strip_prefix("soft-schedule-auto-")?;
    let (date, tail) = (rest.get(..10)?, rest.get(10..)?);
    let ok = date.bytes().enumerate().all(|(i, b)| if i == 4 || i == 7 { b == b'-' } else { b.is_ascii_digit() })
        && tail.strip_prefix('-')?.strip_suffix(".json")?.bytes().all(|b| b.is_ascii_alphanumeric());
    ok.then_some(tail)
}

/// 오늘 파일을 새로 쓰고 오래된 것을 지운다. 다 쓴 뒤에 이름을 바꿔, 쓰다가 꺼져도 있던 백업이 깨지지 않게 한다.
fn store(dir: PathBuf, name: &str, text: &str) -> Result<(), String> {
    let err = |e: std::io::Error| e.to_string();
    let mine = tail(name).ok_or("bad name")?;
    fs::create_dir_all(&dir).map_err(err)?;
    let part = dir.join(format!("{name}.part"));
    fs::write(&part, text).map_err(err)?;
    fs::rename(&part, dir.join(name)).map_err(err)?;
    let mut old: Vec<String> = fs::read_dir(&dir).map_err(err)?.flatten().filter_map(|f| f.file_name().into_string().ok()).filter(|n| tail(n) == Some(mine)).collect();
    old.sort_unstable_by(|a, b| b.cmp(a));
    for n in old.iter().skip(KEEP) { let _ = fs::remove_file(dir.join(n)); }
    Ok(())
}

/// 폴더를 고르지 않았으면 내 문서의 "Soft Schedule 백업"에 저장한다.
#[tauri::command(async)]
pub fn auto_backup(app: tauri::AppHandle, dir: String, name: String, text: String) -> Result<(), String> {
    let dir = if dir.is_empty() { app.path().document_dir().map_err(|e| e.to_string())?.join("Soft Schedule 백업") } else { dir.into() };
    store(dir, &name, &text)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keeps_recent_files_of_this_device_only() {
        let dir = std::env::temp_dir().join("soft-schedule-backup-test");
        let _ = fs::remove_dir_all(&dir);
        for d in 1..=20 { store(dir.clone(), &format!("soft-schedule-auto-2026-12-{d:02}-ab12.json"), "x").unwrap(); }
        for n in ["soft-schedule-auto-2020-01-01-zz99.json", "soft-schedule-2026-12-01.json", "사진.jpg"] { fs::write(dir.join(n), "x").unwrap(); }
        store(dir.clone(), "soft-schedule-auto-2026-12-20-ab12.json", "새 내용").unwrap();
        let mut left: Vec<String> = fs::read_dir(&dir).unwrap().flatten().map(|f| f.file_name().into_string().unwrap()).collect();
        left.sort();
        assert_eq!(left.len(), KEEP + 3);
        assert!(left.contains(&"soft-schedule-auto-2026-12-07-ab12.json".into()) && !left.contains(&"soft-schedule-auto-2026-12-06-ab12.json".into()));
        assert_eq!(fs::read_to_string(dir.join("soft-schedule-auto-2026-12-20-ab12.json")).unwrap(), "새 내용");
        assert!(store(dir.clone(), r"..\evil.json", "x").is_err());
        fs::remove_dir_all(dir).unwrap();
    }
}
