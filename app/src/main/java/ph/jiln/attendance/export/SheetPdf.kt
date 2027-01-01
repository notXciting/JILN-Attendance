package ph.jiln.attendance.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/**
 * Draws the attendance sheet page (936 × 612 pt, landscape letter/DOCX
 * geometry) on a native Android canvas. Shared by the on-screen preview, the
 * Print adapter and the PDF writer so all three match the DOCX export.
 */
object SheetRenderer {

    const val PAGE_WIDTH_PT = 936f
    const val PAGE_HEIGHT_PT = 612f

    private val NAVY = 0xFF0B1A3A.toInt()
    private val NAVY_HEADER = 0xFF001F5B.toInt()
    private val GOLD_RULE = 0xFFD9BF6A.toInt()
    private val BORDER = 0xFFB8C4D6.toInt()
    private val HEADER_BLUE = 0xFFD3DEEF.toInt()
    private val SUB_HEADER = 0xFFE4EBF6.toInt()
    private val FT_GOLD = 0xFFF4EBC4.toInt()
    private val ROW_ALT = 0xFFF7F9FC.toInt()
    private val ROW_PALE = 0xFFEEF2F8.toInt()
    private val INK = 0xFF1A1A1A.toInt()
    private val BLACK = 0xFF000000.toInt()
    /** Grey for the muted "(removed)" mark after a removed member's name. */
    private val MUTED = 0xFF808080.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()

    /**
     * Draws one page. [widthPx] is the canvas width in pixels the page should
     * fill; everything is scaled from the 936-unit page accordingly.
     */
    fun drawPage(
        canvas: Canvas,
        widthPx: Float,
        rows: List<SheetRow>,
        period: ExportPeriod,
        startNumber: Int,
        logo: Bitmap?
    ) {
        val scale = widthPx / PAGE_WIDTH_PT
        val save = canvas.save()
        canvas.scale(scale, scale)

        val isWeekly = period is ExportPeriod.Weekly
        val weeklyPeriod = period as? ExportPeriod.Weekly

        fun paint(sizePt: Float, bold: Boolean = false, color: Int = BLACK, align: Paint.Align = Paint.Align.LEFT): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = sizePt
                this.color = color
                textAlign = align
                typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                else Typeface.SANS_SERIF
            }

        fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {
            val p = Paint().apply { style = Paint.Style.FILL; this.color = color }
            canvas.drawRect(x, y, x + w, y + h, p)
        }

        fun strokeRect(x: Float, y: Float, w: Float, h: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = BORDER
                style = Paint.Style.STROKE
                strokeWidth = 0.6f
            }
            canvas.drawRect(x, y, x + w, y + h, p)
        }

        fun drawTextCentered(text: String, cx: Float, baseline: Float, sizePt: Float, bold: Boolean, color: Int) {
            canvas.drawText(text, cx, baseline, paint(sizePt, bold, color, Paint.Align.CENTER))
        }

        fun drawTextLeft(text: String, x: Float, baseline: Float, sizePt: Float, bold: Boolean, color: Int) {
            canvas.drawText(text, x, baseline, paint(sizePt, bold, color, Paint.Align.LEFT))
        }

        // Width measuring + fitted drawing for text that must not be cut off:
        // the font shrinks first, then the text wraps inside its cell.
        val fitMeasure = SheetTextFit.Measure { text, size, bold ->
            paint(size, bold, BLACK, Paint.Align.LEFT).measureText(text)
        }

        fun drawFittedLeft(
            text: String,
            x: Float,
            cellTop: Float,
            cellHeight: Float,
            width: Float,
            sizes: List<Float>,
            maxLines: Int,
            color: Int,
            mutedSuffix: String? = null
        ) {
            val fitted = SheetTextFit.fit(text, width, cellHeight, sizes, maxLines, false, fitMeasure)
            val p = paint(fitted.size, false, color, Paint.Align.LEFT)
            val mutedPaint = mutedSuffix?.let { paint(fitted.size, false, MUTED, Paint.Align.LEFT) }
            val startTop = cellTop + (cellHeight - fitted.height) / 2f
            fitted.lines.forEachIndexed { i, line ->
                val y = startTop + fitted.size * 0.86f + i * fitted.lineHeight
                val markIndex = if (mutedPaint != null) line.indexOf(mutedSuffix!!) else -1
                if (markIndex >= 0) {
                    val prefix = line.substring(0, markIndex)
                    val head = prefix.trimEnd()
                    if (head.isNotEmpty()) canvas.drawText(head, x, y, p)
                    canvas.drawText(mutedSuffix!!, x + p.measureText(prefix), y, mutedPaint!!)
                } else {
                    canvas.drawText(line, x, y, p)
                }
            }
        }

        /** Same fitting as [drawFittedLeft], but every line is centred on [cx] (phone column). */
        fun drawFittedCentered(
            text: String,
            cx: Float,
            cellTop: Float,
            cellHeight: Float,
            width: Float,
            sizes: List<Float>,
            maxLines: Int,
            color: Int
        ) {
            val fitted = SheetTextFit.fit(text, width, cellHeight, sizes, maxLines, false, fitMeasure)
            val p = paint(fitted.size, false, color, Paint.Align.CENTER)
            val startTop = cellTop + (cellHeight - fitted.height) / 2f
            fitted.lines.forEachIndexed { i, line ->
                canvas.drawText(line, cx, startTop + fitted.size * 0.86f + i * fitted.lineHeight, p)
            }
        }
        // Page
        fillRect(0f, 0f, PAGE_WIDTH_PT, PAGE_HEIGHT_PT, WHITE)

        // Logo (docx render box: 334.88, 21.5, 266.25 x 51.75)
        logo?.let { bmp ->
            val dst = RectF(334f, 21f, 334f + 267f, 21f + 52f)
            canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        }

        // Gold rule under logo
        fillRect(34.56f, 77.18f, 866.98f, 1.44f, GOLD_RULE)

        // Period line: shrinks, then wraps onto two lines, rather than running
        // past the page edge when the location name is long.
        val headingFit = SheetTextFit.fit(
            text = period.heading, maxWidth = 890f, maxHeight = 21f,
            sizes = listOf(13f, 12f, 11f, 10f, 9f, 8.5f, 8f), maxLines = 2, bold = true,
            measure = fitMeasure
        )
        val headingPaint = paint(headingFit.size, true, NAVY_HEADER, Paint.Align.CENTER)
        val headingTop = if (headingFit.lines.size == 1) 94f - headingFit.size * 0.86f else 80.5f
        headingFit.lines.forEachIndexed { i, line ->
            canvas.drawText(line, 468f, headingTop + headingFit.size * 0.86f + i * headingFit.lineHeight, headingPaint)
        }
        // Column geometry
        val colX = mutableListOf<Float>()
        var acc = 36f
        for (tw in SHEET_COLUMN_TWIPS) {
            colX += acc
            acc += tw / 20f
        }
        val tableRight = acc
        fun colCenter(i: Int): Float = colX[i] + SHEET_COLUMN_TWIPS[i] / 40f
        fun spanCenter(from: Int, to: Int): Float = (colX[from] + (colX[to] + SHEET_COLUMN_TWIPS[to] / 20f)) / 2f

        val header1Top = 101.66f
        val header1H = 18.96f
        val header2Top = header1Top + header1H
        val header2H = 17.40f
        val dataTop = header2Top + header2H
        val dataRowH = 17.52f

        // Header row 1 fill + merged borders
        fillRect(36f, header1Top, tableRight - 36f, header1H, HEADER_BLUE)
        val header1Spans = listOf(0 to 0, 1 to 1, 2 to 6, 7 to 7, 8 to 8, 9 to 9, 10 to 16)
        for ((a, b) in header1Spans) {
            val x2 = colX[b] + SHEET_COLUMN_TWIPS[b] / 20f
            strokeRect(colX[a], header1Top, x2 - colX[a], header1H)
        }
        val header1Baseline = header1Top + header1H / 2f + 3.2f
        drawTextCentered("NO.", colCenter(0), header1Baseline, 8f, true, NAVY)
        drawTextCentered("NAME", colCenter(1), header1Baseline, 10f, true, NAVY)
        drawTextCentered(
            if (isWeekly) "ATTENDANCE" else "WEEK",
            spanCenter(2, 6), header1Baseline - 1f, 8.5f, true, NAVY
        )
        drawTextCentered("CELLPHONE NO.", colCenter(7), header1Baseline, 8f, true, NAVY)
        drawTextCentered("BIRTHDATE", colCenter(8), header1Baseline, 8f, true, NAVY)
        drawTextCentered("AGE", colCenter(9), header1Baseline, 8f, true, NAVY)
        drawTextCentered("PROFILE", spanCenter(10, 16), header1Baseline - 1f, 8.5f, true, NAVY)

        // Header row 2
        fillRect(36f, header2Top, tableRight - 36f, header2H, WHITE)
        val subBaseline = header2Top + header2H / 2f + 3.2f
        val weekRight = colX[6] + SHEET_COLUMN_TWIPS[6] / 20f
        if (isWeekly) {
            fillRect(colX[2], header2Top, weekRight - colX[2], header2H, SUB_HEADER)
            drawTextCentered(weeklyPeriod?.shortWeekLabel ?: "", spanCenter(2, 6), subBaseline, 8f, true, NAVY)
        } else {
            for (i in 2..6) {
                fillRect(colX[i], header2Top, SHEET_COLUMN_TWIPS[i] / 20f, header2H, SUB_HEADER)
                drawTextCentered((i - 1).toString(), colCenter(i), subBaseline, 8f, true, NAVY)
            }
        }
        val profileLabels = listOf("M", "W", "YA", "KKB", "KIDS", "FT", "VISIT")
        for (j in profileLabels.indices) {
            val i = 10 + j
            val fill = if (j >= 5) FT_GOLD else SUB_HEADER
            fillRect(colX[i], header2Top, SHEET_COLUMN_TWIPS[i] / 20f, header2H, fill)
            drawTextCentered(profileLabels[j], colCenter(i), subBaseline, 8f, true, NAVY)
        }
        for (i in 0..16) {
            if (isWeekly && i in 3..6) continue
            if (isWeekly && i == 2) {
                strokeRect(colX[2], header2Top, weekRight - colX[2], header2H)
            } else {
                strokeRect(colX[i], header2Top, SHEET_COLUMN_TWIPS[i] / 20f, header2H)
            }
        }

        // Data rows (always 24 slots)
        for (slot in 0 until AttendanceSheetBuilder.ROWS_PER_PAGE) {
            val globalIndex = (startNumber - 1) + slot
            val top = dataTop + slot * dataRowH
            val baseline = top + dataRowH / 2f + 4f
            val baseFill = if (globalIndex % 2 == 0) WHITE else ROW_ALT
            fillRect(36f, top, tableRight - 36f, dataRowH, baseFill)
            fillRect(colX[0], top, SHEET_COLUMN_TWIPS[0] / 20f, dataRowH, ROW_PALE)
            val wr = colX[6] + SHEET_COLUMN_TWIPS[6] / 20f
            for (i in 0..16) {
                if (isWeekly && i in 3..6) continue
                if (isWeekly && i == 2) {
                    strokeRect(colX[2], top, wr - colX[2], dataRowH)
                } else {
                    strokeRect(colX[i], top, SHEET_COLUMN_TWIPS[i] / 20f, dataRowH)
                }
            }
            drawTextCentered((globalIndex + 1).toString(), colCenter(0), baseline, 11f, true, NAVY)

            val row = rows.getOrNull(slot) ?: continue
            // Name: shrinks and wraps inside the NAME cell (never cut off).
            drawFittedLeft(
                text = sheetDisplayName(row, period.showRemovedLabel),
                x = colX[1] + 5f,
                cellTop = top,
                cellHeight = dataRowH,
                width = SHEET_COLUMN_TWIPS[1] / 20f - 10f,
                sizes = listOf(11f, 10.5f, 10f, 9.5f, 9f, 8.5f, 8f, 7.5f, 7f, 6.5f),
                maxLines = 2,
                color = BLACK,
                mutedSuffix = if (row.isRemoved && period.showRemovedLabel) SHEET_REMOVED_MARK else null
            )
            if (isWeekly) {
                drawTextCentered("✓", spanCenter(2, 6), baseline, 12f, true, NAVY)
            } else {
                for (week in row.attendedWeeks) {
                    if (week in 1..5) {
                        drawTextCentered("✓", colCenter(1 + week), baseline, 12f, true, NAVY)
                    }
                }
            }
            // Phone number is centred in its column, matching birthdate and age.
            if (row.phone.isNotEmpty()) {
                drawFittedCentered(
                    text = row.phone,
                    cx = colCenter(7),
                    cellTop = top,
                    cellHeight = dataRowH,
                    width = SHEET_COLUMN_TWIPS[7] / 20f - 8f,
                    sizes = listOf(10f, 9.5f, 9f, 8.5f, 8f, 7.5f, 7f),
                    maxLines = 2,
                    color = BLACK
                )
            }
            if (row.birthdateText.isNotEmpty()) {
                drawTextCentered(row.birthdateText, colCenter(8), baseline, 9.5f, false, BLACK)
            }
            row.age?.let {
                drawTextCentered(it.toString(), colCenter(9), baseline, 10f, false, BLACK)
            }
            drawTextCentered("✓", colCenter(10 + row.profile.ordinal), baseline, 12f, true, NAVY)
            row.secondaryProfile?.let { secondary ->
                if (secondary != row.profile) {
                    drawTextCentered("✓", colCenter(10 + secondary.ordinal), baseline, 12f, true, NAVY)
                }
            }
        }

        // NOTES footer
        val notesTop = dataTop + AttendanceSheetBuilder.ROWS_PER_PAGE * dataRowH + 6.64f
        val lineH = 9.84f
        fillRect(44.52f, notesTop, tableRight + 0.66f - 44.52f, lineH, ROW_PALE)
        fillRect(44.52f, notesTop + lineH, tableRight + 0.66f - 44.52f, lineH, ROW_PALE)
        fillRect(33.6f, notesTop, 3f, lineH * 2, NAVY_HEADER)

        fun drawMixed(startX: Float, baseline: Float, segments: List<Pair<Boolean, String>>) {
            var x = startX
            for ((bold, text) in segments) {
                val p = paint(8.5f, bold, if (bold) NAVY else INK, Paint.Align.LEFT)
                canvas.drawText(text, x, baseline, p)
                x += p.measureText(text)
            }
        }

        drawMixed(
            45.96f, notesTop + 7.6f,
            listOf(
                true to "NOTES:  M",
                false to " = Adult Men (36yrs & Above)     ",
                true to "W",
                false to " = Adult Women (36yrs & above)     ",
                true to "YA",
                false to " = Young Adult (MEN & WOMEN 23-35yrs old)"
            )
        )
        drawMixed(
            45.96f, notesTop + lineH + 7.6f,
            listOf(
                true to "KKB",
                false to " = Young People (13-22yrs old)     ",
                true to "KIDS",
                false to " = Children (3-12yrs old)     ",
                true to "FT",
                false to " = First Timer     ",
                true to "VISIT",
                false to " = Visitors"
            )
        )

        canvas.restoreToCount(save)
    }
}

/** Renders attendance sheet pages to a landscape PDF (936 × 612 pt per page), for Print. */
object SheetPdf {

    fun write(rows: List<SheetRow>, period: ExportPeriod, logo: Bitmap?): ByteArray {
        val pages = AttendanceSheetBuilder.chunkPages(rows)
        val pdf = PdfDocument()
        try {
            for ((index, pageRows) in pages.withIndex()) {
                val info = PdfDocument.PageInfo.Builder(
                    SheetRenderer.PAGE_WIDTH_PT.toInt(),
                    SheetRenderer.PAGE_HEIGHT_PT.toInt(),
                    index + 1
                ).create()
                val page = pdf.startPage(info)
                SheetRenderer.drawPage(
                    canvas = page.canvas,
                    widthPx = SheetRenderer.PAGE_WIDTH_PT,
                    rows = pageRows,
                    period = period,
                    startNumber = index * AttendanceSheetBuilder.ROWS_PER_PAGE + 1,
                    logo = logo
                )
                pdf.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            return out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    fun pageCount(rows: List<SheetRow>): Int = AttendanceSheetBuilder.chunkPages(rows).size
}

/** Used by ExportPreviewScreen to decide how many pages the print adapter reports. */
internal fun sheetPageRect(): Rect = Rect(0, 0, SheetRenderer.PAGE_WIDTH_PT.toInt(), SheetRenderer.PAGE_HEIGHT_PT.toInt())
