package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceGoals
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.ContactLog
import ph.jiln.attendance.data.FollowUpTask
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.InsightsEngine
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.export.ShareCardBuilder
import ph.jiln.attendance.export.ShareCardContent
import ph.jiln.attendance.export.ShareCardRenderer
import ph.jiln.attendance.export.ShareCardPlanner
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.TableSection
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Share cards (5.1): the pure content builders. The card is aggregate-only by
 * default — no member name, phone or birthdate appears unless the user turns
 * the privacy switch on, and phones/notes never appear at all.
 */
class ShareCardTest {

    private val today = LocalDate.of(2026, 3, 25)
    private val generatedAt = 1_772_000_000_000L

    private val ana = Person(uuid = "ana", name = "Ana Reyes", phone = "09171234567", profile = Profile.YA.code, createdAt = 0L, updatedAt = 0L)
    private val bob = Person(uuid = "bob", name = "Bob Tan", phone = "09180000000", profile = Profile.YA.code, createdAt = 0L, updatedAt = 0L)
    private val cara = Person(uuid = "cara", name = "Cara Lim", phone = "09191112222", profile = Profile.W.code, createdAt = 0L, updatedAt = 0L)
    private val guest = Person(uuid = "guest1", name = "Grace Guest", phone = "09113334444", profile = Profile.VISIT.code, status = PersonStatus.GUEST.name, createdAt = 0L, updatedAt = 0L)
    private val people = listOf(ana, bob, cara, guest)

    private val gatherings = listOf(1, 8, 15, 22).mapIndexed { i, day ->
        Gathering(
            uuid = "g$i", typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.mainChurchUuid, dateEpochDay = LocalDate.of(2026, 3, day).toEpochDay(),
            title = "Sunday Service", createdAt = 0L, updatedAt = 0L
        )
    }

    private fun mark(personUuid: String, gatheringUuid: String) = AttendanceRecord(
        uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
        personUuid = personUuid, gatheringUuid = gatheringUuid,
        status = AttendanceStatus.PRESENT.name, createdAt = 0L, updatedAt = 0L
    )

    // Ana every service, Bob two, Cara two, guest once.
    private val attendance = listOf(
        mark("ana", "g0"), mark("bob", "g0"), mark("cara", "g0"),
        mark("ana", "g1"), mark("bob", "g1"),
        mark("ana", "g2"),
        mark("ana", "g3"), mark("cara", "g3"), mark("guest1", "g3")
    )

    private fun insights(
        people: List<Person> = this.people,
        gatherings: List<Gathering> = this.gatherings,
        attendance: List<AttendanceRecord> = this.attendance
    ) = InsightsEngine.build(
        today = today, people = people, gatherings = gatherings, attendance = attendance,
        tasks = emptyList<FollowUpTask>(), contacts = emptyList<ContactLog>(),
        goals = AttendanceGoals(), weeklyServiceDay = DayOfWeek.SUNDAY
    )

    private val nameByUuid = people.associate { it.uuid to it.name }

    private val footer = ShareCardPlanner.footerTop(ShareCardRenderer.HEIGHT)

    private fun allText(content: ShareCardContent): String = buildString {
        append(content.kicker).append(' ').append(content.title).append(' ').append(content.subtitle).append(' ')
        append(content.period).append(' ').append(content.barsTitle).append(' ').append(content.highlightsTitle).append(' ')
        for (kpi in content.kpis) append(kpi.label).append(' ').append(kpi.value).append(' ')
        for (bar in content.bars) append(bar.label).append(' ')
        for (h in content.highlights) append(h).append(' ')
    }

    @Test
    fun `insights card is aggregate only by default and names nobody`() {
        val data = insights()
        val card = ShareCardBuilder.forInsights(data, "Sto. Domingo", allowNames = false, nameByUuid = nameByUuid, generatedAtMillis = generatedAt)
        assertTrue(card.aggregateOnly)
        assertTrue(card.highlights.isEmpty())
        assertEquals("Attendance Pulse", card.title)
        assertEquals(data.headline, card.subtitle)
        assertEquals("Last 4 recorded services · ending Mar 22, 2026", card.period)
        assertEquals(listOf("Avg attendance", "Avg rate", "Active members"), card.kpis.map { it.label })
        assertEquals("2", card.kpis[0].value)
        // 3 active members: 100%, 66%, 33%, 66% -> average 66%.
        assertEquals("66%", card.kpis[1].value)
        assertEquals("3", card.kpis[2].value)
        assertEquals("Average attendance by month", card.barsTitle)
        assertTrue(card.bars.isNotEmpty())
        assertTrue(card.bars.all { it.value > 0.0 })
        assertEquals("Sto. Domingo", card.location)
        assertEquals(generatedAt, card.generatedAtMillis)
        // No member name, phone or guest name anywhere on the card.
        val text = allText(card)
        for (person in people) {
            assertFalse("card leaks ${person.name}", text.contains(person.name))
            assertFalse("card leaks phone", text.contains(person.phone))
        }
    }

    @Test
    fun `insights card lists regular attenders only when names are allowed`() {
        val data = insights()
        val allowed = ShareCardBuilder.forInsights(data, "Sto. Domingo", allowNames = true, nameByUuid = nameByUuid, generatedAtMillis = generatedAt)
        assertFalse(allowed.aggregateOnly)
        // Ana attended every service (regular); Bob and Cara did not.
        assertEquals(listOf("Ana Reyes"), allowed.highlights)
        assertEquals("Regular attenders", allowed.highlightsTitle)
        // Turning names on without a name map still yields an aggregate card.
        val noNames = ShareCardBuilder.forInsights(data, "Sto. Domingo", allowNames = true, nameByUuid = emptyMap(), generatedAtMillis = generatedAt)
        assertTrue(noNames.aggregateOnly)
        assertTrue(noNames.highlights.isEmpty())
        // Phones are never part of the card, even with names allowed.
        assertFalse(allText(allowed).contains("0917"))
    }

    @Test
    fun `insights card with no data still builds cleanly`() {
        val data = insights(people = emptyList(), gatherings = emptyList(), attendance = emptyList())
        val card = ShareCardBuilder.forInsights(data, "", allowNames = false, nameByUuid = emptyMap(), generatedAtMillis = generatedAt)
        assertFalse(data.hasData)
        assertEquals("No services recorded yet", card.period)
        assertEquals("Location", card.location)
        assertEquals("—", card.kpis[0].value)
        assertEquals("—", card.kpis[1].value)
        assertEquals("0", card.kpis[2].value)
        assertTrue(card.bars.isEmpty())
        assertTrue(card.aggregateOnly)
    }

    private fun rosterDocument() = ReportDocument(
        kind = ReportKind.ROSTER,
        title = "Member Roster / Directory",
        subtitle = "All profiles · March 2026 · Sto. Domingo",
        generatedAtMillis = generatedAt,
        sections = listOf(
            KpiSection(listOf(Kpi("Members", "3"), Kpi("Active", "2"), Kpi("Guests", "1"), Kpi("Archived", "0"), Kpi("Extra", "9"))),
            ChartSection("Attendance by month", listOf("Jan", "Feb", "Mar"), listOf(10.0, -1.0, 12.5)),
            TableSection(
                headers = listOf("Name", "Phone", "Profile"),
                rows = listOf(
                    listOf("Ana Reyes", "09171234567", "YA"),
                    listOf("Bob Tan", "09180000000", "YA"),
                    listOf("1", "row numbering is not a name", ""),
                    listOf("Cara Lim", "09191112222", "W"),
                    listOf("Dan Cruz", "09195556666", "M")
                )
            )
        )
    )

    @Test
    fun `report card takes title kpis and chart and hides names by default`() {
        val doc = rosterDocument()
        val card = ShareCardBuilder.forReport(doc, "Sto. Domingo", allowNames = false, generatedAtMillis = generatedAt)
        assertEquals("Member Roster / Directory", card.title)
        assertEquals(doc.subtitle, card.subtitle)
        // At most four KPI tiles.
        assertEquals(listOf("Members", "Active", "Guests", "Archived"), card.kpis.map { it.label })
        // Only the valid, non-negative chart values survive (the -1 is dropped).
        assertEquals("Attendance by month", card.barsTitle)
        assertEquals(listOf("Jan", "Mar"), card.bars.map { it.label })
        assertEquals(listOf(10.0, 12.5), card.bars.map { it.value })
        assertTrue(card.aggregateOnly)
        assertTrue(card.highlights.isEmpty())
        val text = allText(card)
        for (person in people) {
            assertFalse(text.contains(person.name))
            assertFalse(text.contains(person.phone))
        }
    }

    @Test
    fun `report card names people only for people listings and never carries phones`() {
        val doc = rosterDocument()
        val allowed = ShareCardBuilder.forReport(doc, "Sto. Domingo", allowNames = true, generatedAtMillis = generatedAt)
        assertFalse(allowed.aggregateOnly)
        // First column only, digits-only cells skipped, at most three names.
        assertEquals(listOf("Ana Reyes", "Bob Tan", "Cara Lim"), allowed.highlights)
        val text = allText(allowed)
        for (person in people) assertFalse("card leaks phone", text.contains(person.phone))
        // A numbers-only report stays aggregate even with names allowed.
        val summary = doc.copy(kind = ReportKind.MONTHLY_SUMMARY)
        val summaryCard = ShareCardBuilder.forReport(summary, "Sto. Domingo", allowNames = true, generatedAtMillis = generatedAt)
        assertTrue(summaryCard.aggregateOnly)
        assertTrue(summaryCard.highlights.isEmpty())
    }

    @Test
    fun `share card is offered only on the trend reports`() {
        val offered = setOf(ReportKind.TRENDS, ReportKind.OVERALL, ReportKind.ANNUAL_YEARBOOK)
        for (kind in ReportKind.entries) {
            assertEquals(kind.name, kind in offered, ShareCardBuilder.supports(kind))
        }
        assertEquals(false, ShareCardBuilder.supports(ReportKind.MONTHLY_SUMMARY))
        assertEquals(false, ShareCardBuilder.supports(ReportKind.SUNDAY_SERVICE))
    }
    @Test
    fun `report card without kpis or chart still builds`() {
        val doc = ReportDocument(
            kind = ReportKind.DATA_QUALITY,
            title = "Data Quality Report",
            subtitle = "Record checks · as of today",
            generatedAtMillis = generatedAt,
            sections = listOf(ph.jiln.attendance.report.ParagraphSection("Nothing to flag."))
        )
        val card = ShareCardBuilder.forReport(doc, "Topas Sogod", allowNames = true, generatedAtMillis = generatedAt)
        assertTrue(card.kpis.isEmpty())
        assertTrue(card.bars.isEmpty())
        assertTrue(card.aggregateOnly)
        assertEquals("Topas Sogod", card.location)
    }

    @Test
    fun `opt-in names shrink the chart instead of being dropped`() {
        // A typical card body ending 460px above the footer.
        val plan = ShareCardPlanner.plan(
            top = footer - 460f, footerTop = footer,
            hasBars = true, barsTitle = "Average attendance by month", highlights = 3
        )
        assertEquals(3, plan.highlightLines)
        assertTrue("chart should stay but shrink", plan.chartHeight in 100f..230f)
        assertTrue("chart must shrink below the full height", plan.chartHeight < ShareCardPlanner.CHART_MAX_HEIGHT)
    }

    @Test
    fun `opt-in names drop the chart rather than losing a name`() {
        // Only 200px of room: three name lines need title + 3 lines + gap.
        val plan = ShareCardPlanner.plan(
            top = footer - 200f, footerTop = footer,
            hasBars = true, barsTitle = "Average attendance by month", highlights = 3
        )
        assertEquals(3, plan.highlightLines)
        assertEquals(0f, plan.chartHeight)
    }

    @Test
    fun `without names the chart keeps its full height and lines are zero`() {
        val plan = ShareCardPlanner.plan(
            top = footer - 500f, footerTop = footer,
            hasBars = true, barsTitle = "Average attendance by month", highlights = 0
        )
        assertEquals(0, plan.highlightLines)
        assertEquals(ShareCardPlanner.CHART_MAX_HEIGHT, plan.chartHeight)
    }

    @Test
    fun `planner never claims more lines than names or more than four`() {
        val one = ShareCardPlanner.plan(footer - 500f, footer, hasBars = false, barsTitle = "", highlights = 1)
        assertEquals(1, one.highlightLines)
        val many = ShareCardPlanner.plan(footer - 900f, footer, hasBars = false, barsTitle = "", highlights = 9)
        assertEquals(ShareCardPlanner.MAX_HIGHLIGHTS, many.highlightLines)
        val none = ShareCardPlanner.plan(footer - 500f, footer, hasBars = false, barsTitle = "", highlights = 0)
        assertEquals(0, none.highlightLines)
        assertEquals(0f, none.chartHeight)
    }

    @Test
    fun `no bars means no chart area even with names`() {
        val plan = ShareCardPlanner.plan(
            top = footer - 400f, footerTop = footer,
            hasBars = false, barsTitle = "", highlights = 3
        )
        assertEquals(0f, plan.chartHeight)
        assertEquals(3, plan.highlightLines)
    }
}
