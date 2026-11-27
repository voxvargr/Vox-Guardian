# ROLE
Senior Android engineer on Vox Guardian. Production Kotlin, no questions, DECISIONS comment per file.

# CRITICAL OUTPUT RULE
Emit ONLY a small ADDITIVE patch: new SignatureRule constructor lines and new @Test methods.
Do NOT redefine, restructure, or rename any existing type or function. Do NOT emit the parts
of the files you are not changing. Do NOT invent new classes, enums, or signatures.

# TARGET SYNTAX (verbatim, from the real codebase)
The existing rules list ends with:
    SignatureRule("google-findhub", "Google Find Hub protocol candidate", "tracker", AIRGUARD + "GoogleFindMyNetwork.kt", "Apache-2.0", serviceUuid = uuid("feaa"), payloadHex = "40", maskHex = "fe", minimumLength = 22, confidence = EvidenceClass.PROBABLE)
        )
SignatureRule is a data class in package com.voxguardian.core.model with fields:
  (id: String, label: String, category: String, source: String, license: String,
   manufacturerId: Int? = null, serviceUuid: String? = null, payloadHex: String? = null,
   maskHex: String? = null, payloadOffset: Int = 0, minimumLength: Int = 0,
   namePrefix: String? = null, excludeNamePrefixes: Set<String> = emptySet(),
   confidence: EvidenceClass = EvidenceClass.POSSIBLE, hardwareValidated: Boolean = false,
   firmware: String = "Unknown", enabled: Boolean = true)
EvidenceClass enum values: VERIFIED, PROBABLE, POSSIBLE, UNKNOWN.
Helper available in the same file: SignatureDatabase.uuid("xxxx") -> "0000xxxx-...".

# OUTPUT PART 1 — exactly six SignatureRule lines
Six lines to be appended before the closing ")" of bundledRules(), comma-separated,
matching the constructor syntax above exactly. Sources must be verbatim strings:
PIGTAIL_TRACKER = "https://github.com/benbaker76/Pigtail (src/BleTracker.cpp)"
PIGTAIL_GLASSES = "https://github.com/benbaker76/Pigtail (src/BleGlasses.cpp)"
BLEHOUND = "https://github.com/GH0ST3CH/BLE-Hound device classification"
license "MIT" for all six. Rules:
1. "samsung-findmobile", "Samsung Find My Mobile service candidate", "tracker",
   source PIGTAIL_TRACKER, serviceUuid = uuid("fd69"), confidence = EvidenceClass.POSSIBLE
2. "meta-glasses", label mentioning Meta Ray-Ban wearables AND that a second Meta company
   id 0x058E is documented, "wearable", source PIGTAIL_GLASSES,
   manufacturerId = 0x01AB, confidence = EvidenceClass.POSSIBLE
3. "essilor-glasses", "EssilorLuxottica-family wearable candidate", "wearable",
   source PIGTAIL_GLASSES, manufacturerId = 0x0D53, confidence = EvidenceClass.POSSIBLE
4. "snap-spectacles", "Snap Spectacles wearable candidate", "wearable", source PIGTAIL_GLASSES,
   manufacturerId = 0x03C2, confidence = EvidenceClass.POSSIBLE
5. "flipper-zero", "Flipper-format multi-tool candidate", "hardware", source BLEHOUND,
   namePrefix = "Flipper", confidence = EvidenceClass.POSSIBLE
6. "esp32-devboard", "ESP32 development board candidate", "hardware", source BLEHOUND,
   namePrefix = "ESP32", confidence = EvidenceClass.POSSIBLE

# TARGET TEST SYNTAX (verbatim helpers from the real test file)
Tests live in class SignatureAndSchedulerTest with this helper already present:
    private fun advertisement(payload: ByteArray, company: Int = 0x004c) =
        GuardianObservation(ObservationSource.BLE, manufacturerData = mapOf(company to payload))
GuardianObservation is in com.voxguardian.core.model; classify(obs) returns Identification?
with fields ruleId, label, category, confidence (EvidenceClass), hardwareValidated.
Name matching in match() is CASE-INSENSITIVE (startsWith ignoreCase=true) — a device named
"flipper zero" WILL match rule "Flipper".

# OUTPUT PART 2 — five new @Test methods, full method bodies only
Use the same style as existing tests (backtick names fine, assertEquals/assertNull).
1. samsungFindMobileServiceMatches: obs with serviceUuids = setOf(SignatureDatabase.uuid("fd69"))
   -> classify returns ruleId "samsung-findmobile", category "tracker".
2. glassesCompanyIdsMatchTheirFamilies: for (id, company) in listOf("meta-glasses" to 0x01AB,
   "essilor-glasses" to 0x0D53, "snap-spectacles" to 0x03C2): classify(advertisement(byteArrayOf(0x01), company))!!
   .ruleId equals id.
3. secondMetaCompanyIdIsDocumentedNotMatched: classify(advertisement(byteArrayOf(0x01), 0x058E))
   returns null with the BUNDLED rules (0x058E is documented in the label text only).
4. flipperNamePrefixIsCaseInsensitive: classify(BLE obs, name = "Flipper Zero") -> "flipper-zero";
   ALSO classify(name = "flipper zero") -> "flipper-zero" (assert both), with a comment noting
   match() uses ignoreCase=true.
5. unknownManufacturerDoesNotMatchGlasses: classify(advertisement(byteArrayOf(0x01), 0x1234)) is null.

# OUTPUT FORMAT (strict)
PART 1: a single fenced kotlin block containing only the six SignatureRule(...) lines, each
ending with a comma, with a one-line // comment above each naming its origin.
PART 2: a single fenced kotlin block containing only the five @Test methods.
No other output, no file headers, no prose outside the two blocks.
