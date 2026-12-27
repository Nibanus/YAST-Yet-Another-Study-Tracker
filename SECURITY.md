# Security & Privacy Policy

**Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`) is engineered from the ground up as a 100% local-first Android application with a minimal, auditable attack surface.

---

## Offline Security Posture

- **Zero `INTERNET` Permission (CI-Enforced):** YAST does not declare `android.permission.INTERNET` or any network state permission. Every push and pull request runs `:app:verifyDebugManifestPermissions` and `:app:verifyReleaseManifestPermissions` against the **merged** `AndroidManifest.xml` (catching transitive library declarations as well as app declarations) and fails the build if `INTERNET` or any of 9 other invasive permissions appear.
- **Zero Cloud Backup Extraction (`android:allowBackup="false"`):** Declared explicitly in `app/src/main/AndroidManifest.xml` so Android Auto Backup and ADB backup cannot silently copy your local SQLite database or preferences off-device.
- **Zero Third-Party Trackers or Telemetry SDKs:** No analytics, crash-upload, ad, attribution, or billing SDKs are bundled anywhere in the dependency graph (`gradle/libs.versions.toml`).
- **Scoped Local Storage Only:** All exports, restores, automatic backups, and custom ambient audio imports operate exclusively through Android's **Storage Access Framework (SAF)** (`OpenDocument` / `CreateDocument` / `OpenDocumentTree`) with zero broad external storage permissions.

---

## Local Backup, Restore & Import Defenses

Untrusted or corrupted files picked through Android SAF are treated as hostile input before they can ever touch the live Room database or app-private storage (`core/database/.../DataPortabilityService.kt`, `DataPortabilityCodec.kt`, and `app/.../CustomAudioImporter.kt`):

1. **Bounded SAF Stream Copy (`513 MB` Hard Cap):** Incoming restore streams are copied into an isolated staging folder inside `cacheDir` with a strict `513 MB` (`MAX_INCOMING_BACKUP_BYTES`: `512 MB` max SQLite payload + `1 MB` archive/manifest overhead) ceiling and a `256 KB` cap on `manifest.json`, preventing storage-exhaustion or zip-bomb attacks.
2. **Magic-Byte Format Detection & ZIP-Slip Validation:** Only verified `.motbackup` ZIP headers (`PK\x03\x04`) or 16-byte SQLite 3 headers (`SQLite format 3\0`) are accepted. Every ZIP entry path is canonicalized and verified to stay strictly within the staging directory before extraction, blocking directory traversal (`../`) payloads.
3. **SHA-256 Checksum & Schema Version Verification:** For `.motbackup` archives, the extracted `studytracker.sqlite` file is hashed with streaming `SHA-256` and matched against `manifest.json` (`BackupManifestV1.sha256`). Archives whose `schemaVersion` exceeds the app's supported Room schema version (`4`) are rejected cleanly.
4. **Read-Only SQLite Integrity & Schema Validation:** Before touching live data, the staged database is opened `OPEN_READONLY` and validated against:
   - `PRAGMA quick_check` (`ok`)
   - `PRAGMA user_version <= 4`
   - Presence of required core tables (`subjects`, `study_sessions`, `active_timer_state`)
5. **In-Place ACID `ATTACH DATABASE` Restore with Rollback Safety:** Verified data is copied into the live Room database inside a single `BEGIN IMMEDIATE` (`beginTransactionNonExclusive()`) transaction using `ATTACH DATABASE`, followed by `PRAGMA main.foreign_key_check` **before** `COMMIT`. Any SQL error or foreign-key violation rolls back the entire transaction atomically, leaving existing user data untouched and preserving Room's connection pool. Staging files are deleted in a `finally` block.
6. **Hardened Local Audio Imports:** User-imported ambient audio files (`CustomAudioImporter`) enforce a `30 MB` streaming limit, validate real container magic bytes (`MP3`, `OGG`, `WAV`, `M4A`, `FLAC`), sanitize display names, and write strictly to UUID-named files inside app-private `filesDir/custom_sounds/`.

---

## Supported Versions

| Version | Supported |
|---|---|
| `1.x` | :white_check_mark: Actively supported |
| `< 1.0` | :x: Not supported |

---

## Reporting a Vulnerability

If you discover a security issue — such as a restore parsing bug, path traversal, privilege/permission leak, SQLite injection vector, or R8/manifest regression — **please do not open a public GitHub issue**.

Instead, report it privately via **GitHub Security Advisories**:

- **Private Advisory Form:** [https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/security/advisories/new](https://github.com/Nibanus/YAST-Yet-Another-Study-Tracker/security/advisories/new)

Please include:
- A clear description of the vulnerability and potential impact
- YAST version, Android version, and device/emulator details
- Minimal steps to reproduce (or a crafted sample file/test case if applicable)
- Any suggested remediation if you have one in mind

We aim to acknowledge private reports promptly and coordinate a fix before public disclosure.
