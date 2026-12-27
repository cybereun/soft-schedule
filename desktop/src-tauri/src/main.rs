#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use tauri::Manager;

/// 저장 위치를 물어 백업 파일을 쓴다. 취소하면 false.
#[tauri::command]
async fn save_backup(name: String, text: String) -> Result<bool, String> {
    let picked = rfd::AsyncFileDialog::new().set_file_name(name).add_filter("JSON", &["json"]).save_file().await;
    match picked {
        Some(file) => file.write(text.as_bytes()).await.map(|_| true).map_err(|e| e.to_string()),
        None => Ok(false),
    }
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
        .invoke_handler(tauri::generate_handler![save_backup])
        .run(tauri::generate_context!())
        .expect("failed to start Soft Schedule");
}
