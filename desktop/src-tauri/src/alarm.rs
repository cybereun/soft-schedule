//! 일정 알림. 화면이 보내 준 목록을 들고 있다가 시각이 되면 Windows 알림을 띄운다.
//! 창을 트레이로 숨겨도, 절전에서 깨어나도 PC 시계를 보고 판단한다.

use serde::{Deserialize, Serialize};
use std::{fs, path::PathBuf, sync::Mutex, thread, time::{Duration, SystemTime, UNIX_EPOCH}};
use tauri::Manager;
use tauri_winrt_notification::{Duration as Stay, Sound, Toast};

#[derive(Clone, Deserialize, Serialize)]
pub struct Alarm {
    /// 울릴 시각과, 늦었을 때 더는 울리지 않을 시각 (1970년부터의 밀리초)
    at: u64,
    until: u64,
    date: String,
    title: String,
    body: String,
}

/// 화면이 처음 보내 주기 전에는 None
static LIST: Mutex<Option<Vec<Alarm>>> = Mutex::new(None);

fn now() -> u64 { SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0) }

/// 마지막으로 확인한 뒤에 때가 됐고 아직 늦지 않은 알림
fn due(list: &[Alarm], last: u64, now: u64) -> Vec<Alarm> {
    list.iter().filter(|a| a.at > last && a.at <= now && now < a.until).cloned().collect()
}

#[tauri::command]
pub fn set_alarms(list: Vec<Alarm>) {
    if let Ok(mut l) = LIST.lock() { *l = Some(list); }
}

/// 누르면 앱을 열고 그 날짜로 옮긴다.
fn toast(app: &tauri::AppHandle, title: &str, body: &str, date: Option<String>) -> Result<(), String> {
    let handle = app.clone();
    Toast::new(&app.config().identifier)
        .title(title)
        .text1(body)
        .sound(Some(Sound::Reminder))
        .duration(Stay::Long)
        .on_activated(move |_| {
            crate::show(&handle);
            if let (Some(w), Some(d)) = (handle.get_webview_window("main"), &date) {
                let _ = w.eval(format!("softGo({})", serde_json::json!(d)));
            }
            Ok(())
        })
        .show()
        .map_err(|e| e.to_string())
}

#[tauri::command(async)]
pub fn notify(app: tauri::AppHandle, title: String, body: String) -> Result<(), String> { toast(&app, &title, &body, None) }

/// 5초마다 확인한다. 확인한 시각을 남겨, 앱이 꺼진 사이 지난 알림도 일정이 끝나기 전이면 켤 때 알려 준다.
pub fn watch(app: tauri::AppHandle) {
    let file: Option<PathBuf> = app.path().app_local_data_dir().ok().map(|d| d.join("alarm-checked"));
    let mut last = file.as_ref().and_then(|f| fs::read_to_string(f).ok()).and_then(|s| s.trim().parse().ok()).unwrap_or_else(now).min(now());
    let write = move |t: u64| if let Some(f) = &file { let _ = fs::write(f, t.to_string()); };
    let mut saved = 0;
    thread::spawn(move || loop {
        thread::sleep(Duration::from_secs(5));
        let Some(list) = LIST.lock().ok().and_then(|l| l.clone()) else { continue };
        let t = now();
        let ring = due(&list, last, t);
        for a in &ring { let _ = toast(&app, &a.title, &a.body, Some(a.date.clone())); }
        // 전체 화면 앱이나 방해 금지 때문에 Windows가 팝업을 막아도, 떠 있는 카드에는 보이게 한다
        if let (false, Some(w)) = (ring.is_empty(), app.get_webview_window("main")) {
            let _ = w.eval(format!("softRing({})", serde_json::json!(ring)));
        }
        last = t;
        if !ring.is_empty() || t.abs_diff(saved) > 600_000 { write(t); saved = t; }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rings_once_and_not_too_late() {
        let a = Alarm { at: 100, until: 200, date: String::new(), title: String::new(), body: String::new() };
        let ring = |last, now| !due(&[a.clone()], last, now).is_empty();
        assert!(!ring(90, 99));  // 아직
        assert!(ring(90, 100));  // 정각
        assert!(!ring(100, 105)); // 이미 울림
        assert!(ring(50, 199));  // 꺼져 있다가 늦게 켬
        assert!(!ring(50, 200)); // 일정이 끝남
    }
}
