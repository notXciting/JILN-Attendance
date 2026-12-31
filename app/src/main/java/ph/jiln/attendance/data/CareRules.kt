package ph.jiln.attendance.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The kinds of follow-up the Care Queue surfaces, most urgent first. */
enum class CareKind(val priority: Int) {
    ABSENT_STREAK(0),
    PROMOTE_CANDIDATE(1),
    RETURNING_GUEST(2),
    WELCOME_GUEST(3),
    BIRTHDAY(4)
}

/** One follow-up card for a real person. Pure data, no Android. */
data class CareItem(
    val id: String,
    val kind: CareKind,
    val personUuid: String,
    val personName: String,
    val title: String,
    val detail: String,
    /** Date the item points at (birthday, last visit, last attended service). */
    val anchorEpochDay: Long? = null,
    /** Larger sorts earlier within the same kind. */
    val weight: Int = 0
)

/** Thresholds for the care rules. Defaults match the plan. */
data class CareSettings(
    val absentThreshold: Int = 3,
    val birthdayWindowDays: Int = 7,
    val welcomeWindowDays: Int = 14,
    val promoteVisits: Int = 3,
    /** A guest who returns after this many days of absence is a returning guest. */
    val returningGapDays: Int = 21,
    /** Only flag a returning guest when that return happened within this window. */
    val returningWindowDays: Long = 60
) {
    companion object {
        /** Default: flag a member after this many missed recorded services in a row. */
        const val DEFAULT_ABSENT_THRESHOLD = 3
    }
}

/**
 * The Care Queue engine: turns attendance history into a short, sorted list of
 * people who need a shepherd's attention — absentees, guests to welcome or
 * promote, and birthdays coming up.
 *
 * Pure JVM, so every rule is unit-tested without a device.
 */
object CareRules {

    fun build(
        today: LocalDate,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        settings: CareSettings = CareSettings()
    ): List<CareItem> {
        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        val items = mutableListOf<CareItem>()
        for (person in people) {
            if (person.deletedAt != null || person.isArchived) continue
            if (person.mergedIntoUuid != null) continue
            val item = forPerson(person, today, recorded, settings) ?: continue
            items += item
        }
        return items.sortedWith(
            compareBy<CareItem> { it.kind.priority }
                .thenByDescending { it.weight }
                .thenBy { it.personName.lowercase() }
                .thenBy { it.personUuid }
        )
    }

    /** The single highest-priority care item for one person, or null. */
    fun forPerson(
        person: Person,
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        settings: CareSettings = CareSettings()
    ): CareItem? {
        val summary = MemberMetrics.forPerson(person, recorded)
        return if (person.isGuest) {
            guestItem(person, today, recorded, summary, settings)
        } else {
            memberItem(person, today, summary, settings)
        }
    }

    private fun memberItem(
        person: Person,
        today: LocalDate,
        summary: MemberAttendanceSummary,
        settings: CareSettings
    ): CareItem? {
        val absent = summary.currentAbsentStreak
        if (absent >= settings.absentThreshold && summary.attendedCount > 0) {
            val lastAttended = summary.lastAttendedEpochDay?.let { LocalDate.ofEpochDay(it) }
            val weeks = if (lastAttended == null) null
            else ChronoUnit.DAYS.between(lastAttended, today) / 7
            val detail = buildString {
                append("Missed ").append(absent).append(" recorded services in a row")
                if (weeks != null) append(" (last attended ").append(weeks).append(" week").append(if (weeks == 1L) "" else "s").append(" ago)")
                append(".")
            }
            return CareItem(
                id = "${CareKind.ABSENT_STREAK.name}:${person.uuid}",
                kind = CareKind.ABSENT_STREAK,
                personUuid = person.uuid,
                personName = person.name,
                title = "Check in on ${person.name}",
                detail = detail,
                anchorEpochDay = summary.lastAttendedEpochDay,
                weight = absent * 10 + minOf(summary.attendedCount, 9)
            )
        }
        val birthday = daysUntilBirthday(today, person.birthdateEpochDay)
        if (birthday != null && birthday <= settings.birthdayWindowDays) {
            val dayText = when (birthday) {
                0 -> "Birthday is today"
                1 -> "Birthday is tomorrow"
                else -> "Birthday is in $birthday days"
            }
            return CareItem(
                id = "${CareKind.BIRTHDAY.name}:${person.uuid}",
                kind = CareKind.BIRTHDAY,
                personUuid = person.uuid,
                personName = person.name,
                title = "$dayText — ${person.name}",
                detail = "Send a greeting to ${person.name}.",
                anchorEpochDay = person.birthdateEpochDay,
                weight = (settings.birthdayWindowDays - birthday).coerceAtLeast(0)
            )
        }
        return null
    }

    private fun guestItem(
        person: Person,
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        summary: MemberAttendanceSummary,
        settings: CareSettings
    ): CareItem? {
        val visitDays = recorded
            .filter { it.presentPersonUuids.contains(person.uuid) }
            .map { it.dateEpochDay }
        val visits = visitDays.size
        if (visits == 0) return null

        if (visits >= settings.promoteVisits) {
            return CareItem(
                id = "${CareKind.PROMOTE_CANDIDATE.name}:${person.uuid}",
                kind = CareKind.PROMOTE_CANDIDATE,
                personUuid = person.uuid,
                personName = person.name,
                title = "Welcome ${person.name} as a member?",
                detail = "Guest has visited $visits times — ready to be promoted to member.",
                anchorEpochDay = visitDays.last(),
                weight = visits
            )
        }

        // Returning guest: a return after a long gap, still recent.
        for (i in visitDays.indices.reversed()) {
            if (i == 0) break
            val gap = visitDays[i] - visitDays[i - 1]
            val daysSinceReturn = today.toEpochDay() - visitDays[i]
            if (gap >= settings.returningGapDays && daysSinceReturn <= settings.returningWindowDays) {
                return CareItem(
                    id = "${CareKind.RETURNING_GUEST.name}:${person.uuid}",
                    kind = CareKind.RETURNING_GUEST,
                    personUuid = person.uuid,
                    personName = person.name,
                    title = "Welcome back ${person.name}",
                    detail = "Returned after ${gap / 7} weeks away — this was visit $visits.",
                    anchorEpochDay = visitDays[i],
                    weight = visits
                )
            }
        }

        val firstVisit = visitDays.first()
        val daysSinceFirst = today.toEpochDay() - firstVisit
        if (daysSinceFirst in 0..settings.welcomeWindowDays.toLong()) {
            return CareItem(
                id = "${CareKind.WELCOME_GUEST.name}:${person.uuid}",
                kind = CareKind.WELCOME_GUEST,
                personUuid = person.uuid,
                personName = person.name,
                title = "Welcome ${person.name}",
                detail = if (visits == 1) "First-time guest — follow up this week."
                else "Returning guest — visited $visits times.",
                anchorEpochDay = visitDays.last(),
                weight = visits
            )
        }
        return null
    }

    /**
     * Days until the next birthday (0 = today), or null without a birthdate.
     * Feb 29 birthdays are celebrated on Feb 28 in non-leap years.
     */
    fun daysUntilBirthday(today: LocalDate, birthdateEpochDay: Long?): Int? {
        val birth = birthdateEpochDay?.let { LocalDate.ofEpochDay(it) } ?: return null
        val month = birth.monthValue
        val day = birth.dayOfMonth
        fun safeDate(year: Int): LocalDate {
            val lastDay = LocalDate.of(year, month, 1).lengthOfMonth()
            return LocalDate.of(year, month, minOf(day, lastDay))
        }
        var next = safeDate(today.year)
        if (next.isBefore(today)) next = safeDate(today.year + 1)
        return ChronoUnit.DAYS.between(today, next).toInt()
    }

    fun countByKind(items: List<CareItem>): Map<CareKind, Int> =
        items.groupingBy { it.kind }.eachCount()
}
