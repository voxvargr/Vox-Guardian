Set-Location -LiteralPath 'F:\Vox Guardian'
$id = Get-Content -LiteralPath 'outputs\m0-scaffold.pid'
$alive = Get-Process -Id $id -ErrorAction SilentlyContinue
[Console]::WriteLine('PID=' + $id + ' ALIVE=' + [bool]$alive)
$out = Test-Path -LiteralPath 'outputs\m0-scaffold-out.txt'
[Console]::WriteLine('OUT_FILE=' + $out)
if ($out) { [Console]::WriteLine('SIZE=' + (Get-Item -LiteralPath 'outputs\m0-scaffold-out.txt').Length) }
