$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$text = Get-Content -LiteralPath $f -Raw
$pattern = '(?s)( +)if \(currentLocationId != null && trustedSightings\.size >= 4.*?ConfidenceScores\(behavior = EvidenceClass\.POSSIBLE\)\)'
$m = [regex]::Match($text, $pattern)
if (-not $m.Success) { [Console]::WriteLine('REGEX_NOT_FOUND'); exit 1 }
$indent = $m.Groups[1].Value  # 16 spaces
$i2 = $indent + '    '
$i3 = $i2 + '    '
$newBlock = @"
if (currentLocationId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {
$i3// Learn the baseline BEFORE classifying: this sighting is itself evidence.
$i3baseline.observe(currentLocationId, key, now)
$i3val arrival = baseline.isNewArrival(currentLocationId, key)
$i3val unknown = baseline.isUnknown(currentLocationId, key)
$i3val baselineEvidence = baseline.summarizeForEvidence(currentLocationId, key)
$i3val classification = when {
$i3    unknown -> "Baseline cannot classify yet"
$i3    arrival -> "New arrival at this place"
$i3    else -> "Recurring presence here (familiarity is not trust)"
$i3}
$i3candidates += event(obs, ModuleId.STATIONARY, "Persistent unfamiliar device at trusted place",
$i4"An untrusted device has appeared repeatedly here. " +
$i4    "Classification uses a learned day-level baseline; it never grants trust or proves surveillance intent.",
$i4baselineEvidence + listOf("At least 30 minutes at this configured place",
$i4    "Classification: `$classification"), Severity.LOW, key,
$i4ConfidenceScores(behavior = EvidenceClass.POSSIBLE))
$i2}
"@
$text = $text.Remove($m.Index, $m.Length).Insert($m.Index, $newBlock)
Set-Content -LiteralPath $f -Value $text -NoNewline
[Console]::WriteLine('REPLACED ' + $m.Length + ' chars at ' + $m.Index)
