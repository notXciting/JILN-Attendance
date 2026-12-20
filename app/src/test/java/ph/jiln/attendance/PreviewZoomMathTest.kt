package ph.jiln.attendance

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.ui.PreviewZoomMath

class PreviewZoomMathTest {

    private fun assertOffsetEquals(expected: Offset, actual: Offset) {
        assertEquals(expected.x.toDouble(), actual.x.toDouble(), 0.001)
        assertEquals(expected.y.toDouble(), actual.y.toDouble(), 0.001)
    }

    @Test
    fun paperSizeFitsViewportKeepingAspect() {
        // Exact fit and double-size viewport.
        assertOffsetEquals(Offset(936f, 612f), offsetOf(PreviewZoomMath.paperSize(Size(936f, 612f))))
        assertOffsetEquals(Offset(1872f, 1224f), offsetOf(PreviewZoomMath.paperSize(Size(1872f, 1224f))))
        // Height-limited: wide viewport, paper stays 936pt-based at fit=1.
        assertOffsetEquals(Offset(936f, 612f), offsetOf(PreviewZoomMath.paperSize(Size(2000f, 612f))))
        // Width-limited: fit = 468/936 = 0.5.
        assertOffsetEquals(Offset(468f, 306f), offsetOf(PreviewZoomMath.paperSize(Size(468f, 1224f))))
        assertEquals(Size.Zero, PreviewZoomMath.paperSize(Size.Zero))
    }

    private fun offsetOf(size: Size): Offset = Offset(size.width, size.height)

    @Test
    fun zoomIsClampedToRange() {
        assertEquals(1f, PreviewZoomMath.clampZoom(0.2f), 0.001f)
        assertEquals(1f, PreviewZoomMath.clampZoom(1f), 0.001f)
        assertEquals(2.5f, PreviewZoomMath.clampZoom(2.5f), 0.001f)
        assertEquals(6f, PreviewZoomMath.clampZoom(42f), 0.001f)
    }

    @Test
    fun panIsZeroAtFitZoomAndClampedWhenZoomed() {
        val viewport = Size(1000f, 650f)
        // Paper fit = min(1000/936, 650/612) = 650/612 ~= 1.0621
        // paper ~= 994.12 x 650; at zoom 2 ~= 1988.24 x 1300,
        // so max pan ~= (494.12, 325.0).
        assertOffsetEquals(
            Offset.Zero,
            PreviewZoomMath.clampPan(Offset(500f, -500f), 1f, viewport)
        )
        assertOffsetEquals(
            Offset(494.118f, -325f),
            PreviewZoomMath.clampPan(Offset(10_000f, -10_000f), 2f, viewport)
        )
        // Small pans inside the range pass through unchanged.
        assertOffsetEquals(
            Offset(100f, 40f),
            PreviewZoomMath.clampPan(Offset(100f, 40f), 2f, viewport)
        )
        assertOffsetEquals(
            Offset.Zero,
            PreviewZoomMath.clampPan(Offset(100f, 40f), 2f, Size.Zero)
        )
    }

    @Test
    fun zoomAroundCentreKeepsCentreFixed() {
        val viewport = Size(1000f, 650f)
        val centre = Offset(500f, 325f)
        val (zoom, pan) = PreviewZoomMath.zoomAround(1f, Offset.Zero, 2f, centre, viewport)
        assertEquals(2f, zoom, 0.001f)
        assertOffsetEquals(Offset.Zero, pan)
    }

    @Test
    fun zoomAroundFocalPointKeepsPaperPointFixed() {
        val viewport = Size(1000f, 650f)
        val focal = Offset(750f, 325f)
        val (zoom, pan) = PreviewZoomMath.zoomAround(1f, Offset.Zero, 2f, focal, viewport)
        assertEquals(2f, zoom, 0.001f)
        // Paper point under focal before: (750-500)/1 = 250 right of centre.
        // After: centre + 2*250 + pan = 750  =>  pan.x = -250.
        assertOffsetEquals(Offset(-250f, 0f), pan)
        // Verify the mapping really is a fixed point.
        val centre = Offset(500f, 325f)
        val mapped = centre + (focal - centre) * 2f + pan
        assertOffsetEquals(focal, mapped)
    }

    @Test
    fun zoomOutToFitRecentresAndZoomClampsAtMax() {
        val viewport = Size(1000f, 650f)
        val centre = Offset(500f, 325f)
        val (fitZoom, fitPan) = PreviewZoomMath.zoomAround(
            3f, Offset(200f, 100f), 1f, Offset(800f, 500f), viewport
        )
        assertEquals(1f, fitZoom, 0.001f)
        assertOffsetEquals(Offset.Zero, fitPan)

        val (maxZoom, _) = PreviewZoomMath.zoomAround(
            1f, Offset.Zero, 99f, centre, viewport
        )
        assertEquals(PreviewZoomMath.MAX_ZOOM, maxZoom, 0.001f)
    }

    @Test
    fun portraitPageCanBePannedVerticallyWhenZoomed() {
        // A4 report (595x842) fitted in a portrait phone viewport (400x700).
        val viewport = Size(400f, 700f)
        val pageW = 595f
        val pageH = 842f
        // Fit = min(400/595, 700/842) = 400/595 ~= 0.6723; page ~= 400 x 566.1
        val paper = PreviewZoomMath.paperSize(viewport, pageW, pageH)
        assertEquals(400f, paper.width, 0.01f)
        assertEquals(566.05f, paper.height, 0.01f)

        // At zoom 2 the page is taller than the viewport, so pan.y must move.
        val pan = PreviewZoomMath.panBy(
            Offset.Zero, 2f, Offset(0f, 300f), viewport, pageW, pageH
        )
        assertEquals(0f, pan.x, 0.01f)
        assertEquals((paper.height * 2f - viewport.height) / 2f, pan.y, 0.01f)
        // Pulling further clamps at the edge.
        val clamped = PreviewZoomMath.panBy(
            pan, 2f, Offset(0f, 5000f), viewport, pageW, pageH
        )
        assertEquals(pan.y, clamped.y, 0.01f)
    }

    @Test
    fun panByClampsAtEdges() {
        val viewport = Size(1000f, 650f)
        assertOffsetEquals(
            Offset(494.118f, 325f),
            PreviewZoomMath.panBy(Offset.Zero, 2f, Offset(5000f, 5000f), viewport)
        )
        assertOffsetEquals(
            Offset.Zero,
            PreviewZoomMath.panBy(Offset.Zero, 1f, Offset(50f, 50f), viewport)
        )
    }
}
