package ph.jiln.attendance.report

/**
 * Measures one line of text at a size and weight, in the same points/pixels
 * the painter draws in. On Android this is backed by a Paint; unit tests pass
 * a simple character-width estimate.
 */
fun interface ReportTextMeasure {
    fun width(text: String, size: Float, bold: Boolean): Float
}

/**
 * Column sizing for every report table (preview, print and PDF share the
 * painter, so they all get the same widths).
 *
 * Rules:
 * - A column is at least wide enough for its longest header word and its
 *   longest value word, so headers like "Attendance" fit without "...".
 * - When there is room, columns widen up to their full preferred width (the
 *   whole header and the widest value on one line); leftover space follows
 *   the table's column weights (or the preferred widths when it has none).
 * - When the minimum widths do not fit the portrait content width, the
 *   report switches to A4 landscape instead of squeezing the text smaller.
 *   Text that still does not fit a column wraps inside it and the row grows.
 *
 * Pure JVM so the rules are unit-tested.
 */
object ReportTableLayout {

    /** Horizontal cell padding: 6 pt on each side. */
    const val CELL_PADDING = 12f

    /** Cell text sizes used when measuring (matches the painter). */
    const val HEADER_SIZE = 9.5f
    const val BODY_SIZE = 10f

    /** No column is ever narrower than this (including padding). */
    const val MIN_COLUMN = 22f

    /**
     * Cap on how wide a single unbreakable word can force a column to be.
     * Longer words wrap mid-word inside the cell instead of stretching the
     * table (or forcing landscape) on their own.
     */
    const val MAX_WORD_WIDTH = 130f

    /**
     * Natural minimum width a table needs so that no header or value word is
     * split: the sum of each column's minimum width.
     */
    fun minimumWidth(
        table: TableSection,
        measure: ReportTextMeasure
    ): Float = minimumWidths(table, measure).sum()

    /** True when at least one table cannot keep its words whole in [contentWidth]. */
    fun needsLandscape(
        tables: List<TableSection>,
        portraitContentWidth: Float,
        measure: ReportTextMeasure
    ): Boolean = tables.any { minimumWidth(it, measure) > portraitContentWidth + 0.5f }

    /** Minimum width per column (longest header word / value word, capped). */
    fun minimumWidths(table: TableSection, measure: ReportTextMeasure): List<Float> {
        val count = columnCount(table)
        return (0 until count).map { i ->
            val header = table.headers.getOrElse(i) { "" }
            var need = longestWordWidth(header, HEADER_SIZE, bold = true, measure)
            for (row in table.rows) {
                val cell = row.getOrElse(i) { "" }
                need = maxOf(need, longestWordWidth(cell, BODY_SIZE, bold = false, measure))
            }
            maxOf(need, MIN_COLUMN - CELL_PADDING).coerceAtMost(MAX_WORD_WIDTH) + CELL_PADDING
        }
    }

    /** Preferred width per column: header and the widest value each on one line. */
    fun preferredWidths(table: TableSection, measure: ReportTextMeasure): List<Float> {
        val count = columnCount(table)
        return (0 until count).map { i ->
            val header = table.headers.getOrElse(i) { "" }
            var widest = measure.width(header, HEADER_SIZE, true)
            for (row in table.rows) {
                val cell = row.getOrElse(i) { "" }
                widest = maxOf(widest, measure.width(cell, BODY_SIZE, false))
            }
            (widest + CELL_PADDING).coerceAtMost(MAX_WORD_WIDTH * 2f)
        }
    }

    /**
     * Final column widths that fill [contentWidth] exactly. Uses the table's
     * [weights] only for leftover slack after headers and values fit.
     */
    fun columnWidths(
        table: TableSection,
        contentWidth: Float,
        weights: List<Float>?,
        measure: ReportTextMeasure
    ): List<Float> {
        val count = columnCount(table)
        if (count == 0) return emptyList()
        if (contentWidth <= 0f) return List(count) { 0f }
        val minW = minimumWidths(table, measure)
        val prefW = preferredWidths(table, measure).mapIndexed { i, w -> maxOf(w, minW[i]) }
        val sumMin = minW.sum()
        val sumPref = prefW.sum()

        // Not even the minimums fit: share the width by minimums; text wraps.
        if (sumMin >= contentWidth) {
            return minW.map { it * contentWidth / sumMin }
        }
        val extra = contentWidth - sumMin
        val deficits = (0 until count).map { prefW[it] - minW[it] }
        val sumDeficit = deficits.sum()
        if (sumDeficit <= extra) {
            // Everything fits on one line; spread the leftover slack by weights.
            val slack = contentWidth - sumPref
            val usableWeights = weights?.takeIf { it.size == count && it.sum() > 0f }
            val weightSum = usableWeights?.sum() ?: prefW.sum()
            return (0 until count).map { i ->
                val share = if (usableWeights != null) usableWeights[i] / weightSum else prefW[i] / weightSum
                prefW[i] + slack * share
            }
        }
        // Grow each column from its minimum toward its preferred width in
        // proportion to how much room it still needs.
        return (0 until count).map { i -> minW[i] + extra * deficits[i] / sumDeficit }
    }

    private fun columnCount(table: TableSection): Int =
        maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0)

    private fun longestWordWidth(text: String, size: Float, bold: Boolean, measure: ReportTextMeasure): Float {
        var widest = 0f
        for (word in text.split(Regex("\\s+"))) {
            if (word.isNotEmpty()) widest = maxOf(widest, measure.width(word, size, bold))
        }
        return widest
    }
}
