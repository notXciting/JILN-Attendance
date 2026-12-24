package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ProfileRules
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.DocxWriter
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrCardImageFiles
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrCardSelection
import ph.jiln.attendance.export.QrExportSpec
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipInputStream

class ProfileAndQrTest {

    private val today = LocalDate.of(2026, 12, 20)
    private val tokenA = "A".repeat(22)
    private val tokenB = "B".repeat(22)
    private val tokenC = "C".repeat(22)

    private fun member(
        id: Int = 1,
        name: String = "Test Person",
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        birthdate: LocalDate? = null,
        manualAge: Int? = null,
        gender: Gender? = null,
        qrToken: String? = tokenA,
        isArchived: Boolean = false,
        createdAt: Long = 0L
    ) = Person(
        uuid = "person-$id",
        name = name,
        phone = "",
        birthdateEpochDay = birthdate?.toEpochDay(),
        manualAge = manualAge,
        gender = gender?.name,
        profile = profile.code,
        secondaryProfile = secondary?.code,
        isArchived = isArchived,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    private fun agePerson(age: Int, gender: Gender? = null, profile: Profile = Profile.YA) =
        member(profile = profile, birthdate = today.minusYears(age.toLong()), gender = gender)

    private fun normalize(m: Person) = ProfileRules.normalize(m, today)

    private fun tokenRow(person: Person, token: String?) = token?.let {
        PersonQrToken(token = it, personUuid = person.uuid, isPrimary = true)
    }

    // ------------------------------------------------------------- profiles

    @Test
    fun birthdateDerivesPrimaryAtEveryBandBoundary() {
        assertEquals(Profile.KIDS, normalize(agePerson(2)).profileEnum)
        assertEquals(Profile.KIDS, normalize(agePerson(3)).profileEnum)
        assertEquals(Profile.KIDS, normalize(agePerson(12)).profileEnum)
        assertEquals(Profile.KKB, normalize(agePerson(13)).profileEnum)
        assertEquals(Profile.KKB, normalize(agePerson(22)).profileEnum)
        assertEquals(Profile.YA, normalize(agePerson(23)).profileEnum)
        assertEquals(Profile.YA, normalize(agePerson(35)).profileEnum)
        assertEquals(Profile.M, normalize(agePerson(36, Gender.MALE)).profileEnum)
        assertEquals(Profile.W, normalize(agePerson(36, Gender.FEMALE)).profileEnum)
    }

    @Test
    fun birthdayCrossingAMonthBoundaryMovesThePrimary() {
        // Born 2013-12-21: still 12 the day before the 13th birthday, 13 on it.
        val kid = member(profile = Profile.KIDS, birthdate = LocalDate.of(2013, 12, 21))
        assertEquals(Profile.KIDS, ProfileRules.normalize(kid, LocalDate.of(2026, 12, 20)).profileEnum)
        assertEquals(Profile.KKB, ProfileRules.normalize(kid, LocalDate.of(2026, 12, 21)).profileEnum)
    }

    @Test
    fun adultWithoutGenderKeepsStoredPrimary() {
        // Derivation is impossible at 36+ with no gender; the stored profile
        // stands until the form forces an explicit M/W choice.
        assertEquals(Profile.YA, normalize(agePerson(40, null, Profile.YA)).profileEnum)
        assertEquals(Profile.M, normalize(agePerson(40, null, Profile.M)).profileEnum)
        assertEquals(Profile.FT, normalize(agePerson(40, null, Profile.FT)).profileEnum)
    }

    @Test
    fun manualAgeDerivesPrimaryLikeBirthdate() {
        assertEquals(Profile.KIDS, normalize(member(profile = Profile.YA, manualAge = 2)).profileEnum)
        assertEquals(Profile.KIDS, normalize(member(profile = Profile.YA, manualAge = 8)).profileEnum)
        assertEquals(Profile.KKB, normalize(member(profile = Profile.YA, manualAge = 16, gender = Gender.MALE)).profileEnum)
        assertEquals(Profile.YA, normalize(member(profile = Profile.KIDS, manualAge = 30, gender = Gender.FEMALE)).profileEnum)
        assertEquals(Profile.M, normalize(member(profile = Profile.YA, manualAge = 40, gender = Gender.MALE)).profileEnum)
        assertEquals(Profile.W, normalize(member(profile = Profile.YA, manualAge = 40, gender = Gender.FEMALE)).profileEnum)
        // 36+ without a gender cannot derive M/W, so the stored primary stands.
        assertEquals(Profile.YA, normalize(member(profile = Profile.YA, manualAge = 40)).profileEnum)
        assertEquals(Profile.M, normalize(member(profile = Profile.M, manualAge = 45)).profileEnum)
    }

    @Test
    fun legacyGuestWithBirthdateKeepsGuestAsSecondaryCheck() {
        val firstTimer = member(profile = Profile.FT, birthdate = today.minusYears(30))
        val normalizedFt = normalize(firstTimer)
        assertEquals(Profile.YA, normalizedFt.profileEnum)
        assertEquals(Profile.FT, normalizedFt.secondaryProfileEnum)

        val visitor = member(profile = Profile.VISIT, birthdate = today.minusYears(45), gender = Gender.FEMALE)
        val normalizedVisit = normalize(visitor)
        assertEquals(Profile.W, normalizedVisit.profileEnum)
        assertEquals(Profile.VISIT, normalizedVisit.secondaryProfileEnum)
    }

    @Test
    fun manualAgeGuestPrimaryMigratesToSecondary() {
        val normalized = normalize(member(profile = Profile.FT, manualAge = 30))
        assertEquals(Profile.YA, normalized.profileEnum)
        assertEquals(Profile.FT, normalized.secondaryProfileEnum)
    }

    @Test
    fun manualAgeGuestWithGenderMigratesGuestToSecondary() {
        val normalized = normalize(member(profile = Profile.VISIT, manualAge = 45, gender = Gender.FEMALE))
        assertEquals(Profile.W, normalized.profileEnum)
        assertEquals(Profile.VISIT, normalized.secondaryProfileEnum)
    }

    @Test
    fun guestWithoutAnyAgeStaysSingleCheck() {
        val normalized = normalize(member(profile = Profile.FT))
        assertEquals(Profile.FT, normalized.profileEnum)
        assertNull(normalized.secondaryProfileEnum)
    }

    @Test
    fun secondaryIsOnlyFtOrVisitBesideAnAgeBandPrimary() {
        // Age-band secondary is dropped.
        assertNull(normalize(member(profile = Profile.YA, secondary = Profile.M)).secondaryProfileEnum)
        // Guest primary never carries a secondary.
        assertNull(normalize(member(profile = Profile.FT, secondary = Profile.VISIT)).secondaryProfileEnum)
        // Valid pair survives.
        val ok = normalize(member(profile = Profile.YA, secondary = Profile.FT, birthdate = today.minusYears(30)))
        assertEquals(Profile.YA, ok.profileEnum)
        assertEquals(Profile.FT, ok.secondaryProfileEnum)
        assertEquals(listOf(Profile.YA, Profile.FT), ok.allProfileEnums)
        assertEquals("YA + FT", ok.profileDisplayCode)
        assertTrue(ok.hasProfile(Profile.FT))
        assertTrue(ok.hasProfile(Profile.YA))
    }

    @Test
    fun explicitSecondaryChoiceIsKeptAndClearingItSticks() {
        val chosen = normalize(
            member(profile = Profile.KKB, birthdate = today.minusYears(16), secondary = Profile.VISIT)
        )
        assertEquals(Profile.KKB, chosen.profileEnum)
        assertEquals(Profile.VISIT, chosen.secondaryProfileEnum)

        // Clearing the picker (secondary = null on an age-band primary) must
        // not resurrect a check during normalization.
        val cleared = normalize(member(profile = Profile.KKB, birthdate = today.minusYears(16)))
        assertNull(cleared.secondaryProfileEnum)
    }

    // ---------------------------------------------------------------- tokens

    @Test
    fun generatedTokensAre22CharUrlSafeAndUnique() {
        val seen = mutableSetOf<String>()
        repeat(50) {
            val token = QrTokens.generate()
            assertEquals(22, token.length)
            assertTrue(token.matches(Regex("^[A-Za-z0-9_-]{22}$")))
            assertTrue(seen.add(token))
        }
    }

    @Test
    fun payloadRoundTripsAndForeignQrTextIsRejected() {
        val payload = QrTokens.payloadFor(tokenA)
        assertEquals("JILN1:$tokenA", payload)
        assertEquals(tokenA, QrTokens.tokenFromPayload(payload))
        assertEquals(tokenA, QrTokens.tokenFromPayload("  $payload  "))

        assertNull(QrTokens.tokenFromPayload(tokenA)) // bare token, no prefix
        assertNull(QrTokens.tokenFromPayload("https://example.com/$tokenA"))
        assertNull(QrTokens.tokenFromPayload("JILN1:too-short"))
        assertNull(QrTokens.tokenFromPayload("JILN1:has spaces in it!!!!"))
        assertNull(QrTokens.tokenFromPayload(""))
        assertNull(QrTokens.tokenFromPayload(null))
    }

    @Test
    fun validTokenOrNullAcceptsRawOrPayloadAndRejectsJunk() {
        assertEquals(tokenA, QrTokens.validTokenOrNull(tokenA))
        assertEquals(tokenA, QrTokens.validTokenOrNull("JILN1:$tokenA"))
        assertEquals(tokenA, QrTokens.validTokenOrNull("  $tokenA "))
        assertNull(QrTokens.validTokenOrNull(null))
        assertNull(QrTokens.validTokenOrNull(""))
        assertNull(QrTokens.validTokenOrNull("not a token!"))
    }

    @Test
    fun collectionNormalizationPreservesExistingTokensAndIssuesMissingOnes() {
        val p1 = member(id = 1)
        val p2 = member(id = 2)
        val p3 = member(id = 3, qrToken = null)
        val p4 = member(id = 4, qrToken = "junk")
        val people = listOf(p1, p2, p3, p4)
        val generated = listOf(tokenB, tokenC, "D".repeat(22)).iterator()
        // p1 holds tokenA once; p2 also tries tokenA but duplicate is dropped
        // and p2 gets a fresh token only because its existing row is a dup.
        val existing = mapOf(
            p1.uuid to listOfNotNull(tokenRow(p1, tokenA)),
            p2.uuid to listOfNotNull(tokenRow(p2, tokenA)),
            p4.uuid to listOfNotNull(tokenRow(p4, "junk"))
        )
        val (_, tokens) = ProfileRules.normalizeCollectionWithTokens(
            people = people,
            today = today,
            existingTokens = existing,
            generateToken = { generated.next() }
        )
        val byPerson = tokens.groupBy { it.personUuid }
        // First holder keeps the printed token exactly.
        assertEquals(tokenA, byPerson[p1.uuid]!!.single().token)
        assertEquals(4, tokens.map { it.token }.toSet().size)
        assertTrue(tokens.all { QrTokens.isValid(it.token) })
        // Nobody lost a valid token; missing/invalid got fresh valid ones.
        assertTrue(byPerson[p3.uuid]!!.single().token != tokenA)
    }

    @Test
    fun restoreOfOldPeopleGainsTokensAndDerivedProfiles() {
        val p1 = member(id = 7, profile = Profile.FT, birthdate = today.minusYears(28), qrToken = null)
        val p2 = member(id = 8, profile = Profile.W, manualAge = 50, qrToken = null)
        val (restored, tokens) = ProfileRules.normalizeCollectionWithTokens(
            people = listOf(p1, p2),
            today = today,
            existingTokens = emptyMap()
        ) { QrTokens.generate() }
        assertEquals(Profile.YA, restored[0].profileEnum)
        assertEquals(Profile.FT, restored[0].secondaryProfileEnum)
        assertTrue(tokens.any { it.personUuid == p1.uuid && QrTokens.isValid(it.token) })
        assertEquals(Profile.W, restored[1].profileEnum)
        assertTrue(tokens.any { it.personUuid == p2.uuid && QrTokens.isValid(it.token) })
        assertEquals(2, tokens.map { it.token }.toSet().size)
    }

    // ------------------------------------------------------------ sheet (DOCX)

    private fun templateBytes(): ByteArray {
        val candidates = listOf(
            File("src/main/assets/JILN_Attendance_Sheet.docx"),
            File("app/src/main/assets/JILN_Attendance_Sheet.docx")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Template DOCX not found; working dir=${File(".").absolutePath}")
        return file.readBytes()
    }

    private fun readDocumentXml(docx: ByteArray): String {
        ZipInputStream(docx.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") return zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        error("word/document.xml missing in generated DOCX")
    }

    @Test
    fun sheetTicksBothChecksForDualProfilePerson() {
        val dual = member(
            profile = Profile.YA, secondary = Profile.FT,
            birthdate = LocalDate.of(1996, 5, 4), createdAt = 0L
        )
        val sunday = LocalDate.of(2026, 12, 6)
        val attendance = listOf(LegacyAttendance(personUuid = dual.uuid, dateEpochDay = sunday.toEpochDay()))
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))

        val rows = AttendanceSheetBuilder.buildRows(listOf(dual), attendance, period)
        assertEquals(Profile.YA, rows[0].profile)
        assertEquals(Profile.FT, rows[0].secondaryProfile)

        val xml = readDocumentXml(
            DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        )
        // week 1 check + YA check + FT check = 3
        assertEquals(3, Regex("✓").findAll(xml).count())
    }

    @Test
    fun sheetStaysSingleCheckWhenNoSecondary() {
        val single = member(profile = Profile.YA, birthdate = LocalDate.of(1996, 5, 4), createdAt = 0L)
        val sunday = LocalDate.of(2026, 12, 6)
        val attendance = listOf(LegacyAttendance(personUuid = single.uuid, dateEpochDay = sunday.toEpochDay()))
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(listOf(single), attendance, period)
        assertNull(rows[0].secondaryProfile)
        val xml = readDocumentXml(
            DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        )
        assertEquals(2, Regex("✓").findAll(xml).count()) // week + profile only
    }

    // --------------------------------------------------------------- reports

    @Test
    fun reportsCountGuestChecksInEitherPosition() {
        val dual = member(
            id = 1, name = "Dual Person", profile = Profile.W, secondary = Profile.FT,
            manualAge = 38, gender = Gender.FEMALE, createdAt = millis(LocalDate.of(2026, 11, 1))
        )
        val members = listOf(dual)
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        )

        val monthly = ReportBuilder.build(
            ReportSpec(ReportKind.MONTHLY_SUMMARY, month = YearMonth.of(2026, 12)),
            members, attendance, today = today, generatedAtMillis = 0L
        )
        val tables = monthly.sections.filterIsInstance<TableSection>()
        val sundayRow = tables.first { it.title == "Sunday by Sunday" }.rows[0]
        assertEquals("1", sundayRow[3]) // First-timers column counts the secondary FT
        assertEquals("0", sundayRow[4]) // Visitors

        val byProfile = tables.first { it.title == "By profile" }
        val womenRow = byProfile.rows.first { it[0].startsWith("W ") }
        assertEquals("1", womenRow[1]) // active (primary)
        assertEquals("1", womenRow[3]) // marks (primary)
        val ftRow = byProfile.rows.first { it[0].startsWith("FT ") }
        assertEquals("1", ftRow[1])    // active via secondary check
        assertEquals("1", ftRow[2])    // attended via secondary check
        assertEquals("1", ftRow[3])    // marks via secondary check
        assertTrue(monthly.glossary.any { it.meaning.contains("overlap") })

        val sunday = ReportBuilder.build(
            ReportSpec(
                ReportKind.SUNDAY_SERVICE, month = YearMonth.of(2026, 12),
                sunday = LocalDate.of(2026, 12, 6)
            ),
            members, attendance, today = today, generatedAtMillis = 0L
        )
        val kpis = sunday.sections.filterIsInstance<ph.jiln.attendance.report.KpiSection>()
            .first().items.associate { it.label to it.value }
        assertEquals("1", kpis["First-timers present"])
        assertEquals("0", kpis["Visitors present"])

        val roster = ReportBuilder.build(
            ReportSpec(ReportKind.ROSTER, profileFilter = Profile.FT),
            members, attendance, today = today, generatedAtMillis = 0L
        )
        val rosterRows = roster.sections.filterIsInstance<TableSection>().single().rows
        assertEquals(1, rosterRows.size)
        assertEquals("W + FT", rosterRows[0][2])
    }

    // ------------------------------------------------------------- QR export

    @Test
    fun qrSelectionIsActiveOnlySortedAndMatchesEitherCheck() {
        val members = listOf(
            member(id = 1, name = "Zara", profile = Profile.YA, secondary = Profile.FT),
            member(id = 2, name = "Ana", profile = Profile.FT),
            member(id = 3, name = "Mia Archived", profile = Profile.FT, isArchived = true),
            member(id = 4, name = "Ben", profile = Profile.M)
        )
        val all = QrCardSelection.select(members, QrExportSpec())
        assertEquals(listOf("Ana", "Ben", "Zara"), all.map { it.name })

        val firstTimers = QrCardSelection.select(
            members, QrExportSpec(profileFilter = Profile.FT)
        )
        assertEquals(listOf("Ana", "Zara"), firstTimers.map { it.name })
    }

    @Test
    fun qrSelectionHonorsChosenMembersAndKeepsThemAcrossProfileChanges() {
        val members = listOf(
            member(id = 1, name = "Zara", profile = Profile.YA, secondary = Profile.FT),
            member(id = 2, name = "Ana", profile = Profile.FT),
            member(id = 3, name = "Ben", profile = Profile.M)
        )
        val chosen = setOf("person-1", "person-2")
        val spec = QrExportSpec(memberUuids = chosen)
        assertEquals(listOf("Ana", "Zara"), QrCardSelection.select(members, spec).map { it.name })
        // The profile filter narrows the same selection; it never changes it.
        assertEquals(
            listOf("Zara"),
            QrCardSelection.select(members, spec.copy(profileFilter = Profile.YA)).map { it.name }
        )
        assertEquals(listOf("Ana", "Zara"), QrCardSelection.select(members, spec).map { it.name })
        // Empty means nobody; null means everybody.
        assertTrue(QrCardSelection.select(members, spec.copy(memberUuids = emptySet())).isEmpty())
        assertEquals(3, QrCardSelection.select(members, spec.copy(memberUuids = null)).size)
    }

    @Test
    fun qrLayoutPageCountsAndFileNames() {
        assertEquals(8, QrCardLayout.WALLET.perPage)
        assertEquals(30, QrCardLayout.STICKER.perPage)
        assertEquals(1, QrCardLayout.WALLET.pageCount(0))
        assertEquals(1, QrCardLayout.WALLET.pageCount(8))
        assertEquals(2, QrCardLayout.WALLET.pageCount(9))
        assertEquals(2, QrCardLayout.STICKER.pageCount(31))

        val date = LocalDate.of(2026, 12, 20)
        assertEquals(
            "JILN_QR_ID_Cards_2026-12-20.pdf",
            QrExportSpec(QrCardLayout.WALLET, asOf = date).fileName
        )
        assertEquals(
            "JILN_QR_Stickers_2026-12-20.pdf",
            QrExportSpec(QrCardLayout.STICKER, asOf = date).fileName
        )
    }

    @Test
    fun qrImageFilesUseOneFolderPerExportAndSafePerPersonNames() {
        val date = LocalDate.of(2026, 12, 20)
        val wallet = QrExportSpec(QrCardLayout.WALLET, asOf = date)
        val stickers = QrExportSpec(QrCardLayout.STICKER, profileFilter = Profile.FT, asOf = date)
        assertEquals("JILN_QR_ID_Cards_2026-12-20", QrCardImageFiles.folderName(wallet))
        assertEquals("JILN_QR_Stickers_2026-12-20", QrCardImageFiles.folderName(stickers))

        assertEquals("Ana_Santos", QrCardImageFiles.safeMemberName("  Ana Santos  "))
        assertEquals("Maria_Clara_D_C", QrCardImageFiles.safeMemberName("Maria-Clara D.C."))
        assertEquals("Member", QrCardImageFiles.safeMemberName("!!!"))
        assertEquals(
            "01_Ana_Santos.png",
            QrCardImageFiles.imageName(0, member(id = 1, name = "Ana Santos"))
        )
        assertEquals(
            "12_Maria_Clara_D_C.png",
            QrCardImageFiles.imageName(11, member(id = 2, name = "Maria-Clara D.C."))
        )
    }

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}
