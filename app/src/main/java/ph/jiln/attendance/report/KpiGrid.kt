package ph.jiln.attendance.report

/**
 * Pure layout math for the report KPI tile grid. Kept Android-free so it is
 * unit-testable on the JVM; [ReportPainter] only measures text and draws.
 *
 * Column count is picked from the item count (1→1, 2→2, 3→3, 4→4, 5–6→3,
 * 7+→4 capped at 4). Every row stretches its tiles to fill the full content
 * width — including a short last row — so the grid always ends flush with
 * the page margins and looks uniform regardless of item count.
 */
object KpiGrid {

    data class Tile(val x: Float, val y: Float, val width: Float, val height: Float)

    const val GAP = 8f
    const val TILE_HEIGHT = 46f
    const val TALL_TILE_HEIGHT = 58f

    fun columnsFor(itemCount: Int): Int = when {
        itemCount <= 0 -> 0
        itemCount == 1 -> 1
        itemCount == 2 -> 2
        itemCount == 3 -> 3
        itemCount == 4 -> 4
        itemCount <= 6 -> 3
        else -> 4
    }

    fun rowCount(itemCount: Int): Int {
        val cols = columnsFor(itemCount)
        if (cols == 0) return 0
        return (itemCount + cols - 1) / cols
    }

    /** Tiles in reading order, row by row; rows stretch to [contentWidth]. */
    fun layout(
        itemCount: Int,
        contentWidth: Float,
        originX: Float,
        originY: Float,
        tileHeight: Float = TILE_HEIGHT,
        gap: Float = GAP
    ): List<Tile> {
        if (itemCount <= 0 || contentWidth <= 0f) return emptyList()
        val cols = columnsFor(itemCount)
        val tiles = mutableListOf<Tile>()
        var remaining = itemCount
        var row = 0
        while (remaining > 0) {
            val inRow = minOf(cols, remaining)
            val tileW = (contentWidth - (inRow - 1) * gap) / inRow
            val y = originY + row * (tileHeight + gap)
            for (col in 0 until inRow) {
                tiles += Tile(
                    x = originX + col * (tileW + gap),
                    y = y,
                    width = tileW,
                    height = tileHeight
                )
            }
            remaining -= inRow
            row++
        }
        return tiles
    }

    fun totalHeight(itemCount: Int, tileHeight: Float = TILE_HEIGHT, gap: Float = GAP): Float {
        val rows = rowCount(itemCount)
        if (rows == 0) return 0f
        return rows * tileHeight + (rows - 1) * gap
    }
}
