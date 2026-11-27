# Roadmap and acceptance

The brief describes a substantial security product. Software implementation and synthetic/emulator checks alone do not complete the physical reliability requirements. Completed build evidence belongs in `TESTING.md`; unsupported items must stay explicit in `CAPABILITY_MATRIX.md`.

## Current implementation

- Milestone 0: pinned audit of all ten upstream repositories, license decision and architecture/capability research.
- Milestone 1: native UI, persisted per-module controls, permissions, shared BLE/Classic/Wi-Fi/network/system provider, encrypted inventory/history, trust, locations, adaptive scheduling and diagnostics.
- Milestone 2: reviewed tracker patterns, conservative following/stationary analysis, custom awareness rules, RSSI finding, experimental DULT sound and notification actions.
- Milestone 3: observable bond/connection evidence, approved-BSSID network profiles, security changes, DNS/proxy/VPN/captive indicators, authorized bounded LAN inventory and Notify/Ask actions.
- Milestone 4: optional official Shizuku and narrowly scoped root neighbor diagnostics. Physical compatibility and battery comparison outstanding.
- Milestone 5: public USB/trust-store events and bounded BLE Remote ID parsing. Other interfaces are unavailable or require validated implementation.
- Milestone 6: security hardening, source notices, documentation, bounded imports/exports/backups, pinned-key signed offline database imports and test builds. Production acceptance is outstanding.

## Required before reliable-product acceptance

1. Run controlled tests with real known trackers, normal accessories, randomized addresses, dense public RF traffic and owned network identity changes. Independently validate each enabled signature and supported firmware; record false positives and false negatives.
2. Test physical Android 12–17 devices, screen-off, Doze, battery saver, process termination, reboot, permission revocation, VPN and Tailscale. Emulator tests establish app behavior only.
3. Test optional Shizuku ADB/root and KernelSU, KernelSU Next, Magisk and APatch; validate neighbor evidence before recommending the privilege path. No arbitrary shell or automatic disconnect is allowed.
4. Measure matched baseline versus monitoring runs for 24 and 72 hours under documented workloads; report uncertainty and battery target results.
5. Commission an independent security/accessibility review and resolve findings. Confirm all encrypted backup/corruption/import scenarios and data deletion limits.
6. Establish a user-owned public GitHub repository, release signing custody and F-Droid submission process. Create a pinned publisher key and signed data-only database distribution if updates are enabled later.

## Optional implementation expansion

More mature location-specific baselines, supported profile-specific events, Remote ID Wi-Fi NAN/beacon reception, tested tracker sound protocols, authenticated signed signature updates and vetted targeted disconnect capabilities can be added behind the same shared pipeline. Expose a feature only when its provider is implemented and validated. Unsupported NFC/debugging/hotspot/MAC/authentication claims are not placeholders for simulated protection.
