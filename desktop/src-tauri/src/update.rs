//! 새 릴리스를 찾아 내려받고, 서명을 확인한 뒤 조용히 설치하고 다시 켠다.
//! 먼저 로그인 없이 받아 보고, 비공개 저장소라 막히면 이 PC에 로그인된 GitHub CLI(gh)로 받는다.

use base64::{engine::general_purpose::STANDARD, Engine};
use minisign_verify::{PublicKey, Signature};
use semver::Version;
use std::{fs, os::windows::process::CommandExt, path::{Path, PathBuf}, process::Command};

const REPO: &str = "cybereun/soft-schedule";
/// desktop/updater.key의 짝. 이 키로 서명된 설치 파일만 실행한다.
const KEY: &str = "RWSIz8vy4A85x5iGH8EOEzZMUUr+L7htwjFCMsGHMu/qxwUg5RVbyS2y";
/// 시험할 때만 빌드에 넣는 주소. 배포 빌드에서는 비어 있다.
const FEED: Option<&str> = option_env!("SOFT_SCHEDULE_FEED");
const NO_WINDOW: u32 = 0x0800_0000;

struct Release { version: Version, gh: bool }

fn run(program: &str, args: &[&str]) -> Result<Vec<u8>, String> {
    let out = Command::new(program).args(args).creation_flags(NO_WINDOW).output().map_err(|e| format!("{program}: {e}"))?;
    if out.status.success() { Ok(out.stdout) } else { Err(String::from_utf8_lossy(&out.stderr).trim().to_string()) }
}

fn curl(url: &str, args: &[&str]) -> Result<Vec<u8>, String> {
    let exe = format!(r"{}\System32\curl.exe", std::env::var("SystemRoot").unwrap_or_else(|_| r"C:\Windows".into()));
    run(&exe, &[&["-fsSL", "--connect-timeout", "15", "--max-time", "300"], args, &[url]].concat())
}

fn setup(v: &Version) -> String { format!("SoftSchedule-Setup-{v}.exe") }

/// 가장 최근 릴리스. 설치 파일과 서명이 모두 올라와 있어야 쓸 수 있는 릴리스로 본다.
fn latest() -> Result<Release, String> {
    let (json, gh) = match FEED {
        Some(feed) => (curl(&format!("{feed}/latest.json"), &[])?, false),
        None => match curl(&format!("https://api.github.com/repos/{REPO}/releases/latest"), &[]) {
            Ok(json) => (json, false),
            Err(_) => (run("gh", &["api", &format!("repos/{REPO}/releases/latest")])?, true),
        },
    };
    let json: serde_json::Value = serde_json::from_slice(&json).map_err(|e| e.to_string())?;
    let tag = json["tag_name"].as_str().ok_or("no tag")?;
    let version = Version::parse(tag.trim_start_matches('v')).map_err(|e| e.to_string())?;
    let names: Vec<&str> = json["assets"].as_array().into_iter().flatten().filter_map(|a| a["name"].as_str()).collect();
    let file = setup(&version);
    if names.contains(&file.as_str()) && names.contains(&format!("{file}.sig").as_str()) { Ok(Release { version, gh }) } else { Err(format!("{tag}: installer or signature missing")) }
}

fn download(r: &Release, dir: &Path) -> Result<PathBuf, String> {
    let _ = fs::remove_dir_all(dir);
    fs::create_dir_all(dir).map_err(|e| e.to_string())?;
    let (file, tag) = (setup(&r.version), format!("v{}", r.version));
    for name in [file.clone(), format!("{file}.sig")] {
        let to = dir.join(&name).to_string_lossy().into_owned();
        if r.gh {
            run("gh", &["release", "download", &tag, "-R", REPO, "-p", &name, "-O", &to, "--clobber"])?;
        } else {
            let base = FEED.map(String::from).unwrap_or_else(|| format!("https://github.com/{REPO}/releases/download/{tag}"));
            curl(&format!("{base}/{name}"), &["-o", &to])?;
        }
    }
    let exe = dir.join(&file);
    let sig = fs::read_to_string(dir.join(format!("{file}.sig"))).map_err(|e| e.to_string())?;
    verify(&fs::read(&exe).map_err(|e| e.to_string())?, &sig, &file)?;
    Ok(exe)
}

/// 내용뿐 아니라 서명에 적힌 파일 이름도 맞아야 한다. 예전 설치 파일을 새 버전인 척 올리는 것을 막는다.
fn verify(data: &[u8], sig: &str, file: &str) -> Result<(), String> {
    let text = String::from_utf8(STANDARD.decode(sig.trim()).map_err(|e| e.to_string())?).map_err(|e| e.to_string())?;
    let sig = Signature::decode(&text).map_err(|e| e.to_string())?;
    PublicKey::from_base64(KEY).and_then(|k| k.verify(data, &sig, false)).map_err(|e| e.to_string())?;
    let named = sig.trusted_comment().split('\t').any(|p| p.strip_prefix("file:") == Some(file));
    if named { Ok(()) } else { Err("signature is for another file".into()) }
}

/// 지금보다 새 버전이 있으면 그 번호를 돌려준다.
#[tauri::command(async)]
pub fn update_check(app: tauri::AppHandle) -> Result<Option<String>, String> {
    let r = latest()?;
    Ok((r.version > app.package_info().version).then(|| r.version.to_string()))
}

/// 받아서 확인한 뒤 설치 프로그램에 넘기고 앱을 닫는다. 설치가 끝나면 설치 프로그램이 앱을 다시 켠다.
#[tauri::command(async)]
pub fn update_install(app: tauri::AppHandle) -> Result<(), String> {
    let r = latest()?;
    if r.version <= app.package_info().version { return Err("already up to date".into()); }
    let exe = download(&r, &std::env::temp_dir().join(format!("{}-update", app.config().identifier)))?;
    Command::new(exe).args(["/S", "/UPDATE", "/R"]).spawn().map_err(|e| e.to_string())?;
    app.exit(0);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 실제 릴리스를 찾아 받고 서명까지 확인한다. 설치는 하지 않는다. `cargo test -- --ignored --nocapture`
    #[test]
    #[ignore]
    fn real_release() {
        let r = latest().unwrap();
        let dir = std::env::temp_dir().join("soft-schedule-test");
        let exe = download(&r, &dir).unwrap();
        println!("v{} gh={} {} bytes, signature ok", r.version, r.gh, fs::metadata(&exe).unwrap().len());
        let sig = fs::read_to_string(exe.with_extension("exe.sig")).unwrap();
        let (mut data, name) = (fs::read(&exe).unwrap(), setup(&r.version));
        assert!(verify(&data, &sig, "SoftSchedule-Setup-9.9.9.exe").is_err());
        data[1000] ^= 1;
        assert!(verify(&data, &sig, &name).is_err());
        println!("changed file and wrong name are both refused");
        fs::remove_dir_all(dir).unwrap();
    }
}
