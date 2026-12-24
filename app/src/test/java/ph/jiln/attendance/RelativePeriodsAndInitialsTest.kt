package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.ReportFilterMemory
import ph.jiln.attendance.data.ReportPresetCodec
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.OverallReportBuilder
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.ui.initialsOf
import java.time.LocalDate
import java.time.YearMonth

/** Initials (suffixes ignored), relative Overall periods, presets and remembered report filters. */
class RelativePeriodsAndInitialsTest {

    // ---------- Initials ----------

    @Test
    fun initialsIgnoreGenerationalSuffixes() {
        assertEquals("JC", initialsOf("Juan Dela Cruz Jr."))
        assertEquals("JC", initialsOf("Juan Dela Cruz Jr"))
        assertEquals("JC", initialsOf("Juan Dela Cruz Sr."))
        assertEquals("JC", initialsOf("Juan Dela Cruz II"))
        assertEquals("JC", initialsOf("Juan Dela Cruz III"))
        assertEquals("JC", initialsOf("Juan Dela Cruz IV"))
        assertEquals("MS", initialsOf("Maria Clara   Santos   III"))
        assertEquals("JA", initialsOf("Jose Alvarez jr."))
    }

    @Test
    fun initialsStillHandlePlainAndSingleWordNames() {
        assertEquals("MS", initialsOf("Maria Santos"))
        assertEquals("M", initialsOf("Maria"))
        assertEquals("M", initialsOf("Maria II"))
        assertEquals("JS", initialsOf("Jr Smith"))
        assertEquals("J", initialsOf("Juan Jr."))
        assertEquals("?", initialsOf("   "))
    }

    // ---------- Relative Overall periods ----------

    @Test
    fun relativePeriodsResolveAgainstToday() {
        val today = LocalDate.of(2027, 1, 15)
        fun range(period: OverallPeriod) =
            OverallReportBuilder.effectiveRange(ReportSpec(kind = ReportKind.OVERALL, overallPeriod = period, asOf = today))

        assertEquals(LocalDate.of(2027, 1, 1) to LocalDate.of(2027, 1, 31), range(OverallPeriod.THIS_MONTH))
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31), range(OverallPeriod.LAST_MONTH))
        assertEquals(LocalDate.of(2027, 1, 1) to LocalDate.of(2027, 12, 31), range(OverallPeriod.THIS_YEAR))
        assertTrue(OverallPeriod.THIS_MONTH.isRelative)
        assertTrue(OverallPeriod.LAST_MONTH.isRelative)
        assertTrue(OverallPeriod.THIS_YEAR.isRelative)
        assertTrue(!OverallPeriod.MONTHLY.isRelative && !OverallPeriod.CUSTOM.isRelative)
    }

    @Test
    fun customDatesOnlyApplyToCustomRange() {
        val spec = ReportSpec(
            kind = ReportKind.OVERALL,
            overallPeriod = OverallPeriod.THIS_MONTH,
            asOf = LocalDate.of(2027, 3, 10),
            startDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 1, 31)
        )
        assertEquals(LocalDate.of(2027, 3, 1) to LocalDate.of(2027, 3, 31), OverallReportBuilder.effectiveRange(spec))
        // The file name uses the resolved range too.
        assertTrue(spec.fileName(ReportFormat.PDF).contains("2027-03-01_to_2027-03-31"))
    }

    // ---------- Presets ----------

    @Test
    fun presetWithRelativePeriodAlwaysUsesTheCurrentMonth() {
        val saved = ReportSetupState(
            month = YearMonth.of(2025, 6),
            overallPeriod = OverallPeriod.THIS_MONTH,
            includeGuests = true,
            format = ReportFormat.CSV
        )
        val decoded = ReportPresetCodec.decode(ReportPresetCodec.encode(saved))
        assertEquals(OverallPeriod.THIS_MONTH, decoded.overallPeriod)
        assertEquals(YearMonth.now(), decoded.month)
        assertTrue(decoded.includeGuests)
        assertEquals(ReportFormat.CSV, decoded.format)
    }

    // ---------- Remembered report filters ----------

    @Test
    fun rememberedFiltersDropDatesAndReopenOnTheCurrentPeriod() {
        val old = LocalDate.of(2024, 2, 10)
        val saved = ReportSetupState(
            month = YearMonth.of(2024, 2),
            sunday = old,
            monthsBack = 12,
            absentThreshold = 4,
            includeArchived = true,
            profileFilter = ph.jiln.attendance.data.Profile.YA,
            format = ReportFormat.CSV,
            includeGlossary = true,
            presetName = "stale"
        )
        val today = LocalDate.of(2027, 5, 20)
        val reopened = ReportFilterMemory.withCurrentPeriod(saved, today)
        assertEquals(YearMonth.of(2027, 5), reopened.month)
        assertNull(reopened.startDate)
        assertNull(reopened.endDate)
        assertNull(reopened.presetName)
        assertTrue(reopened.sunday!!.let { YearMonth.from(it) == YearMonth.of(2027, 5) })
        // Filters survive.
        assertEquals(12, reopened.monthsBack)
        assertEquals(4, reopened.absentThreshold)
        assertTrue(reopened.includeArchived)
        assertEquals(ph.jiln.attendance.data.Profile.YA, reopened.profileFilter)
        assertEquals(ReportFormat.CSV, reopened.format)
        assertTrue(reopened.includeGlossary)
    }

    @Test
    fun filterMapRoundTripsThroughJson() {
        val map = mapOf(
            ReportKind.TRENDS to ReportSetupState(monthsBack = 12, format = ReportFormat.CSV),
            ReportKind.ROSTER to ReportSetupState(includeArchived = true, profileFilter = ph.jiln.attendance.data.Profile.KKB)
        )
        val decoded = ReportFilterMemory.decodeMap(ReportFilterMemory.encodeMap(map))
        assertEquals(setOf(ReportKind.TRENDS, ReportKind.ROSTER), decoded.keys)
        assertEquals(12, decoded.getValue(ReportKind.TRENDS).monthsBack)
        assertEquals(ReportFormat.CSV, decoded.getValue(ReportKind.TRENDS).format)
        assertTrue(decoded.getValue(ReportKind.ROSTER).includeArchived)
        assertEquals(ph.jiln.attendance.data.Profile.KKB, decoded.getValue(ReportKind.ROSTER).profileFilter)
        assertTrue(ReportFilterMemory.decodeMap(null).isEmpty())
        assertTrue(ReportFilterMemory.decodeMap("not json").isEmpty())
    }
}
