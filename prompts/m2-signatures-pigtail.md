# ROLE
Senior Android engineer on Vox Guardian. Production Kotlin, no questions, DECISIONS comment per file.

# FACTS ABOUT THE EXISTING CODE (verified, binding)
- match() semantics: excludeNamePrefixes and namePrefix both use startsWith(ignoreCase=true),
  so name matching is CASE-INSENSITIVE. Any test asserting case sensitivity will fail.
- Confidence capping: a rule with neither manufacturerId nor serviceUuid (name-only) is forced
  to POSSIBLE regardless of rule.confidence.
- match() requires: for manufacturerId rules, obs.manufacturerData[id] must exist;
  for serviceUuid rules, the UUID must be in obs.serviceUuids (lowercased) OR appear as a
  serviceData key; then payload/mask byte checks run on the corresponding bytes.
- SignatureDatabase.uuid(short) builds "0000xxxx-0000-1000-8000-00805f9b34fb".

# EXISTING DEFAULT RULES (keep every one byte-identical, do not touch)
apple-airtag, apple-findmy, apple-findmy-earbuds, apple-findmy-family (all 0x004c Apple
payload variants), tile (feed), chipolo (fe33), pebblebee (fa25), samsung-smarttag (fd5a),
google-findhub (feaa). NOTE: no new Apple rule is needed — the existing 1219xx payload
conventions already cover the AirTag/FindMy/earbud split that Pigtail reimplements.

# TASK
1. FULL replacement of core-observation/src/main/kotlin/com/voxguardian/core/observation/SignatureDatabase.kt
   Keep the file header comment, classify(), match(), validate(), RemoteIdParser, uuid(), hex()
   unchanged. In bundledRules() append SIX new rules after google-findhub:

   a) samsung-findmobile: serviceUuid uuid("fd69"), category "tracker", source
      "https://github.com/benbaker76/Pigtail BleTracker.cpp", license "MIT",
      confidence POSSIBLE. (Samsung Find My Mobile; distinct from fd5a.)
   b) meta-glasses: manufacturerId = 0x01AB, category "wearable", source
      "https://github.com/benbaker76/Pigtail BleGlasses.cpp", license "MIT",
      confidence POSSIBLE. Label must mention Meta Ray-Ban and that a second Meta
      company id 0x058E is documented.
   c) essilor-glasses: manufacturerId = 0x0D53, category "wearable", same source/license,
      POSSIBLE. Label mentions EssilorLuxottica.
   d) snap-spectacles: manufacturerId = 0x03C2, category "wearable", same source/license,
      POSSIBLE.
   e) flipper-zero: namePrefix = "Flipper", category "hardware", source
      "BLE-Hound device classification", license "MIT", confidence POSSIBLE.
      (Presence is not malice — the evidence strings already say this.)
   f) esp32-devboard: namePrefix = "ESP32", category "hardware", source
      "BLE-Hound device classification", license "MIT", confidence POSSIBLE.

   DECISIONS comment at top: state that Pigtail is MIT (verified from vendor-repos/Pigtail/LICENSE),
   constants are passive-advertisement heuristics ported as data-only rules, name-only rules
   are capped to POSSIBLE by design, and no Apple rules were changed.

2. FULL replacement of core-observation/src/test/kotlin/com/voxguardian/core/observation/SignatureAndSchedulerTest.kt
   Keep ALL existing tests unchanged. Add new @Test methods:
   - samsung-findmobile rule matches a BLE observation with serviceUuids containing
     SignatureDatabase.uuid("fd69") — assert identification.ruleId and category.
   - meta-glasses matches manufacturerData mapOf(0x01AB to byteArrayOf(...)) — assert ruleId.
   - essilor matches 0x0D53, snap matches 0x03C2 — assert ruleIds.
   - flipper: observation named "Flipper Zero" matches; ALSO assert that a name of
     "flipper zero" (lowercase) MATCHES TOO (case-insensitive startsWith) — document this
     case-insensitivity in a comment.
   - negative: manufacturerData 0x1234 does not match meta-glasses.

# OUTPUT FORMAT (strict)
// FILE: <path> then a single fenced kotlin block per file. No prose outside blocks.
