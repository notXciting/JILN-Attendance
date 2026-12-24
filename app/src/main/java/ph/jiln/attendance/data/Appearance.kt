package ph.jiln.attendance.data

/** User appearance preferences (Phase 1). Stored in DataStore as enum names. */

enum class ThemeMode(val label: String) {
    SYSTEM("Follow system"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

enum class AccentTheme(val label: String, val description: String) {
    NAVY_GOLD("Navy & Gold", "Church navy with gold accents"),
    ROYAL_BLUE("Royal Blue", "Bright blue with gold accents"),
    FOREST("Forest Green", "Deep green with gold accents"),
    BURGUNDY("Burgundy", "Deep red with gold accents"),
    BLACK_WHITE("Black & White", "Monochrome black with white accents"),
    TEAL("Teal", "Calm blue-green with gold accents"),
    PURPLE("Purple", "Deep violet with gold accents"),
    ROSE("Rose", "Warm rose-red with gold accents");

    companion object {
        fun fromName(name: String?): AccentTheme =
            entries.firstOrNull { it.name == name } ?: NAVY_GOLD
    }
}

/** How tab labels behave in the bottom bar at large font scales. */
enum class TabLabelMode(val label: String) {
    AUTO("Auto (fit)"),
    ALWAYS("Always show"),
    ICONS_ONLY("Icons only");

    companion object {
        fun fromName(name: String?): TabLabelMode =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/** In-app text size multiplier applied on top of the system font scale. */
enum class TextSizeOption(val label: String, val scale: Float) {
    SYSTEM("System", 1.0f),
    LARGE("Large", 1.15f),
    LARGEST("Largest", 1.3f);

    companion object {
        fun fromName(name: String?): TextSizeOption =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

/** In-app UI (density) size multiplier: spacing and controls grow/shrink. */
enum class UiSizeOption(val label: String, val scale: Float) {
    COMPACT("Compact", 0.9f),
    STANDARD("Standard", 1.0f),
    LARGE("Large", 1.15f);

    companion object {
        fun fromName(name: String?): UiSizeOption =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

/** Pure math for appearance scaling and bottom-bar label fitting. */
object AppearanceMath {

    const val MAX_FONT_SCALE = 2.0f
    const val MIN_FONT_SCALE = 0.8f
    const val MIN_UI_SCALE = 0.85f
    const val MAX_UI_SCALE = 1.15f
    const val MIN_LABEL_SP = 9f

    /** System font scale combined with the in-app text option, capped. */
    fun effectiveFontScale(systemFontScale: Float, textScale: Float): Float =
        (systemFontScale * textScale).coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)

    fun uiScale(scale: Float): Float =
        scale.coerceIn(MIN_UI_SCALE, MAX_UI_SCALE)

    /**
     * Font scale to hand to [androidx.compose.ui.unit.Density] when the
     * density itself is multiplied by the UI scale: dividing keeps the
     * *rendered* text size equal to [effectiveFontScale] while dp-based
     * sizes (padding, controls) grow/shrink with the UI option.
     */
    fun densityFontScale(systemFontScale: Float, textScale: Float, uiScale: Float): Float =
        effectiveFontScale(systemFontScale, textScale) / uiScale(uiScale)

    /**
     * Shrinks a label's font size so its measured width fits [availableWidthPx]
     * on one line. [textWidthAtBasePx] is the text width measured at [baseSp].
     * Never returns below [MIN_LABEL_SP] so the label stays readable.
     */
    fun fittedLabelSp(
        baseSp: Float,
        textWidthAtBasePx: Float,
        availableWidthPx: Float,
        minSp: Float = MIN_LABEL_SP
    ): Float {
        if (textWidthAtBasePx <= 0f || availableWidthPx <= 0f) return baseSp
        if (textWidthAtBasePx <= availableWidthPx) return baseSp
        return (baseSp * availableWidthPx / textWidthAtBasePx).coerceAtLeast(minSp)
    }
}
