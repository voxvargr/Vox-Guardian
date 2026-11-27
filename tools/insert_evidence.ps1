$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = [System.Collections.Generic.List[string]](Get-Content -LiteralPath $f)
# Find the unknown line and insert the missing baselineEvidence declaration after it
$found = $false
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -eq '                    val unknown = baseline.isUnknown(placeId, key)') {
        if ($lines[$i+1] -notmatch 'baselineEvidence') {
            $lines.Insert($i+1, '                    val baselineEvidence = baseline.summarizeForEvidence(placeId, key)')
            $found = $true
            [Console]::WriteLine('Inserted baselineEvidence at line ' + ($i+2))
        } else { [Console]::WriteLine('Already present') }
        break
    }
}
Set-Content -LiteralPath $f -Value $lines
if (-not $found) { [Console]::WriteLine('ANCHOR_NOT_FOUND') }
