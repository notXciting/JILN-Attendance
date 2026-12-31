package ph.jiln.attendance.data

import java.time.LocalDate
import java.util.Locale

/** What a global search hit points at. */
enum class SearchCategory(val label: String) {
    MEMBER("Members"),
    GATHERING("Gatherings"),
    REPORT("Reports"),
    SETTING("Settings"),
    HELP("Help")
}

/**
 * One ranked search hit. [actionKey] is a stable, UI-level navigation key
 * ("member:<uuid>", "gathering:<uuid>", "report:<kind>", "settings:<page>",
 * "help:<topic>") that screens map to routes.
 */
data class SearchResult(
    val id: String,
    val category: SearchCategory,
    val title: String,
    val subtitle: String,
    val score: Int,
    val actionKey: String
)

data class HelpTopic(
    val id: String,
    val title: String,
    val summary: String,
    val body: String,
    val keywords: String = ""
)

/** Findable static entries: settings pages and report kinds. */
data class CatalogEntry(
    val id: String,
    val category: SearchCategory,
    val title: String,
    val subtitle: String,
    val actionKey: String,
    val keywords: String = ""
)

/** Built-in help content (English for 5.x; text is ready for later extraction). */
object HelpTopics {
    val all: List<HelpTopic> = listOf(
        HelpTopic(
            id = "mark-attendance", title = "Taking attendance",
            summary = "Mark who is present on a Sunday or any gathering.",
            body = "Open Attendance, pick the Sunday, then tap each person to mark them present. " +
                "Tap again to undo before leaving the page. Use Mark all present when almost everyone is there, " +
                "then tap the few who are absent. A Sunday only counts as recorded once at least one person is marked.",
            keywords = "present absent roll call sunday mark"
        ),
        HelpTopic(
            id = "qr-cards", title = "Printing QR ID cards",
            summary = "Make printable ID cards and stickers with a personal QR code.",
            body = "Open Export, choose QR ID Cards, pick the members and a card layout, then preview and export. " +
                "Each member's QR code is permanent — printing again keeps the same code unless you explicitly regenerate it.",
            keywords = "qr id card sticker print badge"
        ),
        HelpTopic(
            id = "qr-scan", title = "Scanning QR codes at the door",
            summary = "Use the phone camera to check people in by their QR card.",
            body = "On the Attendance page tap the scan button for the gathering. Hold the member's QR code inside the frame. " +
                "A green result marks the person present instantly; duplicate scans of the same code are ignored. " +
                "If the code is unknown, the app says so instead of guessing.",
            keywords = "camera scan qr door check-in check in"
        ),
        HelpTopic(
            id = "backups", title = "Backups and restore",
            summary = "Keep a copy of the church records outside the phone.",
            body = "Choose a backup folder in Settings so automatic backups can run. " +
                "Backups are human-readable JSON files in the Backups folder. " +
                "Restore from the Backups page and the app replaces its records after taking a safety copy first.",
            keywords = "backup restore folder export json safety copy"
        ),
        HelpTopic(
            id = "backup-password", title = "Protecting a backup with a password",
            summary = "Encrypt backups with AES-256 so only someone with the password can read them.",
            body = "In Backups you can set a backup password. New backups are encrypted and display a JILNENC1 marker. " +
                "The password is stored on this phone protected by the Android Keystore. " +
                "Without the password an encrypted backup cannot be recovered — write it down somewhere safe.",
            keywords = "password encrypt encryption aes secure locked"
        ),
        HelpTopic(
            id = "guests", title = "Guests and first-timers",
            summary = "Record visitors without adding them to the member count.",
            body = "Add a guest from Attendance using the guest quick-add. Guests have status Guest and do not " +
                "affect member attendance totals. When a guest keeps coming back, promote them to member from their profile.",
            keywords = "guest visitor first timer ft visit"
        ),
        HelpTopic(
            id = "profiles", title = "Profile categories",
            summary = "Men, Women, Young Adult, Young People, Children — plus optional First Timer and Visitor.",
            body = "A person's main profile comes from their age band (and gender for 36 and above). " +
                "First Timer and Visitor are optional checks that ride beside the main profile. " +
                "Changing a birthdate moves the person to the right band automatically.",
            keywords = "profile age band men women youth kids category"
        ),
        HelpTopic(
            id = "reports", title = "Reports explained",
            summary = "Monthly Summary, Sunday Service, Roster, Trends, Follow-up and Overall.",
            body = "Every report opens with filters first, then a preview you can scroll and zoom before exporting. " +
                "Export as PDF for printing, DOCX to edit, or CSV for spreadsheets. " +
                "Saved presets remember your filters.",
            keywords = "report pdf docx csv monthly trends roster follow up"
        ),
        HelpTopic(
            id = "duplicates", title = "Combining duplicate members",
            summary = "Merge two records for the same person without losing attendance history.",
            body = "If a member was added twice, open Members and choose Combine duplicates. " +
                "Pick the record to keep; the other record's attendance marks move to the kept member and the old record becomes an alias.",
            keywords = "duplicate merge combine same person alias"
        ),
        HelpTopic(
            id = "sheets", title = "Importing members from a sheet",
            summary = "Add many members at once by pasting or importing a spreadsheet.",
            body = "Members → Import lets you paste rows from a spreadsheet. " +
                "The importer previews each row, skips blank lines, and flags possible duplicates before anything is saved.",
            keywords = "import excel spreadsheet bulk paste csv sheet"
        ),
        HelpTopic(
            id = "storage", title = "Where files are saved",
            summary = "Backups and exports go to the folder you choose.",
            body = "The app never uploads anything. Backups live in the Backups subfolder of the folder you chose in Settings, " +
                "and exports in Exports. Nothing is sent over the internet; the app has no internet permission.",
            keywords = "storage folder offline privacy internet file"
        ),
        HelpTopic(
            id = "reminders", title = "Reminders on this phone",
            summary = "Optional local reminders for service day, birthdays, backups and the weekly packet.",
            body = "Settings → Reminders & notifications. Every switch is off by default. " +
                "Turn on what you want; your phone then asks once to allow notifications. " +
                "Reminders are made on this phone only — there is no server, no account and the app has no internet permission. " +
                "Pick a reminder time, and use Send a test reminder to check that notifications really show.",
            keywords = "notification reminders service birthday backup packet alarm alert"
        ),
        HelpTopic(
            id = "widget", title = "Home screen widget",
            summary = "See this service's count and the next gathering without opening the app.",
            body = "Touch and hold an empty spot on your home screen, tap Widgets, find JILN Attendance and place This service. " +
                "It shows this service's present count, the rate and the next gathering. " +
                "Tap the widget to open Attendance. It reads only the copy kept on this phone and never uses the internet.",
            keywords = "widget home screen count sunday next gathering"
        ),
        HelpTopic(
            id = "demo", title = "Sample data (DEMO)",
            summary = "Try the app with clearly marked DEMO members and services.",
            body = "On first-run setup tap Explore with sample data to see the app filled in. " +
                "Every sample person, service and the demo location are tagged DEMO. " +
                "Remove them in one tap from the banner at the top of Home or from Settings → Sample data & language. " +
                "Removing DEMO data never touches the church's real records.",
            keywords = "demo sample data trial try onboarding explore"
        ),
        HelpTopic(
            id = "appearance", title = "Wallpaper colors and custom accent",
            summary = "Use Material You on Android 12+, or pick your own accent color.",
            body = "Appearance → Material You uses colors from your wallpaper on Android 12 and newer. " +
                "Appearance → Custom accent lets you pick any color from the swatches; text and buttons are adjusted automatically " +
                "so they stay readable. Reset appearance puts the hand-tuned theme back. Exports and printed sheets never change.",
            keywords = "material you dynamic color accent custom theme wallpaper contrast"
        ),
        HelpTopic(
            id = "diagnostics", title = "Exporting diagnostics",
            summary = "A redacted report you can share by hand when asking for help.",
            body = "Settings → Diagnostics → Export diagnostics makes a small ZIP with the app version, device model, " +
                "record counts, last backup details and recent local errors. " +
                "It never includes member names, phone numbers, notes or QR tokens. Nothing is uploaded — you choose whether to share it.",
            keywords = "diagnostics support help bug report zip error log"
        ),
        HelpTopic(
            id = "language", title = "Language",
            summary = "English only for now, with the app ready for translations later.",
            body = "Settings → Sample data & language shows the display language. English is the only language available in this version. " +
                "The app is already prepared for translations, so more languages can be added later without changing any layout. " +
                "Member names, backups and exported files are never translated.",
            keywords = "language english filipino translation locale"
        )
    )

    fun byId(id: String): HelpTopic? = all.firstOrNull { it.id == id }
}

object SearchCatalog {

    val settings: List<CatalogEntry> = listOf(
        CatalogEntry(
            id = "appearance", category = SearchCategory.SETTING, title = "Appearance",
            subtitle = "Theme, accent color, text size, UI size and tab labels.",
            actionKey = "settings:appearance", keywords = "dark light mode theme color accent font text size"
        ),
        CatalogEntry(
            id = "backups", category = SearchCategory.SETTING, title = "Backups",
            subtitle = "Backup folder, automatic backups, restore and password.",
            actionKey = "settings:backups", keywords = "backup restore folder auto password export file"
        ),
        CatalogEntry(
            id = "gatherings", category = SearchCategory.SETTING, title = "Gatherings",
            subtitle = "Extra services and events beyond Sunday.",
            actionKey = "settings:gatherings", keywords = "gathering service event prayer meeting tithers"
        ),
        CatalogEntry(
            id = "gathering-types", category = SearchCategory.SETTING, title = "Gathering types",
            subtitle = "Rename or add gathering types.",
            actionKey = "settings:gathering-types", keywords = "type sunday service prayer meeting rename"
        ),
        CatalogEntry(
            id = "help", category = SearchCategory.HELP, title = "Help",
            subtitle = "How-to guides for every part of the app.",
            actionKey = "help", keywords = "help guide faq manual how to"
        )
    )

    fun reports(kinds: List<ReportKindEntry>): List<CatalogEntry> = kinds.map { kind ->
        CatalogEntry(
            id = "report-${kind.name.lowercase(Locale.US)}",
            category = SearchCategory.REPORT,
            title = kind.title,
            subtitle = kind.description,
            actionKey = "report:${kind.name}",
            keywords = "report ${kind.title} ${kind.description}"
        )
    }

    /** Minimal view of a report kind so this file stays independent of the report package. */
    data class ReportKindEntry(val name: String, val title: String, val description: String)
}

/**
 * Global search over members, gatherings, reports, settings and help. Pure
 * JVM so ranking is unit-tested. Results are ordered by score (higher first),
 * then category, then title.
 */
object SearchEngine {

    fun search(
        query: String,
        members: List<Person>,
        gatherings: List<Gathering>,
        reports: List<SearchCatalog.ReportKindEntry> = emptyList(),
        helpTopics: List<HelpTopic> = HelpTopics.all,
        limit: Int = 30,
        /** Privacy mode: mask the phone number shown in a member result. */
        maskPhones: Boolean = false
    ): List<SearchResult> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val digits = query.filter { it.isDigit() }
        val results = mutableListOf<SearchResult>()

        for (person in members) {
            if (person.deletedAt != null || person.mergedIntoUuid != null) continue
            val profileText = person.allProfileEnums.joinToString(" ") { "${it.code} ${it.title}" }
            var score = scorePrimary(q, person.name)
            if (digits.isNotEmpty() && digits.length >= 2) {
                val phoneDigits = person.phone.filter { it.isDigit() }
                if (phoneDigits.isNotEmpty()) {
                    score = maxOf(
                        score,
                        when {
                            phoneDigits == digits -> 95
                            phoneDigits.startsWith(digits) -> 80
                            phoneDigits.contains(digits) -> 65
                            else -> 0
                        }
                    )
                }
            }
            score = maxOf(score, scoreSecondary(q, profileText))
            if (score <= 0) continue
            val status = if (person.isGuest) "Guest" else "Member"
            results += SearchResult(
                id = "member:${person.uuid}",
                category = SearchCategory.MEMBER,
                title = person.name,
                subtitle = listOfNotNull(
                    person.profileDisplayCode.takeIf { it.isNotBlank() },
                    person.phone.takeIf { it.isNotBlank() }
                        ?.let { if (maskPhones) PrivacyMask.phone(it) else it },
                    if (person.isArchived) "Archived $status" else status
                ).joinToString(" · "),
                score = score,
                actionKey = "member:${person.uuid}"
            )
        }

        for (g in gatherings) {
            if (g.deletedAt != null) continue
            val date = LocalDate.ofEpochDay(g.dateEpochDay)
            val dateText = DateUtils.formatDisplay(date)
            var score = scorePrimary(q, g.title)
            val dateCompact = "${date.year} ${date.month.name} ${date.dayOfMonth} ${date}"
            score = maxOf(score, scoreSecondary(q, "$dateText $dateCompact"))
            if (score <= 0) continue
            results += SearchResult(
                id = "gathering:${g.uuid}",
                category = SearchCategory.GATHERING,
                title = g.title,
                subtitle = dateText,
                score = score,
                actionKey = "gathering:${g.uuid}"
            )
        }

        val staticEntries = buildList {
            addAll(SearchCatalog.settings)
            addAll(SearchCatalog.reports(reports))
            addAll(helpTopics.map { topic ->
                CatalogEntry(
                    id = "help-${topic.id}",
                    category = SearchCategory.HELP,
                    title = topic.title,
                    subtitle = topic.summary,
                    actionKey = "help:${topic.id}",
                    keywords = "${topic.keywords} ${topic.summary} ${topic.body}"
                )
            })
        }
        for (entry in staticEntries) {
            val score = maxOf(
                scorePrimary(q, entry.title),
                scoreSecondary(q, entry.subtitle),
                scoreSecondary(q, entry.keywords)
            )
            if (score <= 0) continue
            results += SearchResult(
                id = entry.id,
                category = entry.category,
                title = entry.title,
                subtitle = entry.subtitle,
                score = score,
                actionKey = entry.actionKey
            )
        }

        return results
            .sortedWith(
                compareByDescending<SearchResult> { it.score }
                    .thenBy { it.category.ordinal }
                    .thenBy { it.title.lowercase(Locale.US) }
                    .thenBy { it.id }
            )
            .take(limit)
    }

    /** Normalizes case and collapses whitespace. */
    fun normalize(text: String): String =
        text.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    /**
     * Score against a primary name/title. Exact beats prefix beats initials
     * beats word-prefix beats substring beats ordered subsequence.
     */
    fun scorePrimary(q: String, primary: String): Int {
        val p = normalize(primary)
        if (q.isEmpty() || p.isEmpty()) return 0
        if (p == q) return 100
        if (p.startsWith(q)) return 85
        val words = p.split(' ').filter { it.isNotEmpty() }
        // Initials ("ar" -> Ana Reyes) are a strong people-search signal: rank
        // them above generic word-prefix hits so "are" in a help sentence
        // never outranks a person's initials.
        if (q.length >= 2) {
            val initials = words.mapNotNull { it.firstOrNull() }.joinToString("")
            if (initials.startsWith(q)) return 80
        }
        if (words.any { it.startsWith(q) }) return 75
        // Mid-word substring matching on 2-letter queries is pure noise
        // ("ar" inside "are"); only allow it from 3 characters up.
        if (q.length >= 3 && p.contains(q)) return 60
        if (q.length >= 3 && isSubsequence(q, p)) return 25
        return 0
    }

    /** Score against secondary text (keywords, date, profile, phone). */
    fun scoreSecondary(q: String, extra: String): Int {
        val e = normalize(extra)
        if (q.isEmpty() || e.isEmpty()) return 0
        return when {
            e == q -> 60
            e.split(' ').any { it == q } -> 50
            e.split(' ').any { it.startsWith(q) } -> 40
            e.contains(q) -> 30
            else -> 0
        }
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        if (needle.isEmpty()) return true
        var i = 0
        for (c in haystack) {
            if (c == needle[i]) {
                i++
                if (i == needle.length) return true
            }
        }
        return false
    }
}
