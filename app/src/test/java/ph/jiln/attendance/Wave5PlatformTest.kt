package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AppLanguage
import ph.jiln.attendance.data.DemoData
import ph.jiln.attendance.data.DiagnosticInfo
import ph.jiln.attendance.data.Diagnostics
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.Localization
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.WhatsNew
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

/**
 * Wave 5 (5.2): the pure logic behind the English-only language seam (Q3),
 * the DEMO sample data and the redacted diagnostics ZIP.
 */
class Wave5PlatformTest {

    private val sunday = LocalDate.of(2026, 12, 27) // a Sunday
    private val now = 1_800_000_000_000L

    private fun gathering(uuid: String, date: LocalDate, title: String = "Sunday Service") = Gathering(
        uuid = uuid,
        typeUuid = SyncIds.sundayServiceTypeUuid,
        locationUuid = SyncIds.mainChurchUuid,
        dateEpochDay = date.toEpochDay(),
        title = title,
        createdAt = 1L, updatedAt = 2L
    )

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
        assertTrue(DemoData.MEMBERS.any { it.profileCode == Profile.VISIT.code })
        assertEquals(
            Profile.entries.map { it.code }.toSet(),
            DemoData.MEMBERS.map { it.profileCode }.toSet()
        )
        assertEquals(DemoData.PAST_SERVICES, DemoData.WALK_INS.size)
        assertTrue(DemoData.PAST_SERVICES in 10..14)
        assertTrue(DemoData.LOCATION_NAME.startsWith("DEMO"))
    }

    @Test
    fun `demo members are filled in like real records`() {
        val today = LocalDate.of(2026, 12, 27)
        assertTrue(DemoData.MEMBERS.all { it.phone.isNotBlank() })
        assertTrue(DemoData.MEMBERS.all { it.gender.isNotBlank() })
        assertTrue(DemoData.MEMBERS.all { it.nickname.isNotBlank() })
        assertTrue(DemoData.MEMBERS.all { it.note.isNotBlank() })
        assertTrue(DemoData.MEMBERS.all { it.attended.isNotEmpty() })
        assertTrue(DemoData.MEMBERS.map { it.name }.toSet().size == DemoData.MEMBERS.size)
        for (member in DemoData.MEMBERS) {
            val birth = LocalDate.ofEpochDay(DemoData.birthdateEpochDay(member, today))
            assertEquals(member.name, member.age, java.time.Period.between(birth, today).years)
            assertTrue(member.name, member.attended.all { it in 0 until DemoData.PAST_SERVICES })
            assertEquals(member.name, member.attended.distinct(), member.attended)
            assertTrue(member.name, member.attended.size < DemoData.PAST_SERVICES || member.profileCode == Profile.M.code)
        }
    }

    @Test
    fun `demo attendance is realistic over the past three months`() {
        val today = LocalDate.of(2026, 12, 27)
        // Two birthdays always fall inside the next 7 days, relative to today.
        val upcoming = DemoData.MEMBERS.filter { DemoData.daysUntilBirthday(it, today) in 1..7 }
        assertTrue(upcoming.size >= 2)
        // Every demo service still has a congregation, and nobody attends all of them
        // except the regulars the test above allows.
        for (index in 0 until DemoData.PAST_SERVICES) {
            assertTrue("service $index", DemoData.MEMBERS.count { index in it.attended } >= 8)
        }
        // A mix of regulars, occasional attendees, newcomers and a lapsed member.
        assertTrue(DemoData.MEMBERS.count { it.attended.size == DemoData.PAST_SERVICES } >= 1)
        assertTrue(DemoData.MEMBERS.count { it.attended.size in 4..8 } >= 4)
        assertTrue(DemoData.MEMBERS.any { it.attended == listOf(DemoData.PAST_SERVICES - 1) })
        assertTrue(DemoData.MEMBERS.any { member ->
            val last = member.attended.max()
            last <= DemoData.PAST_SERVICES - 7
        })
        // Joined dates are old enough: no member attended a service before joining.
        val weeks = DemoData.PAST_SERVICES
        val serviceDates = (0 until weeks).map { index ->
            today.minusWeeks((weeks - index).toLong())
        }
        for (member in DemoData.MEMBERS) {
            val joined = today.minusDays(member.joinedDaysAgo.toLong())
            val firstAttended = serviceDates[member.attended.min()]
            assertTrue(
                "${member.name} joined after their first attended service",
                !firstAttended.isBefore(joined)
            )
        }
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
            appVersion = "5.2.1", versionCode = 18,
            deviceModel = "Pixel 8", androidSdk = 34, androidRelease = "14",
            locationCount = 1, memberCount = 120, activeMemberCount = 100,
            archivedMemberCount = 20, gatheringCount = 52, attendanceRecordCount = 5000,
            hasBackupFolder = true, backupFolderName = "Church folder",
            lastBackupFileName = "backup.jiln-backup", lastBackupAt = now,
            appLockEnabled = true,
            recentErrors = listOf("Failed to load Juan Dela Cruz 09171234567")
        )
        val text = Diagnostics.reportText(info, now)
        assertTrue(text.contains("App version: 5.2.1 (18)"))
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
