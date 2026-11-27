$ErrorActionPreference = 'Continue'
Set-Location -LiteralPath 'F:\Vox Guardian'
# Force stdout flush: write into a file directly from the spawned process
$log = 'F:\Vox Guardian\build-log.txt'
if (Test-Path -LiteralPath $log) { Remove-Item -LiteralPath $log -Force }
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = 'F:\Vox Guardian\gradlew.bat'
$psi.Arguments = 'assembleDebug --console=plain'
$psi.WorkingDirectory = 'F:\Vox Guardian'
$psi.UseShellExecute = $false
$psi.CreateNoWindow = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$proc = New-Object System.Diagnostics.Process
$proc.StartInfo = $psi
$null = $proc.Start()
Register-ObjectEvent -InputObject $proc -EventName OutputDataReceived -Action {
    if ($EventArgs.Data) { Add-Content -LiteralPath 'F:\Vox Guardian\build-log.txt' -Value $EventArgs.Data }
} | Out-Null
Register-ObjectEvent -InputObject $proc -EventName ErrorDataReceived -Action {
    if ($EventArgs.Data) { Add-Content -LiteralPath 'F:\Vox Guardian\build-log.txt' -Value ('ERR: ' + $EventArgs.Data) }
} | Out-Null
$null = $proc.BeginOutputReadLine()
$null = $proc.BeginErrorReadLine()
$proc.Id | Set-Content -LiteralPath 'build.pid'
[Console]::WriteLine('BUILD_PID=' + $proc.Id)
