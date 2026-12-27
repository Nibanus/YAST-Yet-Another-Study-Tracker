# Privacy, Permissions & Open Data Portability

**Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`) treats your study history as strictly private local data that belongs exclusively to you. YAST is **local-first** with **zero servers**, **zero accounts**, **zero telemetry**, **zero ads**, and **zero background network activity** — with `android:usesCleartextTraffic="false"` and an automated CI manifest audit blocking all 9 invasive Android permissions on every commit.

---

## 1. Local-First & Zero-Invasive Permissions Audit

### All 9 Declared Permissions (`app/src/main/AndroidManifest.xml`)

Every permission declared by YAST is minimal, auditable, and strictly tied to local study timing or explicit user-initiated calendar import on your device:

| Permission | Why YAST Needs It |
|---|---|
| `android.permission.INTERNET` | Used **strictly** for user-initiated, on-demand HTTPS iCal feed downloads (e.g., pasting a Google Calendar *Secret address in iCal format* inside *Import from Calendar*). Never called in the background; cleartext HTTP is disabled globally (`android:usesCleartextTraffic="false"`), with zero telemetry, trackers, or cloud accounts. |
| `android.permission.READ_CALENDAR` | Optional runtime permission requested **only** on demand when you explicitly choose **Phone Calendar** inside *Import from Calendar* to preview calendars already synced on your device. Declining never blocks the timer, habits, or `.ics`/`.zip`/URL import. |
| `android.permission.FOREGROUND_SERVICE` | Runs `TimerForegroundService` so an active study timer is not killed by Android background restrictions while you switch apps or lock your screen. |
| `android.permission.FOREGROUND_SERVICE_SPECIAL_USE` | Android 14+ foreground service type declaration (`specialUse`) required for a user-initiated continuous study chronometer. |
| `android.permission.POST_NOTIFICATIONS` | Displays the live ongoing chronometer notification (with Pause/Resume/Stop controls) and post-reboot recovery notices on Android 13+. Requested contextually only when you first start a timer; declining never blocks timing. |
| `android.permission.POST_PROMOTED_NOTIFICATIONS` | Enables Android 16 (API 36) **Promoted Live Updates** status-bar pill chips for an active timer when you grant promoted notification access. |
| `android.permission.RECEIVE_BOOT_COMPLETED` | Allows `BootRecoveryReceiver` to safely cap and finalize an active timer checkpoint in Room after a device restart (preventing phantom overnight sessions). Never starts a foreground service on boot. |
| `android.permission.VIBRATE` | Powers subtle, frame-synced tactile haptic feedback (`VibrationEffect.Composition`) for timer actions, switches, and goal milestones (toggleable in Studio). |
| `android.permission.SCHEDULE_EXACT_ALARM` | Optional exact timing for target countdown completion alerts on Android 12+, with graceful fallback if revoked. |

> **Component-level & transport protections:** `YastQuickTimerTileService` sets `android:permission="android.permission.BIND_QUICK_SETTINGS_TILE"` on its `<service>` declaration — a standard Android safeguard restricting tile binding exclusively to Android SystemUI, not an app-requested permission. `<application android:allowBackup="false" android:usesCleartextTraffic="false">` prevents silent Android Auto Backup / ADB extraction and blocks all unencrypted cleartext HTTP traffic at the OS layer.

### All 9 CI-Blocked Forbidden Permissions (`app/build.gradle.kts`)

The Gradle tasks `:app:verifyDebugManifestPermissions` and `:app:verifyReleaseManifestPermissions` (aggregated by `:app:verifyManifestPermissions`) parse the **final merged** `AndroidManifest.xml` — catching any transitive library dependency as well as app manifests — and fail the build if any of these 9 invasive permissions appear:

1. `android.permission.BIND_ACCESSIBILITY_SERVICE` — Zero screen reading or app-blocking hooks
2. `android.permission.PACKAGE_USAGE_STATS` — Zero app usage surveillance
3. `android.permission.SYSTEM_ALERT_WINDOW` — Zero floating overlays over other apps
4. `android.permission.QUERY_ALL_PACKAGES` — Zero installed-app scanning
5. `android.permission.USE_EXACT_ALARM` — Restricted policy permission never claimed
6. `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — Never nags for Doze whitelist exemptions
7. `android.permission.READ_EXTERNAL_STORAGE` — Uses Android SAF document pickers only
8. `android.permission.WRITE_EXTERNAL_STORAGE` — Uses Android SAF document creators only
9. `android.permission.MANAGE_EXTERNAL_STORAGE` — Never requests broad all-files access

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

---

## 4. Google Calendar Import Security Model

YAST's **Import from Calendar** workflow (accessible from **Settings → System → Import from Calendar** and **Studio → Data Portability → Import from Calendar**) is built for zero-login, one-shot local import with strict defense-in-depth (`IcsCalendarParser.kt`, `CalendarImportPlanner.kt`, `IcalUrlFetcher.kt`, `DeviceCalendarReader.kt`):

- **Zero Background Sync & Zero Cloud Accounts:** YAST never runs periodic calendar sync jobs, never uploads data back to Google, and never requires Google OAuth or Google Play Services sign-in. Network requests happen **exclusively** when you manually tap *Fetch & Preview* on a calendar URL you entered.
- **HTTPS-Only & OS-Level Cleartext Block:** `android:usesCleartextTraffic="false"` blocks cleartext HTTP globally. Before opening any socket, `IcsCalendarParser.validateAndNormalizeIcalUrl` normalizes `webcal://` to `https://` and rejects `http://`, `file://`, whitespace/control characters, and embedded URL credentials (`user@host`).
- **SSRF & Redirect Validation:** Private, local, and loopback targets are blocked (`localhost`, `.local`, IPv4 `0.0.0.0/8`, `10.0.0.0/8`, `127.0.0.0/8`, `169.254.0.0/16`, `172.16.0.0/12`, `192.168.0.0/16`, numeric/hex/octal IPv4 shorthands, and IPv6 `::`, `::1`, `fe80::/10`, `fc00::/7`, and IPv4-mapped private addresses). `HttpsIcalUrlFetcher` disables automatic redirects (`instanceFollowRedirects = false`), enforces `15 s` connect/read timeouts, allows at most `3` redirect hops, and **re-validates every resolved `Location` header** through `validateAndNormalizeIcalUrl` to prevent HTTPS→HTTP downgrades and SSRF redirects.
- **Hard 15 MB Streaming Cap & ZIP-Slip Protection:** Both HTTPS responses and SAF `.ics`/`.zip` files are read via `readStreamBounded` on `Dispatchers.IO` with a hard `15 MB` (`MAX_ICAL_BYTES`) memory ceiling. Google Calendar `.zip` archives reject path traversal entries (`..`, leading `/` or `\`, `:`, null bytes), cap entry counts at `256`, and enforce the `15 MB` limit across cumulative uncompressed bytes.
- **Bounded Recurrence & Session Safety:** RFC 5545 `RRULE` expansion is capped at `400` occurrences per event and `2,000` events total (`MAX_TOTAL_EVENTS`), while `CalendarImportViewModel` prevents all-day, zero-duration, or `>16h` events from being committed as fake study sessions. Local calendar reads (`DeviceCalendarReader`) request `READ_CALENDAR` strictly on demand and catch `SecurityException` cleanly if revoked.
