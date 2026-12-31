package ph.jiln.attendance.report

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Cover-page content of a packet: what it is, when, by whom, and optional notes/goals. */
data class PacketCover(
    val title: String,
    val subtitle: String,
    val generatedAtMillis: Long,
    val preparedBy: String = "",
    val notes: String = "",
    val goalLines: List<Kpi> = emptyList()
)

/**
 * Draws a report packet: cover page (1), contents page(s), then each report
 * laid out by its own [ReportPainter] so every report keeps exactly the page
 * layout it has on its own (portrait or landscape, "Page x of y", glossary).
 * Report pages carry a small centred footer note naming the packet and which
 * report this is.
 */
class ReportPacketPainter(
    private val plan: ReportPacketPlan,
    private val cover: PacketCover,
    private val documents: List<ReportDocument>,
    private val logo: Bitmap? = null
) {
    companion object {
        const val PAGE_WIDTH = ReportPainter.PAGE_WIDTH
        const val PAGE_HEIGHT = ReportPainter.PAGE_HEIGHT

        private const val MARGIN = 42f
        private const val TOP = 36f
        private const val BOTTOM_PAD = 60f

        private val NAVY = 0xFF001F5B.toInt()
        private val NAVY_TEXT = 0xFF0B1A3A.toInt()
        private val GOLD = 0xFFC9A227.toInt()
        private val MUTED = 0xFF5A6B8C.toInt()
        private val BODY = 0xFF1A1A1A.toInt()
        private val BORDER = 0xFFB8C4D6.toInt()
        private val TILE_FILL = 0xFFF2F5FA.toInt()
    }

    private val painters: List<ReportPainter> = documents.map { ReportPainter(it, logo) }

    private val generatedText: String =
        DateTimeFormatter.ofPattern("MMMM d, yyyy · h:mm a", Locale.US)
            .format(Instant.ofEpochMilli(cover.generatedAtMillis).atZone(ZoneId.systemDefault()))

    fun pageCount(): Int = plan.totalPages

    /** Page size of 0-based [page]: A4 portrait for cover/contents, the report's own size after. */
    fun pageWidth(page: Int): Float = sectionIndexOf(page)?.let { painters[it].pageWidth } ?: PAGE_WIDTH
    fun pageHeight(page: Int): Float = sectionIndexOf(page)?.let { painters[it].pageHeight } ?: PAGE_HEIGHT

    private fun sectionIndexOf(page: Int): Int? {
        val pageNo = page + 1
        if (pageNo < plan.firstReportPage) return null
        val index = plan.sections.indexOfLast { pageNo >= it.startPage }
        return index.takeIf { it in painters.indices }
    }

    fun drawPage(canvas: Canvas, page: Int) {
        val pageNo = page + 1
        when {
            pageNo == plan.coverPage -> drawCover(canvas)
            pageNo < plan.firstReportPage -> drawContents(canvas, pageNo - plan.firstContentsPage)
            else -> {
                val index = sectionIndexOf(page) ?: return
                val section = plan.sections[index]
                val painter = painters[index]
                val local = pageNo - section.startPage
                painter.drawPage(canvas, local)
                drawReportTag(canvas, painter.pageWidth, painter.pageHeight, index, local, painter.pageCount())
            }
        }
    }

    // ---------- shared drawing helpers ----------

    private fun paint(size: Float, color: Int, bold: Boolean = false): Paint =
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
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.SANS_SERIF
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(8))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(2f, 1f)
            .build()
    }

    private fun drawLayout(canvas: Canvas, l: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        l.draw(canvas)
        canvas.restore()
    }

    /** Centred footer with "Page x of y" on the right; optional [left] and [middle] texts. */
    private fun drawFooter(canvas: Canvas, width: Float, height: Float, pageNo: Int, left: String?, middle: String?) {
        val y = height - 36f
        val p = paint(9f, MUTED)
        val centre = paint(8.5f, MUTED, bold = true)
        val pageText = "Page $pageNo of ${plan.totalPages}"
        val pageW = p.measureText(pageText)
        canvas.drawText(pageText, width - MARGIN - pageW, y, p)
        if (!left.isNullOrBlank()) {
            val maxLeft = (width - 2 * MARGIN - pageW - 12f).coerceAtLeast(0f)
            var text: String = left.orEmpty()
            while (text.isNotEmpty() && p.measureText(text) > maxLeft) text = text.dropLast(1)
            canvas.drawText(text, MARGIN, y, p)
        }
        if (!middle.isNullOrBlank()) {
            val mw = centre.measureText(middle)
            canvas.drawText(middle, width / 2f - mw / 2f, y, centre)
        }
    }

    // ---------- cover page ----------

    private fun drawCover(canvas: Canvas) {
        val width = PAGE_WIDTH
        val contentW = width - MARGIN * 2
        canvas.drawColor(0xFFFFFFFF.toInt())

        // Navy band with a gold rule under it.
        canvas.drawRect(0f, 0f, width, 150f, paint(1f, NAVY).apply { style = Paint.Style.FILL })
        canvas.drawRect(0f, 150f, width, 154f, paint(1f, GOLD).apply { style = Paint.Style.FILL })

        var bandX = MARGIN
        val bmp = logo
        if (bmp != null) {
            val boxH = 76f
            val boxTop = 37f
            val ratio = bmp.width / bmp.height.coerceAtLeast(1).toFloat()
            // Keep the logo's true aspect ratio: fit the box height and let
            // the width follow the logo, capped at a width that still leaves
            // room for the title text. A very wide logo shrinks in height
            // rather than being squeezed horizontally (T38).
            val maxLogoW = 360f
            var logoH = boxH - 10f
            var logoW = logoH * ratio
            if (logoW > maxLogoW) {
                logoW = maxLogoW
                logoH = logoW / ratio
            }
            val boxW = logoW + 16f
            val fill = paint(1f, 0xFFFFFFFF.toInt()).apply { style = Paint.Style.FILL }
            val rect = RectF(bandX, boxTop, bandX + boxW, boxTop + boxH)
            canvas.drawRoundRect(rect, 8f, 8f, fill)
            val dst = RectF(bandX + 8f, boxTop + (boxH - logoH) / 2f, bandX + 8f + logoW, boxTop + (boxH + logoH) / 2f)
            canvas.drawBitmap(bmp, null, dst, paint(1f, 0xFFFFFFFF.toInt()).apply {
                isFilterBitmap = true
            })
            bandX = rect.right + 16f
        }
        val kicker = paint(11f, 0xFFFFFFFF.toInt(), bold = true).apply {
            letterSpacing = 0.12f
        }
        canvas.drawText("JILN ATTENDANCE", bandX, 72f, kicker)
        canvas.drawText("REPORT PACKET", bandX, 90f, paint(9f, 0xFFD3DEEF.toInt()).apply {
            letterSpacing = 0.12f
        })

        var y = 200f
        val titleLayout = layout(cover.title, 26f, NAVY_TEXT, contentW, bold = true)
        drawLayout(canvas, titleLayout, MARGIN, y)
        y += titleLayout.height + 8f
        if (cover.subtitle.isNotBlank()) {
            val sub = layout(cover.subtitle, 11.5f, MUTED, contentW)
            drawLayout(canvas, sub, MARGIN, y)
            y += sub.height + 12f
        }
        canvas.drawRect(MARGIN, y, width - MARGIN, y + 1.2f, paint(1f, GOLD).apply { style = Paint.Style.FILL })
        y += 24f

        // Facts block.
        val facts = buildList {
            add("Generated" to generatedText)
            if (cover.preparedBy.isNotBlank()) add("Prepared by" to cover.preparedBy.trim())
        }
        for ((label, value) in facts) {
            val lp = paint(9f, MUTED, bold = true)
            canvas.drawText(label.uppercase(Locale.US), MARGIN, y + 11f, lp)
            val valueW = contentW - 130f
            val vl = layout(value, 12f, BODY, valueW)
            drawLayout(canvas, vl, MARGIN + 130f, y)
            y += maxOf(vl.height, 14) + 10f
        }

        // Optional goal progress.
        if (cover.goalLines.isNotEmpty()) {
            y += 8f
            y = drawBlockHeading(canvas, "Goal progress", y)
            val tiles = cover.goalLines.take(3)
            val gap = 10f
            val tileW = (contentW - gap * (tiles.size - 1)) / tiles.size
            val tileH = 58f
            val fill = paint(1f, TILE_FILL)
            val border = paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
            tiles.forEachIndexed { index, kpi ->
                val left = MARGIN + index * (tileW + gap)
                val rect = RectF(left, y, left + tileW, y + tileH)
                canvas.drawRoundRect(rect, 8f, 8f, fill)
                canvas.drawRoundRect(rect, 8f, 8f, border)
                val labelPaint = paint(7.5f, MUTED, bold = true)
                val label = kpi.label.uppercase(Locale.US)
                canvas.drawText(label, left + 10f, y + 18f, labelPaint)
                var value = kpi.value
                val valuePaint = paint(13f, NAVY_TEXT, bold = true)
                while (value.isNotEmpty() && valuePaint.measureText(value) > tileW - 20f) value = value.dropLast(1)
                canvas.drawText(value, left + 10f, y + 42f, valuePaint)
            }
            y += tileH + 18f
        }

        // Optional notes block.
        if (cover.notes.isNotBlank()) {
            y = drawBlockHeading(canvas, "Notes", y)
            val text = cover.notes.trim().take(1500)
            val notes = layout(text, 11f, BODY, contentW - 24f)
            val boxH = notes.height + 22f
            val rect = RectF(MARGIN, y, width - MARGIN, y + boxH)
            canvas.drawRoundRect(rect, 8f, 8f, paint(1f, 0xFFFFFBF0.toInt()))
            canvas.drawRoundRect(rect, 8f, 8f, paint(1f, BORDER).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f })
            drawLayout(canvas, notes, MARGIN + 12f, y + 11f)
            y += boxH + 16f
        }

        // Short contents preview on the cover.
        if (plan.sections.isNotEmpty()) {
            y += 6f
            y = drawBlockHeading(canvas, "Inside", y)
            for (section in plan.sections) {
                if (y > PAGE_HEIGHT - BOTTOM_PAD - 22f) break
                val p = paint(11f, BODY)
                val pageLabel = "p. ${section.startPage}"
                val labelW = paint(11f, MUTED).measureText(pageLabel)
                canvas.drawText(pageLabel, width - MARGIN - labelW, y + 11f, paint(11f, MUTED))
                val tl = layout(section.title, 11f, BODY, contentW - labelW - 24f)
                drawLayout(canvas, tl, MARGIN, y)
                y += tl.height + 9f
            }
        }

        drawFooter(canvas, width, PAGE_HEIGHT, 1, left = null, middle = null)
    }

    private fun drawBlockHeading(canvas: Canvas, text: String, y: Float): Float {
        val p = paint(9f, MUTED, bold = true)
        canvas.drawText(text.uppercase(Locale.US), MARGIN, y + 10f, p)
        return y + 22f
    }

    // ---------- contents pages ----------

    private fun drawContents(canvas: Canvas, contentsIndex: Int) {
        val width = PAGE_WIDTH
        val contentW = width - MARGIN * 2
        canvas.drawColor(0xFFFFFFFF.toInt())
        var y = TOP + 12f
        val heading = if (contentsIndex == 0) "Contents" else "Contents (continued)"
        canvas.drawText(heading, MARGIN, y + 22f, paint(21f, NAVY_TEXT, bold = true))
        y += 36f
        canvas.drawText(plan.title, MARGIN, y + 10f, paint(10f, MUTED))
        y += 22f
        canvas.drawRect(MARGIN, y, width - MARGIN, y + 1f, paint(1f, BORDER).apply { style = Paint.Style.FILL })
        y += 14f

        val from = contentsIndex * ReportPacketBuilder.TOC_ROWS_PER_PAGE
        val to = minOf(plan.sections.size, from + ReportPacketBuilder.TOC_ROWS_PER_PAGE)
        val limit = PAGE_HEIGHT - BOTTOM_PAD
        for (index in from until to) {
            val section = plan.sections[index]
            val pageText = "Page ${section.startPage}"
            val pagePaint = paint(10.5f, NAVY_TEXT, bold = true)
            val pageW = pagePaint.measureText(pageText)
            val titleW = contentW - 34f - pageW - 14f
            val titleLayout = layout(section.title, 12f, BODY, titleW)
            val rowH = maxOf(titleLayout.height, 16) + 18f
            if (y + rowH > limit) break
            // Number badge.
            val badge = RectF(MARGIN, y + 1f, MARGIN + 22f, y + 23f)
            canvas.drawRoundRect(badge, 6f, 6f, paint(1f, TILE_FILL))
            val numPaint = paint(10f, NAVY_TEXT, bold = true)
            val num = (index + 1).toString()
            canvas.drawText(num, badge.centerX() - numPaint.measureText(num) / 2f, badge.top + 15f, numPaint)
            // Title (may wrap).
            drawLayout(canvas, titleLayout, MARGIN + 34f, y + 3f)
            // Page number right-aligned on the title's first line.
            canvas.drawText(pageText, width - MARGIN - pageW, y + 14f, pagePaint)
            // Dotted leader between the first line of the title and the page number.
            val firstLine = titleLayout.getLineWidth(0)
            val leaderStart = MARGIN + 34f + firstLine + 8f
            val leaderEnd = width - MARGIN - pageW - 8f
            if (leaderEnd > leaderStart) {
                val dot = paint(1.2f, BORDER)
                canvas.drawRect(leaderStart, y + 15f, leaderEnd, y + 16f, dot)
            }
            y += rowH
        }
        drawFooter(canvas, width, PAGE_HEIGHT, 2 + contentsIndex, left = null, middle = null)
    }

    // ---------- report pages ----------

    private fun drawReportTag(
        canvas: Canvas,
        width: Float,
        height: Float,
        index: Int,
        localPage: Int,
        reportPages: Int
    ) {
        val tag = "${plan.title} · report ${index + 1} of ${plan.sections.size} · p. ${localPage + 1}/$reportPages"
        val p = paint(8f, MUTED, bold = true)
        val maxW = width - 2 * MARGIN - 4f
        var text = tag
        while (text.length > 1 && p.measureText(text) > maxW) text = text.dropLast(1)
        // Centred just above the report's own footer line so both stay readable.
        val tw = p.measureText(text)
        canvas.drawText(text, width / 2f - tw / 2f, height - 25f, p)
    }
}

/** A built packet: the recipe's reports, their page plan, the cover and the PDF bytes. */
class PacketBuild(
    val spec: ReportPacketSpec,
    val documents: List<ReportDocument>,
    val plan: ReportPacketPlan,
    val cover: PacketCover,
    val bytes: ByteArray
)

/**
 * A packet's pages before any PDF bytes exist: what the packet preview paints
 * page by page. [toBuild] writes the PDF from exactly these pages, so the
 * preview and the exported file always match.
 */
class PacketDraft(
    val spec: ReportPacketSpec,
    val documents: List<ReportDocument>,
    val plan: ReportPacketPlan,
    val cover: PacketCover,
    /** Name the export writes in Exports/Packets, e.g. "JILN_Packet_Monday_Shepherd_<loc>_<date>.pdf". */
    val fileName: String
) {
    /** Painter for the preview pages; pass the app logo bitmap when there is one. */
    fun painter(logo: Bitmap? = null): ReportPacketPainter =
        ReportPacketPainter(plan, cover, documents, logo)

    /** The PDF bytes for this draft, from the same pages the preview shows. */
    fun toBuild(logo: Bitmap? = null): PacketBuild =
        PacketBuild(spec, documents, plan, cover, ReportPacketWriter.write(plan, cover, documents, logo))
}

/** Writes a report packet to one multi-page PDF (mixed page sizes allowed). */
object ReportPacketWriter {

    fun write(
        plan: ReportPacketPlan,
        cover: PacketCover,
        documents: List<ReportDocument>,
        logo: Bitmap? = null
    ): ByteArray {
        require(documents.size == plan.sections.size) { "documents and plan sections must match" }
        val painter = ReportPacketPainter(plan, cover, documents, logo)
        val pdf = PdfDocument()
        for (page in 0 until painter.pageCount()) {
            val info = PdfDocument.PageInfo.Builder(
                painter.pageWidth(page).toInt(),
                painter.pageHeight(page).toInt(),
                page + 1
            ).create()
            val pdfPage = pdf.startPage(info)
            painter.drawPage(pdfPage.canvas, page)
            pdf.finishPage(pdfPage)
        }
        val out = ByteArrayOutputStream()
        pdf.writeTo(out)
        pdf.close()
        return out.toByteArray()
    }
}
