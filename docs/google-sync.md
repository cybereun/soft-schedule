# 구글 동기화 등록하기

기기 동기화를 켜려면 이 앱을 구글에 한 번 등록해야 합니다. 비용은 없습니다. 등록할 때 쓴 구글 계정 하나만 로그인할 수 있는 **개인 모드**로 만들므로 심사도, "확인되지 않은 앱" 경고도 없습니다.

## 1. PC용 등록

1. PC와 휴대폰에서 쓸 구글 계정으로 [개인 모드 만들기](https://console.cloud.google.com/auth/overview/personal)를 엽니다.
2. 새 프로젝트로 둡니다. 이름은 `Soft Schedule`로 바꾸면 알아보기 쉽습니다.
3. 애플리케이션 유형에서 **데스크톱 앱(Desktop app)** 을 고릅니다.
4. 약관을 읽고 동의한 뒤 **계속**을 누릅니다.
5. "OAuth 클라이언트 생성됨" 창에서 **JSON 다운로드**를 누릅니다. 이 창을 닫으면 비밀번호에 해당하는 값을 다시 볼 수 없으니 꼭 지금 받으세요.
6. 받은 파일의 이름을 `google.json`으로 바꿔 이 프로젝트의 `desktop` 폴더에 넣습니다. 이 파일은 저장소에 올라가지 않습니다.

## 2. 휴대폰용 등록

1. [같은 화면](https://console.cloud.google.com/auth/overview/personal)을 다시 열고, 이번에는 **방금 만든 프로젝트**를 고릅니다. 프로젝트가 다르면 PC와 휴대폰이 서로의 일정을 보지 못합니다.
2. 애플리케이션 유형에서 **Android**를 고르고 두 값을 넣습니다.

   | 칸 | 값 |
   |---|---|
   | 패키지 이름 | `com.cybereun.softschedule` |
   | SHA-1 인증서 지문 | `2A:1E:C7:59:EF:4E:4E:96:5A:74:A4:77:C9:1C:41:FA:93:21:D6:AD` |

3. **계속**을 누릅니다. 이쪽은 내려받을 파일이 없습니다.

## 3. 드라이브와 캘린더 켜기

[Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com)를 열고, 위쪽에서 같은 프로젝트를 고른 뒤 **사용**을 누릅니다. [Google Calendar API](https://console.cloud.google.com/apis/library/calendar-json.googleapis.com)도 똑같이 켭니다.

## 4. 앱 만들기

`.\build.ps1`을 실행하면 동기화가 켜진 설치 파일과 APK가 나옵니다. `google.json`이 없으면 동기화 항목이 숨겨진 채로 만들어집니다.

## 앱이 하는 일

- 요청하는 권한은 두 가지입니다. 로그인할 때 둘 다 허용해야 연결됩니다.
  - `drive.appdata`: 앱 전용 숨은 공간만 읽고 씁니다. 드라이브의 다른 파일은 볼 수 없습니다.
  - `calendar.events.owned`: 내가 소유한 캘린더의 일정을 보고 고칩니다. 앱은 기본 캘린더만 씁니다.
- 로그인 정보는 Windows 자격 증명 관리자와 안드로이드의 구글 플레이 서비스에 보관됩니다.
- 앱에서 **연결 끊기**를 누르면 그 기기만 끊깁니다. 완전히 취소하려면 [구글 계정의 연결된 앱](https://myaccount.google.com/connections)에서 지웁니다.
