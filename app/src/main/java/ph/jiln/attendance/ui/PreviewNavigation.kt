package ph.jiln.attendance.ui

import ph.jiln.attendance.report.ReportPacketPlan

/** A labelled shortcut to a page of a document preview (cover, contents, one report of a packet). */
data class PreviewJump(val label: String, val page: Int)

/**
 * Pure page-navigation logic for the multi-page document preview: which
 * shortcuts make sense for a document, which one is "current" on a page, and
 * the caption each page thumbnail carries in the all-pages overview.
 */
object PreviewNavigation {

    /**
     * Shortcuts that point at a real page, in page order, at most one per
     * page. Targets outside `0 until pageCount` and blank labels are dropped.
     */
    fun jumps(targets: List<PreviewJump>, pageCount: Int): List<PreviewJump> =
        targets.filter { it.page in 0 until pageCount && it.label.isNotBlank() }
            .sortedBy { it.page }
            .distinctBy { it.page }

    /**
     * Index into [jumps] of the shortcut whose section contains [page] (the
     * last shortcut at or before it), or -1 when the page comes before the
     * first shortcut.
     */
    fun activeJump(jumps: List<PreviewJump>, page: Int): Int {
        var active = -1
        for (index in jumps.indices) {
            if (jumps[index].page <= page) active = index else break
        }
        return active
    }

    /** Section label shown under thumbnail [page], e.g. "Cover" or "Sunday Service Report". */
    fun pageLabel(jumps: List<PreviewJump>, page: Int): String? =
        activeJump(jumps, page).takeIf { it >= 0 }?.let { jumps[it].label }

    /**
     * Shortcuts for a report packet: the cover, the contents page(s) and then
     * one per report section, numbered like the contents page.
     */
    fun packetJumps(plan: ReportPacketPlan): List<PreviewJump> = buildList {
        add(PreviewJump("Cover", plan.coverPage - 1))
        add(PreviewJump("Contents", plan.firstContentsPage - 1))
        plan.sections.forEachIndexed { index, section ->
            add(PreviewJump("${index + 1}. ${section.title}", section.startPage - 1))
        }
    }
}
