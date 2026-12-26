# 04 — Advanced Deterministic Analytics & Custom Theme Engine Specification

> **Document Scope:** Complete engineering, mathematical, rendering, storage, and UX specification for the two signature power-user pillars of **Nibanus's Study Tracker** (`com.nibanus.studytracker`):
> 1. **Pillar 1 — Advanced Deterministic Analytics** (YPT foundations elevated + rigorous statistical insights, zero LLMs/AI fluff, `<50ms` queries over 3+ years of logs, 120Hz custom Compose Canvas charts, open data portability).
> 2. **Pillar 2 — Advanced Custom Theme Studio** (tokenized JSON-serializable theme schema shareable via file/text code/QR, WCAG-safe OKLCH color engine, smart wallpaper scrim/accent extraction, modular Timer Face renderers, live 120Hz interactive editor, and a 6-theme curated starter pack).
>
> **Locked Baseline Decisions:** `minSdk = 31` (Android 12+ baseline — native `RenderEffect`, `VibratorManager`/`VibrationEffect.Composition`, and Material You Dynamic Color available on 100% of supported devices), `compileSdk = targetSdk = 36`, default day-reset boundary `00:00` midnight (`day_reset_minutes = 0`, configurable `0..360` in 30-min steps), Flowmodoro deferred to v1.5, 100% free/open-source local-first posture.
>
> **Integration Contract:** Designed for Native **Kotlin + Jetpack Compose + SQLite/Room** (see `02-architecture-android.md`) and adheres strictly to the physical motion, tabular typography (`tnum, lnum`), translucent material budgets, and `VibrationEffect.Composition` haptic grammar defined in `03-design-system-ux.md`.

---

## Core Engineering & Craft Mandates

| Principle | Hard Target / Rule |
|---|---|
| **Zero AI / Zero Black-Box Scores** | 100% deterministic, inspectable math. Never generate LLM "study advice," fake "AI focus grades," or opaque composite scores. Every metric displays its real unit (`h:mm`, `%`, `pauses/hr`, `days`) and clear formula. |
| **Analytics Cold-Open Latency** | **`< 50 ms`** end-to-end (SQLite rollup query + Kotlin stats + first Compose frame) on a 3-year dataset (`~11,000+` sessions, `~25,000+` segments). |
| **Chart Frame Budget** | **`< 4 ms`** per draw pass on 120Hz displays (`8.33 ms` total budget). Zero allocations inside `Canvas` draw lambdas; touch-scrubbing never triggers recomposition. |
| **Offline-First & Open Portability** | Zero network calls to render analytics or apply themes. Clean CSV, streaming JSON, and atomic `VACUUM INTO` SQLite backup/restore with zero vendor lock-in. |
| **Legibility Guarantee** | Every custom theme, wallpaper scrim, and per-subject color automatically passes **WCAG 2.1 AA** (`>= 4.5:1` text, `>= 3.0:1` large display/chart fills) via deterministic OKLCH lightness clamping. |
| **Strict Security Boundary** | Themes are pure declarative JSON data. Zero executable scripts, zero remote font/image URLs fetched on import. |

---

# PILLAR 1 — Advanced Deterministic Analytics (Zero AI Bullshit)

## 1.1 Logical Study-Day Boundary & Session-Splitting Model

Every analytics view operates on a **Logical Study Day** controlled by `day_reset_minutes` (**default `0` = `00:00` midnight**; configurable `0..360` in 30-min steps, i.e., `00:00–06:00`, so late-night studiers who regularly work past midnight—e.g., `23:30` to `02:15`—can opt into a `04:00 AM` reset boundary cleanly, aligned with `02-architecture-android.md`).

### Deterministic Mapping Formulas

Given an immutable UTC timestamp `tUtcMs`, the session's captured local `timezone_id` / `utc_offset_min` (or current `ZoneId` when recomputing), and `day_reset_minutes` $R \in [0, 360]$ (default `0`):

```kotlin
data class StudyDayCoordinate(
    val studyDayKey: Int,          // YYYYMMDD (e.g., 20261226), aligned with 02-architecture-android.md
    val epochDay: Int,             // LocalDate.toEpochDay().toInt() for O(1) calendar arithmetic
    val minuteOfStudyDay: Int,     // 0..1439 (at default R=0: 0 = 00:00, 1439 = 23:59; at custom R=240: 0 = 04:00, 1439 = 03:59)
    val studyHour: Int,            // 0..23 (= minuteOfStudyDay / 60, offset from reset hour)
    val clockHour: Int,            // 0..23 (actual local wall-clock hour, for Circadian Matrix)
    val isoWeekday: Int            // 1..7 (Monday = 1 .. Sunday = 7 of logical study day)
)

fun toStudyDayCoordinate(
    instant: Instant,
    zone: ZoneId,
    dayResetMinutes: Int
): StudyDayCoordinate {
    val local = instant.atZone(zone)
    val shifted = local.minusMinutes(dayResetMinutes.toLong())
    val logicalLocalDate = shifted.toLocalDate()
    val minuteOfStudyDay = shifted.hour * 60 + shifted.minute
    val studyDayKey = logicalLocalDate.year * 10_000 +
        logicalLocalDate.monthValue * 100 +
        logicalLocalDate.dayOfMonth
    return StudyDayCoordinate(
        studyDayKey = studyDayKey,
        epochDay = logicalLocalDate.toEpochDay().toInt(),
        minuteOfStudyDay = minuteOfStudyDay,
        studyHour = minuteOfStudyDay / 60,
        clockHour = local.hour,
        isoWeekday = logicalLocalDate.dayOfWeek.value
    )
}
```

### Edge-Case Guarantees

1. **Boundary-Crossing Sessions (e.g., `23:40 -> 00:30` at default `R = 0` midnight, or `03:40 -> 04:30` at custom `R = 240`):**
   - Per `02-architecture-android.md`, live sessions crossing `day_reset_minutes` split `study_sessions` atomically across day $D$ and day $D+1$ linked by a shared `split_group_id`.
   - At commit (or historical re-bucketing), the rollup projector deterministically decomposes `study_sessions` minus `session_pauses` (`> graceMs`) into `active_segments` across `day_reset_minutes`—creating exact sub-segments `[23:40:00, 24:00:00)` on day $D$ and `[00:00:00, 00:30:00)` on day $D+1$ (or at the user's configured custom boundary)—while preserving uninterrupted span continuity across `split_group_id` when computing `longest_uninterrupted_ms` and deep-work ratios (`DWR_25` / `DWR_45`) so a seamless 50-minute session crossing reset isn't falsely penalized as fragmented.
   - Result: No logical day can ever exceed `86,400,000 ms` (except a 25-hour DST fall-back day), and the 24-hour timeline terminates crisply at the bottom edge of day $D$ and resumes at the top edge of day $D+1$.
2. **DST Spring-Forward & Fall-Back:**
   - All duration totals derive strictly from monotonic/UTC `endUtcMs - startUtcMs` on active intervals—never `localEnd - localStart`.
   - On a 23h spring-forward day, the missing wall-clock hour renders as a subtle hatched unavailable slot (`DST +1h`) on the timeline. On a 25h fall-back day, overlapping repeated-hour blocks render side-by-side at 50% width with a `DST` micro-badge.
3. **Changing `day_reset_minutes` Later:**
   - Because raw UTC intervals + captured `timezone_id` live untouched in `study_sessions` and `session_pauses`, changing `day_reset_minutes` prompts the user with a preview (`"Re-bucketing 1,840 sessions from 00:00 to 04:00 AM reset..."`) and runs a single deterministic Room transaction regenerating all rollup tables in `< 350 ms`.

---

## 1.2 YPT Foundations Elevated

### 1.2.1 Zoomable 24-Hour Color-Coded Subject Timeline

YPT's 24-hour color timetable is beloved because it gives instant visual proof of *when* and *how steadily* a student worked. We elevate it with sub-minute precision, pause transparency, and fluid pinch-zooming.

- **Two Seamlessly Toggleable Presentations (Same Data Source):**
  1. **Structured 24×6 Timetable Grid (Elevated YPT Classic):**
     - `24` rows ordered from `day_reset_minutes` (default `00, 01, ..., 23`; or e.g. `04, 05, ..., 23, 00..03` when configured to `04:00 AM`) × `6` columns (`10-minute` cells).
     - Unlike legacy YPT's coarse binary coloring, each 10-minute cell renders **exact proportional horizontal sub-spans** with `2dp` pill caps, so a `09:03–09:08` block fills `30%–80%` of the `09:00–09:10` cell cleanly.
     - Micro-gaps (pauses within a session) appear as crisp unfilled slots inside a faint `1dp` session-envelope outline so breaks are immediately readable without clutter.
  2. **Continuous Zoomable Focus Ribbon (Pinch-to-Zoom 1× → 16×):**
     - Vertical or horizontal continuous 24-hour axis supporting two-finger pinch zoom (`scale ∈ [1f, 16f]`):
       - `1×` (Full 24h overview): Macro study blocks, color-coded by subject, daily first-start / last-end bracket markers.
       - `4×` (6-hour band): Session mode badges (`SW` Stopwatch / `PM` Pomodoro / `FM` Flowmodoro / `CD` Countdown) and sub-topic tag labels appear inline via opacity interpolation.
       - `12×–16×` (1-hour to 15-minute window): Minute-tick ruler, explicit pause cut-outs with exact pause durations (`-4m`), and tap-to-edit/split session support.
- **Interactive Touch-Scrubbing:**
  - Dragging along the timeline draws a `1dp` hairline cursor across the axis and updates the pinned header inspection bar at 120fps:
    `09:14:22 – 10:08:45 · Organic Chemistry (#Synthesis) · 51m 10s active · 3m 13s paused (2 pauses)`

### 1.2.2 Daily / Weekly / Monthly / Yearly Breakdowns

Unified range switcher (`Day | Week | Month | Year | Custom`) with shared-axis navigation (`< Prev` / swipe / date picker / `Today` snap pill):

- **Daily View:**
  - Hero metrics in `tnum`: Total Active Focus (`06:42:18`), Active Window Span (`08:15 – 22:40`), Desk Efficiency (`activeMs / (lastEnd - firstStart)`), Uninterrupted Longest Block (`01:18:00`).
  - Subject Breakdown: Segmented proportional bar + sorted subject list showing exact `HH:MM:SS`, share `%`, and delta vs trailing 7-day daily average for that subject.
  - **Exact Sum-to-100% Percentage Rounding (Hamilton / Largest-Remainder Method):** Guarantees displayed subject percentages (to `0.1%` or `1%`) always sum cleanly to `100.0%` rather than `99.9%` or `100.1%`.
- **Weekly View (Mon–Sun or Sun–Sat configurable):**
  - 7 stacked subject columns with crisp hairline horizontal goal line (`dailyGoalMinutes`).
  - Scrubbing any day column pops a breakdown card of every subject studied that day.
  - Summary ribbon: Weekly Total, Daily Avg, vs Previous Week (`+3h 18m · +9.4%`), Active Days (`6/7`), Peak Day.
- **Monthly View:**
  - Interactive Calendar Grid where each day cell displays:
    - Compact day number + `tnum` duration (`5h 40m` or `5.7h` compact mode)
    - Mini segmented progress ring or 4-tier heat fill colored by dominant subject (toggleable: *Total Intensity* vs *Dominant Subject*).
  - Tapping a date expands an inline day-summary drawer (without losing calendar context) or jumps straight into that day's 24h Timeline.
- **Yearly View:**
  - 12-month stacked subject bar chart + Full 52/53-week Contribution Heatmap + Annual Ledger (`Total Focus Hours`, `Total Sessions`, `Days Studied`, `Longest Streak`, `Deep-Work Hours >= 45m`, `Top 3 Subjects`).

### 1.2.3 Contribution Calendar Heatmap

- **Layout:** Horizontally scrollable 53-week × 7-day grid (snaps to current week on open; pinch or toggle to fit full 12 months in compact overview).
- **Color Scale:** 5 discrete perceptual tiers (`L0..L4`) generated in OKLCH from the active theme accent—or, when a user taps any **Subject Filter Chip**, instantaneously re-tinted in that subject's OKLCH ramp!
- **Two User-Selectable Intensity Modes:**
  1. **Goal-Relative (Default):**
     - `Tier 0`: `0 ms`
     - `Tier 1`: `(0%, 35%)` of `dailyGoalMs`
     - `Tier 2`: `[35%, 70%)` of `dailyGoalMs`
     - `Tier 3`: `[70%, 100%)` of `dailyGoalMs`
     - `Tier 4`: `>= 100%` of `dailyGoalMs` (with optional subtle inner border ring when `>= 125%`).
  2. **Adaptive Empirical Quartiles:** Computes $Q_1, Q_2, Q_3$ over non-zero study days in the active 365-day window so users without fixed daily goals still see crisp relative contrast.

### 1.2.4 Daily Target Progress Rings

- **Primary Goal Ring:** Smooth GPU-rendered circular arc (`StrokeCap.Round`) with subtle start-to-end tonal gradient in the theme accent color.
  - **Overflow Lap Rendering (`> 100%`):** When `progress > 1.0f`, the ring continues smoothly into a second lap with a soft drop-shadow behind the leading arc tip (Apple Activity Ring craft) and displays exact completion (`124% · +1h 12m over goal`).
- **Per-Subject Mini Rings (Optional Goal Allocations):** Users may set daily or weekly targets on individual subjects (e.g., `Calculus: 2h/day`, `Physics: 10h/week`). Rendered as clean `28dp` micro-rings beside each subject row with remaining countdown (`-24m left`).

---

## 1.3 Next-Level Statistical Insights (100% Deterministic Math)

All five analytical modules below run strictly in-memory on precomputed SQLite rollups and materialized active segments—zero heuristics disguised as "AI," zero network calls, zero mystery numbers.

### 1.3.1 Circadian Peak-Focus Matrix (24 × 7 Hour-of-Day × Weekday Heatmap)

Reveals a student's true biological rhythm—e.g., sharp mornings on weekdays, late-night focus on Fridays, and post-lunch dips around `14:00`.

- **Dimensions:** `7` columns (`Mon..Sun`, respecting week-start preference) × `24` rows (ordered from `day_reset_minutes` — default `00..23`, or custom reset hour so late-night study flows continuously without wrapping across midnight).
- **Selectable Lookback Window:** `30d` | `90d` (default) | `365d` | `All Time`, plus optional Subject Filter.
- **Exact Formulas:**
  Let $D_w$ be the set of all logical dates in the lookback window whose weekday is $w \in \{1..7\}$ (excluding future dates). For wall-clock hour $h \in \{0..23\}$:
  1. **Mean Focus Intensity (Primary View — minutes/hour, range `[0, 60]`):**
     $$\mu_{w,h} = \frac{\sum_{d \in D_w} \text{activeMin}(d, h)}{\max(1, |D_w|)}$$
     *(User toggle: **Active-Days Denominator** replaces $|D_w|$ with $|\{d \in D_w : \text{totalActiveMin}(d) > 0\}|$ so vacation weeks don't wash out weekday patterns.)*
  2. **Deep-Focus Density (Secondary Toggle — ratio in `[0, 1]`):**
     $$\rho_{w,h} = \frac{\sum_{d \in D_w} \text{deep25Min}(d, h)}{\max(\epsilon, \sum_{d \in D_w} \text{activeMin}(d, h))}$$
     Displayed only when slot sample count $\ge 3$ active occurrences (otherwise muted with `"Low sample"` hatch). Distinguishes *clock-time at desk* from *high-depth chronotype hours*.
- **Deterministic Peak-Window Detection (Circular 3-Hour Sliding Argmax):**
  Compute marginal hourly average $M(h) = \frac{1}{7} \sum_{w=1}^{7} \mu_{w,h}$, then circular 3-hour moving average:
  $$S_3(h) = \frac{1}{3} \sum_{k=0}^{2} M\big((h + k) \bmod 24\big), \quad h^* = \arg\max_{h \in \{0..23\}} S_3(h)$$
  Similarly detect trough window inside active wake hours (hours where $M(h) > 0.15 \cdot \max M$).
  - **UI Readout (Strictly Factual):** `"Peak 3h window: 09:00–12:00 (avg 42m/hr) · Secondary peak: 20:00–22:00 (avg 31m/hr) · Last 90d"`

### 1.3.2 Focus Quality & Fragmentation Metrics

Measures *how deeply* the student sustained attention, not just raw clock volume.

- **Uninterrupted Active Segment Definition:**
  Raw session active spans are merged across micro-pauses shorter than a configurable grace window $\tau_{\text{grace}}$ (default `15,000 ms` = 15s, preventing accidental tap-pause-resume from splitting a deep block). Every remaining continuous active span is an **Active Segment** $s_i$ with duration $x_i > 0$ (in ms). Let $S = \{s_1, \dots, s_n\}$ sorted ascending ($x_{(1)} \le \dots \le x_{(n)}$), and let $T_{\text{active}} = \sum_{i=1}^n x_i$.
- **Exact Deterministic Metrics:**
  1. **Median Uninterrupted Block ($Q_{50}$) & P90 Block ($Q_{90}$)** (Type-7 linear quantile interpolation, matching R/NumPy):
     $$p \in \{0.50, 0.90\}, \quad r = p(n - 1), \quad k = \lfloor r \rfloor, \quad f = r - k$$
     $$Q_p = x_{(k+1)} + f \cdot (x_{(k+2)} - x_{(k+1)})$$
  2. **Longest Uninterrupted Block:**
     $$L_{\max} = \max_{1 \le i \le n} x_i$$
  3. **Pause Frequency (Pauses per Active Hour):**
     $$\text{PauseFreq} = \frac{N_{\text{pauses}>\tau_{\text{grace}}}}{T_{\text{active}} / 3{,}600{,}000}$$
     *(Edge guard: displayed as `"—"` if $T_{\text{active}} < 15\text{ min}$ to avoid absurd small-denominator spikes like `48 pauses/hr` on a 1-minute test timer.)*
  4. **Deep-Work Ratios ($\text{DWR}_{25}$, $\text{DWR}_{45}$, plus custom threshold $T$):**
     $$\text{DWR}_T = \frac{\sum_{i : x_i \ge T} x_i}{T_{\text{active}}} \times 100\%$$
     Default thresholds: `25m` (Pomodoro standard) and `45m` (deep-flow standard), with a quick selector (`25m | 45m | 60m`).
  5. **Micro-Fragmentation Leak Ratio ($\text{MFL}_{10}$):**
     $$\text{MFL}_{10} = \frac{\sum_{i : x_i < 10\text{m}} x_i}{T_{\text{active}}} \times 100\%$$
     Quantifies how much study time was lost to short, choppy `<10m` bursts.
  6. **Context-Switch Rate:**
     $$\text{SwitchRate} = \frac{\sum_{j=2}^{m} \mathbb{I}[\text{subject}(e_j) \neq \text{subject}(e_{j-1}) \land \text{sameDay}(e_j, e_{j-1})]}{T_{\text{active}} / 3{,}600{,}000}$$
     Measures subject-hopping frequency per study hour.
- **Presentation:** Crisp 2×3 KPI Bento Grid with period-over-period delta pills (`Median 38m (+6m)`, `Longest 1h 24m`, `DWR ≥25m: 78.4%`, `DWR ≥45m: 51.2%`, `1.1 pauses/hr (-0.4)`, `Fragmentation <10m: 6.3%`).

### 1.3.3 Rolling 7-Day & 30-Day Momentum / Consistency Trends

Smooths noisy day-to-day swings into unmistakable trajectory and reliability signals.

Let $y_t \ge 0$ be total active study minutes on logical day $t$ (strictly zero-filled for every missing calendar day in the sequence).

- **Rolling Averages:**
  - **7-Day Simple Moving Average:** $\text{SMA}_7(t) = \frac{1}{7}\sum_{i=0}^{6} y_{t-i}$
  - **30-Day Simple Moving Average:** $\text{SMA}_{30}(t) = \frac{1}{30}\sum_{i=0}^{29} y_{t-i}$
  - **Optional 7-Day EWMA Overlay** ($\alpha = 0.25$): $\text{EWMA}_7(t) = 0.25\,y_t + 0.75\,\text{EWMA}_7(t-1)$
- **Momentum Ratio (Short vs Baseline):**
  $$R_{\text{mom}}(t) = \frac{\text{SMA}_7(t)}{\text{SMA}_{30}(t)} \quad (\text{computed when } \text{SMA}_{30}(t) \ge 5\text{ min})$$
  Displayed cleanly as `1.14× (+14% vs 30d baseline)` or `0.86× (-14% vs 30d baseline)`.
- **14-Day Linear Velocity Slope ($\beta_{14}$, OLS Closed Form):**
  Over $i \in \{0, 1, \dots, 13\}$ with $\bar{i} = 6.5$ and $\sum_{i=0}^{13}(i - \bar{i})^2 = 227.5$:
  $$\beta_{14} = \frac{\sum_{i=0}^{13} (i - 6.5)(y_{t-13+i} - \bar{y}_{14})}{227.5} \quad [\text{min/day per day}]$$
  Shows exact volume acceleration (e.g., `+6.2 min/day²` ramping up into finals).
- **Anti-Fragile Consistency Metrics:**
  1. **Consistency Rate ($\text{CR}_{30}$):**
     $$\text{CR}_{30} = \frac{|\{i \in [0..29] : y_{t-i} \ge \theta_{\text{active}}\}|}{30 - N_{\text{plannedRest}}}$$
     where $\theta_{\text{active}}$ defaults to `15 min` (configurable to daily goal) and `plannedRestWeekdays` (e.g. Sundays) are excluded from the denominator so intentional rest never punishes metrics!
  2. **Active-Day Steadiness (Coefficient of Variation, $\text{CV}_{30}$):**
     Over non-zero active days $A_{30} = \{y_{t-i} > 0\}$:
     $$\text{CV}_{30} = \frac{\sigma(A_{30})}{\mu(A_{30})}$$
     Low $\text{CV}$ (`< 0.30`) indicates rock-steady daily pacing; high $\text{CV}$ (`> 0.75`) flags boom-and-bust cramming.
  3. **Smart Streak Counter:** Tracks both **Current Active Streak** (respecting planned rest days) and **Goal-Hit Streak** (days meeting `>= 100%` of daily goal).
- **Chart Visual:** Dual-layer Compose Canvas showing translucent muted daily bars in the background + crisp `2dp` `SMA_7` curve (theme accent) + dashed `1.5dp` `SMA_30` baseline curve + soft positive/negative area fill between `SMA_7` and `SMA_30` (subtle green tint when accelerating above 30d baseline, soft amber tint when below).

### 1.3.4 D-Day Exam Pacing & Mathematical Forecast

Built for high-stakes exams (CSAT/Suneung, USMLE, Bar, CPA, JEE, Finals, Thesis Deadlines).

- **Inputs (Stored per `DDayGoal` in `dday_goals` + `dday_goal_subjects`):**
  - `title` (e.g., `"USMLE Step 1"`), `targetDateKey` (`YYYYMMDD`), `startDateKey` (`YYYYMMDD`)
  - `targetTotalHours: Double` (e.g., `600.0`, persisted as `target_total_sec`)
  - `linkedSubjectIds: Set<String>` (UUIDv7 subject IDs via `dday_goal_subjects`; empty = all subjects)
  - `plannedRestWeekdays: Int` (7-bit mask, e.g., Sunday off)
  - `paceWindowDays: Int` (`7`, `14` default, or `30`)
- **Exact Deterministic Equations:**
  - Let $D_{\text{rem}}$ be the count of non-rest logical days in $[\text{today}, \text{targetDate} - 1]$ (if today already exceeds today's required pace, count remaining partial-day headroom cleanly using today's completed hours inside $H_{\text{done}}$ and counting remaining study days from tomorrow + fraction of today, or simpler and fully transparent: include today in $D_{\text{rem}}$ and set $H_{\text{done}}^{\text{startOfToday}}$ for required pace while showing today's live progress bar against today's exact quota!).
    - Specifically, let $H_{\text{done}}$ = total completed hours from `startLogicalDate` through right now, and $H_{\text{today}}$ = hours logged today:
      - **Remaining Hours:** $H_{\text{rem}} = \max(0, H_{\text{target}} - H_{\text{done}})$
      - **Effective Remaining Study Days (including today if today is not a rest day):**
        - Today's daily quota fixed at start of logical day:
          $$P_{\text{req, today}} = \frac{\max(0, H_{\text{target}} - (H_{\text{done}} - H_{\text{today}}))}{\max(1, D_{\text{rem, inclToday}})}$$
        - Live updated required pace for remaining future days (tomorrow onward):
          $$P_{\text{req, future}} = \frac{H_{\text{rem}}}{\max(1, D_{\text{rem, exclToday}})}$$
        *(Why both? Fixing today's quota at start-of-day prevents the frustrating moving-goalpost effect while still updating tomorrow's required pace live as you outperform today!)*
  - **Observed Study-Day Pace ($P_{\text{obs}, k}$):**
    $$P_{\text{obs}, k} = \frac{\sum_{i=1}^{k} h_{\text{today}-i}}{\max(1, \text{studyDaysInWindow}(k))}$$
    *(Uses the last $k$ completed logical days so an unfinished current morning doesn't artificially drag down the pace!)*
  - **Pace Delta:** $\Delta P = P_{\text{obs}, 14} - P_{\text{req, today}}$
  - **Projected Cumulative Hours at D-Day & Deterministic Envelope:**
    $$\hat{H}_{\text{mid}} = H_{\text{done}} + P_{\text{obs}, 14} \cdot D_{\text{rem, exclToday}}$$
    $$\hat{H}_{\text{low}} = H_{\text{done}} + \min(P_{\text{obs}, 7}, P_{\text{obs}, 30}) \cdot D_{\text{rem, exclToday}}$$
    $$\hat{H}_{\text{high}} = H_{\text{done}} + \max(P_{\text{obs}, 7}, P_{\text{obs}, 30}) \cdot D_{\text{rem, exclToday}}$$
  - **Projected Target-Completion Date:**
    If $P_{\text{obs}, 14} > 0$: walk forward from tomorrow skipping `plannedRestWeekdays` for $N = \lceil H_{\text{rem}} / P_{\text{obs}, 14} \rceil$ study days to obtain exact $\hat{D}_{\text{hit}}$ and signed margin `daysEarlyOrLate = targetDate - hitDate`.
- **Phased Visual Delivery:**
  - **v1.0 MVP:** Compact **D-Day Daily Pace Readout Card** (`D-42 · 382/600h · Need 5.2h/d · 14d pace 4.8h/d`) powered by the exact equations above.
  - **v1.5 Power Analytics:** Full **Cumulative Burn-Up & Envelope Forecast Canvas Chart**:
    - Dashed diagonal ideal trajectory from `(startDate, 0h)` to `(targetDate, targetHours)`.
    - Solid actual cumulative step/area line up to `today`.
    - Dotted forecast ray from `today` to `targetDate` bounded by a subtle translucent forecast cone `[low, high]`, with exact horizontal target line and intersection marker.

### 1.3.5 Session-Length Distribution Histogram & Subject Balance / Drift View

1. **Session-Length Distribution Histogram:**
   - Default dataset: **Uninterrupted Active Segments** (with 1-tap toggle to **Full Session Totals**).
   - **Standard Study-Science Bins (7 Non-Uniform Buckets):**
     `[0–10m)`, `[10–20m)`, `[20–30m)`, `[30–45m)`, `[45–60m)`, `[60–90m)`, `[90m+)`
     *(Plus pinch/toggle into **Fine 5-Minute Uniform Bins** from `0m` to `120m+`.)*
   - **Dual Metric Mode:**
     - **By Block Count:** Frequency of blocks in each bucket.
     - **By Hours Contributed (Default — far more illuminating!):** Total focus time generated by each bucket, visually proving whether total study volume comes from deep `45–90m` blocks or fragmented `<20m` bursts.
   - **Annotations:** Vertical hairline rule at exact **Median** (`Q50`) and subtle accent threshold line at **Deep-Work Cutoff (`25m` / `45m`)**.
2. **Subject Balance & Drift View:**
   - **100% Normalized Stacked Weekly/Monthly Trend:** Shows proportional share of each subject across the last `8w`, `16w`, or `12m` (each bar/slice sums to 100%, with optional toggle to *Absolute Hours Stacked* so volume shifts aren't hidden).
   - **Subject Drift Delta Table (Current Window vs Prior Baseline, e.g., Last 14d vs Prior 30d):**
     $$\Delta p_i = p_i^{(\text{curr})} - p_i^{(\text{base})} \quad [\text{percentage points, pp}]$$
     Example: `Algorithms: 34.2% (+11.4pp ↑)` · `Linear Algebra: 11.8% (-8.6pp ↓)`.
   - **Deterministic Neglect & Target-Allocation Tracker:**
     - Tracks `daysSinceLastSession` per active (non-archived) subject; surfaces a quiet, factual pill (`"No sessions in 9d"`) when exceeding user-configurable threshold (default `7d`).
     - If user assigns optional exam subject weights ($w_i$, summing to `100%`), renders a crisp **Diverging Allocation Bar** showing `actualShare - targetWeight` (`-9.2pp · 3h 40m behind target share`).

---

## 1.4 Concrete Kotlin Analytics Data Models

All UI-bound state objects are `@Immutable` with primitive arrays or `kotlinx.collections.immutable.ImmutableList` so Jetpack Compose skips recomposition cleanly.

```kotlin
@Immutable
data class AnalyticsSnapshot(
    val range: AnalyticsRange,
    val generatedAtEpochMs: Long,
    val summary: PeriodSummary,
    val subjectBreakdown: ImmutableList<SubjectSlice>,
    val dailySeries: ImmutableList<DailyPoint>,
    val focusQuality: FocusQualityMetrics,
    val momentum: MomentumMetrics,
    val histogram: DurationHistogram
)

@Immutable
data class PeriodSummary(
    val totalActiveMs: Long,
    val totalPauseMs: Long,
    val sessionCount: Int,
    val activeDaysCount: Int,
    val totalDaysInRange: Int,
    val priorPeriodActiveMs: Long,        // For exact delta calculation
    val deltaPercent: Float?,             // Null when priorPeriodActiveMs == 0
    val longestUninterruptedMs: Long,
    val dailyGoalMs: Long
)

@Immutable
data class SubjectSlice(
    val subjectId: String,                // UUIDv7 TEXT PK (aligned with 02-architecture-android.md)
    val name: String,
    val colorSlotIndex: Int,              // Maps to active theme's WCAG-safe subject palette
    val customHexOverride: String?,       // Optional explicit color
    val activeMs: Long,
    val sharePercentTenths: Int,          // e.g., 342 = 34.2%, guaranteed sum == 1000 via Hamilton method
    val priorSharePercentTenths: Int?,    // For subject drift delta (pp)
    val daysSinceLastStudied: Int
)

@Immutable
data class CircadianMatrixModel(
    val lookbackDays: Int,
    val dayResetHour: Int,                // Row 0 starts at dayResetHour
    val activeDaysOnly: Boolean,
    // Flattened 7 * 24 = 168 array indexed as [weekdayIdx * 24 + displayRowIdx]
    val meanMinutesPerCell: FloatArray,
    val deepWorkRatioPerCell: FloatArray,
    val sampleCountPerCell: IntArray,
    val maxMeanMinutes: Float,
    val peak3hStartHour: Int?,            // Wall-clock hour 0..23
    val peak3hAvgMinutesPerHour: Float
)

@Immutable
data class FocusQualityMetrics(
    val segmentCount: Int,
    val medianBlockMs: Long,
    val p90BlockMs: Long,
    val longestBlockMs: Long,
    val pausesPerFocusHour: Float?,       // Null if totalActiveMs < 15 min
    val deepWorkRatio25: Float,           // 0f..1f
    val deepWorkRatio45: Float,           // 0f..1f
    val microFragmentationRatio10: Float, // 0f..1f (< 10 min)
    val contextSwitchesPerHour: Float?
)

@Immutable
data class MomentumMetrics(
    val sma7Minutes: Float,
    val sma30Minutes: Float,
    val ewma7Minutes: Float,
    val momentumRatio: Float?,            // sma7 / sma30 when sma30 >= 5f
    val slope14MinPerDaySq: Float,        // OLS 14-day trend slope
    val consistencyRate30: Float,         // 0f..1f (excluding planned rest days)
    val coefficientOfVariation30: Float?, // Lower = steadier rhythm
    val currentActiveStreakDays: Int,
    val currentGoalStreakDays: Int
)

@Immutable
data class DDayForecastModel(
    val goalId: String,                   // UUIDv7 TEXT PK (aligned with dday_goals)
    val title: String,
    val targetStudyDayKey: Int,           // YYYYMMDD
    val remainingCalendarDays: Int,
    val remainingStudyDaysExclToday: Int,
    val targetTotalHours: Double,
    val completedHours: Double,
    val todayCompletedHours: Double,
    val requiredDailyHoursToday: Double,
    val requiredDailyHoursFuture: Double,
    val observedPace7d: Double,
    val observedPace14d: Double,
    val observedPace30d: Double,
    val projectedHoursAtDDayMid: Double,
    val projectedHoursAtDDayLow: Double,
    val projectedHoursAtDDayHigh: Double,
    val projectedHitStudyDayKey: Int?,    // YYYYMMDD; null if observedPace14d <= 0
    val daysAheadOrBehind: Int?           // + = early, - = late
)

@Immutable
data class DurationHistogram(
    val bucketLabels: ImmutableList<String>,  // ["<10m", "10-20m", "20-30m", "30-45m", "45-60m", "60-90m", "90m+"]
    val blockCounts: IntArray,
    val totalMinutesPerBucket: FloatArray,
    val medianMinutes: Float,
    val deepWorkThresholdMinutes: Int
)
```

---

## 1.5 Custom 120Hz Canvas Rendering, Scrubbing & Haptic Specification

Third-party Android charting wrappers frequently drop frames during scrolling/scrubbing, reallocate `Paint`/`Path` per frame, and ignore design tokens. Every chart in **Nibanus's Study Tracker** is built as a lightweight, zero-allocation **Jetpack Compose `Canvas` (`drawWithCache` + `drawBehind`)** engine.

### 1.5.1 Two-Layer Zero-Recomposition Pipeline

```
State Changes (Data / Theme / Range) ──▶ Modifier.drawWithCache { ... }
                                            • Precomputes bar Rects, bezier Paths, heatmap cell colors
                                            • Pre-measures axis labels via TextMeasurer (cached TextLayoutResult)
                                            • Builds reusable Paint / Brush instances
                                            • ZERO allocations inside onDrawBehind!
                                                      │
120Hz Pointer Scrub / Spring Anim ─────▶ Draw-Phase-Only State Read (Float / Int offset)
                                            • Skips Composition & Layout phases completely
                                            • Draws scrub hairline, active dim mask, & animated progress
                                            • Frame draw cost: 1.2–2.8 ms on mid-range Snapdragon/Dimensity
```

- **State Isolation Rule:** Touch coordinates (`scrubX: MutableFloatState`, `activeIndex: MutableIntState`) are read **strictly inside `drawBehind` / `graphicsLayer` lambdas**—never passed as plain parameters to `@Composable` functions that would recompose the chart tree 120 times per second.

### 1.5.2 Touch-Scrubbing & Scroll Disambiguation

Charts sit inside a vertically scrolling Analytics Hub (`LazyColumn`), so accidental scrub hijack must never break scrolling:

1. **Instant Scrub vs Scroll Disambiguation (Apple Health / Stocks Gesture Contract, aligned with `03-design-system-ux.md`):**
   - For **dedicated single-axis charts** inside a vertical `LazyColumn`:
     - Movement starts with an **`8dp` directional slop** check: if $|\Delta y| > 1.25 |\Delta x|$, yield immediately to vertical `LazyColumn` scroll.
     - If user holds stationary for `110 ms` (`ViewConfiguration` quick-press) OR moves horizontally ($|\Delta x| > 1.25 |\Delta y|$), engage **Scrub Lock** (`consume()` pointer changes, fire initial engagement tick, lock vertical scroll until pointer-up).
   - For **2D grids** (24×7 Circadian Matrix, 53×7 Heatmap): tap highlights immediately on pointer-down; `120 ms` press-hold engages continuous 2D finger glide across cells without scrolling the page.
2. **Active Focus Highlight & Sibling Dimming:**
   - When scrubbing index $i$: bar/cell $i$ draws at full `1.0f` alpha with subtle `+1.5dp` luminous outline or brightness lift; non-selected bars dim smoothly (`alpha = 0.38f`) via a single draw-phase overlay multiplier so the user's eye locks effortlessly onto the inspected data point.
3. **Floating Inspection Tooltip (Never Covered by Thumb):**
   - Pinned inside a dedicated top inspection header slot above the chart plot area (matching Apple Stocks / Apple Fitness—zero thumb occlusion, zero layout shift) OR floats `18dp` above the top edge of the chart tracking `scrubX` horizontally with a critically damped spring (`dampingRatio = 1.0f, stiffness = 950f`) and clamped cleanly within `[8dp, chartWidth - tooltipWidth - 8dp]`.
   - Rendered with the active theme's elevated glass/surface token (`<= 20.dp` blur cap), `0.5dp` hairline border, and strict `fontFeatureSettings = "tnum, lnum"` so numeric digits never jitter left/right while scrubbing!

### 1.5.3 Synchronized Tactile Haptic Ticks

Every discrete bucket transition during scrubbing fires a frame-synchronized haptic impulse (`same frame` as the highlighted bar/cell moves), aligned with `03-design-system-ux.md`. Because `minSdk = 31` (Android 12+), `VibratorManager` + `VibrationEffect.Composition` is baseline on 100% of supported devices; we check `vibrator.areAllPrimitivesSupported(...)` at startup and fall back cleanly to `HapticFeedbackConstants` only on hardware motors lacking primitive support:

| Scrub Event | Android 12+ Baseline (`minSdk 31`, `VibrationEffect.Composition`) | Hardware Motor Fallback (`!areAllPrimitivesSupported`) | Rate Limit |
|---|---|---|---|
| **Scrub Engage (Lock-In)** | `PRIMITIVE_LOW_TICK` (`scale = 0.45f`) | `HapticFeedbackConstants.LONG_PRESS` | Once per gesture |
| **Bucket / Day / Cell Step** | `PRIMITIVE_LOW_TICK` (`scale = 0.35f`) | `CLOCK_TICK` (or `SEGMENT_FREQUENT_TICK` API 34+) | Min `24 ms` cooldown |
| **Goal >= 100% / Peak Detent** | `PRIMITIVE_CLICK` (`scale = 0.55f`) | `CONTEXT_CLICK` | Min `45 ms` cooldown |
| **Zero-Data Cell Cross** | `PRIMITIVE_LOW_TICK` (`scale = 0.18f`) | Silent (avoid buzzing empty days) | Min `35 ms` cooldown |
| **Range Switch (`Day/Week/Month`)** | `PRIMITIVE_CLICK` (`scale = 0.40f`) | `KEYBOARD_TAP` | Once per switch |

- Respects system haptic settings (`Settings.System.HAPTIC_FEEDBACK_ENABLED`) and in-app Haptics toggle.

### 1.5.4 Smooth Range & Filter Transitions

- Switching `Day → Week → Month → Year` or tapping a **Subject Filter Chip** animates geometry transitions (`barHeightFraction`, `ringSweepAngle`, `heatmapCellAlpha`) via `Animatable` with critically damped spring physics:
  - Standard data morph: `spring(dampingRatio = 1.0f, stiffness = 400f)` (~260–320ms settle, zero bouncy distraction on analytical data).
  - Progress ring fill on initial load: `spring(dampingRatio = 0.92f, stiffness = 240f)` (subtle weighted finish).
  - Reduced Motion (`ANIMATOR_DURATION_SCALE == 0f` or Accessibility Reduced Motion): replaces morphs with an instant `120 ms` linear opacity cross-fade or direct snap.

---

## 1.6 Query & Rollup Performance Strategy (`< 50 ms` Over 3+ Years)

### Workload Reality Check

| User Profile | Span | Sessions | Active Segments | Raw Table Size | Rollup Table Size |
|---|---|---|---|---|---|
| Daily Driver | 1 year | ~2,500 | ~5,500 | ~1.4 MB | ~240 KB |
| Power Exam Candidate | 3 years | ~11,000 | ~25,000 | ~6.2 MB | ~820 KB |
| Extreme Archive | 5 years | ~22,000 | ~55,000 | ~13.5 MB | ~1.6 MB |

Scanning raw sessions + joining pauses + computing timezone day-reset boundaries on every Analytics open would take `300–900 ms`. Instead, we maintain **four tiny precomputed rollup tables updated atomically inside the same Room `@Transaction`** whenever any session is completed, edited, merged, split, or deleted (incremental write cost `< 1.5 ms`).

### SQLite Engine Configuration (Room `onConfigure` / `onOpen`)

```sql
PRAGMA journal_mode = WAL;            -- Non-blocking concurrent reads during active timer checkpoints
PRAGMA synchronous = NORMAL;          -- Safe with WAL, 3-5x faster commits than FULL
PRAGMA temp_store = MEMORY;           -- Window functions & GROUP BY temp B-trees stay in RAM
PRAGMA cache_size = -16000;           -- 16 MB page cache (holds entire 5-year rollup DB hot in RAM)
PRAGMA mmap_size = 67108864;          -- 64 MB memory-mapped I/O for near-zero syscall reads
PRAGMA foreign_keys = ON;
```

### Precomputed Analytics Schema (SQLite / Room DDL — Aligned with `02-architecture-android.md`)

*(Source-of-truth tables `subjects`, `study_sessions`, `session_pauses`, `dday_goals`, and `themes` use `TEXT` UUIDv7 primary keys and `study_day_key` (`YYYYMMDD` integer) as defined in `02-architecture-android.md`. Below are the exact analytics rollup projections extending `daily_subject_rollups` & `hourly_activity_rollups` plus companion segment/histogram tables for sub-50ms analytics.)*

```sql
-- 1. Materialized Uninterrupted Active Segments (pre-split at day_reset_minutes & pauses > grace_ms)
-- Powers: 24h Zoomable Timeline (<2ms), Exact Median/P90 (<8ms)
CREATE TABLE active_segments (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id          TEXT    NOT NULL REFERENCES study_sessions(id) ON DELETE CASCADE,
    subject_id          TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    study_day_key       INTEGER NOT NULL, -- YYYYMMDD (e.g., 20261226)
    start_utc_ms        INTEGER NOT NULL,
    end_utc_ms          INTEGER NOT NULL,
    duration_ms         INTEGER NOT NULL, -- end_utc_ms - start_utc_ms (strictly > 0)
    start_minute_of_day INTEGER NOT NULL, -- 0..1439 relative to day_reset_minutes
    end_minute_of_day   INTEGER NOT NULL, -- 1..1440 relative to day_reset_minutes
    is_deep_25          INTEGER NOT NULL, -- 1 if duration_ms >= 1500000 else 0
    is_deep_45          INTEGER NOT NULL  -- 1 if duration_ms >= 2700000 else 0
);

CREATE INDEX idx_segments_day_timeline
    ON active_segments(study_day_key, start_minute_of_day, subject_id);

CREATE INDEX idx_segments_day_duration
    ON active_segments(study_day_key, duration_ms);

CREATE INDEX idx_segments_session
    ON active_segments(session_id);

-- 2. Daily Subject Rollups (~4,400 rows for 3 years; ~380 KB total)
-- Extends 02-architecture-android.md's daily_subject_rollups with segment_count & micro_under_10_ms
-- Powers: Heatmap, Daily/Weekly/Monthly/Yearly breakdowns, Rolling 7d/30d Momentum, D-Day Pacing, Subject Drift
CREATE TABLE daily_subject_rollups (
    study_day_key            INTEGER NOT NULL, -- YYYYMMDD
    subject_id               TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    total_active_ms          INTEGER NOT NULL,
    total_paused_ms          INTEGER NOT NULL,
    session_count            INTEGER NOT NULL,
    pause_count              INTEGER NOT NULL, -- Only pauses > grace_ms
    segment_count            INTEGER NOT NULL, -- Uninterrupted active spans
    longest_uninterrupted_ms INTEGER NOT NULL,
    deep_work_ms_25m         INTEGER NOT NULL,
    deep_work_ms_45m         INTEGER NOT NULL,
    micro_under_10_ms        INTEGER NOT NULL, -- Sum of fragmented spans < 10m
    first_start_utc_ms       INTEGER NOT NULL,
    last_end_utc_ms          INTEGER NOT NULL,
    updated_at_ms            INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, subject_id)
);
-- Standard Room @Entity(primaryKeys = ["study_day_key", "subject_id"]) — no WITHOUT ROWID hack needed.
CREATE INDEX idx_rollup_subject_day
    ON daily_subject_rollups(subject_id, study_day_key);

-- 3. Hourly Activity Rollups (~6,500 rows for 3 years; ~480 KB total)
-- Extends 02-architecture-android.md's hourly_activity_rollups with subject_id & deep_work_ms_25m
-- so the 24x7 Circadian Peak-Focus Matrix supports both global and subject-filtered Deep-Focus Density (<6ms)
CREATE TABLE hourly_activity_rollups (
    study_day_key    INTEGER NOT NULL, -- YYYYMMDD
    hour_of_day      INTEGER NOT NULL CHECK (hour_of_day BETWEEN 0 AND 23), -- Wall-clock hour
    iso_weekday      INTEGER NOT NULL CHECK (iso_weekday BETWEEN 1 AND 7),  -- 1=Mon..7=Sun
    subject_id       TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    total_active_ms  INTEGER NOT NULL,
    deep_work_ms_25m INTEGER NOT NULL,
    session_count    INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, hour_of_day, subject_id)
);

CREATE INDEX idx_hourly_weekday_hour
    ON hourly_activity_rollups(study_day_key, iso_weekday, hour_of_day, total_active_ms, deep_work_ms_25m);

-- 4. Pre-Bucketed Daily Duration Histogram (~6,000 rows for 3 years)
-- Powers: Multi-year Session-Length Distribution Histogram in <2ms without scanning active_segments!
-- bucket_idx: 0=<10m, 1=10-20m, 2=20-30m, 3=30-45m, 4=45-60m, 5=60-90m, 6=90m+
CREATE TABLE daily_duration_buckets (
    study_day_key       INTEGER NOT NULL, -- YYYYMMDD
    subject_id          TEXT    NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    bucket_idx          INTEGER NOT NULL,
    block_count         INTEGER NOT NULL,
    total_ms            INTEGER NOT NULL,
    PRIMARY KEY (study_day_key, subject_id, bucket_idx)
);

-- 5. Rollup Consistency & Self-Healing Watermark
CREATE TABLE rollup_metadata (
    singleton_id        INTEGER PRIMARY KEY CHECK (singleton_id = 1),
    rollup_version      INTEGER NOT NULL,
    day_reset_minutes   INTEGER NOT NULL,
    pause_grace_ms      INTEGER NOT NULL,
    last_rebuilt_utc_ms INTEGER NOT NULL
);
```

### Benchmark Core Queries

```sql
-- Q1: 365-Day Contribution Heatmap (Single index range scan over ~1,200 rows -> ~1.5 ms)
SELECT study_day_key,
       SUM(total_active_ms) AS total_active_ms
FROM daily_subject_rollups
WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
  AND (:subjectId IS NULL OR subject_id = :subjectId)
GROUP BY study_day_key
ORDER BY study_day_key ASC;

-- Q2: 24x7 Circadian Peak-Focus Matrix over 365 days (Covering index scan -> ~4 ms)
SELECT iso_weekday,
       hour_of_day,
       SUM(total_active_ms) AS total_active_ms,
       SUM(deep_work_ms_25m) AS total_deep_25_ms,
       COUNT(DISTINCT study_day_key) AS active_day_samples
FROM hourly_activity_rollups
WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
  AND (:subjectId IS NULL OR subject_id = :subjectId)
GROUP BY iso_weekday, hour_of_day;

-- Q3: Subject Breakdown + Deep-Work + Pause Quality for Any Date Range (~1.2 ms)
SELECT subject_id,
       SUM(total_active_ms) AS active_ms,
       SUM(total_paused_ms) AS pause_ms,
       SUM(session_count) AS sessions,
       SUM(pause_count) AS pauses,
       SUM(segment_count) AS segments,
       SUM(deep_work_ms_25m) AS deep_25_ms,
       SUM(deep_work_ms_45m) AS deep_45_ms,
       SUM(micro_under_10_ms) AS micro_10_ms,
       MAX(longest_uninterrupted_ms) AS longest_segment_ms
FROM daily_subject_rollups
WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
GROUP BY subject_id
ORDER BY active_ms DESC;

-- Q4: 24-Hour Zoomable Timeline for a Specific Logical Day (~0.4 ms)
SELECT id, session_id, subject_id, start_utc_ms, end_utc_ms,
       duration_ms, start_minute_of_day, end_minute_of_day
FROM active_segments
WHERE study_day_key = :targetDayKey
ORDER BY start_minute_of_day ASC, start_utc_ms ASC;

-- Q5: Exact Median & P90 Uninterrupted Block over Selected Range (~3-8 ms for 365d)
-- Returns already-sorted primitive duration_ms column via idx_segments_day_duration;
-- Kotlin computes exact Type-7 Q50 and Q90 in O(1) array indexing!
SELECT duration_ms
FROM active_segments
WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
  AND (:subjectId IS NULL OR subject_id = :subjectId)
ORDER BY duration_ms ASC;

-- Q6: Multi-Year Session-Length Histogram (~1.5 ms even over 5 years)
SELECT bucket_idx,
       SUM(block_count) AS total_blocks,
       SUM(total_ms) AS total_ms
FROM daily_duration_buckets
WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
  AND (:subjectId IS NULL OR subject_id = :subjectId)
GROUP BY bucket_idx
ORDER BY bucket_idx ASC;
```

### Incremental Maintenance & Rollup Rebuilder

- **On Session Save / Edit / Delete (Affected Day Recalculation):**
  Instead of fragile floating delta arithmetic (`+=` / `-=`) that can drift over years of edits, we **re-aggregate ONLY the 1–2 affected `study_day_key`s** inside the same Room `@Transaction`:
  1. Delete `active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, and `daily_duration_buckets` where `study_day_key IN (affectedDayKeys)`.
  2. Re-project only non-deleted sessions touching `affectedDayKeys` (typically `3–12` sessions -> `< 1.2 ms`!).
  - **Why this wins:** Guaranteed 100% mathematically invariant forever—zero drift, zero stale `longest_uninterrupted_ms` or `first_start_utc_ms` bugs on deletion!
- **Full Rebuild Trigger:** Automatically runs if `rollup_metadata.day_reset_minutes != currentSetting` or `rollup_version` upgrades. Benchmarks at `~250–380 ms` for 3 years (`11,000` sessions) in a single bulk SQLite transaction on `Dispatchers.IO`.

### End-to-End `< 50 ms` Latency Budget (3-Year Dataset, Mid-Range Android Device)

| Stage | Execution Thread | Budget |
|---|---|---|
| Parallel Room queries (`Q1..Q6` via `coroutineScope { async { ... } }`) | `Dispatchers.IO` (WAL readers) | `12 – 18 ms` |
| Kotlin pure math (`SMA_7/30`, OLS slope, D-Day forecast, Q50/Q90, Hamilton `%`) | `Dispatchers.Default` | `3 – 5 ms` |
| Compose first composition + `drawWithCache` geometry/text pre-layout | `Main` | `10 – 15 ms` |
| **Total Cold-Open Time (Tab Tap -> Interactive 120Hz Charts)** | **End-to-End** | **`25 – 38 ms` (< 50 ms target)** |

---

## 1.7 Open Data Portability (Zero Lock-In)

Students invest thousands of study hours into their logs. Their data belongs strictly to them in clean, documented, standard formats—exported via Android Storage Access Framework (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`, requiring zero broad storage permissions).

### 1.7.1 Clean CSV Export & Import (RFC 4180, UTF-8)

Two clean, analysis-ready CSV exports (optional UTF-8 BOM toggle for Microsoft Excel CJK/Unicode safety):

1. **`sessions_YYYYMMDD.csv`** (Granular Session Ledger):
   ```csv
   session_id,study_day_key,start_iso8601,end_iso8601,timezone_id,subject_name,subject_color_hex,tags,timer_mode,active_seconds,pause_seconds,pause_count,longest_segment_seconds,note
   019403c4-1122-7c01-a910-5501f9e00003,20261014,2026-10-14T09:14:22+09:00,2026-10-14T10:08:45+09:00,Asia/Seoul,Organic Chemistry,"#4F7CAC","ch05;mechanisms",STOPWATCH,3070,193,2,1940,"Finished stereochemistry problem set"
   ```
2. **`daily_summary_YYYYMMDD.csv`** (Pivot-Ready Daily Rollup):
   ```csv
   study_day_key,weekday,subject_name,active_seconds,pause_seconds,session_count,deep_work_25_seconds,deep_work_45_seconds,longest_segment_seconds
   20261014,Wednesday,Organic Chemistry,11420,410,3,9800,6400,3840
   ```
- **CSV Importer (v1.5):** Supports importing back Nibanus's Study Tracker CSVs or third-party CSV study logs via a column-mapping preview sheet, deduplicating on `(start_iso8601, end_iso8601, subject_name)` with a full dry-run summary before writing.

### 1.7.2 Streaming JSON Export (`studytracker-export-v1.json`)

- Uses `kotlinx.serialization.json.Json.encodeToStream()` directly to the SAF `OutputStream` so even 5+ years of data exports with `< 8 MB` RAM overhead.
- Envelope structure (strict RFC 8259 JSON):
  ```json
  {
    "schemaVersion": 1,
    "exportedAtUtc": "2026-12-26T10:50:00Z",
    "appVersion": "1.0.0",
    "preferences": {
      "dayResetMinutes": 0,
      "pauseGraceMs": 15000,
      "dailyGoalMinutes": 360,
      "weekStartIsoDay": 1
    },
    "subjects": [
      {
        "id": "019403c2-8a10-7b2f-9d14-2c81a4e00001",
        "name": "Organic Chemistry",
        "colorSlot": 0,
        "customHex": null,
        "targetDailyMinutes": 120,
        "archived": false
      }
    ],
    "dDayGoals": [
      {
        "id": "019403c2-9100-7d10-81aa-9b00c1e00002",
        "title": "USMLE Step 1",
        "targetDateKey": 20270518,
        "targetTotalHours": 600.0,
        "linkedSubjectIds": [],
        "plannedRestWeekdaysMask": 64
      }
    ],
    "sessions": [
      {
        "id": "019403c4-1122-7c01-a910-5501f9e00003",
        "subjectId": "019403c2-8a10-7b2f-9d14-2c81a4e00001",
        "studyDayKey": 20261014,
        "timerMode": "STOPWATCH",
        "startUtcMs": 1791936862000,
        "endUtcMs": 1791940125000,
        "timezoneId": "Asia/Seoul",
        "tags": ["ch05", "mechanisms"],
        "pauses": [{ "startUtcMs": 1791938802000, "endUtcMs": 1791938995000 }],
        "note": "Finished stereochemistry problem set"
      }
    ],
    "customThemes": []
  }
  ```

### 1.7.3 Full SQLite Backup & Atomic Restore (`.motbackup` & Raw `.sqlite`)

- **Snapshot Creation (`VACUUM INTO`):**
  1. Execute `VACUUM INTO '<cacheDir>/snapshot.sqlite'` — SQLite creates a transactionally consistent, WAL-merged, compacted single-file database *without closing or blocking the active timer*.
  2. Package into `.motbackup` (standard ZIP container):
     - `database.sqlite`
     - `manifest.json` (`formatVersion`, `dbUserVersion`, `createdAtUtc`, `sha256` of `database.sqlite`, `sessionCount`, `dateRange`, `themeCount`)
     - `wallpapers/<sha256>.webp` (any user-imported theme wallpapers so visual themes restore 100% faithfully).
  3. Also offers **Raw `.sqlite` Export** for power users who want to query their study history directly with Python/DuckDB/DB Browser for SQLite.
- **Zero-Data-Loss Restore Pipeline:**
  1. Unpack into private staging directory and verify ZIP slip safety + `SHA-256` checksum.
  2. Open staged DB read-only: run `PRAGMA quick_check` (must return `"ok"`) and verify `PRAGMA user_version <= CURRENT_DB_VERSION`.
  3. Present confirmation sheet showing exact counts (`"Restore 2,410 sessions (2024-03-01 to 2026-12-20), 7 subjects, 4 custom themes? Your current database will be backed up locally first."`).
  4. Snapshot active DB to `rollback_pre_restore.sqlite`.
  5. Close Room singleton -> atomic file swap (removing stale `-wal`/`-shm` sidecars) -> reopen Room (running any forward migrations automatically) -> verify/rebuild rollups if needed -> emit global UI refresh.
- **Optional Scheduled Local Auto-Backup:** User may grant persistent SAF tree permission (`ACTION_OPEN_DOCUMENT_TREE`) to any folder (e.g., local Downloads, Syncthing, Nextcloud) and keep rolling last `7` daily backups via `WorkManager` while charging.

---

# PILLAR 2 — Advanced Custom Theme Studio

YPT's custom themes are hugely popular, yet many user-made themes suffer from unreadable text over busy wallpapers, neon clashing subject bars, laggy blur overlays, and painful manual tweaking. **Nibanus's Study Tracker** transforms customization into an **Apple-caliber, tokenized design engine** where users get radical creative freedom while mathematical guardrails keep every screen crisp, legible, and locked at 120Hz.

## 2.1 Two-Tier Tokenized Architecture & JSON Schema (`ThemeSpecV1`)

1. **Authoring Layer (`ThemeSpecV1`):** Clean, human-readable, JSON-serializable specification (~1.2 KB uncompressed, ~420 bytes compressed).
2. **Resolved Runtime Layer (`ResolvedThemeTokens`):** `@Immutable` Compose `CompositionLocal` (`LocalTimerTheme`) deterministically compiled from `ThemeSpecV1` + device environment (`isSystemDark`, Android API level, Material You tonal palette if opted in, `prefersReducedTransparency`, `highContrast`) + **automatic WCAG 2.1 AA contrast resolution**.

### Complete Valid JSON Theme Schema Example (`ThemeSpecV1`)

```json
{
  "schemaVersion": 1,
  "id": "builtin_obsidian_studio",
  "name": "Obsidian Studio",
  "author": "Nibanus's Study Tracker",
  "appearance": "DARK",
  "oledTrueBlack": false,
  "dynamicColorMode": "OFF",
  "surfaces": {
    "canvasHex": "#090A0D",
    "surfaceBaseHex": "#111318",
    "surfaceElevatedHex": "#181B22",
    "surfaceFloatingHex": "#1E222B",
    "borderSubtleHex": "#FFFFFF17",
    "borderStrongHex": "#FFFFFF29",
    "textPrimaryHex": "#F5F5F7",
    "textSecondaryHex": "#A1A1AA",
    "textTertiaryHex": "#686872"
  },
  "accent": {
    "primaryHex": "#5E8BFF",
    "successHex": "#34D399",
    "warningHex": "#FBBF24",
    "destructiveHex": "#F87171"
  },
  "material": {
    "preset": "REFINED_GLASS",
    "blurRadiusDp": 18.0,
    "floatingSurfaceOpacity": 0.78,
    "saturationBoost": 1.25,
    "specularEdgeOpacity": 0.16,
    "noiseGrainOpacity": 0.02
  },
  "geometry": {
    "cornerProfile": "BALANCED",
    "radiusScale": 1.0,
    "continuousCorners": true,
    "densityProfile": "COMFORTABLE",
    "cardBorderWidthDp": 0.5
  },
  "wallpaper": {
    "kind": "PROCEDURAL_MESH",
    "imageHash": null,
    "meshStopsHex": ["#090A0D", "#0E1525", "#131824"],
    "blurDp": 0.0,
    "scrimMode": "AUTO_WCAG",
    "manualScrimAlpha": 0.0,
    "vignetteStrength": 0.35,
    "extractAccentFromWallpaper": false
  },
  "subjectPalette": {
    "harmonyMode": "CURATED_OKLCH",
    "cvdSafeMode": false,
    "slotsHex": [
      "#5E8BFF",
      "#38BDF8",
      "#2DD4BF",
      "#34D399",
      "#84CC16",
      "#F59E0B",
      "#F97316",
      "#FB7185",
      "#EC4899",
      "#A78BFA",
      "#818CF8",
      "#94A3B8"
    ]
  },
  "typography": {
    "pairing": "SYSTEM_REFINED",
    "timerWeight": 300,
    "tabularNumerals": true,
    "slashedZero": false,
    "opticalTrackingOffsetEm": -0.025
  },
  "timerFace": {
    "style": "SWISS_MINIMALIST",
    "showSeconds": true,
    "secondsDimAlpha": 0.42,
    "showDailyTotalSubtle": true,
    "showSubjectColorDot": true,
    "ringTickDensity": 60,
    "flipSoundEnabled": false,
    "oledDimMode": {
      "enabled": true,
      "autoDimAfterSeconds": 60,
      "dimTextLuminance": 0.28,
      "nightAmberTint": false,
      "hideSecondsWhenDimmed": true,
      "burnInOrbitEnabled": true
    }
  }
}
```

### Concrete Kotlin Schema & Resolved Token Contract

```kotlin
@Serializable
data class ThemeSpecV1(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val author: String = "Custom",
    val appearance: ThemeAppearance,          // LIGHT, DARK, ADAPTIVE
    val darkVariantOverride: SurfaceTokens? = null, // Used when appearance == ADAPTIVE
    val oledTrueBlack: Boolean = false,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.OFF,
    val surfaces: SurfaceTokens,
    val accent: AccentTokens,
    val material: MaterialConfig,
    val geometry: GeometryConfig,
    val wallpaper: WallpaperConfig,
    val subjectPalette: SubjectPaletteConfig,
    val typography: TypographyConfig,
    val timerFace: TimerFaceConfig
)

@Serializable enum class ThemeAppearance { LIGHT, DARK, ADAPTIVE }
@Serializable enum class DynamicColorMode { OFF, ACCENT_ONLY, FULL_TONAL }
@Serializable enum class CornerProfile { SHARP, BALANCED, SOFT }
@Serializable enum class DensityProfile { COMPACT, COMFORTABLE, SPACIOUS }
@Serializable enum class TypographyPairing { SYSTEM_REFINED, SWISS_GROTESK, EDITORIAL_SERIF, HOROLOGY_MONO }
@Serializable enum class TimerFaceStyle {
    SWISS_MINIMALIST, CHRONOMETER_RING, MECHANICAL_FLIP, EDITORIAL_VERTICAL, CALM_OLED_DIM
}
```

---

## 2.2 Deep Engine Capabilities & Mathematical Guardrails

### 2.2.1 Surface Hierarchy, OLED True-Black & Glass Material Budget

- **4-Tier Layered Surfaces (Mapped 1:1 to `03-design-system-ux.md`):**
  1. `canvas` (`surfaceGround` in `03`): App backdrop / wallpaper bed (defaults to `#090A0D` Obsidian Ink on scrolling dark screens to eliminate 120Hz OLED black-smear; `#000000` in static Focus Mode / OLED Dim or when `oledTrueBlack = true`).
  2. `surfaceBase`: Primary content cards & chart containers (`0.5dp` crisp hairline border).
  3. `surfaceElevated`: Interactive cards, modal bottom sheets (solid elevated surface—never live backdrop blur), active controls.
  4. `surfaceFloating`: Bounded frosted chrome surfaces (Living Chronometer Capsule, Bottom Nav Bar / Rail Dock, Chart Inspection Tooltip).
- **OLED True-Black Toggle (`oledTrueBlack = true` in Dark Mode):**
  - Deterministically forces `canvas = #000000`, drops `surfaceBase` to `#070709` (or `#000000` inside Focus Mode), and shifts depth signaling from gray fill contrast to crisp luminous hairlines (`0.5dp`, `rgba(255,255,255,0.10)`). Zero glowing dark-gray slabs on AMOLED screens.
- **GPU Blur & Glass Budget (`<= 20.dp` Hard Ceiling — Zero Jank Rule):**
  - Because **`minSdk = 31` (Android 12+)**, native GPU frosted glass (`RenderEffect.createBlurEffect`, enhanced with AGSL `RuntimeShader` saturation boost & `2%` micro-noise anti-banding on API 33+) is available on 100% of supported devices—zero pre-API 31 blur compat branch needed! Blur is **hard-capped at `20.dp`** and **strictly permitted only on the 3 bounded floating chrome surfaces** (`Living Chronometer Capsule`, `Bottom Nav Bar / Rail Dock`, and `Chart Inspection Tooltip`).
  - Scrolling cards inside `LazyColumn` and modal bottom sheets ALWAYS use crisp opaque elevated fills with `0.5dp` specular hairlines—never live per-card backdrop blur—preserving locked 120fps scrolling.
  - **Graceful Accessibility & Power Fallback:** Under **Battery Saver Mode**, **Low-RAM devices**, or **System Reduced Transparency**, the theme compiler automatically sets `effectiveBlurDp = 0f` and raises `effectiveFloatingOpacity = max(0.94f, floatingSurfaceOpacity)` while retaining the `0.5dp` specular rim border.

### 2.2.2 Corner-Radius (Continuous Squircle) & Density Profiles

- **Corner Profiles (scaled by `radiusScale ∈ [0.5, 1.5]`):**
  - `SHARP` (Swiss Instrument): `small = 4dp`, `card = 8dp`, `sheet = 14dp`, `pill = 999dp`
  - `BALANCED` (Default): `small = 8dp`, `card = 16dp`, `sheet = 26dp`, `pill = 999dp`
  - `SOFT` (Organic Calm): `small = 12dp`, `card = 22dp`, `sheet = 32dp`, `pill = 999dp`
- **Continuous Corner Smoothing (`continuousCorners = true`):** Custom Compose `Shape` implementing G2-continuous rounded superellipse corners (Apple squircle curve, smoothing factor `0.6f`) so card corners flow seamlessly into straight edges without the abrupt curvature kink of standard circular arcs.
- **Density Profiles:**
  - `COMPACT` (`0.82×` vertical padding, `52dp` subject row height — fits more subjects & dense charts above the fold)
  - `COMFORTABLE` (`1.00×`, `60dp` subject row height — balanced default)
  - `SPACIOUS` (`1.18×`, `68dp` subject row height — serene focus aesthetic)
  - **Invariant:** Minimum interactive tap targets ALWAYS remain `>= 48dp × 48dp` regardless of density profile!

### 2.2.3 Wallpaper Background with Smart Legibility Scrim & Accent Extraction

Users can import any personal photo (cropped and transcoded to app-private WebP max `1440px` long edge, content-addressed by `SHA-256`) or select a procedural gradient mesh.

- **Deterministic Legibility Pipeline (`< 8 ms` on `Dispatchers.Default`, Zero AI):**
  1. Downsample wallpaper to `64 × 64` sRGB bitmap.
  2. Partition into 3 semantic UI zones: **Top Header (`0..20%`)**, **Center Focus Stage (`20..78%`)**, **Bottom Nav Zone (`78..100%`)**.
  3. Compute the 90th-percentile worst-case background relative luminance $L_{\text{bg}}$ in each zone (using WCAG 2.1 formula $L = 0.2126 R_{\text{lin}} + 0.7152 G_{\text{lin}} + 0.0722 B_{\text{lin}}$).
  4. Solve analytically for the minimum scrim alpha $\alpha \in [0, 0.82]$ against scrim tint color $L_{\text{scrim}}$ (`#000000` for dark theme / `#FFFFFF` for light theme) so the blended background luminance $L' = (1 - \alpha) L_{\text{bg}} + \alpha L_{\text{scrim}}$ satisfies:
     - **Body/UI text contrast:** $\text{CR}(L_{\text{text}}, L') \ge 4.5$
     - **Large Display Timer contrast:** $\text{CR}(L_{\text{timer}}, L') \ge 3.5$ (exceeding WCAG AA Large 3.0)
     $$\alpha_{\min} = \text{clamp}\!\left(\frac{L_{\text{target}} - L_{\text{bg}}}{L_{\text{scrim}} - L_{\text{bg}}},\; 0,\; 0.82\right)$$
  5. Apply smooth vertical multi-stop gradient scrim + gentle `vignetteStrength` so crisp photos remain breathable in low-text regions while text zones stay razor-sharp.
- **Deterministic Accent Extraction:**
  - Runs deterministic seeded OKLab K-Means (`k = 5`, 12 iterations on the `64 × 64` buffer, `< 4 ms`) to extract 4 candidate chromatic accents.
  - Filters out muddy near-gray ($C < 0.04$) or blinding neon ($C > 0.22$) clusters, clamping candidate accent lightness in OKLCH to guarantee `>= 4.5:1` on `surfaceBase` (for text/icons) and `>= 3.0:1` on `canvas` (for rings/chart strokes).

### 2.2.4 WCAG-Safe Harmonious Per-Subject Color Engine (OKLCH)

For every subject color $c$ (whether chosen from the theme's curated **12-slot** OKLCH palette or custom-picked by the user), the theme compiler deterministically resolves **4 harmonious surface-aware tokens** at theme load time:

```kotlin
@Immutable
data class ResolvedSubjectColors(
    val fill: Color,         // Timeline blocks, chart bars, progress rings (CR >= 3.0 vs surfaceBase)
    val onFill: Color,       // Text placed INSIDE solid bars (pure ink or crisp white, CR >= 4.5 vs fill)
    val tintBg: Color,       // Soft badge/tag chip background (14% alpha dark / 11% alpha light)
    val labelText: Color     // Colored subject title/metric on surfaceBase & tintBg (CR >= 4.5 guaranteed!)
)
```

- **OKLCH Lightness Binary-Search Solver (10 iterations, `< 0.02 ms` per slot):**
  - Preserves exact subject hue $H$ and pleasant chroma $C$ while adjusting only perceptual lightness $L \in [0.18, 0.92]$ until `contrastRatio(candidate, surfaceBase) >= targetCR` (`3.0f` for `fill`, `4.5f` for `labelText`).
  - **Result:** A pastel mint or dark navy subject picked on a light theme automatically shifts into a crisp, luminous jewel tone when the user flips to OLED Dark Mode—zero unreadable dark-blue-on-black text ever!
- **Color-Vision Deficiency (CVD) Safe Mode (`cvdSafeMode = true`):**
  - Swaps subject slots to an OKLCH-tuned **Okabe-Ito / Paul Tol** deuteranopia/protanopia/tritanopia-distinguishable palette AND enables optional subtle diagonal/dot micro-hatching patterns on stacked charts.

### 2.2.5 Typography Pairings & Multilingual CJK Support

- **Mandatory Tabular Numerals:** Every live timer, duration badge, table column, and chart axis sets `fontFeatureSettings = "tnum"` (and `"tnum, zero"` when `slashedZero = true`), eliminating horizontal jitter as seconds tick.
- **4 Built-In Pairings** (Bundled as compact variable WOFF2/TTF subsets `< 280 KB` total; seamless system fallback to `Noto Sans KR / JP / SC` & Android system sans for CJK/Vietnamese/Arabic scripts):
  1. `SYSTEM_REFINED`: System/Inter Variable UI + tight-tracked (`-0.025em`) geometric tabular display numerals.
  2. `SWISS_GROTESK`: Crisp neo-grotesk headings + industrial-precision numerals (inspired by Braun / Swiss railway clocks).
  3. `EDITORIAL_SERIF`: High-contrast editorial serif headings (e.g., *Newsreader* / *Instrument Serif*) paired with clean neutral sans UI & tabular numerals.
  4. `HOROLOGY_MONO`: Clean neutral sans UI paired with precision monospace timer numerals (e.g., *JetBrains Mono* / *IBM Plex Mono*).

### 2.2.6 Material You Dynamic Color Opt-In (Baseline on 100% of Supported `minSdk = 31` Devices)

- `OFF` (Default): Theme's bespoke hand-crafted palette owns 100% of surfaces and accents.
- `ACCENT_ONLY`: Adopts `dynamicDarkColorScheme` / `dynamicLightColorScheme` `primary` tonal swatch into the app accent & progress rings while keeping the theme's custom surface character and curated subject harmony.
- `FULL_TONAL`: Maps Material 3 Dynamic tonal surfaces (`surfaceContainerLowest..Highest`) into our 4-tier surface hierarchy, while **still respecting** the user's `oledTrueBlack` override (forcing `canvas = #000000` in dark mode) and WCAG subject contrast clamping.

### 2.2.7 Theme Sharing & Portability (File, Compact Text Code, QR)

1. **`.mottheme.json` File (or `.mottheme` ZIP bundle if custom photo wallpaper is attached):** Full lossless export via Android Share Sheet / SAF.
2. **Compact Text Share Code (`MOT1:...`):**
   - Serialization pipeline: `ThemeSpecV1` -> canonical minified JSON (omitting defaults, ~700–1,050 bytes) -> Raw DEFLATE (`Deflater.BEST_COMPRESSION`) -> Base64URL without padding -> prefixed with `MOT1:`.
   - Typical length: **`320 – 520` ASCII characters** — easily copy-pasted into Reddit, Discord, KakaoTalk, Notion, or Study Group chats.
3. **Scannable QR Code Sharing:**
   - Encodes the `MOT1:...` string directly into a QR code (fits comfortably in **QR Version 11–14, Error Correction M**, crisp and fast to scan from another phone screen!).
   - *Photo Wallpaper Handling in Text/QR:* Personal photo bytes never bloat text codes or QR payloads. On QR/Text export, `wallpaper.imageHash` is stripped and automatically substituted with a `PROCEDURAL_MESH` seeded from the photo's 3 extracted OKLab colors, accompanied by a clear note: *"Personal photo replaced with matching color mesh for QR sharing — export `.mottheme` file to include the photo."*
4. **Strict Import Validation & Sandboxing:**
   - Max decoded JSON size `32 KB`; rejects unknown `schemaVersion > CURRENT` with friendly upgrade prompt; clamps all floats (`blurRadiusDp ∈ [0, 20]` hard ceiling, `radiusScale ∈ [0.5, 1.5]`, opacities ∈ `[0.45, 1.0]`); validates hex strings via regex `^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$`; opens a live interactive preview before the user taps **Apply / Save**.

---

## 2.3 Modular Timer Face Styles (`TimerFaceRenderer`)

Every Timer Face implements a clean composable interface receiving only immutable resolved theme tokens and a draw-phase `() -> TimerTickSnapshot` provider (zero full-screen recomposition on every second!):

```kotlin
interface TimerFaceRenderer {
    val style: TimerFaceStyle
    val displayName: String
    val supportsBurnInOrbit: Boolean
    @Composable
    fun Render(
        stateProvider: () -> TimerTickSnapshot,
        subjectName: String,
        subjectColors: ResolvedSubjectColors,
        config: TimerFaceConfig,
        modifier: Modifier
    )
}
```

### The 5 Built-In Timer Faces

| Timer Face | Visual Craft & Layout | Motion & Frame Discipline | Battery / Practical Touch |
|---|---|---|---|
| **1. Swiss Minimalist** *(Default)* | Monumental optical-sized `HH:MM` (`76–88sp`, light/regular weight, `-0.03em` tracking, `tnum`) + whispered `:SS` (`0.42` alpha, optional toggle to hide seconds completely for calm focus). Subject pill above with `6dp` color dot; whisper-thin `2dp` hairline progress bar along bottom edge. | Digit changes cross-fade smoothly (`80 ms`) or snap cleanly; pause state gently dims numerals to `0.55` alpha with a subtle static `"PAUSED"` capsule (no distracting blinking!). | `1 Hz` redraw (or `1/60 Hz` with seconds hidden) — ultra-low power. |
| **2. Chronometer / Precision Ring** | Inspired by mechanical chronographs & Apple Watch Ultra dials: `Canvas`-rendered `60`-tick or `120`-tick precision bezel, sweeping luminous progress arc (`Stopwatch` = 60m lap cycle with subtle lap count dot `LAP 2`; `Pomodoro/Countdown` = exact remaining arc), centered `tnum` readout + secondary today-total sub-dial below. | Smooth sweeping tip when actively visible; drops automatically to `1 Hz` stepped tick when Battery Saver is active or screen dims. | Crisp high-contrast tick geometry scales cleanly across phones & tablets. |
| **3. Mechanical Split-Flap (Flip Clock)** *(v1.5)* | Two/three physical split-flap cards (`HH`, `MM`, optional compact `SS`) with matte top/bottom gradient bevels, `1.5dp` horizontal hinge seam, and realistic specular crease. | Real 3D perspective fold (`graphicsLayer { rotationX; cameraDistance = 12f * density }`) driven by a weighted mechanical spring (`dampingRatio = 0.78f, stiffness = 420f`) **exclusively on the individual digit flap that changed**. Optional subtle mechanical tick haptic (`PRIMITIVE_LOW_TICK`, `0.25f`) on minute rollover. Reduced-motion swaps to crisp `120 ms` cross-fade. | Animates only for `~220 ms` on change, `0` GPU frames idle between ticks. |
| **4. Editorial Vertical Stack** *(v1.5)* | Oversized bold stacked `HH` over `MM` (inspired by iOS Lock Screen depth typography & Japanese editorial posters), with muted vertical session progress rail along the edge and tiny horizontal `:SS` pill. | Designed specifically to shine over custom wallpapers & procedural meshes using the smart zone-aware legibility scrim. | High legibility from across a desk (`2+ meters` away). |
| **5. Calm OLED Dim Mode** *(v1.0 — Standalone Face OR Auto-Dim Overlay, default 60s timeout)* | Pure `#000000` canvas, zero chrome/buttons/bars, ultra-low-luminance numerals (`dimTextLuminance` slider `0.15–0.45`, default `0.28`, independent of OS brightness, plus optional **Night Amber** low-blue tint), single tiny subject indicator dot. | **Deterministic OLED Burn-In Prevention:** Pixel-shift micro-orbit shifts the entire numeral group within **`±12dp` X / `±16dp` Y** along a 12-point smooth orbital grid (`60s` step synchronized with minute rollover; `1px / 120s` under Reduced Motion so movement is invisible to the human eye while protecting AMOLED subpixels during 8-hour study marathons). Single tap anywhere gently fades controls back in (`200 ms`). | Highest possible battery efficiency for desk-clock study mode; optional `hideSecondsWhenDimmed = true` cuts screen wakeups to once per minute. |

---

## 2.4 Live Interactive Theme Editor UX

Built for effortless exploration AND surgical precision—zero modal dialogs, zero "Save and go back to see what changed."

### Split-Viewport Live Studio Architecture

```
┌──────────────────────────────────────────────┐
│  [Cancel]   Theme Studio    [Undo][Redo][Save]│  ← Compact floating header
├──────────────────────────────────────────────┤
│ ┌──────────────────────────────────────────┐ │
│ │   <  LIVE INTERACTIVE PREVIEW STAGE  >   │ │  ← Top ~42% viewport
│ │   Swipe horizontally between 3 live      │ │    Updates at 120fps from ephemeral
│ │   scaled miniatures:                     │ │    `draftThemeSpec: StateFlow<ThemeSpecV1>`
│ │   [1. Today]   [2. Focus]   [3. Insights]│ │    Press-and-hold preview = Compare Original!
│ │                 •  ◦  ◦                  │ │
│ └──────────────────────────────────────────┘ │
├──────────────────────────────────────────────┤
│ [Presets] [Surfaces] [Colors] [Type] [Clock] │  ← Bottom ~58% scrollable control sheet
│                                              │
│  Appearance        [ Light | Dark | Auto ]   │
│  OLED True Black                    ( ○ )    │
│  Glass Blur        ──────●───────  18 dp     │
│  Surface Contrast  ✓ WCAG AAA 12.8:1         │  ← Live deterministic contrast badge!
│  ...                                         │
└──────────────────────────────────────────────┘
```

### Editor Craft Details

1. **Three Live Synchronized Miniatures (`Today | Focus | Insights`):** Swiping the preview stage lets users inspect how their edits look simultaneously on (1) **Today Home + Subject Rows**, (2) **Active Focus Timer Face**, and (3) **Insights 24h Timeline + Heatmap**—preventing themes that look good on the timer screen but break chart readability.
2. **Canonical 5-Tab Control Structure (aligned with `03-design-system-ux.md`):**
   - `Presets`: 6 Starter Themes, Saved Custom Themes, Share/Import Hub (`Copy MOT1 Code`, `Export .mottheme.json`, plus `Share/Scan QR` in v1.5).
   - `Surfaces`: Light/Dark/Adaptive appearance, OLED True-Black toggle, Glass Blur (`0..20dp`), Corner/Squircle & Density profiles, plus Wallpaper & Smart Scrim (v1.5).
   - `Colors`: Primary Accent, 12-slot Subject Palette harmony editor, Material You Dynamic Color opt-in, Live WCAG AA Contrast Guard.
   - `Type`: 4 Typography pairings, timer numeral weight, slashed zero, tabular numeral lock.
   - `Clock`: Timer Face style selector (`Swiss Minimalist`, `Chronometer Ring`, `Calm OLED Dim` in v1.0; `Mechanical Split-Flap`, `Editorial Vertical` in v1.5) + face-specific options (Show/Hide Seconds, Dim auto-timeout default `60s`, Night Amber).
3. **Instant Press-and-Hold "Compare Original":** Holding a finger on the preview stage temporarily renders the saved theme before edits with a subtle `"ORIGINAL"` pill; lifting snaps back to the draft.
4. **30-Step In-Memory Undo/Redo Stack:** Every slider commit or swatch tap pushes to `ArrayDeque<ThemeSpecV1>` (`maxSize = 30`). Built-in starter themes are immutable; editing one seamlessly forks a copy (`"Obsidian Studio Copy"`) while preserving the pristine starter preset.
5. **Live WCAG Contrast Guard Badge:** Inside the `Surfaces` and `Colors` tabs, a live mathematical badge displays exact foreground/background ratio (e.g., `11.4:1 AAA` or `3.1:1 Low Contrast`). If the user drags a manual override below `4.5:1`, a one-tap **`Auto-Fix Legibility`** pill adjusts only OKLCH lightness minimally to restore AA compliance without losing their chosen color vibe.

---

## 2.5 Curated Starter Theme Pack (6 High-Craft Built-In Themes)

Every starter theme is meticulously tuned for typographic hierarchy, surface restraint, and harmonious OKLCH subject palettes—**zero generic neon-purple gradients, zero tacky stickers, zero low-contrast gimmicks.**

### 1. Obsidian Studio *(Default Dark — Precision Instrument)*
- **Mood:** Calm, razor-sharp Apple Pro studio dark mode engineered for zero 120Hz OLED black-smear during scrolling while dropping to true `#000000` in static Focus Mode / OLED Dim (or everywhere when `oledTrueBlack` is toggled ON).
- **Surfaces:** `canvas #090A0D` (`oledTrueBlack: false` by default; `#000000` on toggle / static Focus Mode), `surfaceBase #111318`, `surfaceElevated #181B22`, `borderSubtle #FFFFFF17` (`0.5dp`), `textPrimary #F5F5F7`, `textSecondary #A1A1AA`.
- **Accent:** Electric Cobalt (`#5E8BFF`) · **Material:** Refined Glass (`blur 18dp`, `specularEdge 0.16`).
- **Type & Shape:** `SYSTEM_REFINED` (`weight 300`, `tnum`), `BALANCED` continuous squircles (`16dp`).
- **Default Timer Face:** `SWISS_MINIMALIST`.
- **Harmonious Subject Palette (6 Core of 12):** Cobalt `#5E8BFF`, Glacier `#38BDF8`, Mint `#34D399`, Iris `#A78BFA`, Amber `#F59E0B`, Coral `#FB7185`.

### 2. Alabaster Paper *(Default Light — Editorial Daylight)*
- **Mood:** Crisp museum-stock daylight paper that feels effortless in bright libraries and sunlit desks without sterile hospital glare.
- **Surfaces:** `canvas #F6F5F1`, `surfaceBase #FFFFFF`, `surfaceElevated #FAF9F6`, `borderSubtle #18181B12` (`0.5dp`), `textPrimary #18181B`, `textSecondary #63636B`.
- **Accent:** Deep Ultramarine Ink (`#1D4ED8`) · **Material:** Frosted Daylight (`blur 18dp`, `floatingOpacity 0.82`).
- **Type & Shape:** `SYSTEM_REFINED` (`weight 400`, `tnum`), `BALANCED` squircles.
- **Default Timer Face:** `SWISS_MINIMALIST`.
- **Harmonious Subject Palette (6 Core of 12 — Mineral Pigments):** Ultramarine `#2563EB`, Spruce `#0F766E`, Terracotta `#C2410C`, Plum `#7E22CE`, Ochre `#B45309`, Slate `#475569`.

### 3. Kyoto Washi *(Warm Daylight Sanctuary)*
- **Mood:** Tactile Japanese linen paper, ink calligraphy, and botanical tea house calm—warm, grounding, zero eye strain.
- **Surfaces:** `canvas #F3EFE6`, `surfaceBase #FAF7F0`, `surfaceElevated #EFE9DC`, `borderSubtle #26211B14` (`0.5dp`), `textPrimary #23201C`, `textSecondary #6E655A`.
- **Accent:** Botanical Matcha (`#366B4F`) · **Material:** Warm Matte Translucent (`blur 14dp`, `floatingOpacity 0.88`, subtle paper `noiseGrain 0.03`).
- **Type & Shape:** `EDITORIAL_SERIF` headings + Tabular Sans numerals, `SOFT` pebble squircles (`22dp`), `SPACIOUS` density.
- **Default Timer Face:** `SWISS_MINIMALIST` in v1.0 (`EDITORIAL_VERTICAL` in v1.5).
- **Harmonious Subject Palette (6 Core of 12 — Botanical Dyes):** Matcha `#366B4F`, Indigo Dye `#355070`, Persimmon `#C85A32`, Cedar `#8C5A3C`, Moss `#6B7F3E`, Clay `#A26769`.

### 4. Braun 1968 *(Industrial Horology — Adaptive Light & Dark)*
- **Mood:** Inspired by Dieter Rams' Braun ET66 / T3 hardware: honest geometry, matte aluminum & graphite, crisp tactile instrument precision.
- **Surfaces (Light / Dark Adaptive):**
  - Light: `canvas #E9E9E4`, `surfaceBase #F4F4F0`, `textPrimary #1A1A19`, `borderSubtle #1A1A191A` (`0.5dp`).
  - Dark: `canvas #131312`, `surfaceBase #1C1C1A`, `textPrimary #EFEFE9`, `borderSubtle #FFFFFF18` (`0.5dp`).
- **Accent:** Signal Braun Orange (`#E85D04`) · **Material:** Matte Anodized (`blur 6dp`, `floatingOpacity 0.94`, `specularEdge 0.08`).
- **Type & Shape:** `SWISS_GROTESK` (`slashedZero: true`), `SHARP` instrument corners (`8dp`, `radiusScale 0.65`), `COMPACT` analyst density.
- **Default Timer Face:** `CHRONOMETER_RING` (`120` bezel ticks).
- **Harmonious Subject Palette (6 Core of 12 — Technical Draftsman):** Signal Orange `#E85D04`, Blueprint `#2B6CB0`, Drafting Green `#2F855A`, Cadmium Yellow `#CA8A04`, Graphite `#52525B`, Crimson `#C53030`.

### 5. Midnight Library *(Warm Nocturnal — Low Blue-Light)*
- **Mood:** Late-night desk lamp over walnut wood and cream paper—engineered specifically for `22:00–03:00` study sessions with drastically reduced harsh blue luminance.
- **Surfaces:** `canvas #0F0D0B` (supports 1-tap `oledTrueBlack #000000`), `surfaceBase #181411`, `surfaceElevated #221C17`, `borderSubtle #F5E6D316` (`0.5dp`), `textPrimary #EFE6D8`, `textSecondary #A69886`.
- **Accent:** Warm Brass Amber (`#D99B43`) · **Material:** Smoked Glass (`blur 18dp`, `floatingOpacity 0.84`).
- **Type & Shape:** `HOROLOGY_MONO` timer numerals + `EDITORIAL_SERIF` section titles, `BALANCED` squircles.
- **Default Timer Face:** `CHRONOMETER_RING` / `CALM_OLED_DIM` (Night Amber, `60s` auto-dim) in v1.0 (`MECHANICAL_FLIP` matte espresso split-flap cards in v1.5).
- **Harmonious Subject Palette (6 Core of 12 — Warm Nocturnal):** Brass `#D99B43`, Burnt Sienna `#D46A4C`, Olive Sage `#84A96C`, Dusk Teal `#5B9A9E`, Dusty Rose `#C77B8B`, Sand `#C2A878`.

### 6. Nordic Frost *(Translucent Glass & Glacier Clarity — Adaptive Light & Dark)*
- **Mood:** Crisp Scandinavian winter air with subtle procedural aurora mesh and showcase-grade frosted glass depth (respecting the strict `<= 20.dp` floating-only blur budget).
- **Surfaces (Dark Primary / Light Adaptive):**
  - Dark: `canvas #0B1117` (procedural aurora mesh `#0B1117 -> #102030 -> #0F172A`), `surfaceBase #121B24`, `surfaceFloating #1A2634` (`opacity 0.72`, `blur 20dp`, `specularEdge 0.24`), `textPrimary #F0F6FC`.
  - Light: `canvas #ECF2F8`, `surfaceBase #F8FBFE`, `surfaceFloating #FFFFFF` (`opacity 0.74`, `blur 20dp`), `textPrimary #0F172A`.
- **Accent:** Arctic Sky (`#38BDF8` dark / `#0284C7` light) · **Material:** High-Clarity Frost (`blur 20dp`, `saturationBoost 1.35`).
- **Type & Shape:** `SYSTEM_REFINED`, `SOFT` continuous corners (`20dp`), `COMFORTABLE` density.
- **Default Timer Face:** `SWISS_MINIMALIST` (`EDITORIAL_VERTICAL` option in v1.5).
- **Harmonious Subject Palette (6 Core of 12 — Glacier Minerals):** Arctic `#38BDF8`, Fjord `#60A5FA`, Pine `#2DD4BF`, Lichen `#86EFAC`, Heather `#C084FC`, Dawn `#FDA4AF`.

---

## 2.6 Implementation Phasing & Acceptance Verification Checklist

### Recommended Delivery Split (Reconciled Across `01`–`04`)

- **v1.0 MVP (Fast Daily Driver):**
  - Logical study-day boundary (`day_reset_minutes`, default **`0` = `00:00` midnight**, configurable `0..360` in 30-min steps) + atomic rollup projector (`active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`, `daily_duration_buckets`, `rollup_metadata`).
  - Zoomable 24-hour Subject Timeline (Classic 24×6 Grid + Continuous Ribbon), Daily/Weekly/Monthly/Yearly breakdowns, Contribution Heatmap, Daily Progress Rings.
  - Core Deterministic Stats: Focus Quality & Fragmentation (`Median`, `Longest`, `Pauses/hr`, `DWR >= 25m/45m`) + Rolling 7d/30d Momentum + **Simple D-Day Daily Pace Readout**.
  - Open Portability: Clean **CSV export** (sessions + daily summary), streaming **JSON export**, and atomic `VACUUM INTO` SQLite **`.motbackup` export/restore**.
  - Tokenized `ThemeSpecV1` engine + 12-slot OKLCH WCAG AA subject color resolver + **6 Curated Starter Themes** (*Obsidian Studio*, *Alabaster Paper*, *Kyoto Washi*, *Braun 1968*, *Midnight Library*, *Nordic Frost*) + Core Live Theme Editor (`Presets | Surfaces | Colors | Type | Clock`) + Material You Dynamic Color opt-in + 3 v1.0 Timer Faces (`SWISS_MINIMALIST`, `CHRONOMETER_RING`, `CALM_OLED_DIM`) + `.mottheme.json` & `MOT1:` text-code sharing.
- **v1.5 Power Analytics & Studio Expansion:**
  - **Full D-Day Burn-Up & Envelope Forecast Canvas Chart**, 24×7 Circadian Peak-Focus Matrix, Session-Length Distribution Histogram, Subject Balance & Drift View.
  - **CSV Importer** (column-mapping dry-run preview) + Scheduled SAF Auto-Backup.
  - `MECHANICAL_FLIP` 3D split-flap & `EDITORIAL_VERTICAL` Timer Faces, Gallery Wallpaper Smart Legibility Scrim + OKLab Accent Extraction, Scannable QR Code theme sharing, and CVD-Safe chart hatching mode.

### Engineering Acceptance Benchmarks (Must Pass Before Ship)

1. **Query Latency Gate:** Instrumented macrobenchmark on a seeded **3-year synthetic DB (`11,000` sessions, `26,000` segments)** verifies Analytics Hub cold-open (`Q1..Q6` + math + first draw) completes in **`< 50 ms`** (p95) on a mid-range Android test device.
2. **120Hz Scrubbing Gate:** Perfetto / `FrameMetricsAggregator` trace during continuous 5-second horizontal chart scrubbing records **`0` dropped frames (`> 8.33 ms`)** and **`0` chart recompositions** per pointer move.
3. **Math Correctness Unit Suite:** Deterministic golden tests cover:
   - Sessions crossing both the default `00:00` midnight reset (`day_reset_minutes = 0`) and a custom `04:00 AM` reset (`day_reset_minutes = 240`) split accurately with zero millisecond loss while preserving `split_group_id` continuity.
   - DST spring-forward (23h) and fall-back (25h) preserve exact UTC active durations.
   - Hamilton percentage rounding always sums to `100.0%`.
   - Type-7 Median/P90, OLS slope, D-Day forecast, and pause-grace merging match reference vectors to exact millisecond / `1e-5`.
4. **WCAG Contrast Automated Test:** Every one of the 6 curated starter themes—plus randomized fuzz inputs (pure white, pure black, neon wallpapers)—resolves through the theme compiler with `100%` pass rate on WCAG AA (`>= 4.5:1` text, `>= 3.0:1` chart fills).
5. **Backup Round-Trip Gate:** Export `.motbackup` -> wipe DB -> restore -> assert exact row count, exact rollup parity, and `PRAGMA integrity_check == "ok"`.
