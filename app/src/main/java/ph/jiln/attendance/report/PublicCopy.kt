package ph.jiln.attendance.report

/**
 * Public-copy redaction (5.1): a report marked [ReportAudience.PUBLIC] drops
 * personal detail columns (phone numbers, birthdays, ages, private notes)
 * from every table before preview, PDF, CSV or XLSX is produced, adds a
 * "Public copy" label to the subtitle and footnotes, and names the file
 * `..._Public.<ext>`. Aggregate numbers and names stay as they are.
 */
object PublicCopy {

    /** Header words that identify a personal-detail column. */
    private val HIDDEN_WORDS = listOf(
        "phone", "mobile", "birth", "notes", "next step", "address", "email"
    )

    /** Exact headers hidden as personal detail (short words that must not match substrings). */
    private val HIDDEN_EXACT = setOf("age", "summary")

    fun isHiddenHeader(header: String): Boolean {
        val h = header.trim().lowercase()
        if (h in HIDDEN_EXACT) return true
        return HIDDEN_WORDS.any { word -> h.contains(word) }
    }

    fun redact(document: ReportDocument): ReportDocument {
        val sections = document.sections.map { section ->
            if (section is TableSection) redactTable(section) else section
        }
        val subtitle = if (document.subtitle.contains(SUBTITLE_TAG)) {
            document.subtitle
        } else {
            "${document.subtitle} · $SUBTITLE_TAG"
        }
        val note = "Public copy: phone numbers, birthdays, ages and private notes are hidden."
        val footnotes = if (document.footnotes.contains(note)) document.footnotes else document.footnotes + note
        return document.copy(subtitle = subtitle, sections = sections, footnotes = footnotes)
    }

    private fun redactTable(table: TableSection): TableSection {
        val keep = table.headers.indices.filter { !isHiddenHeader(table.headers[it]) }
        if (keep.size == table.headers.size) return table
        if (keep.isEmpty()) {
            return table.copy(
                headers = listOf("Detail"),
                rows = emptyList(),
                columnWeights = null,
                aligns = null
            )
        }
        return table.copy(
            headers = keep.map { table.headers[it] },
            rows = table.rows.map { row -> keep.map { index -> row.getOrElse(index) { "" } } },
            columnWeights = table.columnWeights?.let { weights -> keep.mapNotNull { weights.getOrNull(it) } },
            aligns = table.aligns?.let { aligns -> keep.mapNotNull { aligns.getOrNull(it) } }
        )
    }

    /**
     * Report kinds whose tables can hold personal-detail columns. Only these
     * offer the "Public copy" switch: a report with no phone, age, birthday or
     * note columns has nothing to hide.
     */
    private val KINDS_WITH_DETAILS = setOf(
        ReportKind.SUNDAY_SERVICE,
        ReportKind.ROSTER,
        ReportKind.FOLLOW_UP,
        ReportKind.FIRST_TIMER_RETENTION,
        ReportKind.CARE_STATUS,
        ReportKind.BIRTHDAY_CALENDAR,
        ReportKind.GATHERING_SUMMARY
    )

    /** True when this report kind shows personal detail that a public copy hides. */
    fun hidesDetails(kind: ReportKind): Boolean = kind in KINDS_WITH_DETAILS

    const val SUBTITLE_TAG = "Public copy"
}
