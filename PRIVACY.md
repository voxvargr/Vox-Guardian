# Privacy

Vox Guardian processes observations on the phone. It has no analytics, account system, history upload, cloud synchronization or automatic signature update requests. Core monitoring does not depend on Google Play Services. INTERNET permission supports only explicitly initiated authorized local-network inventory; there are no Internet service endpoints in the app.

Radio addresses are HMAC-SHA256 pseudonyms using a local Android Keystore key. Advertised device names, trusted network SSIDs, connection configuration and user labels can still be sensitive. Sensitive history/settings are AES-GCM encrypted in an atomically written no-backup file using a separate Keystore key. Raw manufacturer/service payloads are not retained. Location history is independently disabled by default; fresh passive fixes may still be used in memory for following analysis. No camera, microphone, continuous GPS or permanent wakelock is requested.

Routine observations expire after seven days and events after thirty days by default; both are configurable and bounded by storage limits. Explicitly saved events and user-created trust profiles remain until removed subject to disclosed local capacity limits. Android backup is disabled. A storage authentication/decryption failure preserves the file and pauses history processing; it does not silently reset the database.

Evidence exports are user initiated and contain event types, timestamps, confidence, severity and locally pseudonymous references. They exclude raw names, SSIDs, precise location and evidence strings that could contain identities. Diagnostic exports contain counters and API level without radio addresses. Any exported timestamp or pseudonym may still be sensitive; the user chooses the destination through Android's document picker.

Encrypted backups include private settings and history. They use AES-GCM and PBKDF2-HMAC-SHA256 with a fresh salt and 310,000 iterations; a passphrase of at least twelve characters is required. Keep the passphrase separately. Restore authenticates and validates bounded data before replacement. Locally keyed identifiers from another installation cannot establish continuity with that installation's different Keystore key; trust may need re-confirmation.

Erase local data removes the encrypted snapshot, local history and app-managed Keystore keys. Exported files and OS notifications are separate copies. Removing the app also removes its private storage; exported files remain where the user saved them.
