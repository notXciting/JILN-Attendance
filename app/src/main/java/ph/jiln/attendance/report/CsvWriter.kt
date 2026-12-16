package ph.jiln.attendance.report

/**
 * CSV export for a report's main table. UTF-8 with BOM so Excel opens
 * Philippine names (ñ, accents) correctly; fields are quoted per RFC 4180.
 */
object ReportCsv {

    fun write(document: ReportDocument): ByteArray {
        val table = document.mainTable()
        val text = buildString {
            append('\uFEFF')
            append(document.title)
            append(" — ")
            append(document.subtitle)
            append("\r\n")
            if (table != null) {
                append(csvLine(table.headers))
                append("\r\n")
                for (row in table.rows) {
                    append(csvLine(row))
                    append("\r\n")
                }
            }
        }
        return text.toByteArray(Charsets.UTF_8)
    }

    internal fun escape(field: String): String {
        val needsQuotes = field.contains(',') || field.contains('"') ||
            field.contains('\n') || field.contains('\r')
        return if (needsQuotes) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }
    }

    private fun csvLine(fields: List<String>): String =
        fields.joinToString(",") { escape(it) }
}
