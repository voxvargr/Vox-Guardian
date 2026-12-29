# Capability matrix

Status describes this implementation, not the entire Android platform. **Partial** means an implemented path has material API/coverage limits. **Experimental** means implemented and synthetic-tested logic still needs controlled hardware acceptance. **Unavailable** means no dependable implementation on the current provider. No physical signature is marked verified.

| Feature | Implementation | Validation and limits |
|---|---|---|
| Native Android 12+ Compose app, light/dark/system | Implemented | Compile/UI verification recorded in TESTING; Android 12–17 coverage requires each version test |
| Shared observation engine and inventory | Implemented | BLE/Classic/Wi-Fi/system sources; bounded state and deduplication; detectors never scan |
| Opportunistic BLE | Partial | Filtered known protocols, five-second batching; depends on other scans and hardware/OS; no guaranteed coverage |
| Supplemental BLE / sweep / finding | Partial | Bounded low-power/low-latency windows; minimum registration spacing; unfiltered screen-off delivery restricted |
| Existing Wi-Fi scans | Partial | System broadcasts and cached results; elapsed-time freshness; additional sweep request can be throttled |
| Passive location / motion | Partial | Accurate fresh passive location and low-power significant motion where supported; background location granted separately; no GPS requests |
| Trusted locations / scheduling | Implemented | Explicit approved Wi-Fi identities or accurate coordinates; radius and per-place intervals; never auto-disable protection |
| AirTag / Find My family | Experimental | Reviewed manufacturer masks and conservative subtype labels; presence is not stalking; no local hardware verification |
| Find Hub family including supported Moto/Chipolo/Pebblebee | Experimental | FEAA plus protocol frame; generic family identification, not unsupported brand inference |
| Samsung SmartTag / Tile / legacy Chipolo / Pebblebee | Experimental | Reviewed service/payload rules; limited models/firmware; no local hardware verification |
| Unknown following / Wi-Fi following | Experimental | Independent sightings, minimum duration and three separated accurate locations; no false certainty about rotating addresses or coordination |
| Stationary trusted-place anomaly | Experimental | Learned multi-day day-level baseline classifies new-arrival vs recurring presence without granting trust; hardware validation still outstanding |
| Glasses / recording-capable / suspicious hardware | Partial | Custom data-only evidence rules; no bundled hardware-verified glasses alert. Never claims active recording; generic board presence is not malicious |
| Bluetooth bond / missing-key / capability checks | Partial | ACL/bond events and API36+ KEY_MISSING; cannot inspect encryption keys or authenticate spoofable fields |
| Pairing / reconnect / HID / radio-state / burst awareness | Partial/experimental | Visible Android events and advertised HID; not complete pairing/profile/authentication visibility |
| Bluetooth contacts/messages/audio/tethering security state | Unavailable | No validated comprehensive public or privileged event interface |
| RSSI graph / optional audible finding | Partial | Trend and smoothed RSSI; no physical distance estimate; background RF reception restricted |
| Tracker sound | Experimental | User-requested DULT exact service/characteristic; success means GATT write accepted, not confirmed audible sound |
| Wi-Fi identity / mesh approved BSSIDs | Partial | User-confirmed profiles; SSID alone never trusted; enterprise certificate validation unavailable |
| Wi-Fi security downgrade | Partial | Public current security type versus approved methods; user may approve WPA2+WPA3 transition modes |
| DNS / proxy / Private DNS / VPN / captive portal | Partial | Visible connectivity/link state only; no DNS hijacking proof or authenticated VPN identity; does not occupy VPN slot |
| Gateway / ARP neighbor evidence | Partial | Optional explicit read-only root/Shizuku neighbor snapshot; no continuous ARP capture or validated rogue DHCP/RA packet detector |
| Authorized LAN inventory | Partial | Explicit authorization; Wi-Fi-bound TCP 80/443; /24–/30 IPv4; bounded concurrency/time; silent devices missed |
| Hotspot clients / permanent-MAC policy | Unavailable | No validated supported interface in this build |
| Deauthentication / AP duplication attribution | Unavailable | Disconnects and common SSIDs do not establish attacks; no monitor-mode interface |
| USB host attachment / input class | Partial | Public attachment event and interface classes; phone-as-USB-peripheral security state is not comprehensive |
| Debugging state | Unavailable | Ordinary apps cannot reliably read global ADB state; no claim that returned zero means disabled |
| Certificate change awareness | Partial | Trust-store change event; no comprehensive certificate inventory/profile verification |
| Drone Remote ID | Experimental | Bounded BLE Basic ID parser including supported message packs; Wi-Fi beacon/NAN receivers not implemented |
| General NFC security monitoring | Unavailable | No public general transaction surveillance interface |
| Per-module actions / notifications | Implemented | MEDIUM/HIGH notifications by default; routine INFO/LOW opt-in per module. One active card per module/device or scope; silent repeats, severity escalation can alert again. Notify/Ask with details and ignore; Add to whitelist requires confirmation and current fingerprint. API 37 notification/confirmation tests passed; physical/OEM acceptance outstanding; passive observations cannot disconnect |
| Automatic disconnect | Unavailable | No validated safe targeted provider; UI does not offer it; imported DISCONNECT falls back to Ask |
| Global / location / temporary trust and watchlists | Implemented | Composite evidence and user confirmation; authenticity/downgrade exceptions cannot be suppressed; trust never inferred from learning |
| Encrypted private storage / retention / deletion | Implemented | Keystore AES-GCM, HMAC pseudonyms, atomic bounded snapshot; full-state reader/writer budgets aligned and writes preflighted; errors preserve ciphertext and fail closed. API 37 reproduced the 0.1.1 capacity failure, then verified recovery and both keys across an in-place 0.1.2 upgrade; phone-specific cause unconfirmed |
| Evidence / diagnostics / encrypted backup | Implemented | Explicit SAF export; redacted evidence and diagnostics v2 with sanitized storage-failure stage/code; passphrase authenticated backups; cross-install trust identifiers need re-confirmation |
| Signature database / import / export / rollback / disable | Implemented | Bounded data-only validated rules and provenance; no executable rules; no automatic downloads |
| Signed offline database imports | Implemented | Separately pinned P-256 publisher key, SHA256withECDSA exact-byte authentication, bounded data-only payload; no automatic downloads |
| Public database release channel | Planned | No published update channel, publisher key custody or automatic update/replay policy; automatic updates disabled |
| Shizuku ADB/root / root managers | Experimental | Official broker and fixed neighbor operation; no physical KernelSU/Next/Magisk/APatch compatibility results |
| Boot resume / Quick Settings | Partial | User-enabled best effort; force-stop and OEM restrictions apply; no guarantee after process kill |
| Battery diagnostics | Partial | Scan/results/failure/runtime counters and charge-level deltas; not calibrated per-app energy attribution |
| ≤2 percentage points extra battery / 24h | Unverified target | Requires controlled physical baseline and 24/72-hour runs; emulator results cannot establish it |
| GitHub/F-Droid distribution | Preparation only | FOSS license, notices, build instructions and metadata; no public repository, release signing or submission performed |

Detailed platform evidence: `docs/PLATFORM_RESEARCH.md`. Upstream provenance: `docs/UPSTREAM_AUDIT.md`. Remaining acceptance work: `ROADMAP.md`, `docs/VALIDATION_PLAN.md`.
