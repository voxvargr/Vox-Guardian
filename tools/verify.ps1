param([switch]$DeviceTests, [string]$Serial = 'emulator-5554')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectRoot
try {
    & .\gradlew.bat assembleDebug testDebugUnitTest lintDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build, unit tests or lint failed' }
    if ($DeviceTests) {
        if (-not $Serial.StartsWith('emulator-')) { throw 'Select an emulator explicitly. Physical-device test authorization is handled separately.' }
        $env:ANDROID_SERIAL = $Serial
        & .\gradlew.bat :app:connectedDebugAndroidTest --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Android instrumentation failed' }
    }
    $apk = Join-Path $projectRoot 'app\build\outputs\apk\debug\app-debug.apk'
    Get-FileHash -LiteralPath $apk -Algorithm SHA256
} finally { Pop-Location }
