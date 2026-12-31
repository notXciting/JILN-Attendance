package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.reportSetupIssue
import ph.jiln.attendance.report.reportSetupSummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Live setup summary and custom-range validation shown on the report setup page. */
class ReportSetupSummaryTest {

    private val march = YearMonth.of(2026, 3)

    private fun state(
        monthsBack: Int = 6,
        absent: Int = 3,
        archived: Boolean = false,
        profile: Profile? = null,
        period: OverallPeriod = OverallPeriod.MONTHLY,
        start: LocalDate? = null,
        end: LocalDate? = null,
        types: Set<String>? = null,
        guests: Boolean = false
    ) = ReportSetupState(
        month = march, sunday = LocalDate.of(2026, 3, 1), monthsBack = monthsBack,
        absentThreshold = absent, includeArchived = archived, profileFilter = profile,
        overallPeriod = period, startDate = start, endDate = end,
        gatheringTypeUuids = types, includeGuests = guests
    )

    @Test
    fun `every report kind has a non-blank coverage summary`() {
        for (kind in ReportKind.entries) {
            val text = reportSetupSummary(kind, state())
            assertTrue("$kind summary blank", text.isNotBlank())
        }
    }

    @Test
    fun `monthly and multi-month summaries name the period`() {
        assertEquals("March 2026", reportSetupSummary(ReportKind.MONTHLY_SUMMARY, state()))
        assertEquals("March 2026", reportSetupSummary(ReportKind.BIRTHDAY_CALENDAR, state()))
        assertEquals(
            "Last 6 months ending March 2026",
            reportSetupSummary(ReportKind.TRENDS, state())
        )
        assertEquals(
            "Last 12 months ending March 2026",
            reportSetupSummary(ReportKind.TRENDS, state(monthsBack = 12))
        )
        assertEquals(
            "First visits in the last 6 months ending March 2026",
            reportSetupSummary(ReportKind.FIRST_TIMER_RETENTION, state())
        )
        assertEquals("Year 2026", reportSetupSummary(ReportKind.ANNUAL_YEARBOOK, state()))
        assertEquals(
            "Sunday service · Mar 1, 2026",
            reportSetupSummary(ReportKind.SUNDAY_SERVICE, state())
        )
    }

    @Test
    fun `weekly wording follows the configured service day`() {
        // Mar 1, 2026 is a Sunday, so a Wednesday service falls back to the
        // month's default Wednesday for the configured service day.
        val wednesday = DateUtils.defaultWeeklyDay(march, DayOfWeek.WEDNESDAY)!!
        assertEquals(DayOfWeek.WEDNESDAY, wednesday.dayOfWeek)
        assertEquals(
            "Wednesday service · ${DateUtils.formatShort(wednesday)}",
            reportSetupSummary(ReportKind.SUNDAY_SERVICE, state(), DayOfWeek.WEDNESDAY)
        )
        assertEquals(
            "Absent 3+ Wednesdays in a row · as of today",
            reportSetupSummary(ReportKind.FOLLOW_UP, state(), DayOfWeek.WEDNESDAY)
        )
    }

    @Test
    fun `member, roster and gathering summaries reflect filters`() {
        assertEquals(
            "Last 6 months ending March 2026 · All profiles · members only",
            reportSetupSummary(ReportKind.MEMBER_ATTENDANCE_SUMMARY, state())
        )
        assertEquals(
            "Last 12 months ending March 2026 · W — Adult Women · guests included",
            reportSetupSummary(
                ReportKind.MEMBER_ATTENDANCE_SUMMARY,
                state(monthsBack = 12, profile = Profile.W, guests = true)
            )
        )
        assertEquals(
            "All profiles · archived hidden · as of today",
            reportSetupSummary(ReportKind.ROSTER, state())
        )
        assertEquals(
            "M — Adult Men · archived included · as of today",
            reportSetupSummary(ReportKind.ROSTER, state(profile = Profile.M, archived = true))
        )
        assertEquals(
            "March 2026 · all gathering types",
            reportSetupSummary(ReportKind.GATHERING_SUMMARY, state())
        )
        assertEquals(
            "March 2026 · 2 gathering types",
            reportSetupSummary(ReportKind.GATHERING_SUMMARY, state(types = setOf("a", "b")))
        )
        assertEquals(
            "March 2026 · 1 gathering type",
            reportSetupSummary(ReportKind.GATHERING_SUMMARY, state(types = setOf("a")))
        )
    }

    @Test
    fun `overall summary follows the chosen period and filters`() {
        val thisMonth = reportSetupSummary(
            ReportKind.OVERALL,
            state(period = OverallPeriod.THIS_MONTH, guests = true, types = setOf("a", "b"))
        )
        assertTrue(thisMonth.startsWith("This month · "))
        assertTrue(thisMonth.endsWith(" · 2 types · guests included"))
        // "This month" is relative to today, whatever today is.
        assertTrue(thisMonth.contains(DateUtils.formatShort(YearMonth.now().atDay(1))))

        val custom = reportSetupSummary(
            ReportKind.OVERALL,
            state(
                period = OverallPeriod.CUSTOM,
                start = LocalDate.of(2026, 3, 1),
                end = LocalDate.of(2026, 3, 15)
            )
        )
        assertEquals(
            "Custom range · Mar 1, 2026 – Mar 15, 2026 · all types · members only",
            custom
        )
    }

    @Test
    fun `custom range with end before start is the only invalid setup`() {
        val invalid = state(
            period = OverallPeriod.CUSTOM,
            start = LocalDate.of(2026, 3, 20),
            end = LocalDate.of(2026, 3, 10)
        )
        val issue = reportSetupIssue(ReportKind.OVERALL, invalid)
        assertTrue(issue != null && issue.contains("Mar 20, 2026"))
        // The same dates are fine when the period is not a custom range.
        assertNull(reportSetupIssue(ReportKind.OVERALL, state(period = OverallPeriod.MONTHLY)))
        // Same-day and ordered ranges are valid.
        assertNull(
            reportSetupIssue(
                ReportKind.OVERALL,
                state(
                    period = OverallPeriod.CUSTOM,
                    start = LocalDate.of(2026, 3, 10),
                    end = LocalDate.of(2026, 3, 10)
                )
            )
        )
        // No other report kind validates dates.
        assertNull(reportSetupIssue(ReportKind.TRENDS, invalid))
    }
}
