//! 구글 로그인. 브라우저에서 허락을 받고 이 PC로 돌아온 코드를 토큰으로 바꾼다 (OAuth 2.0 + PKCE).
//! 오래 쓰는 토큰은 Windows 자격 증명 관리자에만 두고, 화면에는 한 시간짜리 토큰만 넘긴다.
//! 일정을 읽고 쓰는 일은 화면(index.html)이 한다.

use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
use sha2::{Digest, Sha256};
use std::{
    io::{Read, Write}, net::{TcpListener, TcpStream}, os::windows::process::CommandExt, process::{Command, Stdio},
    sync::{atomic::{AtomicU32, Ordering}, Mutex}, thread::sleep, time::{Duration, Instant},
};

/// 구글 콘솔에서 받은 "데스크톱 앱" 클라이언트. build.ps1이 desktop/google.json에서 읽어 넣는다.
const ID: Option<&str> = option_env!("GOOGLE_CLIENT_ID");
const SECRET: Option<&str> = option_env!("GOOGLE_CLIENT_SECRET");
/// 시험할 때만 넣는 가짜 구글 주소
const FAKE: Option<&str> = option_env!("SOFT_SCHEDULE_CLOUD");
/// 드라이브의 앱 전용 공간과 내 캘린더의 일정
const SCOPE: &str = "https://www.googleapis.com/auth/drive.appdata https://www.googleapis.com/auth/calendar.events.owned";

/// 아직 쓸 수 있는 짧은 토큰과 끝나는 때
static ACCESS: Mutex<Option<(String, Instant)>> = Mutex::new(None);
/// 로그인을 새로 시작하면 앞서 기다리던 것은 그만둔다
static TURN: AtomicU32 = AtomicU32::new(0);

fn url(real: &str, fake: &str) -> String { FAKE.map(|f| format!("{f}{fake}")).unwrap_or_else(|| real.into()) }

fn store(app: &tauri::AppHandle) -> Result<keyring::Entry, String> { keyring::Entry::new(&app.config().identifier, "google").map_err(|e| e.to_string()) }

fn enc(s: &str) -> String {
    s.bytes().map(|b| if b.is_ascii_alphanumeric() || b"-._~".contains(&b) { (b as char).to_string() } else { format!("%{b:02X}") }).collect()
}

fn dec(s: &str) -> String {
    let (b, mut out, mut i) = (s.as_bytes(), Vec::new(), 0);
    while i < b.len() {
        let hex = (b[i] == b'%').then(|| b.get(i + 1..i + 3)).flatten().and_then(|h| std::str::from_utf8(h).ok()).and_then(|h| u8::from_str_radix(h, 16).ok());
        match hex { Some(v) => { out.push(v); i += 3 } None => { out.push(b[i]); i += 1 } }
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn random() -> Result<String, String> {
    let mut b = [0u8; 32];
    getrandom::fill(&mut b).map_err(|e| e.to_string())?;
    Ok(URL_SAFE_NO_PAD.encode(b))
}

/// 토큰 주소에 보낸다. 비밀 값이 작업 관리자에 보이지 않게 명령줄 대신 표준 입력으로 넘긴다.
fn post(form: &[(&str, &str)]) -> Result<serde_json::Value, String> {
    let mut all = vec![("client_id", ID.unwrap_or("test"))];
    if let Some(s) = SECRET { all.push(("client_secret", s)); }
    all.extend_from_slice(form);
    let body = all.iter().map(|(k, v)| format!("{k}={}", enc(v))).collect::<Vec<_>>().join("&");
    let exe = format!(r"{}\System32\curl.exe", std::env::var("SystemRoot").unwrap_or_else(|_| r"C:\Windows".into()));
    let mut c = Command::new(exe).args(["-sS", "--connect-timeout", "15", "--max-time", "30", "--data-binary", "@-", &url("https://oauth2.googleapis.com/token", "/token")])
        .creation_flags(0x0800_0000).stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::null()).spawn().map_err(|e| e.to_string())?;
    c.stdin.take().ok_or("no stdin")?.write_all(body.as_bytes()).map_err(|e| e.to_string())?;
    let out = c.wait_with_output().map_err(|e| e.to_string())?;
    if !out.status.success() { return Err("offline".into()); }
    let json: serde_json::Value = serde_json::from_slice(&out.stdout).map_err(|_| "bad answer")?;
    match json["error"].as_str() { Some(e) => Err(e.into()), None => Ok(json) }
}

fn remember(json: &serde_json::Value) -> Result<String, String> {
    let token = json["access_token"].as_str().ok_or("no token")?.to_string();
    let left = json["expires_in"].as_u64().unwrap_or(3600).saturating_sub(120);
    if let Ok(mut a) = ACCESS.lock() { *a = Some((token.clone(), Instant::now() + Duration::from_secs(left))); }
    Ok(token)
}

/// 드라이브 주소. 구글 등록 정보 없이 만든 앱이면 비어 있고, 화면은 동기화 항목을 숨긴다.
#[tauri::command]
pub fn cloud_base() -> String { if ID.is_some() || FAKE.is_some() { url("https://www.googleapis.com", "") } else { String::new() } }

#[tauri::command(async)]
pub fn cloud_token(app: tauri::AppHandle, fresh: bool) -> Result<String, String> {
    if let (false, Ok(Some((t, end)))) = (fresh, ACCESS.lock().map(|a| a.clone())) {
        if Instant::now() < end { return Ok(t); }
    }
    let refresh = store(&app)?.get_password().map_err(|e| if matches!(e, keyring::Error::NoEntry) { "login".into() } else { e.to_string() })?;
    let json = post(&[("grant_type", "refresh_token"), ("refresh_token", &refresh)]).map_err(|e| if e == "invalid_grant" { "login".into() } else { e })?;
    remember(&json)
}

/// 이 PC에서만 잊는다. 구글에 취소를 알리면 휴대폰의 연결까지 함께 끊긴다.
#[tauri::command(async)]
pub fn cloud_logout(app: tauri::AppHandle) -> Result<(), String> {
    TURN.fetch_add(1, Ordering::SeqCst);
    if let Ok(mut a) = ACCESS.lock() { *a = None; }
    match store(&app)?.delete_credential() { Ok(()) | Err(keyring::Error::NoEntry) => Ok(()), Err(e) => Err(e.to_string()) }
}

#[tauri::command(async)]
pub fn cloud_login(app: tauri::AppHandle) -> Result<(), String> {
    let turn = TURN.fetch_add(1, Ordering::SeqCst) + 1;
    let server = TcpListener::bind("127.0.0.1:0").map_err(|e| e.to_string())?;
    server.set_nonblocking(true).map_err(|e| e.to_string())?;
    let back = format!("http://127.0.0.1:{}", server.local_addr().map_err(|e| e.to_string())?.port());
    let (verifier, state) = (random()?, random()?);
    let challenge = URL_SAFE_NO_PAD.encode(Sha256::digest(&verifier));
    let page = format!(
        "{}?client_id={}&redirect_uri={}&response_type=code&scope={}&code_challenge={challenge}&code_challenge_method=S256&state={state}&access_type=offline&prompt=consent",
        url("https://accounts.google.com/o/oauth2/v2/auth", "/auth"), enc(ID.unwrap_or("test")), enc(&back), enc(SCOPE));
    Command::new("rundll32").args(["url.dll,FileProtocolHandler", &page]).spawn().map_err(|e| e.to_string())?;
    let code = wait(&server, &state, turn)?;
    let json = post(&[("grant_type", "authorization_code"), ("code", &code), ("code_verifier", &verifier), ("redirect_uri", &back)])?;
    // 로그인 화면에서 일부만 허락할 수 있다
    let given: Vec<_> = json["scope"].as_str().unwrap_or(SCOPE).split(' ').collect();
    if !SCOPE.split(' ').all(|s| given.contains(&s)) { return Err("scope".into()); }
    store(&app)?.set_password(json["refresh_token"].as_str().ok_or("no refresh token")?).map_err(|e| e.to_string())?;
    remember(&json)?;
    crate::show(&app);
    Ok(())
}

/// 브라우저가 돌아올 때까지 5분 기다린다. 내가 만든 state가 아닌 요청은 무시한다.
fn wait(server: &TcpListener, state: &str, turn: u32) -> Result<String, String> {
    let end = Instant::now() + Duration::from_secs(300);
    while Instant::now() < end {
        if TURN.load(Ordering::SeqCst) != turn { return Err("cancel".into()); }
        match server.accept() {
            Ok((s, _)) => if let Some(answer) = answer(s, state) { return answer },
            Err(_) => sleep(Duration::from_millis(150)),
        }
    }
    Err("cancel".into())
}

fn answer(mut s: TcpStream, state: &str) -> Option<Result<String, String>> {
    let _ = s.set_nonblocking(false);
    let _ = s.set_read_timeout(Some(Duration::from_secs(3)));
    let (mut buf, mut n) = ([0u8; 8192], 0);
    while n < buf.len() && !buf[..n].windows(4).any(|w| w == b"\r\n\r\n") {
        match s.read(&mut buf[n..]) { Ok(k) if k > 0 => n += k, _ => break }
    }
    let result = parse(&String::from_utf8_lossy(&buf[..n]), state);
    let (status, text) = match &result {
        Some(Ok(_)) => ("200 OK", "연결했어요. 이 창을 닫고 Soft Schedule로 돌아가세요."),
        Some(Err(_)) => ("200 OK", "연결을 취소했어요. 이 창을 닫아도 됩니다."),
        None => ("404 Not Found", ""),
    };
    let html = format!("<!DOCTYPE html><meta charset=utf-8><title>Soft Schedule</title><body style=\"display:grid;place-items:center;height:90vh;margin:0;background:#e4e7ec;color:#474c57;font:500 20px 'Malgun Gothic',sans-serif\">{text}");
    let _ = write!(s, "HTTP/1.1 {status}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{html}", html.len());
    result
}

fn parse(request: &str, state: &str) -> Option<Result<String, String>> {
    let query = request.strip_prefix("GET /?")?.split(' ').next()?;
    let get = |k: &str| query.split('&').find_map(|p| p.split_once('=').filter(|(n, _)| *n == k)).map(|(_, v)| dec(v));
    if get("state")? != state { return None; }
    match get("code") { Some(c) if !c.is_empty() => Some(Ok(c)), _ => Some(Err("cancel".into())) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_only_its_own_redirect() {
        let p = |q: &str| parse(&format!("GET /?{q} HTTP/1.1\r\nHost: x\r\n\r\n"), "me");
        assert_eq!(p("state=me&code=4%2F0Ab_c-d&scope=x"), Some(Ok("4/0Ab_c-d".into())));
        assert_eq!(p("state=me&error=access_denied"), Some(Err("cancel".into())));
        assert_eq!(p("state=other&code=1"), None);
        assert_eq!(p("code=1"), None);
        assert_eq!(parse("GET /favicon.ico HTTP/1.1\r\n\r\n", "me"), None);
        assert_eq!(dec("%"), "%");
        assert_eq!(dec(&enc("가/ +&=%")), "가/ +&=%");
    }
}
