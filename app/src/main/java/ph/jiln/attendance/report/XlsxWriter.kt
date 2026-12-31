package ph.jiln.attendance.report

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal OOXML (.xlsx) workbook writer: pure JVM, no dependencies. Writes
 * inline strings (no sharedStrings table), a bold style for header rows and
 * numeric cells for plain numbers, so Excel, Google Sheets and LibreOffice
 * open the file with real values.
 */
object XlsxWriter {

    sealed interface Cell {
        data class Text(val value: String) : Cell
        data class Number(val value: Double) : Cell
        data object Empty : Cell
    }

    /** One worksheet. [boldRows] are 0-based row indexes drawn in bold (headers). */
    data class Sheet(
        val name: String,
        val rows: List<List<Cell>>,
        val boldRows: Set<Int> = emptySet()
    )

    /** Plain text unless it is a plain number (no leading zeros, %, dates or phone numbers). */
    fun numericOrText(raw: String): Cell {
        val value = raw.trim()
        if (value.isEmpty()) return Cell.Empty
        if (value.length > 1 && (value.startsWith("0") || value.startsWith("+") || value.startsWith("-0"))) {
            return Cell.Text(raw)
        }
        if (value.endsWith("%") || value.contains(',') && !value.matches(Regex("-?\\d{1,3}(,\\d{3})+(\\.\\d+)?"))) {
            return Cell.Text(raw)
        }
        val cleaned = if (value.matches(Regex("-?\\d{1,3}(,\\d{3})+(\\.\\d+)?"))) value.replace(",", "") else value
        val number = cleaned.toDoubleOrNull()
        return if (number != null && cleaned.matches(Regex("-?\\d+(\\.\\d+)?"))) Cell.Number(number) else Cell.Text(raw)
    }

    fun write(sheets: List<Sheet>): ByteArray {
        require(sheets.isNotEmpty()) { "A workbook needs at least one sheet." }
        val names = uniqueSheetNames(sheets.map { it.name })
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.entry("[Content_Types].xml", contentTypes(sheets.size))
            zip.entry("_rels/.rels", rootRels())
            zip.entry("xl/workbook.xml", workbook(names))
            zip.entry("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.entry("xl/styles.xml", styles())
            sheets.forEachIndexed { index, sheet ->
                zip.entry("xl/worksheets/sheet${index + 1}.xml", worksheet(sheet))
            }
        }
        return out.toByteArray()
    }

    /** Excel sheet names: 1-31 chars, no []:*?/\ and unique within the workbook. */
    fun uniqueSheetNames(requested: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return requested.mapIndexed { index, raw ->
            var base = raw.replace(Regex("[\\[\\]:*?/\\\\]"), " ").trim().trim('\'').ifEmpty { "Sheet${index + 1}" }
            if (base.length > 31) base = base.take(31)
            var name = base
            var n = 2
            while (!used.add(name.lowercase(Locale.US))) {
                val suffix = " ($n)"
                name = base.take(31 - suffix.length) + suffix
                n++
            }
            name
        }
    }

    private fun ZipOutputStream.entry(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c == '\'' -> append("&apos;")
                c == '\t' || c == '\n' || c == '\r' -> append(' ')
                c.code < 0x20 -> Unit
                else -> append(c)
            }
        }
    }

    private fun columnName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A' + rem))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun formatNumber(value: Double): String {
        if (value == Math.floor(value) && !value.isInfinite() && kotlin.math.abs(value) < 1e15) {
            return value.toLong().toString()
        }
        return value.toString()
    }

    private fun worksheet(sheet: Sheet): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        sheet.rows.forEachIndexed { r, row ->
            val rowIndex = r + 1
            sb.append("<row r=\"").append(rowIndex).append("\">")
            row.forEachIndexed { c, cell ->
                if (cell is Cell.Empty) return@forEachIndexed
                val ref = columnName(c) + rowIndex
                val style = if (r in sheet.boldRows) " s=\"1\"" else ""
                when (cell) {
                    is Cell.Text -> {
                        sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"").append(style)
                            .append("><is><t xml:space=\"preserve\">").append(escape(cell.value))
                            .append("</t></is></c>")
                    }
                    is Cell.Number -> {
                        sb.append("<c r=\"").append(ref).append("\"").append(style).append("><v>")
                            .append(formatNumber(cell.value)).append("</v></c>")
                    }
                    Cell.Empty -> Unit
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun contentTypes(sheetCount: Int): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
        append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        for (i in 1..sheetCount) {
            append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        append("</Types>")
    }

    private fun rootRels(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>"

    private fun workbook(names: List<String>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
        append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>")
        names.forEachIndexed { index, name ->
            append("<sheet name=\"").append(escape(name)).append("\" sheetId=\"").append(index + 1)
                .append("\" r:id=\"rId").append(index + 1).append("\"/>")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRels(sheetCount: Int): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        for (i in 1..sheetCount) {
            append("<Relationship Id=\"rId").append(i)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                .append(i).append(".xml\"/>")
        }
        append("<Relationship Id=\"rId").append(sheetCount + 1)
            .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        append("</Relationships>")
    }

    private fun styles(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
            "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
            "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
            "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs>" +
            "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
            "</styleSheet>"
}

/**
 * Turns a report document into a workbook: a Summary sheet (title, KPIs,
 * paragraphs, chart values, footnotes) plus one sheet per table.
 */
object ReportXlsx {

    fun write(document: ReportDocument): ByteArray = XlsxWriter.write(sheets(document))

    fun sheets(document: ReportDocument): List<XlsxWriter.Sheet> {
        val out = mutableListOf<XlsxWriter.Sheet>()
        val summary = mutableListOf<MutableList<XlsxWriter.Cell>>()
        val bold = mutableSetOf<Int>()
        summary.add(mutableListOf(XlsxWriter.Cell.Text(document.title)))
        bold += 0
        if (document.subtitle.isNotBlank()) summary.add(mutableListOf(XlsxWriter.Cell.Text(document.subtitle)))
        var tableIndex = 0
        for (section in document.sections) {
            when (section) {
                is KpiSection -> {
                    if (section.items.isEmpty()) continue
                    summary.add(mutableListOf())
                    for (kpi in section.items) {
                        summary.add(mutableListOf(XlsxWriter.Cell.Text(kpi.label), XlsxWriter.numericOrText(kpi.value)))
                    }
                }
                is ParagraphSection -> {
                    if (section.text.isBlank()) continue
                    summary.add(mutableListOf())
                    for (line in section.text.split('\n')) summary.add(mutableListOf(XlsxWriter.Cell.Text(line)))
                }
                is ChartSection -> {
                    if (section.values.isEmpty()) continue
                    summary.add(mutableListOf())
                    summary.add(mutableListOf(XlsxWriter.Cell.Text(section.title)))
                    bold += summary.size - 1
                    summary.add(mutableListOf(XlsxWriter.Cell.Text("Label"), XlsxWriter.Cell.Text("Value")))
                    bold += summary.size - 1
                    section.labels.forEachIndexed { i, label ->
                        val value = section.values.getOrNull(i) ?: 0.0
                        summary.add(mutableListOf(XlsxWriter.Cell.Text(label), XlsxWriter.Cell.Number(value)))
                    }
                }
                is TableSection -> {
                    tableIndex++
                    val name = section.title?.takeIf { it.isNotBlank() } ?: if (tableIndex == 1) "Main table" else "Table $tableIndex"
                    val rows = mutableListOf<MutableList<XlsxWriter.Cell>>()
                    val boldRows = mutableSetOf<Int>()
                    if (section.title?.isNotBlank() == true) {
                        rows.add(mutableListOf(XlsxWriter.Cell.Text(section.title)))
                        boldRows += 0
                    }
                    rows.add(section.headers.mapTo(mutableListOf<XlsxWriter.Cell>()) { XlsxWriter.Cell.Text(it) })
                    boldRows += rows.size - 1
                    for (row in section.rows) rows.add(row.mapTo(mutableListOf<XlsxWriter.Cell>()) { XlsxWriter.numericOrText(it) })
                    out.add(XlsxWriter.Sheet(name = name, rows = rows, boldRows = boldRows))
                }
            }
        }
        if (document.footnotes.isNotEmpty()) {
            summary.add(mutableListOf())
            for (note in document.footnotes) summary.add(mutableListOf(XlsxWriter.Cell.Text(note)))
        }
        val all = mutableListOf(XlsxWriter.Sheet(name = "Summary", rows = summary, boldRows = bold))
        all += out
        return all
    }
}
