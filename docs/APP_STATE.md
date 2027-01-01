# JILN Attendance — Current App State

Documented on 24 December 2026 from the code on `feature/standalone-single-location`
(app version 3.1.0, versionCode 11). **The code is the source of truth**;
`README.md` and `docs/APP_AUDIT.md` were checked against it and disagreements are
listed in [Gaps](#6-gaps).

Unit tests at documentation time: `.\gradlew.bat testDebugUnitTest` → **BUILD SUCCESSFUL,
170 tests, 0 failures** (JDK 17 required; the machine's default JDK 25 cannot run Gradle 8.13).
Instrumented tests (`connectedDebugAndroidTest` on an emulator): **2 tests, 0 failures**.

## 0. What changed in 5.0.0 (revamp branch; Shepherd's Companion Waves 0-1)

State at 5.0.0 (`versionCode 23`): `.\gradlew.bat testDebugUnitTest` -> **BUILD SUCCESSFUL,
**480 unit tests in 53 classes, 0 failures** (JDK 17 required). The 5.0.0 additions
(including the final 5.0.0 items below: scoped past-attendance unlock, sheet sort rows,
removed members on sheets and the grey "(removed)" label, the rebuilt sample data and the
report/attendance audit fixes) are in the table. Sections 1-6 below describe the
3.1.0 baseline and are kept as background; the 5.0.0 additions are:

| Area | What the user can do | Main files | Tests |
|------|----------------------|------------|-------|
| Home command center | Today / Next gathering card (Open button), Care today card (count + top reasons, opens Care queue), Month pulse bar chart (tap a Sunday), Get started checklist while incomplete, header search icon. This Sunday hero, month snapshot and backup card remain | `data/HomeModel.kt`, `ui/HomeScreen.kt`, `ui/Charts.kt` | `V5EnginesTest` (HomeModel) |
| Care queue | Settings -> Care & help -> Care queue, or Home Care card. Open / Snoozed / Done buckets; per-person reason, phone, last contact; Call / Text (system intents, no permissions), Log contact, Contacted, Snooze, Move to open, Reopen; absent threshold 2/3/4/5 recorded Sundays | `data/CareRules.kt`, `data/CareQueueModel.kt`, `ui/CareQueueScreen.kt`, `data/SettingsRepository.kt` (careAbsentThreshold) | `V5EnginesTest` (CareRules), `CareTasksTest` (CareQueueModel) |
| Care Queue durability (schema v6) | Every rule item becomes a stored `follow_up_tasks` row with a deterministic UUID (kind + person + anchor date), so two phones reading the same attendance produce the same row. Tasks close automatically with a recorded outcome when the reason is gone (attended again, guest returned/promoted, birthday passed); snoozed/contacted/done and hand-made tasks live in the database; `contact_logs` keeps each call/text/visit with note and next step. Member detail has a Care & follow-ups card (tasks, Log contact, Add follow-up, contact history). Contacted/Snoozed id sets from the 5.0 preview builds are carried over on the first reconcile. Tasks and logs round-trip through backups | `data/CareTaskEngine.kt`, `data/Entities.kt` (`FollowUpTask`, `ContactLog`, `MIGRATION_5_6`, DB version 6, `app/schemas/.../6.json`), `data/CareQueueModel.kt`, `data/AppRepository.kt` (`reconcileCareTasks`, `setCareTaskStatus`, `addCustomCareTask`, `logContact`), `data/SyncIds.kt` (`followUpTaskUuid`, `newTaskUuid`), `data/BackupJson.kt`, `data/BackupManager.kt`, `ui/AppViewModel.kt`, `ui/CareQueueScreen.kt`, `ui/MembersScreens.kt` | `CareTasksTest` (15) |
| Scanner 2.0 (schema v5) | Door-mode scanner: header with torch, camera switch (front camera for a member's own phone) and close; live **Checked in (N)** strip newest-first with clock time and **Undo last**; duplicate, overlap (two cards scanned too close), expired, retired and unknown banners; **New here?** opens the guest form preset to the gathering. Pure `QrScanEngine` state machine, token expiry and purpose columns; legacy cards (no expiry/purpose) keep working | `data/QrScanEngine.kt`, `data/QrTokens.kt`, `data/QrCheckIn.kt`, `data/Entities.kt` (`MIGRATION_4_5`, `5.json`), `data/AppRepository.kt`, `ui/ScanQrScreen.kt` | `QrScanEngineTest` (17), `V5EnginesTest` |
| Member 360 attendance card | Rate ring, current/longest streak, missed recently, last attended, recent present/absent timeline; guest visit count instead of a rate | `data/MemberMetrics.kt`, `ui/MembersScreens.kt` | `V5EnginesTest` (MemberMetrics) |
| Member 360 extras | Call and Text quick actions on Member detail (system dialer / SMS, no permissions) and Share summary (text report: 8- and 12-gathering rate, streaks, last attended) | `data/MemberMetrics.kt`, `ui/MembersScreens.kt` | `Wave1DirectoryMergeTest` |
| Directory upgrades | Sort menu (Name, Profile order, Age, Recently attended, Longest absent), fixed Everyone / Members / Guests scope row (Everyone, the default, includes first-timers and guests), Filters sheet with counts (profile: All profiles, Men, Women, Young Adult, Young People, Children, First Timer, Visitor; quick filters: Returning guests, Birthdays this month, No phone, Not in 3 weeks, Recently added; Show archived) where quick filters combine with AND, active-filter chips, phone search that ignores spaces, dashes and the +63 / 0 prefix | `data/MemberDirectory.kt`, `data/MemberListFilters.kt`, `ui/MembersScreens.kt` | `Wave1DirectoryMergeTest`, `MemberListFiltersTest` |
| Members CSV export & import (5.0) | Members screen **⋮** menu: **Export members (CSV)** opens a dialog with **Include removed members** (on by default) and writes `Exports/JILN_Members_YYYY-MM-DD.csv` (header `Name, Nickname, Phone, Birthdate, Age, Gender, Profile, Second profile, Status, Notes, Archived, Removed`, one row per active person, archived included, merged left out; `Removed` holds the Trash date of a removed member and is blank otherwise; Age only when no birthdate). **Import members (CSV).** reads that same shape (headers matched by name, any order, extra columns ignored; dates `YYYY-MM-DD` or `M/d/yyyy`; gender Male/Female; profile code or name; status Member/Guest), then shows a **preview dialog** marking each row Add / Skip (duplicate, or `Marked removed in file` when the row has a `Removed` date) / Fix (reason) with counts, and only the Add people are saved. Duplicate rule: same name (case/spacing ignored) and the same phone digits or the same birthdate; a row with no phone and birthdate matches on name; different phone and different birthdate means a new person; repeats inside the file are skipped; existing members are never overwritten; a row with no age, gender or profile imports as Young Adult (YA), the add-member form's default, and the preview summary shows the chosen profile | `data/MemberCsv.kt`, `data/AppRepository.kt` (`exportMembersCsv`, `planMembersImport`, `importMembers`), `ui/AppViewModel.kt`, `ui/MembersScreens.kt` (`MemberImportDialog`) | `MemberCsvTest` |
| Trash & restore / history-safe (5.0) | Deleted people move to Trash (Members screen) and can be restored or removed forever. Past gatherings, past reports and past exports keep removed members, badged **Removed** (Trash date), and archived members, badged **Archived**, on past gatherings only; those rows are view-only, long-press shows read-only details + Restore hint. **Remove forever** is a true erase and warns how many attendance records go with the person. Event list export marks removed attendees `Removed` and adds a note; past-period reports include removed members in totals with a footnote. Members multi-select delete: long-press a card or Members **⋮** -> **Select members**, checkboxes, **All visible**, **N selected - Delete** bar, confirm dialog + **Undo** snackbar; Delete only | `data/PastAttendance.kt`, `data/MemberDirectory.kt`, `data/AppRepository.kt`, `data/ReportBuilder.kt` (`report/*`), `ui/TrashScreen.kt`, `ui/AttendanceScreen.kt`, `ui/AttendanceSheets.kt`, `ui/MembersScreens.kt`, `ui/Components.kt`, `ui/AppViewModel.kt` | `PastAttendanceTest`, `Wave1DirectoryMergeTest`, `MemberCsvTest` |
| Read-only past attendance (5.0) | On by default (`AppSettings.pastAttendanceLock`, device-local). A gathering dated before today shows a **Read-only past attendance** banner and its member list becomes a plain read-only list (no tap circle, small check + **Present**, muted names, long-press details); taps, long-press sheet, select mode, Mark all, Mark visible, Clear, quick-add and QR check-in refuse, and the repository refuses attendance writes; today stays editable. Toggle in the Attendance summary **⋮** menu and Settings -> Attendance (warning on enabling, confirm on disabling). QR scan gets a LOCKED result. **Unlock** (banner or ⋮ menu) opens a scope sheet: **This gathering**, **This week** (Mon-Sun), **This month**, **All past gatherings** (confirm, turns the lock setting off) and **Cancel**. Scoped unlocks live in memory only (`PastAttendance.ScopedUnlock`), are enforced in `AppRepository` (so QR, bulk, clear, walk-ins and notes respect the scope), re-lock when leaving the Attendance screen or closing the app (rotation keeps them), and the banner shows **Unlocked: ... - locks again when you leave Attendance** with **Lock again** | `data/PastAttendance.kt`, `data/SettingsRepository.kt`, `data/AppRepository.kt`, `data/QrCheckIn.kt`, `data/QrScanEngine.kt`, `ui/AttendanceScreen.kt`, `ui/AttendanceSheets.kt`, `ui/ScanQrScreen.kt`, `ui/SettingsScreen.kt`, `ui/AppViewModel.kt` | `PastAttendanceTest`, `QrCheckInTest`, `QrScanEngineTest` |
| Sample data rebuilt (5.0) | Demo seeding writes attendance lock-free (`AppRepository.writeAttendanceStatus`, `seedDemoAttendance`) so the default read-only lock no longer drops the sample marks; re-adding sample data reuses existing DEMO people/gatherings and refills attendance. 20 DEMO people across every profile (incl. first-timers, a visitor and one lapsed member), 13 weekly services (~3 months), walk-in headcounts on each, join dates spread over recent weeks/years, birthdays in the next week | `data/DemoData.kt`, `data/AppRepository.kt` | `Wave5PlatformTest` |
| Sheet rows: sort & removed members (5.0) | Export screen **Sort rows** chips in one sideways-scrolling row, in enum order: Profile (default), Name A-Z, Name Z-A, Age (oldest first), Age (youngest first) (no age = last, then name), Most attendance, Least attendance (monthly only; weekly hides the two attendance orders and falls back to Profile). Sheets keep removed (Trash) members who have attendance in the period, so past months do not change after a delete; the grey `(removed)` mark after the name is a separate grey run in DOCX (`808080`) and PDF/preview (`0xFF808080`) and **Show the "(removed)" label** (default on, `ExportPeriod.showRemovedLabel`) hides it; the Export screen notes how many removed members the sheet includes | `export/AttendanceSheet.kt` (`SheetSort`, `sheetOrder`, `sheetDisplayName`, `SheetRow.isRemoved`), `export/SheetPdf.kt`, `ui/ExportScreens.kt` (`ExportPeriod`, `ExportSelection`), `data/AppRepository.kt` (`sheetLegacyData` `includeRemoved = true`) | `AttendanceSheetTest` |
| Report, export & attendance audit fixes (5.0) | Walk-ins summed only from gatherings with attendance recorded (Zero-total guard); attendance rates round half-up everywhere so Pulse, Member 360, Home and reports agree; Overall Attendance Report buckets sorted by real start date and YEARLY/THIS_YEAR rows labelled as months; **Avg / Sunday** (Monthly Summary and Trends) divides by days with at least one member mark, guest-only days footnoted/hidden; Data Quality findings keyed per person record or group (not by name) so **Entries needing review** and **Findings** add up; Birthday calendar **In the next 7 days** counts from today across months and ages Feb 29 correctly; past-period reports/Overall add removed-member footnotes; Member Roster excludes people in Trash (`deletedAt == null`); Monthly report "Attendance by profile" column weights match its 5 headers; CSV title row written as one quoted cell so a date comma cannot split columns; QR cards skip deleted/expired/malformed tokens (never invent a code) and previews name skipped members; Pulse share card keeps zero months in the chart, ellipsizes long highlight names, one decimal always; Trash remove-forever / empty-trash dialogs state how many attendance records are deleted | `report/OverallReportBuilder.kt`, `report/InsightReports.kt`, `report/ReportBuilder.kt`, `data/InsightsEngine.kt`, `data/MemberMetrics.kt`, `data/HomeModel.kt`, `data/QrCheckIn.kt`, `data/QrScanEngine.kt`, `report/CsvWriter.kt`, `export/QrCards.kt`, `export/QrCardPdfWriter.kt`, `export/ShareCardRenderer.kt`, `ui/QrCardsScreens.kt`, `ui/QrImagePreviewScreen.kt`, `ui/ScanQrScreen.kt`, `ui/TrashScreen.kt` | `InsightReportsTest`, `V5EnginesTest`, `Wave5PlatformTest`, `ShareCardTest`, `QrScanEngineTest` |
| Merge 2.0 | Field-by-field merge choice, phone union, MergeAudit record and undo merge | `data/MergeModel.kt`, `ui/MergeUi.kt`, `data/DuplicateDetection.kt` | `Wave1DirectoryMergeTest` |
| App lock & privacy | App lock PIN (PBKDF2 verifier wrapped by the Android Keystore), lock timeouts, unlock with the phone's own screen lock via BiometricPrompt, one-time recovery code, privacy mode masking, block screenshots, backup password strength label and four-word passphrase generator | `data/AppLockModel.kt`, `ui/LockScreen.kt`, `ui/SecurityDialogs.kt`, `ui/SettingsScreen.kt`, `ui/BackupsScreen.kt`, `data/SettingsRepository.kt`, `MainActivity.kt`, `ui/AppRoot.kt` | `Wave1SecurityTest` |
| Global search | One query over members, gatherings, reports, settings pages and help topics; ranked, grouped, deep-links to Member detail / that gathering's attendance / Report setup / settings | `data/SearchEngine.kt`, `ui/SearchScreens.kt`, `ui/AppRoot.kt` (`Route.Search`) | `V5EnginesTest` (SearchEngine) |
| Weekly service day | Settings -> Weekly service day (default Sunday): the weekly rhythm follows the chosen weekday — Home hero and month pulse, Attendance calendar, weekly sheet export, weekly reports (wording and rows) and Care queue wording ("recorded services"). Other gatherings stay extras; no schema change | `data/DateUtils.kt`, `data/SettingsRepository.kt`, `data/HomeModel.kt`, `report/ReportBuilder.kt`, `report/ReportModels.kt`, `ui/HomeScreen.kt`, `ui/AttendanceScreen.kt`, `ui/ExportScreens.kt`, `ui/ReportsScreens.kt`, `ui/SettingsScreen.kt`, `data/AppRepository.kt`, `ui/AppViewModel.kt` | `WeeklyServiceDayTest`, `DateUtilsTest` |
| Pulse insights (5.1, Wave 2) | Pulse page reachable from Home Month pulse card and Export -> Reports (also the Pulse shortcut on Home's Attendance goals card): headline sentence, average attendance/rate over the last recorded services with delta vs the previous window, last 12 months bars with best/lowest month, last 12 services, engagement groups (Regular/Occasional/At risk/Inactive; tap to see members), newcomer cohorts by first-visit month (first visits, back within 30 days, 2+ visits, now members), profile mix, care pulse, "How this is calculated" glossary. Attendance goals (weekly, monthly, rate target) stored device-local in SettingsRepository; progress on Home and Pulse. Share summary (aggregate-only text, no names/phones) and Export CSV to Exports. Pure deterministic engine, no cloud/AI, no schema change | `data/InsightsEngine.kt`, `ui/InsightsScreen.kt`, `data/SettingsRepository.kt`, `data/AppRepository.kt` (`buildInsights`, `exportInsightsCsv`), `ui/AppViewModel.kt`, `ui/AppRoot.kt` (`Route.Insights`), `ui/HomeScreen.kt`, `ui/SettingsScreen.kt`, `ui/ExportScreens.kt`, `ui/ReportsScreens.kt` | `InsightsEngineTest` (12) |
| Report catalogue, presets, packets (5.1, Wave 2) | Seven new report kinds (First-Timer & Retention, Member Attendance Summary, Care & Follow-up Status, Birthday & Milestone Calendar, Data Quality, Gathering & Service Summary, Annual Yearbook) in a new `report/InsightReports.kt`; reports catalog grouped Attendance / People / Care & data. Presets carry their report kind (old rows decode as Overall) and, since 5.2.3, are offered only on reports with filters worth reusing (`ReportPresets.supports`: Overall, Roster, Follow-up, Member Attendance Summary, Gathering & Service Summary) with load, rename, duplicate and delete. Setup page: live one-line coverage summary, "More options" collapse for rare options, custom-range validation. Report packets: three recipes (Monday Shepherd, Monthly Board, Quarterly Review) combined into one PDF with cover (period, location, timestamp, optional prepared-by, notes, goal progress), contents with page numbers, per-report page layouts kept, saved to `Exports/Packets`, shareable, plus a weekly in-app Home nudge with one-tap "Make packet". No schema change | `report/InsightReports.kt`, `report/ReportModels.kt`, `report/ReportBuilder.kt`, `data/ReportPresets.kt`, `report/ReportPackets.kt`, `report/ReportPacketWriter.kt`, `ui/PacketScreen.kt`, `ui/ReportsScreens.kt`, `ui/HomeScreen.kt`, `ui/AppRoot.kt` (`Route.Packets`), `data/AppRepository.kt` (`buildPacket`, `exportPacket`, `writePacketTempFile`), `data/SettingsRepository.kt` (`packetNudgeWeek`, `packetLastRecipe`), `data/BackupManager.kt` (`PACKETS_DIR`), `res/xml/file_paths.xml` | `InsightReportsTest`, `ReportPresetKindTest`, `ReportSetupSummaryTest`, `ReportPacketTest` |
| Share cards & public copy (5.1, Wave 2) | Share card PNG on Pulse ("Share card (PNG)") only since 5.2.5 (the report-preview card button was removed): 1080 x 1350 image built by pure `ShareCardBuilder` (title, headline, period, KPIs, first chart as bars, optional names) and drawn with Android Canvas (`ShareCardRenderer`: header, KPI grid, bars, highlights, location/date footer, logo), shared from cache through FileProvider (`shared_cards`). Aggregate-only by default (no names, phones or birthdates); names appear only when "Include member names" is on in the privacy dialog or Settings -> Security & privacy -> "Names on share cards" (default off, device-local). Public copy switch on report setup: `PublicCopy.redact` drops personal-detail columns (phone, mobile, birth, age, notes, next step, address, email, summary) from every table, labels the subtitle/footnote "Public copy" and names the file `..._Public.<ext>`; applies to preview, PDF, CSV and XLSX of every report kind. Audience is saved with presets (old/unknown rows stay Internal). No schema change | `export/ShareCardRenderer.kt`, `ui/ShareCardUi.kt`, `report/PublicCopy.kt`, `report/ReportModels.kt`, `data/ReportPresets.kt`, `data/AppRepository.kt` (`writeInsightsShareCard`, `writeReportShareCard`), `data/SettingsRepository.kt` (`shareCardAllowNames`), `ui/AppViewModel.kt`, `ui/InsightsScreen.kt`, `ui/ReportsScreens.kt`, `ui/SettingsScreen.kt`, `res/xml/file_paths.xml` | `ShareCardTest`, `PublicCopyTest`, `ReportPresetKindTest` |
| Help & guides | Offline expandable volunteer guide topics from Settings -> Care & help -> Help & guides (also reachable from search) | `data/SearchEngine.kt` (`HelpTopics`), `ui/SearchScreens.kt` (`HelpScreen`), `ui/AppRoot.kt` (`Route.Help`) | Covered by search tests |
| Backup integrity | New backups carry a top-level `"checksum": "sha256:..."` over the canonical JSON; restore verifies it when present. Older backups without a checksum restore exactly as before; a mismatch is refused with a clear message | `data/BackupChecksum.kt`, `data/BackupJson.kt`, `data/BackupManager.kt` (`BackupPayload.checksum`) | `V5EnginesTest`, `BackupJsonTest` |
| Data integrity checks | Pure helpers that report broken references (attendance to missing person/gathering, orphan tokens, duplicate primaries) | `data/DataIntegrity.kt` | `V5EnginesTest` |
| Privacy guard | JVM test reads `AndroidManifest.xml` and fails if `INTERNET`, `ACCESS_NETWORK_STATE` or any unexpected permission is declared (only `CAMERA` remains) | `app/src/test/.../ManifestPrivacyTest.kt` | `ManifestPrivacyTest` (2 tests) |
| Attendance 2.0 (schema v4) | Status PRESENT/ABSENT (legacy EXCUSED rows read as ABSENT; the Excused status was removed from the UI in 5.2.0), checked-in time, method, note on every mark; walk-in headcount and notes on a gathering. Long-press sheet (Present / Not marked / Note), Select mode with bulk present/unmark, multi-level session undo, Review & finish service sheet with walk-in stepper and Back up now. Legacy rows default to PRESENT/MANUAL, walk-ins 0, so old data and backups read unchanged | `data/Entities.kt` (`MIGRATION_3_4`, DB version 4, `app/schemas/.../4.json`), `data/AttendanceSession.kt`, `data/AppRepository.kt`, `ui/AttendanceSheets.kt`, `ui/AttendanceScreen.kt`, `ui/AppViewModel.kt`, `report/OverallReportBuilder.kt` (Excused and Walk-ins KPIs only when non-zero) | `V5AttendanceTest` (11), `V5EnginesTest` |
| Launcher shortcuts | Long-press app icon: Take attendance, Scan QR, Add member. Handled in `MainActivity` (`onNewIntent`) and routed in `AppRoot` | `res/xml/shortcuts.xml`, `data/ShortcutRoutes.kt`, `MainActivity.kt`, `ui/AppRoot.kt`, `AndroidManifest.xml` (`android.app.shortcuts` meta-data) | `ShortcutRoutesTest` (4) |

Still open from the roadmap (not in 5.0.0 yet): Waves 2-5 only.
App lock, privacy mode, member list upgrades, Member 360 extras and Merge 2.0
landed in the 5.0.0 revamp. The Room schema is at version 7 in
5.0.0 (`MIGRATION_3_4`, `MIGRATION_4_5`, `MIGRATION_5_6`, `MIGRATION_6_7`; `4.json` to `7.json`
exported; v7 adds `people.preferredName` / nickname, NULL for existing rows). Instrumented `MigrationTest` now covers 1->2->3->4->5->6 including the care
tables (runs on a device/emulator only; not yet run since 4->5/5->6 were added).

## 0.1 What changed in 5.2.0 (versionCode 17; Wave 5 slice, no schema change)

The roadmap's Wave 3 (households, groups, tags, custom fields, imports, milestones) and
Wave 4 (merge sync, Door Mode, Backup Health Center) were parked, not shipped. 5.2.0 ships
the Wave 5 slice below plus the export-preview revamp requested during sign-off. Room
stays at version 7; backups stay at their existing version.

| Area | What the user can do | Main files | Tests |
|------|----------------------|------------|-------|
| Adaptive layout | Screens 600 dp or wider (tablets, foldables, landscape on large phones) use a navigation rail beside the content instead of the bottom bar; per-tab scroll/state survives rotation through the saveable state holder | `ui/AppRoot.kt` | manual |
| Material You & custom accent | Appearance -> accent -> **Material You** on Android 12+ (disabled with a note below 12); **Custom accent** picks any seed color and derives a palette with every text/background pair at 4.5:1 contrast or better (light and dark), plus the 8 fixed accents | `data/AccentPalette.kt`, `ui/Theme.kt`, `ui/AppearanceScreen.kt`, `data/SettingsRepository.kt` (`dynamicColor`, `customAccentSeed`) | `Wave5PaletteTest` |
| English-only i18n groundwork (Q3) | App language selector (Settings -> Sample data & language) lists the planned languages as "Coming later" with English active; string resources keep growing; data tokens/file names never translated | `data/Localization.kt`, `ui/Wave5Settings.kt`, `res/values/strings.xml` | `Wave5PlatformTest` |
| Onboarding, demo, help, diagnostics | Sample data tagged DEMO: 20 people across every profile with realistic details (phone, birthday, gender, nickname, home location, note) and 13 weekly services (~3 months) of attendance with walk-ins (Home banner with one-tap Remove; real records untouched; rebuilder refills empty attendance), What's new dialog once per version, redacted diagnostics ZIP shared by hand (no names/phones/tokens), Help & guides troubleshooting topics | `data/DemoData.kt`, `data/WhatsNew.kt`, `data/Diagnostics.kt`, `ui/Wave5Cards.kt`, `ui/AppRoot.kt`, `ui/SettingsScreen.kt` | `Wave5PlatformTest` |
| Export preview revamp | Every export previews before saving and each export screen has one combined button (5.2.2): sheets **Preview & export DOCX**, report setup **Preview & export <format>** (PDF/CSV/XLSX), ID cards **Preview & export PDF** and **Preview & export PNG images**, report packets **Preview & export packet** (new full-screen packet preview: per-page sizes, numbered page strip, Cover/Contents/report jump chips, All pages grid with section labels, Export PDF saves from the preview, share previews first); Pulse Export CSV opens a scrollable preview dialog; a gathering's list export opens a preview with PDF/CSV/XLSX chips; member ID-card PNG export opens a swipeable per-card preview before saving; the Pulse share card opens its preview dialog first (report previews have no share card since 5.2.5). Leaving the app from Home asks "Exit JILN Attendance?" first (back from another tab returns to Home) | `ui/PreviewScaffold.kt`, `ui/PreviewNavigation.kt`, `ui/PacketScreen.kt`, `ui/QrImagePreviewScreen.kt`, `ui/EventListPreviewScreen.kt`, `ui/QrCardsScreens.kt`, `ui/ExportScreens.kt`, `ui/InsightsScreen.kt`, `ui/ManageScreens.kt`, `ui/ReportsScreens.kt`, `ui/HomeScreen.kt`, `ui/ShareCardUi.kt`, `ui/AppRoot.kt`, `ui/AppViewModel.kt` (`loadEventList`, `loadPacket`), `report/ReportPacketWriter.kt` (`PacketDraft`), `data/AppRepository.kt` (`buildPacketDraft`) | `PreviewNavigationTest`, compile + manual |
| Attendance simplifications | Only Present and Absent remain; Excused was removed from the UI and reports (legacy stored EXCUSED rows read as ABSENT). The selected-date header stays visible while scrolling the attendance list | `data/Entities.kt`, `data/AttendanceSession.kt`, `ui/AttendanceScreen.kt`, `ui/AttendanceSheets.kt`, `report/*.kt` | `V5AttendanceTest` |
| Report share card removed (5.2.5 / 5.2.6) | The share-card (picture) icon is gone from every report preview (5.2.4 had limited it to Trends / Overall / Annual Yearbook; the phone was still on 5.2.3, so the icon showed on every report, and it was removed outright in 5.2.5). 5.2.6 deletes the report-card code as well: `ShareCardBuilder.forReport`, `PEOPLE_LISTING`, `AppRepository.writeReportShareCard` and `AppViewModel.prepareReportCardShare`. Pulse keeps `Share card (PNG)` (`forInsights`) and Settings keeps its names switch, relabelled "Names on the Pulse card" | `ui/ReportsScreens.kt`, `export/ShareCardRenderer.kt`, `data/AppRepository.kt`, `ui/AppViewModel.kt`, `ui/SettingsScreen.kt` | `ShareCardTest` (Pulse builder + planner; UI compile) |
| Report presets gating (5.2.3) | The preset card is only shown on report pages with filters worth reusing: Overall, Roster, Follow-up / Absentee, Member Attendance Summary and Gathering & Service Summary. Monthly Summary, Sunday Service, Trends, First-Timer & Retention, Care Status, Birthday Calendar, Data Quality and Annual Yearbook have no preset card (each page still remembers its filters between visits). Presets saved earlier on a hidden report stay in `report_presets` untouched | `data/ReportPresets.kt` (`ReportPresets.supports`), `ui/ReportsScreens.kt` | `ReportPresetKindTest` |
| Public copy gating (5.1 fix) | Public copy switch and `_Public` file tag only apply to reports that include personal columns; numbers-only reports never show it | `report/PublicCopy.kt`, `ui/ReportsScreens.kt`, `data/AppRepository.kt` | `PublicCopyTest` |
| Build & privacy hardening | Release build keeps its R8 keep rules (`app/proguard-rules.pro`); the manifest still declares no internet permission (camera, biometrics and fingerprint only - on-device reminders and the widget were removed in 5.2.1) | `app/build.gradle.kts`, `app/proguard-rules.pro`, `AndroidManifest.xml` | `ManifestPrivacyTest` |

---

## 1. Overview

| Item | Value | Where |
|---|---|---|
| App name / package | JILN Attendance / `ph.jiln.attendance` | `app/build.gradle.kts` |
| Version | `5.0.0` (versionCode 23) | `app/build.gradle.kts` |
| Min / target / compile SDK | 26 (Android 8.0) / 35 / 35 | `app/build.gradle.kts` |
| Language / UI | Kotlin 2.0.21, Jetpack Compose (Material 3) | `build.gradle.kts` |
| Build plugins | Android Gradle Plugin 8.13.0, KSP 2.0.21-1.0.28 | root `build.gradle.kts` |
| Java level | 17 | `app/build.gradle.kts` |
| Database | Room 2.6.1, schema version 7 (5.0.0), exported schemas | `Entities.kt`, `app/schemas` |
| Local settings | DataStore Preferences 1.1.1 | `SettingsRepository.kt` |
| File access | Storage Access Framework (`OpenDocumentTree`), DocumentFile 1.0.1 | `FolderAccess.kt` |
| QR scanning | CameraX 1.3.4 + bundled ML Kit barcode-scanning 17.3.0 | `ScanQrScreen.kt` |
| QR drawing | ZXing core 3.5.3 (encode only) | `QrCardPdfWriter.kt` |
| Other libraries | Compose BOM 2024.12.01, material-icons-extended, lifecycle 2.8.7, activity-compose 1.9.3, core-ktx 1.13.1 | `app/build.gradle.kts` |
| Tests | JUnit 4.13.2, org.json 20240303; androidTest: test runner 1.6.2, ext-junit 1.2.1, room-testing 2.6.1 | `app/build.gradle.kts` |

### What this app is now

A **standalone** attendance app: **each phone serves exactly one location** and keeps its own
data. There is **no phone-to-phone syncing** (no Main/Team roles, no sync files, no merge or
baseline refresh). Data moves between phones only by backing up and restoring a JSON file.

### Permissions and manifest facts

- **`CAMERA` is the only declared permission** (requested at runtime, used only by the door scanner).
- `INTERNET` and `ACCESS_NETWORK_STATE` are explicitly **removed** with `tools:node="remove"`.
- No storage permission: all folder access uses the user-picked SAF tree URI.
- `android:allowBackup="false"`; a `FileProvider` shares temporary cache files through the
  system share sheet only.
- The activity handles `orientation|screenSize|keyboardHidden` itself (no restart).

### Architecture

Single-activity Compose app with a hand-rolled back stack of `Route` values and a tab enum
(`AppRoot.kt`); no navigation library.

```mermaid
flowchart LR
    A["MainActivity"] --> B["JilnTheme: colors, text and UI scale"]
    B --> C["AppRoot: setup gate, tabs, route back stack"]
    C --> D["Compose screens in ui/"]
    D --> E["AppViewModel"]
    E --> F["AppRepository"]
    F --> G["Room database JilnDatabase v3"]
    F --> H["DataStore settings via SettingsRepository"]
    F --> I["SAF folder: Backups and Exports files"]
    F --> J["Pure builders: report/ and export/"]
    E --> K["Pure helpers: DateUtils, ProfileRules, QrTokens, SyncIds, VersionVector, DuplicateDetection"]
```

- **UI → ViewModel → Repository → database/files.** Screens collect `StateFlow`s from
  `AppViewModel`; every action calls a ViewModel function, which launches a coroutine and
  calls `AppRepository`.
- `AppRepository` owns the Room database, the DataStore repository, the backup manager and
  the auto-backup scheduling. Its constructor opens the database (after the pre-migration
  safety copy) and starts startup normalization.
- Pure logic (dates, profiles, QR token format, deterministic IDs, version vectors, duplicate
  detection, report building, DOCX/PDF/CSV generation) lives in plain JVM objects so it can be
  unit-tested without Android.

---

## 2. Feature inventory

Status meaning: **Working** = the code path is complete. "Never tested" refers to automated
tests. Manual emulator checks done for this document are marked (emu).

| # | Feature | What the user can do | Reach it | Main files | Test coverage | Status |
|---|---------|----------------------|----------|------------|---------------|--------|
| 1 | Setup with a typed location | Type the location name and start using the app | First launch | `ui/SetupScreen.kt`, `ui/AppRoot.kt`, `data/SetupRules.kt`, `data/AppRepository.kt` | `SetupRulesTest`; full flow checked (emu) | Working |
| 2 | Setup from a backup | Load a backup during setup; its location, members, gatherings and attendance are restored. A backup with more than one location is refused with an explanation | First launch → Load backup file | `ui/SetupScreen.kt`, `data/AppRepository.kt` (`inspectBackup`, `setupFromBackup`), `data/BackupJson.kt` | `SetupRulesTest`, `BackupJsonTest`; single-location restore and multi-location refusal checked (emu) | Working |
| 3 | Backup folder choice | Choose (or change) the SAF folder at setup or in Settings; optional | Setup → Choose folder; Settings → Backup folder | `ui/AppRoot.kt` (folder launcher), `data/FolderAccess.kt` | None; folder pick checked (emu) | Working |
| 4 | Home dashboard | This Sunday hero (date, location, present count and progress), Take attendance, quick actions (Add member, Export month, Back up now), month snapshot, backup status, data counts | Home tab | `ui/HomeScreen.kt`, `ui/Components.kt` | None directly; counts verified manually (emu) | Working |
| 5 | Members list | Search name/phone/profile; Everyone / Members / Guests scope row (Everyone includes first-timers and guests); Filters sheet for profile, quick filters (AND) and Show archived; active filters as removable chips; cards show age/phone/profile badges; archived rows struck through | Members tab | `ui/MembersScreens.kt`, `data/MemberListFilters.kt` | `MemberListFiltersTest`; no UI test | Working |
| 6 | Add/edit member | Name, Member/Guest status, main profile derived from birthdate or manual age (+ gender), optional FT/VISIT, gender, birthdate picker, phone, notes; duplicate-name warning; validation | Members → Add member, or member detail → edit | `ui/MembersScreens.kt` (`MemberFormScreen`), `data/ProfileRules.kt` | `ProfileAndQrTest`, `DateUtilsTest`; add/edit checked (emu) | Working |
| 7 | Member detail | Header, details, attendance summary, QR section, call button, promote guest, convert to regular, archive/restore, delete, regenerate QR, **Make ID card** | Members → tap a card | `ui/MembersScreens.kt` (`MemberDetailScreen`), `data/AppRepository.kt` | Profile/QR rules tested; Make ID card checked (emu) | Working |
| 8 | Guest promotion / convert | Promote a guest to member (history and QR kept); convert FT/VISIT to a regular profile (guest status cleared) | Member detail buttons | `ui/MembersScreens.kt`, `data/AppRepository.kt` | `Phase3To6Test` (guests in reports) | Working |
| 9 | Archive / restore / delete | Archive hides a member from lists and exports; restore brings them back; delete tombstones them (attendance rows stay) | Member detail | `ui/MembersScreens.kt`, `data/AppRepository.kt` | None | Working |
| 10 | Duplicate review and combine | See likely duplicate pairs (same name or phone); keep either as survivor; QR tokens and attendance are reassigned and the loser becomes an alias | Settings → Review possible duplicate people | `ui/SettingsScreen.kt`, `data/AppRepository.kt` (`combinePeople`), `data/DuplicateDetection.kt` | `Phase3To6Test` (duplicate detection) | Working |
| 11 | QR regeneration | Replace a lost card's QR; every old printed card stops working | Member detail → Regenerate QR | `ui/MembersScreens.kt`, `data/AppRepository.kt` | None | Working |
| 12 | Attendance marking | Pick month, week or any gathering; toggle Present/Serving per person; Mark all; Clear with confirm; search; quick-add FT/visitor. Past gatherings (dated before today) are read-only while Read-only past attendance is on (default), with removed/archived members shown view-only on past rosters | Attendance tab | `ui/AttendanceScreen.kt`, `ui/AttendanceSheets.kt`, `data/PastAttendance.kt`, `data/AppRepository.kt` | `AttendanceBulkTest`, `AttendancePresetTest`, `PastAttendanceTest`; marking checked (emu) | Working |

| 13 | Serving role | Mark Serving instead of Present; excluded from default headcounts; separate column in reports | Attendance row → Serving | `ui/AttendanceScreen.kt`, `data/Entities.kt`, `report/ReportBuilder.kt` | `Phase1FoundationTest`, `ReportServingTest`; checked (emu) | Working |
| 14 | Guest handling | Guests badged; excluded from member headcount, roster and follow-up; included on Sunday sheets and event lists; promote to member | Add member (Guest) / detail | `ui/MembersScreens.kt`, `ui/AttendanceScreen.kt`, `data/ProfileRules.kt` | `Phase3To6Test`, `ProfileAndQrTest`; checked (emu) | Working |
| 15 | QR check-in at the door | Scan a printed card; a valid card marks present for the selected gathering (never toggles); beep, vibration and banner; torch; debounce; archived/unknown reported. Camera flow needs a real camera | Attendance → Scan QR | `ui/ScanQrScreen.kt`, `data/QrTokens.kt`, `data/QrCheckIn.kt`, `data/AppRepository.kt` | Token/payload logic (`ProfileAndQrTest`) and scan decision (`QrCheckInTest`); camera scan NOT TESTED | Working |
| 16 | Gatherings | Browse by month; create/edit (title, type, date, optional time); open in attendance; delete (tombstones marks); export event name lists | Settings → Gatherings, or Attendance → New gathering | `ui/ManageScreens.kt`, `data/AppRepository.kt` | `Phase1FoundationTest` (IDs), `Phase2GatheringsTest` (time parsing) | Working |
| 17 | Gathering types | Add/edit a type (name, Sunday-service flag); remove with confirmation | Settings → Gathering types | `ui/ManageScreens.kt` | None | Working |
| 18 | Location rename | Rename this phone's single location; every sheet, report and file name uses the new name | Settings → This phone's location → Rename location | `ui/SettingsScreen.kt`, `data/AppRepository.kt` (`renameLocation`) | None; rename checked (emu) | Working |
| 19 | Sunday sheet export | Monthly or weekly sheet from the church template, location in heading/file name, week ticks, multi-page, full-screen preview with zoom/page swipe, DOCX export | Export tab → Sheets | `ui/ExportScreens.kt`, `export/AttendanceSheet.kt`, `data/AppRepository.kt` | `AttendanceSheetTest`, `ProfileAndQrTest`; preview and DOCX export checked (emu) | Working |
| 20 | Reports | Six kinds (Monthly, Sunday, Roster, Trends, Follow-up, Overall); setup options per kind; presets; A4 preview with zoom and glossary; PDF/CSV/XLSX export; share; print | Export tab → Reports | `ui/ReportsScreens.kt`, `report/*`, `data/ReportPresets.kt`, `data/AppRepository.kt` | `ReportBuilderTest`, `ReportGlossaryAndKpiGridTest`, `ReportServingTest`, `ReportRateBasisTest`, `ReportLocationLabelTest`, `Phase3To6Test`, `XlsxWriterTest`; preview and PDF export checked (emu) | Working |
| 21 | Overall report periods | Weekly, monthly, yearly or custom range, with gathering-type, guest and serving filters | Export → Reports → Overall | `ui/ReportsScreens.kt`, `report/OverallReportBuilder.kt` | `Phase3To6Test` (ranges, filters) | Working |
| 22 | Report presets | Save the setup under a name; load or delete later | Report setup → Report presets | `ui/ReportsScreens.kt`, `data/ReportPresets.kt`, `data/AppRepository.kt` | `Phase3To6Test` (codec) | Working |
| 23 | ID cards and stickers | Layout and profile filter; **Choose members** (search, checkboxes, Select all, Clear, count); preview, PDF, PNG images, print, share | Export → ID cards | `ui/QrCardsScreens.kt`, `export/QrCards.kt`, `export/QrCardPdfWriter.kt` | Selection/layout/file names (`ProfileAndQrTest`); chooser, PDF and PNG checked (emu) | Working |
| 24 | Make ID card | Opens ID cards with only that member selected | Member detail → Make ID card | `ui/MembersScreens.kt`, `ui/AppRoot.kt` | Checked (emu) | Working |
| 25 | Backup | Manual and auto-backup (every change / daily / weekly) as readable JSON v2 in `Backups/`; retention 3/5/10/20; last-backup status; folder health | Settings → Backup card; Home → Back up now | `data/BackupManager.kt`, `data/BackupJson.kt`, `data/BackupSchedule.kt`, `data/BackupRetention.kt`, `data/FolderAccess.kt`, `data/AppRepository.kt` | `BackupScheduleTest`, `BackupJsonTest`, `BackupRetentionTest`; backup written (emu) | Working |
| 26 | Restore (Settings) | Pick a JSON backup, review summary, confirm, replace all data (safety backup first when a folder is set), re-apply saved settings; a multi-location backup is refused | Settings → Restore | `ui/SettingsScreen.kt`, `data/AppRepository.kt` (`restoreFromUri`) | Parsing (`BackupJsonTest`); restore checked (emu), multi-location refusal verified by unchanged data (the snackbar was not captured) | Working |
| 27 | Folder access health | "Access lost" banner, Check-folder button, honest backup-list message | Settings → Backup card | `ui/SettingsScreen.kt`, `data/FolderAccess.kt` | None | Working |
| 28 | Appearance | Theme (system/light/dark), text size, UI size, accent, tab-label mode, live preview, reset | Settings → Customize appearance | `ui/AppearanceScreen.kt`, `ui/Theme.kt`, `data/Appearance.kt` | `AppearanceTest` | Working |
| 29 | Settings hub | Appearance, this phone's location, gatherings/types, duplicates, backup folder, restore, data summary, privacy, about | Settings tab | `ui/SettingsScreen.kt` | None (manual) | Working |
| 30 | Database migration and safety copy | Existing databases upgrade 1→2→3; the old file is copied to internal storage before Room opens; copies pruned to 3 | On app start | `data/Entities.kt`, `data/DbSafetyCopier.kt`, `data/AppRepository.kt` | `MigrationTest` (device), `DbSafetyCopierTest` | Working |
| 31 | Event name list | Export the marked members/guests with roles and phones for one gathering as PDF, CSV or XLSX | Gatherings list → List PDF / List CSV | `data/AppRepository.kt` (`buildEventList`) | None | Working |
| 32 | Share and print | System share sheet for reports, QR card PDFs (via FileProvider); system print for reports and cards | Previews | `ui/ReportsScreens.kt`, `ui/QrCardsScreens.kt`, `AndroidManifest.xml` | None | Working |
| 33 | Dialogs | Delete/archive/convert/promote/regenerate/clear confirms; duplicate warning; restore confirm; duplicates list; save preset; date pickers; glossary; QR export confirms; rename location | Inside the screens above | `ui/*.kt`, `ui/Components.kt` | None (manual) | Working |
| 34 | Preview zoom / pan / pager | Pinch zoom, double-tap, one-finger pan, page swipe | Sheet, report, card previews | `ui/ExportScreens.kt`, `ui/ReportsScreens.kt`, `ui/QrCardsScreens.kt`, `ui/PreviewZoomMath.kt` | `PreviewZoomMathTest` | Working |

---

## 3. How the app works (flowcharts)

### 3.1 App launch, setup and database migration

```mermaid
flowchart TD
    A["App process starts"] --> B["MainActivity creates AppViewModel"]
    B --> C["AppRepository constructor runs"]
    C --> D{"Old database exists and its schema is older?"}
    D -->|"no"| H["Open Room and run any pending migrations"]
    D -->|"yes"| E["Copy database plus WAL and SHM files into the internal safety folder"]
    E --> F{"Copy verified by file size?"}
    F -->|"no"| G["Abort before Room opens: nothing changed, error shown"]
    F -->|"yes"| H
    H --> I["Seed gathering types if empty; no locations are seeded"]
    I --> J["Normalize profiles and issue missing QR tokens"]
    J --> K["Check whether a scheduled auto-backup is due"]
    K --> L{"Settings loaded?"}
    L -->|"no"| M["Hold the branded loading screen"]
    L -->|"yes"| N{"Setup finished?"}
    N -->|"no"| O["Setup screen: choose folder, type a location name, or load a backup"]
    O --> P{"Typed name or backup file?"}
    P -->|"typed name"| Q{"Name at least 2 characters?"}
    Q -->|"no"| R["Show the field error and stay on setup"]
    Q -->|"yes"| S["Create the single location and finish setup"]
    P -->|"backup file"| T["Read the backup summary and its location names"]
    T --> U{"More than one location?"}
    U -->|"yes"| V["Refuse with an explanation; nothing changes"]
    U -->|"no"| W["Confirm dialog: location, members, attendance"]
    W -->|"Restore"| X["Replace all data with the backup and finish setup"]
    W -->|"Cancel"| O
    S --> Y["Main tabs"]
    X --> Y
    N -->|"yes"| Y
    Y --> Z["Leaving the app flushes a pending auto-backup"]
```

### 3.2 Screen navigation map

Routes are defined in `AppRoot.kt` (`sealed interface Route`); the bottom bar shows only on `Route.Main`.

```mermaid
flowchart TD
    Start["AppRoot"] --> Onb{"Setup finished?"}
    Onb -->|"no"| Setup["Setup screen"]
    Onb -->|"yes"| Main["Route.Main with bottom bar"]
    Main --> Home["Home tab"]
    Main --> Members["Members tab"]
    Main --> Attendance["Attendance tab"]
    Main --> Export["Export tab"]
    Main --> Settings["Settings tab"]
    Home -->|"Take attendance or week row"| AttGath["Route.AttendanceGathering"]
    Home -->|"Add member"| AddMember["Route.AddMember"]
    Members -->|"tap person"| MemberDetail["Route.MemberDetail"]
    Members -->|"Add member"| AddMember
    MemberDetail -->|"edit icon"| EditMember["Route.EditMember"]
    MemberDetail -->|"Make ID card"| QrPanel["Export tab, ID cards"]
    Attendance -->|"New gathering"| Gatherings["Route.Gatherings"]
    Attendance -->|"Scan QR"| ScanQr["Route.ScanQr"]
    Gatherings -->|"tap gathering"| AttGath
    Export -->|"Preview sheet"| ExportPreview["Route.ExportPreview"]
    Export -->|"Reports catalog"| ReportSetup["Route.ReportSetup"]
    Export -->|"ID cards preview"| QrPreview["Route.QrCardsPreview"]
    ReportSetup -->|"Preview report"| ReportPreview["Route.ReportPreview"]
    Settings -->|"Customize appearance"| Appearance["Route.Appearance"]
    Settings -->|"Gathering types"| GatheringTypes["Route.GatheringTypes"]
    Settings -->|"Gatherings"| Gatherings
    AddMember -->|"saved or cancelled"| Main
    EditMember -->|"saved or cancelled"| MemberDetail
    MemberDetail -->|"deleted"| Main
    AttGath -->|"back"| Main
    ScanQr -->|"back"| AttGath
    ExportPreview -->|"back"| Main
    ReportSetup -->|"back"| Export
    ReportPreview -->|"back"| ReportSetup
    QrPreview -->|"back"| Export
    Appearance -->|"back"| Settings
    GatheringTypes -->|"back"| Settings
    Gatherings -->|"back"| Settings
    back["System back or top-bar back"] -->|"pops one route"| Main
```

Dialogs shown over the screens:

```mermaid
flowchart LR
    D1["Clear this gathering?"]
    D2["Member already exists: save anyway?"]
    D3["Archive, delete, convert, promote, regenerate QR"]
    D4["Restore this backup?"]
    D5["Possible duplicate people"]
    D6["Save report preset"]
    D7["Date pickers: birthdate, gathering date, report range"]
    D8["What the numbers mean"]
    D9["QR export confirmations: PDF and PNG"]
    D10["Rename location"]
```

### 3.3 Members: add, edit, promote, archive, delete

```mermaid
flowchart TD
    A["Members tab"] --> B["Add member"]
    B --> C["Name, Member or Guest status, main profile or age, optional FT/VISIT, gender, birthdate, phone, notes"]
    C --> D{"Name has 2 or more characters, and a 36+ person has M or W?"}
    D -->|"no"| E["Show field error and stay on the form"]
    D -->|"yes"| F{"Another member has the same name?"}
    F -->|"yes"| G["Dialog: Save anyway or Go back"]
    F -->|"no"| H["Save person"]
    G -->|"Save anyway"| H
    H --> I["Profile normalized, QR token issued if missing, backup scheduled"]
    A --> J["Open member detail"]
    J --> K["Edit: same form, keeps UUID, QR token and history"]
    J --> L["Promote guest to member"]
    L --> M["Status becomes Member"]
    J --> N["Convert FT or VISIT to regular"]
    N --> O["Pick a main profile"]
    O --> P["Secondary check cleared and guest status cleared"]
    J --> Q["Archive"]
    Q --> R{"Already archived?"}
    R -->|"yes"| S["Restore: unarchive"]
    R -->|"no"| T["Confirm dialog, then hide from attendance and exports"]
    J --> U["Delete"]
    U --> V["Confirm dialog"]
    V -->|"Delete"| W["Tombstone the person: gone from lists and reports, attendance rows kept"]
    V -->|"Cancel"| J
    J --> X["Make ID card"]
    X --> Y["Export tab opens on ID cards with only this member selected"]
```

### 3.4 Gathering types and gatherings

```mermaid
flowchart TD
    A["Settings"] --> B["Gathering types"]
    B --> C["Add or edit: name, Sunday service flag"]
    B --> D["Remove type"]
    D --> E["Confirm dialog"]
    E -->|"Remove"| F["Tombstone type"]
    A --> G["Gatherings"]
    G --> H["Pick month"]
    H --> I["New gathering or edit one"]
    I --> J["Title, gathering type, date, optional time"]
    J --> K{"Type is Sunday Service?"}
    K -->|"yes"| L{"First Sunday Service at this date?"}
    L -->|"yes"| M["Use the shared canonical ID"]
    L -->|"no"| N["Use a random ID"]
    K -->|"no"| O["Keep the existing ID or use a random one"]
    M --> P["Save gathering for this phone's location"]
    N --> P
    O --> P
    P --> Q["Backup scheduled"]
    G --> R["Tap a gathering"]
    R --> S["Attendance screen preset to its date"]
    G --> T["Delete gathering"]
    T --> U["Confirm dialog"]
    U -->|"Remove"| V["Tombstone gathering and each of its attendance marks"]
    G --> W["Non-Sunday gathering: List PDF, List CSV or List XLSX"]
```

### 3.5 Attendance marking (Present vs Serving)

```mermaid
flowchart TD
    A["Attendance tab"] --> B["Month selector and week cards for this phone's location"]
    B --> C["Pick a week or another gathering chip"]
    C --> D{"Canonical Sunday gathering exists?"}
    D -->|"no"| E["Create it before any mark can be written"]
    D -->|"yes"| F["List members grouped by profile"]
    E --> F
    F --> G["Search or quick-add first timer / visitor"]
    G --> H["Quick add opens the member form as a guest, marked present on save"]
    F --> I["Tap Present"]
    I --> J{"Mark exists?"}
    J -->|"no"| K["Insert attendee mark"]
    J -->|"yes"| L["Toggle: soft-delete it, or restore it"]
    F --> M["Tap Serving"]
    M --> N["Same toggle, role set to Serving"]
    F --> O["Mark all present"]
    O --> P["Only active non-guest members, one version counter bump"]
    F --> Q["Clear"]
    Q --> R["Confirm dialog, then tombstone every mark in this gathering"]
    F --> S["Scan QR"]
    S --> T["Camera scanner screen"]
    F --> U["Headcount: members only; guests shown separately"]
```

### 3.6 QR card creation and QR check-in

```mermaid
flowchart TD
    A["Export tab, ID cards"] --> B["Choose card or sticker layout, optional profile filter"]
    B --> C["Choose members: search, checkboxes, Select all, Clear"]
    C --> D["Preview cards: zoom, pages, print, share"]
    D --> E["Export PDF or export PNG images"]
    E --> F{"Any member selected?"}
    F -->|"no"| G["Buttons disabled"]
    F -->|"yes"| H{"Export folder usable?"}
    H -->|"no"| I["Error: choose the folder again in Settings"]
    H -->|"yes"| J["Write to Exports subfolder"]
    K["Attendance, Scan QR"] --> L{"Camera permission granted?"}
    L -->|"no"| M["Permission card: Allow camera, Try again, Open app settings when permanently denied"]
    L -->|"yes"| N["Camera preview with scanner"]
    N --> O["QR code read"]
    O --> P{"Payload starts with JILN1?"}
    P -->|"no"| Q["Banner: card not recognized"]
    P -->|"yes"| R{"Token still active?"}
    R -->|"no"| S["Banner: card not recognized, old or retired card"]
    R -->|"yes"| T{"Person archived or deleted?"}
    T -->|"yes"| U["Banner: card inactive, not marked"]
    T -->|"no"| V{"Already marked for this gathering?"}
    V -->|"yes"| W["Banner: already present, nothing changed"]
    V -->|"no"| X["Mark present, beep and vibrate, banner names the person"]
```

### 3.7 Sheet export, reports and ID cards

```mermaid
flowchart TD
    A["Export tab"] --> B{"Section"}
    B -->|"Sheets"| C["Monthly or weekly, month or Sunday"]
    C --> D["Preview sheet: zoom, pan, page swipe"]
    C --> E["Export DOCX"]
    E --> F{"Folder usable?"}
    F -->|"no"| G["Error message: choose the folder again"]
    F -->|"yes"| H["Write file into Exports, show the name"]
    B -->|"Reports"| I["Pick a report kind"]
    I --> J["Setup: period, filters, format, glossary toggle, preset"]
    J --> K["Preview report: A4 pages, zoom, glossary dialog"]
    K --> L["Export PDF, CSV or XLSX, share or print"]
    L --> M{"Folder usable?"}
    M -->|"no"| N["Error message"]
    M -->|"yes"| O["Write file into Exports"]
    B -->|"ID cards"| P["Layout, profile filter, choose members"]
    P --> Q["Preview cards"]
    Q --> R["Export PDF, PNG images, share or print"]
```

### 3.8 Backup and restore

```mermaid
flowchart TD
    A["Any data change"] --> B["Mark dirty, schedule a backup in 3 seconds"]
    B --> C{"Auto-backup on and folder set?"}
    C -->|"no"| D["Nothing written"]
    C -->|"yes"| E{"Schedule due?"}
    E -->|"no"| D
    E -->|"yes"| F["Write JSON backup into Backups folder"]
    F --> G{"Write failed?"}
    G -->|"yes"| H["Data stays dirty, retried on next change or app leave"]
    G -->|"no"| I["Clear dirty, record last backup, prune old files"]
    J["App leaves foreground"] --> K{"Dirty?"}
    K -->|"yes"| C
    L["Restore from a backup file"] --> M["Read and summarize the JSON"]
    M --> N{"Valid JILN backup?"}
    N -->|"no"| O["Show error, nothing changes"]
    N -->|"yes"| P{"More than one location?"}
    P -->|"yes"| Q["Refuse with an explanation, nothing changes"]
    P -->|"no"| R["Confirm dialog with counts"]
    R -->|"Restore"| S{"Backup folder set?"}
    S -->|"yes"| T["Write a safety backup first; abort restore if it fails"]
    S -->|"no"| U["Continue without a safety backup"]
    T --> V["Replace every table, apply saved settings"]
    U --> V
```

There is no sync flowchart any more: phone-to-phone syncing was removed in this branch.

---

## 4. Data model

Room database `jiln_attendance.db`, schema version 3 (`data/Entities.kt`). The schema is
unchanged by the standalone rework; the app now simply keeps exactly one `locations` row.

```mermaid
erDiagram
    LOCATIONS ||--o{ GATHERINGS : "location of"
    GATHERING_TYPES ||--o{ GATHERINGS : "type of"
    PEOPLE ||--o{ PERSON_QR_TOKENS : "owns"
    PEOPLE ||--o{ ATTENDANCE : "marked in"
    GATHERINGS ||--o{ ATTENDANCE : "records"

    LOCATIONS {
        TEXT uuid PK
        TEXT name
        INTEGER isMainChurch
        INTEGER sortOrder
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
    }
    GATHERING_TYPES {
        TEXT uuid PK
        TEXT name
        INTEGER isSundayService
        INTEGER sortOrder
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
    }
    PEOPLE {
        TEXT uuid PK
        TEXT name
        TEXT phone
        INTEGER birthdateEpochDay
        INTEGER manualAge
        TEXT gender
        TEXT profile
        TEXT secondaryProfile
        TEXT status
        TEXT homeLocationUuid
        TEXT notes
        INTEGER isArchived
        INTEGER archivedAt
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
        TEXT mergedIntoUuid
    }
    PERSON_QR_TOKENS {
        TEXT token PK
        TEXT personUuid FK
        INTEGER isPrimary
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
    }
    GATHERINGS {
        TEXT uuid PK
        TEXT typeUuid FK
        TEXT locationUuid FK
        INTEGER dateEpochDay
        INTEGER timeMinutes
        TEXT title
        TEXT notes
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
    }
    ATTENDANCE {
        TEXT uuid PK
        TEXT personUuid FK
        TEXT gatheringUuid FK
        TEXT role
        INTEGER createdAt
        INTEGER updatedAt
        TEXT updatedByDevice
        TEXT versionVector
        INTEGER deletedAt
    }
    REPORT_PRESETS {
        TEXT uuid PK
        TEXT name
        TEXT specJson
        INTEGER createdAt
        INTEGER updatedAt
    }
```

- `attendance` has a unique index on (`personUuid`, `gatheringUuid`): one mark per person per gathering.
- Foreign keys use `NO_ACTION`; deletion is a tombstone, except replace-all operations in backup restore.
- `report_presets` is local-only (no version vector, not backed up).
- `homeLocationUuid` is a plain column, not a Room foreign key, and is no longer used for filtering or grouping.

### What goes into backup files (`BackupJson`, format v2)

`app: "JILNAttendance"`, `version: 2`, `exportedAt`, `exportedAtIso`, then arrays
`locations`, `gatheringTypes`, `people`, `qrTokens`, `gatherings`, `attendance`, and an optional
`settings` block (theme, accent, text size, UI size, tab labels, auto-backup on/off, frequency,
keep count). Every record includes its version vector and tombstone fields. Report presets and
the chosen folder are **not** included. Version 1 files (`members`, date-based `attendance`)
are converted in memory on restore; because v1 conversion yields four locations, a v1 file is
now refused by the one-location rule.

### Local-only state (DataStore `jiln_settings`)

Folder URI and name, auto-backup flag/frequency/keep count, last backup time and file name,
setup done flag, appearance options, device id and local version counter. No role, assigned
location, sync epoch or baseline flags exist any more.

### Files on disk

- `<user folder>/Backups/JILN_Backup_yyyy-MM-dd_HHmmss.json`
- `<user folder>/Exports/` — DOCX sheets, report PDF/CSV, QR card PDFs and PNG folders
- `cache/shared_reports/` — temporary files for sharing
- `files/db_migration_backups/jiln_attendance_v<old>_<timestamp>/` — pre-migration safety copies (3 kept)
- `databases/jiln_attendance.db` (+ WAL/SHM)

---

## 5. Business rules

### 5.1 One location per phone

- Setup creates exactly one location (typed name) or restores exactly one from a backup.
- A backup with more than one active location is refused in setup and in Settings restore
  (`SetupRules.backupLocationError`), with an explanation.
- `BackupJson.parseV2` only injects Main Church when a backup has no location at all.
- Every gathering, member, sheet and report on the phone belongs to that location. The location
  can be renamed in Settings; the database row keeps its UUID.

### 5.2 Age and profile bands (`DateUtils.suggestedProfile`, `ProfileRules`)

| Age | Main profile |
|---|---|
| 0–2 | KIDS |
| 3–12 | KIDS |
| 13–22 | KKB |
| 23–35 | YA |
| 36+ | M if male, W if female, otherwise none derivable |

- A main profile is **derived**, never freely chosen, whenever age is known (birthdate or manual
  age) and the person is a Member; a birthday crossing a band changes it on the next save or
  startup normalization.
- The optional second check is only FT or VISIT, beside an age-band main profile. A Guest keeps
  FT/VISIT as its marker until promoted.
- At 36+ with no gender the stored profile stands until the form forces M/W.

### 5.3 Who is "active" on a date (`ReportBuilder.isActiveOn`)

Not archived before that date, and created on/before it **or** with a first attendance mark
on/before it (restores can carry attendance older than `createdAt`).

### 5.4 Guests

Status `GUEST` is independent of the FT/VISIT check. Guests appear in the Members list: the
default Everyone scope lists members, first-timers and guests together (guest cards carry a
Guest badge), and the Members and Guests scope segments narrow it. Guests are still excluded
from the roster, follow-up, member headcounts and Home counts; they are included on Sunday
sheets and event lists, and can be promoted keeping UUID, QR tokens and attendance.

### 5.5 Serving

An attendance row's role is `ATTENDEE` or `SERVING`. Serving marks are excluded from default
headcounts and shown separately. In reports, serving is a separate bucket unless "include
serving" is on, in which case it counts as present. Follow-up treats serving (any role) as a
mark that ends a streak.

### 5.6 Report numbers

Shared building blocks:

- **Member scope**: non-guest members (this phone serves one location).
- **Buckets per Sunday** (`dayScope`): each active member is exactly one of **Present**
  (marked; serving counts here when serving is included), **Serving** (served, listed
  separately when not included) or **Absent** (no mark), so
  Present + Serving + Absent = Active.
- **Rate base**: Active minus Serving (when shown separately), summed over the same recorded
  Sundays as the numerator. **Rate = round(100 × Present / base)**, never capped.
- **Recorded Sunday**: at least one attendance row exists for it.

| Report | Numbers |
|---|---|
| Monthly Summary | **Active members** at month end. **Unique attendees** (distinct marks in the month, serving per toggle). **Total attendances**. **Avg per Sunday** = marks ÷ recorded Sundays. **Sundays recorded**. **Attendance rate** = sum of Present ÷ sum of rate base over recorded Sundays. Sunday table: Present, Serving (when separate), Absent, First-timers, Visitors, Rate. By profile: Active, Attended, Attendances, Share. |
| Sunday Service | **Active/Present/Serving/Absent** as above, **rate** = Present ÷ rate base, **First-timers/Visitors present** (guests included), profile table per bucket, absentee list with last attended, serving and guest tables. |
| Roster | Persons listed (non-guest, profile filter, archived option), Active/Archived split, profiles represented, age/gender/phone/status per row. |
| Trends | Per month: Sundays recorded, Marks, Avg / Sunday, Unique people, Rate (Present ÷ rate base on that month's recorded Sundays); best/lowest month KPIs. |
| Follow-up | Recorded Sundays up to the as-of date; each member's streak of consecutive recorded Sundays without a mark (not before they joined); flagged at the threshold; last attended. |
| Overall | Filters: period, gathering types, guests, serving. Total attendance, unique people, gatherings, serving marks, average per gathering; tables by period, location and type. |

### 5.7 Backup rules

- Auto-backup runs 3 seconds after a change (debounced), on app open and on app leave, only when
  auto-backup is on and a folder is set.
- Every change: due when dirty. Daily: once per local calendar day. Weekly: 7 days after the last.
- Retention keeps the newest 3/5/10/20 files, ordered by modification time or the timestamp in
  the file name when a provider reports 0. Same-name files overwrite.
- Restore always replaces everything; with a folder it writes a safety backup first and aborts
  if that fails, and a multi-location backup is refused before any write.

### 5.8 QR rules

- Token: 16 random bytes from `SecureRandom`, URL-safe Base64 without padding → 22 characters
  `[A-Za-z0-9_-]`; payload `JILN1:<token>`.
- One active primary token per person is guaranteed; existing token strings are never changed.
- Regenerating retires every active token for that person and issues one new primary.
- Scan decision (`QrCheckIn.decide`): unknown token/person → Unknown; archived/deleted →
  Inactive; already marked → Already present; otherwise Present. Scanning never toggles.

---

## 6. Gaps

### 6.1 Open bugs, risks and half-finished work

1. **Database safety copy and Room open run on the main thread** (`AppRepository` init block,
   constructed by `AppViewModel` from `MainActivity.onCreate`). Can ANR on launch with a large
   old database. Audit P2.1, still open.
2. **Navigation and form state are lost on process death**: `AppRoot` uses plain `remember`
   for tab, back stack, export/attendance selections, and `MemberFormScreen` fields are plain
   `remember`. Audit P2.3, still open.
3. **`updatePerson` silently does nothing when the person row is gone**, while the UI still
   says "Member updated" (`AppRepository.updatePerson`, `AppViewModel.updatePerson`). P2.7.
4. **Duplicate detection is narrow and O(n²)**: exact after trim/case-fold only
   (`PersonDao.findDuplicate`, `DuplicateDetection.candidates`). P2.8 / P2.17.
5. **Scanner `processing` is a Compose state read/written from the camera analysis thread**
   (`ScanQrScreen.analyze`); the debounce hides it. P2.13.
6. **Permanently-denied camera is only known after a denial in the session**: on re-entry the
   card first offers "Allow camera" even when the OS will not prompt. It recovers to "Open app
   settings" after the failed request. P2.14, partially fixed.
7. **A malformed backup can abort the whole restore** with a raw SQLite constraint error:
   `AppRepository.restoreFromUri` deletes and reinserts everything in one transaction, without
   validating foreign keys. (Previously the same risk was in the sync replace; P2.16 shape.)
8. **Old multi-location installs are not migrated**: updating over a v3.0.0/v3.1.0 install
   leaves several locations; the app then uses the first one and setup does not run. The user
   accepted that old test data need not migrate, but this is the upgrade behaviour.
9. **v1 backups are now refused**: `BackupJson.parseV1` always produces four locations, which
   the one-location rule rejects. Kept deliberately (no migration of old data), but it is a
   user-visible loss of the old "v1 files still restore" promise.
10. **Report presets are not in backups**: `BackupPayload` has no presets section (P2.22).
11. **Same-name exports overwrite**, and backup names have 1-second resolution
    (`FolderAccess.createOrReplaceFile`, `BackupManager.newBackupFileName`). P2.25.
12. **Backups are plain-text JSON** with names, phones and birthdates; documented but
    unencrypted by design (`BackupJson`). P2.26.
13. **Oversized source files**: `AppRepository.kt` ~1390 lines, `ReportsScreens.kt` 1247,
    `MembersScreens.kt` 1195, `ExportScreens.kt` 986. P2.28.
14. **Triplicated preview gesture code** (`ExportScreens`, `ReportsScreens`, `QrCardsScreens`);
    `ReportBuilder.overallFallback` duplicates `OverallReportBuilder` (the repository uses the
    latter for OVERALL). P2.29.
15. **FT/VISIT columns can exceed the Present column** in the monthly and Sunday tables: FT/VISIT
    counts include guests while Present is member-only (`ReportBuilder.monthlySummary`,
    `sundayService`).
16. **Attendance summary ignores marks for people outside `activeMembers`** (e.g. someone
    archived after being marked) in `AttendanceScreen.memberPresentCount`.
17. **`ReportPainter.drawFooter` is O(pages²)**: it calls `pageCount()` for every page drawn.
18. **Members "All" filter excludes guests** even though the label says All
    (`MembersScreen.visible`); the header counts guests separately. Arguably intended.
19. **Silent report share failures**: the error branch in `ReportPreviewScreen` does nothing.
20. **`QrCardPainter`'s `logo` parameter is unused** (`@Suppress("unused")`), so cards never
    print a logo.
21. **`SelectableChip` uses `Role.Checkbox` without a `selectableGroup`**; each chip announces
    independently (minor accessibility detail).
22. **Setup with an unreadable file shows the error, but a partially restored state is
    possible only through the replace-all transaction**; a restore is atomic, so either all
    tables are replaced or none. (No partial-state bug found; noted for confidence.)

### 6.2 Earlier findings that are now fixed

- **P2.2** migration testing + schema export (`exportSchema = true`, `app/schemas`, `MigrationTest`).
- **P2.4** duplicate import removed.
- **P2.5** convert-to-regular clears guest status.
- **P2.6** delete dialog tells the truth.
- **P2.9** Home deep link keeps the gathering's date.
- **P2.10** mark-all excludes guests, guest badge, member-only headcount on Attendance; **Home now excludes guests too** (fixed in this branch).
- **P2.11** 48dp Present/Serving targets and chip semantics.
- **P2.12** Gatherings card opens the tapped gathering.
- **P2.15** sync import safety backup (moot now: syncing removed).
- **P2.19 / P2.20** report member scope and guest handling.
- **P2.23** backup codec and `DbSafetyCopier` are unit-tested.
- **P2.24** retention ordering and folder-access health UI.
- **P2.27** bulk mark uses one counter bump.
- Audit **F12** (folder access check) is implemented.

### 6.3 README / audit vs code

- `README.md` was updated for this branch (setup, one location, no sync, ID card selection,
  current test count). Historical "What's new in v3.x" sections still describe the released
  versions, including the sync feature that has since been removed.
- `docs/APP_AUDIT.md` describes v3.0.0 and is now outdated in several places (empty
  `androidTest`, `exportSchema = false`, 132 tests, sync findings that no longer apply).
- The app version is still 3.1.0: this branch is not a release and no version bump was requested.

### 6.4 Untested risky areas

- **Restore** (`restoreFromUri`): no automated test of the database replacement; only manual
  emulator checks and parsing tests.
- **SAF file IO and folder permissions** (`FolderAccess`, `BackupManager.writeBackupToTree`).
- **PDF/preview rendering** (`ReportPainter`, `PdfWriter`, `QrCardPdfWriter`, `QrCardImageWriter`):
  layout maths are tested, drawing is not.
- **Camera scanning** (`ScanQrScreen`): the camera itself is NOT TESTED; only the decision logic
  and token parsing are covered by automated tests.
- **Compose screens**: no UI tests exist; only pure helpers are tested.
- **Print adapters** (`ReportPrintAdapter`, `QrPrintAdapter`).
- **Instrumented tests** cover only the database migration and Android JSON null parsing.
