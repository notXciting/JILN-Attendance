package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.OverallReportBuilder
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportLocationLabel
import ph.jiln.attendance.report.ReportSpec
import java.time.LocalDate
import java.time.YearMonth

class ReportLocationLabelTest {

    private val dec = YearMonth.of(2026, 12)
    private val today = LocalDate.of(2026, 12, 22)
    private val sunday = LocalDate.of(2026, 12, 13)

    private val mainLoc = Location(uuid = SyncIds.mainChurchUuid, name = "Main Church", isMainChurch = true, sortOrder = 0)

    private fun spec(
        kind: ReportKind,
        locationLabel: String? = null
    ): ReportSpec = ReportSpec(
        kind = kind,
        month = dec,
        sunday = sunday,
        asOf = today,
        locationLabel = locationLabel
    )

    // ---------- file names ----------

    @Test
    fun fileSafeSanitizesLocationNames() {
        assertEquals("Sto_Domingo", ReportLocationLabel.fileSafe("Sto. Domingo"))
        assertEquals("Main_Church_Topas_Sogod", ReportLocationLabel.fileSafe("Main Church, Topas Sogod"))
        assertEquals("Location", ReportLocationLabel.fileSafe("  "))
    }

    @Test
    fun fileNamesIncludeLocationForEveryKind() {
        val topas = "Topas Sogod"
        assertEquals(
            "JILN_Report_Monthly_Summary_Topas_Sogod_December_2026.pdf",
            spec(ReportKind.MONTHLY_SUMMARY, topas).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Sunday_Topas_Sogod_2026-12-13.pdf",
            spec(ReportKind.SUNDAY_SERVICE, topas).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Roster_Topas_Sogod_2026-12-22.csv",
            spec(ReportKind.ROSTER, topas).fileName(ReportFormat.CSV)
        )
        assertEquals(
            "JILN_Report_Trends_Topas_Sogod_July_2026_to_December_2026.pdf",
            spec(ReportKind.TRENDS, topas).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Follow_Up_Topas_Sogod_2026-12-22.pdf",
            spec(ReportKind.FOLLOW_UP, topas).copy(sunday = null).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Overall_Topas_Sogod_2026-12-01_to_2026-12-31.pdf",
            spec(ReportKind.OVERALL, topas).fileName(ReportFormat.PDF)
        )
    }

    @Test
    fun fileNamesFallBackToLocationWhenNoLabelWasResolved() {
        // The repository always resolves the label before exporting; this is
        // only the fallback for a direct builder call.
        assertEquals(
            "JILN_Report_Monthly_Summary_Location_December_2026.pdf",
            spec(ReportKind.MONTHLY_SUMMARY).fileName(ReportFormat.PDF)
        )
    }

    // ---------- report headers / document label ----------

    @Test
    fun buildersPutLocationInSubtitleAndDocument() {
        val topasSpec = spec(ReportKind.MONTHLY_SUMMARY, "Topas Sogod")
        val monthly = ReportBuilder.build(topasSpec, emptyList(), emptyList(), today, 0L)
        assertEquals("Topas Sogod", monthly.locationLabel)
        assertTrue(monthly.subtitle, monthly.subtitle.endsWith("· Location: Topas Sogod"))

        val sundayDoc = ReportBuilder.build(
            spec(ReportKind.SUNDAY_SERVICE, "Topas Sogod"), emptyList(), emptyList(), today, 0L
        )
        assertEquals("Topas Sogod", sundayDoc.locationLabel)
        assertTrue(sundayDoc.subtitle, sundayDoc.subtitle.endsWith("· Location: Topas Sogod"))

        val rosterDoc = ReportBuilder.build(
            spec(ReportKind.ROSTER, "Topas Sogod"), emptyList(), emptyList(), today, 0L
        )
        assertTrue(rosterDoc.subtitle, rosterDoc.subtitle.contains("· Location: Topas Sogod"))

        val trendsDoc = ReportBuilder.build(
            spec(ReportKind.TRENDS, "Topas Sogod"), emptyList(), emptyList(), today, 0L
        )
        assertTrue(trendsDoc.subtitle, trendsDoc.subtitle.endsWith("· Location: Topas Sogod"))

        val followUpDoc = ReportBuilder.build(
            spec(ReportKind.FOLLOW_UP, "Topas Sogod"), emptyList(), emptyList(), today, 0L
        )
        assertTrue(followUpDoc.subtitle, followUpDoc.subtitle.endsWith("· Location: Topas Sogod"))
    }

    @Test
    fun overallBuilderLabelsLocationScope() {
        val doc = OverallReportBuilder.build(
            spec(ReportKind.OVERALL, "Topas Sogod"), emptyList(), emptyList(),
            listOf(mainLoc), emptyList(), emptyList(), 0L
        )
        assertEquals("Topas Sogod", doc.locationLabel)
        assertTrue(doc.subtitle, doc.subtitle.contains("Location: Topas Sogod"))
    }

    @Test
    fun overallBuilderFallsBackToThePhoneLocation() {
        val doc = OverallReportBuilder.build(
            spec(ReportKind.OVERALL), emptyList(), emptyList(),
            listOf(mainLoc), emptyList(), emptyList(), 0L
        )
        assertEquals("Main Church", doc.locationLabel)
        assertTrue(doc.subtitle, doc.subtitle.contains("Location: Main Church"))
    }

    @Test
    fun unlabeledSpecFallsBackToLocationInHeader() {
        val doc = ReportBuilder.build(spec(ReportKind.MONTHLY_SUMMARY), emptyList(), emptyList(), today, 0L)
        assertEquals("Location", doc.locationLabel)
        assertTrue(doc.subtitle, doc.subtitle.endsWith("· Location: Location"))
    }
}
