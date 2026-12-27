# 데스크톱 설치 파일(exe)과 안드로이드 앱(apk)을 만든다. 작업은 N:\Temp에서, 결과는 이 폴더에.
param([ValidateSet('all','desktop','android')][string]$Target = 'all')
$ErrorActionPreference = 'Stop'
$src = $PSScriptRoot
$work = 'N:\Temp\soft-schedule'
$tool = 'N:\codex-L\instant-camera\.toolchain'
$web = "$work\web"
New-Item -ItemType Directory -Force "$web\fonts" | Out-Null
Copy-Item "$src\index.html" $web -Force
Copy-Item "$src\fonts\*" "$web\fonts" -Force

if ($Target -ne 'android') {
  robocopy "$src\desktop" "$work\desktop" /E /XD target gen node_modules /NJH /NJS /NFL /NDL | Out-Null
  $env:CARGO_HOME = 'N:\Temp\cargo-home'; $env:CARGO_HTTP_MULTIPLEXING = 'false'; $env:npm_config_cache = 'N:\Temp\_tmp\npm-cache'
  Push-Location "$work\desktop"
  cmd /c 'npx --yes @tauri-apps/cli@2 build'
  $code = $LASTEXITCODE; Pop-Location
  if ($code) { throw "desktop build failed ($code)" }
  Copy-Item "$work\desktop\src-tauri\Cargo.lock" "$src\desktop\src-tauri" -Force
  $exe = Get-ChildItem "$work\desktop\src-tauri\target\release\bundle\nsis\*-setup.exe" | Sort-Object LastWriteTime | Select-Object -Last 1
  $ver = (Get-Content "$src\desktop\src-tauri\tauri.conf.json" -Raw -Encoding UTF8 | ConvertFrom-Json).version
  $setup = "SoftSchedule-Setup-$ver.exe"
  Copy-Item $exe.FullName "$work\$setup" -Force
  # 자동 업데이트가 확인할 서명(.sig). 릴리스에 exe와 함께 올려야 앱이 새 버전으로 받아들인다.
  Push-Location $work
  cmd /c "npx --yes @tauri-apps/cli@2 signer sign -f `"$src\desktop\updater.key`" -p $(Get-Content "$src\desktop\updater.pass" -Raw) `"$work\$setup`"" | Out-Null
  $code = $LASTEXITCODE; Pop-Location
  if ($code) { throw "signing failed ($code)" }
  Copy-Item "$work\$setup", "$work\$setup.sig" $src -Force
}
if ($Target -ne 'desktop') {
  robocopy "$src\android" "$work\android" /E /XD build .gradle /NJH /NJS /NFL /NDL | Out-Null
  robocopy $web "$work\android\app\src\main\assets\web" /MIR /NJH /NJS /NFL /NDL | Out-Null
  Set-Content "$work\android\local.properties" 'sdk.dir=N\:/codex-L/instant-camera/.toolchain/sdk' -Encoding Ascii
  $env:JAVA_HOME = (Get-ChildItem $tool -Directory -Filter 'jdk-*' | Select-Object -First 1).FullName
  Push-Location "$work\android"
  cmd /c "$tool\gradle-8.9\bin\gradle.bat --no-daemon --console=plain :app:assembleRelease"
  $code = $LASTEXITCODE; Pop-Location
  if ($code) { throw "android build failed ($code)" }
  $name = [regex]::Match((Get-Content "$src\android\app\build.gradle.kts" -Raw), 'versionName = "([^"]+)"').Groups[1].Value
  Copy-Item "$work\android\app\build\outputs\apk\release\app-release.apk" "$src\SoftSchedule-$name.apk" -Force
}
