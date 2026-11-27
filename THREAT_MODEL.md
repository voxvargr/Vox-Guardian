# Threat model

## Assets and adversaries

Assets are the user's wireless connection integrity, location privacy, trust decisions and local observation history. Potential adversaries include an observer deploying tracking devices, a nearby operator advertising spoofed radio identities, a malicious access point and an untrusted app sending forged public events. Ordinary accessories, shared transport, crowds, firmware changes and mesh roaming are common benign explanations.

## Trust boundaries

All radio fields are untrusted and spoofable. A MAC address, advertised name, manufacturer ID or shared UUID is never cryptographic proof. Android's bond/key evidence has greater weight; public API visibility is incomplete. Rotating addresses are not silently merged using a common fingerprint. Following analysis requires independent sightings over time and at least three geographically separated accurate fixes. Missing or stale location reduces detection coverage rather than manufacturing evidence.

System callbacks and protected system broadcasts provide observations, not proof of malicious intent. Permission revocation, force-stop, Doze, screen-off restrictions and OEM controls can create gaps. The persistent service reduces interruption but cannot guarantee execution. Trusted places reduce supplemental scan frequency while opportunistic registration and immediate connection checks remain enabled.

User-confirmed trust is scoped to identity evidence and optionally a location/module/expiry. Baseline learning never creates permanent trust. A trusted network requires explicit BSSID approval; legitimate mesh nodes must be added deliberately. VPN state is visible transport state, not authenticated VPN-provider identity. DNS/route changes are anomalies, not proof of hijacking or spoofing.

## Storage and privilege

Private files are authenticated/encrypted under Keystore; keys never enter backups. Root/OS compromise can inspect runtime data, spoof platform events or change the application, so this app does not defend against an already compromised OS. Device-unlocked attackers can use the UI. The app does not claim app-level biometric access control.

Shizuku/root expand trust to the provider and root manager. The only current operation reads a neighbor snapshot; permission is optional and not required for standard monitoring. No automatic disconnect, authentication weakening, secrets extraction or attack transmission is implemented.

## Residual limitations

Non-advertising equipment, unsupported trackers, deliberate RF suppression, cloned identities, address rotation, unobserved Bluetooth profiles, unexposed certificates/authentication events and devices without supported Remote ID can evade detection. Recording capability does not indicate recording activity. Physical tracking precautions and independent investigation may still be needed; app output is observational evidence with explicit confidence.
