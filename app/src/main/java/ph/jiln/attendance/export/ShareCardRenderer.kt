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

/** Draws a [ShareCardContent] to a 1080 x 1350 PNG with Android Canvas. */
object ShareCardRenderer {

    const val WIDTH = 1080
    const val HEIGHT = 1350

    private const val PAD = 84f
    private const val MARGIN = 84f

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
        canvas.drawRect(0f, 0f, width, 250f, fill(NAVY))
        canvas.drawRect(0f, 250f, width, 258f, fill(GOLD))
        var titleRight = width - MARGIN
        if (logo != null) {
            val box = 140f
            val ratio = logo.width / logo.height.coerceAtLeast(1).toFloat()
            val boxW = (box * ratio).coerceIn(90f, 220f)
            val rect = RectF(titleRight - boxW, 56f, titleRight, 56f + box)
            canvas.drawRoundRect(rect, 14f, 14f, fill(WHITE))
            val logoH = box - 20f
            val logoW = minOf(logoH * ratio, boxW - 20f)
            val dst = RectF(rect.left + 10f, rect.top + 10f, rect.left + 10f + logoW, rect.top + 10f + logoH)
            canvas.drawBitmap(logo, null, dst, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
            titleRight = rect.left - 28f
        }
        val kicker = text(28f, WHITE, bold = true).apply { letterSpacing = 0.14f }
        canvas.drawText(content.kicker, PAD, 104f, kicker)
        val titleLayout = layout(content.title, 62f, WHITE, titleRight - PAD, bold = true, maxLines = 2)
        drawLayout(canvas, titleLayout, PAD, 132f)

        var y = 320f
        val footerTop = HEIGHT - 150f

        if (content.subtitle.isNotBlank()) {
            val sub = layout(content.subtitle, 40f, NAVY_TEXT, contentW, bold = true, maxLines = 4)
            drawLayout(canvas, sub, PAD, y)
            y += sub.height + 22f
        }
        if (content.period.isNotBlank()) {
            val period = layout(content.period, 32f, MUTED, contentW, maxLines = 2)
            drawLayout(canvas, period, PAD, y)
            y += period.height + 40f
        }

        // KPI tiles (up to 4; 3 across otherwise).
        val tiles = content.kpis.take(4)
        if (tiles.isNotEmpty()) {
            val gap = 24f
            val tileH = 168f
            val cols = if (tiles.size == 4) 2 else tiles.size
            val tileW = (contentW - gap * (cols - 1)) / cols
            for ((index, kpi) in tiles.withIndex()) {
                val col = index % cols
                val row = index / cols
                val left = PAD + col * (tileW + gap)
                val top = y + row * (tileH + gap)
                val rect = RectF(left, top, left + tileW, top + tileH)
                canvas.drawRoundRect(rect, 20f, 20f, fill(TILE))
                canvas.drawRoundRect(rect, 20f, 20f, stroke(BORDER, 2f))
                var label = kpi.label.uppercase(Locale.US)
                val labelPaint = text(24f, MUTED, bold = true)
                while (label.length > 1 && labelPaint.measureText(label) > tileW - 36f) label = label.dropLast(1)
                canvas.drawText(label, left + 18f, top + 46f, labelPaint)
                var value = kpi.value
                val valuePaint = text(58f, NAVY_TEXT, bold = true)
                while (value.length > 1 && valuePaint.measureText(value) > tileW - 36f) value = value.dropLast(1)
                canvas.drawText(value, left + 18f, top + 124f, valuePaint)
            }
            val rows = (tiles.size + cols - 1) / cols
            y += rows * tileH + (rows - 1) * gap + 44f
        }

        // Bar chart.
        val bars = content.bars.filter { it.value.isFinite() && it.value > 0.0 }.takeLast(12)
        if (bars.isNotEmpty() && content.barsTitle.isNotBlank() && y + 360f < footerTop) {
            canvas.drawText(content.barsTitle, PAD, y + 26f, text(30f, NAVY_TEXT, bold = true))
            y += 54f
            val chartH = 230f
            val baseline = y + chartH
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
                if (lw < slot + 10f) canvas.drawText(bar.label, cx - lw / 2f, baseline + 34f, labelPaint)
            }
            canvas.drawRect(PAD, baseline, width - PAD, baseline + 2f, fill(BORDER))
            y = baseline + 78f
        }

        // Optional individual names (only when the user opted in).
        if (content.highlights.isNotEmpty() && y + 120f < footerTop) {
            if (content.highlightsTitle.isNotBlank()) {
                canvas.drawText(content.highlightsTitle, PAD, y + 26f, text(30f, NAVY_TEXT, bold = true))
                y += 50f
            }
            for (name in content.highlights.take(4)) {
                if (y + 40f > footerTop) break
                canvas.drawText("•", PAD, y + 26f, text(30f, GOLD, bold = true))
                canvas.drawText(name.take(60), PAD + 30f, y + 26f, text(32f, BODY))
                y += 46f
            }
        }

        // Footer.
        canvas.drawRect(MARGIN, footerTop, width - MARGIN, footerTop + 2f, fill(BORDER))
        val footnote = if (content.aggregateOnly) {
            "Aggregate summary · no names or contact details"
        } else {
            "Includes names chosen by the sender"
        }
        canvas.drawText(footnote, MARGIN, footerTop + 46f, text(26f, MUTED))
        val generated = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
            .format(Instant.ofEpochMilli(content.generatedAtMillis).atZone(ZoneId.systemDefault()))
        val right = "${content.location} · $generated"
        val rightPaint = text(26f, MUTED)
        canvas.drawText(right, width - MARGIN - rightPaint.measureText(right), footerTop + 46f, rightPaint)
        canvas.drawText("JILN Attendance · offline on this phone", MARGIN, footerTop + 86f, text(24f, MUTED))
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
