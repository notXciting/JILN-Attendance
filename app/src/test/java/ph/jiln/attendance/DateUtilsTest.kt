package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.Profile
import java.time.LocalDate
import java.time.YearMonth

class DateUtilsTest {

    @Test
    fun sundaysOfDecember2026() {
        val sundays = DateUtils.sundaysOf(YearMonth.of(2026, 12))
        assertEquals(
            listOf(6, 13, 20, 27),
            sundays.map { it.dayOfMonth }
        )
    }

    @Test
    fun sundaysOfNovember2026_hasFive() {
        val sundays = DateUtils.sundaysOf(YearMonth.of(2026, 11))
        assertEquals(listOf(1, 8, 15, 22, 29), sundays.map { it.dayOfMonth })
    }

    @Test
    fun weekColumnMapping() {
        assertEquals(1, DateUtils.weekColumn(LocalDate.of(2026, 12, 6)))
        assertEquals(2, DateUtils.weekColumn(LocalDate.of(2026, 12, 13)))
        assertEquals(4, DateUtils.weekColumn(LocalDate.of(2026, 12, 27)))
        assertEquals(5, DateUtils.weekColumn(LocalDate.of(2026, 11, 29)))
        assertEquals(1, DateUtils.weekColumn(LocalDate.of(2026, 11, 1)))
    }

    @Test
    fun ageOnBirthdayBoundary() {
        val birth = LocalDate.of(1990, 6, 15)
        assertEquals(35, DateUtils.ageOn(birth, LocalDate.of(2026, 6, 14)))
        assertEquals(36, DateUtils.ageOn(birth, LocalDate.of(2026, 6, 15)))
        assertEquals(36, DateUtils.ageOn(birth, LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun suggestedProfiles() {
        assertEquals(Profile.M, DateUtils.suggestedProfile(45, Gender.MALE))
        assertEquals(Profile.W, DateUtils.suggestedProfile(45, Gender.FEMALE))
        assertEquals(Profile.YA, DateUtils.suggestedProfile(30, Gender.FEMALE))
        assertEquals(Profile.KKB, DateUtils.suggestedProfile(16, Gender.MALE))
        assertEquals(Profile.KIDS, DateUtils.suggestedProfile(8, Gender.FEMALE))
        assertEquals(Profile.KIDS, DateUtils.suggestedProfile(2, null))
        assertEquals(null, DateUtils.suggestedProfile(45, null))
        assertEquals(null, DateUtils.suggestedProfile(null, Gender.MALE))
    }

    @Test
    fun defaultSundayPicksTodayWhenSunday() {
        val sunday = LocalDate.of(2026, 12, 6)
        assertEquals(
            sunday,
            DateUtils.defaultSunday(YearMonth.of(2026, 12), sunday)
        )
        // Wednesday Dec 9 -> previous Sunday Dec 6
        assertEquals(
            sunday,
            DateUtils.defaultSunday(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 9))
        )
        // Before first Sunday (Dec 2) -> first Sunday Dec 6
        assertEquals(
            sunday,
            DateUtils.defaultSunday(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 2))
        )
    }

    @Test
    fun sheetFormats() {
        assertEquals("12/06/2026", DateUtils.formatSheetBirthdate(LocalDate.of(2026, 12, 6)))
        assertEquals("December 2026", DateUtils.formatMonthYear(YearMonth.of(2026, 12)))
        assertEquals("December_2026", DateUtils.formatFileMonth(YearMonth.of(2026, 12)))
        assertEquals("December 6, 2026", DateUtils.formatSheetWeek(LocalDate.of(2026, 12, 6)))
        assertEquals("DEC 6", DateUtils.formatSheetWeekShort(LocalDate.of(2026, 12, 6)))
        assertEquals("December_2026_Week_1", DateUtils.formatFileWeek(LocalDate.of(2026, 12, 6)))
        assertTrue(DateUtils.formatDisplay(LocalDate.of(2026, 12, 6)).startsWith("Sunday"))
    }
}
