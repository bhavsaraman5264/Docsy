<#
Docvue Android build, ek command me. Laptop par halka chalta hai (2 workers, koi emulator nahi).

Chalane ka tareeka (PowerShell me, d:\PDF-opener se):
  .\tools\build.ps1                 Release APK banao aur size batao
  .\tools\build.ps1 -Test           Pehle unit tests, phir release APK
  .\tools\build.ps1 -Install        Release APK banao aur USB wale phone par daalo (data nahi mitta)
  .\tools\build.ps1 -Test -Install  Sab kuch
  .\tools\build.ps1 -Bump -Install  versionCode +1 karke phone par (tester ya Play ke liye naya version)
  .\tools\build.ps1 -TestOnly       Sirf unit tests, APK nahi

Phone ke liye: USB debugging on, phone unlocked. Sirf release app jati hai, koi test app nahi.
#>
param(
    [switch]$Test,
    [switch]$TestOnly,
    [switch]$Install,
    [switch]$Bump
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# Android Studio ki Java (isme jlink hai). VS Code wali Java se build atak jata hai.
$jdk = 'C:\Program Files\Android\Android Studio\jbr'
if (-not (Test-Path $jdk)) { throw "Android Studio ki Java nahi mili: $jdk" }
$env:JAVA_HOME = $jdk
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$gradleFile = Join-Path $root 'app\build.gradle.kts'

function Show-Version {
    $text = Get-Content $gradleFile -Raw
    $code = [regex]::Match($text, 'versionCode = (\d+)').Groups[1].Value
    $name = [regex]::Match($text, 'versionName = "([^"]+)"').Groups[1].Value
    return "$name ($code)"
}

if ($Bump) {
    $text = Get-Content $gradleFile -Raw
    $code = [int][regex]::Match($text, 'versionCode = (\d+)').Groups[1].Value
    $name = [regex]::Match($text, 'versionName = "([^"]+)"').Groups[1].Value
    $parts = $name.Split('.')
    $parts[-1] = [string]([int]$parts[-1] + 1)
    $newName = $parts -join '.'
    $text = $text -replace "versionCode = $code", "versionCode = $($code + 1)"
    $text = $text -replace "versionName = `"$name`"", "versionName = `"$newName`""
    [IO.File]::WriteAllText($gradleFile, $text)
    Write-Host "Version badla: $name ($code) -> $newName ($($code + 1))" -ForegroundColor Cyan
}

$tasks = @()
if ($Test -or $TestOnly) { $tasks += ':app:testDebugUnitTest' }
if (-not $TestOnly) { $tasks += ':app:assembleRelease' }

Write-Host "Build: $(Show-Version) -> $($tasks -join ' ')" -ForegroundColor Cyan
$started = Get-Date
& .\gradlew.bat --no-daemon --max-workers=2 `
    '-Dorg.gradle.java.installations.auto-detect=false' `
    "-Dorg.gradle.java.installations.paths=$jdk" `
    @tasks
if ($LASTEXITCODE -ne 0) {
    Write-Host 'BUILD FAIL hua. Upar pehli "e:" ya "FAILED" wali line dekho.' -ForegroundColor Red
    exit 1
}
$minutes = [math]::Round(((Get-Date) - $started).TotalMinutes, 1)

if ($Test -or $TestOnly) {
    $results = Get-ChildItem 'app\build\test-results\testDebugUnitTest\*.xml' -ErrorAction SilentlyContinue
    $total = 0; $failed = 0
    foreach ($file in $results) {
        $suite = ([xml](Get-Content $file.FullName)).testsuite
        $total += [int]$suite.tests
        $failed += [int]$suite.failures + [int]$suite.errors
    }
    $color = if ($failed -eq 0) { 'Green' } else { 'Red' }
    Write-Host "Unit tests: $total chale, $failed fail" -ForegroundColor $color
}

if ($TestOnly) { Write-Host "Ho gaya ($minutes min)." -ForegroundColor Green; exit 0 }

$apk = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
$mb = [math]::Round((Get-Item $apk).Length / 1MB, 2)
Write-Host "APK taiyar: $apk ($mb MB), $minutes min" -ForegroundColor Green

if ($Install) {
    if (-not (Test-Path $adb)) { throw "adb nahi mila: $adb" }
    $devices = & $adb devices | Select-String "\tdevice$"
    if (-not $devices) {
        Write-Host 'Phone nahi dikha. USB lagao, USB debugging on karo, phone unlock karo, phir dobara chalao.' -ForegroundColor Yellow
        exit 1
    }
    # Test app pichhli baar reh gayi ho to hata do: phone par sirf asli app rahe.
    & $adb shell pm list packages | Select-String 'app.docvue.reader.test' | ForEach-Object {
        & $adb uninstall app.docvue.reader.test | Out-Null
    }
    & $adb install -r $apk
    if ($LASTEXITCODE -ne 0) {
        Write-Host 'Install nahi hua. Phone par popup aaya ho to "Install" dabao aur dobara chalao.' -ForegroundColor Red
        exit 1
    }
    Write-Host "Phone par Docvue $(Show-Version) lag gaya." -ForegroundColor Green
}
