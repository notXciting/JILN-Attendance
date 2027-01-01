package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.MemberCsv
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import java.time.LocalDate

/**
 * Members CSV (5.0): the export is the import format, an AI-written file in
 * the same shape imports with lenient headers and values, duplicates (in the
 * app or inside the file) are skipped, and bad rows are reported with a
 * reason before anything is saved.
 */
class MemberCsvTest {

    private val today = LocalDate.of(2027, 1, 1)

    private fun person(
        uuid: String = "",
        name: String,
        nickname: String? = null,
        phone: String = "",
        birthdate: LocalDate? = null,
        age: Int? = null,
        gender: Gender? = null,
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        guest: Boolean = false,
        notes: String = "",
        archived: Boolean = false
    ) = Person(
        uuid = uuid,
        name = name,
        phone = phone,
        birthdateEpochDay = birthdate?.toEpochDay(),
        manualAge = age,
        gender = gender?.name,
        profile = profile.code,
        secondaryProfile = secondary?.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        notes = notes,
        isArchived = archived,
        preferredName = nickname
    )

    private fun plan(text: String, existing: List<Person> = emptyList()) =
        MemberCsv.plan(text, existing, today)

    // ------------------------------------------------------------------
    // Export
    // ------------------------------------------------------------------

    @Test
    fun exportWritesHeaderAndOneRowPerActivePerson() {
        val csv = MemberCsv.export(
            listOf(
                person("a", name = "Zara Lim", nickname = "Zee", phone = "0917 111 2222", birthdate = LocalDate.of(2000, 5, 14), gender = Gender.FEMALE, profile = Profile.YA, secondary = Profile.FT, notes = "Friend of Ana"),
                person("b", name = "Ben Cruz", age = 40, gender = Gender.MALE, profile = Profile.M, archived = true),
                person("c", name = "Deleted One").copy(deletedAt = 5L),
                person("d", name = "Merged One").copy(mergedIntoUuid = "a")
            )
        )
        val lines = csv.trim().split("\r\n")
        assertEquals("Name,Nickname,Phone,Birthdate,Age,Gender,Profile,Second profile,Status,Notes,Archived,Removed", lines[0].removePrefix("\uFEFF"))
        // Deleted and merged people are left out; archived stays.
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("Ben Cruz,,,,"))
        assertTrue(lines[1].endsWith(",40,Male,M,,Member,,Yes,"))
        assertTrue(lines[2].startsWith("Zara Lim,Zee,0917 111 2222,2000-05-14,,Female,YA,FT,Member,Friend of Ana,No,"))
    }

    @Test
    fun exportWithIncludeRemovedWritesTheTrashWithTheRemovedDate() {
        val removedAt = LocalDate.of(2027, 1, 1).atStartOfDay(java.time.ZoneId.of("UTC")).toInstant().toEpochMilli()
        val csv = MemberCsv.export(
            listOf(
                person("a", name = "Zara Lim"),
                person("c", name = "Deleted One").copy(deletedAt = removedAt),
                person("d", name = "Merged One").copy(mergedIntoUuid = "a")
            ),
            includeRemoved = true,
            zone = java.time.ZoneId.of("UTC")
        )
        val lines = csv.trim().split("\r\n")
        assertEquals(3, lines.size)
        // Removed leads in the name order (Deleted One before Zara Lim); merged stays out.
        assertTrue(lines[1].startsWith("Deleted One,,,,"))
        assertTrue(lines[1].endsWith(",Member,,No,2027-01-01"))
        assertTrue(lines[2].endsWith(",Member,,No,"))
    }

    @Test
    fun rowsFlaggedRemovedInTheFileAreSkippedNotImported() {
        val csv = "Name,Phone,Removed\nBen Cruz,0917 111 2222,2027-01-01\nAna Reyes,0917 333 4444,\nCora Lim,0917 555 6666,No"
        val result = plan(csv)
        assertNull(result.fatal)
        assertEquals(2, result.newCount)
        assertEquals(1, result.skippedCount)
        assertEquals(0, result.invalidCount)
        val skipped = result.rows.first { it.status == MemberCsv.Status.SKIPPED }
        assertEquals("Ben Cruz", skipped.name)
        assertTrue(skipped.reason.contains("Marked removed in file"))
        assertEquals(listOf("Ana Reyes", "Cora Lim"), result.people.map { it.name })
        assertTrue(MemberCsv.summaryLine(result).contains("1 marked removed skipped"))
    }

    @Test
    fun exportedFileWithRemovedRowsImportsBackTheActiveOnesOnly() {
        val roster = listOf(
            person("a", name = "Zara Lim"),
            person("c", name = "Deleted One").copy(deletedAt = 5L)
        )
        val csv = MemberCsv.export(roster, includeRemoved = true)
        val result = plan(csv, existing = roster)
        assertEquals(0, result.newCount)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.skippedCount)
    }

    @Test
    fun exportedFileImportsBackAsAllDuplicates() {
        val roster = listOf(
            person("a", name = "Zara Lim", phone = "0917 111 2222", birthdate = LocalDate.of(2000, 5, 14), gender = Gender.FEMALE),
            person("b", name = "Ben Cruz", age = 40, gender = Gender.MALE, profile = Profile.M),
            person("c", name = "First Timer Guest", profile = Profile.FT, guest = true)
        )
        val csv = MemberCsv.export(roster)
        val result = plan(csv, existing = roster)
        assertNull(result.fatal)
        assertEquals(0, result.newCount)
        assertEquals(3, result.duplicateCount)
        assertEquals(0, result.invalidCount)
        assertFalse(result.canImport)
    }

    @Test
    fun commasQuotesAndNotesSurviveARoundTrip() {
        val tricky = person(
            "a", name = "Dela Cruz, \"Joy\"", phone = "0917 111 2222",
            birthdate = LocalDate.of(2001, 2, 3), gender = Gender.FEMALE,
            notes = "Line one,\nline two"
        )
        val csv = MemberCsv.export(listOf(tricky))
        val result = plan(csv, existing = emptyList())
        assertNull(result.fatal)
        assertEquals(0, result.invalidCount)
        assertEquals(1, result.newCount)
        val imported = result.people.single()
        assertEquals("Dela Cruz, \"Joy\"", imported.name)
        assertEquals("Line one,\nline two", imported.notes)
        assertEquals(LocalDate.of(2001, 2, 3).toEpochDay(), imported.birthdateEpochDay)
    }

    // ------------------------------------------------------------------
    // Lenient AI-written import
    // ------------------------------------------------------------------

    @Test
    fun aiWrittenFileWithDifferentHeadersAndFormatsImports() {
        val csv = """
            Full Name,Nickname,Contact Number,Birthday,Sex,Profile,Status,Extra column
            Maria Santos,Mari,0917-555-1234,05/14/2000,Female,Young Adult,Member,ignored
            Peter Reyes,,0917 555 9999,1988-03-02,Male,,Member,nothing
            Grace Tan,Grace,,03/04/2015,Female,,Member,
            John Visitor,,,1995-07-07,Male,Visitor,Guest,
        """.trimIndent()
        val result = plan(csv)
        assertNull(result.fatal)
        assertEquals(4, result.newCount)
        assertEquals(0, result.invalidCount)
        assertEquals(0, result.duplicateCount)

        val maria = result.people[0]
        assertEquals("Maria Santos", maria.name)
        assertEquals("Mari", maria.preferredName)
        assertEquals("0917-555-1234", maria.phone)
        assertEquals(LocalDate.of(2000, 5, 14).toEpochDay(), maria.birthdateEpochDay)
        assertEquals(Gender.FEMALE.name, maria.gender)
        assertEquals(Profile.YA.code, maria.profile)
        assertEquals(PersonStatus.MEMBER.name, maria.status)

        // 38 in 2027 → adult man from gender, no profile column needed.
        assertEquals(Profile.M.code, result.people[1].profile)
        // 11 years old → KKB? no: 3-12 is KIDS.
        assertEquals(Profile.KIDS.code, result.people[2].profile)
        // Visitor guest.
        assertEquals(PersonStatus.GUEST.name, result.people[3].status)
        assertEquals(Profile.VISIT.code, result.people[3].profile)
    }

    @Test
    fun profileNamesCodesAndFirstTimerSecondaryAreAccepted() {
        val csv = """
            Name,Age,Gender,Profile,Second profile
            Ana Young,18,Female,Young People,First Timer
            Bea Adult,40,Female,W,FT
            Carl Kid,8,,KIDS,
        """.trimIndent()
        val result = plan(csv)
        assertEquals(result.rows.joinToString("; ") { "${it.status}:${it.reason}" }, 3, result.newCount)
        // A Profile column that agrees with the age is kept, and the guest
        // check rides in the optional second profile.
        assertEquals(Profile.KKB.code, result.people[0].profile)
        assertEquals(Profile.FT.code, result.people[0].secondaryProfile)
        assertEquals(Profile.W.code, result.people[1].profile)
        assertEquals(Profile.FT.code, result.people[1].secondaryProfile)
        assertEquals(Profile.KIDS.code, result.people[2].profile)
    }

    @Test
    fun explicitProfileThatDisagreesWithTheAgeIsFlaggedNotSilentlyChanged() {
        val csv = "Name,Age,Gender,Profile\nAna Young,30,Female,Young People\nBen Adult,30,Male,Young People"
        val result = plan(csv)
        // Age 30 derives YA (Young Adult), so "Young People" (KKB) is wrong:
        // the row is flagged with the reason instead of being saved as YA.
        assertEquals(0, result.newCount)
        assertEquals(2, result.invalidCount)
        assertTrue(result.rows[0].reason.contains("does not match age 30"))
        assertTrue(result.rows[0].reason.contains("Young Adult"))
        assertFalse(result.canImport)

        // No Profile column: the age derives the band and the row is clean.
        val derived = plan("Name,Age,Gender\nAna Young,30,Female")
        assertEquals(1, derived.newCount)
        assertEquals(Profile.YA.code, derived.people.single().profile)
    }

    @Test
    fun emptyFileAndMissingNameColumnAreFatal() {
        assertEquals("The file is empty.", plan("   \r\n").fatal)
        val noName = plan("Phone,Age\r\n0917,30\r\n")
        assertNotNull(noName.fatal)
        assertTrue(noName.fatal!!.contains("No Name column"))
        assertEquals(0, noName.newCount)
    }

    // ------------------------------------------------------------------
    // Duplicates
    // ------------------------------------------------------------------

    @Test
    fun duplicateIsSameNameAndPhoneOrSameNameAndBirthdate() {
        val existing = listOf(
            person("a", name = "Zara Lim", phone = "0917 111 2222", birthdate = LocalDate.of(2000, 5, 14), gender = Gender.FEMALE),
            person("b", name = "Ben Cruz", birthdate = LocalDate.of(1990, 1, 2), gender = Gender.MALE, profile = Profile.M)
        )
        val csv = """
            Name,Phone,Birthdate,Gender
            zara  lim,09171112222,2005-01-01,Female
            Zara Lim,0917 000 0000,2000-05-14,Female
            Ben Cruz,,1990-01-02,Male
        """.trimIndent()
        val result = plan(csv, existing)
        // Row 1: same name + same phone digits (birthdate differs) → skip.
        // Row 2: same phone? no, but same birthdate → skip.
        // Row 3: same name + same birthdate → skip.
        assertEquals(0, result.newCount)
        assertEquals(3, result.duplicateCount)
        assertTrue(result.rows.all { it.status == MemberCsv.Status.DUPLICATE })
    }

    @Test
    fun rowWithNoPhoneMatchesOnNameAloneButADifferentPhoneIsSomeoneElse() {
        val existing = listOf(person("a", name = "Ben Cruz", phone = "0917 111 2222"))
        val result = plan("Name,Phone\nBen Cruz,\nBen Cruz,0917 999 8888", existing)
        // No phone on the row: the name matches the existing Ben, so skip.
        assertEquals(MemberCsv.Status.DUPLICATE, result.rows[0].status)
        // A different phone proves this is another Ben Cruz, so add.
        assertEquals(MemberCsv.Status.NEW, result.rows[1].status)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.newCount)
    }

    @Test
    fun phoneOnlyMatchAgainstBirthdateOnlyRowIsNotADuplicate() {
        // Existing is phone-only, the CSV row is birthdate-only: no identifier
        // matches and neither proves the other wrong, so the person is new.
        val existing = listOf(person("a", name = "Maria Santos", phone = "0917 111 2222"))
        val result = plan("Name,Birthdate,Gender\nMaria Santos,1990-05-14,Female", existing)
        assertEquals(MemberCsv.Status.NEW, result.rows.single().status)
        assertEquals(1, result.newCount)
        assertEquals(0, result.duplicateCount)
    }

    @Test
    fun sameNameWithDifferentPhoneAndDifferentBirthdateIsAdded() {
        val existing = listOf(
            person("a", name = "Ben Cruz", phone = "0917 111 2222", birthdate = LocalDate.of(1990, 1, 2), gender = Gender.MALE, profile = Profile.M)
        )
        val csv = "Name,Phone,Birthdate,Gender\nBen Cruz,0917 333 4444,1995-06-07,Male"
        val result = plan(csv, existing)
        assertEquals(1, result.newCount)
        assertEquals(0, result.duplicateCount)
    }

    @Test
    fun duplicateRowsInsideTheSameFileAreAddedOnce() {
        val result = plan("Name,Phone\nZara Lim,0917 111 2222\nZara Lim,09171112222\nBen Cruz,")
        assertEquals(2, result.newCount)
        assertEquals(1, result.duplicateCount)
        assertEquals(MemberCsv.Status.DUPLICATE, result.rows[1].status)
        assertTrue(result.rows[1].reason.contains("line 2"))
    }

    @Test
    fun archivedExistingMembersStillCountAsDuplicates() {
        val existing = listOf(person("a", name = "Ben Cruz", phone = "0917 111 2222", archived = true))
        val result = plan("Name,Phone\nBen Cruz,0917 111 2222", existing)
        assertEquals(0, result.newCount)
        assertEquals(1, result.duplicateCount)
    }

    // ------------------------------------------------------------------
    // Rows that need fixing
    // ------------------------------------------------------------------

    @Test
    fun badRowsAreReportedWithReasonsAndNotImported() {
        val csv = """
            Name,Phone,Birthdate,Age,Gender,Profile,Status
            ,0917 000 0000,,,Male,,Member
            Good One,,1999-01-01,,Female,,Member
            Bad Date,,14/05/2000,,Female,,Member
            Adult Unknown,,1980-01-01,,,,
            Guest With Band,,,,,YA,Guest
            Wrong Status,,,,,YA,Alien
        """.trimIndent()
        val result = plan(csv)
        assertEquals(1, result.newCount)
        assertEquals("Good One", result.people.single().name)
        assertEquals(5, result.invalidCount)
        assertEquals(MemberCsv.Status.NEW, result.rows[1].status)

        assertEquals("Name is blank.", result.rows[0].reason)
        assertTrue(result.rows[2].reason.contains("not a date"))
        assertTrue(result.rows[3].reason.contains("36 or above"))
        assertTrue(result.rows[4].reason.contains("guests use", ignoreCase = true))
        assertTrue(result.rows[5].reason.contains("not Member or Guest"))
        assertTrue(result.canImport)
    }

    @Test
    fun rowWithoutAnyAgeUsesTheDefaultProfileAndThePreviewShowsIt() {
        val result = plan("Name,Profile\nNo Age At All,\nNo Age With Profile,KKB")
        assertEquals(2, result.newCount)
        assertEquals(0, result.invalidCount)
        // No age and no profile → the add-member form's default (YA).
        assertEquals(Profile.YA.code, result.people[0].profile)
        assertEquals(Profile.YA.code, result.rows[0].summary.substringBefore(" ·"))
        assertEquals(Profile.KKB.code, result.people[1].profile)
    }

    @Test
    fun ageIsUsedWhenThereIsNoBirthdateAndArchivedIsCarried() {
        val csv = "Name,Age,Gender,Profile,Archived\nLolo Ben,70,Male,M,Yes"
        val result = plan(csv)
        val ben = result.people.single()
        assertEquals(70, ben.manualAge)
        assertNull(ben.birthdateEpochDay)
        assertEquals(Profile.M.code, ben.profile)
        assertTrue(ben.isArchived)
    }

    @Test
    fun headerMatchingIgnoresCaseSpacesAndPunctuation() {
        val result = plan("FULL NAME,Cellphone Number,Date of Birth,Second Profile\nZara Lim,0917 111 2222,2000-05-14,FT")
        assertNull(result.fatal)
        assertEquals(1, result.newCount)
        val zara = result.people.single()
        assertEquals("0917 111 2222", zara.phone)
        assertEquals(Profile.FT.code, zara.secondaryProfile)
    }

    @Test
    fun exportedFileNameAndMimeAreStable() {
        assertEquals("JILN_Members_2027-01-01.csv", MemberCsv.fileName(today))
        assertEquals("text/csv", MemberCsv.MIME)
        assertTrue(MemberCsv.formatHint.startsWith("Name, Nickname, Phone, Birthdate"))
    }
}
