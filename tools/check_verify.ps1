$f = 'F:\Vox Guardian\outputs\sig-test-run.txt'
if (Test-Path -LiteralPath $f) {
    $lines = Get-Content -LiteralPath $f
    [Console]::WriteLine('LINES=' + $lines.Count)
    $lines | Select-Object -Last 8 | ForEach-Object { [Console]::WriteLine($_) }
} else { [Console]::WriteLine('NOT_YET') }
