# JILN Attendance

[![Latest release](https://img.shields.io/github/v/release/notXciting/JILN-Attendance)](https://github.com/notXciting/JILN-Attendance/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-blue)](https://kotlinlang.org)

Android attendance app for **Jesus Is Lord Church · Nabua** Sunday services.

**Fully offline** — camera is the only permission (used only for QR
check-in); no internet permission, no accounts, no ads, no tracking.
All data stays on the device, plus the backup and export files in the folder
you choose. Each phone serves **one location** and keeps its own data:
there is no phone-to-phone sync, so backups are how data moves between
phones.

- Package: `ph.jiln.attendance`
- Latest release: **v3.2.0** (`versionCode 12`; see [Releases](https://github.com/notXciting/JILN-Attendance/releases))
- Minimum Android: 8.0 (API 26)

## What's new in v3.2.0

- **One location per phone** — phone-to-phone sync is removed; each phone keeps its own data, and backups are how data moves between phones.
- **First-run setup** — choose the folder, type this phone's location name or restore a backup; the location can be renamed later in Settings. Restoring backups made at other locations and QR check-in on a fresh install are fixed.
- **Present-only attendance** — Serving is removed from attendance, reports and exports; every mark counts as present.
- **Simpler member cards in Attendance** — the Present button is gone; tap any member card to mark or unmark them. A themed check badge on the right shows who is present.
- **Import old QR code** — on Member detail, next to Regenerate QR, scan an old printed card with the camera or pick an image of it. After you confirm, the old token is saved for that member and the old card works again. Codes that belong to another member are blocked; the current QR code keeps working.
- **ID cards** — choose exactly which members to include, and print the location name on each card. Renaming the location does not break printed QR cards.
- **Appearance** — the live preview is pinned at the top, so it stays visible while you change the settings below it.
- **Backups** — keep the last **5** backups by default (was 20); the restore button is now labelled "Restore from a backup file".
- **Member details** — the phone number now lines up with the other detail values, with the call button at the right edge.

## What's new in v3.1.0

- **Tested database migrations** — Room schemas are exported and the 1→2→3 upgrade is checked by a migration test on a real old database; the pre-migration safety copy is unit-tested.
- **Backup and sync safety** — backup JSON is unit-tested (v1 conversion, v2 round trip); optional fields no longer become the string "null" on Android; a sync import writes a safety backup first when a folder is set, and the import dialog names each conflicting person with the field values that are kept or lost.
- **Folder health** — Settings shows when the backup folder is no longer accessible, with a Check-folder button; backups are ordered by the timestamp in their file name when a provider reports no modification time.
- **Correct report numbers** — reports are scoped to the selected location's members (no home location counts under Main Church), guests stay out of member figures, Present and Absent always add up, and rates use the same members on the same recorded Sundays.
- **Attendance flow** — opening a gathering from Home or Gatherings keeps its location and date; Team phones start on their assigned location; a manual location pick persists; Mark all skips guests; guests are badged; bulk marks write the version counter once.
- **Members & accessibility** — Convert to regular member clears guest status, the delete dialog describes what really happens, Present buttons are 48dp, and chips announce their selected state.

## What's new in v3.0.0

- **Locations & gathering types** — editable Main Church + extension locations (Topas Sogod, Sto. Domingo, Dolorosa) and gathering types. Gatherings have type, location, date, time and title; several can share a day.
- **Gathering-centric attendance with roles** — choose location and gathering; mark Attendee or Serving. Serving team members are excluded from default headcounts.
- **People status & guests** — Member/Guest status separate from FT/VISIT. Guests quick-added at any gathering are excluded from member lists, roster and absentee reports, appear on Sunday sheets under FT/VISIT, and can be promoted without losing history or QR cards.
- **Offline sync** — send/import sync files via Quick Share or Bluetooth. Version vectors detect concurrent edits; merging never wipes and is idempotent. Deletions are tombstones, duplicate people are flagged for confirmation, and combining redirects old IDs. Team phones must import main data before recording attendance and have an assigned location.
- **Sheets & reports by location/event** — Sunday DOCX sheets include the location name; event gatherings export Member/Guest name lists (PDF/CSV).
- **Overall report builder** — weekly, monthly, yearly or custom range with location, gathering-type, guest and serving filters, total attendance + unique people, and savable presets.
- **Migration safety & backups** — old database is copied automatically before upgrading; backup v2 stores the full schema while version 1 backups still restore. Existing QR tokens remain unchanged.
- **Reports show their location** — every report header and PDF footer names the selected location (or locations), and file names carry it too: `JILN_Report_Monthly_Summary_Topas_Sogod_December_2026.pdf`. Overall exports use `All_Locations` when unfiltered.
- **Report explanations & compact KPI tiles** — the gold **?** button on a report preview opens a wide, height-capped "What the numbers mean" dialog explaining every tile and column; turn on **Include explanations in PDF** to print the same page. KPI tiles are smaller, fill each row flush, and headers were renamed for clarity ("Attendances", "Unique people", "Attendance rate").
- **Single-row filters & clearer Home filter** — location/type/gathering chip rows scroll sideways on one row instead of wrapping; on Home's navy "This Sunday" card the selected location is now a solid gold pill with a check mark.

## Download & install

1. Download `JILN-Attendance-3.2.0.apk` from the
   [v3.2.0 release](https://github.com/notXciting/JILN-Attendance/releases/tag/v3.2.0).
2. Copy it to the phone and tap it (allow installation from unknown sources
   if prompted). Updates install right over previous versions.
3. On first launch, choose the folder where backups and exports will be
   saved (or continue without one and choose later in Settings).

## What's new in v2.1.0

- **Age-based profiles with a second check** — when a birthdate **or a
  manual age** is present, the main profile is derived automatically from
  age/gender and (with a birthdate) moves when a birthday crosses a band.
  Age bands are the **Main profile**; **First Timer (FT)** and
  **Visitor (VISIT)** are optional checks that ride beside any main profile
- **QR check-in** — every member gets a random QR code (no name/details in
  the code). Tap **Scan QR** at the bottom-right of Attendance to scan a
  card at the door: it marks the member present, beeps/vibrates, and shows
  "Already present" on a repeat scan instead of toggling them off.
  First-timers, visitors, and forgotten cards still use manual search
- **Printable ID cards & stickers** — new **ID cards** section in the Export
  tab prints wallet cards or stickers (Letter PDFs in `Exports/`) with
  preview, share, and print
- **ID cards as PNG images** — **Export PNG images** saves one PNG per
  selected member (same card or sticker layout as the PDF, 300 DPI) into a
  dated folder under `Exports/`
- **Easier preview dragging** — one-finger drag now pans sheet, report and
  ID-card previews at any zoom, with limits that match each page size (so
  portrait reports and cards pan vertically) while page swiping still
  works at fit zoom
- **QR codes survive backups** — each member's random QR token and second
  profile check are stored in backup JSON. **Regenerate QR** in Member
  detail retires a lost member's old printed card immediately

## What's new in v2.0.0

- **Reports** — new Report section in the Export tab: Monthly Attendance
  Summary, Sunday Service Report, Member Roster, Attendance Trends, and
  Follow-up/Absentee. A4 portrait preview exactly as printed; export PDF
  (primary) or CSV, plus share and print. Files land in the existing
  `Exports/` folder
- **Appearance** — Light / Dark / Follow system, app text size
  (System / Large / Largest), UI size (Compact / Standard / Large),
  four accent colors, bottom-bar label styles (Auto / Always / Icons
  only), a live preview card pinned above the options, and one-tap reset. Large-text clipping is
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

### Setup & this phone's location

- First launch asks for exactly **one location**: type its name, or load a
  backup file, which restores that backup's location and all of its members,
  gatherings and attendance. A backup carrying more than one location is
  refused with an explanation.
- Choosing the **backup/export folder** is optional at setup (Android's
  folder picker; no storage permission) and can be changed later in Settings.
- The location can be **renamed** any time in Settings. Every member,
  gathering, sheet and report on the phone belongs to it.
- **No phone-to-phone sync:** each phone is standalone. Share a backup file to
  move data to another phone.

### Members

- Clean, **card-based** member list (never a table) with search and profile
  filters: **M, W, YA, KKB, KIDS, FT, VISIT** (filters/search match either
  check on dual-profile members)
- Add/edit form with birthdate picker and automatic age. **With a
  birthdate or a manual age, the Main profile is derived from
  age/gender** and not hand-picked; without any age it stays manual.
  Either way, any main profile may also carry an optional **First
  Timer** or **Visitor** check
- Archive/unarchive members without losing their history, and regenerate a
  member's QR code from Member detail when a card is lost
- **Import old QR** on Member detail (next to Regenerate QR) brings an old
  printed card back to life: scan the old card with the camera or pick an
  image of it, then confirm. A code that belongs to another member is blocked;
  the current QR code keeps working

### Attendance

- Single scrollable list of members, grouped by profile, with a layout that
  works well with large system fonts
- Pick a month and week (or any gathering of the month), then tap
  a member's card to mark them present. A themed
  check badge on the right shows who is marked present, and a note above the list
  explains the mark. Guests carry a **Guest** badge and are left out of the
  member headcount and progress.
- **Scan QR** extended button (bottom-right, above the nav bar) opens the
  camera scanner for the selected gathering: a valid card marks the member
  present with a beep/vibration and name banner; rescanning shows
  **Already present** and never unmarks them; archived/unknown cards are
  reported without marking. Torch toggle included; camera permission is
  requested only when scanning is first used
- Search, **Mark all / Clear**, and quick-add for first-timers and visitors.
  Mark all marks only active non-guest members; Clear asks first.

### Export & sheet preview

- **Monthly or weekly export**: choose monthly (all Sundays of a month) or
  weekly (one Sunday picked from the month), then preview and export
- **Full-screen preview** of the monthly or weekly sheet exactly as it will
  print, shown upright in whatever orientation the phone is in (the sheet
  itself stays a landscape page): pinch to zoom (around your fingers), drag
  with one finger to pan at any zoom, double-tap to zoom to 250% / back to
  fit, or use the **− / % / +** controls in the header. Swipe pages at fit
  zoom; paging pauses while zoomed.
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
- ✓ in each attended WEEK column and in the member's PROFILE column(s) —
  dual-profile members get both ticks (e.g. YA + FT). Single-check rows are
  byte-identical to earlier exports. Check
  runs use **Segoe UI Symbol** (which contains U+2713) instead of the
  template's Arial — Arial has no ✓ glyph, so Word could show a
  missing-character box even though the phone preview looked correct
- Birthdate as `MM/dd/yyyy`; age computed as of the end of the exported
  month; long names shrink automatically to fit the fixed 24-row page

### QR ID cards & stickers

- In the Export tab's **ID cards** section, print per-member QR codes for
  active members (optional profile filter; alphabetical), with a
  Letter-page preview (pinch zoom/page swipe), **Export PDF**, share, and
  print — saved to `Exports/` as `JILN_QR_ID_Cards_<date>.pdf` or
  `JILN_QR_Stickers_<date>.pdf`
- **Export PNG images** saves one image per selected member (same card or
  sticker layout as the PDF, 300 DPI) into
  `Exports/JILN_QR_ID_Cards_<date>/` or `Exports/JILN_QR_Stickers_<date>/`,
  named `01_<Member_Name>.png`, `02_...` in alphabetical order
- **Choose members** (search, checkboxes, **Select all**, **Clear** and a
  selected count) limits the preview, PDF, PNG images, print and share to the
  chosen people. The profile filter narrows the same selection without
  changing it, so choices survive searching or switching profile.
- **Make ID card** on a member's page opens ID cards with only that member
  selected.
- **Wallet cards:** 3.5 × 2.25 in, 8 per Letter page, navy/gold band with
  name, profile check(s), and QR. **Stickers:** 2.625 × 1 in, 30 per page,
  QR + name + profile check(s)
- The QR encodes only `JILN1:<random token>` — never a name, phone, or
  database id. Regenerating a member's QR (Member detail) invalidates all
  previously printed cards for that member; **Import old QR** saves an old
  card's token back for that member when the backup is lost but the card
  still exists

### Reports

- The Export tab has a **Sheets | Reports | ID cards** switch. Reports are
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
- Dual checks: FT/VISIT figures count a member carrying that check as
  primary **or** secondary, while age-band breakdowns use the primary
  profile — so guest rows can overlap age rows (noted in the reports)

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
- **Retention** setting keeps the last **3, 5, 10, or 20** backups
  (**5** by default) and deletes older ones automatically (exports are never
  deleted)
- **Back up now** always writes immediately, whatever the schedule
- Each backup also stores your **appearance and backup settings** (theme,
  accent, text size, UI size, tab labels, auto-backup on/off and frequency,
  keep-count) in an optional `settings` block; restoring applies them. The
  chosen folder itself is not stored (Android folder permission is
  device-specific), and older app versions simply ignore the block
- Member entries also carry the optional **second profile check** and the
  member's **QR token**, so printed cards keep working after a restore.
  Backups made before QR existed restore cleanly: tokens are issued and
  birthdate profiles derived during restore (v1 backup files are converted
  on restore; the current format is v2)
- Restore shows a summary first, saves a safety backup of current data
  before replacing anything, and still lists backups written by older
  versions directly in the chosen folder

### Privacy

- **100% offline:** the only permission declared is `CAMERA` (requested at
  runtime, only when QR scanning is used) — no `INTERNET` permission, no
  accounts, no ads, no analytics. Barcode scanning runs on-device with a
  bundled model; nothing is uploaded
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
├── data/     Room database, members/attendance, the phone's location and
│             gatherings, settings (DataStore), SAF folder access,
│             JSON backup/restore (v1 + v2), database safety copy,
│             backup scheduling, version vectors and duplicate detection
├── export/   Sheet layout constants, row building, DOCX writer
│             (injects data into the bundled template), QR card/sticker
│             PDF renderer and PNG image writer
├── report/   Report models, builders (per-report and overall), KPI grid,
│             glossary, painter, PDF + CSV writers
└── ui/       Compose screens: setup, home, members, attendance (+ QR
              scanner), export + preview, QR cards, reports, manage (types),
              appearance, settings, theme and shared components
app/src/main/assets/   JILN_Attendance_Sheet.docx template + embedded logo
app/src/test/          Unit tests (see below)
app/src/androidTest/   Database migration + Android JSON parsing tests
```

## Tests

`app/src/test` covers Sunday/week mapping, age calculation, profile
suggestions, profile derivation at every age-band boundary (birthdate and
manual-age auto-select, yearly birthdate rollover, legacy guest migration
to an optional check, secondary
sanitization), QR token format/payload/uniqueness and restore-time token
issuing, dual-check sheet ticking (with single-check output unchanged),
QR selection/layout/page counts, PNG image file naming, sheet ordering and monthly/weekly member
filtering (including members added after the selected Sunday), weekly and
monthly DOCX generation (including multi-page continuation, XML
well-formedness, the symbol-font check runs, and generated visual-check
samples), the backup schedule rules (every change / daily / weekly),
appearance scale and fitted tab-label maths, report building
(monthly/sunday/roster/trends/follow-up, including members whose attendance
predates their creation date and dual-check FT/VISIT counting), gatherings,
roles, guests and promotion, duplicate detection and ID combining, backup v2
restore, database safety copy, event name lists, overall report builder and
presets, report headers and file names, report glossary and KPI grid sizing,
glossary dialog sizing, the preview zoom/pan maths, the backup JSON codec,
setup and restore rules (one location per phone, empty backups skipped),
ID-card member selection, the ID card's location label and the QR check-in
decision logic — 165 tests in total.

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
