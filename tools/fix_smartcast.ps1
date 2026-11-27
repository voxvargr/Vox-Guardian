$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = [System.Collections.Generic.List[string]](Get-Content -LiteralPath $f)
# Replace lines 150-156 (indices 149..155) with smart-cast-safe locals
$new = @(
'                val trustedSightings = history.filter { it.locationId != null && it.locationId == currentLocationId }',
'                val placeId = currentLocationId',
'                if (placeId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {',
'                    // Learn the baseline BEFORE classifying: this sighting is itself evidence.',
'                    baseline.observe(placeId, key, now)',
'                    val arrival = baseline.isNewArrival(placeId, key)',
'                    val unknown = baseline.isUnknown(placeId, key)'
)
# sanity: verify the lines we expect
$expect = @(
'                val trustedSightings = history.filter { it.locationId != null && it.locationId == currentLocationId }',
'                if (currentLocationId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {',
'                    // Learn the baseline BEFORE classifying: this sighting is itself evidence.',
'                    baseline.observe(currentLocationId, key, now)',
'                    val arrival = baseline.isNewArrival(currentLocationId, key)',
'                    val unknown = baseline.isUnknown(currentLocationId, key)',
'                    val baselineEvidence = baseline.summarizeForEvidence(currentLocationId, key)'
)
$ok = $true
for ($i = 0; $i -lt $expect.Count; $i++) {
    if ($lines[149 + $i] -ne $expect[$i]) { [Console]::WriteLine('MISMATCH at ' + (150+$i) + ': [' + $lines[149+$i] + ']'); $ok = $false }
}
if (-not $ok) { [Console]::WriteLine('ABORT'); exit 1 }
for ($i = 0; $i -lt 7; $i++) { $lines[149 + $i] = $new[$i] }
# fix line 156 (index 155+... after replace, index 156) baselineEvidence to placeId
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -eq '                    val baselineEvidence = baseline.summarizeForEvidence(currentLocationId, key)') {
        $lines[$i] = '                    val baselineEvidence = baseline.summarizeForEvidence(placeId, key)'
        [Console]::WriteLine('Fixed baselineEvidence at line ' + ($i+1))
        break
    }
}
Set-Content -LiteralPath $f -Value $lines
[Console]::WriteLine('SMARTCAST_FIX_APPLIED')
