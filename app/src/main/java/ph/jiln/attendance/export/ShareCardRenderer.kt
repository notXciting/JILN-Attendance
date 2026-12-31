package ph.jiln.attendance.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.EngagementSegment
import ph.jiln.attendance.data.Insights
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.TableSection
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One bar on a share card: a short label and a non-negative value. */
data class ShareCardBar(val label: String, val value: Double)

/**
 * Renderer-neutral content of a share card. Built from Pulse insights or a
 * report document; the Android renderer draws it to a 1080 x 1350 PNG.
 * Individual names appear only in [highlights] and only when the user opted
 * in — the card never carries phones, birthdates or notes.
 */
data class ShareCardContent(
    val kicker: String = "JILN ATTENDANCE",
    val title: String,
    val subtitle: String,
    val period: String,
    val kpis: List<Kpi>,
    val barsTitle: String = "",
    val bars: List<ShareCardBar> = emptyList(),
    /** Optional names or rows shown only when the privacy switch allows them. */
    val highlightsTitle: String = "",
    val highlights: List<String> = emptyList(),
    val location: String = "Location",
    val generatedAtMillis: Long,
    /** True when the card carries no individual names at all. */
    val aggregateOnly: Boolean = true
)

/** Pure builders: insights / report document -> share card content. */
object ShareCardBuilder {

    /**
     * Aggregate Pulse card. With [allowNames] false (the default) no member
     * is ever named on the card; with it true, up to three regular attenders
     * from [nameByUuid] are listed under "Regular attenders".
     */
    fun forInsights(
        insights: Insights,
        locationLabel: String,
        allowNames: Boolean = false,
        nameByUuid: Map<String, String> = emptyMap(),
        generatedAtMillis: Long
    ): ShareCardContent {
        val points = insights.trend8.points
        val lastDate = points.lastOrNull()?.let { LocalDate.ofEpochDay(it.dateEpochDay) }
        val period = if (lastDate != null) {
            "Last ${points.size} recorded services · ending ${DateUtils.formatShort(lastDate)}"
        } else {
            "No services recorded yet"
        }
        val avgPresent = insights.trend8.avgPresent?.let { oneDecimal(it) } ?: "—"
        val avgRate = insights.trend8.avgRatePercent?.let { "${kotlin.math.round(it).toInt()}%" } ?: "—"
        val kpis = listOf(
            Kpi("Avg attendance", avgPresent),
            Kpi("Avg rate", avgRate),
            Kpi("Active members", insights.activeMembers.toString())
        )
        val monthFormat = DateTimeFormatter.ofPattern("MMM", Locale.US)
        val bars = insights.months.mapNotNull { point ->
            point.avgPresent?.let { ShareCardBar(monthFormat.format(point.month), it) }
        }
        val names = if (allowNames) {
            insights.segments.firstOrNull { it.segment == EngagementSegment.REGULAR }
                ?.memberUuids.orEmpty()
                .mapNotNull { nameByUuid[it] }
                .sorted()
                .take(3)
        } else emptyList()
        return ShareCardContent(
            title = "Attendance Pulse",
            subtitle = insights.headline,
            period = period,
            kpis = kpis,
            barsTitle = "Average attendance by month",
            bars = bars,
            highlightsTitle = "Regular attenders",
            highlights = names,
            location = locationLabel.ifBlank { "Location" },
            generatedAtMillis = generatedAtMillis,
            aggregateOnly = names.isEmpty()
        )
    }

    /**
     * Card for a built report document: its title, first KPI row and first
     * chart. Names are taken from the first table's first column only for
     * people-listing reports and only with [allowNames].
     */
    fun forReport(
        document: ReportDocument,
        locationLabel: String,
        allowNames: Boolean = false,
        generatedAtMillis: Long
    ): ShareCardContent {
        val kpis = document.sections.filterIsInstance<KpiSection>().firstOrNull()?.items.orEmpty().take(4)
        val chart = document.sections.filterIsInstance<ChartSection>().firstOrNull()
        val bars = chart?.let { section ->
            section.labels.zip(section.values).mapNotNull { (label, value) ->
                if (value.isFinite() && value >= 0.0) ShareCardBar(label, value) else null
            }
        }.orEmpty().takeLast(12)
        val names = if (allowNames && document.kind in PEOPLE_LISTING) {
            document.sections.filterIsInstance<TableSection>().firstOrNull()
                ?.rows.orEmpty()
                .mapNotNull { it.firstOrNull()?.trim()?.takeIf { cell -> cell.isNotEmpty() && !cell.all { ch -> ch.isDigit() || ch == '.' } } }
                .distinct()
                .take(3)
        } else emptyList()
        return ShareCardContent(
            title = document.title,
            subtitle = document.subtitle,
            period = "",
            kpis = kpis,
            barsTitle = chart?.title ?: "",
            bars = bars,
            highlightsTitle = "Highlights",
            highlights = names,
            location = locationLabel.ifBlank { "Location" },
            generatedAtMillis = generatedAtMillis,
            aggregateOnly = names.isEmpty()
        )
    }

    /**
     * Which report previews offer a share card (5.2.4). The card is a picture
     * for a group chat, so it is only offered on the reports that tell a
     * trend story: Attendance Trends, Overall Attendance Report and Annual
     * Yearbook. Operational and people-listing reports (Monthly Attendance
     * Summary, Sunday Service Report, Roster, Follow-up, Member Attendance
     * Summary, Care Status, Birthday Calendar, Data Quality, Gathering &
     * Service Summary, First-Timer & Retention) no longer show the card
     * icon; their preview keeps Print and Share for the actual report.
     */
    private val CARD_KINDS: Set<ReportKind> = setOf(
        ReportKind.TRENDS,
        ReportKind.OVERALL,
        ReportKind.ANNUAL_YEARBOOK
    )

    fun supports(kind: ReportKind): Boolean = kind in CARD_KINDS

    private val PEOPLE_LISTING = setOf(
        ReportKind.ROSTER,
        ReportKind.FOLLOW_UP,
        ReportKind.MEMBER_ATTENDANCE_SUMMARY,
        ReportKind.FIRST_TIMER_RETENTION,
        ReportKind.BIRTHDAY_CALENDAR,
        ReportKind.CARE_STATUS
    )

    private fun oneDecimal(value: Double): String =
        if (kotlin.math.abs(value - kotlin.math.round(value)) < 0.05) kotlin.math.round(value).toInt().toString()
        else "%.1f".format(Locale.US, value)
}

/** What the renderer will draw below the tiles: chart height and name lines. */
data class ShareCardPlan(
    /** Height of the bar chart in card pixels; 0 when the chart is skipped. */
    val chartHeight: Float,
    /** How many highlight (name) lines are drawn; 0 when there are none. */
    val highlightLines: Int
)

/**
 * Pure layout arithmetic for a share card, kept free of Android types so it can
 * be unit-tested. When names are allowed they always get their space: the bar
 * chart shrinks (and, only when it cannot shrink any further, drops) so an
 * opt-in name is never silently left off the card.
 */
object ShareCardPlanner {

    const val FOOTER_HEIGHT = 170f
    const val CHART_TITLE_HEIGHT = 70f
    const val CHART_AXIS_HEIGHT = 78f
    const val CHART_MIN_HEIGHT = 100f
    const val CHART_MAX_HEIGHT = 230f
    const val HIGHLIGHT_TITLE_HEIGHT = 46f
    const val HIGHLIGHT_LINE_HEIGHT = 44f
    const val HIGHLIGHT_GAP = 14f
    const val MAX_HIGHLIGHTS = 4

    fun footerTop(cardHeight: Int): Float = cardHeight - FOOTER_HEIGHT

    fun plan(
        top: Float,
        footerTop: Float,
        hasBars: Boolean,
        barsTitle: String,
        highlights: Int,
        hasHighlightsTitle: Boolean = true
    ): ShareCardPlan {
        val room = (footerTop - top).coerceAtLeast(0f)
        val wanted = highlights.coerceIn(0, MAX_HIGHLIGHTS)
        val canChart = hasBars && barsTitle.isNotBlank()
        if (wanted == 0) {
            val chart = if (canChart) {
                (room - CHART_TITLE_HEIGHT - CHART_AXIS_HEIGHT).coerceIn(0f, CHART_MAX_HEIGHT)
            } else 0f
            return ShareCardPlan(if (chart >= CHART_MIN_HEIGHT) chart else 0f, 0)
        }
        val titleH = if (hasHighlightsTitle) HIGHLIGHT_TITLE_HEIGHT else 0f
        val namesNeeded = titleH + wanted * HIGHLIGHT_LINE_HEIGHT + HIGHLIGHT_GAP
        var chart = 0f
        if (canChart) {
            val forChart = room - namesNeeded - CHART_TITLE_HEIGHT - CHART_AXIS_HEIGHT
            if (forChart >= CHART_MIN_HEIGHT) chart = forChart.coerceAtMost(CHART_MAX_HEIGHT)
        }
        val chartUsed = if (chart > 0f) CHART_TITLE_HEIGHT + chart + CHART_AXIS_HEIGHT else 0f
        var lines = ((room - chartUsed - titleH - HIGHLIGHT_GAP) / HIGHLIGHT_LINE_HEIGHT).toInt()
        if (lines <= 0 && chart > 0f) {
            // Names matter more than the chart: drop it so they still appear.
            chart = 0f
            lines = ((room - titleH - HIGHLIGHT_GAP) / HIGHLIGHT_LINE_HEIGHT).toInt()
        }
        return ShareCardPlan(chart, lines.coerceIn(0, wanted))
    }
}

/** Draws a [ShareCardContent] to a 1080 x 1350 PNG with Android Canvas. */
object ShareCardRenderer {

    const val WIDTH = 1080
    const val HEIGHT = 1350

    private const val PAD = 84f
    private const val MARGIN = 84f

    private const val HEADER_HEIGHT = 250f
    private const val GOLD_HEIGHT = 8f
    private const val CONTENT_TOP = 322f

    private val NAVY = 0xFF001F5B.toInt()
    private val NAVY_TEXT = 0xFF0B1A3A.toInt()
    private val GOLD = 0xFFC9A227.toInt()
    private val MUTED = 0xFF5A6B8C.toInt()
    private val BODY = 0xFF1A1A1A.toInt()
    private val BORDER = 0xFFB8C4D6.toInt()
    private val TILE = 0xFFF2F5FA.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()

    fun renderPng(content: ShareCardContent, logo: Bitmap? = null): ByteArray {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        draw(canvas, content, logo)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun draw(canvas: Canvas, content: ShareCardContent, logo: Bitmap?) {
        val width = WIDTH.toFloat()
        val contentW = width - PAD * 2
        canvas.drawColor(WHITE)

        // Header band with gold rule.
        canvas.drawRect(0f, 0f, width, HEADER_HEIGHT, fill(NAVY))
        canvas.drawRect(0f, HEADER_HEIGHT, width, HEADER_HEIGHT + GOLD_HEIGHT, fill(GOLD))

        // Logo chip: the wide JILN wordmark keeps its own proportions
        // (never squashed) and sits in a white rounded chip top-right.
        var titleRight = width - MARGIN
        if (logo != null) {
            val ratio = logo.width.toFloat() / logo.height.coerceAtLeast(1).toFloat()
            val logoBoxH = 72f
            var logoW = logoBoxH * ratio
            val maxLogoW = 430f
            if (logoW > maxLogoW) logoW = maxLogoW
            val logoH = logoW / ratio
            val chipPad = 16f
            val chipW = logoW + chipPad * 2
            val chipH = logoH + chipPad * 2
            val chipTop = 38f + (104f - chipH) / 2f
            val chip = RectF(width - MARGIN - chipW, chipTop, width - MARGIN, chipTop + chipH)
            canvas.drawRoundRect(chip, 16f, 16f, fill(WHITE))
            val dst = RectF(
                chip.left + chipPad,
                chip.top + (chipH - logoH) / 2f,
                chip.left + chipPad + logoW,
                chip.top + (chipH - logoH) / 2f + logoH
            )
            canvas.drawBitmap(logo, null, dst, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
            titleRight = chip.left - 28f
        }
        val kicker = text(26f, WHITE, bold = true).apply { letterSpacing = 0.14f }
        canvas.drawText(content.kicker, PAD, 74f, kicker)
        val titleLayout = fitTitle(content.title, (titleRight - PAD).coerceAtLeast(220f), HEADER_HEIGHT - 96f - 14f, WHITE)
        drawLayout(canvas, titleLayout, PAD, 96f)

        var y = CONTENT_TOP
        val footerTop = ShareCardPlanner.footerTop(HEIGHT)

        if (content.subtitle.isNotBlank()) {
            val sub = layout(content.subtitle, 38f, NAVY_TEXT, contentW, bold = true, maxLines = 3)
            drawLayout(canvas, sub, PAD, y)
            y += sub.height + 20f
        }
        if (content.period.isNotBlank()) {
            val period = layout(content.period, 30f, MUTED, contentW, maxLines = 2)
            drawLayout(canvas, period, PAD, y)
            y += period.height + 34f
        }

        // KPI tiles: up to four in one row, labels and values fitted to the tile.
        val tiles = content.kpis.take(4)
        if (tiles.isNotEmpty()) {
            val gap = 20f
            val tileH = 148f
            val cols = tiles.size
            val tileW = (contentW - gap * (cols - 1)) / cols
            for ((index, kpi) in tiles.withIndex()) {
                val left = PAD + index * (tileW + gap)
                val top = y
                val rect = RectF(left, top, left + tileW, top + tileH)
                canvas.drawRoundRect(rect, 20f, 20f, fill(TILE))
                canvas.drawRoundRect(rect, 20f, 20f, stroke(BORDER, 2f))
                val inner = tileW - 32f
                val labelPaint = fittedPaint(kpi.label.uppercase(Locale.US), 21f, 14f, MUTED, inner, bold = true)
                canvas.drawText(ellipsize(kpi.label.uppercase(Locale.US), labelPaint, inner), left + 16f, top + 44f, labelPaint)
                val valuePaint = fittedPaint(kpi.value, 52f, 22f, NAVY_TEXT, inner, bold = true)
                canvas.drawText(ellipsize(kpi.value, valuePaint, inner), left + 16f, top + 112f, valuePaint)
            }
            y += tileH + 40f
        }

        // Bar chart, shrunk to leave room for opt-in names.
        val bars = content.bars.filter { it.value.isFinite() && it.value > 0.0 }.takeLast(12)
        val highlights = content.highlights.take(ShareCardPlanner.MAX_HIGHLIGHTS)
        val plan = ShareCardPlanner.plan(
            top = y,
            footerTop = footerTop,
            hasBars = bars.isNotEmpty(),
            barsTitle = content.barsTitle,
            highlights = highlights.size,
            hasHighlightsTitle = content.highlightsTitle.isNotBlank()
        )
        if (plan.chartHeight > 0f) {
            canvas.drawText(content.barsTitle, PAD, y + 26f, text(30f, NAVY_TEXT, bold = true))
            val chartTop = y + ShareCardPlanner.CHART_TITLE_HEIGHT
            val chartH = plan.chartHeight
            val baseline = chartTop + chartH
            val maxValue = bars.maxOf { it.value }
            val slot = contentW / bars.size
            val barW = (slot * 0.56f).coerceAtLeast(14f)
            val valuePaint = text(24f, NAVY_TEXT, bold = true)
            val labelPaint = text(24f, MUTED)
            for ((index, bar) in bars.withIndex()) {
                val cx = PAD + slot * index + slot / 2f
                val h = (bar.value / maxValue * chartH).toFloat()
                val rect = RectF(cx - barW / 2f, baseline - h, cx + barW / 2f, baseline)
                canvas.drawRoundRect(rect, 10f, 10f, fill(NAVY))
                val valueText = if (bar.value >= 10) kotlin.math.round(bar.value).toInt().toString() else oneDecimal(bar.value)
                val vw = valuePaint.measureText(valueText)
                if (vw < slot - 4f) canvas.drawText(valueText, cx - vw / 2f, baseline - h - 12f, valuePaint)
                val lw = labelPaint.measureText(bar.label)
                if (lw < slot + 10f) canvas.drawText(bar.label, cx - lw / 2f, baseline + 32f, labelPaint)
            }
            canvas.drawRect(PAD, baseline, width - PAD, baseline + 2f, fill(BORDER))
            y = baseline + ShareCardPlanner.CHART_AXIS_HEIGHT
        }

        // Optional individual names (only when the user opted in).
        if (plan.highlightLines > 0) {
            if (content.highlightsTitle.isNotBlank()) {
                canvas.drawText(content.highlightsTitle, PAD, y + 28f, text(30f, NAVY_TEXT, bold = true))
                y += ShareCardPlanner.HIGHLIGHT_TITLE_HEIGHT
            }
            for (name in highlights.take(plan.highlightLines)) {
                canvas.drawText("•", PAD, y + 30f, text(30f, GOLD, bold = true))
                canvas.drawText(name.take(60), PAD + 30f, y + 30f, text(30f, BODY))
                y += ShareCardPlanner.HIGHLIGHT_LINE_HEIGHT
            }
        }

        // Footer: three clean lines, each fitted so nothing overlaps.
        canvas.drawRect(MARGIN, footerTop, width - MARGIN, footerTop + 2f, fill(BORDER))
        val footnote = if (content.aggregateOnly) {
            "Aggregate summary · no names or contact details"
        } else {
            "Includes names chosen by the sender"
        }
        val notePaint = fittedPaint(footnote, 26f, 18f, MUTED, contentW)
        canvas.drawText(ellipsize(footnote, notePaint, contentW), MARGIN, footerTop + 46f, notePaint)

        val generated = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
            .format(Instant.ofEpochMilli(content.generatedAtMillis).atZone(ZoneId.systemDefault()))
        val right = "${content.location} · $generated"
        val rightPaint = fittedPaint(right, 24f, 16f, MUTED, contentW * 0.58f)
        val rightW = rightPaint.measureText(right).coerceAtMost(contentW * 0.58f)
        canvas.drawText(ellipsize(right, rightPaint, contentW * 0.58f), width - MARGIN - rightW, footerTop + 92f, rightPaint)

        val leftPaint = text(24f, MUTED)
        var left = "JILN Attendance · offline on this phone"
        val leftRoom = contentW - rightW - 24f
        if (leftPaint.measureText(left) > leftRoom) left = "JILN Attendance"
        if (leftPaint.measureText(left) > leftRoom) leftPaint.textSize = 20f
        canvas.drawText(ellipsize(left, leftPaint, leftRoom.coerceAtLeast(60f)), MARGIN, footerTop + 92f, leftPaint)
    }

    private fun oneDecimal(value: Double): String =
        if (kotlin.math.abs(value - kotlin.math.round(value)) < 0.05) kotlin.math.round(value).toInt().toString()
        else "%.1f".format(Locale.US, value)

    private fun fill(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    private fun stroke(color: Int, width: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun text(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.SANS_SERIF
        }

    /** Largest [baseSize] (down to [minSize]) at which [value] fits [maxWidth]. */
    private fun fittedPaint(value: String, baseSize: Float, minSize: Float, color: Int, maxWidth: Float, bold: Boolean = false): Paint {
        val paint = text(baseSize, color, bold)
        var size = baseSize
        while (size > minSize && paint.measureText(value) > maxWidth) {
            size -= 1f
            paint.textSize = size
        }
        return paint
    }

    /** Shortens [value] with an ellipsis until it fits [maxWidth]. */
    private fun ellipsize(value: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(value) <= maxWidth) return value
        var end = value.length
        while (end > 1 && paint.measureText(value.substring(0, end) + "…") > maxWidth) end--
        return value.substring(0, end).trimEnd() + "…"
    }

    /** Title that fits two lines inside [maxHeight], shrinking the size if needed. */
    private fun fitTitle(title: String, width: Float, maxHeight: Float, color: Int): StaticLayout {
        var chosen: StaticLayout? = null
        for (size in floatArrayOf(58f, 54f, 50f, 46f, 42f, 38f, 34f, 30f)) {
            val l = layout(title, size, color, width, bold = true, maxLines = 2)
            chosen = l
            val truncated = l.lineCount > 0 && l.getEllipsisCount(l.lineCount - 1) > 0
            if (!truncated && l.height <= maxHeight) return l
        }
        return chosen!!
    }

    private fun layout(
        text: String,
        size: Float,
        color: Int,
        width: Float,
        bold: Boolean = false,
        maxLines: Int = Int.MAX_VALUE,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.SANS_SERIF
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(16))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(4f, 1f)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
    }

    private fun drawLayout(canvas: Canvas, l: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        l.draw(canvas)
        canvas.restore()
    }
}
