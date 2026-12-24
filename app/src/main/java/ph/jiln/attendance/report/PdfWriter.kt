package ph.jiln.attendance.report

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/**
 * Renders a report document to a multi-page A4 PDF using the platform
 * renderer. The page size follows the painter: portrait, or landscape when a
 * table is too wide for portrait.
 */
object PdfWriter {

    fun write(document: ReportDocument, logo: Bitmap? = null): ByteArray {
        val painter = ReportPainter(document, logo)
        val pdf = PdfDocument()
        val pages = painter.pageCount()
        for (page in 0 until pages) {
            val info = PdfDocument.PageInfo.Builder(
                painter.pageWidth.toInt(),
                painter.pageHeight.toInt(),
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
