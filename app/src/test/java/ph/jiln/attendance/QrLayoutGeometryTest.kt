package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrExportSpec
import java.time.LocalDate

/**
 * Guards the printable layout geometry: every layout must fit a Letter page
 * with its scissor gaps, and the compact 30-per-page ID card option must
 * page and name its file like the other layouts.
 */
class QrLayoutGeometryTest {

    private val pageW = 612f
    private val pageH = 792f

    @Test
    fun everyLayoutFitsLetterWithScissorGaps() {
        for (layout in QrCardLayout.entries) {
            assertTrue("${layout.name} grid wider than page", layout.gridWidthPt <= pageW)
            assertTrue("${layout.name} grid taller than page", layout.gridHeightPt <= pageH)
            assertTrue("${layout.name} needs a printable gap", layout.gapXPt > 0f && layout.gapYPt > 0f)
            // The old adjacent layout had no gap; make sure gaps are real.
            assertEquals(
                layout.cardWidthPt * layout.columns + layout.gapXPt * (layout.columns - 1),
                layout.gridWidthPt,
                0.001f
            )
            assertEquals(
                layout.cardHeightPt * layout.rows + layout.gapYPt * (layout.rows - 1),
                layout.gridHeightPt,
                0.001f
            )
        }
    }

    @Test
    fun compactIdCardsAreThirtyPerPage() {
        val compact = QrCardLayout.ID_CARD_30
        assertEquals(30, compact.perPage)
        assertEquals(3, compact.columns)
        assertEquals(10, compact.rows)
        assertEquals(1, compact.pageCount(30))
        assertEquals(2, compact.pageCount(31))
        assertEquals("2.6 × 1 in · 30 per page", compact.sizeLabel)
        assertEquals(
            "JILN_QR_ID_Cards_Compact_2026-12-20.pdf",
            QrExportSpec(compact, asOf = LocalDate.of(2026, 12, 20)).fileName
        )
    }

    @Test
    fun layoutPickerHasAllOptionsInOrder() {
        val labels = QrCardLayout.entries.map { it.label }
        assertEquals(listOf("ID cards", "Compact ID cards", "Stickers"), labels)
        // Fewer than five layouts keeps the stacked radio cards visible.
        assertEquals(3, QrCardLayout.entries.size)
        // Every layout exposes size text without the per-page suffix.
        for (layout in QrCardLayout.entries) {
            assertTrue(layout.sizeText.isNotBlank())
            assertTrue(!layout.sizeText.contains("per page"))
        }
    }
}
