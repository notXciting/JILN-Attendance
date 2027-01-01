# JILN Attendance

[![Latest release](https://img.shields.io/github/v/release/notXciting/JILN-Attendance)](https://github.com/notXciting/JILN-Attendance/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-blue)](https://kotlinlang.org)

Android attendance app for **Jesus Is Lord Church · Nabua** Sunday services.

**Fully offline** — the only permissions are camera (used only for QR
check-in) and biometrics/fingerprint (only when App lock's fingerprint
unlock is used); no internet permission, no accounts, no ads, no tracking.
All data stays on the device, plus the backup and export files in the folder
you choose. Each phone serves **one location** and keeps its own data:
there is no phone-to-phone sync, so backups are how data moves between
phones.

- Package: `ph.jiln.attendance`
- Latest release: **v5.0.0** — see [Releases](https://github.com/notXciting/JILN-Attendance/releases)
- Minimum Android: 8.0 (API 26)

## Download & install

1. Download `JILN-Attendance-5.0.0.apk` from the
   [v5.0.0 release](https://github.com/notXciting/JILN-Attendance/releases/tag/v5.0.0).
2. Copy it to the phone and tap it (allow installation from unknown sources
   if prompted). Updates install right over previous versions.
3. On first launch, **Set up this phone** opens: choose the backup folder
   first (recommended — automatic backups turn on once a folder is chosen;
   it can be skipped and chosen later in Settings), then type this phone's
   location name or load a backup file.

## Features

### First-run setup & this phone's location

- **Set up this phone** asks for exactly **one location**:
  - **Backup folder · Recommended** is the first card. Choosing a folder
    turns **auto-backup on**; the card says so ("Auto-backup turns on once
    you choose a folder"), can be skipped, and afterwards shows the folder's
    name with a **Change** button.
  - **Location name** — the placeholder is `e.g. Main Church`; **Start with
    this name** stays disabled while the field is empty or only spaces, and
    extra spaces are trimmed and collapsed before saving.
  - **Or load a backup** — pick a backup file; a confirmation shows the
    backup's location, saved date and member count with **Cancel** and
    **Load backup**. A password-protected file asks for its password first;
    a wrong password or an invalid file changes nothing. After a successful
    restore of a protected backup on a phone that had no backup password,
    the password just entered is kept for all new backups and a notice says
    so ("Backup password kept. New backups on this phone will use the same
    password.") with **OK** and **Change password**. A backup carrying
    more than one location is refused with a clear explanation (this app
    serves one location per phone).
- If no folder has been chosen, **Home** shows the reminder **"Backups are
  off. Choose a backup folder."** Tapping it opens folder selection; the
  reminder disappears once a folder is set.
- The location can be **renamed** any time in Settings. Every member,
  gathering, sheet and report on the phone belongs to it.
- **No phone-to-phone sync:** each phone is standalone. Share a backup file to
  move data to another phone.

### Home

- Greeting and the church logo (shown large, directly on the background; a
  white rounded backdrop is added only in dark theme so the navy artwork
  stays readable).
- **This Sunday** hero card, themed with the chosen accent colour: present
  count out of active members, animated progress and the **Take attendance**
  button (navy ink on gold for contrast).
- **Today / Next gathering** card: the gathering happening today (any type)
  with present count and an **Open** button, or the next upcoming gathering
  when today is empty.
- **Care today** card: how many people need follow-up from attendance history
  (first-timers awaiting welcome, returning guests, members absent 2+ recorded
  Sundays, birthdays this month) with the top reasons; tap to open the Care
  queue.
- **Month pulse** chart: one bar per Sunday of the month; tap a bar to open
  that Sunday's attendance.
- **Get started** checklist, shown only while incomplete: name the location,
  add the first member, take attendance, choose a backup folder.
- A search icon in the header opens **Search everything**.
- Quick actions: **Add member** and **Export month**.
- **Month snapshot**: every Sunday of the month with its count ("N present"),
  **Upcoming** for a future Sunday and **No record** for a past Sunday with
  no attendance recorded.
- **Backup card**: shows the date and time of the last backup with **Back up
  now**; replaced by the backup-folder reminder above when no folder is set.
- **Back exits safely:** Back on any other tab returns to Home;
  pressing Back on Home asks **"Exit JILN Attendance?"** with **Exit** and
  **Stay**, so a stray back gesture never minimises the app.

### Care queue, search & help (new in 5.0)

> Also new in 5.0: Attendance 2.0 (notes, session undo, Review & finish
> service, walk-ins, Select mode), Scanner 2.0 door mode, Member 360 extras,
> directory upgrades, Trash, Merge 2.0, App lock & privacy mode and static
> launcher shortcuts; see the Attendance, Members and Privacy sections below.

- **Care queue** (Settings -> Care & help -> Care queue, or the Home Care
  card): sorted follow-up suggestions built from attendance history -
  first-timers to welcome, returning guests, guests to promote after three
  visits, members who have missed N recorded services in a row (default 3,
  adjustable 2-5), and birthdays in the next week. Buckets: **Open**,
  **Snoozed**, **Done**. Each card shows the person, the reason, their phone
  number and the last contact, with **Call** / **Text** (opens the dialer or
  SMS app; no extra permissions), **Log contact** (call, text, visit or
  other, with a note and an optional next step), **Contacted**, **Snooze**,
  **Move to open** and **Reopen**; tapping a card opens the member.
- **Durable follow-ups (5.0, schema v6):** every care item becomes a stored
  follow-up task and every logged contact is kept in a contact log on the
  device and in backups. Tasks close by themselves when the reason is gone
  (the member attends again, a guest returns or is promoted, the birthday
  passes) and record how they closed. Member detail has a **Care &
  follow-ups** card with the person's tasks, **Log contact** and **Add
  follow-up** (hand-made tasks are never auto-closed) plus their contact
  history.
- **Global search**: one query across members (name, phone), gatherings,
  reports, settings pages and help topics. Results are grouped and ranked;
  tapping opens the member, that gathering's attendance, that report setup or
  the setting.
- **Help & guides** (Settings -> Care & help -> Help & guides): built-in,
  offline, searchable volunteer guide covering taking attendance, scanning at
  the door, adding people, follow-up, exports and backups.

### Weekly service day (default Sunday)

- Settings -> **Weekly service day** picks the weekday your main weekly
  service is held (Sunday, Wednesday, Friday, ...; default Sunday, so nothing
  changes unless you change it).
- Home's "This Sunday" card and month pulse, the Attendance calendar, the
  weekly sheet export, the weekly reports and the Care queue's "missed N
  recorded services in a row" all follow that day, and label it by name
  ("Wednesday Service", "Wednesdays recorded").
- Other gatherings (Prayer Meeting, Tithers Night, events) stay extras with
  their own dates; existing data needs no migration.

### Pulse insights (new in 5.0)

- **Pulse** is the attendance insights page: open it from the Home Month
  pulse card, from Home's Attendance goals card, or from Export -> Reports.
- Every number is deterministic, local and explained in plain language, with a
  "How this is calculated" glossary: average attendance and rate over the
  last recorded services (with delta vs the previous window), the last 12
  months by month with best and lowest month, last 12 services, newcomer
  cohorts by first-visit month, profile mix, and care pulse (open tasks,
  contacted in the last 7 days, first-timers awaiting welcome).
- **Engagement groups** (Regular, Occasional, At risk, Inactive) are based on
  the last recorded services; tap a group to see who is in it and open a
  member.
- **Attendance goals** (Settings -> Attendance goals; optional, 0 = off):
  weekly present per service, monthly total attendances and an attendance
  rate target. Progress bars show on Home and Pulse; goals are device-local
  and never restored from a backup.
- **Share summary** sends aggregate-only text (no names or phone numbers) to
  the Android share sheet; **Export CSV** saves the Pulse tables to the
  Exports subfolder of the folder chosen in Settings. **Share card (PNG)**
  builds a 1080 x 1350 summary image and opens a preview dialog before the
  share sheet.

### Share cards & public copies (new in 5.0)

- **Share card (PNG)** is offered on **Pulse only**: it builds a summary
  image (1080 x 1350 - logo in a white chip at its true aspect top-right,
  title, headline, period, key numbers, a bar chart that shrinks when names
  are listed, highlights and a three-line location/date footer) and opens a
  **preview dialog** before the Android share sheet. Report previews have
  **no** share-card button - they keep **Print**, **Share** (the report PDF)
  and **Export**. Cards are **aggregate-only by
  default**: no member names, phones or birthdates. Settings -> Security &
  privacy -> **Names on the Pulse card** (default off) can let the Pulse card
  list up to four regular attenders; never phone numbers or notes. A month
  with zero attendance keeps its slot in the chart (a flat bar) so the months
  stay in calendar order, long names in the highlights are shortened to fit
  the card, and the key numbers always show one decimal.
- **Public copy** switch on every report setup page: hides personal-detail
  columns (phone, mobile, birthday/birthdate, age, address, email, notes,
  next step, summary) from the preview, PDF, CSV and XLSX, labels the subtitle
  and footnotes "Public copy", and names the file `..._Public.<ext>`.
  Aggregate numbers and names stay; the audience is saved with presets (old
  presets decode as Internal). The switch only appears on reports that
  actually include personal columns (Sunday Service Report, Member Roster /
  Directory, Follow-up / Absentee Report, First-Timer & Retention Report,
  Care & Follow-up Status, Birthday & Milestone Calendar, Gathering &
  Service Summary); numbers-only reports (for example Monthly Attendance
  Summary or Attendance Trends) never show it.

### Adaptive layout, Material You & custom accents (new in 5.0)

- **Adaptive layout:** phones keep the bottom tab bar; tablets, foldables and
  any screen 600 dp or wider get a **navigation rail** beside the content,
  and the Home cards use the extra width. The open tab and screen survive
  rotation and the app being killed in the background.
- **Material You** (Android 12 or newer): Appearance -> accent -> **Material
  You** follows your wallpaper colors. On older phones the option is shown
  disabled with a note that it needs Android 12. The eight fixed accents
  stay as they were.
- **Custom accent:** Appearance -> **Custom accent** lets you pick a color
  seed (presets or the phone's color picker). The app derives the palette and
  keeps every text/background pair readable (at least 4.5:1 contrast, tested
  for light and dark).

### Sample data, language & What's new (new in 5.0)

- **Sample data:** Settings -> Sample data & language -> **Add sample data**
  adds clearly tagged DEMO people and the past **3 months of weekly services**
  (13 services, each with its own attendance pattern) so reports, Pulse,
  trends and exports all have something real to show. **20 members** cover
  every profile - adult men and women, young adults, young people, children,
  two first-timers and a visitor on the latest services, and one lapsed
  member so follow-up care has something to show - with realistic full names,
  phones, birthdays, gender, nicknames, home location and notes. Join dates
  are spread over recent weeks and years so newcomers only count from when
  they joined, three members have birthdays in the next week, and each
  service carries a door **walk-in headcount**. Sample attendance is written
  directly, so the read-only past-attendance lock never blocks it. A banner
  on Home reminds you while it is on and **Remove** deletes every DEMO record
  in one tap without touching real records. Adding it again reuses the
  existing demo people and gatherings and repairs attendance (sample data
  that ended up with empty attendance is refilled).
- **Language:** English only in 5.x. The language card lists the planned
  languages with "Coming later" and the English switch on, so translations
  can be added later without code changes. Exported files, backups and
  member data are never translated.
- **What's new** shows once after the app updates to a new version, and
  Settings -> About -> **What's new in <version>** reopens the list at any
  time. **Export diagnostics** saves a redacted ZIP (app version, device
  model, record counts, last backup, recent local errors) that you share
  yourself - it never contains names, phone numbers, notes or QR tokens.
- **Help & guides** includes troubleshooting topics for lost backup access,
  a denied camera and restoring an older backup.
- **Attendance:** only **Present** and **Absent** now - the Excused status
  was removed; old Excused rows read as Absent. The selected-date header
  stays visible while the attendance list scrolls.

### Members

- Clean, **card-based** member list (never a table) with search and a fixed
  **Everyone / Members / Guests** scope row. **Everyone is the default and
  includes first-timers and guests** beside members (guest cards carry a
  **Guest** badge); **Members** and **Guests** narrow the list to one side.
  The header counts members, guests and archived people.
- **Filters** opens a filter sheet: **Profile** (All profiles, Men, Women,
  Young Adult, Young People, Children, First Timer, Visitor) with live
  counts, **Quick filters** that combine (Returning guests, Birthdays this
  month, No phone, Not in 3 weeks, Recently added) and a **Show archived**
  switch. Active filters appear as removable chips under the scope row; the
  sheet wraps, so nothing hides off the right edge of the screen. Filters and
  search match either check on dual-profile members.
- Each card shows the avatar, the name, then a second line with the
  **profile badge(s) first** followed by **Age · phone** (e.g.
  `[YA] Age 24 · 0917 …`). The chevron is centred vertically, and long names
  or large text sizes wrap cleanly instead of being cut off.
- **Initials** ignore generational suffixes (Jr., Sr., II, III, IV), so
  "Juan Dela Cruz Jr." shows **JC**.
- Add/edit form with birthdate picker and automatic age. **With a
  birthdate or a manual age, the Main profile is derived from
  age/gender** and not hand-picked; without any age it stays manual.
  Either way, any main profile may also carry an optional **First
  Timer** or **Visitor** check. The form is ordered name → member/guest →
  gender → birthdate/age → main profile → optional checks → phone → notes,
  and pads correctly around the on-screen keyboard.
- **Member 360** attendance card on member detail: a rate ring (attended out of
  recorded gatherings), current and longest streak, "missed recently", last
  attended and a recent timeline of present/absent marks. Guests see their
  visit count instead of an attendance rate.
- **Member 360 extras (5.0):** **Call** and **Text** buttons on Member detail
  open the phone's dialer or SMS app pre-filled (the app never calls or texts
  by itself), and **Share summary** shares a short text report of that
  person's attendance (rate over the last 8 and 12 recorded gatherings,
  streaks, last attended).
- **Directory upgrades (5.0):** a **Sort** menu (Name, Profile order, Age,
  Recently attended, Longest absent), the **Filters** sheet with live counts
  (profile, Returning guests, Birthdays this month, No phone, Not in 3 weeks,
  Recently added, Show archived) and the **Everyone / Members / Guests** scope
  row. Search also looks at phone numbers and ignores spaces, dashes and the
  +63 / 0 prefix.
- **Members CSV export & import (5.0):** the **⋮** menu on the Members screen
  has **Export members (CSV)** and **Import members (CSV).**. Export opens a
  small dialog with an **Include removed members** checkbox (on by default)
  and writes `JILN_Members_YYYY-MM-DD.csv` into `Exports/` in the chosen
  folder: one header row and one person per row,
  `Name, Nickname, Phone, Birthdate, Age, Gender, Profile, Second profile,
  Status, Notes, Archived, Removed` (Age is only filled in when there is no
  birthdate; `Removed` holds the date the person was moved to Trash and is
  blank for everyone else; merged-away people are left out, archived people
  are included; removed people are only written when the checkbox is ticked).
  That same file is the import format, so a list written by
  hand or with AI in this shape can be imported as is: headers are matched
  by name in any order, extra columns are ignored, and dates
  (`2000-05-14`, `05/14/2000`), gender (`Male`/`M`), profile (`YA` or
  `Young Adult`) and status (`Member`/`Guest`) are read loosely. Import
  always shows a **preview** first: every row is marked **Add**, **Skip**
  (duplicate, or **Marked removed in file** when the row has a `Removed`
  date) or **Fix** (with the reason), and the confirm button adds only
  the new people. Someone already in the app with the same name and the
  same phone digits or the same birthdate is skipped, never overwritten; a
  row repeated inside the file is added once. A row with no age, gender or
  profile at all still imports as Young Adult (YA) - the same default the
  add-member form uses - and the preview shows the profile it picked.
- **History-safe Trash & past attendance (5.0):** deleting a member moves
  them to **Trash** (Members screen) and keeps their history. Past
  gatherings, past reports and past exports still include removed members,
  badged **Removed** (the Trash date), and archived members, badged
  **Archived**, so old numbers do not change after a delete. On a past
  gathering those rows are view-only and sit in the plain read-only list
  (see Read-only past attendance below); long-press shows the member's
  details and a hint to restore them from Trash; editing needs Restore.
  Today's and future rosters are unchanged. **Remove forever** in Trash is a
  true erase and its confirm dialog says how many attendance records go with
  the person; **Empty trash** totals them for everyone in the bin.
- **Read-only past attendance (5.0):** on by default. Any gathering dated
  before today shows a **Read-only** banner, its member list becomes a
  plain read-only list - no tap-to-mark circles, present members show a
  small check and **Present**, names are muted, long-press still opens
  details - and nothing can be marked by accident (taps, long-press sheet,
  select mode, Mark all, Mark visible, Clear, quick-add, QR check-in and the
  data layer all refuse; today stays editable). **Unlock** in the banner (or
  **⋮** -> **Unlock past attendance…**) opens a sheet of scopes: **This
  gathering**, **This week** (Mon-Sun, the same week the weekly reports
  use), **This month**, or **All past gatherings** (asks to confirm, then
  turns the device lock off until you turn it back on), plus **Cancel**. A
  scoped unlock lasts until you leave the Attendance screen or close the app
  - it re-locks by itself (rotating the phone keeps it) - and the banner
  turns into **Unlocked: This week - locks again when you leave Attendance**
  with a **Lock again** button. The lock is enforced in the data layer too,
  so a scoped unlock also allows QR check-in, bulk marks, clear, walk-ins
  and review notes inside that scope and nowhere else. The global switch
  stays in the Attendance summary **⋮** menu and **Settings -> Attendance**
  (turning it on shows a warning; turning it off asks to confirm).
- **Members multi-select delete (5.0):** long-press a member card (or
  Members **⋮** menu -> **Select members**) to tick several people, with
  **All visible**, a **N selected - Delete** bar, a confirm dialog and an
  **Undo** snackbar that restores them from Trash. Delete only; every moved
  member goes to Trash with history kept.
- **Merge 2.0 (5.0):** when two records look like the same person, pick each
  field from either record before merging; history moves to the kept record,
  phone numbers can be kept as a union, and every merge is recorded so it can
  be undone from the merge audit list.
- Archive/unarchive members without losing their history, and regenerate a
  member's QR code from Member detail when a card is lost.
- **Import old QR** on Member detail (next to Regenerate QR) brings an old
  printed card back to life: scan the old card with the camera or pick an
  image of it, then confirm. A code that belongs to another member is blocked;
  the current QR code keeps working.

### Attendance

- Single scrollable list of members, grouped by profile, with a layout that
  works well with large system fonts.
- One card holds the month and the week: all 4 or 5 week buttons fit in one
  row, each showing its week number and date. Once the list scrolls past it,
  the calendar collapses into a compact bar (tap it to bring it back).
- Summary card with the month's progress and an overflow menu (**Mark all
  present**, **Clear attendance**). Mark all marks only active non-guest
  members; Clear asks first.
- Tap a member card to mark them present (tap again to unmark). A themed
  check badge and highlighted row show who is marked; a note above the list
  explains the mark. Guests carry a **Guest** badge and are left out of the
  member headcount and progress.
- **Attendance 2.0 (new in 5.0):** long-press a row (or tap its status icon)
  for the quick sheet: **Present**, **Not marked** and a short **Note**.
  Attendance is **Present** or **Absent** only - the old Excused status was
  removed and old Excused rows read as Absent. QR check-ins show
  their check-in time. Every marking action (single, bulk, mark all, clear)
  is one step on a multi-level **Undo** stack, so a mis-tap at the door can
  be walked back several actions.
- **Review & finish service** (in the summary card's overflow menu): present
  members, absent, guests present, first-timers and visitors, an anonymous
  **walk-in headcount** stepper, gathering notes, and one-tap **Back up
  now**. The gathering is only summarized, never locked.
- **Select mode** on the member list for group actions: mark the selected
  people present or unmark them; **Mark visible** after a search or filter;
  mark-all still never includes guests unless you select them.
- **Launcher shortcuts:** long-press the app icon for **Take attendance**,
  **Scan QR** and **Add member**. Each opens the app straight on that task
  without breaking the Back stack.
- **Scan QR** is an action chip in the scrolling content (it never covers
  members). It opens Scanner 2.0 for the selected gathering, a continuous
  **door mode** meant to stay open while people come in: a valid card marks
  the member present with a beep/vibration and name banner; rescanning shows
  **Already present** and never unmarks them; a second family member's card
  scanned too soon shows an overlap warning; expired or retired cards are
  reported without marking; archived or unknown cards are reported without
  marking. A live **Checked in (N)** strip lists the newest scans with their
  time and an **Undo last** button; the header has torch, camera switch
  (front camera for a member's own phone) and close, and **New here? Add a
  first-timer or visitor** opens the quick guest form already set to this
  gathering. Camera permission is requested only when scanning is first used.
  The result banner is announced by TalkBack.
- **Read-only past attendance:** a gathering dated before today shows a
  **Read-only past attendance** banner and its rows are a plain read-only
  list while the lock is on (the default; toggle in the summary **?** menu
  or Settings -> Attendance): no tap-to-mark circle, a small check and
  **Present** for present members, muted names, long-press for details.
  **Unlock** offers **This gathering / This week / This month / All past
  gatherings**; a scoped unlock re-locks when you leave Attendance or close
  the app, and **Lock again** ends it at once. Removed and archived members
  appear on past gatherings only, badged **Removed** / **Archived** and
  view-only; long-press shows their history details and how to restore
  them.
- Search, and quick-add for first-timers and visitors. Other gatherings of
  the month are listed as a single scrolling row of chips.

### Export & sheet preview

- The Export tab has a **Sheets | Reports | ID cards** switch.
- **Monthly or weekly export**: choose monthly (all Sundays of a month) or
  weekly (one Sunday picked from the month), then preview and export the
  sheet.
- **Full-screen preview** of the monthly or weekly sheet exactly as it will
  print, shown upright in whatever orientation the phone is in (the sheet
  itself stays a landscape 13 × 8.5 in page): pinch to zoom (around your
  fingers), drag with one finger to pan at any zoom, double-tap to zoom to
  250% / back to fit, or use the **− / % / +** controls in the header. Swipe
  pages at fit zoom; paging pauses while zoomed. The header file name is
  never covered by the sheet, and page arrows are hidden when there is only
  one page. The preview carries **Print** (header) plus **Share** and
  **Export DOCX** (bottom bar).
- The Export screen keeps the selected mode (Monthly or Weekly), month, and
  Sunday after you open and close Preview. **Export DOCX** is disabled with
  an explanation when there are no members to export.
- **Every export previews before saving - one button per export:** each
  export screen has a single primary **Preview & export ...** button (sheets:
  **Preview & export DOCX**; report setup: **Preview & export PDF** / **CSV
  (Excel)** / **XLSX (Excel)**; ID cards: **Preview & export PDF** and
  **Preview & export PNG images**; report packets: **Preview & export
  packet**). It opens the preview for that format and the preview screen's
  own **Export** button is what writes the file; Pulse -> **Export CSV**
  opens a scrollable preview of the aggregate CSV first; a gathering's
  **Preview & export list** opens the list preview with PDF / CSV / XLSX
  chips and an Export button; and ID card PNG images open the swipeable card
  preview described under QR ID cards. No file is written before you see it.
- Export a **DOCX** generated from the church's original
  `JILN_Attendance_Sheet.docx` template: same embedded logo, 13 × 8.5 in
  landscape page, colors, WEEK/ATTENDANCE and PROFILE columns, and NOTES
  footer.
- Weekly sheets show the heading `For the Week of: <date>` and one merged
  **ATTENDANCE** column for the selected Sunday; the file name is
  `JILN_Attendance_<Month>_<Year>_Week_<N>.docx`.
- Only members with at least one attendance mark in the selected period are
  included. A weekly sheet includes every member marked present on that
  Sunday, even members added to the app after that Sunday. **Removed (Trash)
  members** who attended in that period stay on the sheet, so a month
  written before a delete keeps its rows; a removed member with no
  attendance in the period is left off like any non-attendee.
- **Sort rows** on the Export screen picks the order for preview, PDF/print
  and DOCX alike (one sideways-scrolling row of chips): **Profile** (the
  original **M → W → YA → KKB → KIDS → FT → VISIT**, then name), **Name
  A–Z**, **Name Z–A**, **Age (oldest first)** and **Age (youngest first)**
  (members without an age go last, then name), plus on monthly sheets **Most
  attendance** and **Least attendance** (Sundays attended that month, ties
  by name). A weekly sheet has one attendance column, so those two are
  hidden there and the order falls back to Profile.
- **"(removed)" label:** a removed member's name prints with a muted grey
  `(removed)` right after it in the DOCX, the PDF/print output and the
  preview, and the **Show the "(removed)" label** switch turns the mark off
  so removed members read like everyone else. The Export screen also notes
  how many removed members the sheet includes.
- 24 members per page; additional members continue on page 2, 3, … with the
  logo and period line repeated and numbering continuing.
- Wide NAME column (3.54 in), narrow PROFILE check boxes (0.55 in), and a
  centred "For the Month of:" or "For the Week of:" line. Preview, PDF/print
  and DOCX share one column layout so they can never drift apart.
- ✓ in each attended WEEK column and in the member's PROFILE column(s) —
  dual-profile members get both ticks (e.g. YA + FT). Check runs use
  **Segoe UI Symbol** (which contains U+2713) instead of the template's Arial
  so Word never shows a missing-character box.
- Birthdate as `MM/dd/yyyy`; age computed as of the end of the exported
  month. Long names shrink and then **wrap** inside their cell (nothing is
  cut off), the period heading wraps too, and the **phone number is centred
  in its column** in the preview, PDF/print and DOCX, matching birthdate and
  age.

### QR ID cards & stickers

- In the Export tab's **ID cards** section, print per-member QR codes for
  active members with a Letter-page preview (pinch zoom, page swipe),
  **Export PDF**, share, and print — saved to `Exports/` as
  `JILN_QR_ID_Cards_<date>.pdf`, `JILN_QR_ID_Cards_Compact_<date>.pdf` or
  `JILN_QR_Stickers_<date>.pdf`.
- **Only working QR codes print:** a member whose stored token is missing,
  expired or malformed gets no card (the app never invents a code it does
  not know). The PDF and PNG previews say how many of the selected members
  were skipped and name them, and the saved-file caption repeats the count,
  so a short export never looks complete.
- **Layouts** are full-width radio cards, each with a small shape icon, the
  name, and its size and cards per page:
  - **ID cards** — 3.5 × 2.25 in, **8 per page**: navy/gold band with the
    location name, member name, profile check(s) and QR.
  - **Compact ID cards** — 2.6 × 1 in, **30 per page**: the ID-card style in
    a smaller card, with the location name above the member name, profile
    pill on the left and QR on the right.
  - **Stickers** — 2.625 × 1 in, **30 per page**: QR + name + profile
    check(s).
  If the list ever grows to five or more layouts, a **Layout** row opening a
  bottom sheet replaces the stack.
- Cut guides: every layout leaves a scissor gap between neighbouring cards
  (12 pt between wallet cards, 9 × 6 pt on the compact and sticker grids) so
  the cards are easier to cut after printing.
- **Who to print**: one card with **Profile** (opens a bottom sheet listing
  All profiles plus each profile with its active-member count; the selected
  member count updates immediately when the profile changes) and **Choose
  members** (search, checkboxes, **Select all**, **Clear** and a selected
  count) limiting the preview, PDF, PNG images, print and share to the chosen
  people. Choices survive searching or switching profile.
- **Lost a card?** is a collapsed row that expands to the full note; the
  intro reads "Members scan their card at the door. Anyone without one can be
  marked by hand."
- The order on the screen is: intro, Layout, Who to print, Lost a card?,
  Saving to, then **Preview & export PNG images** — with **Preview & export
  PDF** pinned above the bottom navigation beneath a short summary (e.g. "2
  members, 1 page"). Both open a preview first and the preview's own **Export**
  button saves; nothing scrolls underneath the pinned button.
- **Preview & export PNG images** opens a **swipeable card preview first** - one
  page per member card in the chosen layout ("Card N of M - <name>"), swipe
  left/right to see every card before anything is saved - and the footer
  button **Export N PNG images** saves one image per selected member (same
  card or sticker layout as the PDF, 300 DPI) into
  `Exports/JILN_QR_ID_Cards_<date>/` or `Exports/JILN_QR_Stickers_<date>/`,
  named `01_<Member_Name>.png`, `02_...` in alphabetical order.
- **Make ID card** on a member's page opens ID cards with only that member
  selected.
- The QR encodes only `JILN1:<random token>` — never a name, phone, or
  database id. Regenerating a member's QR (Member detail) invalidates all
  previously printed cards for that member; **Import old QR** saves an old
  card's token back for that member when the backup is lost but the card
  still exists.

### Reports

- The Export tab's **Reports** section groups the read-only reports into
  **Attendance**, **People** and **Care & data**, with **Report packets** and
  **Pulse** shortcuts at the top:
  - **Monthly Attendance Summary** — KPI tiles, a Sunday-by-Sunday table
    (present / absent / first-timers / visitors / rate), per-profile
    breakdown and a present-per-Sunday chart.
  - **Sunday Service Report** — totals and rate for one Sunday, profile
    breakdown, first-timers & visitors present, and an absentee list with
    last-attended dates.
  - **Attendance Trends** — last 6 or 12 months: average per Sunday, unique
    attendees, rate, best/lowest months and a trend chart.
  - **Overall Attendance Report** — weekly, monthly, yearly, custom range, or
    a **relative period** (This month, Last month, This year) that always
    follows today's date. Filters for gathering types (multi-select bottom
    sheet, including "All types") and guests; period, location, gathering-type
    and by-type tables plus a chart.
  - **Member Roster / Directory** (People) — by profile (or one profile,
    chosen from a bottom sheet), with age, gender, phone and status; archived
    members optional.
  - **Follow-up / Absentee Report** (People) — active members absent for at
    least 2–5 recorded Sundays in a row, with phone numbers (Sundays with no
    attendance recorded are skipped, not counted as absences).
  - **Gathering & Service Summary** (Attendance) — every gathering in the
    month with its type, time, present, guests, walk-ins, first-timers, rate
    and notes; optionally filtered to chosen gathering types.
  - **Annual Yearbook / Year in Review** (Attendance) — a chosen year's
    monthly totals, growth, profile mix, top months and retention story.
  - **First-Timer & Retention Report** (People) — first-visit cohorts by
    month: first visits, returned within 30 days, 2+ visits, now members,
    plus first-timers still awaiting a welcome visit.
  - **Member Attendance Summary** (People) — each person's attended /
    possible / rate / streak / last attended over 3, 6 or 12 months,
    filterable by profile, with guests optionally included.
  - **Birthday & Milestone Calendar** (People) — that month's birthdays and
    joining anniversaries.
  - **Care & Follow-up Status** (Care & data) — open, snoozed and done
    follow-up tasks, the contact log summary and the oldest open tasks.
  - **Data Quality Report** (Care & data) — missing phone or birthdate,
    likely duplicates, guests with 3+ visits and active members without a QR.
- **Report packets** — several reports in one paginated PDF: a cover page
  (recipe, period, location, generated time, optional prepared-by, notes and
  goal progress), a contents page with page numbers, then each report in its
  usual layout with a small packet footer. Three recipes: **Monday Shepherd
  Packet**, **Monthly Board Packet** and **Quarterly Review**. **Preview &
  export packet** opens a full-screen preview of every page before anything is
  saved: swipe, tap a page number in the strip, use the **Cover** / **Contents**
  / numbered-report chips, or open the **All pages** grid of labelled
  thumbnails; pages keep their own sizes (A4 portrait cover and contents,
  landscape reports). **Export PDF** in the preview saves to
  `Exports/Packets/JILN_Packet_*.pdf` and the caption shows the saved file
  name; the packet can be shared (preview first) from the preview's header; a
  weekly in-app nudge on Home after the service day offers **Preview & export**
  for the recipe used last (nothing runs in the background).
- **Accuracy rules**:
  - Counts and averages include only gatherings with attendance recorded
    ("Gatherings" and the average ignore a gathering nobody was marked at).
    **Walk-ins** follow the same rule: they are summed only from gatherings
    that have attendance recorded, so the Walk-ins tile can never be above a
    zero Total attendance.
  - Attendance rates round the same way everywhere (half-up): Pulse, Member
    360 and every report show the same whole percentage (2 of 3 is 67%
    everywhere).
  - The Overall Attendance Report lists its period buckets in date order
    (by date, not by label), and the YEARLY range labels its rows as months.
  - **Average per Sunday** divides by Sundays that actually have member
    marks; Sundays with only guest marks are called out in a footnote
    instead of diluting the average. The Trends **Avg / Sunday** uses the
    same rule, so a guest-only month shows "—" and has no bar.
  - The Data Quality Report keys each finding to the **person's record (or
    the group)**, not to the name: two different people with the same name
    stay two findings, **Entries needing review** counts people/groups, and
    the **Findings** tile adds up to the **Found** column.
  - The Birthday & Milestone Calendar's **In the next 7 days** counts from
    today forward across every month, even when you open a past or future
    month; leap-day birthdays (Feb 29) are aged correctly in non-leap years.
  - Past-period reports that include removed members (and removed guests in
    the totals) add a footnote with the counts, so the numbers explain
    themselves, and the Overall Attendance Report adds a **Removed
    members** note to "What the numbers mean".
  - Averages divide by the days where at least one member was marked (a day
    with only guest marks does not count); "Sundays covered" counts Sundays
    with any attendance recorded; attendance rates use members active on the
    relevant date. "Active" means created on or before that date *or*
    already having an attendance record then, so a restored member whose
    attendance predates their `createdAt` counts from their first attended
    Sunday. A member archived before a date never counts for it, and a
    member removed (Trash) counts only for the days before they were
    removed.
  - Monthly Summary: future Sundays show **Upcoming**, past unrecorded
    Sundays show **No record** — with no absences, rates or chart bars.
  - Follow-up: with fewer recorded Sundays than the threshold it shows
    **"Not enough records yet (1 of 3)"** using the real numbers and flags
    nobody.
  - Trends: no chart bars for months where no member was marked; **Best**
    and **Lowest** show "—" until two months have records.
  - The **Member Roster / Directory** lists active (and, when asked,
    archived) people only — someone moved to Trash is left off the roster,
    while past attendance totals keep the marks they had.
  - Dual checks: FT/VISIT figures count a member carrying that check as
    primary **or** secondary, while age-band breakdowns use the primary
    profile — so guest rows can overlap age rows (noted in the reports).
- **Tables** (preview, print and PDF):
  - Columns are sized to fit both headers and values (e.g. Attendance in
    Trends is never cut to "Attenda…").
  - Text never ends in "…": long text wraps and the row grows instead.
  - A table too wide for portrait switches the whole report to **A4
    landscape** (preview, print job and PDF follow), rather than shrinking
    the text.
  - Table headers repeat on every page and a row is never split across pages.
- **Presets** are offered on the report pages that have filters worth
  reusing: Overall Attendance Report, Member Roster,
  Follow-up / Absentee, Member Attendance Summary and Gathering & Service
  Summary. Save the period and filters as a named preset, then load,
  rename, duplicate or delete it. Single-period reports (Monthly Attendance
  Summary, Sunday Service Report, Trends, First-Timer & Retention, Care
  Status, Birthday Calendar, Data Quality, Annual Yearbook) show no preset
  card: there is nothing to remember beyond the month or year, and each
  page already remembers its filters between visits. A preset saved
  earlier for a report that no longer shows presets stays stored but is
  not listed. Earlier presets keep working as Overall Attendance
  Report presets. Relative periods make a saved preset stay current;
  custom start/end dates apply only to a custom range. Report pages also remember their **filters**
  between visits (profile, archived, threshold, months, format,
  explanations…), but dates always re-open on the **current period**.
- **Setup page** — rare options sit under **More options**; a live one-line
  summary says what the report covers (e.g. "Last 6 months ending March
  2026 · All profiles · members only"), and a custom range whose end is
  before its start is flagged before Preview/Export can run.
- **File name** is shown once on each setup page — above the pinned **Preview
  & export** button — never repeated in the settings cards.
- Export as **PDF** (built with Android's built-in renderer — what you see
  in preview is what prints), **CSV** (UTF-8 with BOM, opens cleanly in
  Excel; the title line is written as one quoted cell, so a subtitle like
  "Sunday, January 3, 2027" never splits across columns) or **XLSX** (a
  real Excel workbook: a Summary sheet plus one sheet per table, written by
  a built-in OOXML writer with no extra library), saved as
  `JILN_Report_*.pdf/csv/xlsx` in the same `Exports/` folder. Reports can
  also be **shared** (system share sheet) or **printed** directly from the
  preview.
- The setup is kept: pressing Back from a preview returns to the exact same
  setup (month, Sunday, options, format) on every report screen. The single
  **Preview & export** button stays pinned at the bottom without covering
  content; the preview's own button saves the file and shows its name.
- **"What the numbers mean"** explains every total and column in plain
  language. It is a scrollable popup on the preview (reachable to its last
  line at any text size) and, when "Include explanations in PDF" is on, a
  final page of the PDF. Definitions are not repeated between sections;
  Overall defines "Unique people" (merging "Unique"), drops a separate
  "Period" definition, and speaks of "Guests" and "times someone was marked
  present".

### Appearance & accessibility

- **Theme:** Light, Dark, or Follow system (Settings → Appearance).
- **App text size:** System / Large / Largest, layered on top of the phone's
  own font-size setting (combined scale capped at 2.0×).
- **UI size:** Compact / Standard / Large — grows spacing and controls
  without changing text size.
- **Accent color:** eight themes for buttons and highlights — **Navy &
  Gold** (default), **Royal Blue**, **Forest Green**, **Burgundy**, **Black
  & White**, **Teal**, **Purple**, **Rose** (printed sheets are unchanged).
  Every accent has contrast-checked colours in light and dark themes.
- **Bottom bar labels:** Auto (default) shrinks labels like "Attendance" to
  fit on one line at large font scales instead of wrapping/clipping;
  Always, or Icons only, are also available.
- A live preview at the top of the Appearance screen shows the current
  theme, accent, text and UI size, separated from the scrolling options
  below; one-tap reset included.
- The app shell keeps transitions restrained: screen push/pop and tab
  cross-fades, animated progress and selection states, and a brand-navy
  loading backdrop so dark-theme start-up never flashes pale blue.
- **Scroll position kept** 
—
 pressing Back from any preview (ID cards **Preview cards**,
  the sheet preview, a report preview, member detail, Settings pages) or
  switching bottom tabs returns to where the screen was scrolled and keeps
  the Members search, Everyone/Members/Guests scope, profile and quick
  filters and the archived switch as you left them. The Sheets section
  restores its full content immediately, so
  its scroll lands in the same place.

### Backup & restore

- Choose any folder on the device with the Android system folder picker —
  no storage permission is ever requested. Choosing (or changing) a folder
  turns auto-backup on.
- Inside it, the app keeps two subfolders:
  `Backups/` for JSON backups
  (`JILN_Backup_YYYY-MM-DD_HHmmss.json`) and `Exports/` for exported sheets
  (`JILN_Attendance_<Month>_<Year>.docx` for monthly and
  `JILN_Attendance_<Month>_<Year>_Week_<N>.docx` for weekly).
- **Auto-backup frequency** is configurable in Settings:
  **Every change** (a few seconds after any edit, and when you leave the app),
  **Daily** (first open of each day), or **Weekly** (after 7 days).
- **Retention** keeps the newest **3, 5, 10, or 20** backups (**5** by
  default) **plus the newest backup of each day for the last 14 days**, and
  deletes older ones automatically (exports are never deleted).
- **Back up now** always writes immediately, whatever the schedule.
- **Backups & restore** (Settings → Backup → *Backups & restore*) is its own
  page holding:
  - **Restore from a backup file** — asks for confirmation first (showing
    the backup's location, saved date, members and attendance records),
    saves a **safety backup** of current data before replacing anything, and
    never deletes the backup file being restored. A password-protected file
    asks for its password; a wrong password or an invalid file changes
    nothing.
  - **Recent backups** — the folder's backups, newest first, restorable in
    one tap (with the same confirmation and safety backup); backups written
    by older versions are listed too.
  - **Share latest backup** — sends the newest backup file through the
    phone's share menu.
  - **Password protection** — optional password that encrypts new backups
    (PBKDF2-HMAC-SHA256 key derivation, AES-256-GCM). There is a warning that
    a forgotten password cannot be recovered. Older plain-text backups still
    restore, and encrypted backups prompt for the password when restoring.
    The card shows when a password is set ("Password is set", with a **Set**
    badge). When changing the password the dialog explains that backups
    created before the change still need the old password to restore.
  - **Password carry-over on restore** — after a successful restore of a
    password-protected backup, if this phone had no backup password yet, the
    password just entered is saved and used for all new backups, including
    automatic ones, and a notice says "Backup password kept. New backups on
    this phone will use the same password." with **OK** and **Change
    password**. If this phone already has a password it is kept, even when the
    restored file used a different one. Restoring an unencrypted backup never
    removes a saved password. A wrong password, a cancelled restore or a
    failed restore changes neither the saved password nor any data.
  - The saved password is protected with the **Android Keystore**
    (AES-256-GCM key that never leaves it); it is never stored or logged as
    plain text and is never written into any backup file. A plain-text
    password left by an older version is upgraded to the protected form
    automatically on the next launch.
- Each backup also stores your **appearance and backup settings** (theme,
  accent, text size, UI size, tab labels, auto-backup on/off and frequency,
  keep-count) in an optional `settings` block; restoring applies them. The
  chosen folder itself is not stored (Android folder permission is
  device-specific), and older app versions simply ignore the block.
- Member entries also carry the optional **second profile check** and the
  member's **QR token**, so printed cards keep working after a restore.
  Backups made before QR existed restore cleanly: tokens are issued and
  birthdate profiles derived during restore (v1 backup files are converted
  on restore; the current format is v2).

### Privacy

- **100% offline:** the only live permissions declared are `CAMERA`
  (requested at runtime, only when QR scanning is used), `USE_BIOMETRIC` and
  `USE_FINGERPRINT` (only for App lock's fingerprint unlock) — no `INTERNET`
  permission (stripped at manifest merge), no accounts, no ads, no analytics.
  Barcode scanning runs on-device with a bundled model; nothing is uploaded.
- Backup files are JSON. Without a password they are plain text — keep the
  chosen backup folder somewhere safe (for example, copy it to a computer or
  your own cloud drive). With **Password protection** on, new backups are
  encrypted with AES-256-GCM and can only be opened with that password. The
  password saved on the phone itself is kept in a Keystore-protected
  (Android Keystore, AES-256-GCM) envelope, never as plain text, and is
  never included in a backup file.

- **App lock (5.0):** Settings -> Security & privacy -> App lock asks for a
  4-8 digit PIN when the app opens (immediately, after 1 minute, after 5
  minutes, or only on cold start). There is no lockout: your PIN, your
  phone's own screen lock (fingerprint or pattern, via the system
  BiometricPrompt) and a one-time recovery code all unlock the app. Only
  salted PBKDF2 hashes are stored (wrapped by the Android Keystore), never
  the PIN itself.
- **Privacy mode (5.0):** masks phone numbers and notes on Member detail
  until you tap Show contact. **Block screenshots** keeps the app out of
  screenshots and the recent-apps view.
- **Backup password UX (5.0):** the set-password dialog shows a live strength
  label and can suggest a strong four-word passphrase made on the phone.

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
│             JSON backup/restore (v1 + v2) with optional password
│             encryption (BackupCrypto), backup scheduling and checksum,
│             follow-up tasks and contact log, report presets and remembered
│             report filters, Pulse insights and goals engines, search and
│             help, care rules, accent palette, localization and demo data,
│             setup rules, version vectors and duplicate detection
├── export/   Sheet layout constants, row building, DOCX writer
│             (injects data into the bundled template), text fitting for
│             sheet cells, QR card/sticker PDF renderer (wallet, compact
│             30-per-page, stickers), PNG image writer, Pulse share card
│             builder and Canvas PNG renderer
├── report/   Report models, builders (per-report and overall, including
│             relative periods and the seven insight report kinds), KPI grid,
│             glossary, table layout fitting, painter (wrapping tables,
│             landscape switch), PDF + CSV writers, XLSX workbook writer
│             (OOXML via ZipOutputStream), report packets (cover, contents,
│             page spans), public-copy redaction (hides personal columns)
└── ui/       Compose screens: setup, home, members, attendance (+ QR
              scanner), export + preview, QR cards, reports (+ glossary
              dialog, report packets), Pulse insights (+ share card preview
              dialog), care queue, search, help, manage (types), appearance,
              settings, backups, theme, shared preview scaffold (single-page
              and paged) and component kit
app/src/main/assets/   JILN_Attendance_Sheet.docx template + embedded logo
app/src/test/          Unit tests (see below)
app/src/androidTest/   Compose UI + rendering checks on a device/emulator
```

## Tests

`app/src/test` has **480 unit tests in 53 classes** covering Sunday/week
mapping, age calculation, profile suggestions, profile derivation at every
age-band boundary, QR token format/payload/uniqueness and restore-time token
issuing, dual-check sheet ticking, QR selection/layout geometry and page
counts, PNG image file naming, sheet ordering and monthly/weekly member
filtering, weekly and monthly DOCX generation (multi-page continuation, XML
well-formedness, the symbol-font check runs, long-name wrapping), the backup
schedule rules, backup retention (newest N plus newest per day for 14 days),
backup encryption (round trip, wrong password, legacy plain backups), the
Keystore-protected secret envelope (and that no backup file carries a
password),
appearance scale and fitted tab-label maths, accent contrast in light and
dark themes, report building (monthly/sunday/roster/trends/follow-up,
recorded-gathering averages, "Upcoming"/"No record", "Not enough records
yet", Trends "—" for best/lowest), overall report periods (weekly, monthly,
yearly, custom, relative this/last month and this year) and presets, report
headers and file names, report table layout fitting (wrapping rows,
landscape switch, repeated headers), report glossary and KPI grid sizing,
glossary dialog sizing, the preview zoom/pan maths and the multi-page preview
navigation (page shortcuts, the active section, page labels), the backup JSON codec,
setup rules (one location per phone, name trimming, Start-button rule,
empty backups skipped), remembered report filters, initials with
generational suffixes, ID-card member selection and layout geometry, the ID
card's location label and the QR check-in decision logic, plus the 5.0
engines (care rules, Home command-center model, member attendance metrics and
streaks, ranked search, data-integrity checks, backup checksum round trip) and
a manifest privacy guard that fails if `INTERNET` or
`ACCESS_NETWORK_STATE` is ever declared, and that no notification, boot or
other unexpected permission appears.

The Pulse and reporting suites add the Pulse engine (rate bases, windows, deltas, segments,
cohorts, profile mix, goals), the seven insight report kinds (legacy inputs,
CSV/XLSX for every kind, glossary wording), report presets (kind + audience
round trip, old rows), the setup summary and validation helpers, report
packets (recipes, contents rows, page spans), the XLSX workbook writer, and
share cards / public copies (aggregate-only default, names only when allowed,
no phone or birthdate on a card; public-copy redaction removes phone, age,
birthday and notes from every output). (The Public copy switch is
gated to the reports that actually carry personal columns: numbers-only
reports never offer it.)

Further suites add the accent palette (custom seed derivation and 4.5:1
contrast for every light/dark pair), the demo data tags (DEMO removal never
touches real rows), localization groundwork (known language tags, English
available now), What's new, diagnostics (counts only, no names/phones/tokens),
the report-preset gating rules (which reports show a preset card), the
report share-card removal guard (no report screen calls the share-card
dialog), the Pulse share-card layout plan, and a manifest check confirming
only camera, biometrics and fingerprint are declared.

The 5.0 history-safe suites add the **read-only past-attendance lock and its
scoped unlocks** (`PastAttendanceTest`: gathering / week (Mon-Sun) / month /
all boundaries, that a scoped unlock never reaches outside its range or into
today, and the re-lock rules), **members CSV export and import**
(`MemberCsvTest`: round trip, header matching, loose dates and gender,
duplicate rules, the preview plan and profile handling), **member list
scopes, filters and sorting** (`MemberListFiltersTest`), and the sheet
extras (`AttendanceSheetTest`: all seven row orders, removed members kept on
monthly and weekly sheets, the grey `(removed)` mark in the DOCX and the
show/hide switch), plus report fixes for rounding, period ordering, walk-ins,
the Data Quality findings total and the birthday window.

The app has no on-device reminders or home-screen widget, so the manifest
declares no notification or boot permissions.

`app/src/androidTest` adds Compose UI and render checks for setup flow and
insets, report and sheet page rendering (long names, three-digit counts,
multi-page tables, landscape fallback), the glossary dialog scrolling to its
last line at large text, location persistence and backup restore round trips.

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
- Developed by notXciting.
