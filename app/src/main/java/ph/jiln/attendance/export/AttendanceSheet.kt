package ph.jiln.attendance.export

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sheet column widths in twips (1/20 pt), single source of truth shared by
 * the DOCX template grid, the DOCX writer and the on-screen preview.
 * Total is 17280 twips (12 in), so the table still fills the printable width.
 * NAME gets the wider share; PROFILE columns are narrower (800 each).
 */
val SHEET_COLUMN_TWIPS: List<Int> = listOf(
    480, 5100, 420, 420, 420, 420, 420, 1900, 1500, 600,
    800, 800, 800, 800, 800, 800, 800
)

/**
 * Row order for a printed attendance sheet (monthly or weekly).
 *
 * Declaration order is the order of the chips on the Export screen, so
 * related orders stay side by side: name A–Z / Z–A, then age oldest /
 * youngest, then most / least attendance.
 */
enum class SheetSort(val label: String) {
    /** M, W, YA, KKB, KIDS, FT, VISIT, then name — the original sheet order. */
    PROFILE("Profile"),
    /** Name A–Z. */
    NAME("Name A–Z"),
    /** Name Z–A. */
    NAME_DESC("Name Z–A"),
    /** Oldest first; members without an age go last, then name. */
    AGE("Age (oldest first)"),
    /** Youngest first; members without an age go last, then name. */
    AGE_YOUNGEST("Age (youngest first)"),
    /** Most attendance marks in the period first, then name (monthly sheets). */
    ATTENDANCE("Most attendance"),
    /** Fewest attendance marks in the period first, then name (monthly sheets). */
    ATTENDANCE_FEWEST("Least attendance")
}

/** Export range shared by the picker, preview, repository and sheet builder. */
sealed interface ExportPeriod {
    val yearMonth: YearMonth
    val heading: String
    val fileName: String
    val isWeekly: Boolean
    val locationName: String?
    val gatheringUuid: String?
    /** Print the grey "(removed)" mark after removed members' names. */
    val showRemovedLabel: Boolean

    data class Monthly(
        override val yearMonth: YearMonth,
        override val locationName: String? = null,
        override val gatheringUuid: String? = null,
        val sort: SheetSort = SheetSort.PROFILE,
        override val showRemovedLabel: Boolean = true
    ) : ExportPeriod {
        private val locationSuffix: String
            get() = locationName?.takeIf { it.isNotBlank() }?.let {
                " · $it"
            } ?: ""
        private val locationFileSuffix: String
            get() = locationName?.takeIf { it.isNotBlank() }?.let {
                "_" + it.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
            } ?: ""
        override val heading: String
            get() = "For the Month of: ${DateUtils.formatMonthYear(yearMonth)}$locationSuffix"
        override val fileName: String
            get() = "JILN_Attendance_${DateUtils.formatFileMonth(yearMonth)}${locationFileSuffix}.docx"
        override val isWeekly: Boolean get() = false
    }

    data class Weekly(
        val sunday: LocalDate,
        override val locationName: String? = null,
        override val gatheringUuid: String? = null,
        val sort: SheetSort = SheetSort.PROFILE,
        override val showRemovedLabel: Boolean = true
    ) : ExportPeriod {
        override val yearMonth: YearMonth get() = YearMonth.from(sunday)
        private val locationSuffix: String
            get() = locationName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        private val locationFileSuffix: String
            get() = locationName?.takeIf { it.isNotBlank() }?.let {
                "_" + it.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
            } ?: ""
        override val heading: String
            get() = "For the Week of: ${DateUtils.formatSheetWeek(sunday)}$locationSuffix"
        override val fileName: String
            get() = "JILN_Attendance_${DateUtils.formatFileWeek(sunday)}${locationFileSuffix}.docx"
        override val isWeekly: Boolean get() = true
        val shortWeekLabel: String get() = DateUtils.formatSheetWeekShort(sunday)
    }
}

/** One member row on the printed sheet (NO. is added when rendering). */
data class SheetRow(
    val memberId: String,
    val name: String,
    val phone: String,
    val birthdateText: String,
    val age: Int?,
    val attendedWeeks: Set<Int>,
    val profile: Profile,
    /** Optional second check (FT/VISIT beside an age-band primary); null = single check. */
    val secondaryProfile: Profile? = null,
    /** Member moved to Trash (removed) who still had attendance in this period. */
    val isRemoved: Boolean = false
)

/** Mark printed after a removed (Trash) member's name on the sheet. */
const val SHEET_REMOVED_MARK = "(removed)"

/**
 * Name as printed on the sheet: removed (Trash) members carry the
 * "(removed)" mark unless [showRemovedLabel] is turned off.
 */
fun sheetDisplayName(row: SheetRow, showRemovedLabel: Boolean = true): String =
    if (row.isRemoved && showRemovedLabel) "${row.name} $SHEET_REMOVED_MARK" else row.name

object AttendanceSheetBuilder {

    const val ROWS_PER_PAGE = 24

    /**
     * Builds ordered sheet rows for a month or Sunday:
     * members with at least one attendance mark in that period, ordered by
     * [ExportPeriod.sort] (default: grouped M, W, YA, KKB, KIDS, FT, VISIT,
     * alphabetical inside each group).
     */
    fun buildRows(
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        period: ExportPeriod
    ): List<SheetRow> = when (period) {
        is ExportPeriod.Monthly -> buildMonthlyRows(members, attendance, period.yearMonth, period.sort)
        is ExportPeriod.Weekly -> buildWeeklyRows(members, attendance, period.sunday, period.sort)
    }

    private fun buildMonthlyRows(
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        yearMonth: YearMonth,
        sort: SheetSort
    ): List<SheetRow> {
        val (monthStart, monthEnd) = DateUtils.monthRange(yearMonth)
        val zone = java.time.ZoneId.systemDefault()
        val startMillis = monthStart.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = monthEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

        val activeMembers = members.filter { member ->
            val createdBeforeMonthEnd = member.createdAt <= endMillis
            val archivedAt = member.archivedAt
            val notArchivedBeforeMonth = archivedAt == null || archivedAt >= startMillis
            createdBeforeMonthEnd && notArchivedBeforeMonth
        }

        val weeksByMember = mutableMapOf<String, MutableSet<Int>>()
        for (record in attendance) {
            val date = DateUtils.fromEpochDay(record.dateEpochDay)
            if (YearMonth.from(date) == yearMonth) {
                weeksByMember.getOrPut(record.personUuid) { mutableSetOf() }
                    .add(DateUtils.weekColumn(date))
            }
        }

        return activeMembers
            .filter { member -> weeksByMember[member.uuid].orEmpty().isNotEmpty() }
            .map { member ->
                SheetRow(
                    memberId = member.uuid,
                    name = member.name,
                    phone = member.phone,
                    birthdateText = member.birthdateEpochDay?.let {
                        DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it))
                    } ?: "",
                    age = DateUtils.ageOf(member, monthEnd),
                    attendedWeeks = weeksByMember[member.uuid].orEmpty().toSet(),
                    profile = member.profileEnum,
                    secondaryProfile = member.secondaryProfileEnum,
                    isRemoved = member.deletedAt != null
                )
            }
            .sortedWith(sheetOrder(sort))
    }

    private fun buildWeeklyRows(
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        sunday: LocalDate,
        sort: SheetSort
    ): List<SheetRow> {
        val presentIds = attendance
            .asSequence()
            .filter { it.dateEpochDay == sunday.toEpochDay() }
            .map { it.personUuid }
            .toSet()
        val weekColumn = DateUtils.weekColumn(sunday)

        return members
            .filter { member -> member.uuid in presentIds }
            .map { member ->
                SheetRow(
                    memberId = member.uuid,
                    name = member.name,
                    phone = member.phone,
                    birthdateText = member.birthdateEpochDay?.let {
                        DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it))
                    } ?: "",
                    age = DateUtils.ageOf(member, sunday),
                    attendedWeeks = setOf(weekColumn),
                    profile = member.profileEnum,
                    secondaryProfile = member.secondaryProfileEnum,
                    isRemoved = member.deletedAt != null
                )
            }
            .sortedWith(sheetOrder(sort))
    }

    /**
     * Row order for a sheet. Every order falls back to name so the same
     * people always land in the same order. A weekly sheet has one attendance
     * column, so [SheetSort.ATTENDANCE] ties there and degrades to name.
     */
    fun sheetOrder(sort: SheetSort): Comparator<SheetRow> = when (sort) {
        SheetSort.PROFILE -> compareBy<SheetRow> { it.profile.ordinal }
            .thenBy { it.name.lowercase() }
        SheetSort.NAME -> compareBy<SheetRow> { it.name.lowercase() }
            .thenBy { it.name }
        SheetSort.NAME_DESC -> compareByDescending<SheetRow> { it.name.lowercase() }
            .thenByDescending { it.name }
        SheetSort.AGE -> compareBy<SheetRow> { it.age == null }
            .thenByDescending { it.age ?: 0 }
            .thenBy { it.name.lowercase() }
        SheetSort.AGE_YOUNGEST -> compareBy<SheetRow> { it.age == null }
            .thenBy { it.age ?: 0 }
            .thenBy { it.name.lowercase() }
        SheetSort.ATTENDANCE -> compareByDescending<SheetRow> { it.attendedWeeks.size }
            .thenBy { it.name.lowercase() }
        SheetSort.ATTENDANCE_FEWEST -> compareBy<SheetRow> { it.attendedWeeks.size }
            .thenBy { it.name.lowercase() }
    }

    fun pageCount(rowCount: Int): Int =
        if (rowCount <= 0) 1 else (rowCount + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE

    fun chunkPages(rows: List<SheetRow>): List<List<SheetRow>> =
        if (rows.isEmpty()) listOf(emptyList())
        else rows.chunked(ROWS_PER_PAGE)
}

/**
 * Writes a DOCX by injecting data into the church's original template
 * (JILN_Attendance_Sheet.docx). The original logo paragraph, table
 * formatting (fills, borders, merges, fonts) and NOTES block are kept
 * verbatim; only cell contents, the heading line and the weekly table
 * layout change. Pure JVM logic so it can be unit-tested.
 */
object DocxWriter {

    /**
     * Font for ✓ runs. The template's default font is Arial, which has no
     * U+2713 glyph (Word then falls back unpredictably and can show the
     * missing-character box). Segoe UI Symbol ships with Windows and does
     * contain U+2713; other viewers fall back to a font that has it.
     */
    const val CHECK_FONT = "Segoe UI Symbol"
    const val CHECK_MARK = "✓"
    const val WEEKLY_ATTENDANCE_HEADER = "ATTENDANCE"

    /** Word colour (grey) for the muted "(removed)" mark after a name. */
    private const val MUTED_COLOR_HEX = "808080"

    fun write(
        templateBytes: ByteArray,
        period: ExportPeriod,
        pages: List<List<SheetRow>>
    ): ByteArray {
        val entries = unzip(templateBytes)
        val documentXml = entries["word/document.xml"]?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("Template is missing word/document.xml")

        val newDocumentXml = buildDocument(documentXml, period, pages)
        entries["word/document.xml"] = newDocumentXml.toByteArray(Charsets.UTF_8)
        return zip(entries)
    }

    internal fun buildDocument(
        documentXml: String,
        period: ExportPeriod,
        pages: List<List<SheetRow>>
    ): String {
        val tableStart = Regex("<w:tbl[\\s>]").find(documentXml)?.range?.first
            ?: throw IllegalArgumentException("Template table not found")
        val tableEndTag = "</w:tbl>"
        val tableEnd = documentXml.indexOf(tableEndTag, tableStart) + tableEndTag.length
        if (tableEnd < tableEndTag.length) {
            throw IllegalArgumentException("Template table end not found")
        }

        val headerPart = documentXml.substring(0, tableStart)
        val tablePart = documentXml.substring(tableStart, tableEnd)
        val tailPart = documentXml.substring(tableEnd)

        val headingPart = replaceHeadingLine(headerPart, period.heading)
        // Continuation pages must not repeat the XML declaration or the
        // <w:document>/<w:body> opening tags — that makes document.xml
        // invalid and Word refuses to open exports with more than 24
        // members. They reuse only the header content inside <w:body>.
        val headingInner = Regex("<w:body[^>]*>").find(headingPart)
            ?.let { headingPart.substring(it.range.last + 1) }
            ?: headingPart

        val firstRowIndex = tablePart.indexOf("<w:tr")
        if (firstRowIndex < 0) throw IllegalArgumentException("Template rows not found")
        val tablePrefix = tablePart.substring(0, firstRowIndex)

        val rowRegex = Regex("<w:tr[\\s>].*?</w:tr>", RegexOption.DOT_MATCHES_ALL)
        val templateRows = rowRegex.findAll(tablePart).map { it.value }.toList()
        if (templateRows.size < 4) {
            throw IllegalArgumentException("Template must contain header rows and data rows")
        }
        var headerRow1 = templateRows[0]
        var headerRow2 = templateRows[1]
        var dataTemplateOdd = templateRows[2]   // white data row
        var dataTemplateEven = templateRows[3]  // shaded data row

        // Data rows keep their 17.5 pt height for short text but may grow
        // when a wrapped name needs a second line, so nothing is clipped.
        dataTemplateOdd = dataTemplateOdd.replace(
            "<w:trHeight w:hRule=\"exact\" w:val=\"350\"/>",
            "<w:trHeight w:hRule=\"atLeast\" w:val=\"350\"/>"
        )
        dataTemplateEven = dataTemplateEven.replace(
            "<w:trHeight w:hRule=\"exact\" w:val=\"350\"/>",
            "<w:trHeight w:hRule=\"atLeast\" w:val=\"350\"/>"
        )

        if (period is ExportPeriod.Weekly) {
            headerRow1 = setRowCellText(
                headerRow1, 2, WEEKLY_ATTENDANCE_HEADER,
                bold = true, center = true, halfPoints = 17
            )
            headerRow2 = collapseWeekCells(headerRow2)
            headerRow2 = setRowCellText(
                headerRow2, 2, period.shortWeekLabel,
                bold = true, center = true, halfPoints = 16
            )
            dataTemplateOdd = collapseWeekCells(dataTemplateOdd)
            dataTemplateEven = collapseWeekCells(dataTemplateEven)
        }

        val pageBreak =
            "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>"

        val pageBlocks = mutableListOf<String>()
        var globalIndex = 0
        for ((pageIndex, pageRows) in pages.withIndex()) {
            val rowsXml = StringBuilder()
            rowsXml.append(headerRow1)
            rowsXml.append(headerRow2)
            for (slot in 0 until AttendanceSheetBuilder.ROWS_PER_PAGE) {
                val template = if (globalIndex % 2 == 0) dataTemplateOdd else dataTemplateEven
                val row = pageRows.getOrNull(slot)
                rowsXml.append(
                    fillDataRow(template, row, globalIndex + 1, period.isWeekly, period.showRemovedLabel)
                )
                globalIndex++
            }
            val header = if (pageIndex == 0) headingPart else headingInner
            pageBlocks += header + tablePrefix + rowsXml.toString() + tableEndTag
        }

        return pageBlocks.joinToString(pageBreak) + tailPart
    }

    private fun replaceHeadingLine(headerPart: String, heading: String): String {
        var result = headerPart
        // Remove the tab run that drew the blank underscore line.
        val tabRun = Regex(
            "<w:r>(?:(?!</w:r>).)*?<w:tab\\s*/>(?:(?!</w:r>).)*?</w:r>",
            RegexOption.DOT_MATCHES_ALL
        )
        result = tabRun.replace(result, "")
        // Centre the heading line on the page: drop the original tab stop and
        // the 4600-twip left indent that pushed it off-centre, then set
        // centre alignment on that paragraph (jc goes last in pPr order).
        result = Regex("<w:tabs>.*?</w:tabs>", RegexOption.DOT_MATCHES_ALL)
            .replace(result, "")
        result = result.replace("<w:ind w:left=\"4600\"/>", "")
        val headingIndex = result.indexOf("For the Month of:")
        if (headingIndex > 0) {
            val pPrEnd = result.substring(0, headingIndex).lastIndexOf("</w:pPr>")
            if (pPrEnd >= 0) {
                result = result.substring(0, pPrEnd) +
                    "<w:jc w:val=\"center\"/>" +
                    result.substring(pPrEnd)
            }
        }
        result = result.replace(
            "For the Month of:",
            escapeXml(heading)
        )
        return result
    }

    /**
     * Replaces the five WEEK cells (2..6) with one merged cell. The total
     * table width stays unchanged because the merged cell keeps the combined
     * 2100 twips and spans the same five grid columns.
     */
    private fun collapseWeekCells(rowXml: String): String {
        val cellRegex = Regex("<w:tc[\\s>].*?</w:tc>", RegexOption.DOT_MATCHES_ALL)
        val matches = cellRegex.findAll(rowXml).toList()
        if (matches.size != 17) {
            throw IllegalArgumentException("Template row must contain 17 cells")
        }
        val weekWidth = SHEET_COLUMN_TWIPS.subList(2, 7).sum()
        val widthRegex = Regex("<w:tcW w:w=\"\\d+\" w:type=\"dxa\"/>")
        val baseCell = matches[2].value
        if (!widthRegex.containsMatchIn(baseCell)) {
            throw IllegalArgumentException("Template week cell has no width")
        }
        val mergedCell = baseCell.replaceFirst(
            widthRegex,
            "<w:tcW w:w=\"$weekWidth\" w:type=\"dxa\"/><w:gridSpan w:val=\"5\"/>"
        )

        val result = StringBuilder()
        var cursor = 0
        for (i in 2..6) {
            val match = matches[i]
            result.append(rowXml, cursor, match.range.first)
            if (i == 2) result.append(mergedCell)
            cursor = match.range.last + 1
        }
        result.append(rowXml, cursor, rowXml.length)
        return result.toString()
    }

    private fun setRowCellText(
        rowXml: String,
        cellIndex: Int,
        text: String,
        bold: Boolean = false,
        center: Boolean = false,
        halfPoints: Int = 22,
        fontFamily: String? = null
    ): String {
        val cellRegex = Regex("<w:tc[\\s>].*?</w:tc>", RegexOption.DOT_MATCHES_ALL)
        val match = cellRegex.findAll(rowXml).elementAtOrNull(cellIndex) ?: return rowXml
        val updatedCell = setCellText(
            match.value, text, bold, center, halfPoints, fontFamily
        )
        return rowXml.substring(0, match.range.first) +
            updatedCell +
            rowXml.substring(match.range.last + 1)
    }

    internal fun fillDataRow(
        templateRow: String,
        row: SheetRow?,
        rowNumber: Int,
        weekly: Boolean = false,
        showRemovedLabel: Boolean = true
    ): String {
        val cellRegex = Regex("<w:tc[\\s>].*?</w:tc>", RegexOption.DOT_MATCHES_ALL)
        val cells = cellRegex.findAll(templateRow).map { it.value }.toMutableList()
        val expectedCells = if (weekly) 13 else 17
        if (cells.size != expectedCells) return templateRow

        val filled = BooleanArray(cells.size)

        fun setCell(
            index: Int,
            text: String,
            bold: Boolean = false,
            center: Boolean = false,
            halfPoints: Int = 22,
            fontFamily: String? = null,
            mutedSuffix: String? = null
        ) {
            if (index !in cells.indices) return
            val original = cells[index]
            val updated = setCellText(original, text, bold, center, halfPoints, fontFamily, mutedSuffix)
            // Replace the i-th cell occurrence.
            filled[index] = true
            cells[index] = updated
        }

        // NO.
        setCell(0, rowNumber.toString(), bold = true, center = true)

        if (row != null) {
            val markRemoved = row.isRemoved && showRemovedLabel
            val (displayName, nameHalfPoints) = shrinkName(sheetDisplayName(row, showRemovedLabel))
            setCell(
                1, displayName, halfPoints = nameHalfPoints,
                mutedSuffix = if (markRemoved) SHEET_REMOVED_MARK else null
            )
            if (weekly) {
                // One merged ATTENDANCE column for the selected Sunday.
                setCell(
                    2, CHECK_MARK, center = true,
                    halfPoints = 24, fontFamily = CHECK_FONT
                )
                setCell(3, row.phone, center = row.phone.isNotEmpty())
                setCell(4, row.birthdateText, center = row.birthdateText.isNotEmpty())
                setCell(5, row.age?.toString() ?: "", center = row.age != null)
                // PROFILE -> cells 6..12 in enum order M W YA KKB KIDS FT VISIT
                setCell(
                    6 + row.profile.ordinal, CHECK_MARK, center = true,
                    halfPoints = 24, fontFamily = CHECK_FONT
                )
                row.secondaryProfile?.let { secondary ->
                    if (secondary != row.profile) {
                        setCell(
                            6 + secondary.ordinal, CHECK_MARK, center = true,
                            halfPoints = 24, fontFamily = CHECK_FONT
                        )
                    }
                }
            } else {
                // WEEK 1..5 -> cells 2..6. Checks run in a symbol font at 12 pt
                // so Word renders a real ✓ instead of Arial's missing-glyph box.
                for (week in 1..5) {
                    if (week in row.attendedWeeks) {
                        setCell(
                            1 + week, CHECK_MARK, center = true,
                            halfPoints = 24, fontFamily = CHECK_FONT
                        )
                    }
                }
                setCell(7, row.phone, center = row.phone.isNotEmpty())
                setCell(8, row.birthdateText, center = row.birthdateText.isNotEmpty())
                setCell(9, row.age?.toString() ?: "", center = row.age != null)
                // PROFILE -> cells 10..16 in enum order M W YA KKB KIDS FT VISIT
                setCell(
                    10 + row.profile.ordinal, CHECK_MARK, center = true,
                    halfPoints = 24, fontFamily = CHECK_FONT
                )
                row.secondaryProfile?.let { secondary ->
                    if (secondary != row.profile) {
                        setCell(
                            10 + secondary.ordinal, CHECK_MARK, center = true,
                            halfPoints = 24, fontFamily = CHECK_FONT
                        )
                    }
                }
            }
        }

        // Rebuild the row by sequentially replacing each original cell.
        // A moving cursor is essential: several empty template cells are
        // byte-identical, so searching from the start could hit the wrong one.
        var result = templateRow
        var searchFrom = 0
        val matches = cellRegex.findAll(templateRow).toList()
        for (i in matches.indices) {
            val updatedCell = if (filled[i]) cells[i] else matches[i].value
            val start = result.indexOf(matches[i].value, searchFrom)
            if (start >= 0) {
                result = result.substring(0, start) + updatedCell +
                    result.substring(start + matches[i].value.length)
                searchFrom = start + updatedCell.length
            }
        }
        return result
    }

    private fun shrinkName(name: String): Pair<String, Int> {
        // Tiers scaled to the wider NAME column (5100 twips). Long names are
        // never truncated: they shrink to the smallest tier and Word wraps
        // them inside the cell (see the atLeast row height in buildDocument).
        val trimmed = name.trim()
        return when {
            trimmed.length <= 44 -> trimmed to 22
            trimmed.length <= 61 -> trimmed to 19
            trimmed.length <= 77 -> trimmed to 17
            trimmed.length <= 94 -> trimmed to 15
            else -> trimmed to 15
        }
    }

    internal fun setCellText(
        cellXml: String,
        text: String,
        bold: Boolean = false,
        center: Boolean = false,
        halfPoints: Int = 22,
        fontFamily: String? = null,
        mutedSuffix: String? = null
    ): String {
        // Strip existing runs (keep paragraph properties).
        val runRegex = Regex("<w:r[\\s>].*?</w:r>", RegexOption.DOT_MATCHES_ALL)
        var result = runRegex.replace(cellXml, "")

        if (center && !result.contains("<w:jc")) {
            result = result.replaceFirst("<w:pPr>", "<w:pPr><w:jc w:val=\"center\"/>")
        }
        if (text.isEmpty()) return result

        val boldXml = if (bold) "<w:b/><w:bCs/>" else ""
        // rFonts must come first in rPr child order, before b/color/sz.
        val fontsXml = if (fontFamily != null) {
            val escaped = escapeXml(fontFamily)
            "<w:rFonts w:ascii=\"$escaped\" w:hAnsi=\"$escaped\" " +
                "w:eastAsia=\"$escaped\" w:cs=\"$escaped\"/>"
        } else {
            ""
        }
        // A trailing muted mark (e.g. "(removed)") gets its own grey run so it
        // reads as low-emphasis next to the black text.
        val mutedTail = mutedSuffix != null && text.endsWith(mutedSuffix)
        val mainText = if (mutedTail) text.removeSuffix(mutedSuffix!!) else text
        val run = "<w:r><w:rPr>$fontsXml$boldXml<w:color w:val=\"000000\"/>" +
            "<w:sz w:val=\"$halfPoints\"/><w:szCs w:val=\"$halfPoints\"/></w:rPr>" +
            "<w:t xml:space=\"preserve\">${escapeXml(mainText)}</w:t></w:r>" +
            if (mutedTail) {
                "<w:r><w:rPr>$fontsXml<w:color w:val=\"$MUTED_COLOR_HEX\"/>" +
                    "<w:sz w:val=\"$halfPoints\"/><w:szCs w:val=\"$halfPoints\"/></w:rPr>" +
                    "<w:t xml:space=\"preserve\">${escapeXml(mutedSuffix!!)}</w:t></w:r>"
            } else {
                ""
            }

        val closeIndex = result.lastIndexOf("</w:p>")
        return if (closeIndex >= 0) {
            result.substring(0, closeIndex) + run + result.substring(closeIndex)
        } else {
            result
        }
    }

    fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun unzip(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = ByteArrayOutputStream()
                zis.copyTo(out)
                entries[entry.name] = out.toByteArray()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
