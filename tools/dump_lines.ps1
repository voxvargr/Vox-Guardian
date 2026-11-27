$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = Get-Content -LiteralPath $f
for ($i = 148; $i -lt 170; $i++) { [Console]::WriteLine(("L" + ($i+1) + ": " + $lines[$i])) }
