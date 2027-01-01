package ph.jiln.attendance

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.DirectoryContext
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.MemberDirectory
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.MemberSmartFilter
import ph.jiln.attendance.data.MemberSort
import ph.jiln.attendance.data.MergeAudit
import ph.jiln.attendance.data.MergeChoice
import ph.jiln.attendance.data.MergeField
import ph.jiln.attendance.data.MergeModel
import ph.jiln.attendance.data.MergeSource
import ph.jiln.attendance.data.MergeUndoPayload
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate

/**
 * Wave 1.4 — Member 360 directory logic and Merge 2.0: digit-normalized
 * search, smart filters, sort orders, trash rules, merge field choices,
 * merge audit JSON and undo window, plus the per-person report text.
 */
class Wave1DirectoryMergeTest {

    private val today = LocalDate.of(2026, 12, 31)
    private val loc = SyncIds.mainChurchUuid

    private fun person(
        uuid: String,
        name: String,
        phone: String = "",
        nickname: String? = null,
        notes: String = "",
        profile: Profile = Profile.YA,
        guest: Boolean = false,
        birthdate: LocalDate? = null,
        createdAt: Long = 0L,
        deletedAt: Long? = null,
        mergedIntoUuid: String? = null
    ) = Person(
        uuid = uuid, name = name, phone = phone,
        preferredName = nickname,
        notes = notes,
        birthdateEpochDay = birthdate?.toEpochDay(),
        profile = profile.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = loc,
        createdAt = createdAt, updatedAt = 0L,
        deletedAt = deletedAt, mergedIntoUuid = mergedIntoUuid
    )

    private fun gathering(uuid: String, date: LocalDate) = Gathering(
        uuid = uuid, typeUuid = SyncIds.sundayServiceTypeUuid, locationUuid = loc,
        dateEpochDay = date.toEpochDay(), title = "Sunday Service",
        createdAt = 0L, updatedAt = 0L
    )

    private fun mark(
        personUuid: String,
        gatheringUuid: String,
        status: String = "PRESENT"
    ) = AttendanceRecord(
        uuid = "${personUuid}_$gatheringUuid",
        personUuid = personUuid, gatheringUuid = gatheringUuid,
        status = status,
        createdAt = 0L, updatedAt = 0L
    )

    private fun joinedOn(date: LocalDate): Long =
        date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ------------------------------------------------ MemberDirectory

    @Test
    fun phoneSearchFindsLocalAndInternationalShapes() {
        val p = person("p1", "Maria Santos", phone = "+63 917 123 4567")
        assertTrue(MemberDirectory.matchesQuery(p, "0917 123"))
        assertTrue(MemberDirectory.matchesQuery(p, "917123"))
        assertTrue(MemberDirectory.matchesQuery(p, "63 917"))
        assertTrue(MemberDirectory.matchesQuery(p, "+63 917 123 4567"))
        assertFalse(MemberDirectory.matchesQuery(p, "0999"))
        assertEquals("639171234567", MemberDirectory.phoneDigits("+63 917 123 4567"))
        assertEquals("09171234567", MemberDirectory.canonicalPhone("+63 917 123 4567"))
        assertTrue(MemberDirectory.phonesMatch("0917 123 4567", "+63 917 123 4567"))
        assertFalse(MemberDirectory.phonesMatch("123", "123"))
    }

    @Test
    fun searchFindsNicknameNotesAndProfile() {
        val p = person("p1", "Maria Santos", nickname = "Mar", notes = "Loves choir", profile = Profile.YA)
        assertTrue(MemberDirectory.matchesQuery(p, "mar"))
        assertTrue(MemberDirectory.matchesQuery(p, "CHOIR"))
        assertTrue(MemberDirectory.matchesQuery(p, "Young Adult"))
        assertFalse(MemberDirectory.matchesQuery(p, "zzz"))
        assertTrue(MemberDirectory.matchesQuery(p, "  "))
    }

    @Test
    fun smartFiltersMatchExpectedPeople() {
        val recentJoin = joinedOn(today.minusDays(5))
        val oldJoin = joinedOn(today.minusDays(200))
        val people = listOf(
            person("ft", "First Timer", phone = "0917 000 0001", profile = Profile.FT, guest = true),
            person("ret", "Returning Guest", phone = "0917 000 0002", profile = Profile.VISIT, guest = true),
            person("bday", "Birthday Girl", phone = "0917 000 0003", birthdate = LocalDate.of(1990, 12, 5), createdAt = oldJoin),
            person("nophone", "No Phone", createdAt = oldJoin),
            person("away", "Long Away", phone = "0917 000 0004", createdAt = oldJoin),
            person("new", "New Member", phone = "0917 000 0005", createdAt = recentJoin),
            person("near", "Recently Here", phone = "0917 000 0006", createdAt = oldJoin)
        )
        // Two recorded Sundays: "ret" present at both, "near" present at the latest.
        // "away" has no marks at all (absence is recorded as a missing row, never
        // an ABSENT status), so their last attended is unknown and they are missing.
        val g1 = gathering("g1", today.minusWeeks(4))
        val g2 = gathering("g2", today.minusWeeks(1))
        val att = listOf(
            mark("ret", "g1"), mark("ret", "g2"),
            mark("near", "g1"), mark("near", "g2")
        )
        val ctx = DirectoryContext.build(today, people, MemberMetrics.recordedGatherings(listOf(g1, g2), att))

        assertEquals(listOf("ft"), people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.FIRST_TIMERS, ctx) }.map { it.uuid })
        assertEquals(listOf("ret"), people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.VISITORS, ctx) }.map { it.uuid })
        assertEquals(listOf("ret"), people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.RETURNING_GUESTS, ctx) }.map { it.uuid })
        assertEquals(listOf("bday"), people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.BIRTHDAYS_THIS_MONTH, ctx) }.map { it.uuid })

        val noPhone = people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.NO_PHONE, ctx) }.map { it.uuid }
        assertTrue(noPhone.contains("nophone") && !noPhone.contains("near"))

        // "away" (old member, missed 3+ weeks) and "near" (last attended 1 week ago) differ.
        val notIn3 = people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.NOT_IN_3_WEEKS, ctx) }.map { it.uuid }
        assertTrue(notIn3.contains("away"))
        assertFalse(notIn3.contains("near"))
        assertFalse(notIn3.contains("new"))
        assertFalse(notIn3.contains("ret"))

        assertEquals(listOf("new"), people.filter { MemberDirectory.matchesSmart(it, MemberSmartFilter.RECENTLY_ADDED, ctx) }.map { it.uuid })
        assertEquals(1, MemberDirectory.countFor(people, MemberSmartFilter.NO_PHONE, ctx))
    }

    @Test
    fun sortOrdersFollowTheirRules() {
        val people = listOf(
            person("b", "bea", birthdate = LocalDate.of(1990, 1, 1)),
            person("a", "Abel", birthdate = LocalDate.of(1980, 1, 1)),
            person("c", "Cara")
        )
        val g1 = gathering("g1", today.minusWeeks(1))
        val g2 = gathering("g2", today.minusWeeks(2))
        val att = listOf(mark("c", "g1"), mark("b", "g2"))
        val ctx = DirectoryContext.build(today, people, MemberMetrics.recordedGatherings(listOf(g1, g2), att))

        assertEquals(listOf("a", "b", "c"), MemberDirectory.sortPeople(people, MemberSort.NAME, ctx).map { it.uuid })
        // Oldest first, unknown age last.
        assertEquals(listOf("a", "b", "c"), MemberDirectory.sortPeople(people, MemberSort.AGE, ctx).map { it.uuid })
        assertEquals(listOf("c", "b", "a"), MemberDirectory.sortPeople(people, MemberSort.RECENTLY_ATTENDED, ctx).map { it.uuid })
        // Never attended looks "absent the longest", then the oldest last-attended.
        assertEquals(listOf("a", "b", "c"), MemberDirectory.sortPeople(people, MemberSort.LONGEST_ABSENT, ctx).map { it.uuid })
    }

    @Test
    fun trashListsOnlySoftDeletedNonMergedNewestFirst() {
        val people = listOf(
            person("active", "Active"),
            person("old", "Old", deletedAt = 1_000L),
            person("new", "New", deletedAt = 5_000L),
            person("merged", "Merged", deletedAt = 9_000L, mergedIntoUuid = "active")
        )
        assertEquals(listOf("new", "old"), MemberDirectory.trashed(people).map { it.uuid })
    }

    // ------------------------------------------------ MergeModel

    @Test
    fun duplicateNamesIgnoreAccentsSpacingAndSuffixes() {
        assertEquals(MergeModel.normalizeName("maría santos"), MergeModel.normalizeName("Maria  Santos, Jr."))
        assertEquals("maria santos", MergeModel.normalizeName("  Maria   Santos  Sr. "))
        assertEquals("jr santos", MergeModel.normalizeName("Jr Santos"))
        assertTrue(MergeModel.looksLikeDuplicate(person("a", "Maria Santos"), person("b", "maria santos jr")))
        assertTrue(MergeModel.looksLikeDuplicate(person("a", "One", phone = "+63 917 123 4567"), person("b", "Two", phone = "0917 123 4567")))
        assertFalse(MergeModel.looksLikeDuplicate(person("a", "Maria Santos"), person("a", "Maria Santos")))
        assertFalse(MergeModel.looksLikeDuplicate(person("a", "Maria Santos"), person("c", "Mario Santos")))
    }

    @Test
    fun suggestedChoiceFillsBlanksAndPreviewResolvesEachField() {
        val survivor = person("s", "Maria Santos", phone = "", notes = "", birthdate = null)
        val duplicate = person("d", "Maria S.", phone = "0917 123 4567", notes = "Choir", birthdate = LocalDate.of(1990, 5, 1))

        val suggested = MergeModel.suggestedChoice(survivor, duplicate)
        assertEquals(MergeSource.SURVIVOR, suggested.sourceFor(MergeField.NAME))
        assertEquals(MergeSource.DUPLICATE, suggested.sourceFor(MergeField.PHONE))
        assertEquals(MergeSource.DUPLICATE, suggested.sourceFor(MergeField.BIRTHDATE))
        assertEquals(MergeSource.DUPLICATE, suggested.sourceFor(MergeField.NOTES))

        val preview = MergeModel.preview(survivor, duplicate, suggested)
        assertEquals("Maria Santos", preview.name)
        assertEquals("0917 123 4567", preview.phone)
        assertEquals(LocalDate.of(1990, 5, 1).toEpochDay(), preview.birthdateEpochDay)
        assertEquals("Choir", preview.notes)

        // Picking a blank side never erases existing data.
        val blankPick = MergeChoice.SURVIVOR_WINS.with(MergeField.PHONE, MergeSource.DUPLICATE)
            .let { MergeModel.preview(person("x", "X", phone = "0917 000 0000"), person("y", "Y", phone = ""), it) }
        assertEquals("0917 000 0000", blankPick.phone)
    }

    @Test
    fun mergePersonKeepsMemberStatusNicknameAndEarliestJoinDate() {
        val member = person("s", "Maria Santos", nickname = "Mar", createdAt = 2_000L, profile = Profile.YA)
        val guest = person("d", "Maria S.", nickname = null, phone = "0917 123 4567", guest = true, profile = Profile.FT, createdAt = 1_000L)

        val merged = MergeModel.mergePerson(
            survivor = member,
            duplicate = guest,
            choice = MergeChoice.SURVIVOR_WINS.with(MergeField.PHONE, MergeSource.DUPLICATE)
                .with(MergeField.NAME, MergeSource.DUPLICATE),
            now = 9_000L,
            deviceId = "device-test",
            versionVector = "d:2"
        )
        assertEquals("Maria S.", merged.name)
        assertEquals("Mar", merged.preferredName)
        assertEquals("0917 123 4567", merged.phone)
        assertEquals(PersonStatus.MEMBER.name, merged.status)
        assertEquals(1_000L, merged.createdAt)
        assertEquals(9_000L, merged.updatedAt)
        assertEquals("device-test", merged.updatedByDevice)
        assertEquals("d:2", merged.versionVector)

        // Guest + guest stays a guest.
        val g1 = person("g1", "G One", guest = true, profile = Profile.FT)
        val g2 = person("g2", "G One", guest = true, profile = Profile.VISIT)
        assertEquals(
            PersonStatus.GUEST.name,
            MergeModel.mergePerson(g1, g2, MergeChoice.SURVIVOR_WINS, 1L, "dev", "").status
        )
    }

    @Test
    fun personSnapshotRoundTrips() {
        val original = person(
            "p1", "Maria Santos", phone = "0917 123 4567", nickname = "Mar",
            notes = "Choir\nline 2", profile = Profile.YA, birthdate = LocalDate.of(1990, 5, 1),
            createdAt = 123L
        )
        val restored = MergeModel.personFromJson(JSONObject(MergeModel.personToJson(original).toString()))
        assertEquals(original.copy(updatedAt = restored.updatedAt), restored)
        assertEquals("Mar", restored.preferredName)
        assertEquals(original.notes, restored.notes)
    }

    @Test
    fun mergeAuditRoundTripsAndHonoursUndoWindow() {
        val now = 1_000_000L
        val audit = MergeAudit(
            uuid = "a1",
            survivorUuid = "s",
            duplicateUuid = "d",
            survivorName = "Maria Santos",
            duplicateName = "Maria S.",
            mergedAt = now,
            mergedByDevice = "dev",
            undoneAt = null,
            undoPayload = MergeUndoPayload(
                duplicatePersonJson = "{}",
                survivorPriorJson = "{}",
                movedTokenUuids = listOf("t1"),
                dupAttendanceJson = listOf("{}"),
                survivorPriorAttendanceJson = emptyList(),
                createdAttendanceUuids = listOf("at1"),
                movedTaskUuids = listOf("task1"),
                movedLogUuids = listOf("log1")
            ).toJson().toString()
        )
        val decoded = MergeAudit.listFromJson(MergeAudit.listToJson(listOf(audit)))
        assertEquals(1, decoded.size)
        assertEquals(audit, decoded[0])

        assertTrue(decoded[0].canUndo(now + 60_000L))
        assertTrue(decoded[0].canUndo(now + MergeModel.UNDO_WINDOW_MILLIS))
        assertFalse(decoded[0].canUndo(now + MergeModel.UNDO_WINDOW_MILLIS + 1L))
        assertFalse(decoded[0].copy(undoneAt = now).canUndo(now + 1L))
        assertFalse(decoded[0].copy(undoPayload = null).canUndo(now + 1L))
        // Malformed or missing JSON yields an empty list, never a crash.
        assertEquals(0, MergeAudit.listFromJson("not json").size)
        assertEquals(0, MergeAudit.listFromJson(null).size)
        assertNull(MergeAudit.fromJson(JSONObject("{}")))
    }

    @Test
    fun undoPayloadRoundTrips() {
        val payload = MergeUndoPayload(
            duplicatePersonJson = "{\"uuid\":\"d\"}",
            survivorPriorJson = "{\"uuid\":\"s\"}",
            movedTokenUuids = listOf("t1", "t2"),
            dupAttendanceJson = listOf("{\"uuid\":\"at1\"}"),
            survivorPriorAttendanceJson = listOf("{\"uuid\":\"at2\"}"),
            createdAttendanceUuids = listOf("at3"),
            movedTaskUuids = listOf("task1"),
            movedLogUuids = listOf("log1", "log2")
        )
        assertEquals(payload, MergeUndoPayload.fromJson(payload.toJson().toString()))
        assertNull(MergeUndoPayload.fromJson("broken"))
    }

    // ------------------------------------------------ Membership report text

    @Test
    fun windowRateAndLabelDescribeTheLastGatherings() {
        val g = (1..12).map { i -> gathering("g$i", today.minusWeeks((12 - i).toLong())) }
        val p = person("p", "Maria Santos", createdAt = joinedOn(today.minusYears(1)))
        // Present in the latest 7 of 12, no mark in the first 5 (never marked absent).
        // "q" is present at all 12 so every gathering counts as recorded.
        val att = g.flatMapIndexed { index, gathering ->
            val q = mark("q", gathering.uuid)
            if (index >= 5) listOf(q, mark("p", gathering.uuid)) else listOf(q)
        }
        val summary = MemberMetrics.forPerson(p, MemberMetrics.recordedGatherings(g, att))
        assertEquals(7, summary.last12.attended)
        assertEquals(12, summary.last12.possible)
        assertEquals(58, summary.last12.ratePercent)
        assertEquals(7, summary.last8.attended)
        assertEquals(8, summary.last8.possible)
        assertEquals(88, summary.last8.ratePercent)
        assertEquals("last 8: 7 of 8 (88%)", MemberMetrics.windowLabel(summary.last8))
    }

    @Test
    fun shareTextSummarisesMemberAndGuestReports() {
        val g = (1..3).map { i -> gathering("g$i", today.minusWeeks((3 - i).toLong())) }
        val member = person("p", "Maria Santos", nickname = "Mar", createdAt = joinedOn(today.minusYears(1)))
        // p has no mark on g1 (absent); q is present there so it is recorded.
        val att = listOf(
            mark("q", "g1"),
            mark("p", "g2"),
            mark("p", "g3")
        )
        val summary = MemberMetrics.forPerson(member, MemberMetrics.recordedGatherings(g, att))
        val text = MemberMetrics.shareText(member, summary, today)
        assertTrue(text.contains("Maria Santos (Mar)"))
        assertTrue(text.contains("Attendance: 2 of 3 recorded gatherings (67%)"))
        assertTrue(text.contains("Last 8: 2 of 3 (67%)"))
        assertTrue(text.contains("Current streak: 2 in a row"))
        assertTrue(text.contains("Longest streak: 2"))
        assertTrue(text.contains("Last attended: "))
        assertTrue(text.contains("As of "))
        assertFalse(text.contains("null"))

        val guest = person("g", "Guest One", guest = true, profile = Profile.FT)
        val gatt = listOf(mark("q", "g1"), mark("q", "g2"), mark("q", "g3"), mark("g", "g1"), mark("g", "g2"))
        val gsummary = MemberMetrics.forPerson(guest, MemberMetrics.recordedGatherings(g, gatt))
        val gtext = MemberMetrics.shareText(guest, gsummary, today)
        assertTrue(gtext.contains("Guest - 2 visits (Returning guest)"))
        assertTrue(gtext.contains("Guest One"))
        assertNotNull(MemberMetrics.windowLabel(gsummary.last8))
        assertNull(gsummary.ratePercent?.let { null })
    }
}
