package ph.jiln.attendance.data

import java.time.LocalDate
import java.time.Month

/** Sort orders for the members list (1.4). */
enum class MemberSort(val label: String) {
    NAME("Name"),
    PROFILE("Profile order"),
    AGE("Age (oldest first)"),
    RECENTLY_ATTENDED("Recently attended"),
    LONGEST_ABSENT("Longest absent")
}

/** Smart filter chips for the members list (1.4). */
enum class MemberSmartFilter(val label: String) {
    FIRST_TIMERS("First-timers"),
    VISITORS("Visitors"),
    RETURNING_GUESTS("Returning guests"),
    BIRTHDAYS_THIS_MONTH("Birthdays this month"),
    NO_PHONE("No phone"),
    NOT_IN_3_WEEKS("Not in 3 weeks"),
    RECENTLY_ADDED("Recently added")
}

/**
 * Facts about the whole directory that sorting and the smart filters need,
 * derived once from attendance and reused for every row. Pure data.
 */
data class DirectoryContext(
    val today: LocalDate,
    /** Newest recorded gathering the person was present at, or null when never. */
    val lastAttendedEpochDay: Map<String, Long?> = emptyMap(),
    /** Recorded visits while still a guest (first-timers, visitors). */
    val guestVisitCount: Map<String, Int> = emptyMap(),
    /** How many gatherings have attendance recorded at all. */
    val recordedCount: Int = 0
) {
    companion object {
        /** Builds the context from the current people and recorded gatherings. */
        fun build(
            today: LocalDate,
            people: List<Person>,
            recorded: List<MemberMetrics.RecordedGathering>
        ): DirectoryContext {
            val lastAttended = HashMap<String, Long?>()
            val guestVisits = HashMap<String, Int>()
            for (person in people) {
                val summary = MemberMetrics.forPerson(person, recorded)
                lastAttended[person.uuid] = summary.lastAttendedEpochDay
                guestVisits[person.uuid] = summary.guestVisitCount
            }
            return DirectoryContext(
                today = today,
                lastAttendedEpochDay = lastAttended,
                guestVisitCount = guestVisits,
                recordedCount = recorded.size
            )
        }
    }
}

/**
 * Pure members-list logic: search that understands phone numbers typed as
 * digits (0917… finds +63 917…), smart filters and sort orders. No Android
 * types so every rule is JVM-testable.
 */
object MemberDirectory {

    /** Newer than this many days counts as "Recently added". */
    const val RECENTLY_ADDED_DAYS = 30L

    /** "Not in 3 weeks" threshold. */
    const val NOT_IN_WEEKS = 3L

    /** "Returning guest" from this many recorded visits. */
    const val RETURNING_GUEST_VISITS = 2

    /** Digits only: "+63 917 123 4567" -> "639171234567". */
    fun phoneDigits(raw: String): String = raw.filter { it.isDigit() }

    /**
     * A phone number in local shape ("0…") so "+63 917…" and "0917…" compare
     * equal. Anything else is left as its digits.
     */
    fun canonicalPhone(raw: String): String {
        val digits = phoneDigits(raw)
        return if (digits.startsWith("63") && digits.length >= 11) "0" + digits.substring(2) else digits
    }

    /** Do two phone numbers look like the same line? Needs at least 7 digits. */
    fun phonesMatch(a: String, b: String): Boolean {
        val left = canonicalPhone(a)
        val right = canonicalPhone(b)
        return left.length >= 7 && right.length >= 7 && left == right
    }

    /**
     * Search across name, phone (digit-normalized, so 0917… finds +63 917…),
     * notes and profile code/title.
     */
    fun matchesQuery(person: Person, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (person.name.contains(q, ignoreCase = true)) return true
        if (person.preferredName?.contains(q, ignoreCase = true) == true) return true
        if (person.notes.contains(q, ignoreCase = true)) return true
        if (person.allProfileEnums.any { it.code.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }) {
            return true
        }
        val qDigits = phoneDigits(q)
        if (qDigits.length >= 2) {
            val pDigits = phoneDigits(person.phone)
            if (pDigits.isNotEmpty()) {
                val qCanon = canonicalPhone(qDigits)
                val pCanon = canonicalPhone(pDigits)
                // Compare the typed digits in both shapes so "0917 123",
                // "917123" and "+63 917 123" all find "+63 917 123 4567".
                if (pCanon.contains(qCanon) && !qDigits.startsWith("63")) return true
                if (pDigits.contains(qDigits)) return true
            }
        }
        return false
    }

    private fun joinedEpochDay(person: Person): Long? = MemberMetrics.joinedEpochDay(person)

    private fun ageYears(person: Person, today: LocalDate): Int? =
        DateUtils.ageOf(person, today)

    /** Whether [person] passes a smart filter. */
    fun matchesSmart(person: Person, filter: MemberSmartFilter, context: DirectoryContext): Boolean {
        val today = context.today
        return when (filter) {
            MemberSmartFilter.FIRST_TIMERS -> person.hasProfile(Profile.FT)
            MemberSmartFilter.VISITORS -> person.hasProfile(Profile.VISIT)
            MemberSmartFilter.RETURNING_GUESTS ->
                person.isGuest && (context.guestVisitCount[person.uuid] ?: 0) >= RETURNING_GUEST_VISITS
            MemberSmartFilter.BIRTHDAYS_THIS_MONTH -> {
                val birth = person.birthdateEpochDay ?: return false
                if (birth > today.toEpochDay()) return false
                monthOf(birth) == today.month
            }
            MemberSmartFilter.NO_PHONE -> person.phone.isBlank()
            MemberSmartFilter.NOT_IN_3_WEEKS -> {
                if (person.isGuest) return false
                val cutoff = today.minusWeeks(NOT_IN_WEEKS).toEpochDay()
                val joined = joinedEpochDay(person)
                // Newer members are not "missing"; only people expected by then count.
                if (joined != null && joined > cutoff) return false
                val last = context.lastAttendedEpochDay[person.uuid]
                last == null || last < cutoff
            }
            MemberSmartFilter.RECENTLY_ADDED -> {
                val joined = joinedEpochDay(person) ?: return false
                joined in (today.toEpochDay() - RECENTLY_ADDED_DAYS)..today.toEpochDay()
            }
        }
    }

    private fun monthOf(epochDay: Long): Month = LocalDate.ofEpochDay(epochDay).month

    /** Count of people (in the current scope) that pass [filter]. */
    fun countFor(
        people: List<Person>,
        filter: MemberSmartFilter,
        context: DirectoryContext
    ): Int = people.count { matchesSmart(it, filter, context) }

    /** Applies a smart filter when one is selected. */
    fun applySmart(
        people: List<Person>,
        filter: MemberSmartFilter?,
        context: DirectoryContext
    ): List<Person> = if (filter == null) people else people.filter { matchesSmart(it, filter, context) }

    /** Orders people for the members list. */
    fun sortPeople(
        people: List<Person>,
        sort: MemberSort,
        context: DirectoryContext
    ): List<Person> = when (sort) {
        MemberSort.NAME -> people.sortedWith(compareBy({ it.name.lowercase() }, { it.name }))
        MemberSort.PROFILE -> people.sortedWith(
            compareBy<Person> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }
        )
        MemberSort.AGE -> people.sortedWith(
            compareBy<Person> { ageYears(it, context.today) == null }
                .thenByDescending { ageYears(it, context.today) ?: 0 }
                .thenBy { it.name.lowercase() }
        )
        MemberSort.RECENTLY_ATTENDED -> people.sortedWith(
            compareBy<Person> { context.lastAttendedEpochDay[it.uuid] == null }
                .thenByDescending { context.lastAttendedEpochDay[it.uuid] ?: Long.MIN_VALUE }
                .thenBy { it.name.lowercase() }
        )
        MemberSort.LONGEST_ABSENT -> people.sortedWith(
            // Never attended counts as absent the longest; otherwise the
            // oldest last-attended date comes first.
            compareBy<Person> { context.lastAttendedEpochDay[it.uuid] ?: Long.MIN_VALUE }
                .thenBy { it.name.lowercase() }
        )
    }

    /**
     * Recently deleted members that were not merged into anyone: the Trash.
     * Newest deletions first; archived state is irrelevant here.
     */
    fun trashed(people: List<Person>): List<Person> = people
        .filter { it.deletedAt != null && it.mergedIntoUuid == null }
        .sortedWith(compareByDescending<Person> { it.deletedAt ?: 0L }.thenBy { it.name.lowercase() })
}
