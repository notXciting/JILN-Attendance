package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ph.jiln.attendance.report.PacketRecipe
import ph.jiln.attendance.report.ReportPacketBuilder
import ph.jiln.attendance.report.ReportPacketSpec
import ph.jiln.attendance.ui.PreviewJump
import ph.jiln.attendance.ui.PreviewNavigation
import java.time.DayOfWeek
import java.time.LocalDate

/** Page shortcuts for the multi-page preview: chips, active section, grid labels. */
class PreviewNavigationTest {

    private fun packetPlan(titles: List<String>, pageCounts: List<Int>) =
        ReportPacketBuilder.plan("Test packet", titles, pageCounts)

    @Test
    fun `jumps drop blank and out-of-range targets, sort by page and keep one per page`() {
        val targets = listOf(
            PreviewJump("Third", 5),
            PreviewJump("", 1),
            PreviewJump("Past end", 9),
            PreviewJump("Negative", -1),
            PreviewJump("First", 2),
            PreviewJump("Duplicate", 2),
            PreviewJump("Second", 4)
        )
        val jumps = PreviewNavigation.jumps(targets, pageCount = 6)
        assertEquals(listOf("First", "Second", "Third"), jumps.map { it.label })
        assertEquals(listOf(2, 4, 5), jumps.map { it.page })
    }

    @Test
    fun `jumps keep the first label when two targets share a page`() {
        val jumps = PreviewNavigation.jumps(
            listOf(PreviewJump("Cover", 0), PreviewJump("Also cover", 0)),
            pageCount = 3
        )
        assertEquals(listOf(PreviewJump("Cover", 0)), jumps)
    }

    @Test
    fun `jumps with no targets or no pages are empty`() {
        assertEquals(emptyList<PreviewJump>(), PreviewNavigation.jumps(emptyList(), 10))
        assertEquals(emptyList<PreviewJump>(), PreviewNavigation.jumps(listOf(PreviewJump("A", 0)), 0))
    }

    @Test
    fun `active jump is the last shortcut at or before the page`() {
        val jumps = listOf(
            PreviewJump("Cover", 0),
            PreviewJump("Contents", 1),
            PreviewJump("1. First", 3),
            PreviewJump("2. Second", 6)
        )
        assertEquals(0, PreviewNavigation.activeJump(jumps, 0))
        assertEquals(1, PreviewNavigation.activeJump(jumps, 1))
        assertEquals(1, PreviewNavigation.activeJump(jumps, 2))
        assertEquals(2, PreviewNavigation.activeJump(jumps, 3))
        assertEquals(2, PreviewNavigation.activeJump(jumps, 5))
        assertEquals(3, PreviewNavigation.activeJump(jumps, 6))
        assertEquals(3, PreviewNavigation.activeJump(jumps, 999))
    }

    @Test
    fun `active jump is -1 before the first shortcut or with no shortcuts`() {
        val jumps = listOf(PreviewJump("Intro", 2), PreviewJump("Body", 4))
        assertEquals(-1, PreviewNavigation.activeJump(jumps, 0))
        assertEquals(-1, PreviewNavigation.activeJump(jumps, 1))
        assertEquals(-1, PreviewNavigation.activeJump(emptyList(), 0))
    }

    @Test
    fun `page label is the section the page belongs to`() {
        val jumps = PreviewNavigation.packetJumps(
            packetPlan(listOf("Shepherd Report", "Care Status"), listOf(2, 3))
        )
        assertEquals("Cover", PreviewNavigation.pageLabel(jumps, 0))
        assertEquals("Contents", PreviewNavigation.pageLabel(jumps, 1))
        assertEquals("1. Shepherd Report", PreviewNavigation.pageLabel(jumps, 2))
        assertEquals("1. Shepherd Report", PreviewNavigation.pageLabel(jumps, 3))
        assertEquals("2. Care Status", PreviewNavigation.pageLabel(jumps, 4))
        assertEquals("2. Care Status", PreviewNavigation.pageLabel(jumps, 6))
        assertNull(
            PreviewNavigation.pageLabel(
                PreviewNavigation.jumps(listOf(PreviewJump("Body", 3)), 8),
                2
            )
        )
    }

    @Test
    fun `packet shortcuts point at the cover, contents and each report page`() {
        val plan = packetPlan(listOf("A", "B", "C"), listOf(2, 3, 1))
        // Cover page 1 -> index 0; contents page 2 -> index 1; reports start at page 3.
        assertEquals(1, plan.coverPage)
        assertEquals(2, plan.firstContentsPage)
        assertEquals(3, plan.firstReportPage)
        // Cover + contents + the reports' own pages (2 + 3 + 1).
        assertEquals(8, plan.totalPages)
        val jumps = PreviewNavigation.packetJumps(plan)
        assertEquals(
            listOf(
                PreviewJump("Cover", 0),
                PreviewJump("Contents", 1),
                PreviewJump("1. A", 2),
                PreviewJump("2. B", 4),
                PreviewJump("3. C", 7)
            ),
            jumps
        )
        // The reports' start pages match the plan's own section starts.
        assertEquals(
            plan.sections.map { it.startPage - 1 },
            jumps.drop(2).map { it.page }
        )
    }

    @Test
    fun `a packet whose contents spill onto a second page keeps the shortcuts on the right pages`() {
        val titles = (1..ReportPacketBuilder.TOC_ROWS_PER_PAGE + 1).map { "Report $it" }
        val plan = packetPlan(titles, List(titles.size) { 1 })
        assertEquals(2, plan.tocPages)
        assertEquals(4, plan.firstReportPage)
        val jumps = PreviewNavigation.packetJumps(plan)
        assertEquals(PreviewJump("Cover", 0), jumps[0])
        assertEquals(PreviewJump("Contents", 1), jumps[1])
        assertEquals(PreviewJump("1. Report 1", 3), jumps[2])
        assertEquals(PreviewJump("2. Report 2", 4), jumps[3])
        // Both contents pages read as "Contents".
        assertEquals(1, PreviewNavigation.activeJump(jumps, 1))
        assertEquals(1, PreviewNavigation.activeJump(jumps, 2))
        assertEquals(2, PreviewNavigation.activeJump(jumps, 3))
    }

    @Test
    fun `shepherd recipe packet shortcuts match its report titles`() {
        val spec = ReportPacketSpec(
            recipe = PacketRecipe.MONDAY_SHEPHERD,
            today = LocalDate.of(2026, 4, 19),
            weeklyServiceDay = DayOfWeek.SUNDAY
        )
        val titles = ReportPacketBuilder.sectionTitles(spec)
        val plan = packetPlan(titles, List(titles.size) { 1 })
        val jumps = PreviewNavigation.packetJumps(plan)
        assertEquals(2 + titles.size, jumps.size)
        titles.forEachIndexed { index, title ->
            assertEquals(PreviewJump("${index + 1}. $title", plan.sections[index].startPage - 1), jumps[2 + index])
        }
    }
}
