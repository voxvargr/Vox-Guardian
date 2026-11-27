$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath 'F:\Vox Guardian'
New-Item -ItemType Directory -Force -Path 'outputs' | Out-Null
# Fully detached launch: hidden window, output redirected to files so no pipe is shared
$proc = Start-Process -FilePath 'node.exe' -WindowStyle Hidden -PassThru -ArgumentList @(
    'tools\lmstudio_client.js',
    'qwen3-coder-30b-a3b-instruct',
    'prompts\m0-scaffold.md',
    'outputs\m0-scaffold-out.txt',
    '6000'
)
$proc.Id | Set-Content -LiteralPath 'outputs\m0-scaffold.pid'
[Console]::WriteLine('Started PID ' + $proc.Id)
