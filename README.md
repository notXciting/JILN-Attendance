# JILN Attendance

[![Latest release](https://img.shields.io/github/v/release/notXciting/JILN-Attendance)](https://github.com/notXciting/JILN-Attendance/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-blue)](https://kotlinlang.org)

Android attendance app for **Jesus Is Lord Church · Nabua** Sunday services.

**Fully offline** — no internet permission, no accounts, no ads, no tracking.
All data stays on the device, plus the backup and export files in the folder
you choose.

- Package: `ph.jiln.attendance`
- Latest release: **v1.2.0** (see [Releases](https://github.com/notXciting/JILN-Attendance/releases))
- Minimum Android: 8.0 (API 26)

## Download & install

1. Download `JILN-Attendance-1.2.0.apk` from the
   [v1.2.0 release](https://github.com/notXciting/JILN-Attendance/releases/tag/v1.2.0).
2. Copy it to the phone and tap it (allow installation from unknown sources
   if prompted). Updates install right over previous versions.
3. On first launch, choose the folder where backups and exports will be
   saved (or continue without one and choose later in Settings).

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
- **Landscape full-screen preview** of the monthly or weekly sheet exactly as
  it will print: pinch to zoom (around your fingers), drag to pan while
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
└── ui/       Compose screens: home, members, attendance, export + preview,
              settings, onboarding, theme and shared components
app/src/main/assets/   JILN_Attendance_Sheet.docx template + embedded logo
app/src/test/          Unit tests (see below)
```

## Tests

`app/src/test` covers Sunday/week mapping, age calculation, profile
suggestions, sheet ordering and monthly/weekly member filtering (including
members added after the selected Sunday), weekly and monthly DOCX generation
(including multi-page continuation, XML well-formedness, the symbol-font
check runs, and generated visual-check samples), the backup schedule rules
(every change / daily / weekly), and the preview zoom/pan maths.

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
