package ph.jiln.attendance.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One recorded gathering as a member saw it: present or absent. */
data class MemberAttendanceMark(
    val gatheringUuid: String,
    val dateEpochDay: Long,
    val title: String,
    val present: Boolean,
    /** Excused in advance: neither attended nor absent, skipped by streaks and rates. */
    val excused: Boolean = false
)

/** Attendance over a fixed window of the latest recorded gatherings (excused skipped). */
data class WindowRate(
    val window: Int,
    val attended: Int,
    val possible: Int,
    val ratePercent: Int?
)

/** A member's attendance picture over all recorded gatherings. Pure data. */
data class MemberAttendanceSummary(
    val personUuid: String,
    /** Recorded gatherings where this person was marked present. */
    val attendedCount: Int,
    /** Recorded gatherings since the member joined (or first record). */
    val possibleCount: Int,
    /** 0..100, or null when there was nothing to attend yet. */
    val ratePercent: Int?,
    /** Consecutive recorded gatherings present, counting back from the latest (excused skipped). */
    val currentStreak: Int,
    /** Consecutive recorded gatherings missed, counting back from the latest (excused skipped). */
    val currentAbsentStreak: Int,
    val longestStreak: Int,
    val lastAttendedEpochDay: Long?,
    /** Marked present while still a guest (their visits so far). */
    val guestVisitCount: Int,
    /** The most recent recorded gatherings, newest first. */
    val recent: List<MemberAttendanceMark>,
    /** Every recorded gathering the member was absent from, newest first (for care). */
    val absences: List<MemberAttendanceMark>,
    /** Rate over the last 8 recorded gatherings the member was expected at. */
    val last8: WindowRate = WindowRate(8, 0, 0, null),
    /** Rate over the last 12 recorded gatherings the member was expected at. */
    val last12: WindowRate = WindowRate(12, 0, 0, null)
)

/**
 * Pure per-member attendance math shared by Member 360, Home and the Care
 * Queue. A gathering only counts as "recorded" when it has at least one
 * active attendance record — an untouched Sunday is not an absence.
 */
object MemberMetrics {

    const val RECENT_LIMIT = 8

    /** A recorded gathering: active gathering with at least one active mark. */
    data class RecordedGathering(
        val gathering: Gathering,
        val presentPersonUuids: Set<String>,
        /** Members who told us they could not come; never counted as present or absent. */
        val excusedPersonUuids: Set<String> = emptySet()
    ) {
        val uuid: String get() = gathering.uuid
        val dateEpochDay: Long get() = gathering.dateEpochDay
        val title: String get() = gathering.title
    }

    /**
     * The gatherings that actually have attendance taken, oldest first.
     * Attendance rows on a deleted gathering never count.
     */
    fun recordedGatherings(
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>
    ): List<RecordedGathering> {
        val activeGatheringByUuid = gatherings.filter { it.deletedAt == null }.associateBy { it.uuid }
        val marksByGathering = attendance
            .filter { it.deletedAt == null && activeGatheringByUuid.containsKey(it.gatheringUuid) }
            .groupBy { it.gatheringUuid }
        return marksByGathering.entries
            .map { (gatheringUuid, marks) ->
                val present = marks.filter { it.statusEnum == AttendanceStatus.PRESENT }
                val excused = marks.filter { it.statusEnum == AttendanceStatus.EXCUSED }
                RecordedGathering(
                    gathering = activeGatheringByUuid.getValue(gatheringUuid),
                    presentPersonUuids = present.map { it.personUuid }.toSet(),
                    excusedPersonUuids = excused.map { it.personUuid }.toSet()
                )
            }
            .sortedWith(compareBy({ it.dateEpochDay }, { it.gathering.uuid }))
    }

    /** The epochDay a person joined, in local time, or null when unknown. */
    fun joinedEpochDay(person: Person, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (person.createdAt <= 0L) return null
        return runCatching {
            Instant.ofEpochMilli(person.createdAt).atZone(zone).toLocalDate().toEpochDay()
        }.getOrNull()
    }

    fun forPerson(
        person: Person,
        recorded: List<RecordedGathering>,
        zone: ZoneId = ZoneId.systemDefault()
    ): MemberAttendanceSummary {
        val joined = joinedEpochDay(person, zone)
        // A member can only be expected at gatherings on/after joining. If a
        // mark predates createdAt (restored import), it still counts as attended.
        val relevant = recorded.filter { g ->
            joined == null || g.dateEpochDay >= joined ||
                g.presentPersonUuids.contains(person.uuid) || g.excusedPersonUuids.contains(person.uuid)
        }
        val marks = relevant.map { g ->
            val present = g.presentPersonUuids.contains(person.uuid)
            MemberAttendanceMark(
                gatheringUuid = g.uuid,
                dateEpochDay = g.dateEpochDay,
                title = g.title,
                present = present,
                excused = !present && g.excusedPersonUuids.contains(person.uuid)
            )
        }
        val attended = marks.count { it.present }
        // Excused Sundays are not expected, so they leave the rate base too.
        val possible = marks.count { !it.excused }

        var current = 0
        for (i in marks.indices.reversed()) {
            val m = marks[i]
            if (m.excused) continue
            if (m.present) current++ else break
        }
        var currentAbsent = 0
        for (i in marks.indices.reversed()) {
            val m = marks[i]
            if (m.excused) continue
            if (!m.present) currentAbsent++ else break
        }
        var longest = 0
        var run = 0
        for (m in marks) {
            if (m.excused) continue
            if (m.present) {
                run++
                if (run > longest) longest = run
            } else {
                run = 0
            }
        }

        val lastAttended = marks.lastOrNull { it.present }?.dateEpochDay
        val rate = if (possible == 0) null else ((attended * 100.0) / possible).toInt()

        return MemberAttendanceSummary(
            personUuid = person.uuid,
            attendedCount = attended,
            possibleCount = possible,
            ratePercent = rate,
            currentStreak = current,
            currentAbsentStreak = currentAbsent,
            longestStreak = longest,
            lastAttendedEpochDay = lastAttended,
            guestVisitCount = if (person.isGuest) attended else 0,
            recent = marks.reversed().take(RECENT_LIMIT),
            absences = marks.filter { !it.present && !it.excused }.reversed(),
            last8 = windowRate(marks, 8),
            last12 = windowRate(marks, 12)
        )
    }

    /**
     * Attended / possible / rate over the last [window] recorded gatherings
     * this person was expected at (excused marks are skipped, as everywhere).
     * [marks] is oldest-first. Nothing expected yet gives a null rate.
     */
    fun windowRate(marks: List<MemberAttendanceMark>, window: Int): WindowRate {
        val expected = marks.filter { !it.excused }.takeLast(window)
        val attended = expected.count { it.present }
        val rate = if (expected.isEmpty()) null else ((attended * 100.0) / expected.size).toInt()
        return WindowRate(window = window, attended = attended, possible = expected.size, ratePercent = rate)
    }

    /**
     * How many of the latest recorded gatherings this person missed in a row.
     * Returns 0 when they attended the latest gathering or there are none.
     */
    fun absentStreak(summary: MemberAttendanceSummary): Int = summary.currentAbsentStreak

    /** Convenience: the distinct gathering dates a person attended, oldest first. */
    fun attendedEpochDays(recorded: List<RecordedGathering>, personUuid: String): List<Long> =
        recorded.filter { it.presentPersonUuids.contains(personUuid) }.map { it.dateEpochDay }

    /** Joining day helper for tests and callers that only need a LocalDate. */
    fun joinedDate(person: Person, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        joinedEpochDay(person, zone)?.let { LocalDate.ofEpochDay(it) }

    /** One-line "6 of 8 recorded gatherings (75%)" label for a window rate. */
    fun windowLabel(rate: WindowRate): String {
        val base = "last ${rate.window}: ${rate.attended} of ${rate.possible}"
        return rate.ratePercent?.let { "$base ($it%)" } ?: "$base (no records yet)"
    }

    /**
     * Plain-text attendance summary for one person, ready to share (1.4
     * per-person report). Built only from the person and their summary, so it
     * is pure and JVM-testable; no Android types.
     */
    fun shareText(person: Person, summary: MemberAttendanceSummary, today: LocalDate): String {
        val lines = mutableListOf<String>()
        val nickname = person.preferredName?.trim()?.takeIf { it.isNotEmpty() }
        val who = if (nickname != null) "${person.name} ($nickname)" else person.name
        val badges = person.allProfileEnums.joinToString(" + ") { it.code }
        lines += "$who - $badges"
        if (person.isGuest) {
            val visits = summary.guestVisitCount
            val visitText = when {
                visits == 0 -> "no visits recorded yet"
                visits == 1 -> "1 visit"
                else -> "$visits visits (Returning guest)"
            }
            lines += "Guest - $visitText"
        } else {
            val rate = summary.ratePercent
            lines += if (rate == null) {
                "Attendance: no recorded gatherings yet"
            } else {
                "Attendance: ${summary.attendedCount} of ${summary.possibleCount} recorded gatherings ($rate%)"
            }
            lines += "Last ${summary.last8.window}: ${summary.last8.attended} of ${summary.last8.possible}" +
                (summary.last8.ratePercent?.let { " ($it%)" } ?: "")
            lines += "Last ${summary.last12.window}: ${summary.last12.attended} of ${summary.last12.possible}" +
                (summary.last12.ratePercent?.let { " ($it%)" } ?: "")
            lines += "Current streak: " + if (summary.currentStreak > 0) "${summary.currentStreak} in a row" else "0"
            lines += "Longest streak: ${summary.longestStreak}"
        }
        val last = summary.lastAttendedEpochDay
        lines += "Last attended: " + (last?.let { DateUtils.formatDisplay(LocalDate.ofEpochDay(it)) } ?: "never recorded")
        lines += "As of ${DateUtils.formatDisplay(today)}"
        return lines.joinToString("\n")
    }
}
