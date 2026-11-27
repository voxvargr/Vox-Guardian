Set-Location -LiteralPath 'F:\Vox Guardian'
$p = Get-Process -Id (Get-Content build.pid) -ErrorAction SilentlyContinue
[Console]::WriteLine('ALIVE=' + [bool]$p)
if ($p) { [Console]::WriteLine('CPU=' + $p.CPU + ' MEM=' + [math]::Round($p.WorkingSet64/1MB) + 'MB') }
if (Test-Path build-log.txt) {
    [Console]::WriteLine('LOGLINES=' + @(Get-Content build-log.txt).Count)
    Get-Content build-log.txt | Select-Object -Last 30
} else { [Console]::WriteLine('NO_LOG') }
# also look for gradle daemon processes
Get-Process -Name java -ErrorAction SilentlyContinue | ForEach-Object { [Console]::WriteLine('JAVA_PID=' + $_.Id + ' CPU=' + $_.CPU) }
