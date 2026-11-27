$ErrorActionPreference = 'Continue'
Set-Location -LiteralPath 'F:\Vox Guardian'
$proc = Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', 'gradlew.bat assembleDebug --console=plain > build-log.txt 2>&1' -WindowStyle Hidden -PassThru
$proc.Id | Set-Content -LiteralPath 'build.pid'
[Console]::WriteLine('BUILD_STARTED PID=' + $proc.Id)
