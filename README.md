# Soft Schedule

배경 없이 카드만 떠 있는 주간·월간 일정 달력입니다. Windows와 안드로이드에서 같은 화면으로 쓸 수 있습니다.

<p>
  <img src="docs/week.png" width="380" alt="주간 보기">
  <img src="docs/month.png" width="380" alt="월간 보기">
</p>

## 내려받기

[최신 릴리스](../../releases/latest)에서 기기에 맞는 파일을 받습니다.

| 기기 | 파일 | 필요한 환경 |
|---|---|---|
| Windows | `SoftSchedule-Setup-x.y.z.exe` | Windows 10·11 (64비트) |
| 안드로이드 | `SoftSchedule-x.y.z.apk` | Android 8.0 이상 |

- **Windows**: 서명이 없는 파일이라 "Windows의 PC 보호" 창이 뜰 수 있습니다. **추가 정보 → 실행**을 누르세요.
- **안드로이드**: 파일을 열 때 "출처를 알 수 없는 앱" 설치를 허용하세요.

## 기능

- 주간·월간 보기, 일정 추가·수정·삭제와 되돌리기
- 매주 반복 (이 날만 / 이 날부터 / 전체 수정·삭제)
- 일정 알림: 정각, 10분 전, 1시간 전, 하루 전 (종일 일정은 당일·전날 오전 9시)
- 한국 공휴일과 대체공휴일 표시 (2024~2035년)
- 표기 언어(영어·한국어), 한 주의 시작, 12·24시간 표시 설정
- 자동 백업, 백업 파일 저장과 불러오기
- Windows: PC 켤 때 자동 실행, 항상 위에 표시 (설정에서 각각 켜고 끄기), 트레이 아이콘
- 자동 업데이트

## 사용법

- **Windows**: 카드의 빈 곳을 잡고 끌어 옮깁니다. 마우스를 올리면 최소화·닫기 버튼이 나옵니다. 닫으면 끝나지 않고 트레이에 남습니다. 트레이 아이콘을 누르면 다시 나오고, 완전히 끄려면 아이콘을 오른쪽 클릭해 **종료**를 누릅니다.
- **안드로이드**: 카드 바깥을 누르거나 뒤로 가기를 하면 닫힙니다.
- 일정은 각 기기에만 저장되고 서로 자동으로 맞춰지지 않습니다. 옮길 때는 설정의 백업 저장·불러오기를 쓰세요.
- 새로 정해지는 임시공휴일은 들어 있지 않을 수 있습니다.

## 알림

- 일정을 넣거나 고칠 때 **알림**에서 고릅니다. 새 일정은 10분 전이 기본이고, 전체 알림은 설정에서 끌 수 있습니다.
- **Windows**: 앱이 켜져 있거나 트레이에 있을 때 울립니다. 꺼져 있던 사이에 지난 알림은, 일정이 시작한 지 한 시간이 안 됐으면(종일 일정은 그날 안이면) 켤 때 알려 줍니다. 방해 금지가 켜져 있거나 전체 화면 앱을 쓰는 동안에는 Windows가 팝업을 띄우지 않고 알림 센터에만 넣습니다. 이때도 떠 있는 카드 안에는 표시됩니다.
- **안드로이드**: 앱을 닫아도, 휴대폰을 다시 켜도 울립니다. 처음 알림을 넣을 때 알림 허용을 묻습니다. 1년 치를 미리 예약하므로 적어도 1년에 한 번은 앱을 열어야 합니다.

## 자동 백업

- 일정이 바뀔 때마다 그날 파일(`soft-schedule-auto-날짜-기기.json`)에 저장하고, 기기마다 최근 14개를 남깁니다.
- **Windows**: 내 문서의 `Soft Schedule 백업` 폴더. 설정의 **폴더 바꾸기**로 Google Drive 같은 동기화 폴더를 고르면 PC가 고장 나도 남습니다.
- **안드로이드**: 내장 저장공간의 `Documents/Soft Schedule` 폴더 (Android 10 이상).
- 되살릴 때는 설정의 **백업 불러오기**에서 파일을 고릅니다.

## 자동 업데이트

- **Windows**: 켤 때와 한 시간마다 새 릴리스를 확인합니다. 새 버전이 있으면 내려받아 서명을 확인하고, 설치한 뒤 스스로 다시 켜집니다. 일정을 입력하는 중이면 입력이 끝날 때까지 기다립니다.
- **안드로이드**: 앱을 열 때 확인하고 알려 줍니다. **설치**를 누르면 내려받아 설치합니다. 처음에는 "출처를 알 수 없는 앱" 허용과 설치 확인이 필요합니다.
- 설정의 **업데이트 확인**으로 바로 확인할 수도 있습니다.
- 저장소가 비공개인 동안 Windows는 이 저장소에 접근할 수 있는 계정으로 [GitHub CLI](https://cli.github.com)(`gh`)에 로그인된 PC에서만 업데이트를 받고, 안드로이드는 받을 수 없습니다.

### 새 버전 내기

1. 버전을 올립니다: `desktop/src-tauri/tauri.conf.json`, `desktop/src-tauri/Cargo.toml`, `android/app/build.gradle.kts`(`versionCode`도 1 올림)
2. `.\build.ps1`을 실행합니다.
3. 태그를 `v1.2.3` 형식으로 릴리스를 만들고 `SoftSchedule-Setup-x.y.z.exe`, 같은 이름의 `.exe.sig`, `SoftSchedule-x.y.z.apk`를 모두 올립니다. `.sig`가 없으면 Windows 앱은 그 릴리스를 건너뜁니다.

## 빌드

화면은 `index.html` 하나를 함께 쓰고, `desktop/`은 Tauri 2, `android/`는 WebView 앱입니다.

```powershell
.\build.ps1                    # 둘 다
.\build.ps1 -Target desktop    # exe
.\build.ps1 -Target android    # apk
```

Rust(MSVC), Node.js, JDK 17, Android SDK 35, Gradle 8.9가 필요합니다. 도구와 작업 폴더 경로는 `build.ps1` 위쪽에서 바꿉니다. 서명 키는 저장소에 없으므로 직접 만들어 넣어야 합니다: 안드로이드용 `android/keystore.properties`와 `*.jks`, 업데이트용 `desktop/updater.key`와 `desktop/updater.pass`(공개 키는 `update.rs`의 `KEY`).

## 글꼴

[Geist · Geist Mono](https://github.com/vercel/geist-font), [Pretendard](https://github.com/orioncactus/pretendard) — SIL Open Font License 1.1

---

© 2026 Lebi_Cybereun · Soft Schedule
