# STATUS

**Last updated: 2026-11-27 (Lumo session)**

## Current state: WORKABLE BUILD READY FOR PHONE TESTING

`app/build/outputs/apk/debug/app-debug.apk` (26.9 MB) — buildable, 114/114 unit tests green.

## What to test first on your phone

1. **Install & launch**: `adb install -r app/build/outputs/apk/debug/app-debug.apk` or copy the APK over.
   Expect: dashboard renders, permission flow (Nearby devices, Location incl. background,
   Notifications) works.
2. **Start monitoring** from the dashboard. Expect: persistent notification appears,
   BLE scanning begins, nearby devices populate the Devices tab.
3. **Manual sweep**: triggers a high-frequency window (~60s).
4. **Fake a tracker test (no hardware needed)**: Settings → Detection database → import a
   custom JSON rule matching a device you own (see docs/SIGNATURE_DATABASE.md template),
   or just observe your own paired earbuds/phone accessories being inventoried.
5. **Stationary baseline**: leave monitoring on at home ≥3 days to mature the new baseline.

## Known open items (none block phone testing)

- UI walkthrough on emulator was interrupted mid-run (screenshots exist in outputs/) — no
  functional blockers expected; report anything odd you see.
- Root/Shizuku paths are implemented but untested on real hardware.
- Battery: no data until your 24h baseline run.
- Remote ID drone path: new; exercised by unit tests only until real drones fly by.

## Blocked on you

Nothing currently. All remaining acceptance items need YOUR hardware (phone, trackers,
rooted device, Tailscale) which is exactly the testing phase requested.

## Suggested test order

Per ROADMAP.md "Required before reliable-product acceptance" — the 24h/72h battery test
first (target: ≤2pp/day extra), then tracker validation with any Find My/SmartTag/Tile
hardware you own, then root/Shizuku if applicable.
