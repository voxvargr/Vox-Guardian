$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = [System.Collections.Generic.List[string]](Get-Content -LiteralPath $f)
# L168 = inner if close "                }", L169 = stray "                }", L170 = "} else if"
if ($lines[167] -eq '                }' -and $lines[168] -eq '                }' -and $lines[169].TrimStart().StartsWith('} else if')) {
    $lines.RemoveAt(168)
    Set-Content -LiteralPath $f -Value $lines
    [Console]::WriteLine('Removed second stray closer')
} else {
    [Console]::WriteLine('Pattern mismatch, no change')
}
