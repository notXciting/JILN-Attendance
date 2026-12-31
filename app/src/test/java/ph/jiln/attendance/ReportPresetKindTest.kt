package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.ReportFilterMemory
import ph.jiln.attendance.data.ReportPresets
import ph.jiln.attendance.data.ReportPresetCodec
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.ReportAudience
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import java.time.LocalDate

class ReportPresetKindTest {

    @Test
    fun encodeStoresKindAndSchemaAndDecodeKeepsTheSetup() {
        val state = ReportSetupState(
            monthsBack = 12,
            format = ReportFormat.XLSX,
            includeGuests = true,
            includeGlossary = true
        )
        val json = ReportPresetCodec.encode(state, ReportKind.TRENDS)
        assertEquals(ReportKind.TRENDS, ReportPresetCodec.kindOf(json))
        val decoded = ReportPresetCodec.decode(json)
        assertEquals(ReportFormat.XLSX, decoded.format)
        assertEquals(12, decoded.monthsBack)
        assertEquals(true, decoded.includeGuests)
        assertEquals(true, decoded.includeGlossary)
    }

    @Test
    fun everyKindRoundTripsThroughTheCodec() {
        for (kind in ReportKind.entries) {
            val json = ReportPresetCodec.encode(ReportSetupState(), kind)
            assertEquals(kind, ReportPresetCodec.kindOf(json))
        }
    }

    @Test
    fun oldRowsWithoutAKindAreOverallPresets() {
        // Shape written before schema 2 (Overall-only presets): no kind, no schema.
        val legacy = """{"month":"2026-01","sunday":null,"monthsBack":6,"absentThreshold":3,"includeArchived":false,"profileFilter":null,"format":"CSV","overallPeriod":"CUSTOM","startDate":"2026-01-01","endDate":"2026-01-31","gatheringTypeUuids":null,"includeGuests":false,"includeGlossary":false}"""
        assertEquals(ReportKind.OVERALL, ReportPresetCodec.kindOf(legacy))
        val decoded = ReportPresetCodec.decode(legacy)
        assertEquals(ReportFormat.CSV, decoded.format)
        assertEquals(OverallPeriod.CUSTOM, decoded.overallPeriod)
        assertEquals(LocalDate.of(2026, 1, 1), decoded.startDate)
        assertEquals(LocalDate.of(2026, 1, 31), decoded.endDate)
    }

    @Test
    fun unknownOrBrokenJsonFallsBackToOverall() {
        assertEquals(ReportKind.OVERALL, ReportPresetCodec.kindOf("""{"kind":"SOMETHING_NEW"}"""))
        assertEquals(ReportKind.OVERALL, ReportPresetCodec.kindOf("not json"))
        assertEquals(ReportKind.OVERALL, ReportPresetCodec.kindOf(""))
    }

    @Test
    fun audienceRoundTripsAndLegacyRowsAreInternal() {
        val pub = ReportSetupState(audience = ReportAudience.PUBLIC)
        assertEquals(ReportAudience.PUBLIC, ReportPresetCodec.decode(ReportPresetCodec.encode(pub)).audience)
        assertEquals(ReportAudience.INTERNAL, ReportPresetCodec.decode(ReportPresetCodec.encode(ReportSetupState())).audience)
        val legacy = """{"month":"2026-01","format":"PDF","overallPeriod":"MONTHLY"}"""
        assertEquals(ReportAudience.INTERNAL, ReportPresetCodec.decode(legacy).audience)
        val bogus = """{"month":"2026-01","format":"PDF","overallPeriod":"MONTHLY","audience":"EVERYONE"}"""
        assertEquals(ReportAudience.INTERNAL, ReportPresetCodec.decode(bogus).audience)
    }

    @Test
    fun filterMemoryMapKeepsTheKindOfEachEntry() {
        val map = mapOf(
            ReportKind.TRENDS to ReportSetupState(monthsBack = 12),
            ReportKind.SUNDAY_SERVICE to ReportSetupState(absentThreshold = 4)
        )
        val decoded = ReportFilterMemory.decodeMap(ReportFilterMemory.encodeMap(map))
        assertEquals(setOf(ReportKind.TRENDS, ReportKind.SUNDAY_SERVICE), decoded.keys)
        assertEquals(12, decoded[ReportKind.TRENDS]!!.monthsBack)
        assertEquals(4, decoded[ReportKind.SUNDAY_SERVICE]!!.absentThreshold)
    }

    @Test
    fun presetsAreOfferedOnlyOnReportsWithFiltersWorthReusing() {
        val withPresets = setOf(
            ReportKind.OVERALL,
            ReportKind.ROSTER,
            ReportKind.FOLLOW_UP,
            ReportKind.MEMBER_ATTENDANCE_SUMMARY,
            ReportKind.GATHERING_SUMMARY
        )
        for (kind in ReportKind.entries) {
            assertEquals(kind.name, kind in withPresets, ReportPresets.supports(kind))
        }
    }

    @Test
    fun singlePeriodReportsHaveNoPresetCard() {
        val noPresets = listOf(
            ReportKind.MONTHLY_SUMMARY,
            ReportKind.SUNDAY_SERVICE,
            ReportKind.TRENDS,
            ReportKind.FIRST_TIMER_RETENTION,
            ReportKind.CARE_STATUS,
            ReportKind.BIRTHDAY_CALENDAR,
            ReportKind.DATA_QUALITY,
            ReportKind.ANNUAL_YEARBOOK
        )
        for (kind in noPresets) {
            assertEquals(kind.name, false, ReportPresets.supports(kind))
        }
    }
}
