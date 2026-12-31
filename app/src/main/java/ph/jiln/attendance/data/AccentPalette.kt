package ph.jiln.attendance.data

/**
 * Pure sRGB luminance / contrast math used for custom accent colors (5.2) and
 * the contrast guardrails that keep text readable on every generated palette.
 * No Android imports, so it is unit-tested on the JVM.
 */
object ContrastMath {
    const val WHITE: Int = 0xFFFFFFFF.toInt()
    const val BLACK: Int = 0xFF000000.toInt()
    const val LIGHT_BACKGROUND: Int = 0xFFF2F5FA.toInt()
    const val DARK_BACKGROUND: Int = 0xFF0D1526.toInt()

    fun red(argb: Int): Int = (argb shr 16) and 0xFF
    fun green(argb: Int): Int = (argb shr 8) and 0xFF
    fun blue(argb: Int): Int = argb and 0xFF

    private fun channel(value: Int): Double {
        val s = value / 255.0
        return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    /** WCAG relative luminance (0 = black, 1 = white). */
    fun luminance(argb: Int): Double =
        0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb))

    /** WCAG contrast ratio between two opaque colors (1.0 .. 21.0). */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    fun mix(a: Int, b: Int, t: Double): Int {
        val k = t.coerceIn(0.0, 1.0)
        fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or
            (ch(red(a), red(b)) shl 16) or
            (ch(green(a), green(b)) shl 8) or
            ch(blue(a), blue(b))
    }
}

/** The six accent roles generated from a custom seed, as ARGB ints. */
data class SeedPalette(
    val primaryLight: Int,
    val containerLight: Int,
    val onContainerLight: Int,
    val primaryDark: Int,
    val containerDark: Int,
    val onContainerDark: Int
)

/**
 * Builds a Material-style accent palette from any seed color. Every text
 * color is nudged until it passes the [MIN_CONTRAST] guardrail, so a user's
 * favorite color can never produce unreadable buttons or labels.
 */
object AccentPalette {
    const val MIN_CONTRAST = 4.5
    private const val WHITE = ContrastMath.WHITE
    private const val BLACK = ContrastMath.BLACK

    /** Ready-made custom seed choices shown in Appearance. */
    val PRESETS: List<Int> = listOf(
        0xFF1D4ED8.toInt(),
        0xFF0E7490.toInt(),
        0xFF047857.toInt(),
        0xFF4D7C0F.toInt(),
        0xFFB45309.toInt(),
        0xFF9A3412.toInt(),
        0xFFBE123C.toInt(),
        0xFFA21CAF.toInt(),
        0xFF6D28D9.toInt(),
        0xFF334155.toInt()
    )

    fun normalize(seedArgb: Int): Int = seedArgb or BLACK

    /**
     * The text color (white or black) that reads best on [bg]. One of the two
     * always reaches at least 4.58:1, so generated accents stay readable.
     */
    fun textOn(bg: Int): Int =
        if (ContrastMath.contrastRatio(WHITE, bg) >= ContrastMath.contrastRatio(BLACK, bg)) WHITE else BLACK

    /**
     * Moves [fg] toward black or white (whichever is farther from [bg]) until
     * it reaches [minRatio] against [bg]. Returns the adjusted opaque color.
     */
    fun ensureContrast(fg: Int, bg: Int, minRatio: Double = MIN_CONTRAST): Int {
        var color = fg or BLACK
        if (ContrastMath.contrastRatio(color, bg) >= minRatio) return color
        val target = if (ContrastMath.luminance(bg) > 0.4) BLACK else WHITE
        var step = 0
        while (ContrastMath.contrastRatio(color, bg) < minRatio && step < 60) {
            color = ContrastMath.mix(color, target, 0.08)
            step++
        }
        return color
    }

    fun fromSeed(seedArgb: Int): SeedPalette {
        val seed = normalize(seedArgb)
        val primaryLight = ensureContrast(seed, WHITE)
        val primaryDark = ensureContrast(seed, ContrastMath.DARK_BACKGROUND)
        val containerLight = ContrastMath.mix(seed, WHITE, 0.86)
        val onContainerLight = ensureContrast(primaryLight, containerLight)
        val containerDark = ContrastMath.mix(seed, ContrastMath.DARK_BACKGROUND, 0.72)
        val onContainerDark = ensureContrast(seed, containerDark)
        return SeedPalette(
            primaryLight = primaryLight,
            containerLight = containerLight,
            onContainerLight = onContainerLight,
            primaryDark = primaryDark,
            containerDark = containerDark,
            onContainerDark = onContainerDark
        )
    }
}
