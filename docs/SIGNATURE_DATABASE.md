# Local signature data

The database is local, versioned data. Bundled provenance is in `THIRD_PARTY_NOTICES.md`; none of the bundled rules has passed local physical hardware validation. Identity, recording capability and malicious intent are different claims. A database author cannot mark an imported rule independently hardware-verified.

## Plain import/export

JSON schema version 1 is an object with exactly `version` and `rules`. `rules` is an array of no more than 500 bounded rule objects. The plain payload is limited to 256 KiB. Use Export in the app for a full valid template. A minimal custom candidate looks like:

```json
{
  "version": 1,
  "rules": [{
    "id": "my-owned-test-device",
    "label": "Owned test wearable candidate",
    "category": "wearable",
    "source": "Local controlled test, device and firmware recorded separately",
    "license": "CC0-1.0",
    "serviceUuid": "00001812-0000-1000-8000-00805f9b34fb",
    "namePrefix": "OwnedTest",
    "confidence": "POSSIBLE"
  }]
}
```

This example is a test rule, not a real wearable signature. Imports replace the current rule set; export it first if desired. The previous data can be restored with Roll back. Individual rules can be disabled without deleting them. Imported hardware-validation claims are cleared and confidence is reduced to possible. Name-only matching never establishes a verified identity. Payloads, masks, offsets, UUIDs, categories, exclusions and provenance are validated before replacement.

## Authenticated offline updates

Signed import adds publisher authentication. Pin a publisher's ECDSA P-256 public key separately, in PEM `PUBLIC KEY` or Base64 X.509 SubjectPublicKeyInfo form. Compare the displayed SHA-256 key fingerprint through an independent trusted channel. Updates cannot embed or change this key. Do not accept a new key merely because it arrived alongside an update.

The signed envelope has exactly these fields:

```json
{"version":1,"payloadBase64":"BASE64_OF_EXACT_UTF8_DATABASE_JSON","signatureBase64":"BASE64_OF_DER_ECDSA_SIGNATURE"}
```

Sign the exact decoded payload bytes using `SHA256withECDSA`. No JSON canonicalization or newline normalization occurs. Verification happens before UTF-8 decoding and signature-rule parsing. Unknown/duplicate envelope fields, malformed UTF-8, oversized content, invalid curves/keys, altered payloads and wrong signatures are rejected. The database payload still must pass ordinary schema validation. Authenticated publisher data is not hardware validation and cannot execute code.

There is no automatic update URL, bundled publisher private key or network updater. Manual rollback is an explicit user action; signed imports do not provide a monotonic release-version/replay defense beyond the schema version. A future public distribution channel must define signed release sequence numbers, key rotation, revocation and rollback policy before automated updates are enabled.
