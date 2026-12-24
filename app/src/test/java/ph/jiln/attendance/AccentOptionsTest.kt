package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AccentTheme

/** Guards the accent colour list in Appearance settings. */
class AccentOptionsTest {

    @Test
    fun accentListIncludesMonochromeAndMoreChoices() {
        val labels = AccentTheme.entries.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        assertTrue("Black & White" in labels)
        assertTrue("Teal" in labels)
        assertTrue("Purple" in labels)
        assertTrue("Rose" in labels)
        assertTrue("every accent has a description", AccentTheme.entries.all { it.description.isNotBlank() })
        // The original four stay first and unchanged.
        assertEquals(
            listOf("Navy & Gold", "Royal Blue", "Forest Green", "Burgundy"),
            labels.take(4)
        )
    }

    @Test
    fun accentParsingReadsTheNewNames() {
        assertEquals(AccentTheme.BLACK_WHITE, AccentTheme.fromName("BLACK_WHITE"))
        assertEquals(AccentTheme.TEAL, AccentTheme.fromName("TEAL"))
        assertEquals(AccentTheme.NAVY_GOLD, AccentTheme.fromName("bogus"))
    }
}
