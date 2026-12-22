package ph.jiln.attendance.ui

/**
 * Pure sizing for the report-preview "What the numbers mean" dialog.
 * Kept Android-free so it is unit-testable; the dialog itself only applies
 * these numbers via `BoxWithConstraints`.
 *
 * The dialog is nearly full phone width (16.dp margins each side), capped
 * at [MAX_WIDTH_DP] on tablets, and never taller than [MAX_HEIGHT_FRACTION]
 * of the available height — long glossaries (e.g. Monthly) scroll inside
 * the card instead of making it excessively tall.
 */
object GlossaryDialogSizing {

    const val MAX_WIDTH_DP = 560f
    const val SIDE_MARGIN_DP = 16f
    const val MAX_HEIGHT_FRACTION = 0.70f

    /** Dialog width for a window [screenWidthDp] wide: full width minus margins, capped. */
    fun widthDp(screenWidthDp: Float): Float =
        (screenWidthDp - 2f * SIDE_MARGIN_DP).coerceIn(0f, MAX_WIDTH_DP)

    /** Maximum dialog height for a window [screenHeightDp] tall. */
    fun maxHeightDp(screenHeightDp: Float): Float =
        (screenHeightDp * MAX_HEIGHT_FRACTION).coerceAtLeast(0f)
}
