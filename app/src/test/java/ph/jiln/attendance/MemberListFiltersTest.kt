package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.DirectoryContext
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.MemberFilterSelection
import ph.jiln.attendance.data.MemberListFilters
import ph.jiln.attendance.data.MemberListScope
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.MemberSmartFilter
import ph.jiln.attendance.data.MemberSort
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate

/**
 * Members list filter sheet logic (5.0): the default view is Everyone and
 * includes first-timers and guests (the bug where they hid behind a Guests
 * toggle), scope changes show what each segment counts, quick filters combine
 * with AND, and every count matches what tapping that option would list.
 */
class MemberListFiltersTest {

    private val today = LocalDate.of(2026, 12, 31)
    private val loc = SyncIds.mainChurchUuid

    private fun person(
        uuid: String,
        name: String,
        profile: Profile = Profile.YA,
        guest: Boolean = false,
        secondary: Profile? = null,
        archived: Boolean = false,
        phone: String = "0917 000 0000",
        birthdate: LocalDate? = null,
        notes: String = "",
        createdAt: Long = 0L
    ) = Person(
        uuid = uuid, name = name, phone = phone,
        notes = notes,
        birthdateEpochDay = birthdate?.toEpochDay(),
        profile = profile.code,
        secondaryProfile = secondary?.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = loc,
        isArchived = archived,
        createdAt = createdAt, updatedAt = 0L
    )

    private fun gathering(uuid: String, date: LocalDate) = Gathering(
        uuid = uuid, typeUuid = SyncIds.sundayServiceTypeUuid, locationUuid = loc,
        dateEpochDay = date.toEpochDay(), title = "Sunday Service",
        createdAt = 0L, updatedAt = 0L
    )

    private fun mark(personUuid: String, gatheringUuid: String) = AttendanceRecord(
        uuid = "${personUuid}_$gatheringUuid",
        personUuid = personUuid, gatheringUuid = gatheringUuid,
        status = "PRESENT",
        createdAt = 0L, updatedAt = 0L
    )

    private fun joinedOn(date: LocalDate): Long =
        date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    // One member, one first-timer guest, one visitor guest who has been back
    // twice, one member with a secondary FT check, two archived people.
    private val ftGuest = person("ft", "First Timer", profile = Profile.FT, guest = true)
    private val visitGuest = person("visit", "Visitor Guest", profile = Profile.VISIT, guest = true)
    private val returningGuest = person("ret", "Returning Guest", profile = Profile.VISIT, guest = true)
    private val member = person(
        "mem", "Regular Member",
        createdAt = joinedOn(today.minusDays(200)),
        birthdate = LocalDate.of(1990, 12, 5)
    )
    private val memberNoPhone = person(
        "nophone", "No Phone Member", phone = "", createdAt = joinedOn(today.minusDays(200))
    )
    private val memberWithCheck = person(
        "check", "Promoted Member", profile = Profile.YA, secondary = Profile.FT,
        guest = false, createdAt = joinedOn(today.minusDays(200))
    )
    private val archivedMember = person("arch", "Archived Member", archived = true)
    private val archivedGuest = person("archg", "Archived Guest", profile = Profile.FT, guest = true, archived = true)

    private val people = listOf(
        ftGuest, visitGuest, returningGuest, member, memberNoPhone, memberWithCheck,
        archivedMember, archivedGuest
    )

    private val g1 = gathering("g1", today.minusWeeks(3))
    private val g2 = gathering("g2", today.minusWeeks(2))
    private val g3 = gathering("g3", today.minusWeeks(1))
    private val attendance = listOf(
        mark("ret", "g1"), mark("ret", "g2"),
        mark("mem", "g1"), mark("mem", "g2"), mark("mem", "g3"),
        mark("check", "g3"), mark("nophone", "g3")
    )
    private val context = DirectoryContext.build(
        today, people, MemberMetrics.recordedGatherings(listOf(g1, g2, g3), attendance)
    )

    private fun ids(selection: MemberFilterSelection, query: String = "") =
        MemberListFilters.visible(people, context, selection, query, MemberSort.NAME).map { it.uuid }

    @Test
    fun defaultViewIsEveryoneAndIncludesFirstTimersAndGuests() {
        assertEquals(MemberListScope.EVERYONE, MemberFilterSelection().scope)
        assertEquals(0, MemberFilterSelection().activeCount)
        val shown = ids(MemberFilterSelection())
        // The reported bug: first-timers and guests were missing unless the
        // Guests toggle was on. They are now part of the default list.
        assertTrue(shown.contains("ft"))
        assertTrue(shown.contains("visit"))
        assertTrue(shown.contains("ret"))
        assertTrue(shown.contains("mem"))
        assertTrue(shown.contains("check"))
        // Archived people stay out until Show archived is switched on.
        assertFalse(shown.contains("arch"))
        assertFalse(shown.contains("archg"))
        assertEquals(6, shown.size)
    }

    @Test
    fun membersAndGuestsScopesNarrowTheList() {
        val members = ids(MemberFilterSelection(scope = MemberListScope.MEMBERS))
        assertEquals(setOf("mem", "nophone", "check"), members.toSet())
        val guests = ids(MemberFilterSelection(scope = MemberListScope.GUESTS))
        assertEquals(setOf("ft", "visit", "ret"), guests.toSet())
        assertTrue(MemberListScope.fromName(null) == MemberListScope.EVERYONE)
        assertTrue(MemberListScope.fromName("nonsense") == MemberListScope.EVERYONE)
        assertEquals(MemberListScope.GUESTS, MemberListScope.fromName("GUESTS"))
    }

    @Test
    fun archivedSwitchShowsArchivedPeopleInsideEachScope() {
        assertEquals(listOf("arch", "archg"),
            ids(MemberFilterSelection(archived = true)).sorted())
        assertEquals(listOf("arch"),
            ids(MemberFilterSelection(archived = true, scope = MemberListScope.MEMBERS)))
        assertEquals(listOf("archg"),
            ids(MemberFilterSelection(archived = true, scope = MemberListScope.GUESTS)))
    }

    @Test
    fun profileFilterMatchesMainOrSecondaryCheck() {
        // "check" is a member whose optional FT check is set: the First Timer
        // profile chip finds them too.
        assertEquals(setOf("ft", "check"),
            ids(MemberFilterSelection(profile = Profile.FT)).toSet())
        assertEquals(setOf("visit", "ret"),
            ids(MemberFilterSelection(profile = Profile.VISIT, scope = MemberListScope.GUESTS)).toSet())
    }

    @Test
    fun quickFiltersCombineWithAnd() {
        val noPhone = MemberFilterSelection(smart = listOf(MemberSmartFilter.NO_PHONE))
        assertEquals(listOf("nophone"), ids(noPhone))
        val returning = MemberFilterSelection(smart = listOf(MemberSmartFilter.RETURNING_GUESTS))
        assertEquals(listOf("ret"), ids(returning))
        val birthday = MemberFilterSelection(
            smart = listOf(MemberSmartFilter.BIRTHDAYS_THIS_MONTH, MemberSmartFilter.NO_PHONE)
        )
        // The birthday member has a phone, so both filters together match nobody.
        assertTrue(ids(birthday).isEmpty())
        assertEquals(listOf("mem"), ids(MemberFilterSelection(smart = listOf(MemberSmartFilter.BIRTHDAYS_THIS_MONTH))))
        // Quick filters respect the scope: a returning guest is a guest.
        assertTrue(ids(returning.copy(scope = MemberListScope.MEMBERS)).isEmpty())
    }

    @Test
    fun selectionHelpersToggleAndClear() {
        val base = MemberFilterSelection()
        val one = base.toggleSmart(MemberSmartFilter.NO_PHONE)
        assertEquals(1, one.activeCount)
        val two = one.toggleSmart(MemberSmartFilter.RETURNING_GUESTS)
        assertEquals(listOf(MemberSmartFilter.NO_PHONE, MemberSmartFilter.RETURNING_GUESTS), two.smart)
        val back = two.toggleSmart(MemberSmartFilter.NO_PHONE)
        assertEquals(listOf(MemberSmartFilter.RETURNING_GUESTS), back.smart)
        assertEquals(0, base.cleared().activeCount)
        assertEquals(MemberListScope.EVERYONE, base.copy(scope = MemberListScope.GUESTS, profile = Profile.FT).cleared().scope)
        val all = MemberFilterSelection(
            scope = MemberListScope.GUESTS, archived = true, profile = Profile.FT,
            smart = listOf(MemberSmartFilter.NO_PHONE)
        )
        assertEquals(3, all.activeCount)
    }

    @Test
    fun countsMatchWhatTappingEachOptionShows() {
        val selection = MemberFilterSelection(scope = MemberListScope.GUESTS)
        for (scope in MemberListScope.entries) {
            val count = MemberListFilters.countForScope(people, context, selection, scope)
            assertEquals(ids(selection.copy(scope = scope)).size, count)
        }
        val all = MemberFilterSelection()
        for (scope in MemberListScope.entries) {
            assertEquals(ids(all.copy(scope = scope)).size,
                MemberListFilters.countForScope(people, context, all, scope))
        }
        for (profile in listOf<Profile?>(null) + Profile.entries) {
            assertEquals(ids(all.copy(profile = profile)).size,
                MemberListFilters.countForProfile(people, context, all, profile))
        }
        for (filter in MemberListFilters.quickFilters + MemberSmartFilter.FIRST_TIMERS) {
            val expected = ids(all.toggleSmart(filter)).size
            assertEquals(expected, MemberListFilters.countForQuick(people, context, all, filter))
        }
    }

    @Test
    fun countsFollowSearchAndArchivedState() {
        val base = MemberFilterSelection(archived = true)
        assertEquals(2, MemberListFilters.countForScope(people, context, base, MemberListScope.EVERYONE))
        assertEquals(1, MemberListFilters.countForScope(people, context, base, MemberListScope.GUESTS))
        // Searching narrows the counts to what the list would actually show.
        val everyone = MemberFilterSelection()
        // "first timer" is also a profile title, so search finds the guest named
        // First Timer and Promoted Member (whose optional FT check is set):
        // 2 in Everyone, 1 of them a member, 1 of them a guest.
        assertEquals(2, MemberListFilters.countForScope(people, context, everyone, MemberListScope.EVERYONE, "first timer"))
        assertEquals(1, MemberListFilters.countForScope(people, context, everyone, MemberListScope.MEMBERS, "first timer"))
        assertEquals(1, MemberListFilters.countForScope(people, context, everyone, MemberListScope.GUESTS, "first timer"))
        assertEquals(1, MemberListFilters.countForQuick(people, context, everyone, MemberSmartFilter.NO_PHONE, "no phone"))
        assertEquals(0, MemberListFilters.countForQuick(people, context, everyone, MemberSmartFilter.NO_PHONE, "zzz"))
    }
}
