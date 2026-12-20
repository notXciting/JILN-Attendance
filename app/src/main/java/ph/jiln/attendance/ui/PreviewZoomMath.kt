package ph.jiln.attendance.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/**
 * Pure zoom/pan maths for the preview screens.
 *
 * A page of [pageWidth] x [pageHeight] points is fitted into the viewport
 * and centred. A graphicsLayer scales it about its centre and then
 * translates it by [pan], so a page point p (relative to the page centre)
 * lands at `viewportCentre + zoom * p + pan`. Zooming around a focal point
 * keeps the page point under that focal point fixed on screen.
 *
 * Callers pass the real page size (the sheet is landscape 936x612, reports
 * are portrait A4 595x842, QR cards are portrait Letter 612x792) so pan
 * limits match the page that is actually shown.
 */
object PreviewZoomMath {

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 6f
    const val DOUBLE_TAP_ZOOM = 2.5f

    const val SHEET_PAGE_WIDTH = 936f
    const val SHEET_PAGE_HEIGHT = 612f

    /** Unscaled page size in the same units as [viewport] (pixels). */
    fun paperSize(
        viewport: Size,
        pageWidth: Float = SHEET_PAGE_WIDTH,
        pageHeight: Float = SHEET_PAGE_HEIGHT
    ): Size {
        if (viewport.width <= 0f || viewport.height <= 0f || pageWidth <= 0f || pageHeight <= 0f) {
            return Size.Zero
        }
        val fit = min(viewport.width / pageWidth, viewport.height / pageHeight)
        return Size(pageWidth * fit, pageHeight * fit)
    }

    fun clampZoom(zoom: Float): Float = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

    /**
     * Clamps [pan] so the scaled page can never be dragged so far that
     * its edge leaves the viewport on an axis where it overflows; on axes
     * where the scaled page is smaller than the viewport it stays centred.
     */
    fun clampPan(
        pan: Offset,
        zoom: Float,
        viewport: Size,
        pageWidth: Float = SHEET_PAGE_WIDTH,
        pageHeight: Float = SHEET_PAGE_HEIGHT
    ): Offset {
        if (viewport.width <= 0f || viewport.height <= 0f) return Offset.Zero
        val z = clampZoom(zoom)
        val paper = paperSize(viewport, pageWidth, pageHeight)
        val maxX = max(0f, (paper.width * z - viewport.width) / 2f)
        val maxY = max(0f, (paper.height * z - viewport.height) / 2f)
        return Offset(
            pan.x.coerceIn(-maxX, maxX),
            pan.y.coerceIn(-maxY, maxY)
        )
    }

    /**
     * Returns the (zoom, pan) after zooming from [currentZoom]/[pan] to
     * [targetZoom] while keeping the page point under [focal] fixed.
     * [focal] and [pan] are in viewport coordinates.
     */
    fun zoomAround(
        currentZoom: Float,
        pan: Offset,
        targetZoom: Float,
        focal: Offset,
        viewport: Size,
        pageWidth: Float = SHEET_PAGE_WIDTH,
        pageHeight: Float = SHEET_PAGE_HEIGHT
    ): Pair<Float, Offset> {
        val newZoom = clampZoom(targetZoom)
        if (viewport.width <= 0f || viewport.height <= 0f || currentZoom <= 0f) {
            return newZoom to if (newZoom <= MIN_ZOOM) Offset.Zero else pan
        }
        val centre = Offset(viewport.width / 2f, viewport.height / 2f)
        val fromCentre = focal - centre
        val ratio = newZoom / currentZoom
        // focal = centre + newZoom * p + newPan, with
        // p = (focal - centre - pan) / currentZoom  =>  solve for newPan.
        val adjusted = fromCentre - (fromCentre - pan) * ratio
        return newZoom to clampPan(adjusted, newZoom, viewport, pageWidth, pageHeight)
    }

    /** Pans by [delta] (viewport units) and clamps the result. */
    fun panBy(
        pan: Offset,
        zoom: Float,
        delta: Offset,
        viewport: Size,
        pageWidth: Float = SHEET_PAGE_WIDTH,
        pageHeight: Float = SHEET_PAGE_HEIGHT
    ): Offset = clampPan(pan + delta, zoom, viewport, pageWidth, pageHeight)
}
