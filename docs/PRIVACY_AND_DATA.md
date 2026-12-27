# Privacy, Permissions & Open Data Portability

**Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`) treats your study history as strictly private local data that belongs exclusively to you. YAST has **zero servers**, **zero accounts**, **zero telemetry**, and **zero `INTERNET` permission** — enforced automatically in CI on every commit.

---

## 1. Zero-Network & Zero-Invasive Permissions Audit

### All 7 Declared Permissions (`app/src/main/AndroidManifest.xml`)

Every permission declared by YAST is minimal, auditable, and strictly tied to local study timing on your device:

| Permission | Why YAST Needs It |
|---|---|
| `android.permission.FOREGROUND_SERVICE` | Runs `TimerForegroundService` so an active study timer is not killed by Android background restrictions while you switch apps or lock your screen. |
| `android.permission.FOREGROUND_SERVICE_SPECIAL_USE` | Android 14+ foreground service type declaration (`specialUse`) required for a user-initiated continuous study chronometer. |
| `android.permission.POST_NOTIFICATIONS` | Displays the live ongoing chronometer notification (with Pause/Resume/Stop controls) and post-reboot recovery notices on Android 13+. Requested contextually only when you first start a timer; declining never blocks timing. |
| `android.permission.POST_PROMOTED_NOTIFICATIONS` | Enables Android 16 (API 36) **Promoted Live Updates** status-bar pill chips for an active timer when you grant promoted notification access. |
| `android.permission.RECEIVE_BOOT_COMPLETED` | Allows `BootRecoveryReceiver` to safely cap and finalize an active timer checkpoint in Room after a device restart (preventing phantom overnight sessions). Never starts a foreground service on boot. |
| `android.permission.VIBRATE` | Powers subtle, frame-synced tactile haptic feedback (`VibrationEffect.Composition`) for timer actions, switches, and goal milestones (toggleable in Studio). |
| `android.permission.SCHEDULE_EXACT_ALARM` | Optional exact timing for target countdown completion alerts on Android 12+, with graceful fallback if revoked. |

> **Component-level protection:** `YastQuickTimerTileService` also sets `android:permission="android.permission.BIND_QUICK_SETTINGS_TILE"` on its `<service>` declaration — this is a standard Android safeguard restricting tile binding exclusively to Android SystemUI, not an app-requested permission. Additionally, `<application android:allowBackup="false">` prevents silent Android Auto Backup / ADB extraction of local data.

### All 10 CI-Blocked Forbidden Permissions (`app/build.gradle.kts`)

The Gradle tasks `:app:verifyDebugManifestPermissions` and `:app:verifyReleaseManifestPermissions` (aggregated by `:app:verifyManifestPermissions`) parse the **final merged** `AndroidManifest.xml` — catching any transitive library dependency as well as app manifests — and fail the build if any of these 10 permissions appear:

1. `android.permission.INTERNET` — Permanently offline; zero network access
2. `android.permission.BIND_ACCESSIBILITY_SERVICE` — Zero screen reading or app-blocking hooks
3. `android.permission.PACKAGE_USAGE_STATS` — Zero app usage surveillance
4. `android.permission.SYSTEM_ALERT_WINDOW` — Zero floating overlays over other apps
5. `android.permission.QUERY_ALL_PACKAGES` — Zero installed-app scanning
6. `android.permission.USE_EXACT_ALARM` — Restricted policy permission never claimed
7. `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — Never nags for Doze whitelist exemptions
8. `android.permission.READ_EXTERNAL_STORAGE` — Uses Android SAF document pickers only
9. `android.permission.WRITE_EXTERNAL_STORAGE` — Uses Android SAF document creators only
10. `android.permission.MANAGE_EXTERNAL_STORAGE` — Never requests broad all-files access

You can run the audit locally anytime:

```bash
./gradlew :app:verifyManifestPermissions
```

Audit reports are written to `app/build/reports/manifest-permissions-debug-audit.txt` and `app/build/reports/manifest-permissions-release-audit.txt`.

---

## 2. Open Data Portability Formats

Your data is never locked inside proprietary cloud silos. All export and backup formats are available directly from **Studio → Data Portability** using Android's Storage Access Framework (SAF), and implemented in [`DataPortabilityCodec.kt`](../core/database/src/main/kotlin/com/nibanus/studytracker/core/database/export/DataPortabilityCodec.kt) and [`DataPortabilityService.kt`](../core/database/src/main/kotlin/com/nibanus/studytracker/core/database/export/DataPortabilityService.kt).

### 2.1 RFC 4180 CSV Exports (UTF-8, BOM-Free, CRLF)

All CSV exports follow strict RFC 4180 quoting and escaping so they open cleanly in Python (`pandas`), R, DuckDB, LibreOffice Calc, and Excel:

- **Sessions CSV** (all finalized non-deleted sessions):
  `session_id, study_day_key, start_iso8601, end_iso8601, timezone_id, subject_name, sub_topic_name, tags, timer_mode, active_seconds, paused_seconds, overtime_seconds, pause_count, longest_uninterrupted_seconds, is_manual, note, focus_feel`
- **Daily Summary CSV** (pivot-ready daily subject rollups enriched with check-in sleep/energy context):
  `study_day_key, date_iso, weekday, subject_name, active_seconds, paused_seconds, session_count, pause_count, deep_work_25m_seconds, deep_work_45m_seconds, longest_uninterrupted_seconds, energy_level, sleep_hours`
- **Daily Check-Ins CSV** (sleep, energy, notes, bedtime/wake times):
  `study_day_key, date_iso, energy_level, sleep_hours, note, bedtime_hhmm, wake_time_hhmm`

### 2.2 Full JSON Archive (`StudyTrackerExportV1`, `schemaVersion = 4`)

A human-readable, pretty-printed JSON snapshot defined in [`ExportModels.kt`](../core/model/src/main/kotlin/com/nibanus/studytracker/core/model/export/ExportModels.kt) containing:
- Envelope metadata (`schemaVersion = 4`, `appName`, `exportedAtUtcMs`, `exportedAtIsoUtc`)
- Core timing preferences (`dayResetMinutes`, `dailyTotalGoalSec`, `pauseMergeGraceSec`)
- Complete structured records: `subjects`, `subTopics`, `tags`, `sessions` (with nested `pauses` and `tagIds`), `todos`, `dDayGoals`, `restDays`, `customThemes` (`ThemeSpecV1`), `dailyCheckIns`, `habits`, and `habitLogs`.

### 2.3 Raw SQLite Snapshot (`VACUUM INTO`)

Executes SQLite's native transactional `VACUUM INTO` into a temporary file in `cacheDir` and streams a compacted, single-file `.sqlite` database (with zero WAL/SHM sidecar dependencies) straight to your chosen SAF destination — ready to query directly with `sqlite3` or any SQLite browser.

### 2.4 Verified `.motbackup` ZIP Archive & Optional Scheduled Auto-Backup

- **Archive Structure:** A standard ZIP file containing two entries:
  1. `manifest.json` (`BackupManifestV1`: `formatVersion = 1`, `appId`, `schemaVersion = 4`, `databaseFileName`, lowercase hex `sha256`, `sessionCount`, `subjectCount`, `customThemeCount`, `exportedAtUtcMs`)
  2. `studytracker.sqlite` (compacted `VACUUM INTO` snapshot matching the `sha256` digest)
- **Scheduled Local Auto-Backup (`AutoBackupScheduler` + `AutoBackupWorker`):**
  - Optionally select a local folder (or local sync folder such as Syncthing / Nextcloud local mount) via Android SAF `OpenDocumentTree` and pick a **Daily (1 day)** or **Weekly (7 days)** cadence.
  - Runs via Android WorkManager (`yast_auto_local_backup`) under `StorageNotLow` and `BatteryNotLow` constraints with zero storage or internet permissions.
  - Writes timestamped archives named `yast-auto-YYYYMMDD-HHMM.motbackup` and automatically rotates surplus managed `yast-auto-*.motbackup` files to retain the **newest 7 archives** (`BackupRotationPlanner.DEFAULT_MAX_RETAINED = 7`). Manual backups and unrelated files in the same folder are never modified or deleted.

---

## 3. Atomic In-Place Restore Safety

Restoring from either a `.motbackup` ZIP or a raw `.sqlite` file is designed so a corrupt, tampered, truncated, or incompatible file can **never** damage your live study database:

1. **Isolated Staging & Size Guard:** The incoming SAF stream is copied into a private temporary directory under `cacheDir` with a strict `513 MB` ceiling (`512 MB` DB payload + `1 MB` archive overhead; `256 KB` max manifest).
2. **Format, ZIP-Slip & Checksum Verification:** Leading magic bytes identify `.motbackup` ZIP vs. raw SQLite 3. ZIP paths undergo canonical directory-traversal checks; `manifest.json` is validated against the supported `schemaVersion <= 4`; and `studytracker.sqlite` must match `manifest.sha256` byte-for-byte.
3. **Read-Only SQLite Validation:** Before touching the live database, the staged file is opened read-only and verified via `PRAGMA quick_check` (`ok`), `PRAGMA user_version <= 4`, and presence of core tables (`subjects`, `study_sessions`, `active_timer_state`).
4. **In-Place ACID Transaction (`ATTACH DATABASE`):** All user tables are replaced inside a single `BEGIN IMMEDIATE` (`beginTransactionNonExclusive()`) transaction without closing Room's connection pool. `PRAGMA main.foreign_key_check` runs **before** `COMMIT` — any error or referential-integrity failure triggers a full `ROLLBACK`, leaving your existing database intact.
5. **Rollup Reconciliation & Live Refresh:** If the restored rollup metadata differs from your active `dayResetMinutes` preference, `RollupRebuilder.rebuildAll()` recalculates rollups immediately and `database.invalidationTracker.refreshVersionsAsync()` updates every open screen reactively. Staging files are always cleaned up in a `finally` block.
