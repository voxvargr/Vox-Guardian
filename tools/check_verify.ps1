$f = 'F:\Vox Guardian\outputs\verify-after-codex.txt'
if (Test-Path -LiteralPath $f) {
    Get-Content -LiteralPath $f | Select-Object -Last 12
} else { [Console]::WriteLine('NOT_YET') }
