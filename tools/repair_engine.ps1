$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$lines = [System.Collections.Generic.List[string]](Get-Content -LiteralPath $f)

# Locate the damaged block: from the line with the mangled if-condition to the line ")}"
$startIdx = -1
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match '^if \(currentLocationId != null && trustedSightings') { $startIdx = $i; break }
}
if ($startIdx -lt 0) { [Console]::WriteLine('START_NOT_FOUND'); exit 1 }
# Find the matching close: the lone ')' after "ConfidenceScores(behavior..." — scan forward
$endIdx = -1
for ($j = $startIdx; $j -lt $lines.Count; $j++) {
    if ($lines[$j] -match '^\(behavior = EvidenceClass\.POSSIBLE\)\)') { $endIdx = $j; break }
}
if ($endIdx -lt 0) { [Console]::WriteLine('END_NOT_FOUND'); exit 1 }

# Indentation: copy from the trustedSightings line above
$goodIdx = $startIdx - 1
while ($goodIdx -ge 0 -and $lines[$goodIdx].Trim() -eq '') { $goodIdx-- }
$prefix = $lines[$goodIdx].Substring(0, $lines[$goodIdx].IndexOf('val trusted'))
$inner = $prefix + '    '
$args2 = $inner + '    '

$replacement = @(
"$prefix" + 'if (currentLocationId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {',
"$inner" + '// Learn the baseline BEFORE classifying: this sighting is itself evidence.',
"$inner" + 'baseline.observe(currentLocationId, key, now)',
"$inner" + 'val arrival = baseline.isNewArrival(currentLocationId, key)',
"$inner" + 'val unknown = baseline.isUnknown(currentLocationId, key)',
"$inner" + 'val baselineEvidence = baseline.summarizeForEvidence(currentLocationId, key)',
"$inner" + 'val classification = when {',
"$inner" + '    unknown -> "Baseline cannot classify yet"',
"$inner" + '    arrival -> "New arrival at this place"',
"$inner" + '    else -> "Recurring presence here (familiarity is not trust)"',
"$inner" + '}',
"$inner" + 'candidates += event(obs, ModuleId.STATIONARY, "Persistent unfamiliar device at trusted place",',
"$args2" + '"An untrusted device has appeared repeatedly here. " +',
"$args2" + '"Classification uses a learned day-level baseline; it never grants trust or proves surveillance intent.",',
"$args2" + 'baselineEvidence + listOf("At least 30 minutes at this configured place",',
"$args2" + '"Classification: ' + [char]96 + 'classification"), Severity.LOW, key,',
"$args2" + 'ConfidenceScores(behavior = EvidenceClass.POSSIBLE))',
"$prefix" + '}'
)

# Splice: replace lines startIdx..endIdx inclusive
$lines.RemoveRange($startIdx, $endIdx - $startIdx + 1)
$lines.InsertRange($startIdx, [System.Collections.Generic.List[string]]$replacement)
Set-Content -LiteralPath $f -Value $lines
[Console]::WriteLine("Spliced lines $startIdx..$endIdx, replaced with $($replacement.Count) lines")
