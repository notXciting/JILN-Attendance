package ph.jiln.attendance.report

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Draws a [ReportDocument] onto A4 pages. Portrait (595 x 842 pt) is the
 * default; a report with a table too wide for portrait is laid out on A4
 * landscape (842 x 595 pt) instead of squeezing the text smaller.
 *
 * One deterministic layout walk drives both measuring ([pageCount]) and
 * drawing ([drawPage]): the same cursor logic runs in both modes, and in
 * draw mode only the target page receives ink. The PDF writer, the printer
 * and the on-screen preview therefore always paginate identically.
 */
class ReportPainter(
    private val document: ReportDocument,
    private val logo: Bitmap? = null
) {

    companion object {
        /** Portrait A4 page size in points. */
        const val PAGE_WIDTH = 595f
        const val PAGE_HEIGHT = 842f

        /** Landscape A4 page size in points (used for very wide tables). */
        const val LANDSCAPE_WIDTH = 842f
        const val LANDSCAPE_HEIGHT = 595f

        private const val MARGIN = 42f
        private const val TOP = 36f
        private const val SECTION_GAP = 16f

        private val NAVY = 0xFF001F5B.toInt()
        private val NAVY_TEXT = 0xFF0B1A3A.toInt()
        private val GOLD = 0xFFC9A227.toInt()
        private val HEADER_FILL = 0xFFD3DEEF.toInt()
        private val ZEBRA = 0xFFF2F5FA.toInt()
        private val TILE_FILL = 0xFFF2F5FA.toInt()
        private val BORDER = 0xFFB8C4D6.toInt()
        private val MUTED = 0xFF5A6B8C.toInt()
        private val BODY = 0xFF1A1A1A.toInt()

        /** Vertical padding above and below wrapped cell text. */
        private const val CELL_V_PAD = 5f
    }

    private val measure = ReportTextMeasure { text, size, bold ->
        paint(size, BODY, bold).measureText(text)
    }

    /** True when a table needs more width than portrait A4 offers. */
    val isLandscape: Boolean = ReportTableLayout.needsLandscape(
        document.sections.filterIsInstance<TableSection>(),
        PAGE_WIDTH - MARGIN * 2,
        measure
    )

    /** Page size this document is laid out on. */
    val pageWidth: Float = if (isLandscape) LANDSCAPE_WIDTH else PAGE_WIDTH
    val pageHeight: Float = if (isLandscape) LANDSCAPE_HEIGHT else PAGE_HEIGHT

    private val contentWidth: Float get() = pageWidth - MARGIN * 2
    private val bottom: Float get() = pageHeight - 48f

    private val generatedText: String =
        "Generated ${formatGenerated(document.generatedAtMillis)} · JILN Attendance"

    private fun formatGenerated(millis: Long): String =
        DateTimeFormatter.ofPattern("MMMM d, yyyy · h:mm a", Locale.US)
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    fun pageCount(): Int {
        val cursor = Cursor()
        walk(canvas = null, targetPage = -1, cursor = cursor)
        return cursor.page + 1
    }

    fun drawPage(canvas: Canvas, page: Int) {
        val cursor = Cursor()
        walk(canvas = canvas, targetPage = page, cursor = cursor)
    }

    private inner class Cursor {
        var page: Int = 0
        var y: Float = TOP
    }

    private fun paint(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.SANS_SERIF
        }

    private fun walk(canvas: Canvas?, targetPage: Int, cursor: Cursor) {
        fun drawNow(): Boolean = canvas != null && cursor.page == targetPage
        fun newPage() {
            cursor.page++
            cursor.y = TOP
            // Continuation header height applies in both measure and draw
            // modes so pagination stays identical; ink only on the target page.
            drawContinuationHeader(canvas?.takeIf { drawNow() }, cursor)
        }
        fun ensureSpace(height: Float) {
            if (cursor.y + height > bottom) newPage()
        }

        // ---- first-page header ----
        if (cursor.page == 0) {
            cursor.y = drawFirstHeader(canvas?.takeIf { targetPage == 0 }, cursor.y)
        }

        for (section in document.sections) {
            when (section) {
                is KpiSection -> {
                    if (section.items.isNotEmpty()) {
                        val plans = kpiPlans(section, cursor.y)
                        val cols = KpiGrid.columnsFor(section.items.size)
                        for (rowTiles in plans.chunked(cols)) {
                            val tileH = rowTiles.first().tile.height
                            ensureSpace(tileH)
                            if (drawNow()) {
                                val dy = cursor.y - rowTiles.first().tile.y
                                for (plan in rowTiles) drawKpiTile(canvas!!, plan, dy)
                            }
                            cursor.y += tileH + KpiGrid.GAP
                        }
                        cursor.y += SECTION_GAP - KpiGrid.GAP
                    }
                }

                is ParagraphSection -> {
                    val layout = makeLayout(section.text, BODY, 10.5f, contentWidth.toInt())
                    val h = layout.height.toFloat() + 4f
                    ensureSpace(h)
                    if (drawNow()) {
                        canvas!!.save()
                        canvas.translate(MARGIN, cursor.y)
                        layout.draw(canvas)
                        canvas.restore()
                    }
                    cursor.y += h + SECTION_GAP
                }

                is TableSection -> {
                    cursor.y = drawTable(section, canvas, targetPage, cursor) { newPage() }
                    cursor.y += SECTION_GAP
                }

                is ChartSection -> {
                    val chartH = 178f
                    ensureSpace(chartH)
                    if (drawNow()) drawChart(canvas!!, cursor.y, section)
                    cursor.y += chartH + SECTION_GAP
                }
            }
        }

        for (footnote in document.footnotes) {
            val layout = makeLayout(footnote, MUTED, 9f, contentWidth.toInt())
            val h = layout.height.toFloat() + 2f
            ensureSpace(h)
            if (drawNow()) {
                canvas!!.save()
                canvas.translate(MARGIN, cursor.y)
                layout.draw(canvas)
                canvas.restore()
            }
            cursor.y += h + 2f
        }

        if (document.includeGlossary && document.glossary.isNotEmpty()) {
            cursor.y += 6f
            val headingLayout = makeLayout("What the numbers mean", NAVY_TEXT, 12.5f, contentWidth.toInt(), bold = true)
            ensureSpace(headingLayout.height + 12f)
            if (drawNow()) {
                canvas!!.save()
                canvas.translate(MARGIN, cursor.y)
                headingLayout.draw(canvas)
                canvas.restore()
            }
            cursor.y += headingLayout.height + 6f
            val termW = 150f
            val meaningW = (contentWidth - termW - 10f).coerceAtLeast(60f)
            for (entry in document.glossary) {
                val termLayout = makeLayout(entry.term, NAVY_TEXT, 9.5f, termW.toInt(), bold = true)
                val meaningLayout = makeLayout(entry.meaning, BODY, 9.5f, meaningW.toInt())
                val h = maxOf(termLayout.height, meaningLayout.height).toFloat() + 4f
                // Keep the term next to at least the start of its meaning.
                if (cursor.y + h > bottom) newPage()
                if (drawNow()) {
                    canvas!!.save()
                    canvas.translate(MARGIN, cursor.y)
                    termLayout.draw(canvas)
                    canvas.restore()
                    canvas!!.save()
                    canvas.translate(MARGIN + termW + 10f, cursor.y)
                    meaningLayout.draw(canvas)
                    canvas.restore()
                }
                cursor.y += h + 2f
            }
        }

        if (canvas != null && cursor.page == targetPage) {
            drawFooter(canvas, targetPage)
        }
    }

    // ---------- header / footer ----------

    private fun drawFirstHeader(canvas: Canvas?, startY: Float): Float {
        var y = startY
        logo?.let { bmp ->
            val logoH = 46f
            val logoW = logoH * bmp.width / bmp.height.coerceAtLeast(1)
            val w = minOf(logoW, 260f)
            val h = w * bmp.height / bmp.width.coerceAtLeast(1)
            if (canvas != null) {
                canvas.drawBitmap(
                    bmp, null,
                    RectF((pageWidth - w) / 2, y, (pageWidth + w) / 2, y + h),
                    paint(1f, NAVY)
                )
            }
            y += h + 8f
        }
        if (canvas != null) drawRule(canvas, y, GOLD, 1.6f)
        y += 10f
        // A very long title wraps rather than running off the page.
        val titleLayout = centeredLayout(document.title, NAVY_TEXT, 19f, bold = true)
        if (canvas != null) drawLayoutAt(canvas, titleLayout, MARGIN, y)
        y += titleLayout.height + 4f
        // Long subtitles (e.g. Follow-up with a long location) wrap fully.
        val subPaint = paint(
            fittedTextSize(document.subtitle, 11.5f, 9f, contentWidth, bold = false),
            MUTED
        )
        val subLayout = StaticLayout.Builder
            .obtain(
                document.subtitle, 0, document.subtitle.length,
                TextPaint(subPaint), contentWidth.toInt()
            )
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(1.5f, 1f)
            .build()
        if (canvas != null) drawLayoutAt(canvas, subLayout, MARGIN, y + 2f)
        y += subLayout.height + 6f
        if (canvas != null) {
            drawCentered(canvas, generatedText, pageWidth / 2, y + 10f, paint(9f, MUTED))
        }
        y += 18f
        return y
    }

    private fun drawContinuationHeader(canvas: Canvas?, cursor: Cursor) {
        if (canvas != null) {
            val left = paint(11f, NAVY_TEXT, bold = true)
            canvas.drawText(document.title, MARGIN, cursor.y + 11f, left)
            val right = paint(9.5f, MUTED)
            val continued = "(continued)"
            canvas.drawText(continued, pageWidth - MARGIN - right.measureText(continued), cursor.y + 11f, right)
        }
        cursor.y += 18f
        if (canvas != null) drawRule(canvas, cursor.y, GOLD, 1.2f)
        cursor.y += 14f
    }

    private fun drawFooter(canvas: Canvas, page: Int) {
        val y = pageHeight - 36f
        drawRule(canvas, y - 8f, BORDER, 0.8f)
        val p = paint(9f, MUTED)
        val leftText = document.locationLabel?.takeIf { it.isNotBlank() }
            ?.let { "JILN Attendance · $it" } ?: "JILN Attendance"
        val pageText = "Page ${page + 1} of ${pageCount()}"
        val leftMax = (pageWidth - 2 * MARGIN - p.measureText(pageText) - 12f).coerceAtLeast(0f)
        canvas.drawText(ellipsize(leftText, p, leftMax), MARGIN, y + 4f, p)
        canvas.drawText(pageText, pageWidth - MARGIN - p.measureText(pageText), y + 4f, p)
    }

    // ---------- blocks ----------

    private data class KpiPlan(
        val tile: KpiGrid.Tile,
        val labelLines: List<String>,
        val labelSize: Float,
        val value: String,
        val valueSize: Float
    )

    private fun kpiPlans(section: KpiSection, originY: Float): List<KpiPlan> {
        val probe = KpiGrid.layout(section.items.size, contentWidth, MARGIN, originY)
        val plans = section.items.mapIndexed { index, kpi ->
            val tile = probe[index]
            val innerW = (tile.width - 16f).coerceAtLeast(24f)
            val labelUpper = kpi.label.uppercase(Locale.US)
            val labelSize = fittedTextSize(labelUpper, 7.5f, 6.2f, innerW, bold = true)
            val wraps = paint(6.2f, MUTED, bold = true).measureText(labelUpper) > innerW
            val lines = if (wraps) wrapLabel(labelUpper, 7f, innerW) else listOf(labelUpper)
            val valueSize = fittedTextSize(kpi.value, 14f, 8f, innerW, bold = true)
            KpiPlan(tile, lines, if (wraps) 7f else labelSize, kpi.value, valueSize)
        }
        val tall = plans.any { it.labelLines.size > 1 }
        if (!tall) return plans
        val height = KpiGrid.TALL_TILE_HEIGHT
        val relaid = KpiGrid.layout(section.items.size, contentWidth, MARGIN, plans.firstOrNull()?.tile?.y ?: 0f, height)
        return plans.mapIndexed { index, plan -> plan.copy(tile = relaid[index]) }
    }

    private fun fittedTextSize(text: String, maxSize: Float, minSize: Float, maxWidth: Float, bold: Boolean): Float {
        if (maxWidth <= 0f || text.isEmpty()) return maxSize
        val measured = paint(maxSize, NAVY_TEXT, bold).measureText(text)
        if (measured <= maxWidth) return maxSize
        return (maxSize * maxWidth / measured).coerceAtLeast(minSize)
    }

    /** Wraps a KPI label into at most two lines without cutting words off. */
    private fun wrapLabel(text: String, size: Float, maxWidth: Float): List<String> {
        val p = paint(size, MUTED, bold = true)
        val lines = mutableListOf<String>()
        var current = ""
        for (word in text.split(" ")) {
            if (word.isEmpty()) continue
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (p.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines += current
                current = word
            }
        }
        if (current.isNotEmpty()) lines += current
        if (lines.size <= 2) return lines
        // Three or more tokens only for very long labels: keep the first line
        // and join the rest so nothing is dropped.
        return listOf(lines.first(), lines.drop(1).joinToString(" "))
    }

    private fun drawKpiTile(canvas: Canvas, plan: KpiPlan, yOffset: Float = 0f) {
        val x = plan.tile.x
        val y = plan.tile.y + yOffset
        val w = plan.tile.width
        val h = plan.tile.height
        val fill = paint(1f, TILE_FILL)
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 8f, 8f, fill)
        val border = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 8f, 8f, border)
        val labelPaint = paint(plan.labelSize, MUTED, bold = true)
        if (plan.labelLines.size > 1) {
            canvas.drawText(plan.labelLines[0], x + 8f, y + 14f, labelPaint)
            canvas.drawText(plan.labelLines.getOrElse(1) { "" }, x + 8f, y + 24f, labelPaint)
            val valuePaint = paint(plan.valueSize, NAVY_TEXT, bold = true)
            canvas.drawText(plan.value, x + 8f, y + h - 10f, valuePaint)
        } else {
            canvas.drawText(plan.labelLines.firstOrNull().orEmpty(), x + 8f, y + 16f, labelPaint)
            val valuePaint = paint(plan.valueSize, NAVY_TEXT, bold = true)
            canvas.drawText(plan.value, x + 8f, y + h - 9f, valuePaint)
        }
    }

    /**
     * Draws one table. Columns are sized so headers and values fit; any text
     * that still does not fit wraps inside its column and the row grows (rows
     * never split across pages). The header row is repeated on every page.
     */
    private fun drawTable(
        table: TableSection,
        canvas: Canvas?,
        targetPage: Int,
        cursor: Cursor,
        newPage: () -> Unit
    ): Float {
        val colWidths = ReportTableLayout.columnWidths(table, contentWidth, table.columnWeights, measure)
        val cols = colWidths.size
        if (cols == 0) return cursor.y
        var y = cursor.y

        fun drawNow() = canvas != null && cursor.page == targetPage

        val innerWidths = colWidths.map { (it - ReportTableLayout.CELL_PADDING).coerceAtLeast(8f) }

        fun tableCell(
            text: String,
            size: Float,
            bold: Boolean,
            width: Float,
            align: CellAlign,
            color: Int = if (bold) NAVY_TEXT else BODY
        ): StaticLayout {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                else Typeface.SANS_SERIF
            }
            val builder = StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(8))
                .setIncludePad(false)
                .setLineSpacing(1.5f, 1f)
                .setAlignment(
                    when (align) {
                        CellAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
                        CellAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                        CellAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                    }
                )
            return builder.build()
        }

        val headerLayouts = (0 until cols).map { i ->
            tableCell(
                table.headers.getOrElse(i) { "" },
                ReportTableLayout.HEADER_SIZE,
                bold = true,
                width = innerWidths[i],
                align = alignOf(table, i)
            )
        }
        val headerH = maxOf(ROW_H, headerLayouts.maxOf { it.height } + CELL_V_PAD * 2)

        fun drawHeaderRow(top: Float) {
            if (!drawNow()) return
            val c = canvas!!
            c.drawRect(MARGIN, top, MARGIN + contentWidth, top + headerH, paint(1f, HEADER_FILL))
            headerLayouts.forEachIndexed { i, layout ->
                drawLayoutAt(c, layout, colX(colWidths, i) + 6f, top + (headerH - layout.height) / 2f)
            }
            strokeRow(c, top, headerH)
        }

        val titleLayout: StaticLayout? = table.title?.let { title ->
            tableCell(title, 12.5f, bold = true, width = contentWidth, align = CellAlign.LEFT)
        }
        val titleH = if (titleLayout != null) titleLayout.height + 4f else 0f

        // Keep the title, the header and the first row together when possible.
        if (y + titleH + headerH + ROW_H > bottom) {
            newPage()
            y = cursor.y
        }
        if (titleLayout != null) {
            if (drawNow()) drawLayoutAt(canvas!!, titleLayout, MARGIN, y)
            y += titleLayout.height + 4f
        }
        drawHeaderRow(y)
        y += headerH

        table.rows.forEachIndexed { rowIndex, row ->
            val layouts = (0 until cols).map { i ->
                tableCell(
                    row.getOrElse(i) { "" },
                    ReportTableLayout.BODY_SIZE,
                    bold = false,
                    width = innerWidths[i],
                    align = alignOf(table, i)
                )
            }
            val rowH = maxOf(ROW_H, layouts.maxOf { it.height } + CELL_V_PAD * 2)
            // Never split a row across pages: move the whole row to the next page.
            if (y + rowH > bottom) {
                newPage()
                y = cursor.y
                drawHeaderRow(y)
                y += headerH
            }
            if (drawNow()) {
                val c = canvas!!
                if (rowIndex % 2 == 1) {
                    c.drawRect(MARGIN, y, MARGIN + contentWidth, y + rowH, paint(1f, ZEBRA))
                }
                layouts.forEachIndexed { i, layout ->
                    drawLayoutAt(c, layout, colX(colWidths, i) + 6f, y + (rowH - layout.height) / 2f)
                }
                strokeRow(c, y, rowH)
            }
            y += rowH
        }
        // Bottom border of the table
        if (drawNow()) {
            val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
            canvas!!.drawLine(MARGIN, y, MARGIN + contentWidth, y, lp)
        }
        return y
    }

    private fun strokeRow(canvas: Canvas, top: Float, height: Float = ROW_H) {
        val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.6f }
        canvas.drawRect(MARGIN, top, MARGIN + contentWidth, top + height, lp)
    }

    private fun drawChart(canvas: Canvas, top: Float, chart: ChartSection) {
        canvas.drawText(chart.title, MARGIN, top + 13f, paint(12.5f, NAVY_TEXT, bold = true))
        val plotTop = top + 30f
        val plotBottom = top + 140f
        val plotH = plotBottom - plotTop
        // Non-finite values (NaN) mark periods with nothing recorded: they get a
        // label but no bar and no value text.
        val maxValue = chart.values.filter { it.isFinite() }.maxOrNull() ?: 0.0
        val n = chart.values.size.coerceAtLeast(1)
        val slotW = contentWidth / n
        val barW = minOf(slotW * 0.55f, 54f)
        val valuePaint = paint(9f, NAVY_TEXT, bold = true)
        val labelPaint = paint(8.5f, MUTED)
        // baseline
        val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
        canvas.drawLine(MARGIN, plotBottom, MARGIN + contentWidth, plotBottom, lp)
        chart.values.forEachIndexed { i, value ->
            val cx = MARGIN + slotW * i + slotW / 2
            if (value.isFinite()) {
                val frac = if (maxValue <= 0.0) 0f else (value / maxValue).toFloat()
                val barH = plotH * frac
                val isBest = maxValue > 0.0 && value == maxValue
                val fill = paint(1f, if (isBest) GOLD else NAVY)
                canvas.drawRoundRect(
                    RectF(cx - barW / 2, plotBottom - barH, cx + barW / 2, plotBottom),
                    4f, 4f, fill
                )
                val vText = formatChartValue(value)
                canvas.drawText(vText, cx - valuePaint.measureText(vText) / 2, plotBottom - barH - 5f, valuePaint)
            }
            val label = chart.labels.getOrElse(i) { "" }
            val ellipsized = ellipsize(label, labelPaint, slotW - 4f)
            canvas.drawText(ellipsized, cx - labelPaint.measureText(ellipsized) / 2, plotBottom + 14f, labelPaint)
        }
    }

    private fun formatChartValue(v: Double): String =
        if (v == v.toInt().toDouble()) v.toInt().toString() else "%.1f".format(v)

    // ---------- helpers ----------

    private val ROW_H = 20f

    private fun alignOf(table: TableSection, i: Int): CellAlign =
        table.aligns?.getOrNull(i) ?: CellAlign.LEFT

    private fun colX(widths: List<Float>, index: Int): Float {
        var x = MARGIN
        for (i in 0 until index) x += widths.getOrElse(i) { 0f }
        return x
    }

    private fun drawLayoutAt(canvas: Canvas, layout: StaticLayout, x: Float, top: Float) {
        canvas.save()
        canvas.translate(x, top)
        layout.draw(canvas)
        canvas.restore()
    }

    /** Centred wrapped layout spanning the full content width. */
    private fun centeredLayout(text: String, color: Int, size: Float, bold: Boolean): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.SANS_SERIF
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(1.5f, 1.05f)
            .build()
    }

    private fun ellipsize(text: String, p: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || p.measureText(text) <= maxWidth) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > maxWidth) {
            t = t.dropLast(1)
        }
        return if (t.isEmpty()) "…" else "$t…"
    }

    private fun makeLayout(
        text: String,
        color: Int,
        sizeSp: Float,
        widthPx: Int = contentWidth.toInt(),
        bold: Boolean = false
    ): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizeSp
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.SANS_SERIF
        }
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, tp, widthPx)
        builder.setAlignment(Layout.Alignment.ALIGN_NORMAL)
        builder.setLineSpacing(2f, 1.05f)
        return builder.build()
    }

    private fun drawCentered(canvas: Canvas, text: String, cx: Float, baseline: Float, p: Paint) {
        canvas.drawText(text, cx - p.measureText(text) / 2, baseline, p)
    }

    private fun drawRule(canvas: Canvas, y: Float, color: Int, thickness: Float) {
        canvas.drawRect(MARGIN, y, MARGIN + contentWidth, y + thickness, paint(1f, color))
    }
}
