$f = 'F:\Vox Guardian\outputs\baseline-test-run.txt'
if (Test-Path -LiteralPath $f) {
    Get-Content -LiteralPath $f | Select-Object -Last 15
} else { [Console]::WriteLine('NOT_YET') }
