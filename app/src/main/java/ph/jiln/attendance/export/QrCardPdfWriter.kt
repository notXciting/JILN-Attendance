package ph.jiln.attendance.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.QrTokens
import java.io.ByteArrayOutputStream
import java.util.EnumMap

/**
 * Draws printable QR ID cards / stickers on US Letter pages (612 × 792 pt).
 * One deterministic layout drives both the on-screen preview and the PDF,
 * so what is previewed is exactly what prints.
 */
class QrCardPainter(
    private val cards: List<Pair<Person, String>>,
    private val layout: QrCardLayout,
    @Suppress("unused") private val logo: Bitmap? = null,
    private val locationName: String = ""
) {

    companion object {
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f

        private val NAVY = android.graphics.Color.rgb(0, 31, 91)
        private val NAVY_DARK = android.graphics.Color.rgb(11, 26, 58)
        private val GOLD = android.graphics.Color.rgb(201, 162, 39)
        private val GOLD_LIGHT = android.graphics.Color.rgb(217, 191, 106)
        private val BORDER = android.graphics.Color.rgb(184, 196, 214)
        private val MUTED = android.graphics.Color.rgb(90, 107, 140)
        private val WHITE = android.graphics.Color.WHITE
        private val BLACK = android.graphics.Color.BLACK
    }

    // Small cache: pinch-zoom redraws a page many times, and re-encoding
    // the same QR matrices on every frame would jank badly.
    private val qrCache = linkedMapOf<String, com.google.zxing.common.BitMatrix>()

    fun pageCount(): Int = layout.pageCount(cards.size)

    fun drawPage(canvas: Canvas, pageIndex: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL
        paint.color = WHITE
        canvas.drawRect(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT, paint)

        val cardW = layout.cardWidthPt
        val cardH = layout.cardHeightPt
        // Centre the grid and keep a scissor gap between neighbouring cards.
        val marginX = (PAGE_WIDTH - layout.gridWidthPt) / 2f
        val marginY = (PAGE_HEIGHT - layout.gridHeightPt) / 2f

        val slice = cards
            .drop(pageIndex * layout.perPage)
            .take(layout.perPage)

        slice.forEachIndexed { index, (person, token) ->
            val col = index % layout.columns
            val row = index / layout.columns
            val x = marginX + col * (cardW + layout.gapXPt)
            val y = marginY + row * (cardH + layout.gapYPt)
            drawCard(canvas, person, token, x, y, cardW, cardH)
        }
    }

    /** Draws one person's card/sticker at the given rect (used by PDF and PNG export). */
    fun drawCard(canvas: Canvas, person: Person, token: String, x: Float, y: Float, w: Float, h: Float) {
        when (layout) {
            QrCardLayout.WALLET -> drawWalletCard(canvas, person, token, x, y, w, h)
            QrCardLayout.ID_CARD_30 -> drawCompactIdCard(canvas, person, token, x, y, w, h)
            QrCardLayout.STICKER -> drawSticker(canvas, person, token, x, y, w, h)
        }
    }

    // ---------------------------------------------------------------- wallet

    private fun drawWalletCard(canvas: Canvas, person: Person, token: String, x: Float, y: Float, w: Float, h: Float) {
        fillRect(canvas, x, y, w, h, WHITE)
        strokeRect(canvas, x, y, w, h, BORDER, 0.9f)

        // Navy band with gold underline.
        fillRect(canvas, x + 1f, y + 1f, w - 2f, 36f, NAVY)
        fillRect(canvas, x + 1f, y + 37f, w - 2f, 2.5f, GOLD)

        val bandPaint = fittedPaint(
            text = "JESUS IS LORD CHURCH · NABUA",
            maxWidth = w - 20f, initialSize = 10f, minSize = 6.5f,
            bold = true, color = WHITE
        )
        canvas.drawText("JESUS IS LORD CHURCH · NABUA", x + 10f, y + 24f, bandPaint)

        // QR at the right (quiet zone is baked into the bitmap).
        val qrSize = 86f
        val qrX = x + w - qrSize - 12f
        val qrY = y + 50f
        strokeRect(canvas, qrX - 5f, qrY - 5f, qrSize + 10f, qrSize + 10f, BORDER, 0.6f)
        drawQr(canvas, token, qrX, qrY, qrSize)

        // Location (this phone's church) above the name, small and muted
        // like the footer; name + profile pill sit below it.
        val nameMaxWidth = qrX - x - 22f
        val hasLocation = locationName.isNotBlank()
        if (hasLocation) {
            val locPaint = fittedPaint(
                text = locationName, maxWidth = nameMaxWidth,
                initialSize = 9f, minSize = 6.5f, bold = false, color = MUTED
            )
            canvas.drawText(
                ellipsize(locationName, locPaint, nameMaxWidth),
                x + 12f, y + 57f, locPaint
            )
        }
        val namePaint = fittedPaint(
            text = person.name, maxWidth = nameMaxWidth,
            initialSize = 16f, minSize = 8.5f, bold = true, color = NAVY_DARK
        )
        canvas.drawText(
            ellipsize(person.name, namePaint, nameMaxWidth),
            x + 12f, y + if (hasLocation) 78f else 70f, namePaint
        )

        drawProfilePill(
            canvas, person.profileDisplayCode, x + 12f,
            y + if (hasLocation) 90f else 82f, pillHeight = 20f, textSize = 9.5f
        )

        val footer = "Sunday check-in · please present at the door"
        val footerPaint = fittedPaint(
            text = footer, maxWidth = w - 24f,
            initialSize = 8.5f, minSize = 6.5f, bold = false, color = MUTED
        )
        canvas.drawText(footer, x + 12f, y + h - 12f, footerPaint)
    }

    // ------------------------------------------------------- compact ID card

    /**
     * The ID-card design scaled down for 30-per-page sheets (2.6 × 1 in):
     * navy header band with the church name, QR on the right, name and
     * profile pill on the left.
     */
    private fun drawCompactIdCard(canvas: Canvas, person: Person, token: String, x: Float, y: Float, w: Float, h: Float) {
        fillRect(canvas, x, y, w, h, WHITE)
        strokeRect(canvas, x, y, w, h, BORDER, 0.8f)

        val bandH = 13f
        fillRect(canvas, x + 0.5f, y + 0.5f, w - 1f, bandH, NAVY)
        fillRect(canvas, x + 0.5f, y + 0.5f + bandH, w - 1f, 1.5f, GOLD)
        val header = "JESUS IS LORD CHURCH · NABUA"
        val headerPaint = fittedPaint(
            text = header, maxWidth = w - 12f,
            initialSize = 5.8f, minSize = 4.2f, bold = true, color = WHITE
        )
        canvas.drawText(header, x + 6f, y + 0.5f + bandH - 3.6f, headerPaint)

        // QR at the right.
        val qrSize = 46f
        val qrX = x + w - qrSize - 8f
        val qrY = y + bandH + 1.5f + (h - bandH - 1.5f - qrSize) / 2f
        strokeRect(canvas, qrX - 2.5f, qrY - 2.5f, qrSize + 5f, qrSize + 5f, BORDER, 0.5f)
        drawQr(canvas, token, qrX, qrY, qrSize)

        // Location (this phone's church) above the name, small and muted,
        // like the 8-per-page ID card; name + profile pill sit below it.
        val textX = x + 8f
        val textMaxW = qrX - textX - 7f
        val hasLocation = locationName.isNotBlank()
        if (hasLocation) {
            val locPaint = fittedPaint(
                text = locationName, maxWidth = textMaxW,
                initialSize = 5.8f, minSize = 4.2f, bold = false, color = MUTED
            )
            canvas.drawText(
                ellipsize(locationName, locPaint, textMaxW),
                textX, y + bandH + 11.5f, locPaint
            )
        }
        val namePaint = fittedPaint(
            text = person.name, maxWidth = textMaxW,
            initialSize = 10f, minSize = 6f, bold = true, color = NAVY_DARK
        )
        canvas.drawText(
            ellipsize(person.name, namePaint, textMaxW),
            textX, y + (if (hasLocation) bandH + 23f else bandH + 22f), namePaint
        )
        drawProfilePill(
            canvas, person.profileDisplayCode, textX,
            y + (if (hasLocation) bandH + 29f else bandH + 28f), pillHeight = 14f, textSize = 7.2f
        )
    }

    // --------------------------------------------------------------- sticker

    private fun drawSticker(canvas: Canvas, person: Person, token: String, x: Float, y: Float, w: Float, h: Float) {
        fillRect(canvas, x, y, w, h, WHITE)
        strokeRect(canvas, x, y, w, h, BORDER, 0.8f)
        fillRect(canvas, x + 1f, y + 1f, 4f, h - 2f, NAVY)

        val qrSize = 58f
        val qrX = x + 11f
        val qrY = y + (h - qrSize) / 2f
        strokeRect(canvas, qrX - 3f, qrY - 3f, qrSize + 6f, qrSize + 6f, BORDER, 0.5f)
        drawQr(canvas, token, qrX, qrY, qrSize)

        val textX = qrX + qrSize + 14f
        val nameMaxWidth = x + w - textX - 10f
        val namePaint = fittedPaint(
            text = person.name, maxWidth = nameMaxWidth,
            initialSize = 13f, minSize = 7.5f, bold = true, color = NAVY_DARK
        )
        canvas.drawText(
            ellipsize(person.name, namePaint, nameMaxWidth),
            textX, y + 30f, namePaint
        )
        drawProfilePill(canvas, person.profileDisplayCode, textX, y + 40f, pillHeight = 17f, textSize = 8.5f)
    }

    // ---------------------------------------------------------------- pieces

    private fun drawProfilePill(
        canvas: Canvas,
        label: String,
        x: Float,
        y: Float,
        pillHeight: Float,
        textSize: Float
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            color = GOLD_LIGHT
            textAlign = Paint.Align.CENTER
        }
        val pillWidth = textPaint.measureText(label) + 18f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = NAVY
        }
        canvas.drawRoundRect(RectF(x, y, x + pillWidth, y + pillHeight), pillHeight / 2f, pillHeight / 2f, fill)
        val baseline = y + pillHeight / 2f + textSize * 0.35f
        canvas.drawText(label, x + pillWidth / 2f, baseline, textPaint)
    }

    private fun drawQr(canvas: Canvas, token: String, x: Float, y: Float, size: Float) {
        // Draw modules as filled rectangles instead of a scaled bitmap:
        // bitmap scaling bilinear-samples and gray-fringes module edges,
        // which makes printed cards harder for a phone camera to read.
        // Rectangles stay pure black/white at every output resolution
        // (and are vector-sharp in the PDF).
        val matrix = qrMatrixFor(token)
        val moduleW = size / matrix.width
        val moduleH = size / matrix.height
        val paint = Paint().apply {
            style = Paint.Style.FILL
            color = BLACK
            isAntiAlias = false
            isDither = false
        }
        for (my in 0 until matrix.height) {
            for (mx in 0 until matrix.width) {
                if (matrix[mx, my]) {
                    val left = x + mx * moduleW
                    val top = y + my * moduleH
                    canvas.drawRect(left, top, left + moduleW, top + moduleH, paint)
                }
            }
        }
    }

    private fun qrMatrixFor(rawToken: String): com.google.zxing.common.BitMatrix {
        // Never invent a token here: a malformed stored token must not print a
        // QR code the app does not know. Selection filters these out first.
        val token = QrTokens.validTokenOrNull(rawToken)
            ?: throw IllegalArgumentException("Invalid QR token: a card cannot be printed for it.")
        qrCache[token]?.let { return it }

        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
            put(EncodeHintType.MARGIN, 2)
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
        }
        val matrix = QRCodeWriter().encode(
            QrTokens.payloadFor(token), BarcodeFormat.QR_CODE, 0, 0, hints
        )
        qrCache[token] = matrix
        while (qrCache.size > 90) {
            qrCache.remove(qrCache.keys.first())
        }
        return matrix
    }

    // ---------------------------------------------------------------- helpers

    private fun textPaint(sizePt: Float, bold: Boolean, color: Int, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePt
            this.color = color
            textAlign = align
            typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.SANS_SERIF
        }

    private fun fittedPaint(
        text: String,
        maxWidth: Float,
        initialSize: Float,
        minSize: Float,
        bold: Boolean,
        color: Int
    ): Paint {
        val paint = textPaint(initialSize, bold, color)
        var size = initialSize
        while (paint.measureText(text) > maxWidth && size > minSize) {
            size -= 0.5f
            paint.textSize = size
        }
        return paint
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var trimmed = text
        while (trimmed.isNotEmpty() && paint.measureText("$trimmed…") > maxWidth) {
            trimmed = trimmed.dropLast(1)
        }
        return "$trimmed…"
    }

    private fun fillRect(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        canvas.drawRect(x, y, x + w, y + h, paint)
    }

    private fun strokeRect(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, strokeWidth: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            this.strokeWidth = strokeWidth
        }
        canvas.drawRect(x, y, x + w, y + h, paint)
    }
}

/** Renders one QR card/sticker as a standalone PNG image, same layout as the PDF. */
object QrCardImageWriter {

    /** 300 DPI keeps printed cards sharp (3.5 x 2.25 in = 1050 x 675 px). */
    const val DPI = 300f

    fun writeCard(
        person: Person, token: String, layout: QrCardLayout, logo: Bitmap? = null,
        locationName: String = ""
    ): ByteArray {
        val scale = DPI / 72f
        val width = (layout.cardWidthPt * scale).toInt().coerceAtLeast(1)
        val height = (layout.cardHeightPt * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.scale(scale, scale)
            val painter = QrCardPainter(listOf(person to token), layout, logo, locationName)
            painter.drawCard(canvas, person, token, 0f, 0f, layout.cardWidthPt, layout.cardHeightPt)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}

/** Renders QR cards/stickers to a Letter PDF using the platform renderer. */
object QrCardPdfWriter {

    fun write(
        cards: List<Pair<Person, String>>, layout: QrCardLayout, logo: Bitmap? = null,
        locationName: String = ""
    ): ByteArray {
        val painter = QrCardPainter(cards, layout, logo, locationName)
        val pdf = PdfDocument()
        try {
            for (page in 0 until painter.pageCount()) {
                val info = PdfDocument.PageInfo.Builder(
                    QrCardPainter.PAGE_WIDTH.toInt(),
                    QrCardPainter.PAGE_HEIGHT.toInt(),
                    page + 1
                ).create()
                val pdfPage = pdf.startPage(info)
                painter.drawPage(pdfPage.canvas, page)
                pdf.finishPage(pdfPage)
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            return out.toByteArray()
        } finally {
            pdf.close()
        }
    }
}
