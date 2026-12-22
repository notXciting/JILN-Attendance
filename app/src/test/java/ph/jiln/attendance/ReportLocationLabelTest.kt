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
    private val topasLoc = Location(uuid = SyncIds.topasSogodUuid, name = "Topas Sogod", sortOrder = 1)
    private val domingoLoc = Location(uuid = "loc-domingo", name = "Sto. Domingo", sortOrder = 2)
    private val locations = listOf(mainLoc, topasLoc, domingoLoc)

    private fun spec(
        kind: ReportKind,
        locationUuid: String? = null,
        locationUuids: Set<String>? = null,
        locationLabel: String? = null
    ): ReportSpec = ReportSpec(
        kind = kind,
        month = dec,
        sunday = sunday,
        asOf = today,
        locationUuid = locationUuid,
        locationUuids = locationUuids,
        locationLabel = locationLabel
    )

    private fun resolved(s: ReportSpec): ReportSpec =
        s.copy(locationLabel = ReportLocationLabel.forSpec(s, locations))

    // ---------- label resolution ----------

    @Test
    fun singleLocationReportUsesSelectedLocation() {
        assertEquals(
            "Topas Sogod",
            ReportLocationLabel.forSpec(spec(ReportKind.MONTHLY_SUMMARY, locationUuid = SyncIds.topasSogodUuid), locations)
        )
        assertEquals(
            "Sto. Domingo",
            ReportLocationLabel.forSpec(spec(ReportKind.SUNDAY_SERVICE, locationUuid = "loc-domingo"), locations)
        )
    }

    @Test
    fun singleLocationReportDefaultsToMainChurch() {
        assertEquals(
            "Main Church",
            ReportLocationLabel.forSpec(spec(ReportKind.TRENDS), locations)
        )
        assertEquals(
            "Main Church",
            ReportLocationLabel.forSpec(spec(ReportKind.ROSTER, locationUuid = SyncIds.mainChurchUuid), locations)
        )
    }

    @Test
    fun overallAllLocationsLabel() {
        assertEquals(
            "All Locations",
            ReportLocationLabel.forSpec(spec(ReportKind.OVERALL), locations)
        )
        assertEquals(
            "All Locations",
            ReportLocationLabel.forSpec(spec(ReportKind.OVERALL, locationUuids = emptySet()), locations)
        )
    }

    @Test
    fun overallSubsetKeepsLocationDisplayOrder() {
        // Set order is reversed on purpose; display order (Main, Topas) wins.
        assertEquals(
            "Main Church, Topas Sogod",
            ReportLocationLabel.forSpec(
                spec(ReportKind.OVERALL, locationUuids = setOf(SyncIds.topasSogodUuid, SyncIds.mainChurchUuid)),
                locations
            )
        )
        assertEquals(
            "Topas Sogod",
            ReportLocationLabel.forSpec(
                spec(ReportKind.OVERALL, locationUuids = setOf(SyncIds.topasSogodUuid)),
                locations
            )
        )
    }

    // ---------- file names ----------

    @Test
    fun fileSafeSanitizesLocationNames() {
        assertEquals("Sto_Domingo", ReportLocationLabel.fileSafe("Sto. Domingo"))
        assertEquals("Main_Church_Topas_Sogod", ReportLocationLabel.fileSafe("Main Church, Topas Sogod"))
        assertEquals("Location", ReportLocationLabel.fileSafe("  "))
    }

    @Test
    fun fileNamesIncludeLocationForEveryKind() {
        val topas = SyncIds.topasSogodUuid
        assertEquals(
            "JILN_Report_Monthly_Summary_Topas_Sogod_December_2026.pdf",
            resolved(spec(ReportKind.MONTHLY_SUMMARY, locationUuid = topas)).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Sunday_Topas_Sogod_2026-12-13.pdf",
            resolved(spec(ReportKind.SUNDAY_SERVICE, locationUuid = topas)).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Roster_Topas_Sogod_2026-12-22.csv",
            resolved(spec(ReportKind.ROSTER, locationUuid = topas)).fileName(ReportFormat.CSV)
        )
        assertEquals(
            "JILN_Report_Trends_Topas_Sogod_July_2026_to_December_2026.pdf",
            resolved(spec(ReportKind.TRENDS, locationUuid = topas)).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Follow_Up_Topas_Sogod_2026-12-22.pdf",
            resolved(spec(ReportKind.FOLLOW_UP, locationUuid = topas).copy(sunday = null)).fileName(ReportFormat.PDF)
        )
    }

    @Test
    fun fileNamesDefaultToMainChurchAndAllLocations() {
        assertEquals(
            "JILN_Report_Monthly_Summary_Main_Church_December_2026.pdf",
            spec(ReportKind.MONTHLY_SUMMARY).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Overall_All_Locations_2026-12-01_to_2026-12-31.pdf",
            spec(ReportKind.OVERALL).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Overall_Main_Church_Topas_Sogod_2026-12-01_to_2026-12-31.pdf",
            resolved(
                spec(ReportKind.OVERALL, locationUuids = setOf(SyncIds.topasSogodUuid, SyncIds.mainChurchUuid))
            ).fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Sunday_Sto_Domingo_2026-12-13.csv",
            resolved(spec(ReportKind.SUNDAY_SERVICE, locationUuid = "loc-domingo")).fileName(ReportFormat.CSV)
        )
    }

    // ---------- report headers / document label ----------

    @Test
    fun buildersPutLocationInSubtitleAndDocument() {
        val topasSpec = resolved(spec(ReportKind.MONTHLY_SUMMARY, locationUuid = SyncIds.topasSogodUuid))
        val monthly = ReportBuilder.build(topasSpec, emptyList(), emptyList(), today, 0L)
        assertEquals("Topas Sogod", monthly.locationLabel)
        assertTrue(monthly.subtitle, monthly.subtitle.endsWith("· Location: Topas Sogod"))

        val sundayDoc = ReportBuilder.build(
            resolved(spec(ReportKind.SUNDAY_SERVICE, locationUuid = SyncIds.topasSogodUuid)),
            emptyList(), emptyList(), today, 0L
        )
        assertEquals("Topas Sogod", sundayDoc.locationLabel)
        assertTrue(sundayDoc.subtitle, sundayDoc.subtitle.endsWith("· Location: Topas Sogod"))

        val rosterDoc = ReportBuilder.build(
            resolved(spec(ReportKind.ROSTER, locationUuid = SyncIds.topasSogodUuid)),
            emptyList(), emptyList(), today, 0L
        )
        assertTrue(rosterDoc.subtitle, rosterDoc.subtitle.contains("· Home location: Topas Sogod"))

        val trendsDoc = ReportBuilder.build(
            resolved(spec(ReportKind.TRENDS, locationUuid = SyncIds.topasSogodUuid)),
            emptyList(), emptyList(), today, 0L
        )
        assertTrue(trendsDoc.subtitle, trendsDoc.subtitle.endsWith("· Location: Topas Sogod"))

        val followUpDoc = ReportBuilder.build(
            resolved(spec(ReportKind.FOLLOW_UP, locationUuid = SyncIds.topasSogodUuid)),
            emptyList(), emptyList(), today, 0L
        )
        assertTrue(followUpDoc.subtitle, followUpDoc.subtitle.endsWith("· Location: Topas Sogod"))
    }

    @Test
    fun overallBuilderLabelsLocationScope() {
        val allDoc = OverallReportBuilder.build(
            spec(ReportKind.OVERALL), emptyList(), emptyList(), locations, emptyList(), emptyList(), 0L
        )
        assertEquals("All Locations", allDoc.locationLabel)
        assertTrue(allDoc.subtitle, allDoc.subtitle.contains("Locations: All"))

        val topasDoc = OverallReportBuilder.build(
            resolved(spec(ReportKind.OVERALL, locationUuids = setOf(SyncIds.topasSogodUuid))),
            emptyList(), emptyList(), locations, emptyList(), emptyList(), 0L
        )
        assertEquals("Topas Sogod", topasDoc.locationLabel)
        assertTrue(topasDoc.subtitle, topasDoc.subtitle.contains("Location: Topas Sogod"))
    }

    @Test
    fun unlabeledSpecFallsBackToMainChurchInHeader() {
        val doc = ReportBuilder.build(spec(ReportKind.MONTHLY_SUMMARY), emptyList(), emptyList(), today, 0L)
        assertEquals("Main Church", doc.locationLabel)
        assertTrue(doc.subtitle, doc.subtitle.endsWith("· Location: Main Church"))
    }
}
