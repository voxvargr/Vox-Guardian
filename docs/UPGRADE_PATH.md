# Vox Guardian upgrade path 0.1.x

Combines the 2026-11-29 Lumo and Codex phone-evidence reviews. Data files:
evidence + diagnostics exports, Nov 27–29 run, API 37, 12.55 h session,
0 failures, 4,645 BLE results / 2,652 Wi-Fi results / 2,161 dupes / 55 location updates.
Battery increase 47→77 % cannot measure consumption (charging occurred).

## P1 — Confirmed bugs (fix before next test build)

1. **Supplemental BLE stop-timer race** (`MonitoringService.startWindow`).
   The BLE scan starts before the optional Wi-Fi scan request; its stop timer is
   scheduled afterward. A throw from `wifi.startScan()` (e.g. revoked location
   permission) is caught by the outer handler and the window is never closed —
   `scanning` stays true with no `windowJob`. Fix: schedule the stop timer
   immediately after the BLE start; isolate the Wi-Fi request in its own
   error handler. Add a diagnostics counter for late/failed window closure.
2. **Duplicate Bluetooth-state events.** Two evidence rows share the same
   millisecond (`…552865`) in both captured runs. Consolidate identical
   `(action, state)` broadcasts within a short window; export named transitions
   (previous→new state) so real double transitions survive dedup.
3. **Requested vs effective module state.** `DEBUGGING` is exported as enabled
   while the source marks it UNAVAILABLE. Exports/diagnostics must separate
   requested, available, and actively-monitoring states.

## P2 — Instrumentation (makes every future test measurable)

4. **Export v2**: real event title + explanation (currently replaced by the
   generic module title), signature rule ID, reason code, evidence meaning
   (text-entry count vs independent sightings), sighting count, elapsed
   observation time, location-cluster count, coarse separation, location
   age/accuracy, active thresholds, session ID, app version + build ID,
   signature-database hash, export time. Identifiers and precise locations
   stay redacted.
5. **Session/cumulative diagnostic split**: consistent resets on start,
   process-death vs intentional-stop distinction, distinct opportunistic vs
   supplemental BLE counters, shared measurement windows so evidence and
   diagnostics files cover the same period.
6. **Battery instrumentation**: bounded `(percent, plugged, timestamp)`
   timeline for unplugged-segment computation; window-overrun diagnostic
   (281 starts ≈ 21.9 s each vs ~10 s configured window needs explanation);
   recommend a controlled unplugged 24/72 h run with Battery Historian.

## P3 — Detection quality

7. **Wi-Fi following hardening**: pair location fixes to the radio
   observation's own timestamp (`ScanResult.timestamp`), account for movement
   between fixes, and distinguish recurring fixed-AP coverage from
   accompaniment before any confidence increase.
8. **Tracker alert escalation**: repeated same-device INFO alerts every
   cooldown become one escalating incident thread.

## P4 — Device identification (user-approved design)

User decision: optional ONLINE lookups are acceptable — default OFF, clearly
labelled, and download-only: no user data is transmitted, only databases
fetched. Design constraints from that decision:

9. **Offline first**: Bluetooth Class-of-Device decoding for Classic devices
   (free, offline; earbud vs car-kit vs keyboard class).
10. **IEEE OUI vendor database**: default OFF; user-triggered download of the
    complete bundled table through the existing signed-database import path
    (checksum-verified, data-only). Lookup is local against the full table, so
    the download shares nothing device-specific. Per-identifier network
    lookup (e.g. "look up this exact BSSID") is deliberately NOT offered even
    optionally: a BSSID lookup is a presence beacon. Download-only, verbatim.
11. **Curated device-class datasets** (later): same import path, same rules —
    whole-table downloads only, license-compliant redistribution, data-only
    payloads, per-rule enable/disable, false-positive reporting local only.

## Sequencing

Chunk 1 (now): P1-1 stop-timer race + P1-2 BT coalescing.
Chunk 2: P2-4 export v2 + P2-5 session split (largest; Hermes-generated).
Chunk 3: P1-3 requested/effective split + P2-6 battery timeline.
Chunk 4: P3-7 Wi-Fi timestamp pairing; P3-8 escalation.
Chunk 5: P4-9 CoD decoder; P4-10 OUI import path.
Each chunk: Hermes generates → Lumo adversarial review → build+tests green →
commit → STATUS.md updated. New APKs only after a chunk is green.
