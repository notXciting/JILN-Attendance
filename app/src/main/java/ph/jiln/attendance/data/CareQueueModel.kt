package ph.jiln.attendance.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One card in the Care Queue: the live attendance rule (or a hand-made task)
 * joined with its durable [FollowUpTask] and the latest [ContactLog].
 * Pure data, built by [CareQueueModel] and unit-tested without a device.
 */
data class CareCard(
    /** The stored task this card acts on; null only before reconciliation ran. */
    val taskUuid: String?,
    val personUuid: String,
    val personName: String,
    val kindLabel: String,
    val title: String,
    val detail: String,
    val status: FollowUpStatus,
    /** How the task was closed (e.g. "Called — prayed together"); only when DONE. */
    val outcome: String? = null,
    val latestContact: ContactLog? = null,
    val latestContactLabel: String? = null
)

/**
 * Joins [CareRules] items with the durable tasks and contact log (schema v6).
 *
 * - Rule items always show the live title/detail; the stored task supplies
 *   status (open/snoozed/done) and outcome.
 * - Tasks without a live rule item (closed by the rules, or added by hand)
 *   still appear in their bucket so the history and follow-ups stay visible.
 */
object CareQueueModel {

    fun build(
        today: LocalDate,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        settings: CareSettings = CareSettings(),
        tasks: List<FollowUpTask> = emptyList(),
        contacts: List<ContactLog> = emptyList()
    ): List<CareCard> {
        val items = CareRules.build(today, people, gatherings, attendance, settings)
        val personByUuid = people.associateBy { it.uuid }
        val activeTasks = tasks.filter { it.deletedAt == null }
        val taskByUuid = activeTasks.associateBy { it.uuid }
        val contactsByPerson = contacts
            .filter { it.deletedAt == null }
            .sortedByDescending { it.at }
            .groupBy { it.personUuid }

        data class SortKey(val kindPriority: Int, val weight: Int, val name: String, val card: CareCard)

        val rows = mutableListOf<SortKey>()
        val usedTaskUuids = mutableSetOf<String>()

        for (item in items) {
            val person = personByUuid[item.personUuid]
            val kind = CareTaskEngine.kindOf(item, person)
            val anchor = CareTaskEngine.anchorEpochDay(item, today)
            val deterministicUuid = SyncIds.followUpTaskUuid(kind.name, item.personUuid, anchor)
            val task = taskByUuid[deterministicUuid]
            if (task != null) usedTaskUuids += deterministicUuid
            val status = task?.statusEnum ?: FollowUpStatus.OPEN
            val latest = contactsByPerson[item.personUuid]?.firstOrNull()
            rows += SortKey(
                kindPriority = item.kind.priority,
                weight = -item.weight,
                name = item.personName.lowercase(),
                card = CareCard(
                    taskUuid = task?.uuid,
                    personUuid = item.personUuid,
                    personName = item.personName,
                    kindLabel = kindLabel(kind),
                    title = item.title,
                    detail = item.detail,
                    status = status,
                    outcome = if (status == FollowUpStatus.DONE) {
                        task?.outcome ?: task?.note?.ifBlank { null }
                    } else null,
                    latestContact = latest,
                    latestContactLabel = latest?.let { contactLabel(it) }
                )
            )
        }

        // Tasks with no live rule item: closed by the rules, or hand-made.
        for (task in activeTasks) {
            if (task.uuid in usedTaskUuids) continue
            val person = personByUuid[task.personUuid] ?: continue
            if (person.deletedAt != null || person.mergedIntoUuid != null) continue
            val status = task.statusEnum
            val note = task.note.trim()
            val detail = when (status) {
                FollowUpStatus.DONE -> task.outcome?.ifBlank { null } ?: note.ifBlank { "Done" }
                FollowUpStatus.SNOOZED -> note.ifBlank { "Snoozed — follow up later." }
                FollowUpStatus.OPEN -> note.ifBlank {
                    if (task.auto) "No longer needed — closes on the next refresh." else "Added by hand."
                }
            }
            val latest = contactsByPerson[person.uuid]?.firstOrNull()
            rows += SortKey(
                kindPriority = 20 + CareTaskEngine.priority(task.kindEnum),
                weight = 0,
                name = person.name.lowercase(),
                card = CareCard(
                    taskUuid = task.uuid,
                    personUuid = person.uuid,
                    personName = person.name,
                    kindLabel = kindLabel(task.kindEnum),
                    title = CareTaskEngine.title(task.kindEnum, person.name),
                    detail = detail,
                    status = status,
                    outcome = if (status == FollowUpStatus.DONE) detail else null,
                    latestContact = latest,
                    latestContactLabel = latest?.let { contactLabel(it) }
                )
            )
        }

        // Bucket order first: open, then snoozed, then done.
        return rows.sortedWith(
            compareBy<SortKey> { bucketRank(it.card.status) }
                .thenBy { it.kindPriority }
                .thenBy { it.weight }
                .thenBy { it.name }
        ).map { it.card }
    }

    private fun bucketRank(status: FollowUpStatus): Int = when (status) {
        FollowUpStatus.OPEN -> 0
        FollowUpStatus.SNOOZED -> 1
        FollowUpStatus.DONE -> 2
    }

    fun kindLabel(kind: FollowUpKind): String = when (kind) {
        FollowUpKind.ABSENT -> "ABSENT"
        FollowUpKind.WELCOME -> "WELCOME"
        FollowUpKind.FIRST_TIMER -> "FIRST TIMER"
        FollowUpKind.RETURNING_GUEST -> "RETURNING"
        FollowUpKind.BIRTHDAY -> "BIRTHDAY"
        FollowUpKind.MILESTONE -> "MILESTONE"
        FollowUpKind.CUSTOM -> "FOLLOW-UP"
    }

    private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.US)

    /** A short line for the contact history, e.g. "Called · 12 Oct — prayed together". */
    fun contactLabel(log: ContactLog): String {
        val date = Instant.ofEpochMilli(log.at).atZone(ZoneId.systemDefault()).toLocalDate()
        val dateText = dayFormat.format(date)
        val summary = log.summary.trim()
        return buildString {
            append(log.methodEnum.label).append(" · ").append(dateText)
            if (summary.isNotEmpty()) append(" — ").append(summary)
        }
    }
}
