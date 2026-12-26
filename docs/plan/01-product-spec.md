# 01 — Product Specification: Yet Another Study Tracker (YAST)

> **Status:** Locked v1.0 (100% Personal Offline-Only Solo Scope)  
> **App Name & Package ID:** `Yet Another Study Tracker` (**`YAST`**) · `com.nibanus.studytracker` *(package ID permanently preserved for seamless in-place updates)*  
> **Platform:** Android 12+ (`minSdk = 31`, `targetSdk = 36`, Native-first, **100% Offline-Only Forever**)  
> **Companion Plans:** `02-architecture-android.md` (Systems & Data), `03-design-system-ux.md` (Visuals, Motion & Haptics), `04-analytics-themes.md` (Deterministic Analytics & Theme Engine)

---

## 1. Product Vision & Anti-Bloat / Zero-AI Manifesto

### 1.1 Product Vision
Build a **precision Android study-timer and analytics instrument** inspired by what made YPT (Yeolpumta) genuinely indispensable—subject-level time tracking, 10-minute visual timelines, distraction-free focus sessions, deep study analytics, and rich aesthetic theming—while stripping out every source of bloat, lag, invasive OS policing, and monetization rot.

The app must feel like a flagship hardware-calibrated utility: **instant launch, locked 120Hz fluid spring physics, subtle tactile haptics, Apple-caliber restraint and typography, and rock-solid Android background reliability.**

### 1.2 Product-Level Quality Bar (SLAs)
| Dimension | Non-Negotiable Target |
|---|---|
| **Cold Start to Timer Running** | **< 1.0s** end-to-end (`< 300ms` cold start to interactive Today screen + 1 tap, or 1 tap directly from Home Screen Widget) |
| **Motion & Rendering** | Locked **120Hz** (`8.3ms` frame budget) on high-refresh Android; zero dropped frames scrolling 3+ years of logs |
| **Analytics Open Latency** | **< 50ms** from tab tap to rendered charts over 3+ years of local history |
| **Timer Integrity** | **Zero** phantom overnight hours, **zero** silently lost sessions on OEM battery kills/reboots, **zero** duplicated tasks across day rollovers |
| **Offline Autonomy** | **100% personal offline-only forever** — permanently zero `INTERNET` permission, zero servers; local SQLite is the sole source of truth |

### 1.3 Strict Anti-Bloat / Zero-AI Manifesto (Explicit Non-Goals)
Every proposed feature must survive this filter. The following are **permanent non-goals**:

1. **Zero AI / LLM Bullshit:**
   - No AI study coaches, AI motivation blurbs, AI auto-planners, AI chat assistants, or AI-generated themes/stickers/wallpapers.
   - No LLM network endpoints, no bundled on-device ML weights bloating APK size or RAM.
   - Every insight, forecast, and metric is **100% deterministic, auditable math**.
2. **Zero Ads, Virtual Currencies, or Dark Patterns:**
   - No startup interstitials, no banner ads, no "Flames" / coins / rewarded-ad loops, no streak-shaming push spam, no paywalling basic themes or user data exports.
3. **Zero Accounts, Zero Servers, Zero Cloud Sync (Offline-Only Forever):**
   - Permanently **zero `INTERNET` permission**, zero cloud backend, zero multi-device sync servers, and zero login walls.
   - First launch goes directly to usable subjects and timer—local SQLite WAL is permanently the sole source of truth, backed up exclusively via user-controlled local SAF files.
4. **Zero Social Features, Study Rooms, or Leaderboards:**
   - Permanently personal and solo: no social study rooms, no live presence sharing, no public or private leaderboards, no social feeds, and no cosmetic sticker shops competing with calm personal focus.
5. **Zero Unnecessary Background Overhead:**
   - No third-party ad/analytics tracking SDKs, no wake-locks when no timer is running.
6. **Zero App Blocking / Invasive Babysitting Permissions:**
   - YPT's "Allowed Apps" / OS-level app blocking is **permanently cut**.
   - Zero invasive Android surveillance or lock-down permissions (no accessibility monitoring, no app-usage polling, no draw-over-other-apps overlays, no installed-app list scanning). This is a pure, trustworthy study timer, analytics engine, and theme studio—never nannyware.

---

## 2. YPT Parity Matrix

Grounded in real YPT strengths and recurring Android user complaints (`r/yeolpumta` & Play Store reviews: startup ads, AI-slop themes, sluggish navigation, rigid 5:00 AM reset, background timer kills, phantom overnight logs, task duplication, sync stalls, and no raw data export).

| Capability Area | KEEP (Proven YPT Strengths) | RUTHLESSLY CUT (YPT Bloat & Failures) | ELEVATE BEYOND YPT (Our Differentiation) |
|---|---|---|---|
| **Core Timing** | Subject-based Stopwatch & Pomodoro; quick pause/resume; manual session add/edit/delete | Phantom overnight hours; silent background kills; sluggish start/stop sync delays | Add **Flowmodoro** (ratio-earned breaks) & **Countdown**; monotonic reboot-safe timer engine; seamless 1-tap mid-session subject switching; overtime continuation |
| **Taxonomy** | Custom color-coded subjects; daily/weekly subject totals | Flat-only cluttered subject lists with no secondary grouping | **Subjects + optional 1-level Sub-Topics + cross-cutting Tags** (`#past-paper`, `#lecture`) + session notes & archive state |
| **Day Boundary** | Late-night study counts toward the previous study day | Hardcoded 5:00 AM reset locked to registration timezone; rollover duplication glitches | **User-configurable Day-Reset Hour** (`00:00–06:00`, default `00:00` midnight) with atomic boundary splitting and DST/timezone resilience |
| **App Blocking ("Allowed Apps")** | *Intentionally cut (see Non-Goal #6)* | YPT's "Allowed Apps" app blocker, strict-mode launcher lockouts/penalties, invasive OS babysitting permissions (usage polling, overlays, app-list scanning) | Calm, distraction-free full-screen **Focus Mode** (with Calm OLED Dim) + **zero invasive system permissions** + single clean build with zero background policing overhead |
| **Timeline & Planner** | 24h visual timeline; 10-minute granular planner grid; subject-linked recurring Todos | Auto-duplicating/cloning yesterday's tasks; sluggish planner tab | **Planned vs. Actual** visual overlay *(v1.5)*; start timer directly from a Todo; explicit opt-in unfinished-task rollover (never silent cloning) |
| **Analytics** | Contribution calendar heatmap; Daily/Weekly/Monthly subject breakdowns; daily target rings | Sync-gated stats loading; superficial averages; screenshot-only "export" | **Deterministic Deep Stats**: Focus Quality (`Median`, `Longest`, `Pauses/hr`, `DWR >=25m/45m`) & 7d/30d Momentum *(v1.0)*; `24×7` Circadian Matrix, D-Day Burn-Up Forecast, Histogram & Subject Drift *(v1.5)*; 120Hz haptic-scrubbed charts |
| **Themes & UI** | High visual customization; dark mode; shareable aesthetic setups | AI-generated theme slop; sticker shops; cluttered multi-tab chrome; laggy transitions | **Tokenized JSON Theme Studio** (`.mottheme.json` & `MOT1:` text-code sharing in v1.0; QR in v1.5 — 100% free), smear-free dark ground + Pure OLED toggle, bounded glass/blur depth, 5 Timer Faces (*Swiss Minimalist*, *Chronometer Ring*, *Calm OLED Dim* [v1.0]; *Mechanical Split-Flap*, *Editorial Vertical* [v1.5]), tabular numerals (`tnum`), Apple-caliber spring morphs |
| **Goals & D-Day** | Exam D-Day countdowns on home & widgets | Guilt-inducing unbreakable streak counters | Multiple D-Days with **total-hour targets, simple daily-pace readout *(v1.0)*, & full Burn-Up forecast *(v1.5)***; humane **Rest Day** marking |
| **Data & Portability** | Reliable personal study history across device upgrades | Mandatory login; unstable cloud sync stalls; proprietary servers; zero CSV/SQLite export | **100% Offline Open Data First** (1-tap CSV, JSON, `.motbackup` / raw `.sqlite` backup & restore via Android SAF in v1.0 + scheduled local SAF auto-backups & CSV/YPT importer in v1.5) — zero servers and zero `INTERNET` permission forever |
| **Monetization & Feel** | Lightweight utility ethos of early YPT | Forced startup ads, "Flames" grinding economy, infinite ad-load freezes | **Zero ads, zero trackers, zero virtual currencies**; native Android performance + calibrated haptics |

---

## 3. Advanced Feature Set

### 3.1 Multi-Mode Precision Timer Engine
- **Stopwatch (Default):** Open-ended count-up tracking per subject. Supports pause/resume (each pause interval is stored separately to measure focus fragmentation) and instant mid-session subject switching.
- **Pomodoro:** Configurable focus / short-break / long-break durations and cycle count (e.g., `25/5/15 × 4` or `50/10`). Includes an optional **Overtime Mode** so the timer keeps counting focus time past `00:00` if the user is in deep flow, rather than cutting them off abruptly.
- **Flowmodoro *(v1.5)*:** Count-up focus with automatic proportional break calculation (configurable divisor, default `÷ 5`: e.g., `50m` focus → `10m` earned break, with optional min/max caps). Ending focus smoothly presents a 1-tap earned-break countdown.
- **Countdown:** Fixed duration block (e.g., `90m` mock exam) with optional pre-finish warning chime/haptic (e.g., 10m left) and optional overtime continuation.
- **Session Hygiene & Integrity:**
  - Minimum recordable duration threshold (default `15s`, configurable) discards accidental pocket taps cleanly.
  - Non-blocking optional quick-tag/note pill on session stop (auto-dismisses in 4s if ignored).
  - Full manual **Add / Edit / Split / Trim / Delete** of any session with immediate rollup recalculation.
  - Monotonic clock anchor + Foreground Service + reboot recovery + optional OEM Battery-Optimization Guide (deep-linking Samsung, Xiaomi/HyperOS, OnePlus/ColorOS, Pixel settings so timers survive aggressive OEM killers; technical design in `02-architecture-android.md`).

### 3.2 Subjects, Sub-Topics & Tags
- **Subjects:** Name, curated glyph/icon, WCAG-safe harmonious color swatch, optional daily/weekly target hours, drag-to-reorder, and **Archive** (hides from active timer list while keeping all historical analytics intact).
- **Sub-Topics (Optional 1-Level Child):** e.g., `Mathematics → Linear Algebra`, `Medicine → Pharmacology`. Never mandatory—tapping a Subject starts immediately; Sub-Topics can be picked before starting, switched mid-session, or assigned afterward.
- **Cross-Cutting Tags:** Lightweight labels (`#lecture`, `#problem-set`, `#anki`, `#revision`, `#mock-exam`) filterable across all subjects in Analytics.

### 3.3 Custom Day-Reset Hour
- Configurable **Study Day Start** from `00:00` to `06:00` in 30-minute increments (**default: `00:00` midnight**, `day_reset_minutes = 0`).
- Sessions crossing the boundary are split deterministically at the exact reset timestamp (e.g., `23:30–00:30` at default `00:00`, or `03:30–04:30` when set to `04:00 AM`, logs `30m` to Yesterday and `30m` to Today) without breaking the live running timer or duplicating records.
- Changing the reset hour prompts a clear choice: *Apply from tomorrow* or *Recompute historical days* (safe because raw UTC timestamps are preserved).

### 3.4 Deterministic Analytics (Zero AI)
*(Detailed formulas, canvas rendering, and query architecture live in `04-analytics-themes.md`.)*
- **v1.0 Core & Quality Views:**
  - Zoomable 24-hour Subject Timeline (with YPT-classic **10-Minute Grid** toggle), Daily / Weekly / Monthly / Yearly totals, Contribution Calendar Heatmap, Daily Target Rings.
  - **Focus Quality & Fragmentation:** Exact `Median` & `Longest` uninterrupted block, `Pauses/hr`, and Deep-Work Ratio (`DWR >= 25m` / `>= 45m`).
  - **Rolling Momentum:** `7-day` and `30-day` rolling averages & consistency metrics (with Rest Days excluded from penalty).
  - **D-Day Simple Daily-Pace Readout:** Required daily hours remaining vs. current rolling pace.
- **v1.5 Advanced Statistical Modules:**
  - **`24×7` Circadian Peak-Focus Matrix:** Hour-of-day × weekday intensity & deep-focus density heatmap.
  - **Full D-Day Burn-Up Forecast Chart:** Deterministic `[low, mid, high]` completion envelope and projected finish date.
  - **Session-Length Distribution Histogram:** 7 study-science duration bins (`<10m` through `90m+`).
  - **Subject Balance & Drift:** 100% stacked multi-week share trends and neglect detection.
  - **Clean Exportable Summary Cards:** One-tap static minimalist image card (typography + timeline/heatmap) with zero tacky stickers.

### 3.5 D-Day, Goals & Humane Streaks
- **D-Day Countdowns:** Track multiple target dates (`D-42`, `D-Day`, `D+3`) with optional cumulative hour target (e.g., `250h before Finals`), multi-subject linking, simple daily-pace readout *(v1.0)* / full Burn-Up Forecast chart *(v1.5)*, and pin-to-Home/Widget toggle.
- **Targets:** Global daily study target + optional per-subject weekly hour targets.
- **Humane Rest Days:** Ad-hoc **Rest Day** toggle in *v1.0* (plus scheduled weekly rest days in *v1.5*) so consistency tracking reflects real life without punishing recovery.

### 3.6 Todos & Visual Daily Planner
- **Subject-Linked Todos:** Fast checklist grouped by Subject (or flat Today view), supporting optional sub-topic link, priority flag, due date, and weekday recurrence (`Mon/Wed/Fri`).
- **Timer-Linked Execution:** One-tap Play button on any Todo starts the timer under its parent Subject and attaches the Todo to the session record.
- **Planned vs. Actual Timeline *(v1.5)*:** Drag-to-block planned study slots onto the 24h timeline and view actual logged blocks beside them.
- **Clean Rollover:** Unfinished todos from yesterday appear in a dismissible *"Yesterday's Unfinished (N)"* tray with 1-tap *Move to Today* or *Archive*—never silently duplicated.

### 3.7 Advanced Theme Studio
*(Full token schema and visual guidelines live in `03-design-system-ux.md` and `04-analytics-themes.md`.)*
- **6 Canonical Starter Themes (v1.0):**
  1. **Obsidian Studio** *(default dark — `#090A0D` smear-free scrolling ground + Pure OLED `#000000` toggle)*
  2. **Alabaster Paper** *(crisp daylight)*
  3. **Kyoto Washi** *(warm tactile parchment & matcha)*
  4. **Braun 1968** *(industrial Swiss minimalism)*
  5. **Midnight Library** *(deep navy nocturnal calm)*
  6. **Nordic Frost** *(cool architectural daylight)*
  - **Material You Dynamic Color** is an independent opt-in toggle (`OFF` / `ACCENT_ONLY` / `FULL_TONAL`), natively available in *v1.0* across 100% of supported Android 12+ (`minSdk = 31`) devices.
- **Core Live Theme Studio (v1.0) & Power Additions (v1.5):**
  - *v1.0:* Live interactive preview for surfaces (Pure OLED toggle, bounded glass/blur depth `<=20dp` on 3 floating chrome surfaces, corner radius & density), accent & 12-slot WCAG-safe harmonious subject palette, typography pairing, 3 v1.0 Timer Faces, Material You opt-in, and `.mottheme.json` file + `MOT1:` compact text-code sharing.
  - *v1.5:* Custom Photo Wallpaper + deterministic smart legibility scrim + OKLab accent extraction, scannable QR code sharing, CVD-safe chart hatching mode, and 2 additional Timer Faces.
- **5 Canonical Timer Faces:**
  - *v1.0:* **Swiss Minimalist** (default, tabular digits), **Chronometer Ring**, **Calm OLED Dim** (pure `#000000` burn-in-safe micro-orbit).
  - *v1.5:* **Mechanical Split-Flap**, **Editorial Vertical**.
- **Zero-Paywall Sharing:** 100% free export/import with zero account walls and zero AI assets.

### 3.8 Widgets, Quick Settings & Ongoing Notification
- **Home Screen Widgets (Jetpack Glance):**
  - *v1.0:* **`2×1` Quick-Start Pill (`YAST · Quick Timer`)** (1-tap start/pause last or pinned subject without opening full UI) and **`4×2` Today Command Center (`YAST · Today`)** (daily total, progress ring, pinned D-Day, quick subject launchers).
  - *v1.5:* **`4×2` / `4×3` Heatmap Widget** (contribution calendar consistency view).
- **Live Ongoing Notification:** Always-accurate chronometer (Android 16 Promoted Live Update compatible), subject color accent, quick actions (`Pause/Resume`, `Switch Subject`, `Stop`).
- **Quick Settings Tile *(v1.5)*:** Start last active subject or pause current session from the Android notification shade.

### 3.9 Open Data Portability & Local Backups
- **v1.0 Manual Export & Restore:**
  - **CSV Export:** Clean RFC 4180 tables (`sessions.csv`, `daily_summary.csv`) ready for Excel, Notion, Python, or R.
  - **JSON Export:** Full structured archive (subjects, sub-topics, tags, sessions, pause intervals, todos, D-days, themes).
  - **Lossless SQLite Backup/Restore:** Atomic `.motbackup` ZIP bundle and raw `.sqlite` snapshot for exact 1:1 restore across phones.
- **v1.5 Automation & Migration:**
  - **Scheduled Local Auto-Backup:** Nightly/weekly backup to any user-chosen Android SAF directory (pairs cleanly with Syncthing, Google Drive sync apps, or local storage—zero proprietary server lock-in).
  - **CSV / YPT Historical Data Importer:** Guided import for migrating students.

### 3.10 Permanently Excluded Scope (100% Personal & Offline-Only Forever)
- **Zero Server Sync / Zero Cloud Backend:** Multi-device cloud sync, remote sync relays, user accounts, and WebDAV/S3 network clients are **permanently cut**. YAST declares **zero `INTERNET` permission forever** (enforced on every build by `verifyManifestPermissions`).
- **Zero Social Study Rooms & Leaderboards:** Social study rooms, ambient live presence sharing, public/private rankings, and leaderboards are **permanently cut**. YAST is strictly a calm, personal solo study instrument.
- **User-Owned Local Portability:** Moving data across devices relies purely on open, verifiable local files (`.motbackup`, raw `.sqlite`, JSON, CSV) written/restored through Android SAF with zero network code inside the app.

---

## 4. Phased Scope & Release Milestones

| Phase | Goal | Included Scope | Explicit Deferrals & Permanent Cuts |
|---|---|---|---|
| **v1.0 MVP** *(Daily Driver)* | Beat YPT on speed, reliability, core focus workflow, and feel | • Core Timer Engine: Stopwatch, Pomodoro (w/ Overtime), Countdown<br>• Bulletproof Foreground Service, monotonic anchor, reboot recovery, Live Notification, OEM Battery-Optimization Guide<br>• Subjects + Sub-topics + Tags + 1-tap mid-session switching + Manual add/edit/split/delete<br>• Custom Day-Reset Hour (`00:00–06:00`, default `00:00` midnight) w/ boundary splitting<br>• Core UI/UX: Today/Timer Home, Persistent Active-Timer Pill → Full-Screen Focus Mode (w/ Calm OLED Dim), 120Hz springs & haptics<br>• 24h Timeline + 10-Minute Grid + Subject-linked Todos (weekday recurrence + clean rollover) + ad-hoc Rest Day toggle<br>• D-Day Counter + Daily/Subject Targets + simple D-Day daily-pace readout<br>• Core & Quality Analytics: Daily/Weekly/Monthly/Yearly views, Contribution Heatmap, Progress Rings, Focus Quality (`Median`, `Longest`, `Pauses/hr`, `DWR >=25m/45m`), Rolling 7d/30d Momentum<br>• Themes v1: 6 Canonical Starter Themes (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*), Core Live Theme Studio (surfaces/colors/type/3 v1.0 faces: *Swiss Minimalist*, *Chronometer Ring*, *Calm OLED Dim*), Material You opt-in, `.mottheme.json` + `MOT1:` text-code sharing<br>• Glance Widgets: `2×1` `YAST · Quick Timer` + `4×2` `YAST · Today` (w/ D-Day)<br>• Manual CSV, JSON, `.motbackup` ZIP & raw `.sqlite` Export/Restore | Flowmodoro, `24×7` Circadian Matrix, full D-Day Burn-Up Forecast chart, Session-Length Histogram, Subject Balance/Drift, Shareable Cards, *Mechanical Split-Flap* & *Editorial Vertical* faces, Custom Photo Wallpaper + Smart Scrim + OKLab Extraction, QR sharing, CVD hatching, Planned-vs-Actual overlay, `4×2`/`4×3` Heatmap widget, Quick Settings Tile, CSV/YPT importer, Scheduled SAF Auto-Backup *(app blocking, server sync, cloud backend, social study rooms & leaderboards permanently cut)* |
| **v1.5 Power Features** *(Offline Solo Mastery)* | Unmatched analytics depth, theme studio craft, and workflow automation | • **Flowmodoro** mode (proportional break calculator)<br>• **Advanced Analytics**: `24×7` Circadian Peak-Focus Matrix, full D-Day Burn-Up Forecast chart, Session-Length Distribution Histogram, Subject Balance & Drift, Shareable Study Summary Cards<br>• **Theme Studio Power**: *Mechanical Split-Flap* & *Editorial Vertical* faces, Custom Photo Wallpaper + Smart Scrim + OKLab Accent Extraction, QR code sharing, CVD-safe hatching mode<br>• **Planner Power**: Planned vs. Actual timeline overlay, planned weekly rest-day schedules<br>• **System & Migration**: `4×2`/`4×3` Heatmap widget, Quick Settings Tile, CSV/YPT Historical Data Importer, Scheduled Local SAF Auto-Backup | Server sync, cloud backend, accounts, social study rooms, leaderboards, ads, AI features, OS-level app blocking *(all permanently rejected — zero `INTERNET` permission forever)* |

### v1.0 Exit Criteria (Definition of Done)
1. Cold start to interactive Today screen `< 300ms`; cold start + tap to active timer `< 1.0s` measured on a mid-range Android test device.
2. **72-hour reliability soak test:** Zero lost seconds across screen-off hours, Doze mode, forced reboot mid-session, midnight / custom reset-hour boundary crossings, and rapid subject switching.
3. Zero jank (`> 99%` frames within budget) across Today, Timeline, Analytics (seeded with 3 years / ~4,000 synthetic sessions), and Focus Mode morph transitions.
4. Lossless round-trip verified: export SQLite/JSON → wipe app data → restore → exact session totals and analytics match to the second.

---

## 5. Core User Journeys

### Journey 1: Cold-Start to Active Timer in `< 1.0s`
1. **Entry A (App Icon):** User taps app icon → Warm/cold launch renders cached Today screen from local SQLite in `< 300ms` (no splash ad, no auth check, no network wait).
2. User taps the circular **Play** button on `Organic Chemistry` → Instant light tactile click (`< 16ms`), Foreground Service & Live Notification engage, persistent Active-Timer Pill springs into view with ticking tabular digits (`00:00:01`). Total elapsed from icon tap: **`~0.7–0.9s`**.
3. User optionally taps the pill (or pulls up) → Smooth shared-element spring morph into **Full-Screen Focus Mode** (burn-in-safe OLED dim activates after idle timeout).
4. **Entry B (Zero-Launch Widget Path):** User taps `Organic Chemistry` directly on the Home Screen Quick-Start Widget → Background Foreground Service starts immediately and posts Live Notification without even forcing full UI navigation (optional setting to open Focus Mode or stay on Home screen).

### Journey 2: Seamless Mid-Session Subject Switching
1. User is `38m 14s` into `Algorithms` inside Full-Screen Focus Mode (or browsing Timeline with the floating Active-Timer Pill visible).
2. User taps the current subject chip → Compact spring sheet / radial switcher rises showing active subjects (and optional sub-topics under each).
3. User taps `System Design` →
   - Engine atomically closes `Algorithms` at exact monotonic timestamp `T` and opens `System Design` at `T` (zero lost second, zero overlap).
   - Subtle detent haptic fires; accent tint and pill label crossfade fluidly at 120Hz.

### Journey 3: End-of-Day Review & Manual Correction
1. At `23:45` (or `01:45 AM` if configured with a custom `04:00 AM` day-reset), user opens the **Timeline & Analytics** view.
2. User checks the 10-Minute Grid and notices `Physics` ran `22m` too long while grabbing a snack.
3. User taps that session block → Scrubs end handle (or types exact time) with fine haptic ticks to trim `22m`, or hits **Split** to carve out the break interval.
4. Rollups recalculate in `< 20ms`; daily total, heatmap intensity, and deep-work ratio update live with animated tabular transitions.
5. User optionally checks unfinished Todos in the *"Carry to Tomorrow?"* prompt and locks their phone.

### Journey 4: Theme Customization & Sharing
1. User opens **Theme Studio** → Browses the 6 Canonical Starter Themes and selects *Obsidian Studio* as a base.
2. User adjusts accent color, optionally toggles Pure OLED `#000000`, sets floating-chrome blur to Low (`<=20dp`), picks the *Chronometer Ring* timer face, and previews live on the interactive Today / Focus / Insights preview at 120Hz.
3. User taps **Apply** (instant theme token hot-swap across the app, zero restart) and taps **Share Theme** → Exports a `.mottheme.json` file or copies a compact `MOT1:` text code (plus scannable QR code in *v1.5*) so a classmate can import the exact theme in 1 tap—no account, no store, no fees.

### Journey 5: Unexpected Reboot / Crash Recovery
1. User's battery dies or Android force-restarts mid-session (`start_wall_utc` and `start_monotonic_ms` were persisted to SQLite on session start + periodic heartbeat).
2. On device boot, `BootRecoveryReceiver` reconciles the persisted checkpoint in Room and posts a quiet recovery notification (never illegally launching an FGS from `BOOT_COMPLETED` on Android 15/16); when the user taps it or reopens the app:
   - An unobtrusive recovery banner offers: *"Unfinished `Physics` session started at 14:20 — Resume running / Trim to last heartbeat (15:08) / Discard."*
   - Zero silent data loss, zero corrupted 14-hour phantom logs.

---

## 6. Locked Product Decisions (Approved)

All 6 pre-implementation decisions have been **approved and locked** by the user:

| # | Decision | Status | Locked Specification |
|---|---|---|---|
| **1** | **App Name & `applicationId`** | **Approved & Locked** | **`Yet Another Study Tracker` (`YAST`)** / **`com.nibanus.studytracker`** *(launcher icon, widgets & notification channels use `YAST`; package ID unchanged for zero-loss in-place device updates)* |
| **2** | **Minimum Android API Level (`minSdk`)** | **Approved & Locked** | **`minSdk = 31` (Android 12+ only)** — drops API 26–30 legacy compat branches. Native `RenderEffect` blur, `VibratorManager`/`VibrationEffect.Composition` (with motor capability check), Material You Dynamic Color, and Android 12+ SplashScreen are baseline on 100% of devices (retaining Reduce Transparency / Power Save / Low-RAM blur fallbacks, `POST_NOTIFICATIONS` on API 33+, `POST_PROMOTED_NOTIFICATIONS` on API 36+, and `SCHEDULE_EXACT_ALARM` fallback on API 31+) |
| **3** | **Default Day-Reset Hour** | **Approved & Locked** | **`00:00` midnight (`day_reset_minutes = 0`)** — configurable `00:00–06:00` in 30m steps for late-night studiers; changing prompts *"Apply from tomorrow"* vs. *"Recompute historical days"* |
| **4** | **Flowmodoro Timing** | **Approved & Locked** | **v1.5** (v1.0 ships Stopwatch + Pomodoro w/ Overtime + Countdown) |
| **5** | **Licensing, Privacy & Offline Posture** | **Approved & Locked** | **100% Free / Personal / Offline-Only Forever** (zero billing SDKs, **permanently zero `INTERNET` permission**, zero server sync / cloud backend, zero social rooms or leaderboards, single clean Gradle variant, zero invasive permissions) |
| **6** | **Phase 0 Test Target** | **Approved & Locked** | **Physical 120Hz Android phone via USB / Wireless ADB** |
