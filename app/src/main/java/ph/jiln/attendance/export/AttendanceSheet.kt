package ph.jiln.attendance.export

import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Member
import ph.jiln.attendance.data.Profile
import java.io.ByteArrayOutputStream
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

/** One member row on the printed sheet (NO. is added when rendering). */
data class SheetRow(
    val memberId: Long,
    val name: String,
    val phone: String,
    val birthdateText: String,
    val age: Int?,
    val attendedWeeks: Set<Int>,
    val profile: Profile
)

object AttendanceSheetBuilder {

    const val ROWS_PER_PAGE = 24

    /**
     * Builds ordered sheet rows for a month:
     * members active during that month, grouped M, W, YA, KKB, KIDS, FT, VISIT,
     * alphabetical inside each group.
     */
    fun buildRows(
        members: List<Member>,
        attendance: List<AttendanceRecord>,
        yearMonth: YearMonth
    ): List<SheetRow> {
        val (monthStart, monthEnd) = DateUtils.monthRange(yearMonth)
        val startMillis = monthStart.atStartOfDay(
            java.time.ZoneId.systemDefault()
        ).toInstant().toEpochMilli()
        val endMillis = monthEnd.plusDays(1).atStartOfDay(
            java.time.ZoneId.systemDefault()
        ).toInstant().toEpochMilli() - 1

        val activeMembers = members.filter { member ->
            val createdBeforeMonthEnd = member.createdAt <= endMillis
            val archivedAt = member.archivedAt
            val notArchivedBeforeMonth = archivedAt == null || archivedAt >= startMillis
            createdBeforeMonthEnd && notArchivedBeforeMonth
        }

        val weeksByMember = mutableMapOf<Long, MutableSet<Int>>()
        for (record in attendance) {
            val date = DateUtils.fromEpochDay(record.dateEpochDay)
            if (YearMonth.from(date) == yearMonth) {
                weeksByMember.getOrPut(record.memberId) { mutableSetOf() }
                    .add(DateUtils.weekColumn(date))
            }
        }

        return activeMembers
            .sortedWith(
                compareBy<Member> { it.profileEnum.ordinal }
                    .thenBy { it.name.lowercase() }
            )
            .map { member ->
                SheetRow(
                    memberId = member.id,
                    name = member.name,
                    phone = member.phone,
                    birthdateText = member.birthdateEpochDay?.let {
                        DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it))
                    } ?: "",
                    age = DateUtils.ageOf(member, monthEnd),
                    attendedWeeks = weeksByMember[member.id].orEmpty().toSet(),
                    profile = member.profileEnum
                )
            }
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
 * verbatim; only cell contents and the month line change.
 * Pure JVM logic so it can be unit-tested.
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

    fun write(
        templateBytes: ByteArray,
        monthLabel: String,
        pages: List<List<SheetRow>>
    ): ByteArray {
        val entries = unzip(templateBytes)
        val documentXml = entries["word/document.xml"]?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("Template is missing word/document.xml")

        val newDocumentXml = buildDocument(documentXml, monthLabel, pages)
        entries["word/document.xml"] = newDocumentXml.toByteArray(Charsets.UTF_8)
        return zip(entries)
    }

    internal fun buildDocument(
        documentXml: String,
        monthLabel: String,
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

        val monthHeader = replaceMonthLine(headerPart, monthLabel)
        // Continuation pages must not repeat the XML declaration or the
        // <w:document>/<w:body> opening tags — that makes document.xml
        // invalid and Word refuses to open exports with more than 24
        // members. They reuse only the header content inside <w:body>.
        val monthHeaderInner = Regex("<w:body[^>]*>").find(monthHeader)
            ?.let { monthHeader.substring(it.range.last + 1) }
            ?: monthHeader

        val firstRowIndex = tablePart.indexOf("<w:tr")
        if (firstRowIndex < 0) throw IllegalArgumentException("Template rows not found")
        val tablePrefix = tablePart.substring(0, firstRowIndex)

        val rowRegex = Regex("<w:tr[\\s>].*?</w:tr>", RegexOption.DOT_MATCHES_ALL)
        val templateRows = rowRegex.findAll(tablePart).map { it.value }.toList()
        if (templateRows.size < 4) {
            throw IllegalArgumentException("Template must contain header rows and data rows")
        }
        val headerRow1 = templateRows[0]
        val headerRow2 = templateRows[1]
        val dataTemplateOdd = templateRows[2]   // white data row
        val dataTemplateEven = templateRows[3]  // shaded data row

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
                rowsXml.append(fillDataRow(template, row, globalIndex + 1))
                globalIndex++
            }
            val header = if (pageIndex == 0) monthHeader else monthHeaderInner
            pageBlocks += header + tablePrefix + rowsXml.toString() + tableEndTag
        }

        return pageBlocks.joinToString(pageBreak) + tailPart
    }

    private fun replaceMonthLine(headerPart: String, monthLabel: String): String {
        var result = headerPart
        // Remove the tab run that drew the blank underscore line.
        val tabRun = Regex(
            "<w:r>(?:(?!</w:r>).)*?<w:tab\\s*/>(?:(?!</w:r>).)*?</w:r>",
            RegexOption.DOT_MATCHES_ALL
        )
        result = tabRun.replace(result, "")
        // Centre the month line on the page: drop the original tab stop and
        // the 4600-twip left indent that pushed it off-centre, then set
        // centre alignment on that paragraph (jc goes last in pPr order).
        result = Regex("<w:tabs>.*?</w:tabs>", RegexOption.DOT_MATCHES_ALL)
            .replace(result, "")
        result = result.replace("<w:ind w:left=\"4600\"/>", "")
        val monthIndex = result.indexOf("For the Month of:")
        if (monthIndex > 0) {
            val pPrEnd = result.substring(0, monthIndex).lastIndexOf("</w:pPr>")
            if (pPrEnd >= 0) {
                result = result.substring(0, pPrEnd) +
                    "<w:jc w:val=\"center\"/>" +
                    result.substring(pPrEnd)
            }
        }
        result = result.replace(
            "For the Month of:",
            "For the Month of: ${escapeXml(monthLabel)}"
        )
        return result
    }

    internal fun fillDataRow(templateRow: String, row: SheetRow?, rowNumber: Int): String {
        val cellRegex = Regex("<w:tc[\\s>].*?</w:tc>", RegexOption.DOT_MATCHES_ALL)
        val cells = cellRegex.findAll(templateRow).map { it.value }.toMutableList()
        if (cells.size != 17) return templateRow

        val filled = BooleanArray(17)

        fun setCell(
            index: Int,
            text: String,
            bold: Boolean = false,
            center: Boolean = false,
            halfPoints: Int = 22,
            fontFamily: String? = null
        ) {
            if (index !in 0..16) return
            val original = cells[index]
            val updated = setCellText(original, text, bold, center, halfPoints, fontFamily)
            // Replace the i-th cell occurrence.
            filled[index] = true
            cells[index] = updated
        }

        // NO.
        setCell(0, rowNumber.toString(), bold = true, center = true)

        if (row != null) {
            val (displayName, nameHalfPoints) = shrinkName(row.name)
            setCell(1, displayName, halfPoints = nameHalfPoints)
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
            setCell(7, row.phone)
            setCell(8, row.birthdateText, center = row.birthdateText.isNotEmpty())
            setCell(9, row.age?.toString() ?: "", center = row.age != null)
            // PROFILE -> cells 10..16 in enum order M W YA KKB KIDS FT VISIT
            setCell(
                10 + row.profile.ordinal, CHECK_MARK, center = true,
                halfPoints = 24, fontFamily = CHECK_FONT
            )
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
        // Tiers scaled to the wider NAME column (5100 twips).
        val trimmed = name.trim()
        return when {
            trimmed.length <= 44 -> trimmed to 22
            trimmed.length <= 61 -> trimmed to 19
            trimmed.length <= 77 -> trimmed to 17
            trimmed.length <= 94 -> trimmed to 15
            else -> (trimmed.take(93) + "…") to 15
        }
    }

    internal fun setCellText(
        cellXml: String,
        text: String,
        bold: Boolean = false,
        center: Boolean = false,
        halfPoints: Int = 22,
        fontFamily: String? = null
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
        val run = "<w:r><w:rPr>$fontsXml$boldXml<w:color w:val=\"000000\"/>" +
            "<w:sz w:val=\"$halfPoints\"/><w:szCs w:val=\"$halfPoints\"/></w:rPr>" +
            "<w:t xml:space=\"preserve\">${escapeXml(text)}</w:t></w:r>"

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
