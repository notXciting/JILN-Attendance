package ph.jiln.attendance.export

/**
 * Fits text into a fixed-size attendance-sheet cell (member name, phone,
 * period heading) by shrinking the font first and then wrapping onto more
 * lines. Nothing is ever cut off with an ellipsis. Pure JVM so the rules are
 * unit-tested; the sheet preview, print/PDF renderer and DOCX writer all use
 * the same sizing rules.
 */
object SheetTextFit {

    fun interface Measure {
        fun width(text: String, size: Float, bold: Boolean): Float
    }

    data class Fitted(val lines: List<String>, val size: Float, val lineHeight: Float) {
        val height: Float get() = lines.size * lineHeight
    }

    /**
     * Greedy word wrap at [size] inside [maxWidth]. A single word wider than
     * the line is broken by characters so it still fits.
     */
    fun wrap(text: String, size: Float, maxWidth: Float, bold: Boolean, measure: Measure): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("")
        if (maxWidth <= 0f) return listOf(text)
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measure.width(candidate, size, bold) <= maxWidth) {
                current = candidate
                continue
            }
            if (current.isNotEmpty()) {
                lines += current
                current = ""
            }
            if (measure.width(word, size, bold) <= maxWidth) {
                current = word
                continue
            }
            // Long word: break it by characters.
            var chunk = ""
            for (ch in word) {
                val next = chunk + ch
                if (chunk.isNotEmpty() && measure.width(next, size, bold) > maxWidth) {
                    lines += chunk
                    chunk = ch.toString()
                } else {
                    chunk = next
                }
            }
            current = chunk
        }
        if (current.isNotEmpty()) lines += current
        if (lines.isEmpty()) lines += ""
        return lines
    }

    /**
     * Picks the largest [sizes] entry (descending list) at which [text] fits
     * in at most [maxLines] lines and its block height fits [maxHeight].
     * Falls back to the smallest size wrapped without a line limit.
     */
    fun fit(
        text: String,
        maxWidth: Float,
        maxHeight: Float,
        sizes: List<Float>,
        maxLines: Int,
        bold: Boolean,
        measure: Measure,
        lineHeightFactor: Float = 1.12f
    ): Fitted {
        val descending = sizes.sortedDescending()
        val minSize = descending.lastOrNull() ?: 10f
        val allowed = maxLines.coerceAtLeast(1)
        for (linesWanted in 1..allowed) {
            for (size in descending) {
                val lineHeight = size * lineHeightFactor
                val wrapped = wrap(text, size, maxWidth, bold, measure)
                if (wrapped.size <= linesWanted && wrapped.size * lineHeight <= maxHeight + 0.01f) {
                    return Fitted(wrapped, size, lineHeight)
                }
            }
        }
        // Even the smallest size with more lines than allowed: keep every line.
        val lineHeight = minSize * lineHeightFactor
        val wrapped = wrap(text, minSize, maxWidth, bold, measure)
        return Fitted(wrapped, minSize, lineHeight)
    }
}
