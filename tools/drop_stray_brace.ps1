$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = [System.Collections.Generic.List[string]](Get-Content -LiteralPath $f)
# Find the line "                }" immediately followed by "                    }"
for ($i = 0; $i -lt $lines.Count - 1; $i++) {
    if ($lines[$i] -eq '                }' -and $lines[$i+1] -eq '                    }') {
        $lines.RemoveAt($i+1)
        [Console]::WriteLine('Removed stray closer at line ' + ($i+2))
        break
    }
}
Set-Content -LiteralPath $f -Value $lines
[Console]::WriteLine('Total lines now: ' + $lines.Count)
