package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BackupJson
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.CareQueueModel
import ph.jiln.attendance.data.CareTaskEngine
import ph.jiln.attendance.data.ContactLog
import ph.jiln.attendance.data.ContactMethod
import ph.jiln.attendance.data.FollowUpKind
import ph.jiln.attendance.data.FollowUpStatus
import ph.jiln.attendance.data.FollowUpTask
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate

/**
 * Care Queue durability (schema v6): the pure task engine, the card join and
 * the backup round-trip for follow-up tasks and the contact log.
 */
class CareTasksTest {

    private val loc = SyncIds.mainChurchUuid

    private fun member(
        uuid: String,
        name: String,
        guest: Boolean = false,
        profile: Profile = Profile.YA,
        birthdate: LocalDate? = null
    ) = Person(
        uuid = uuid, name = name, phone = "",
        birthdateEpochDay = birthdate?.toEpochDay(),
        profile = profile.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = loc, createdAt = 0L, updatedAt = 0L
    )

    private fun gathering(uuid: String, date: LocalDate) = Gathering(
        uuid = uuid, typeUuid = SyncIds.sundayServiceTypeUuid, locationUuid = loc,
        dateEpochDay = date.toEpochDay(), title = "Sunday Service",
        createdAt = 0L, updatedAt = 0L
    )

    private fun mark(person: String, gatheringUuid: String) = AttendanceRecord(
        uuid = SyncIds.attendanceUuid(person, gatheringUuid),
        personUuid = person, gatheringUuid = gatheringUuid, createdAt = 0L, updatedAt = 0L
    )

    /** Five Sundays; Ana attended the first two and missed the last three. */
    private fun absentScenario(): Triple<LocalDate, List<Gathering>, List<AttendanceRecord>> {
        val d = (1..5).map { LocalDate.of(2026, 3, 1).plusWeeks((it - 1).toLong()) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val attendance = listOf(
            mark("ana", "g0"), mark("ana", "g1"),
            mark("bob", "g2"), mark("bob", "g3"), mark("bob", "g4")
        )
        return Triple(d.last(), gatherings, attendance)
    }

    // ------------------------------------------------------------ task engine

    @Test
    fun planCreatesOneDeterministicTaskPerCareItem() {
        val (today, gatherings, attendance) = absentScenario()
        val people = listOf(member("ana", "Ana Reyes"), member("bob", "Bob Tan"))
        val plan = CareTaskEngine.plan(today, people, gatherings, attendance, existing = emptyList(), now = 100L)

        val task = plan.create.single()
        assertEquals("ana", task.personUuid)
        assertEquals(FollowUpKind.ABSENT.name, task.kind)
        assertEquals(FollowUpStatus.OPEN.name, task.status)
        assertEquals(today.toEpochDay(), task.dueEpochDay)
        assertTrue(task.auto)
        assertTrue(task.note.contains("Missed 3"))
        assertTrue(plan.resolve.isEmpty())

        // Same inputs -> same id, so two phones produce one shared row.
        val again = CareTaskEngine.plan(today, people, gatherings, attendance, existing = emptyList())
        assertEquals(task.uuid, again.create.single().uuid)
        assertEquals(SyncIds.followUpTaskUuid("ABSENT", "ana", LocalDate.of(2026, 3, 8).toEpochDay()), task.uuid)
    }

    @Test
    fun planIsIdempotentOnceTasksExist() {
        val (today, gatherings, attendance) = absentScenario()
        val people = listOf(member("ana", "Ana Reyes"), member("bob", "Bob Tan"))
        val first = CareTaskEngine.plan(today, people, gatherings, attendance)

        val second = CareTaskEngine.plan(today, people, gatherings, attendance, existing = first.create)
        assertTrue(second.create.isEmpty())
        assertTrue(second.resolve.isEmpty())
    }

    @Test
    fun memberWhoAttendsAgainHasTaskClosedAutomatically() {
        val (today, gatherings, attendance) = absentScenario()
        val people = listOf(member("ana", "Ana Reyes"), member("bob", "Bob Tan"))
        val task = CareTaskEngine.plan(today, people, gatherings, attendance).create.single()

        // Ana comes back on the next Sunday: g5 recorded, and she is present.
        val nextSunday = today.plusWeeks(1)
        val withReturn = attendance + mark("ana", "g5") + mark("bob", "g5")
        val nextGatherings = gatherings + gathering("g5", nextSunday)
        val plan = CareTaskEngine.plan(nextSunday, people, nextGatherings, withReturn, existing = listOf(task))

        assertTrue(plan.create.isEmpty())
        val closed = plan.resolve.single()
        assertEquals(task.uuid, closed.uuid)
        assertEquals(FollowUpStatus.DONE.name, closed.status)
        assertEquals(CareTaskEngine.autoOutcome(FollowUpKind.ABSENT), closed.outcome)
    }

    @Test
    fun handMadeTasksAndMilestonesAreNeverAutoClosed() {
        val (today, gatherings, attendance) = absentScenario()
        val people = listOf(member("ana", "Ana Reyes"), member("bob", "Bob Tan"))
        val custom = FollowUpTask(
            uuid = SyncIds.newTaskUuid(), personUuid = "bob", kind = FollowUpKind.CUSTOM.name,
            status = FollowUpStatus.OPEN.name, note = "Bring a meal", auto = false
        )
        val milestone = FollowUpTask(
            uuid = SyncIds.newTaskUuid(), personUuid = "bob", kind = FollowUpKind.MILESTONE.name,
            status = FollowUpStatus.OPEN.name, note = "Baptism anniversary"
        )
        val plan = CareTaskEngine.plan(today, people, gatherings, attendance, existing = listOf(custom, milestone))
        assertEquals(1, plan.create.size)
        assertTrue(plan.resolve.isEmpty())
    }

    @Test
    fun birthdayTaskAnchorsOnTheComingDateAndRenewsNextYear() {
        val today = LocalDate.of(2026, 12, 30)
        val ana = member("ana", "Ana Reyes", birthdate = LocalDate.of(1990, 1, 1))
        val plan = CareTaskEngine.plan(today, listOf(ana), emptyList(), emptyList())
        val task = plan.create.single()
        assertEquals(FollowUpKind.BIRTHDAY.name, task.kind)
        // Anchored on 1 Jan 2027, due that day.
        assertEquals(LocalDate.of(2027, 1, 1).toEpochDay(), task.dueEpochDay)

        // After the birthday passes, the task closes by itself.
        val after = LocalDate.of(2027, 1, 3)
        val resolved = CareTaskEngine.plan(after, listOf(ana), emptyList(), emptyList(), existing = listOf(task))
        assertEquals(FollowUpStatus.DONE.name, resolved.resolve.single().status)
        assertTrue(resolved.create.isEmpty())

        // Next year's window opens a fresh task with a different id.
        val nextYear = LocalDate.of(2027, 12, 29)
        val renewed = CareTaskEngine.plan(
            nextYear, listOf(ana), emptyList(), emptyList(), existing = listOf(task)
        )
        val fresh = renewed.create.single()
        assertEquals(LocalDate.of(2028, 1, 1).toEpochDay(), fresh.dueEpochDay)
        assertNotEquals(task.uuid, fresh.uuid)
    }

    @Test
    fun guestWelcomeClosesWhenPromotedToMember() {
        val g0 = LocalDate.of(2026, 4, 19)
        val gatherings = listOf(gathering("g0", g0))
        val guest = member("g1", "Guest New", guest = true, profile = Profile.FT)
        val attendance = listOf(mark("g1", "g0"))
        val plan = CareTaskEngine.plan(g0.plusDays(1), listOf(guest), gatherings, attendance)
        val task = plan.create.single()
        assertEquals(FollowUpKind.FIRST_TIMER.name, task.kind)

        // The guest is promoted to member: the guest welcome no longer applies.
        val promoted = guest.copy(status = PersonStatus.MEMBER.name, profile = Profile.YA.code)
        val after = CareTaskEngine.plan(
            g0.plusDays(2), listOf(promoted), gatherings, attendance, existing = listOf(task)
        )
        assertEquals(FollowUpStatus.DONE.name, after.resolve.single().status)
    }

    @Test
    fun titlesAndPrioritiesCoverEveryKind() {
        for (kind in FollowUpKind.entries) {
            assertTrue(CareTaskEngine.title(kind, "Ana").contains("Ana"))
            assertTrue(CareTaskEngine.autoOutcome(kind).isNotBlank())
            assertTrue(CareTaskEngine.priority(kind) in 0..10)
        }
        assertTrue(CareTaskEngine.priority(FollowUpKind.ABSENT) < CareTaskEngine.priority(FollowUpKind.BIRTHDAY))
    }

    // ------------------------------------------------------------ card join

    @Test
    fun cardsJoinRulesWithTasksAndContacts() {
        val (today, gatherings, attendance) = absentScenario()
        val people = listOf(member("ana", "Ana Reyes"), member("bob", "Bob Tan"))
        val task = CareTaskEngine.plan(today, people, gatherings, attendance).create.single()
        val log = ContactLog(
            uuid = "c1", personUuid = "ana", taskUuid = task.uuid,
            at = today.toEpochDay() * 86_400_000L, method = ContactMethod.CALL.name,
            summary = "Prayed together", nextStep = "Visit"
        )

        val openCards = CareQueueModel.build(today, people, gatherings, attendance, tasks = listOf(task))
        val card = openCards.single()
        assertEquals(task.uuid, card.taskUuid)
        assertEquals(FollowUpStatus.OPEN, card.status)
        assertEquals("ABSENT", card.kindLabel)
        assertEquals("Check in on Ana Reyes", card.title)

        // Snoozing moves the card to the snoozed bucket.
        val snoozed = task.copy(status = FollowUpStatus.SNOOZED.name)
        val snoozedCard = CareQueueModel.build(today, people, gatherings, attendance, tasks = listOf(snoozed)).single()
        assertEquals(FollowUpStatus.SNOOZED, snoozedCard.status)

        // Closing with a logged contact shows the outcome and the contact line.
        val done = task.copy(status = FollowUpStatus.DONE.name, outcome = "Called — Prayed together")
        val doneCard = CareQueueModel.build(
            today, people, gatherings, attendance, tasks = listOf(done), contacts = listOf(log)
        ).single()
        assertEquals(FollowUpStatus.DONE, doneCard.status)
        assertEquals("Called — Prayed together", doneCard.outcome)
        assertNotNull(doneCard.latestContact)
        assertTrue(doneCard.latestContactLabel!!.startsWith("Call · "))
        assertTrue(doneCard.latestContactLabel!!.contains("Prayed together"))
        assertEquals("Prayed together", doneCard.latestContact!!.summary)
    }

    @Test
    fun closedTaskWithoutLiveItemStillShowsInDoneBucket() {
        val today = LocalDate.of(2026, 6, 1)
        val people = listOf(member("ana", "Ana Reyes"))
        val closed = FollowUpTask(
            uuid = SyncIds.followUpTaskUuid("ABSENT", "ana", LocalDate.of(2026, 4, 1).toEpochDay()),
            personUuid = "ana", kind = FollowUpKind.ABSENT.name,
            status = FollowUpStatus.DONE.name, outcome = "Attended again — closed automatically",
            note = "Missed 3 recorded Sundays in a row."
        )
        val card = CareQueueModel.build(today, people, emptyList(), emptyList(), tasks = listOf(closed)).single()
        assertEquals(FollowUpStatus.DONE, card.status)
        assertEquals("Attended again — closed automatically", card.outcome)
        assertEquals("Check in on Ana Reyes", card.title)
    }

    @Test
    fun customTaskWithoutRuleItemShowsAsOpenFollowUp() {
        val today = LocalDate.of(2026, 6, 1)
        val people = listOf(member("bob", "Bob Tan"))
        val custom = FollowUpTask(
            uuid = "t-custom", personUuid = "bob", kind = FollowUpKind.CUSTOM.name,
            status = FollowUpStatus.OPEN.name, note = "Bring a meal", auto = false
        )
        val card = CareQueueModel.build(today, people, emptyList(), emptyList(), tasks = listOf(custom)).single()
        assertEquals(FollowUpStatus.OPEN, card.status)
        assertEquals("Follow up with Bob Tan", card.title)
        assertEquals("Bring a meal", card.detail)
        assertEquals("FOLLOW-UP", card.kindLabel)
    }

    @Test
    fun deletedPeopleAndDeletedTasksAreLeftOut() {
        val today = LocalDate.of(2026, 6, 1)
        val gone = member("x", "Gone Person").copy(deletedAt = 1L)
        val task = FollowUpTask(
            uuid = "t1", personUuid = "x", kind = FollowUpKind.CUSTOM.name,
            status = FollowUpStatus.OPEN.name, note = "Old", auto = false
        )
        assertTrue(CareQueueModel.build(today, listOf(gone), emptyList(), emptyList(), tasks = listOf(task)).isEmpty())
        assertTrue(
            CareQueueModel.build(
                today, listOf(member("bob", "Bob")), emptyList(), emptyList(),
                tasks = listOf(task.copy(personUuid = "bob", deletedAt = 1L))
            ).isEmpty()
        )
    }

    // ------------------------------------------------------------ backups

    @Test
    fun backupRoundTripsFollowUpTasksAndContactLogs() {
        val task = FollowUpTask(
            uuid = "t-1", personUuid = "p-1", kind = FollowUpKind.ABSENT.name,
            status = FollowUpStatus.DONE.name, dueEpochDay = 20_000L, assignedTo = "Elder Rey",
            note = "Missed 3 recorded Sundays in a row.", outcome = "Called — check back Sunday",
            auto = true, createdAt = 100L, updatedAt = 200L, updatedByDevice = "dev-a",
            versionVector = "dev-a:3"
        )
        val log = ContactLog(
            uuid = "c-1", personUuid = "p-1", taskUuid = "t-1", at = 150L,
            method = ContactMethod.CALL.name, summary = "Check back Sunday", nextStep = "Visit",
            createdAt = 150L, updatedAt = 150L, updatedByDevice = "dev-a",
            versionVector = "dev-a:1"
        )
        val payload = BackupPayload(
            version = 2,
            locations = listOf(Location.mainChurch(0L)),
            gatheringTypes = emptyList(),
            people = emptyList(),
            qrTokens = emptyList(),
            gatherings = emptyList(),
            attendance = emptyList(),
            followUpTasks = listOf(task),
            contactLogs = listOf(log)
        )
        val parsed = BackupJson.parse(BackupJson.build(payload))
        val restoredTask = parsed.followUpTasks.single()
        assertEquals(task.uuid, restoredTask.uuid)
        assertEquals(task.personUuid, restoredTask.personUuid)
        assertEquals(FollowUpKind.ABSENT, restoredTask.kindEnum)
        assertEquals(FollowUpStatus.DONE, restoredTask.statusEnum)
        assertEquals(20_000L, restoredTask.dueEpochDay)
        assertEquals("Elder Rey", restoredTask.assignedTo)
        assertEquals("Missed 3 recorded Sundays in a row.", restoredTask.note)
        assertEquals("Called — check back Sunday", restoredTask.outcome)
        assertTrue(restoredTask.auto)
        assertEquals(100L, restoredTask.createdAt)
        assertEquals(200L, restoredTask.updatedAt)
        assertEquals("dev-a", restoredTask.updatedByDevice)
        assertEquals(mapOf("dev-a" to 3L), restoredTask.versionMap)
        assertNull(restoredTask.deletedAt)

        val restoredLog = parsed.contactLogs.single()
        assertEquals("c-1", restoredLog.uuid)
        assertEquals("t-1", restoredLog.taskUuid)
        assertEquals(150L, restoredLog.at)
        assertEquals(ContactMethod.CALL, restoredLog.methodEnum)
        assertEquals("Check back Sunday", restoredLog.summary)
        assertEquals("Visit", restoredLog.nextStep)
        assertEquals(mapOf("dev-a" to 1L), restoredLog.versionMap)
    }

    @Test
    fun olderBackupWithoutCareSectionsParsesToEmptyLists() {
        val legacy = """
            {
              "app": "JILNAttendance",
              "version": 1,
              "exportedAt": 1700000000000,
              "locations": [{"uuid":"l1","name":"Main Church","isMainChurch":true,"sortOrder":0,"createdAt":1,"updatedAt":1}],
              "members": [],
              "attendance": []
            }
        """.trimIndent()
        val parsed = BackupJson.parse(legacy)
        assertTrue(parsed.followUpTasks.isEmpty())
        assertTrue(parsed.contactLogs.isEmpty())
    }

    @Test
    fun contactOutcomeReadsNaturally() {
        assertEquals("Called", AppRepository.contactOutcome(ContactMethod.CALL, "  "))
        assertEquals("Texted — see you Sunday", AppRepository.contactOutcome(ContactMethod.TEXT, "see you Sunday"))
        assertEquals("Visited — brought a meal", AppRepository.contactOutcome(ContactMethod.VISIT, "brought a meal"))
        assertEquals("Contacted — met at market", AppRepository.contactOutcome(ContactMethod.OTHER, "met at market"))
    }

    @Test
    fun taskUuidIsStableAndDistinctPerAnchor() {
        val a = SyncIds.followUpTaskUuid("ABSENT", "ana", 100L)
        assertEquals(a, SyncIds.followUpTaskUuid("ABSENT", "ana", 100L))
        assertNotEquals(a, SyncIds.followUpTaskUuid("ABSENT", "ana", 101L))
        assertNotEquals(a, SyncIds.followUpTaskUuid("BIRTHDAY", "ana", 100L))
        // A fresh hand-made id is a valid, non-blank UUID and differs each time.
        val custom = SyncIds.newTaskUuid()
        assertFalse(custom.isBlank())
        assertNotEquals(custom, SyncIds.newTaskUuid())
    }
}
