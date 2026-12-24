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
 * Draws a [ReportDocument] onto A4 portrait pages (595 x 842 pt).
 *
 * One deterministic layout walk drives both measuring ([pageCount]) and
 * drawing ([drawPage]): the same cursor logic runs in both modes, and in
 * draw mode only the target page receives ink. The PDF writer and the
 * on-screen preview therefore always paginate identically.
 */
class ReportPainter(
    private val document: ReportDocument,
    private val logo: Bitmap? = null
) {

    companion object {
        const val PAGE_WIDTH = 595f
        const val PAGE_HEIGHT = 842f
        private const val MARGIN = 42f
        private const val CONTENT_W = PAGE_WIDTH - MARGIN * 2
        private const val TOP = 36f
        private const val BOTTOM = PAGE_HEIGHT - 48f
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
    }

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
            if (cursor.y + height > BOTTOM) newPage()
        }

        // ---- first-page header ----
        if (cursor.page == 0) {
            cursor.y = drawFirstHeader(canvas?.takeIf { targetPage == 0 }, cursor.y)
        }
        if (drawNow() && cursor.page == 0 && targetPage == 0) {
            // header already drawn above via canvas branch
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
                    val layout = makeLayout(section.text, BODY, 10.5f)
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
            val layout = makeLayout(footnote, MUTED, 9f)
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
            ensureSpace(42f)
            if (drawNow()) {
                canvas!!.drawText("What the numbers mean", MARGIN, cursor.y + 13f, paint(12.5f, NAVY_TEXT, bold = true))
            }
            cursor.y += 22f
            val termW = 150f
            for (entry in document.glossary) {
                val termLayout = makeLayout(entry.term, NAVY_TEXT, 9.5f, termW.toInt(), bold = true)
                val meaningLayout = makeLayout(entry.meaning, BODY, 9.5f, (CONTENT_W - termW - 10f).toInt())
                val h = maxOf(termLayout.height, meaningLayout.height).toFloat() + 4f
                ensureSpace(h)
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
                    RectF((PAGE_WIDTH - w) / 2, y, (PAGE_WIDTH + w) / 2, y + h),
                    paint(1f, NAVY)
                )
            }
            y += h + 8f
        }
        if (canvas != null) drawRule(canvas, y, GOLD, 1.6f)
        y += 10f
        if (canvas != null) {
            drawCentered(canvas, document.title, PAGE_WIDTH / 2, y + 18f, paint(19f, NAVY_TEXT, bold = true))
        }
        y += 26f
        // Subtitles wrap onto up to two centred lines (e.g. the long Follow-up
        // subtitle) instead of being cut off at the page edge.
        val subPaint = paint(
            fittedTextSize(document.subtitle, 11.5f, 9f, CONTENT_W, bold = false),
            MUTED
        )
        val subLayout = android.text.StaticLayout.Builder
            .obtain(
                document.subtitle, 0, document.subtitle.length,
                android.text.TextPaint(subPaint), CONTENT_W.toInt()
            )
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 1f)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        if (canvas != null) {
            canvas.save()
            canvas.translate(MARGIN, y + 2f)
            subLayout.draw(canvas)
            canvas.restore()
        }
        y += subLayout.height + 4f
        if (canvas != null) {
            drawCentered(canvas, generatedText, PAGE_WIDTH / 2, y + 10f, paint(9f, MUTED))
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
            canvas.drawText(continued, PAGE_WIDTH - MARGIN - right.measureText(continued), cursor.y + 11f, right)
        }
        cursor.y += 18f
        if (canvas != null) drawRule(canvas, cursor.y, GOLD, 1.2f)
        cursor.y += 14f
    }

    private fun drawFooter(canvas: Canvas, page: Int) {
        val y = PAGE_HEIGHT - 36f
        drawRule(canvas, y - 8f, BORDER, 0.8f)
        val p = paint(9f, MUTED)
        val leftText = document.locationLabel?.takeIf { it.isNotBlank() }
            ?.let { "JILN Attendance · $it" } ?: "JILN Attendance"
        val pageText = "Page ${page + 1} of ${pageCount()}"
        val leftMax = (PAGE_WIDTH - 2 * MARGIN - p.measureText(pageText) - 12f).coerceAtLeast(0f)
        canvas.drawText(ellipsize(leftText, p, leftMax), MARGIN, y + 4f, p)
        canvas.drawText(pageText, PAGE_WIDTH - MARGIN - p.measureText(pageText), y + 4f, p)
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
        val probe = KpiGrid.layout(section.items.size, CONTENT_W, MARGIN, originY)
        val plans = section.items.mapIndexed { index, kpi ->
            val tile = probe[index]
            val innerW = (tile.width - 16f).coerceAtLeast(24f)
            val labelUpper = kpi.label.uppercase(Locale.US)
            val labelSize = fittedTextSize(labelUpper, 7.5f, 6.2f, innerW, bold = true)
            val wraps = paint(6.2f, MUTED, bold = true).measureText(labelUpper) > innerW
            val lines = if (wraps) wrapLabel(labelUpper, 7f, innerW) else listOf(labelUpper)
            val valueSize = fittedTextSize(kpi.value, 14f, 9f, innerW, bold = true)
            val value = if (paint(9f, NAVY_TEXT, bold = true).measureText(kpi.value) > innerW) {
                ellipsize(kpi.value, paint(9f, NAVY_TEXT, bold = true), innerW)
            } else kpi.value
            KpiPlan(tile, lines, if (wraps) 7f else labelSize, value, valueSize)
        }
        val tall = plans.any { it.labelLines.size > 1 }
        if (!tall) return plans
        val height = KpiGrid.TALL_TILE_HEIGHT
        val relaid = KpiGrid.layout(section.items.size, CONTENT_W, MARGIN, plans.firstOrNull()?.tile?.y ?: 0f, height)
        return plans.mapIndexed { index, plan -> plan.copy(tile = relaid[index]) }
    }

    private fun fittedTextSize(text: String, maxSize: Float, minSize: Float, maxWidth: Float, bold: Boolean): Float {
        if (maxWidth <= 0f || text.isEmpty()) return maxSize
        val measured = paint(maxSize, NAVY_TEXT, bold).measureText(text)
        if (measured <= maxWidth) return maxSize
        return (maxSize * maxWidth / measured).coerceAtLeast(minSize)
    }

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
                current = if (p.measureText(word) > maxWidth) ellipsize(word, p, maxWidth) else word
            }
        }
        if (current.isNotEmpty()) lines += current
        if (lines.size <= 2) return lines
        val merged = (lines.drop(1).joinToString(" "))
        return listOf(lines.first(), ellipsize(merged, p, maxWidth))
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

    private fun drawTable(
        table: TableSection,
        canvas: Canvas?,
        targetPage: Int,
        cursor: Cursor,
        newPage: () -> Unit
    ): Float {
        val colWidths = columnWidths(table)
        var y = cursor.y

        fun drawNow() = canvas != null && cursor.page == targetPage

        fun drawHeaderRow(top: Float) {
            if (!drawNow()) return
            val c = canvas!!
            val fill = paint(1f, HEADER_FILL)
            c.drawRect(MARGIN, top, MARGIN + CONTENT_W, top + ROW_H, fill)
            table.headers.forEachIndexed { i, header ->
                val maxW = colWidths[i] - 12f
                // Dense tables (8+ columns) shrink the header instead of
                // ellipsizing it, so short headers like "Present" stay whole.
                val size = fittedTextSize(header, 9.5f, 7f, maxW, bold = true)
                val hp = paint(size, NAVY_TEXT, bold = true)
                drawCell(c, ellipsize(header, hp, maxW), colX(colWidths, i) + 6f, top, maxW, hp, alignOf(table, i))
            }
            strokeRow(c, top)
        }

        table.title?.let { title ->
            if (y + 24f > BOTTOM) { newPage(); y = cursor.y }
            if (drawNow()) {
                canvas!!.drawText(title, MARGIN, y + 13f, paint(12.5f, NAVY_TEXT, bold = true))
            }
            y += 20f
        }

        if (y + ROW_H > BOTTOM) { newPage(); y = cursor.y }
        drawHeaderRow(y)
        y += ROW_H

        table.rows.forEachIndexed { rowIndex, row ->
            if (y + ROW_H > BOTTOM) {
                newPage()
                y = cursor.y
                drawHeaderRow(y)
                y += ROW_H
            }
            if (drawNow()) {
                val c = canvas!!
                if (rowIndex % 2 == 1) {
                    c.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + ROW_H, paint(1f, ZEBRA))
                }
                row.forEachIndexed { i, cell ->
                    val align = alignOf(table, i)
                    val maxW = colWidths.getOrElse(i) { 80f } - 12f
                    // Dense tables shrink long cells (names, full dates)
                    // down to 8 pt instead of cutting them off.
                    val size = fittedTextSize(cell, 10f, 8f, maxW, bold = false)
                    val cellPaint = paint(size, BODY)
                    drawCell(c, ellipsize(cell, cellPaint, maxW), colX(colWidths, i) + 6f, y, maxW, cellPaint, align)
                }
                strokeRow(c, y)
            }
            y += ROW_H
        }
        // Bottom border of the table
        if (drawNow()) {
            val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
            canvas!!.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, lp)
        }
        return y
    }

    private fun strokeRow(canvas: Canvas, top: Float) {
        val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.6f }
        canvas.drawRect(MARGIN, top, MARGIN + CONTENT_W, top + ROW_H, lp)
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
        val slotW = CONTENT_W / n
        val barW = minOf(slotW * 0.55f, 54f)
        val valuePaint = paint(9f, NAVY_TEXT, bold = true)
        val labelPaint = paint(8.5f, MUTED)
        // baseline
        val lp = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
        canvas.drawLine(MARGIN, plotBottom, MARGIN + CONTENT_W, plotBottom, lp)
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

    private fun columnWidths(table: TableSection): List<Float> {
        val weights = table.columnWeights
        val count = table.headers.size
        if (weights == null || weights.size != count || weights.sum() <= 0f) {
            return List(count) { CONTENT_W / count }
        }
        val total = weights.sum()
        return weights.map { CONTENT_W * it / total }
    }

    private fun colX(widths: List<Float>, index: Int): Float {
        var x = MARGIN
        for (i in 0 until index) x += widths.getOrElse(i) { 0f }
        return x
    }

    private fun drawCell(
        canvas: Canvas,
        text: String,
        x: Float,
        top: Float,
        width: Float,
        p: Paint,
        align: CellAlign
    ) {
        val textW = p.measureText(text)
        val tx = when (align) {
            CellAlign.LEFT -> x
            CellAlign.CENTER -> x + (width - textW) / 2
            CellAlign.RIGHT -> x + width - textW
        }
        canvas.drawText(text, tx, top + ROW_H / 2 + p.textSize * 0.35f, p)
    }

    private fun ellipsize(text: String, p: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || p.measureText(text) <= maxWidth) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > maxWidth) {
            t = t.dropLast(1)
        }
        return if (t.isEmpty()) "…" else "$t…"
    }

    private fun makeLayout(text: String, color: Int, sizeSp: Float, widthPx: Int = CONTENT_W.toInt(), bold: Boolean = false): StaticLayout {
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
        canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + thickness, paint(1f, color))
    }
}
