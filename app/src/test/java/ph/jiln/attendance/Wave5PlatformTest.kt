package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AppLanguage
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BirthdayLine
import ph.jiln.attendance.data.DemoData
import ph.jiln.attendance.data.DiagnosticInfo
import ph.jiln.attendance.data.Diagnostics
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.Localization
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.NotificationPlanner
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.WhatsNew
import ph.jiln.attendance.data.WidgetModel
import java.io.ByteArrayInputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipInputStream

/**
 * Wave 5 (5.2): the pure logic behind the home-screen widget, the opt-in
 * on-device reminders (Q1), the English-only language seam (Q3), the DEMO
 * sample data, the redacted diagnostics ZIP and the one-time "What's new".
 */
class Wave5PlatformTest {

    private val sunday = LocalDate.of(2026, 12, 27) // a Sunday
    private val now = 1_800_000_000_000L

    private fun member(uuid: String, name: String) = Person(
        uuid = uuid, name = name,
        profile = Profile.M.code,
        status = PersonStatus.MEMBER.name,
        createdAt = 1L, updatedAt = 2L
    )

    private fun guest(uuid: String, name: String) = Person(
        uuid = uuid, name = name,
        profile = Profile.FT.code,
        status = PersonStatus.GUEST.name,
        createdAt = 1L, updatedAt = 2L
    )

    private fun gathering(uuid: String, date: LocalDate, title: String = "Sunday Service") = Gathering(
        uuid = uuid,
        typeUuid = SyncIds.sundayServiceTypeUuid,
        locationUuid = SyncIds.mainChurchUuid,
        dateEpochDay = date.toEpochDay(),
        title = title,
        createdAt = 1L, updatedAt = 2L
    )

    private fun mark(uuid: String, personUuid: String, gatheringUuid: String) = AttendanceRecord(
        uuid = uuid, personUuid = personUuid, gatheringUuid = gatheringUuid,
        createdAt = 1L, updatedAt = 2L
    )

    // ---------- widget ----------

    @Test
    fun `widget snapshot counts members present and leaves guests out of the total`() {
        val people = listOf(
            member("p1", "Juan"), member("p2", "Maria"), member("p3", "Ana"),
            guest("g1", "Visitor")
        )
        val g = gathering("g1", sunday)
        val marks = listOf(
            mark("m1", "p1", "g1"), mark("m2", "p2", "g1"), mark("m3", "g1", "g1")
        )
        val snap = WidgetModel.build(sunday, DayOfWeek.SUNDAY, people, listOf(g), marks)

        assertEquals("This Sunday", snap.heading)
        assertEquals("Sunday Service", snap.serviceTitle)
        assertEquals(2, snap.present)
        assertEquals(3, snap.total)
        assertEquals(66, snap.ratePercent)
        assertTrue(snap.recorded)
        assertEquals("2 of 3 present", snap.countLabel)
    }

    @Test
    fun `widget says not recorded yet before attendance is taken and no members yet when empty`() {
        val people = listOf(member("p1", "Juan"), member("p2", "Maria"))
        val snap = WidgetModel.build(sunday, DayOfWeek.SUNDAY, people, emptyList(), emptyList())
        assertFalse(snap.recorded)
        assertEquals("Not recorded yet", snap.countLabel)
        assertEquals(0, snap.ratePercent)
        assertTrue(snap.nextLabel.startsWith("Next: "))

        val empty = WidgetModel.build(sunday, DayOfWeek.SUNDAY, emptyList(), emptyList(), emptyList())
        assertEquals("No members yet", empty.countLabel)
        assertTrue(empty.serviceTitle.isNotBlank())
    }

    @Test
    fun `widget heading follows the weekly service day`() {
        assertEquals("This Sunday", WidgetModel.headingFor(DayOfWeek.SUNDAY))
        assertEquals("This Wednesday", WidgetModel.headingFor(DayOfWeek.WEDNESDAY))
        assertEquals("This Saturday", WidgetModel.headingFor(DayOfWeek.SATURDAY))
        val snap = WidgetModel.build(LocalDate.of(2026, 12, 29), DayOfWeek.WEDNESDAY, emptyList(), emptyList(), emptyList())
        assertEquals("This Wednesday", snap.heading)
    }

    @Test
    fun `widget snapshot survives its local JSON round trip`() {
        val people = listOf(member("p1", "Juan").copy(birthdateEpochDay = LocalDate.of(1990, 12, 27).toEpochDay()))
        val snap = WidgetModel.build(sunday, DayOfWeek.SUNDAY, people, emptyList(), emptyList())
        val restored = WidgetModel.fromJson(WidgetModel.toJson(snap))
        assertNotNull(restored)
        assertEquals(snap, restored)
        assertEquals(listOf("Juan"), WidgetModel.birthdaysOn(people, sunday))
        assertEquals(listOf(BirthdayLine(12, 27, "Juan")), WidgetModel.birthdayLines(people))
        assertEquals(null, WidgetModel.fromJson(null))
        assertEquals(null, WidgetModel.fromJson("not json"))
    }

    // ---------- opt-in on-device reminders (Q1) ----------

    @Test
    fun `every reminder is off by default`() {
        assertFalse(NotificationPlanner.anyEnabled(AppSettings()))
        assertFalse(NotificationPlanner.anyEnabled(AppSettings(demoActive = true)))
        assertTrue(NotificationPlanner.anyEnabled(AppSettings(notifyServiceReminder = true)))
        assertTrue(NotificationPlanner.anyEnabled(AppSettings(notifyPacketReminder = true)))
        assertTrue(NotificationPlanner.anyEnabled(AppSettings(notifyBirthdays = true)))
        assertTrue(NotificationPlanner.anyEnabled(AppSettings(notifyBackupOverdue = true)))
    }

    @Test
    fun `reminder plan only fires for what was turned on`() {
        val off = NotificationPlanner.plan(
            today = sunday, weeklyServiceDay = DayOfWeek.SUNDAY,
            notifyService = false, notifyBirthdays = false,
            notifyBackupOverdue = false, notifyPacket = false,
            hasBackupFolder = true, lastBackupAt = 0L,
            birthdays = listOf(BirthdayLine(12, 27, "Juan"))
        )
        assertTrue(off.isEmpty)

        val on = NotificationPlanner.plan(
            today = sunday, weeklyServiceDay = DayOfWeek.SUNDAY,
            notifyService = true, notifyBirthdays = true,
            notifyBackupOverdue = true, notifyPacket = true,
            hasBackupFolder = true, lastBackupAt = 0L,
            birthdays = listOf(BirthdayLine(12, 27, "Juan"), BirthdayLine(1, 1, "Ana"))
        )
        assertTrue(on.serviceToday)
        assertEquals(listOf("Juan"), on.birthdays)
        assertTrue(on.backupOverdue)
        assertFalse(on.packetDay)
        assertFalse(on.isEmpty)

        val monday = sunday.plusDays(1)
        val packet = NotificationPlanner.plan(
            today = monday, weeklyServiceDay = DayOfWeek.SUNDAY,
            notifyService = true, notifyBirthdays = true,
            notifyBackupOverdue = true, notifyPacket = true,
            hasBackupFolder = false, lastBackupAt = 0L, birthdays = emptyList()
        )
        assertFalse(packet.serviceToday)
        assertTrue(packet.packetDay)
        assertFalse(packet.backupOverdue) // no backup folder chosen, nothing to nag about
    }

    @Test
    fun `backup overdue waits seven days after the last backup`() {
        val zone = ZoneId.systemDefault()
        fun millis(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()
        assertTrue(NotificationPlanner.backupOverdue(sunday, 0L))
        assertFalse(NotificationPlanner.backupOverdue(sunday, millis(sunday.minusDays(7))))
        assertFalse(NotificationPlanner.backupOverdue(sunday, millis(sunday.minusDays(6))))
        assertTrue(NotificationPlanner.backupOverdue(sunday, millis(sunday.minusDays(8))))
    }

    @Test
    fun `daily reminder trigger is today until the chosen time has passed`() {
        val morning = LocalDateTime.of(2026, 12, 27, 7, 30)
        assertEquals(
            LocalDateTime.of(2026, 12, 27, 8, 0),
            NotificationPlanner.nextTrigger(morning, NotificationPlanner.DEFAULT_TIME_MINUTES)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 28, 8, 0),
            NotificationPlanner.nextTrigger(LocalDateTime.of(2026, 12, 27, 8, 0), NotificationPlanner.DEFAULT_TIME_MINUTES)
        )
        // An out-of-range time clamps to 23:59, so at 23:59 it moves to tomorrow.
        assertEquals(
            LocalDateTime.of(2026, 12, 28, 23, 59),
            NotificationPlanner.nextTrigger(LocalDateTime.of(2026, 12, 27, 23, 59), 24 * 60)
        )
    }

    @Test
    fun `reminder time labels read like a clock`() {
        assertEquals("12:00 AM", NotificationPlanner.timeLabel(0))
        assertEquals("8:00 AM", NotificationPlanner.timeLabel(8 * 60))
        assertEquals("12:00 PM", NotificationPlanner.timeLabel(12 * 60))
        assertEquals("8:05 PM", NotificationPlanner.timeLabel(20 * 60 + 5))
        assertEquals("11:59 PM", NotificationPlanner.timeLabel(24 * 60 + 99))
    }

    // ---------- English-only language seam (Q3) ----------

    @Test
    fun `english is the only language offered today and stored tags still resolve`() {
        assertEquals(listOf(AppLanguage.ENGLISH), AppLanguage.available())
        assertFalse(Localization.hasChoice())
        assertEquals(AppLanguage.ENGLISH, AppLanguage.DEFAULT)
        assertEquals("en", Localization.localeTag(AppLanguage.ENGLISH))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("xx"))
        assertEquals(AppLanguage.FILIPINO, AppLanguage.fromTag("fil"))
    }

    @Test
    fun `what's new shows once per version code`() {
        assertTrue(WhatsNew.shouldShow(0))
        assertTrue(WhatsNew.shouldShow(WhatsNew.VERSION_CODE - 1))
        assertFalse(WhatsNew.shouldShow(WhatsNew.VERSION_CODE))
        assertFalse(WhatsNew.shouldShow(WhatsNew.VERSION_CODE + 1))
        assertTrue(WhatsNew.ITEMS.isNotEmpty())
        assertEquals(WhatsNew.ITEMS, WhatsNew.forVersion(0))
    }

    // ---------- sample data (DEMO) ----------

    @Test
    fun `demo records are tagged so removal never touches real records`() {
        val demoPerson = Person(uuid = "d1", name = "Demo Member", notes = DemoData.NOTE_TAG)
        val realPerson = Person(uuid = "r1", name = "Juan Dela Cruz", notes = "Choir")
        assertTrue(DemoData.isDemoPerson(demoPerson))
        assertFalse(DemoData.isDemoPerson(realPerson))

        assertTrue(DemoData.isDemoGathering(gathering("dg", sunday, DemoData.TITLE_PREFIX + "Sunday Service")))
        assertFalse(DemoData.isDemoGathering(gathering("rg", sunday, "Sunday Service")))

        assertTrue(DemoData.isDemoLocation(Location(uuid = "l1", name = DemoData.LOCATION_NAME)))
        assertFalse(DemoData.isDemoLocation(Location(uuid = "l2", name = "JILN Topas Sogod")))

        assertTrue(DemoData.MEMBERS.isNotEmpty())
        assertTrue(DemoData.MEMBERS.any { it.profileCode == Profile.FT.code })
        assertTrue(DemoData.PAST_SERVICES in 1..6)
        assertTrue(DemoData.LOCATION_NAME.startsWith("DEMO"))
    }

    // ---------- redacted diagnostics ----------

    @Test
    fun `diagnostics redact phones and emails from free text`() {
        assertEquals("contact [email]", Diagnostics.redact("contact juan@example.com"))
        assertTrue(Diagnostics.redact("call 09171234567 now").contains("[number]"))
        assertFalse(Diagnostics.redact("call 09171234567 now").contains("09171234567"))
        assertTrue(Diagnostics.redact("token 12345").contains("[digits]"))
        assertTrue(Diagnostics.redact("x".repeat(400)).length <= 240)

        // Names are masked; the first word (e.g. "Failed") stays readable.
        val named = Diagnostics.redact("Failed to load Juan Dela Cruz")
        assertTrue(named.startsWith("Failed to load"))
        assertFalse(named.contains("Juan"))
        assertFalse(named.contains("Cruz"))
    }

    @Test
    fun `diagnostics report has counts only and the zip holds two text entries`() {
        val info = DiagnosticInfo(
            appVersion = "5.2.0", versionCode = 17,
            deviceModel = "Pixel 8", androidSdk = 34, androidRelease = "14",
            locationCount = 1, memberCount = 120, activeMemberCount = 100,
            archivedMemberCount = 20, gatheringCount = 52, attendanceRecordCount = 5000,
            hasBackupFolder = true, backupFolderName = "Church folder",
            lastBackupFileName = "backup.jiln-backup", lastBackupAt = now,
            appLockEnabled = true,
            recentErrors = listOf("Failed to load Juan Dela Cruz 09171234567")
        )
        val text = Diagnostics.reportText(info, now)
        assertTrue(text.contains("App version: 5.2.0 (17)"))
        assertTrue(text.contains("Members: 120 (active 100, archived 20)"))
        assertTrue(text.contains("Attendance records: 5000"))
        assertFalse(text.contains("Juan Dela Cruz"))
        assertFalse(text.contains("09171234567"))
        assertTrue(text.contains("[number]"))
        assertTrue(Diagnostics.fileName(now).startsWith("jiln-diagnostics-"))
        assertTrue(Diagnostics.fileName(now).endsWith(".zip"))

        val names = ZipInputStream(ByteArrayInputStream(Diagnostics.zipBytes(info, now))).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertEquals(listOf("report.txt", "README.txt"), names)
    }
}
