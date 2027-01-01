package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.PastAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import java.time.LocalDate
import java.time.ZoneId

/**
 * 5.0 past attendance: past = dated before today, the read-only lock follows
 * the setting, and removed / archived members keep their place on past
 * rosters (view-only, badged) while today's roster stays unchanged.
 */
class PastAttendanceTest {

    private val today = LocalDate.of(2027, 1, 10)

    private fun person(
        uuid: String,
        name: String,
        profile: Profile = Profile.YA,
        archived: Boolean = false,
        deletedAt: Long? = null
    ) = Person(
        uuid = uuid,
        name = name,
        profile = profile.code,
        isArchived = archived,
        deletedAt = deletedAt
    )

    private val ana = person("a", "Ana Reyes")
    private val ben = person("b", "Ben Cruz", profile = Profile.M)
    private val cora = person("c", "Cora Lim", archived = true)
    private val dan = person("d", "Dan Perez", deletedAt = 1_800_000_000_000L)
    private val eve = person("e", "Eve Santos", deletedAt = 1_800_000_000_000L)

    @Test
    fun pastIsBeforeTodayAndTodayStaysEditable() {
        val yesterday = today.minusDays(1).toEpochDay()
        val todayDay = today.toEpochDay()
        val tomorrow = today.plusDays(1).toEpochDay()
        assertTrue(PastAttendance.isPast(yesterday, today))
        assertFalse(PastAttendance.isPast(todayDay, today))
        assertFalse(PastAttendance.isPast(tomorrow, today))
        assertFalse(PastAttendance.isPast(null, today))
    }

    @Test
    fun lockAppliesOnlyToPastGatheringsAndOnlyWhenTheSettingIsOn() {
        val yesterday = today.minusDays(1).toEpochDay()
        val todayDay = today.toEpochDay()
        assertTrue(PastAttendance.isLocked(true, yesterday, today))
        assertFalse(PastAttendance.isLocked(true, todayDay, today))
        assertFalse(PastAttendance.isLocked(false, yesterday, today))
        assertFalse(PastAttendance.isLocked(true, null, today))
    }

    @Test
    fun scopedUnlockCoversOnlyItsGatheringWeekOrMonth() {
        val anchor = LocalDate.of(2027, 1, 10) // a Sunday; Mon–Sun week is Jan 4 – Jan 10
        fun unlock(scope: PastAttendance.UnlockScope) =
            PastAttendance.ScopedUnlock(scope, anchor.toEpochDay())
        fun ep(d: LocalDate) = d.toEpochDay()

        val gathering = unlock(PastAttendance.UnlockScope.GATHERING)
        assertTrue(gathering.covers(ep(LocalDate.of(2027, 1, 10))))
        assertFalse(gathering.covers(ep(LocalDate.of(2027, 1, 9))))
        assertFalse(gathering.covers(ep(LocalDate.of(2027, 1, 11))))
        assertFalse(gathering.covers(null))

        val week = unlock(PastAttendance.UnlockScope.WEEK)
        assertTrue(week.covers(ep(LocalDate.of(2027, 1, 4)))) // Monday
        assertTrue(week.covers(ep(LocalDate.of(2027, 1, 9)))) // Saturday
        assertTrue(week.covers(ep(LocalDate.of(2027, 1, 10)))) // Sunday
        assertFalse(week.covers(ep(LocalDate.of(2027, 1, 3)))) // previous Sunday
        assertFalse(week.covers(ep(LocalDate.of(2027, 1, 11)))) // next Monday

        val month = unlock(PastAttendance.UnlockScope.MONTH)
        assertTrue(month.covers(ep(LocalDate.of(2027, 1, 1))))
        assertTrue(month.covers(ep(LocalDate.of(2027, 1, 31))))
        assertFalse(month.covers(ep(LocalDate.of(2026, 12, 31))))
        assertFalse(month.covers(ep(LocalDate.of(2027, 2, 1))))
        assertFalse(month.covers(ep(LocalDate.of(2026, 1, 10)))) // same month, other year

        val all = unlock(PastAttendance.UnlockScope.ALL)
        assertTrue(all.covers(ep(LocalDate.of(2025, 6, 1))))
    }

    @Test
    fun scopedUnlockLiftsTheLockOnlyInsideItsScope() {
        val anchor = LocalDate.of(2027, 1, 10)
        val today = LocalDate.of(2027, 1, 20)
        val week = listOf(
            PastAttendance.ScopedUnlock(PastAttendance.UnlockScope.WEEK, anchor.toEpochDay())
        )
        assertFalse(PastAttendance.isLocked(true, LocalDate.of(2027, 1, 4).toEpochDay(), today, week))
        assertTrue(PastAttendance.isLocked(true, LocalDate.of(2027, 1, 3).toEpochDay(), today, week))
        assertTrue(PastAttendance.isLocked(true, LocalDate.of(2027, 1, 11).toEpochDay(), today, week))
        // No unlock passed: the lock is exactly as before.
        assertTrue(PastAttendance.isLocked(true, LocalDate.of(2027, 1, 4).toEpochDay(), today))
        // An unlock never makes today's or a future gathering special.
        assertFalse(PastAttendance.isLocked(true, today.toEpochDay(), today, week))
        // Lock switched off: never locked, unlocks or not.
        assertFalse(PastAttendance.isLocked(false, LocalDate.of(2027, 1, 4).toEpochDay(), today, week))
        val all = listOf(
            PastAttendance.ScopedUnlock(PastAttendance.UnlockScope.ALL, anchor.toEpochDay())
        )
        assertFalse(PastAttendance.isLocked(true, LocalDate.of(2026, 6, 1).toEpochDay(), today, all))
    }

    @Test
    fun todayRosterIsUnchangedRemovedAndArchivedStayHidden() {
        val rows = PastAttendance.roster(
            people = listOf(ana, ben, cora),
            trashed = listOf(dan, eve),
            markedPersonUuids = setOf("a", "d"),
            past = false,
            locked = false
        )
        // Profile order (M before YA), then name.
        assertEquals(listOf("Ben Cruz", "Ana Reyes"), rows.map { it.person.name })
        assertTrue(rows.all { it.editable && it.badge == null })
    }

    @Test
    fun pastRosterKeepsRemovedMembersWithARecordAndArchivedMembers() {
        val rows = PastAttendance.roster(
            people = listOf(ana, ben, cora),
            trashed = listOf(dan, eve),
            // Dan has an attendance record on this gathering; Eve never did.
            markedPersonUuids = setOf("a", "d"),
            past = true,
            locked = true
        )
        assertEquals(
            listOf("Ben Cruz", "Ana Reyes", "Cora Lim", "Dan Perez"),
            rows.map { it.person.name }
        )
        val byName = rows.associateBy { it.person.name }
        // Locked past gathering: an ordinary member is view-only without a badge.
        assertEquals(PastAttendance.Access.LOCKED, byName.getValue("Ana Reyes").access)
        assertFalse(byName.getValue("Ana Reyes").editable)
        assertNull(byName.getValue("Ana Reyes").badge)
        // Archived on a past gathering: badged, view-only.
        assertEquals(PastAttendance.Access.ARCHIVED, byName.getValue("Cora Lim").access)
        assertEquals("Archived", byName.getValue("Cora Lim").badge)
        // Removed with a record: badged "Removed", view-only.
        assertEquals(PastAttendance.Access.REMOVED, byName.getValue("Dan Perez").access)
        assertEquals("Removed", byName.getValue("Dan Perez").badge)
        assertFalse(byName.getValue("Dan Perez").editable)
        // Eve has no record on this gathering: not listed.
        assertFalse(rows.any { it.person.name == "Eve Santos" })
    }

    @Test
    fun unlockedPastGatheringLetsMembersEditButRemovedAndArchivedStayViewOnly() {
        val rows = PastAttendance.roster(
            people = listOf(ana, cora),
            trashed = listOf(dan),
            markedPersonUuids = setOf("d"),
            past = true,
            locked = false
        )
        val byName = rows.associateBy { it.person.name }
        assertEquals(PastAttendance.Access.EDITABLE, byName.getValue("Ana Reyes").access)
        assertTrue(byName.getValue("Ana Reyes").editable)
        assertFalse(byName.getValue("Cora Lim").editable)
        assertFalse(byName.getValue("Dan Perez").editable)
    }

    @Test
    fun mergedAliasesAreNeverListed() {
        val alias = person("m", "Merged Alias", deletedAt = 5L).copy(mergedIntoUuid = "a")
        val rows = PastAttendance.roster(
            people = listOf(ana, alias),
            trashed = listOf(alias),
            markedPersonUuids = setOf("m"),
            past = true,
            locked = false
        )
        assertEquals(listOf("Ana Reyes"), rows.map { it.person.name })
    }

    @Test
    fun rosterIsOrderedByProfileThenName() {
        val zed = person("z", "Zed Young", profile = Profile.KKB)
        val amy = person("y", "Amy Young", profile = Profile.KKB)
        val rows = PastAttendance.roster(
            people = listOf(zed, ben, amy, ana),
            trashed = emptyList(),
            markedPersonUuids = emptySet(),
            past = false,
            locked = false
        )
        // Profile order is the enum order (M before YA before KKB), then name.
        assertEquals(listOf("Ben Cruz", "Ana Reyes", "Amy Young", "Zed Young"), rows.map { it.person.name })
    }

    @Test
    fun removedDateLabelFormatsTheTrashDate() {
        val millis = LocalDate.of(2027, 1, 1).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val label = PastAttendance.removedDateLabel(millis, ZoneId.of("UTC"))
        assertTrue(label!!.contains("2027"))
        assertNull(PastAttendance.removedDateLabel(null))
    }
}
