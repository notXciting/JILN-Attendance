package ph.jiln.attendance.data

import java.time.LocalDate

/** The kinds of follow-up task stored in the Care Queue (schema v6). */
enum class FollowUpKind(val label: String) {
    WELCOME("Welcome"),
    FIRST_TIMER("First timer"),
    RETURNING_GUEST("Returning guest"),
    ABSENT("Absent"),
    BIRTHDAY("Birthday"),
    MILESTONE("Milestone"),
    CUSTOM("Custom");

    companion object {
        fun fromName(name: String?): FollowUpKind =
            entries.firstOrNull { it.name == name } ?: CUSTOM
    }
}

enum class FollowUpStatus(val label: String) {
    OPEN("Open"),
    SNOOZED("Snoozed"),
    DONE("Done");

    companion object {
        fun fromName(name: String?): FollowUpStatus =
            entries.firstOrNull { it.name == name } ?: OPEN
    }
}

/** How a shepherd made contact with a person (ContactLog.method). */
enum class ContactMethod(val label: String) {
    CALL("Call"),
    TEXT("Text"),
    VISIT("Visit"),
    OTHER("Other");

    companion object {
        fun fromName(name: String?): ContactMethod =
            entries.firstOrNull { it.name == name } ?: OTHER
    }
}

/** What reconciling the care rules with the stored tasks wants to change. */
data class CareTaskPlan(
    /** New tasks the rules want to open (not yet stored). */
    val create: List<FollowUpTask> = emptyList(),
    /** Existing open/snoozed tasks whose reason is gone, to close with [FollowUpTask.outcome]. */
    val resolve: List<FollowUpTask> = emptyList()
)

/**
 * Turns the pure [CareRules] items into durable follow-up tasks (and back).
 *
 * Tasks created by the rules have a deterministic UUID derived from kind,
 * person and the date the item points at ([SyncIds.followUpTaskUuid]), so two
 * phones reading the same attendance produce the same row instead of
 * duplicates. A task that was already handled for that same anchor is never
 * recreated: only a genuinely new situation (attended again and missed again,
 * next year's birthday, another visit) opens a new one.
 */
object CareTaskEngine {

    fun kindOf(item: CareItem, person: Person?): FollowUpKind = when (item.kind) {
        CareKind.ABSENT_STREAK -> FollowUpKind.ABSENT
        CareKind.PROMOTE_CANDIDATE -> FollowUpKind.WELCOME
        CareKind.RETURNING_GUEST -> FollowUpKind.RETURNING_GUEST
        CareKind.WELCOME_GUEST ->
            if (person?.profileEnum == Profile.FT) FollowUpKind.FIRST_TIMER else FollowUpKind.WELCOME
        CareKind.BIRTHDAY -> FollowUpKind.BIRTHDAY
    }

    /**
     * The date a task is anchored on. For birthdays it is the actual upcoming
     * occurrence, so next year's birthday opens a fresh task.
     */
    fun anchorEpochDay(item: CareItem, today: LocalDate): Long = when (item.kind) {
        CareKind.BIRTHDAY -> {
            val days = CareRules.daysUntilBirthday(today, item.anchorEpochDay) ?: 0
            today.plusDays(days.toLong()).toEpochDay()
        }
        else -> item.anchorEpochDay ?: today.toEpochDay()
    }

    fun dueEpochDay(kind: FollowUpKind, anchorEpochDay: Long, today: LocalDate): Long = when (kind) {
        FollowUpKind.ABSENT -> today.toEpochDay()
        FollowUpKind.FIRST_TIMER, FollowUpKind.WELCOME -> today.toEpochDay() + 3
        FollowUpKind.RETURNING_GUEST -> today.toEpochDay() + 7
        FollowUpKind.BIRTHDAY -> anchorEpochDay
        else -> today.toEpochDay() + 7
    }

    /** The outcome recorded when the rules close a task by themselves. */
    fun autoOutcome(kind: FollowUpKind): String = when (kind) {
        FollowUpKind.ABSENT -> "Attended again — closed automatically"
        FollowUpKind.FIRST_TIMER, FollowUpKind.WELCOME -> "Returned or promoted — closed automatically"
        FollowUpKind.RETURNING_GUEST -> "Welcome given — closed automatically"
        FollowUpKind.BIRTHDAY -> "Birthday passed — closed automatically"
        else -> "No longer needed — closed automatically"
    }

    /** Short human title for a task card (never stored; derived when displayed). */
    fun title(kind: FollowUpKind, personName: String): String = when (kind) {
        FollowUpKind.WELCOME -> "Welcome $personName"
        FollowUpKind.FIRST_TIMER -> "Follow up $personName"
        FollowUpKind.RETURNING_GUEST -> "Welcome back $personName"
        FollowUpKind.ABSENT -> "Check in on $personName"
        FollowUpKind.BIRTHDAY -> "Greet $personName"
        FollowUpKind.MILESTONE -> "Celebrate $personName"
        FollowUpKind.CUSTOM -> "Follow up with $personName"
    }

    /** Sort order for task cards: most urgent first. */
    fun priority(kind: FollowUpKind): Int = when (kind) {
        FollowUpKind.ABSENT -> 0
        FollowUpKind.RETURNING_GUEST -> 1
        FollowUpKind.FIRST_TIMER -> 2
        FollowUpKind.WELCOME -> 3
        FollowUpKind.BIRTHDAY -> 4
        FollowUpKind.MILESTONE -> 5
        FollowUpKind.CUSTOM -> 6
    }

    /**
     * Reconciles the stored tasks with the current attendance.
     *
     * - Creates a task for every care item that has no task for its
     *   deterministic id yet. Idempotent: running twice creates nothing the
     *   second time.
     * - Closes (DONE + outcome) any automatic task that is open or snoozed
     *   whose reason has gone: an absent member attended again, a guest
     *   returned or was promoted, a birthday passed.
     * - Never touches custom/milestone tasks, deleted tasks or tasks that are
     *   already done.
     *
     * Version vectors are left empty here; the repository bumps them when it
     * writes the rows.
     */
    fun plan(
        today: LocalDate,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        settings: CareSettings = CareSettings(),
        existing: List<FollowUpTask> = emptyList(),
        now: Long = System.currentTimeMillis(),
        deviceId: String = LEGACY_DEVICE_ID
    ): CareTaskPlan {
        val items = CareRules.build(today, people, gatherings, attendance, settings)
        val personByUuid = people.associateBy { it.uuid }
        val active = existing.filter { it.deletedAt == null }
        val knownIds = active.map { it.uuid }.toSet()

        val create = mutableListOf<FollowUpTask>()
        val wantedIds = mutableSetOf<String>()
        for (item in items) {
            val person = personByUuid[item.personUuid] ?: continue
            val kind = kindOf(item, person)
            val anchor = anchorEpochDay(item, today)
            val uuid = SyncIds.followUpTaskUuid(kind.name, item.personUuid, anchor)
            wantedIds += uuid
            if (uuid in knownIds) continue
            create += FollowUpTask(
                uuid = uuid,
                personUuid = item.personUuid,
                kind = kind.name,
                status = FollowUpStatus.OPEN.name,
                dueEpochDay = dueEpochDay(kind, anchor, today),
                note = item.detail,
                auto = true,
                createdAt = now,
                updatedAt = now,
                updatedByDevice = deviceId
            )
        }

        val resolve = active
            .filter { it.auto && it.statusEnum != FollowUpStatus.DONE }
            .filter { it.kindEnum != FollowUpKind.CUSTOM && it.kindEnum != FollowUpKind.MILESTONE }
            .filter { it.uuid !in wantedIds }
            .map {
                it.copy(
                    status = FollowUpStatus.DONE.name,
                    outcome = autoOutcome(it.kindEnum),
                    updatedAt = now,
                    updatedByDevice = deviceId
                )
            }

        return CareTaskPlan(create = create, resolve = resolve)
    }
}
