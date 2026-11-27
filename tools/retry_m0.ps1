$ErrorActionPreference = 'Continue'
Set-Location -LiteralPath 'F:\Vox Guardian'
$log = 'outputs\m0-retry-log.txt'
if (Test-Path -LiteralPath $log) { Remove-Item -LiteralPath $log -Force }
$p = Start-Process -FilePath 'node.exe' -WindowStyle Hidden -PassThru -ArgumentList @(
    'tools\lmstudio_client.js',
    'qwen3-coder-30b-a3b-instruct',
    'prompts\m0-scaffold.md',
    'outputs\m0-scaffold-out.txt',
    '6000'
) -RedirectStandardError 'outputs\m0-scaffold-err.txt' -RedirectStandardOutput 'outputs\m0-scaffold-stdout.txt'
$p.Id | Set-Content -LiteralPath 'outputs\m0-scaffold.pid'
[Console]::WriteLine('STARTED PID ' + $p.Id)
Start-Sleep -Seconds 15
$alive = Get-Process -Id $p.Id -ErrorAction SilentlyContinue
[Console]::WriteLine('ALIVE_AFTER_15S=' + [bool]$alive)
if ($alive) {
    [Console]::WriteLine('LMSTUDIO_Q=' + ((netstat -ano | Select-String '127.0.0.1:1234.*ESTABLISHED' | Measure-Object).Count))
}
