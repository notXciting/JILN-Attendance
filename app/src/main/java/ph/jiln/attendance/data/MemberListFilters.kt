package ph.jiln.attendance.data

/**
 * Primary "who" scope of the Members list. [EVERYONE] is the default, so
 * first-timers and guests sit in the normal list beside members (their cards
 * carry a Guest badge); [MEMBERS] and [GUESTS] narrow it to one side.
 */
enum class MemberListScope(val label: String) {
    EVERYONE("Everyone"),
    MEMBERS("Members"),
    GUESTS("Guests");

    companion object {
        fun fromName(name: String?): MemberListScope =
            entries.firstOrNull { it.name == name } ?: EVERYONE
    }
}

/**
 * What the Members list is currently showing: the scope, whether the archived
 * pool is shown instead of active people, one profile check and any number of
 * quick filters. Immutable so it can drive `remember` keys and unit tests.
 */
data class MemberFilterSelection(
    val scope: MemberListScope = MemberListScope.EVERYONE,
    val archived: Boolean = false,
    val profile: Profile? = null,
    val smart: List<MemberSmartFilter> = emptyList()
) {
    /** How many optional filters are switched on (scope is always visible on screen). */
    val activeCount: Int
        get() = (if (profile != null) 1 else 0) + smart.size + (if (archived) 1 else 0)

    /** Adds [filter] or takes it away again. Quick filters combine with AND. */
    fun toggleSmart(filter: MemberSmartFilter): MemberFilterSelection =
        copy(smart = if (filter in smart) smart - filter else smart + filter)

    /** Back to the default view: everyone active, no filters. */
    fun cleared(): MemberFilterSelection = MemberFilterSelection()
}

/**
 * Pure filtering for the Members list (5.0 filter sheet). The screen only draws
 * chips and counts from here, so every rule is JVM-testable. No Android types.
 */
object MemberListFilters {

    /**
     * Quick filters offered in the filter sheet. First-timers and Visitors are
     * the FT / VISIT profile checks (the Profile section), so they are not
     * repeated here.
     */
    val quickFilters: List<MemberSmartFilter> = listOf(
        MemberSmartFilter.RETURNING_GUESTS,
        MemberSmartFilter.BIRTHDAYS_THIS_MONTH,
        MemberSmartFilter.NO_PHONE,
        MemberSmartFilter.NOT_IN_3_WEEKS,
        MemberSmartFilter.RECENTLY_ADDED
    )

    /** Short, friendly names for the profile chips in the filter sheet. */
    fun profileLabel(profile: Profile): String = when (profile) {
        Profile.M -> "Men"
        Profile.W -> "Women"
        Profile.YA -> "Young Adult"
        Profile.KKB -> "Young People"
        Profile.KIDS -> "Children"
        Profile.FT -> "First Timer"
        Profile.VISIT -> "Visitor"
    }

    /**
     * Does [person] belong to the current pool? The archived switch chooses
     * between archived people and active people; the scope adds guests to the
     * default view or narrows to members / guests only.
     */
    fun inPool(person: Person, selection: MemberFilterSelection): Boolean {
        if (person.isArchived != selection.archived) return false
        return when (selection.scope) {
            MemberListScope.EVERYONE -> true
            MemberListScope.MEMBERS -> !person.isGuest
            MemberListScope.GUESTS -> person.isGuest
        }
    }

    /** Every selected quick filter must match (filters combine with AND). */
    fun passQuick(
        person: Person,
        selection: MemberFilterSelection,
        context: DirectoryContext
    ): Boolean = selection.smart.all { MemberDirectory.matchesSmart(person, it, context) }

    private fun matches(
        person: Person,
        selection: MemberFilterSelection,
        context: DirectoryContext,
        query: String
    ): Boolean =
        inPool(person, selection) &&
            (selection.profile == null || person.hasProfile(selection.profile)) &&
            passQuick(person, selection, context) &&
            MemberDirectory.matchesQuery(person, query)

    /** The people the list shows, in sort order. */
    fun visible(
        people: List<Person>,
        context: DirectoryContext,
        selection: MemberFilterSelection = MemberFilterSelection(),
        query: String = "",
        sort: MemberSort = MemberSort.NAME
    ): List<Person> = MemberDirectory.sortPeople(
        people.filter { matches(it, selection, context, query) },
        sort,
        context
    )

    /** How many people a scope segment shows with the other filters applied. */
    fun countForScope(
        people: List<Person>,
        context: DirectoryContext,
        selection: MemberFilterSelection,
        scope: MemberListScope,
        query: String = ""
    ): Int = people.count { matches(it, selection.copy(scope = scope), context, query) }

    /** How many people a profile option shows (null = All profiles). */
    fun countForProfile(
        people: List<Person>,
        context: DirectoryContext,
        selection: MemberFilterSelection,
        profile: Profile?,
        query: String = ""
    ): Int = people.count { matches(it, selection.copy(profile = profile), context, query) }

    /** How many people match the current selection plus quick filter [filter]. */
    fun countForQuick(
        people: List<Person>,
        context: DirectoryContext,
        selection: MemberFilterSelection,
        filter: MemberSmartFilter,
        query: String = ""
    ): Int {
        val others = selection.smart.filter { it != filter }
        val withFilter = selection.copy(smart = others + filter)
        return people.count { matches(it, withFilter, context, query) }
    }
}
