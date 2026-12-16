# JILN Attendance

[![Latest release](https://img.shields.io/github/v/release/notXciting/JILN-Attendance)](https://github.com/notXciting/JILN-Attendance/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-blue)](https://kotlinlang.org)

Android attendance app for **Jesus Is Lord Church · Nabua** Sunday services.

**Fully offline** — no internet permission, no accounts, no ads, no tracking.
All data stays on the device, plus the backup and export files in the folder
you choose.

- Package: `ph.jiln.attendance`
- Latest release: **v2.0.0** (see [Releases](https://github.com/notXciting/JILN-Attendance/releases))
- Minimum Android: 8.0 (API 26)

## Download & install

1. Download `JILN-Attendance-2.0.0.apk` from the
   [v2.0.0 release](https://github.com/notXciting/JILN-Attendance/releases/tag/v2.0.0).
2. Copy it to the phone and tap it (allow installation from unknown sources
   if prompted). Updates install right over previous versions.
3. On first launch, choose the folder where backups and exports will be
   saved (or continue without one and choose later in Settings).

## What's new in v2.0.0

- **Reports** — new Report section in the Export tab: Monthly Attendance
  Summary, Sunday Service Report, Member Roster, Attendance Trends, and
  Follow-up/Absentee. A4 portrait preview exactly as printed; export PDF
  (primary) or CSV, plus share and print. Files land in the existing
  `Exports/` folder
- **Appearance** — Light / Dark / Follow system, app text size
  (System / Large / Largest), UI size (Compact / Standard / Large),
  four accent colors, bottom-bar label styles (Auto / Always / Icons
  only), a live preview card, and one-tap reset. Large-text clipping is
  fixed across every screen, including the bottom bar at 2.0×
- **Better report data** — a member counts from their creation date *or*
  their first attended Sunday, whichever is earlier (attendance recorded
  before `createdAt`, e.g. after a restore, still counts); a member
  archived before a date is still excluded. Sundays with no attendance
  recorded are skipped for averages/streaks, never counted as absences
- **Preview in portrait** — the attendance sheet preview stays upright in
  whatever orientation the phone is in; the exported DOCX remains the
  original 13 × 8.5 in landscape page
- **Settings in backups** — appearance and backup options travel inside
  the backup JSON and are re-applied on restore (the chosen folder stays
  out; older app versions simply ignore the block)
- **Polish** — no repeated church name under the report logo, Back from
  a report preview keeps your month/Sunday/options/format, larger
  home-screen logo, About shows “Developed by Jee”

## Features

### Members

- Clean, **card-based** member list (never a table) with search and profile
  filters: **M, W, YA, KKB, KIDS, FT, VISIT**
- Add/edit form with selectable profile cards, birthdate picker with
  automatic age, optional manual age override, cellphone number, and a
  **suggested profile** based on age and gender
- Archive/unarchive members without losing their history

### Attendance

- Single scrollable list of members, grouped by profile, with a layout that
  works well with large system fonts
- Pick a month and Sunday (Week 1–5), tap to mark present
- Search, **Mark all / Clear**, and quick-add for first-timers and visitors

### Export & sheet preview

- **Monthly or weekly export**: choose monthly (all Sundays of a month) or
  weekly (one Sunday picked from the month), then preview and export
- **Full-screen preview** of the monthly or weekly sheet exactly as it will
  print, shown upright in whatever orientation the phone is in (the sheet
  itself stays a landscape page): pinch to zoom (around your fingers), drag to pan while
  zoomed, double-tap to zoom to 250% / back to fit, or use the **− / % / +**
  controls in the header. Swipe pages at fit zoom; paging pauses while zoomed.
  The header file name is never covered by the sheet.
- The Export screen keeps the selected mode (Monthly or Weekly), month, and
  Sunday after you open and close Preview.
- Export a **DOCX** generated from the church's original
  `JILN_Attendance_Sheet.docx` template: same embedded logo, 13 × 8.5 in
  landscape page, colors, WEEK/ATTENDANCE and PROFILE columns, and NOTES
  footer
- Weekly sheets show the heading `For the Week of: <date>` and one merged
  **ATTENDANCE** column for the selected Sunday; the file name is
  `JILN_Attendance_<Month>_<Year>_Week_<N>.docx`
- Only members with at least one attendance mark in the selected period are
  included. A weekly sheet includes every member marked present on that
  Sunday, even members added to the app after that Sunday
- 24 members per page; additional members continue on page 2, 3, … with the
  logo and period line repeated and numbering continuing
- Sheet order: **M → W → YA → KKB → KIDS → FT → VISIT**, then alphabetical
- Wide NAME column (3.54 in), narrow PROFILE check boxes (0.55 in), and a
  centred “For the Month of:” or “For the Week of:” line. Preview and DOCX
  share one column-layout definition so they can never drift apart
- ✓ in each attended WEEK column and in the member's PROFILE column. Check
  runs use **Segoe UI Symbol** (which contains U+2713) instead of the
  template's Arial — Arial has no ✓ glyph, so Word could show a
  missing-character box even though the phone preview looked correct
- Birthdate as `MM/dd/yyyy`; age computed as of the end of the exported
  month; long names shrink automatically to fit the fixed 24-row page

### Reports

- The Export tab has an **Attendance sheets | Reports** switch. Reports are
  professional, read-only summaries drawn from the same data, with a
  portrait A4 preview (pinch zoom, page swipe) exactly as they print:
  - **Monthly Attendance Summary** — KPI tiles, Sunday-by-Sunday table
    (present / absent / first-timers / visitors / rate), per-profile
    breakdown and a present-per-Sunday chart
  - **Sunday Service Report** — totals and rate for one Sunday, profile
    breakdown, first-timers & visitors present, and an absentee list with
    last-attended dates
  - **Member Roster / Directory** — by profile (or one profile), with age,
    gender, phone and status; archived members optional
  - **Attendance Trends** — last 6 or 12 months: average per Sunday, unique
    attendees, rate, best/lowest month and a trend chart
  - **Follow-up / Absentee Report** — active members absent for at least
    2–5 recorded Sundays in a row, with phone numbers (Sundays with no
    attendance recorded are skipped, not counted as absences)
- Export as **PDF** (built with Android's built-in renderer — what you see
  in preview is what prints) or **CSV** (UTF-8 with BOM, opens cleanly in
  Excel), saved as `JILN_Report_*.pdf/csv` in the same `Exports/` folder.
  Reports can also be **shared** (system share sheet) or **printed**
  directly from the preview
- The setup is kept: pressing Back from a preview returns to
  the exact same setup (month, Sunday, options, format) on every report
  screen
- Averages divide by Sundays with attendance recorded; attendance rates
  use members active on the relevant date. “Active” means created on or
  before that date *or* already having an attendance record then — so a
  member whose attendance predates their `createdAt` (restores can do
  that) counts from their first attended Sunday. A member archived
  before a date never counts for it

### Appearance & accessibility

- **Theme:** Light, Dark, or Follow system (Settings → Appearance)
- **App text size:** System / Large / Largest, layered on top of the phone's
  own font-size setting (combined scale capped at 2.0×)
- **UI size:** Compact / Standard / Large — grows spacing and controls
  without changing text size
- **Accent color:** Navy & Gold (default), Royal Blue, Forest Green or
  Burgundy for buttons and highlights (printed sheets are unchanged)
- **Bottom bar labels:** Auto (default) shrinks labels like “Attendance” to
  fit on one line at large font scales instead of wrapping/clipping;
  Always, or Icons only, are also available
- A live preview card on the Appearance screen shows a sample row, button,
  chip and bottom bar at the current settings, with one-tap reset

### Backup & restore

- Choose any folder on the device with the Android system folder picker —
  no storage permission is ever requested
- Inside it, the app keeps two subfolders:
  `Backups/` for human-readable JSON backups
  (`JILN_Backup_YYYY-MM-DD_HHmmss.json`) and `Exports/` for exported sheets
  (`JILN_Attendance_<Month>_<Year>.docx` for monthly and
  `JILN_Attendance_<Month>_<Year>_Week_<N>.docx` for weekly)
- **Auto-backup frequency** is configurable in Settings:
  **Every change** (a few seconds after any edit, and when you leave the app),
  **Daily** (first open of each day), or **Weekly** (after 7 days)
- **Retention** setting keeps the last **3, 5, 10, or 20** backups and
  deletes older ones automatically (exports are never deleted)
- **Back up now** always writes immediately, whatever the schedule
- Each backup also stores your **appearance and backup settings** (theme,
  accent, text size, UI size, tab labels, auto-backup on/off and frequency,
  keep-count) in an optional `settings` block; restoring applies them. The
  chosen folder itself is not stored (Android folder permission is
  device-specific), and older app versions simply ignore the block
- Restore shows a summary first, saves a safety backup of current data
  before replacing anything, and still lists backups written by older
  versions directly in the chosen folder

### Privacy

- **100% offline:** the app declares no permissions at all — in particular,
  no `INTERNET` permission, no accounts, no ads, no analytics
- Backup files are plain-text JSON and are **not encrypted** — keep the
  chosen backup folder somewhere safe (for example, copy it to a computer
  or your own cloud drive)

## Build from source

Requirements: **JDK 17** and **Android SDK 35**.

```powershell
# Windows (PowerShell)
$env:JAVA_HOME = "<path-to-your-JDK-17>"
.\gradlew.bat assembleDebug        # debug APK
.\gradlew.bat testDebugUnitTest    # unit tests (also writes sample DOCXs to app/build/testSample)
.\gradlew.bat assembleRelease      # minified release APK (unsigned unless signing is configured)
```

```bash
# Linux / macOS
export JAVA_HOME="<path-to-your-JDK-17>"
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

On Windows, `local.properties` must contain the SDK path (Windows paths must
stay backslash-escaped, e.g. `sdk.dir=C\:\\Android\\Sdk`):

```properties
sdk.dir=C\:\\path\\to\\Android\\Sdk
```

The project also opens directly in Android Studio.

### Release signing (optional)

The debug build and unit tests need no signing setup. To produce a signed
release (required to update phones that already installed the app — updates
must keep the same signing key), generate a keystore once:

```bash
keytool -genkeypair -v -keystore jiln-release.jks -alias jiln \
  -keyalg RSA -keysize 2048 -validity 10000
```

Then add the following to `local.properties` (it is gitignored — **never
commit `local.properties` or your keystore**):

```properties
jiln.storeFile=C:/path/to/jiln-release.jks
jiln.storePassword=<your-keystore-password>
jiln.keyAlias=jiln
jiln.keyPassword=<your-key-password>
```

**Back up the keystore and its passwords.** Without the same key, future
versions cannot be installed as updates on phones that already have the app.

## Project structure

```
app/src/main/java/ph/jiln/attendance/
├── data/     Room database, members/attendance, settings (DataStore),
│             SAF folder access, JSON backup/restore, backup scheduling
├── export/   Sheet layout constants, row building, DOCX writer
│             (injects data into the bundled template)
├── report/   Report models, builder, painter, PDF + CSV writers
└── ui/       Compose screens: home, members, attendance, export + preview,
              reports, appearance, settings, onboarding, theme and
              shared components
app/src/main/assets/   JILN_Attendance_Sheet.docx template + embedded logo
app/src/test/          Unit tests (see below)
```

## Tests

`app/src/test` covers Sunday/week mapping, age calculation, profile
suggestions, sheet ordering and monthly/weekly member filtering (including
members added after the selected Sunday), weekly and monthly DOCX generation
(including multi-page continuation, XML well-formedness, the symbol-font
check runs, and generated visual-check samples), the backup schedule rules
(every change / daily / weekly), appearance scale and fitted tab-label
maths, report building (monthly/sunday/roster/trends/follow-up, including
members whose attendance predates their creation date), and the preview
zoom/pan maths — 47 tests in total.

Run them with `./gradlew testDebugUnitTest` (Windows: `.\gradlew.bat testDebugUnitTest`).

## Notes

- The bundled DOCX template and logo in `app/src/main/assets` are the
  church's assets, kept verbatim by the exporter; the launcher icon uses the
  church emblem (cropped without the wordmark so launcher masks like circles
  and squircles never clip it).
- Folder access uses the Android system picker and is remembered across
  restarts. If access is revoked, the app says so and lets you pick the
  folder again in Settings.
- No license file is included: all rights reserved. The bundled church
  template/logo assets belong to Jesus Is Lord Church · Nabua.
- Developed by Jee.
