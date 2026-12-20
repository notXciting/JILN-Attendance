package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.Member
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
        id: Long = 1,
        name: String = "Test Member",
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        birthdate: LocalDate? = null,
        manualAge: Int? = null,
        gender: Gender? = null,
        qrToken: String? = tokenA,
        isArchived: Boolean = false,
        createdAt: Long = 0L
    ) = Member(
        id = id,
        name = name,
        phone = "",
        birthdateEpochDay = birthdate?.toEpochDay(),
        manualAge = manualAge,
        gender = gender?.name,
        profile = profile.code,
        secondaryProfile = secondary?.code,
        qrToken = qrToken,
        isArchived = isArchived,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    private fun ageMember(age: Int, gender: Gender? = null, profile: Profile = Profile.YA) =
        member(profile = profile, birthdate = today.minusYears(age.toLong()), gender = gender)

    private fun normalize(m: Member) = ProfileRules.normalize(m, today) { tokenB }

    // ------------------------------------------------------------- profiles

    @Test
    fun birthdateDerivesPrimaryAtEveryBandBoundary() {
        assertEquals(Profile.KIDS, normalize(ageMember(2)).profileEnum)
        assertEquals(Profile.KIDS, normalize(ageMember(3)).profileEnum)
        assertEquals(Profile.KIDS, normalize(ageMember(12)).profileEnum)
        assertEquals(Profile.KKB, normalize(ageMember(13)).profileEnum)
        assertEquals(Profile.KKB, normalize(ageMember(22)).profileEnum)
        assertEquals(Profile.YA, normalize(ageMember(23)).profileEnum)
        assertEquals(Profile.YA, normalize(ageMember(35)).profileEnum)
        assertEquals(Profile.M, normalize(ageMember(36, Gender.MALE)).profileEnum)
        assertEquals(Profile.W, normalize(ageMember(36, Gender.FEMALE)).profileEnum)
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
        assertEquals(Profile.YA, normalize(ageMember(40, null, Profile.YA)).profileEnum)
        assertEquals(Profile.M, normalize(ageMember(40, null, Profile.M)).profileEnum)
        assertEquals(Profile.FT, normalize(ageMember(40, null, Profile.FT)).profileEnum)
    }

    @Test
    fun noBirthdateNeverAutoAdjustsEvenWithManualAge() {
        val m = member(profile = Profile.YA, manualAge = 16, gender = Gender.MALE)
        val normalized = normalize(m)
        assertEquals(Profile.YA, normalized.profileEnum)
        assertNull(normalized.secondaryProfileEnum)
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
    fun legacyGuestWithoutBirthdateStaysSingleCheck() {
        val normalized = normalize(member(profile = Profile.FT, manualAge = 30))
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
    fun collectionNormalizationIssuesMissingTokensAndFixesDuplicates() {
        val members = listOf(
            member(id = 1, qrToken = tokenA),
            member(id = 2, qrToken = tokenA), // duplicate of #1
            member(id = 3, qrToken = null),   // missing (pre-migration row)
            member(id = 4, qrToken = "junk")  // invalid
        )
        val generated = listOf(tokenB, tokenC, "D".repeat(22)).iterator()
        val normalized = ProfileRules.normalizeCollection(members, today) { generated.next() }

        assertEquals(tokenA, normalized[0].qrToken) // first holder keeps it
        assertEquals(4, normalized.map { it.qrToken }.toSet().size)
        assertTrue(normalized.all { QrTokens.isValid(it.qrToken) })
    }

    @Test
    fun restoreOfOldBackupRowsGainsTokensAndDerivedProfiles() {
        // Simulates a version-1 backup payload: single FT profile, no token.
        val restored = ProfileRules.normalizeCollection(
            listOf(
                member(id = 7, profile = Profile.FT, birthdate = today.minusYears(28), qrToken = null),
                member(id = 8, profile = Profile.W, manualAge = 50, qrToken = null)
            ),
            today
        ) { QrTokens.generate() }
        assertEquals(Profile.YA, restored[0].profileEnum)
        assertEquals(Profile.FT, restored[0].secondaryProfileEnum)
        assertTrue(QrTokens.isValid(restored[0].qrToken))
        assertEquals(Profile.W, restored[1].profileEnum)
        assertTrue(QrTokens.isValid(restored[1].qrToken))
        assertTrue(restored[0].qrToken != restored[1].qrToken)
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
    fun sheetTicksBothChecksForDualProfileMember() {
        val dual = member(
            profile = Profile.YA, secondary = Profile.FT,
            birthdate = LocalDate.of(1996, 5, 4), createdAt = 0L
        )
        val sunday = LocalDate.of(2026, 12, 6)
        val attendance = listOf(AttendanceRecord(memberId = dual.id, dateEpochDay = sunday.toEpochDay()))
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
        val attendance = listOf(AttendanceRecord(memberId = single.id, dateEpochDay = sunday.toEpochDay()))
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
            id = 1, name = "Dual Member", profile = Profile.W, secondary = Profile.FT,
            manualAge = 38, gender = Gender.FEMALE, createdAt = millis(LocalDate.of(2026, 11, 1))
        )
        val members = listOf(dual)
        val attendance = listOf(
            AttendanceRecord(memberId = 1, dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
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
        assertTrue(monthly.footnotes.any { it.contains("overlap") })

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
    fun qrImageFilesUseOneFolderPerExportAndSafePerMemberNames() {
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
