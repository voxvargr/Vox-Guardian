$f = 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt'
$text = Get-Content -LiteralPath $f -Raw
$old = @'
            val trustedSightings = history.filter { it.locationId != null && it.locationId == currentLocationId }
            if (currentLocationId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {
                candidates += event(obs, ModuleId.STATIONARY, "Persistent unfamiliar device at trusted place",
                    "An untrusted device has appeared repeatedly here. This is persistent unfamiliar presence; no learned historical baseline or surveillance intent has been established.",
                    listOf("${trustedSightings.size} independent sightings", "At least 30 minutes at this configured place", "Baseline learning does not grant trust"), Severity.LOW, key,
                    ConfidenceScores(behavior = EvidenceClass.POSSIBLE))
            }
'@
$new = @'
            val trustedSightings = history.filter { it.locationId != null && it.locationId == currentLocationId }
            if (currentLocationId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {
                // Learn the baseline BEFORE classifying: this sighting is itself evidence.
                baseline.observe(currentLocationId, key, now)
                val arrival = baseline.isNewArrival(currentLocationId, key)
                val unknown = baseline.isUnknown(currentLocationId, key)
                val baselineEvidence = baseline.summarizeForEvidence(currentLocationId, key)
                val classification = when {
                    unknown -> "Baseline cannot classify yet"
                    arrival -> "New arrival at this place"
                    else -> "Recurring presence here (familiarity is not trust)"
                }
                candidates += event(obs, ModuleId.STATIONARY, "Persistent unfamiliar device at trusted place",
                    "An untrusted device has appeared repeatedly here. " +
                        "Classification uses a learned day-level baseline; it never grants trust or proves surveillance intent.",
                    baselineEvidence + listOf("At least 30 minutes at this configured place",
                        "Classification: $classification"), Severity.LOW, key,
                    ConfidenceScores(behavior = EvidenceClass.POSSIBLE))
            }
'@
if ($text.Contains($old)) {
    $text = $text.Replace($old, $new)
    Set-Content -LiteralPath $f -Value $text -NoNewline
    [Console]::WriteLine('REPLACED')
} else {
    [Console]::WriteLine('NOT_FOUND')
}
