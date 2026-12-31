# JILN Attendance — App Audit

Offline Android attendance app for Jesus Is Lord Church · Nabua (Kotlin, Jetpack Compose, Room).
Audited on 23 December 2026 against the working tree (v3.0.0, `versionCode 10`).

Constraints every recommendation respects: fully offline (no INTERNET permission, accounts, ads or
analytics); existing data, v1/v2 backups and printed QR cards keep working; phones update over the
installed version; the church's DOCX sheet layout stays unless a change is clearly justified.

Unit tests at audit time: `.\gradlew.bat testDebugUnitTest` → **BUILD SUCCESSFUL, 132 tests, 0 failures**.

> **5.0.0 note (revamp branch).** This audit was written against v3.0.0 / v3.1.0 and its findings drove
> 4.0.0. In 5.0.0 (Waves 0-1 of the Shepherd's Companion roadmap) the following shipped on top of
> 4.0.0: Home command center (Today/Next card, Care today card, Month pulse chart, Get started
> checklist), Care Queue (CareRules + CareQueueScreen + threshold setting; now backed by durable
> tasks), Member 360 attendance card (MemberMetrics), Global search (SearchEngine +
> GlobalSearchScreen), Help & guides (HelpTopics), backup SHA-256 checksum (BackupChecksum,
> backward compatible), DataIntegrity checks, and a manifest privacy regression test. Also shipped:
> Attendance 2.0 (schema v4: PRESENT/EXCUSED, checked-in time, method, note, walk-in headcount;
> long-press sheet, Select mode, multi-level undo, Review & finish service; Overall report
> Excused/Walk-ins KPIs only when non-zero; MIGRATION_3_4), static launcher shortcuts (Take
> attendance, Scan QR, Add member), Scanner 2.0 (schema v5: continuous door mode, QrScanEngine,
> token expiry/purpose; MIGRATION_4_5) and Care Queue durability (schema v6: FollowUpTask and
> ContactLog tables, deterministic task ids, automatic closing with outcome, contact log, member
> detail Care card; MIGRATION_5_6; tasks and logs in backups), Member 360 extras (Call / Text /
> Share summary), member list upgrades (nickname, sort menu, smart filter chips, phone search,
> Trash & restore, Merge 2.0 with field choice, union, audit and undo; MIGRATION_6_7 adds
> `people.preferredName`) and App lock + privacy mode (PIN verifier, lock timeouts, biometric
> unlock, recovery code, privacy masking, block screenshots, backup password strength and
> passphrase generator). Unit tests: 328 in 37 classes, 0 failures. Waves 2-5 remain open;
> see `docs/APP_STATE.md` section 0.

---

# Phase 1 — Inventory

The code, not the README, is the source of truth.

## Feature table

| # | Feature | What it does | Main files | Tested | State |
|---|---------|--------------|------------|--------|-------|
| 1 | Onboarding & folder choice | First launch: pick SAF backup folder (persisted URI) or continue without one | `ui/AppRoot.kt`, `data/SettingsRepository.kt`, `data/FolderAccess.kt` | No (manual only) | Solid |
| 2 | Home dashboard | Navy "This Sunday" hero with gold location filter, present/progress, quick actions, per-Sunday month snapshot, backup status | `ui/HomeScreen.kt`, `ui/Components.kt` | Partial (`BackupScheduleTest`, `HomeAndGlossaryUiTest` for chip contrast) | Solid |
| 3 | Members list | Card list, search by name/phone/profile, filters Guests/All/M/W/YA/KKB/KIDS/FT/VISIT/Archived | `ui/MembersScreens.kt` | No UI test | Solid |
| 4 | Member add/edit form | Name, Member/Guest status, age-derived main profile (birthdate or manual age), optional FT/VISIT check, gender, home location, phone, notes, duplicate-name check | `ui/MembersScreens.kt`, `data/ProfileRules.kt`, `data/AppRepository.kt` | Yes for derivation rules (`ProfileAndQrTest`, `DateUtilsTest`); duplicate check untested | Solid |
| 5 | Member detail | Profile badges, details, attendance summary, QR section, promote guest, convert FT/VISIT→regular, archive/restore, delete | `ui/MembersScreens.kt` | Rules only | Solid |
| 6 | Locations & gathering types | CRUD (soft-delete tombstones), seeded Main Church + Topas Sogod/Sto. Domingo/Dolorosa, 6 seed types | `ui/ManageScreens.kt`, `data/Entities.kt`, `data/AppRepository.kt` | No | Solid |
| 7 | Gatherings | Per-location/month list, create/edit/delete, date/time, canonical Sunday UUID rules so two phones can't duplicate | `ui/ManageScreens.kt`, `data/SyncIds.kt`, `data/AppRepository.kt` | Yes (`Phase1FoundationTest`, `Phase2GatheringsTest`) | Solid |
| 8 | Attendance marking | Pick location/gathering, mark Present or Serving per person, mark all, clear with confirm, search, quick-add first-timer/visitor | `ui/AttendanceScreen.kt`, `data/AppRepository.kt` | No (DB-dependent) | Solid |
| 9 | Serving roles | Role per attendance row; serving excluded from default headcounts | `data/Entities.kt`, `ui/AttendanceScreen.kt`, reports | Yes (`Phase1FoundationTest`, `Phase3To6Test`) | Solid |
| 10 | Guests | Member/Guest status independent of FT/VISIT; guests quick-added, excluded from member lists/roster/absentee, shown on Sunday sheets, promotable | `data/Entities.kt`, `data/AppRepository.kt`, `ui/MembersScreens.kt` | Yes (`Phase3To6Test`, `ProfileAndQrTest`) | Solid |
| 11 | QR check-in | Random `JILN1:<token>` QR; CameraX + bundled ML Kit scanner; marks present only, beep/vibrate, torch, debounce, banners; regenerate retires old cards | `ui/ScanQrScreen.kt`, `data/QrTokens.kt`, `data/AppRepository.kt` | Token/payload tests yes; scanner UI manual only | Solid |
| 12 | Sheets export (DOCX) | Monthly/weekly sheet from the church template, location in heading + filename, landscape preview, multi-page | `ui/ExportScreens.kt`, `export/AttendanceSheet.kt`, `data/AppRepository.kt` | Yes, heavily (`AttendanceSheetTest`, `ProfileAndQrTest`) | Solid |
| 13 | Reports | 6 kinds (Monthly, Sunday, Roster, Trends, Follow-up, Overall) with filters, presets, glossary dialog + optional PDF glossary, KPI grid, location-labelled headers/footers/filenames, PDF/CSV/share/print | `ui/ReportsScreens.kt`, `report/*`, `data/ReportPresets.kt`, `data/AppRepository.kt` | Yes (`ReportBuilderTest`, `ReportGlossaryAndKpiGridTest`, `ReportLocationLabelTest`, `Phase3To6Test`) | Solid |
| 14 | ID cards & stickers | QR wallet cards (8/Letter) and stickers (30/Letter), PDF + one PNG per member, profile filter, preview/print/share | `ui/QrCardsScreens.kt`, `export/QrCards.kt`, `export/QrCardPdfWriter.kt` | Selection/layout/names yes; rendering manual only | Solid |
| 15 | Backup | JSON backup v2 (full schema + settings block), auto-backup every change/daily/weekly, retention 3/5/10/20, SAF folder | `data/BackupManager.kt`, `data/AppRepository.kt`, `data/BackupSchedule.kt` | Schedule yes; JSON build/parse **not** tested | Needs work (untested) |
| 16 | Restore | Summary dialog, mandatory safety backup when a folder exists, applies settings, resets team baseline / regenerates main epoch; v1 and v2 backups | `ui/SettingsScreen.kt`, `data/BackupManager.kt`, `data/AppRepository.kt` | No | Needs work (untested, high-risk) |
| 17 | Offline sync | JSON sync files via share/file picker; version vectors, tombstones, duplicate review + combine with alias redirects, MAIN/TEAM roles, assigned location, baseline refresh | `data/SyncManager.kt`, `data/VersionVector.kt`, `ui/SettingsScreen.kt`, `data/AppRepository.kt` | Yes, pure engine (`Phase1FoundationTest`, `Phase3To6Test`) | Solid |
| 18 | Appearance | Theme (light/dark/system), text size, UI size, 4 accents, tab-label modes, live preview, reset | `ui/AppearanceScreen.kt`, `data/Appearance.kt`, `ui/Theme.kt` | Yes (`AppearanceTest`) | Solid |
| 19 | Settings screen | Hub for appearance, locations, gatherings/types, sync/devices, backup folder, auto-backup + retention, restore list, data summary, privacy, About | `ui/SettingsScreen.kt` | No UI test | Solid |
| 20 | Migration & safety | Room DB v3; 1→2 (columns/QR), 2→3 (locations/gatherings/people rewrite); pre-migration DB copy kept 3 deep | `data/Entities.kt`, `data/DbSafetyCopier.kt` | Pure helpers only; **migrations not tested** | Needs work |

## README vs code mismatches (CONFIRMED)

- **Test count:** README says "67 tests in total"; the suite now runs **132**.
- **Release status:** README says "Latest release: v3.0.0"; the latest actual release/tag is **v2.1.0** (`fa2d97e`) and the v3.0.0 version bump (versionCode 10) is only in the working tree.
- **Download link:** still points at `JILN-Attendance-2.1.0.apk` / v2.1.0 release.
- **Backup format:** README says "backup JSON stays version 1"; `BackupManager.CURRENT_VERSION` is **2** (v1 still restores).
- **Attendance section:** describes month/Sunday/Week 1–5 tapping; the app now has location + gathering selection with Present/Serving roles.
- **Report file names:** README says `JILN_Report_*.pdf/csv`; names now include the location, e.g. `JILN_Report_Monthly_Summary_Topas_Sogod_December_2026.pdf`.
- **Database:** README never mentions the v3 schema/migration; the code is at Room `version = 3`.

## Not reviewed in depth

Rendering internals of `QrCardPdfWriter` and the preview-zoom chrome inside `ReportsScreens`/`ExportScreens`
(the flows were read, not every drawing line). No instrumentation tests exist (`app/src/androidTest` is
empty), so all UI behavior is verified manually on the emulator only.

---

# Phase 2 — Problems and refinements

Severity: Critical / High / Medium / Low. Labels: **CONFIRMED** (verified in code or tests) /
**SUSPECTED**. No Critical findings.

## Flow traces (short version)

- **First launch** → onboarding → Home: works; folder optional.
- **Add member** → form derives profile from age → duplicate-name dialog → save: works; two mismatches below.
- **Sunday/event attendance** → location → gathering → tap rows: works; mark-all and deep-link bugs below.
- **QR scan** → permission → scan → banner: works; two race/permission edge cases.
- **Two-phone sync** → send JSON → import summary → merge/baseline: engine is well covered; two safety gaps.
- **Export** → sheets/reports/ID cards → PDF/CSV/DOCX: works; two report-number correctness bugs.
- **Restore** → summary → mandatory safety backup → replace: works; untested and two gaps.

## Findings

### App start & process death
- **P2.1 [High, CONFIRMED]** Database safety copy and Room setup run on the main thread. `AppRepository`'s constructor performs `DbSafetyCopier.copyBeforeMigrationIfNeeded` and `Room.databaseBuilder(...)` (`AppRepository.kt:67-76`), and it is constructed in `AppViewModel` (`AppViewModel.kt:32`) which `MainActivity` creates during `onCreate` (`MainActivity.kt:16`). On an old phone with a multi-MB database this can ANR at launch. Repro: install over a v2 database with years of attendance and cold-start.
- **P2.2 [High, CONFIRMED gap / SUSPECTED crash]** Migrations are completely untested and the schema isn't exported: `exportSchema = false` (`Entities.kt:587`), no `androidTest`, and recent emulator checks always uninstalled the app first, so 1→2 and 2→3 never actually ran against real old data. If the hand-written v3 SQL in `MIGRATION_2_3` (`Entities.kt:625-634`) differs from Room's expected schema in any column type/index/FK, the update crashes on open. The safety copy preserves data, but there is no automatic recovery. Repro: install v3 over an actual v2.1.0 database (no uninstall) and open.
- **P2.3 [Medium, CONFIRMED]** Navigation and form state are plain `remember`, not `rememberSaveable`: back stack/tab (`AppRoot.kt:142-146`) and every member-form field (`MembersScreens.kt:726-762`) are lost on process death (not rotation — the activity handles that itself via `configChanges`, `AndroidManifest.xml:39`).
- **P2.4 [Low, CONFIRMED]** Duplicate import: `heightIn` imported twice (`AppRoot.kt:18-19`).

### Members
- **P2.5 [Medium, CONFIRMED]** "Convert to regular member" doesn't change guest status. The button only rewrites the profile (`MembersScreens.kt:519-529`, confirm handler `586-597`), so a GUEST with an FT primary stays a guest after converting; the separate "Promote guest to member" button (`507-518`) is what actually changes status. Repro: quick-add a first-timer (guest), open detail, tap Convert.
- **P2.6 [Medium, CONFIRMED]** The delete dialog promises "all of their attendance records will be permanently deleted" (`MembersScreens.kt:564`), but `deletePerson` only tombstones the person row (`AppRepository.kt:510-524`) and keeps every attendance record. Safer than promised, but misleading about privacy.
- **P2.7 [Low, CONFIRMED]** If the row disappeared (e.g. combined on another phone and synced), `updatePerson` silently returns (`AppRepository.kt:425`) while the UI still says "Member updated." (`AppViewModel.kt:234-243`).
- **P2.8 [Low, CONFIRMED]** Duplicate detection is exact after trim/case-fold only (`Entities.kt:447-450`), so "Maria Santos" vs "Maria  Santos" or "Maria S." aren't flagged; the check also races the save (`MembersScreens.kt:858-864`).

### Attendance
- **P2.9 [Medium, CONFIRMED]** Home → "Take attendance" can open the wrong location. Home passes only the gathering UUID (`HomeScreen.kt:213`, `AppRoot.kt:324`). If that Sunday's gathering row doesn't exist yet, the preset effect sets only the gathering (`AttendanceScreen.kt:156-176`), and the "pick a default" effect immediately overwrites it with Main Church's canonical gathering (`AttendanceScreen.kt:124-138`, `179-190`). Repro: fresh data, select Topas Sogod on Home (never opened Topas attendance), tap Take attendance → Main Church week appears. `presetLocationUuid` exists but is never passed.
- **P2.10 [Medium, CONFIRMED]** "Mark all present" marks every non-archived person including guests (`AttendanceScreen.kt:207-210`, `417`), and guest rows look identical to member rows in the marking list. The progress denominator also includes guests (`390`), so the percentage can exceed 100% of member attendance.
- **P2.11 [Medium, CONFIRMED]** Tap targets are too small for elderly ushers / low-end use: Present/Serving buttons are 42dp tall (`AttendanceScreen.kt:600`, below the 48dp minimum), and `SelectableChip` is click-only with no selected-state semantics for TalkBack (`Components.kt:234-257`) while the new hero chip does it right (`289-301`).
- **P2.12 [Low, CONFIRMED]** Tapping a gathering in the Gatherings list ignores the tapped UUID: `onOpenGathering = { goTab(Tab.ATTENDANCE) }` (`AppRoot.kt:306`) just switches tabs without selecting that gathering.

### QR scanning
- **P2.13 [Low, CONFIRMED]** `processing` is a Compose state read/written from the camera analysis thread (`ScanQrScreen.kt:223-244`), a race that can double-process a frame; the 2.5 s debounce masks it in practice.
- **P2.14 [Low, CONFIRMED]** Permanently-denied camera is only detected after a denial in the current session; revisiting the scanner when already permanently denied shows an "Allow camera" button that silently does nothing (`ScanQrScreen.kt:113-136`, `320-365`).

### Sync
- **P2.15 [Medium, CONFIRMED]** Restore makes its safety backup mandatory (`AppRepository.kt:1016-1021`), but sync import swallows failure (`runCatching { writeBackupNow() }`, `AppRepository.kt:786-788`). A baseline refresh replaces the local dataset (`763-778`, `790-800`) with no safety net if folder access broke.
- **P2.16 [Medium, CONFIRMED]** `replaceFromSync` deletes everything and reinserts the merged payload (`AppRepository.kt:763-778`). One FK-invalid record (attendance for an unknown gathering in a hand-edited/corrupt sync file, possible because the scope filter only drops unknown gathering locations when the gathering is known, `SyncManager.kt:428-435`) aborts the whole import with a raw SQLite constraint error.
- **P2.17 [Low, CONFIRMED]** `duplicateCandidates` is O(n²) and recomputes two regex normalizations per pair (`SyncManager.kt:605-620`): 500 people ≈ 125k pairs. Runs on IO, so no jank, but slow on low-end phones.
- **P2.18 [Low, CONFIRMED]** Dead logic in the same area: `metaOf(value, metaForT)` has an unused parameter (`SyncManager.kt:577-585`) and the `sameBirth` branch is unreachable because it requires `sameName`, which already matched (`612-616`).

### Report numbers
- **P2.19 [Medium, CONFIRMED]** Location-scoped reports compute "active members" over *every* member, not the selected location's people (`AppRepository.kt:1182-1190` passes all people; `ReportBuilder.kt:175`, `294-296`, `519`). A Topas Sogod Sunday/Monthly report therefore lists all Main Church members as absent and shows a tiny attendance rate. Only the roster filters by home location (`homeLocationOnly = isRoster`). This is the most impactful correctness bug for multi-location use.
- **P2.20 [Medium, CONFIRMED]** Guest marks inflate Present/Attendances/rate while Active members excludes guests (`ReportBuilder.kt:179-189`, `193-197`, `224-229`). Repro: guest marked present on a Sunday → "Present" counts them, "Active members" doesn't; rate can exceed 100%.
- **P2.21 [Low, CONFIRMED]** If every explicitly selected location was deleted, the label falls back to "All Locations" while the filter still restricts to the deleted UUIDs (`ReportLocationLabel.forSpec` in `ReportModels.kt`), so the file name misstates scope.

### Restore & backups
- **P2.22 [Low–Medium, CONFIRMED]** Report presets are not part of backups (`BackupPayload`, `BackupManager.kt:38-48`) even though README describes backups as the full schema; presets stay on the phone but are lost when moving devices.
- **P2.23 [Medium, CONFIRMED gap]** Backup JSON build/parse, v1→v3 conversion, restore, and `DbSafetyCopier` have no unit tests at all, despite being the data-loss surface. `org.json` is already a test dependency.
- **P2.24 [Low, CONFIRMED]** Retention ordering trusts `DocumentFile.lastModified` (`FolderAccess.kt:90-114`); a provider that reports 0 for every file makes pruning delete arbitrary backups instead of the oldest. Retention deletes via `runCatching` and silently does nothing when access is revoked; Settings then shows "No backups yet" rather than an access error (`AppRepository.kt:980-989`, `SettingsScreen.kt:166-169`).
- **P2.25 [Low, CONFIRMED]** Exports/backups overwrite same-named files (`FolderAccess.kt:56-73`) and backup names have 1-second resolution; an interrupted write can leave a truncated file (backups are pruned later, exports silently replaced).

### Privacy
- **P2.26 [Medium, CONFIRMED by design]** Backups and sync files are plain-text JSON with names, phones, birthdates and children's records (`BackupManager.buildJson`, `SyncCodec.build`), shared over Bluetooth/Quick Share. Documented, but an optional passphrase encryption would stay fully offline. Temp sync/report files also remain in the app cache (`AppRepository.kt:732-743`, `1336-1343`).

### Performance
- **P2.27 [Medium, CONFIRMED]** Mark-all bumps the device counter via a DataStore edit **per person** inside one Room transaction (`AppRepository.kt:598-622` → `124-131` → `SettingsRepository.kt:196-204`). 500 people = 500 serialized DataStore writes; slow on low-end phones. Batching one counter bump would fix it.

### Code quality
- **P2.28 [Medium, CONFIRMED]** Oversized files: `AppRepository.kt` 1329 lines, `ReportsScreens.kt` 1247, `MembersScreens.kt` 1190, `ExportScreens.kt` 986, `SettingsScreen.kt` 774, `QrCardsScreens.kt` 712.
- **P2.29 [Low, CONFIRMED]** Triplicated preview gesture code (`ExportScreens.kt:649+`, `ReportsScreens.kt:998+`, `QrCardsScreens.kt:539+`), duplicated location-suffix logic (`AttendanceSheet.kt:42-53` vs `64-73`), and a dead `overallFallback` in `ReportBuilder.kt:42-72` duplicating `OverallReportBuilder`.

### What I did not review
`QrCardPdfWriter` drawing internals and the zoom/pager chrome of `ReportsScreens`/`ExportScreens` beyond
their flows. No UI/instrumentation tests exist, so all Compose findings are from code reading, not runtime.

---

# Phase 3 — New feature proposals

Each item notes what already exists so nothing is a duplicate. Effort: S ≤ ~1 day, M a few days, L a week+.

## Proposed features

**F1. Recently deleted members with restore**
- Problem: Delete hides a member permanently from the UI (the row is kept as a tombstone but there is no way back except an old backup). A mis-tap at the door is currently unrecoverable in-app.
- Beneficiary: volunteers/leaders managing the roster.
- Exists today: archive has Restore; delete has none (`MembersScreens.kt:541-570`).
- Design: a "Recently deleted" section in Members showing `deletedAt != null && mergedIntoUuid == null` people with a Restore button; keep records forever (no hard delete).
- Files: `MembersScreens.kt`, `AppRepository.kt` (restore method bumping the version vector), `Entities.kt` (DAO query), `AppViewModel.kt`, `AppRoot.kt`.
- Data/migration: none (columns exist).
- Effort: M. Risks: must never restore a person combined via sync (`mergedIntoUuid` set); restore must bump the vector so other phones accept it.

**F2. Undo for bulk attendance actions**
- Problem: "Mark all present" and "Clear" are one tap away from losing a whole service's marks; Clear has a confirm, Mark all has none.
- Beneficiary: ushers.
- Exists today: no undo; only a confirm on Clear (`AttendanceScreen.kt:415-425`, `523-532`).
- Design: snackbar "Undid clear" that restores a snapshot of the affected rows taken before the action (vector-bumped, not raw revert).
- Files: `AttendanceScreen.kt`, `AppViewModel.kt`, `AppRepository.kt`, `AppRoot.kt` (snackbar action).
- Data/migration: none. Effort: M. Risks: undo must not resurrect rows deleted by another phone in between; keep the snapshot small (one gathering).

**F3. Birthdays this month on Home**
- Problem: leaders want to greet celebrants but must browse each member card to find birthdays.
- Beneficiary: leaders, everyone celebrating.
- Exists today: birthdate is stored and used for age/profile; no birthday list anywhere.
- Design: a compact Home card listing name + day for members with a birthdate in the current month (tap opens the member). Skip unknown birthdates; handle Feb 29.
- Files: `HomeScreen.kt`, pure helper in `data/DateUtils.kt` or a new `Birthdays.kt` + unit test.
- Data/migration: none. Effort: S. Risks: none serious; keep it non-guest by default.

**F4. Guest visit history and repeat-visitor flag**
- Problem: pastoral team can't tell a first-time visitor from someone who has come back three times; guests are quick-added with no follow-through.
- Beneficiary: leaders doing follow-up.
- Exists today: guests are excluded from absentee reports; Member detail shows total "Sundays attended" and last attended (`MembersScreens.kt:465-473`).
- Design: derive per-person visit count, last visit and a "Returning guest" badge from existing attendance; show in detail and the Members → Guests list.
- Files: `MembersScreens.kt`, a pure helper in `report/` or `data/`, tests.
- Data/migration: none. Effort: S. Risks: none; purely derived.

**F5. Location filter on the Members screen**
- Problem: with four locations, filtering by home location means scrolling hundreds of cards.
- Beneficiary: leaders per extension.
- Exists today: Members filters by profile/guest/archived only (`MembersScreens.kt:99-123`); location filtering exists only on Gatherings/Attendance/Export.
- Design: a single-row `HorizontalChipRow` with All + locations (people with null home location under All only).
- Files: `MembersScreens.kt`.
- Data/migration: none. Effort: S. Risks: none.

**F6. Pick specific members for QR card printing**
- Problem: printing ID cards for everyone just to get cards for 10 new members wastes paper and ink.
- Beneficiary: ushers/leaders issuing cards.
- Exists today: the ID-cards panel only filters by profile (`QrCardsScreens.kt:144-200`).
- Design: multi-select member list (checkbox) feeding `QrExportSpec` with a UUID set; profile filter stays as a quick way to fill the selection.
- Files: `QrCardsScreens.kt`, `export/QrCards.kt`, `ExportScreens.kt` (selection state), tests.
- Data/migration: none. Effort: M. Risks: selection state lives in the in-memory route (lost on process death) unless saved in `ExportSelection`.

**F7. Gathering notes**
- Problem: the `notes` column exists but nothing can write or read it; leaders can't record why a service was unusual or what an event was.
- Beneficiary: leaders.
- Exists today: `Gathering.notes` is stored and synced/backed up but has no UI (`ManageScreens.kt:459-541` form has no notes field).
- Design: add a Notes field to the gathering form and print it under the event list header.
- Files: `ManageScreens.kt`, `AppRepository.kt` (event list), tests.
- Data/migration: none (column already exists). Effort: S. Risks: none.

**F8. Last sync status in Settings**
- Problem: on a two-phone workflow nobody knows when the last sync happened or from which phone; users must remember.
- Beneficiary: main-phone and team-phone operators.
- Exists today: only epoch-mismatch warnings are shown after an import (`SettingsScreen.kt:668-698`).
- Design: persist "last sync import/sent at · source phone · summary counts" in DataStore and show it on the Sync card. Keep it local-only (never in backups).
- Files: `SettingsRepository.kt`, `AppRepository.kt`, `SettingsScreen.kt`.
- Data/migration: none (DataStore keys only). Effort: S. Risks: don't sync it between phones; it describes local state.

**F9. Volunteer quick guide (in-app help)**
- Problem: new ushers must be taught the Sunday, event and sync flows in person; the app's explainer texts are scattered across screens.
- Beneficiary: new volunteers.
- Exists today: no help screen.
- Design: a short static Help screen (steps for taking attendance, scanning, exporting, syncing, restoring) linked from Settings and empty states.
- Files: new `HelpScreen.kt`, `AppRoot.kt`, `SettingsScreen.kt`.
- Data/migration: none. Effort: S. Risks: content goes stale with UI changes.

**F10. Per-member attendance summary report**
- Problem: leaders can see aggregate trends but not "how faithful was each member this year" for counseling or follow-up.
- Beneficiary: leaders.
- Exists today: Trends is aggregate per month; the roster lists people without attendance percentages; follow-up shows only current streaks.
- Design: a new report kind (member × Sundays possible/attended/rate, period = N months) with the usual preview/PDF/CSV/glossary/location label.
- Files: `ReportModels.kt` (new `ReportKind`), `ReportBuilder.kt`, `ReportsScreens.kt` catalog/setup, tests.
- Data/migration: none. Effort: M (touches exhaustive `when`s). Risks: one more report kind on an already long catalog; keep setup minimal (months back only).

**F11. Today's gatherings on Home**
- Problem: Home only surfaces the next Sunday; a prayer meeting or party today is invisible unless you open Attendance or Gatherings.
- Beneficiary: volunteers.
- Exists today: month snapshot lists Sundays only (`HomeScreen.kt:250-318`).
- Design: an "Today" card listing every active gathering today (type, location, time, mark count) with a direct open.
- Files: `HomeScreen.kt`.
- Data/migration: none. Effort: S. Risks: none; hide when empty.

**F12. Folder access health check**
- Problem: when the SAF folder is revoked, backups silently stop and the list just looks empty (see P2.24) — people think they're backed up when they aren't.
- Beneficiary: everyone.
- Exists today: errors only appear when a write is attempted.
- Design: a "Check folder" button on the Backup card that verifies read/write and shows a plain result; also show an "Access lost" banner instead of an empty list.
- Files: `SettingsScreen.kt`, `FolderAccess.kt`, `AppRepository.kt`.
- Data/migration: none. Effort: S. Risks: none.

**F13. Optional app lock (biometric/PIN)**
- Problem: member data (including children's records) is readable by anyone holding the phone; the app has no lock.
- Beneficiary: leaders sharing devices.
- Exists today: none.
- Design: off-by-default toggle in Settings; unlock on launch using the system biometric/device credential prompt; never stores a secret in the app.
- Files: `SettingsScreen.kt`, `AppRoot.kt`/`MainActivity.kt`, `SettingsRepository.kt`.
- Data/migration: none. Effort: M. Risks: lockout if the device credential is removed; must always offer a fallback and never block exports started before locking.

## Needs a decision (constraint or format trade-offs)

- **D1. Encrypted backups.** Passphrase or Android Keystore encryption protects the plain-JSON backups (P2.26), stays offline, but changes the backup format: older app versions couldn't read new backups, and a lost passphrase means lost backups unless Keystore-based. Needs your call on passphrase vs device-bound.
- **D2. Contact / call / SMS helpers.** One-tap call from the follow-up list needs no extra permission (already done via `ACTION_DIAL`), but reading contacts or sending SMS would add permissions beyond CAMERA.
- **D3. Member photos on cards.** Would need an image column (DB migration), larger backups and sync files, and a privacy decision about storing faces. Photo picking itself can stay permissionless.
- **D4. Direct phone-to-phone transfer** (Wi-Fi Direct / Nearby) instead of sharing a JSON file would need extra permissions and is a bigger platform surface.
- **D5. Play Store distribution / auto-update.** Changes how the church receives updates (and requires an account), but removes manual APK sharing.

---

# Phase 4 — Roadmap

Ranked by value against effort. IDs reference Phases 2–3.

## Fix now (before v3.0.0 ships to the church)

| # | Item | Ref | Why now |
|---|------|-----|---------|
| R1 | Prove the v2→v3 update works: Room migration test (1→2→3) + `exportSchema = true` | P2.2 | An update that crashes on open is the one failure mode that can't be undone remotely. It's a hard requirement that phones update over the installed version. |
| R2 | Move the DB safety copy + Room setup off the main thread | P2.1 | One-line-ish fix for a launch ANR on the low-end phones and old databases this app targets. |
| R3 | Unit-test the backup codec, v1→v3 conversion, restore path and `DbSafetyCopier` | P2.23 | Backups are the only recovery net; none of that path is tested (org.json is already a test dependency). |
| R4 | Sync import: fail loudly if the pre-import safety backup fails | P2.15 | Restore already does this; a baseline refresh without a safety net is a data-loss path. |
| R5 | Folder health: "Access lost" banner, Check-folder button, and don't show an empty backup list when the folder is unreadable (also orders retention by name when mtime is 0) | P2.24 + F12 | Believing you're backed up when you aren't is worse than not backing up. |
| R6 | Report scope correctness: denominator by location, guests counted consistently in Present/rate | P2.19 + P2.20 | The reports are the leaders' trust surface; a Topas report currently says hundreds are absent and shows a near-zero rate. |
| R7 | Home → Take attendance keeps the selected location; Gatherings card opens the tapped gathering | P2.9 + P2.12 | Daily flow; today it silently switches to Main Church and marks the wrong service. |
| R8 | Mark-all: exclude guests (or confirm), badge guests in the list, and batch the per-person DataStore counter write | P2.10 + P2.27 | One tap currently marks every guest present and does 500+ disk writes on low-end phones. |
| R9 | "Convert to regular member" actually clears guest status (or is renamed) | P2.5 | Contradictory buttons on one screen; easy to fix. |
| R10 | Delete dialog tells the truth (tombstone, records kept) | P2.6 | Either promise matches behavior or the text changes; no risky deletion needed. |
| R11 | 48dp touch targets for Present/Serving and selected-state semantics on `SelectableChip` | P2.11 | Elderly ushers and TalkBack users on cheap phones. |
| R12 | Remove duplicate `heightIn` import | P2.4 | Trivial cleanup while touching AppRoot. |

## Next release

| # | Item | Ref | Value / effort |
|---|------|-----|----------------|
| R13 | Recently deleted members with restore | F1 | High safety / M |
| R14 | Undo snackbar for Clear / Mark all | F2 | High safety / M |
| R15 | Members location filter (single row) | F5 | High with 4 locations / S |
| R16 | Last sync status on the Sync card | F8 | High for team phones / S |
| R17 | Saveable navigation + member form state (process death) | P2.3 | Medium / S |
| R18 | Folder/backup: include report presets in backups | P2.22 | Medium / S |
| R19 | Sync: validate FKs before replace + friendly error | P2.16 | Medium / S |
| R20 | Gathering notes field (column already exists) | F7 | Medium / S |
| R21 | Guest visit history + "Returning guest" badge | F4 | Medium / S |
| R22 | Birthdays this month on Home | F3 | Medium / S |
| R23 | In-app volunteer quick guide | F9 | Medium / S |
| R24 | Camera permanently-denied state detected on entry | P2.14 | Medium / S |
| R25 | QR card printing for selected members | F6 | Medium / M |
| R26 | Optional app lock (biometric/PIN) | F13 | Medium-high privacy / M |
| R27 | Encrypted backups | P2.26 + D1 | High privacy / M — blocked on your decision |
| R28 | Today's gatherings card on Home | F11 | Low-medium / S |
| R29 | Smarter duplicate detection (normalized names, phone) | P2.8 | Low-medium / S |

## Later

| # | Item | Ref | Note |
|---|------|-----|------|
| R30 | Per-member attendance summary report | F10 | Nice for counseling, but adds a 7th report kind; M |
| R31 | O(n²) duplicate scan | P2.17 | Only noticeable at 500+ people; runs off the UI thread |
| R32 | Scanner `processing` race | P2.13 | Masked by debounce |
| R33 | Retention / same-name overwrite edges | P2.25 | Rare; revisit with R5 |
| R34 | "All Locations" label when selected locations were deleted | P2.21 | Edge case |
| R35 | Dead code (`metaOf` param, unreachable branch, `overallFallback`) | P2.18 | Cleanup pass |
| R36 | Shared preview/gesture component | P2.29 | Three copies now; M |
| R37 | Split oversized files (AppRepository, ReportsScreens, MembersScreens…) | P2.28 | L; do incrementally with other work |
| R38 | Contact/SMS helpers | D2 | Only after a decision on extra permissions |
| R39 | Member photos, direct transfer, Play Store distribution, encrypted backup format | D3–D5, D1 | Needs decisions first |

## Top 5 and why

1. **R1 (P2.2)** — the whole v3.0.0 release hinges on existing installs updating cleanly; it is the only item that can cause total app failure on someone's phone.
2. **R6 (P2.19 + P2.20)** — wrong numbers in reports are worse than missing features: they mislead follow-up and location decisions every month.
3. **R7 (P2.9 + P2.12)** — the most-used daily path can record a Topas service under Main Church; wrong data at the door is hard to notice and hard to clean up.
4. **R2 (P2.1)** — cheap fix, prevents launch ANRs on exactly the cheap phones the church uses.
5. **R5 (P2.24 + F12)** — silent backup loss is the failure users can't see until they need the backup; fixing detection is small.
