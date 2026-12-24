package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ReportPresetCodec
import ph.jiln.attendance.report.KpiGrid
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class ReportGlossaryAndKpiGridTest {

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val members = listOf(
        Person(uuid = "p1", name = "Ana Reyes", profile = Profile.W.code, createdAt = millis(LocalDate.of(2026, 11, 1))),
        Person(uuid = "p2", name = "Juan Cruz", profile = Profile.M.code, createdAt = millis(LocalDate.of(2026, 11, 1)))
    )
    private val attendance = listOf(
        LegacyAttendance(personUuid = "p1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
        LegacyAttendance(personUuid = "p2", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
        LegacyAttendance(personUuid = "p1", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay())
    )
    private val today = LocalDate.of(2026, 12, 16)
    private val dec = YearMonth.of(2026, 12)

    private fun build(kind: ReportKind, includeGlossary: Boolean = false) = ReportBuilder.build(
        ReportSpec(kind, month = dec, sunday = LocalDate.of(2026, 12, 13), asOf = today, includeGlossary = includeGlossary),
        members, attendance, today = today, generatedAtMillis = 0L
    )

    /** KPI labels deliberately left without a definition ("Period" was removed on request). */
    private val undefinedKpiLabels = setOf("Period")

    @Test
    fun `glossary explains every KPI label in every report kind`() {
        for (kind in ReportKind.entries) {
            val doc = build(kind)
            val terms = doc.glossary.map { it.term }.toSet()
            val kpiLabels = doc.sections.filterIsInstance<KpiSection>()
                .flatMap { it.items }.map { it.label }
                .filterNot { it in undefinedKpiLabels }
            assertTrue("$kind missing glossary for KPI labels: ${kpiLabels - terms}", terms.containsAll(kpiLabels))
            assertTrue("$kind glossary meanings must not be blank", doc.glossary.all { it.meaning.isNotBlank() })
        }
    }

    @Test
    fun `glossary has no duplicate terms and uses the plain wording`() {
        for (kind in ReportKind.entries) {
            val doc = build(kind)
            val terms = doc.glossary.map { it.term }
            assertEquals("$kind has duplicate glossary terms: $terms", terms.size, terms.toSet().size)
            for (entry in doc.glossary) {
                assertFalse("$kind still says attendance mark: ${entry.meaning}", entry.meaning.contains("attendance mark", ignoreCase = true))
                assertFalse("$kind still says Guest-status: ${entry.meaning}", entry.meaning.contains("Guest-status", ignoreCase = true))
            }
            for (footnote in doc.footnotes) {
                assertFalse("$kind note still says attendance mark: $footnote", footnote.contains("attendance mark", ignoreCase = true))
                assertFalse("$kind note still says Guest-status: $footnote", footnote.contains("Guest-status", ignoreCase = true))
            }
        }
        // Definitions that only repeated another entry were merged or removed.
        val overall = build(ReportKind.OVERALL).glossary.map { it.term }
        assertFalse("Period definition should be removed", "Period" in overall)
        assertFalse("Unique merges into Unique people", "Unique" in overall)
        assertTrue("Unique people" in overall)
        val monthly = build(ReportKind.MONTHLY_SUMMARY).glossary.map { it.term }
        assertFalse("Active row note merged into Active members", "Active" in monthly)
        assertFalse("Attended merged into Unique attendees", "Attended" in monthly)
        assertFalse("Attendances merged into Total attendances", "Attendances" in monthly)
        val sunday = build(ReportKind.SUNDAY_SERVICE).glossary.map { it.term }
        assertFalse("Sunday Active merged", "Active" in sunday)
        assertFalse("Sunday Rate merged", "Rate" in sunday)
        assertTrue("Attendance rate" in sunday)
    }

    @Test
    fun `glossary explains meaningful column headers and renamed headers appear in tables`() {
        val monthly = build(ReportKind.MONTHLY_SUMMARY)
        val monthlyHeaders = monthly.sections.filterIsInstance<TableSection>().flatMap { it.headers }
        assertTrue(monthlyHeaders.contains("Attendance rate"))
        assertTrue(monthlyHeaders.contains("Attendances"))
        assertFalse(monthlyHeaders.contains("Marks"))
        val monthlyTerms = monthly.glossary.map { it.term }.toSet()
        assertTrue(monthlyTerms.containsAll(listOf("Present", "Absent", "Total attendances", "Share", "Unique attendees")))

        val trends = build(ReportKind.TRENDS)
        val trendsHeaders = trends.sections.filterIsInstance<TableSection>().flatMap { it.headers }
        assertTrue(trendsHeaders.containsAll(listOf("Attendance", "Unique people", "Attendance rate")))
        val trendsTerms = trends.glossary.map { it.term }.toSet()
        assertTrue(trendsTerms.containsAll(listOf("Avg / Sunday", "Unique people", "Attendance rate")))

        val sunday = build(ReportKind.SUNDAY_SERVICE)
        val sundayHeaders = sunday.sections.filterIsInstance<TableSection>().flatMap { it.headers }
        assertTrue(sundayHeaders.contains("Attendance rate"))
        assertTrue(sunday.glossary.map { it.term }.contains("Last attended"))
    }

    @Test
    fun `includeGlossary flag flows from spec to document`() {
        assertFalse(build(ReportKind.MONTHLY_SUMMARY).includeGlossary)
        assertTrue(build(ReportKind.MONTHLY_SUMMARY, includeGlossary = true).includeGlossary)
        assertTrue(build(ReportKind.OVERALL, includeGlossary = true).includeGlossary)
    }

    @Test
    fun `preset codec round-trips includeGlossary and old presets default to false`() {
        val state = ReportSetupState(month = dec, includeGlossary = true)
        val decoded = ReportPresetCodec.decode(ReportPresetCodec.encode(state))
        assertTrue(decoded.includeGlossary)
        // A preset JSON written before the flag existed has no key.
        val legacy = ReportPresetCodec.encode(ReportSetupState(month = dec))
            .replace(Regex(""""includeGlossary":(true|false),?"""), "")
        assertFalse(ReportPresetCodec.decode(legacy).includeGlossary)
    }

    @Test
    fun `kpi grid picks columns by item count`() {
        assertEquals(0, KpiGrid.columnsFor(0))
        assertEquals(1, KpiGrid.columnsFor(1))
        assertEquals(2, KpiGrid.columnsFor(2))
        assertEquals(3, KpiGrid.columnsFor(3))
        assertEquals(4, KpiGrid.columnsFor(4))
        assertEquals(3, KpiGrid.columnsFor(5))
        assertEquals(3, KpiGrid.columnsFor(6))
        assertEquals(4, KpiGrid.columnsFor(7))
        assertEquals(4, KpiGrid.columnsFor(8))
        assertEquals(4, KpiGrid.columnsFor(12))
    }

    @Test
    fun `kpi grid stretches short last row flush to full width with uniform height`() {
        val width = 511f
        val tiles = KpiGrid.layout(5, width, originX = 42f, originY = 100f)
        assertEquals(5, tiles.size)
        // Uniform height for every tile in the section.
        assertTrue(tiles.all { it.height == KpiGrid.TILE_HEIGHT })
        // First row: 3 tiles; last row: 2 stretched tiles ending flush at right margin.
        val last = tiles.last()
        assertEquals(42f + width, last.x + last.width, 0.01f)
        assertTrue(tiles[3].width > tiles[0].width)
        // Rows are one tile-height + gap apart.
        assertEquals(100f + KpiGrid.TILE_HEIGHT + KpiGrid.GAP, tiles[3].y, 0.01f)
        assertEquals(2 * KpiGrid.TILE_HEIGHT + KpiGrid.GAP, KpiGrid.totalHeight(5), 0.01f)
    }

    @Test
    fun `kpi grid single tile fills width and tiles never overlap`() {
        val single = KpiGrid.layout(1, 511f, originX = 42f, originY = 0f)
        assertEquals(511f, single.single().width, 0.01f)

        val tiles = KpiGrid.layout(7, 511f, originX = 42f, originY = 10f)
        val rows = tiles.groupBy { it.y }
        for (row in rows.values) {
            val sorted = row.sortedBy { it.x }
            for (i in 0 until sorted.lastIndex) {
                assertTrue(sorted[i].x + sorted[i].width <= sorted[i + 1].x + 0.01f)
            }
            assertEquals(42f + 511f, sorted.last().x + sorted.last().width, 0.01f)
        }
        assertTrue(KpiGrid.layout(0, 511f, 0f, 0f).isEmpty())
    }
}
