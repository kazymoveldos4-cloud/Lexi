<#
Checks the real Supabase project with two dedicated test accounts.
Passwords are typed into a masked prompt. They are never written to disk on this computer, to command
arguments, to Gradle or to logs. On the emulator they exist only in the private directory of a separate
test installation until the test reads them, and that installation is removed at the end.

One emulator:  .\supabase\tests\run_live.ps1
Two emulators: .\supabase\tests\run_live.ps1 -Serial emulator-5554,emulator-5556
With one emulator the data of the test installation is cleared between the two devices.
#>
param(
    [string[]]$Serial = @(),
    [pscredential]$AccountA,
    [pscredential]$AccountB,
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
$app = 'kz.lexi.app.instrumentation'
$class = 'kz.lexi.app.di.LiveCloudTest'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) { throw 'adb not found. Set ANDROID_HOME.' }

$running = @(& $adb devices | Select-String '^(emulator-\d+)\s+device$' | ForEach-Object { $_.Matches[0].Groups[1].Value })
if (-not $Serial) { $Serial = @($running | Select-Object -First 1) }
if (-not $Serial) { throw 'Start an emulator first.' }
foreach ($item in $Serial) { if ($item -notin $running) { throw "$item is not a running emulator." } }

if (-not $AccountA) { $AccountA = Get-Credential -Message 'Lexi test account A (e-mail and password)' }
if (-not $AccountB) { $AccountB = Get-Credential -Message 'Lexi test account B (e-mail and password)' }
if (-not $AccountA -or -not $AccountB) { throw 'Two test accounts are required.' }

function Send-Accounts([string]$device) {
    # Base64 only protects special characters in transit. It is not encryption.
    $lines = foreach ($account in $AccountA, $AccountB) {
        foreach ($text in $account.UserName, $account.GetNetworkCredential().Password) {
            [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($text))
        }
    }
    $lines | & $adb -s $device shell "run-as $app sh -c 'umask 077; mkdir -p files; cat > files/live_accounts'"
    if ($LASTEXITCODE) { throw 'Could not deliver the accounts.' }
}

$script:failed = 0
function Invoke-Tests([string]$device, [string]$target, [string[]]$extra) {
    Send-Accounts $device
    $output = & $adb -s $device shell am instrument -w -r -e liveCloud true @extra -e class $target "$app.test/androidx.test.runner.AndroidJUnitRunner"
    $name = ''; $stack = ''; $finished = $false
    foreach ($line in $output) {
        if ($line -match '^INSTRUMENTATION_STATUS: test=(.+)$') { $name = $Matches[1].Trim() }
        elseif ($line -match '^INSTRUMENTATION_STATUS: stack=(.+)$') { $stack = $Matches[1].Trim() }
        elseif ($line -match '^INSTRUMENTATION_STATUS_CODE: (-?\d+)') {
            switch ([int]$Matches[1]) {
                0 { Write-Host "PASS  $name" }
                { $_ -in -3, -4 } { Write-Host "SKIP  $name  $stack" }
                { $_ -in -1, -2 } { Write-Host "FAIL  $name  $stack"; $script:failed++ }
            }
            if ([int]$Matches[1] -ne 1) { $stack = '' }
        }
        elseif ($line -match '^INSTRUMENTATION_CODE: -1') { $finished = $true }
    }
    if (-not $finished) { Write-Host 'FAIL  the test process stopped early'; $script:failed++ }
}

if (-not $SkipBuild) {
    if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
    Push-Location $root
    try { & .\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest '-PlexiIsolatedTests=true' --console=plain -q }
    finally { Pop-Location }
    if ($LASTEXITCODE) { throw 'Build failed.' }
}
try {
    foreach ($device in $Serial) {
        foreach ($apk in 'debug\app-debug.apk', 'androidTest\debug\app-debug-androidTest.apk') {
            & $adb -s $device install -r -t (Join-Path $root "app\build\outputs\apk\$apk") | Out-Null
            if ($LASTEXITCODE) { throw "Could not install on $device." }
        }
    }
    $first = $Serial[0]; $second = $Serial[-1]
    Write-Host "Scenarios on $first"
    Invoke-Tests $first $class @()
    $run = [guid]::NewGuid().ToString('N').Substring(0, 8)
    Write-Host "First device: $first"
    Invoke-Tests $first "$class#firstEmulatorSaves" @('-e', 'livePhase', 'save', '-e', 'liveRun', $run)
    $expected = "$(& $adb -s $first shell "run-as $app cat files/live_result 2>/dev/null")".Trim()
    if ($expected -match '^[0-9a-f-]{36}/\d+$') {
        if ($first -eq $second) { & $adb -s $second shell pm clear $app | Out-Null }
        Write-Host "Second device: $second"
        Invoke-Tests $second "$class#secondEmulatorRestores" @('-e', 'livePhase', 'restore', '-e', 'liveRun', $run, '-e', 'liveExpected', $expected)
    } else { Write-Host 'Second device is skipped: nothing was saved.' }
} finally {
    foreach ($device in $Serial) {
        & $adb -s $device shell 'svc wifi enable; svc data enable' | Out-Null
        foreach ($package in "$app.test", $app) { & $adb -s $device uninstall $package | Out-Null }
    }
}
if ($script:failed) { Write-Host "$($script:failed) failed"; exit 1 }
Write-Host 'No failures.'
