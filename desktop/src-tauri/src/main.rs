#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod update;

use tauri::Manager;
use winreg::{enums::HKEY_CURRENT_USER, RegKey};

/// 저장 위치를 물어 백업 파일을 쓴다. 취소하면 false.
#[tauri::command]
async fn save_backup(window: tauri::WebviewWindow, name: String, text: String) -> Result<bool, String> {
    let picked = rfd::AsyncFileDialog::new().set_parent(&window).set_file_name(name).add_filter("JSON", &["json"]).save_file().await;
    match picked {
        Some(file) => file.write(text.as_bytes()).await.map(|_| true).map_err(|e| e.to_string()),
        None => Ok(false),
    }
}

const RUN: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
/// 작업 관리자의 "시작 앱"에서 켜고 끈 상태. 첫 바이트가 홀수면 꺼진 것이다.
const APPROVED: &str = r"Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run";

/// PC 켤 때 자동 실행을 등록하거나 지우고, 실제로 켜져 있는지 돌려준다.
/// 값 이름은 제품 이름과 같아야 제거 프로그램이 함께 지운다.
#[tauri::command]
fn autostart(app: tauri::AppHandle, on: bool, by_user: bool) -> Result<bool, String> {
    let name = app.config().product_name.clone().unwrap_or_else(|| "Soft Schedule".into());
    let err = |e: std::io::Error| e.to_string();
    let hkcu = RegKey::predef(HKEY_CURRENT_USER);
    let (run, _) = hkcu.create_subkey(RUN).map_err(err)?;
    if !on {
        return match run.delete_value(&name) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(err(e)),
            _ => Ok(false),
        };
    }
    let exe = std::env::current_exe().map_err(err)?;
    run.set_value(&name, &format!("\"{}\"", exe.display())).map_err(err)?;
    if by_user {
        if let Ok((key, _)) = hkcu.create_subkey(APPROVED) {
            let _ = key.delete_value(&name);
        }
    }
    let blocked = hkcu.open_subkey(APPROVED).and_then(|k| k.get_raw_value(&name)).is_ok_and(|v| v.bytes.first().is_some_and(|b| b & 1 == 1));
    Ok(!blocked)
}

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| {
            if let Some(w) = app.get_webview_window("main") {
                let _ = w.unminimize();
                let _ = w.show();
                let _ = w.set_focus();
            }
        }))
        .invoke_handler(tauri::generate_handler![save_backup, autostart, update::update_check, update::update_install])
        .run(tauri::generate_context!())
        .expect("failed to start Soft Schedule");
}
