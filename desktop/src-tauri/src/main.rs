#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod alarm;
mod backup;
mod cloud;
mod update;

use tauri::{
    menu::{Menu, MenuItem},
    tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
    Manager, WindowEvent,
};
use winreg::{enums::HKEY_CURRENT_USER, RegKey};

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

pub fn show(app: &tauri::AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
    }
}

/// 트레이 아이콘. 누르면 카드를 보이거나 숨기고, 오른쪽 클릭하면 메뉴가 나온다.
fn tray(app: &tauri::App) -> tauri::Result<()> {
    let menu = Menu::with_items(app, &[&MenuItem::with_id(app, "open", "열기", true, None::<&str>)?, &MenuItem::with_id(app, "quit", "종료", true, None::<&str>)?])?;
    let mut icon = TrayIconBuilder::new()
        .tooltip("Soft Schedule")
        .menu(&menu)
        .show_menu_on_left_click(false)
        .on_menu_event(|app, e| if e.id.as_ref() == "quit" { app.exit(0) } else { show(app) })
        .on_tray_icon_event(|icon, e| {
            let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = e else { return };
            let app = icon.app_handle();
            match app.get_webview_window("main") {
                Some(w) if w.is_visible().unwrap_or(false) && !w.is_minimized().unwrap_or(false) => { let _ = w.hide(); }
                _ => show(app),
            }
        });
    if let Some(i) = app.default_window_icon() { icon = icon.icon(i.clone()); }
    icon.build(app)?;
    Ok(())
}

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| show(app)))
        .setup(|app| {
            tray(app)?;
            alarm::watch(app.handle().clone());
            Ok(())
        })
        // 닫아도 끝내지 않고 트레이에 남아 알림을 보낸다. 끝내기는 트레이 메뉴에 있다.
        .on_window_event(|w, e| if let WindowEvent::CloseRequested { api, .. } = e {
            api.prevent_close();
            let _ = w.hide();
        })
        .invoke_handler(tauri::generate_handler![
            backup::save_backup, backup::pick_folder, backup::auto_backup,
            alarm::set_alarms, alarm::notify,
            cloud::cloud_base, cloud::cloud_login, cloud::cloud_logout, cloud::cloud_token,
            autostart, update::update_check, update::update_install
        ])
        .run(tauri::generate_context!())
        .expect("failed to start Soft Schedule");
}
