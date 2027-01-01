package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.DocxWriter
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.SHEET_COLUMN_TWIPS
import ph.jiln.attendance.export.SheetSort
import ph.jiln.attendance.export.sheetDisplayName
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipInputStream

class AttendanceSheetTest {

    private fun member(
        id: Int,
        name: String,
        profile: Profile,
        birthdate: LocalDate? = null,
        phone: String = "",
        createdAt: Long = 0L,
        archivedAt: Long? = null,
        isArchived: Boolean = false,
        manualAge: Int? = null,
        deletedAt: Long? = null
    ) = Person(
        uuid = "person-$id",
        name = name,
        phone = phone,
        birthdateEpochDay = birthdate?.toEpochDay(),
        manualAge = manualAge,
        profile = profile.code,
        createdAt = createdAt,
        updatedAt = createdAt,
        archivedAt = archivedAt,
        isArchived = isArchived,
        deletedAt = deletedAt
    )

    @Test
    fun rowsOrderedByProfileThenName() {
        val members = listOf(
            member(1, "Zeta Visitor", Profile.VISIT),
            member(2, "Beta Man", Profile.M),
            member(3, "Alpha Man", Profile.M),
            member(4, "Young One", Profile.YA),
            member(5, "Kid One", Profile.KIDS)
        )
        val sunday = LocalDate.of(2026, 12, 6).toEpochDay()
        val attendance = members.map { LegacyAttendance(personUuid = it.uuid, dateEpochDay = sunday) }
        val rows = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(YearMonth.of(2026, 12))
        )
        assertEquals(
            listOf("Alpha Man", "Beta Man", "Young One", "Kid One", "Zeta Visitor"),
            rows.map { it.name }
        )
    }

    @Test
    fun monthlySheetSortOrdersKeepTheSamePeopleInTheChosenOrder() {
        val members = listOf(
            member(1, "Zeta Visitor", Profile.VISIT),
            member(6, "Aaron Visitor", Profile.VISIT),
            member(2, "Beta Man", Profile.M, manualAge = 45),
            member(3, "Alpha Man", Profile.M, manualAge = 52),
            member(4, "Young One", Profile.YA, manualAge = 47),
            member(5, "Kid One", Profile.KIDS, manualAge = 9)
        )
        val week1 = LocalDate.of(2026, 12, 6).toEpochDay()
        val week2 = LocalDate.of(2026, 12, 13).toEpochDay()
        val week3 = LocalDate.of(2026, 12, 20).toEpochDay()
        val attendance = listOf(
            // Beta 3 weeks, Alpha 2, Aaron 2, Young 1, Kid 1, Zeta 1.
            LegacyAttendance(personUuid = "person-2", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = week2),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = week3),
            LegacyAttendance(personUuid = "person-3", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-3", dateEpochDay = week3),
            LegacyAttendance(personUuid = "person-6", dateEpochDay = week2),
            LegacyAttendance(personUuid = "person-6", dateEpochDay = week3),
            LegacyAttendance(personUuid = "person-4", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-5", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-1", dateEpochDay = week2)
        )
        val month = YearMonth.of(2026, 12)
        fun names(sort: SheetSort) = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(month, sort = sort)
        ).map { it.name }

        // Profile order (the default and the original sheet layout).
        assertEquals(
            listOf("Alpha Man", "Beta Man", "Young One", "Kid One", "Aaron Visitor", "Zeta Visitor"),
            names(SheetSort.PROFILE)
        )
        // Name A–Z.
        assertEquals(
            listOf("Aaron Visitor", "Alpha Man", "Beta Man", "Kid One", "Young One", "Zeta Visitor"),
            names(SheetSort.NAME)
        )
        // Oldest first; members without an age last (then name).
        assertEquals(
            listOf("Alpha Man", "Young One", "Beta Man", "Kid One", "Aaron Visitor", "Zeta Visitor"),
            names(SheetSort.AGE)
        )
        // Most attendance first, ties by name.
        assertEquals(
            listOf("Beta Man", "Aaron Visitor", "Alpha Man", "Kid One", "Young One", "Zeta Visitor"),
            names(SheetSort.ATTENDANCE)
        )
        // Name Z–A.
        assertEquals(
            listOf("Zeta Visitor", "Young One", "Kid One", "Beta Man", "Alpha Man", "Aaron Visitor"),
            names(SheetSort.NAME_DESC)
        )
        // Youngest first; members without an age last (then name).
        assertEquals(
            listOf("Kid One", "Beta Man", "Young One", "Alpha Man", "Aaron Visitor", "Zeta Visitor"),
            names(SheetSort.AGE_YOUNGEST)
        )
        // Fewest attendance first, ties by name.
        assertEquals(
            listOf("Kid One", "Young One", "Zeta Visitor", "Aaron Visitor", "Alpha Man", "Beta Man"),
            names(SheetSort.ATTENDANCE_FEWEST)
        )
        // Every sort lists exactly the same people.
        for (sort in SheetSort.entries) assertEquals(6, names(sort).size)
    }

    @Test
    fun weeklySheetFollowsTheChosenSortAndAttendanceDegradesToName() {
        val members = listOf(
            member(1, "Zeta Visitor", Profile.VISIT),
            member(2, "Aaron Visitor", Profile.VISIT),
            member(3, "Beta Man", Profile.M),
            member(4, "Alpha Man", Profile.M)
        )
        val sunday = LocalDate.of(2026, 12, 6)
        val attendance = members.map {
            LegacyAttendance(personUuid = it.uuid, dateEpochDay = sunday.toEpochDay())
        }
        fun names(sort: SheetSort) = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(sunday, sort = sort)
        ).map { it.name }

        assertEquals(
            listOf("Alpha Man", "Beta Man", "Aaron Visitor", "Zeta Visitor"),
            names(SheetSort.PROFILE)
        )
        assertEquals(
            listOf("Aaron Visitor", "Alpha Man", "Beta Man", "Zeta Visitor"),
            names(SheetSort.NAME)
        )
        // One attendance column: everyone ties, so the order falls back to name.
        assertEquals(
            listOf("Aaron Visitor", "Alpha Man", "Beta Man", "Zeta Visitor"),
            names(SheetSort.ATTENDANCE)
        )
    }

    @Test
    fun removedMembersWithAttendanceStayOnMonthlyAndWeeklySheetsMarkedRemoved() {
        val deletedAt = 1_800_000_000_000L
        val members = listOf(
            member(1, "Active Member", Profile.M),
            member(2, "Removed Attender", Profile.W, deletedAt = deletedAt),
            member(3, "Removed Absentee", Profile.YA, deletedAt = deletedAt)
        )
        val sunday = LocalDate.of(2026, 12, 6)
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = sunday.toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = sunday.toEpochDay())
        )

        val monthly = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(YearMonth.of(2026, 12))
        )
        // The removed member keeps their row; a removed member with no mark in the period stays out.
        assertEquals(listOf("Active Member", "Removed Attender"), monthly.map { it.name })
        val removedRow = monthly.first { it.name == "Removed Attender" }
        val activeRow = monthly.first { it.name == "Active Member" }
        assertTrue(removedRow.isRemoved)
        assertFalse(activeRow.isRemoved)
        assertEquals(setOf(1), removedRow.attendedWeeks)
        assertEquals("Removed Attender (removed)", sheetDisplayName(removedRow))
        assertEquals("Active Member", sheetDisplayName(activeRow))
        // With the mark turned off the name prints plain.
        assertEquals("Removed Attender", sheetDisplayName(removedRow, showRemovedLabel = false))
        assertEquals("Active Member", sheetDisplayName(activeRow, showRemovedLabel = false))

        // The DOCX carries the "(removed)" marker after the name in its own
        // grey run, so the mark reads as low-emphasis.
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val pages = AttendanceSheetBuilder.chunkPages(monthly)
        val docx = DocxWriter.write(templateBytes(), period, pages)
        val xml = readDocumentXml(docx)
        assertTrue(xml.contains("Removed Attender "))
        assertTrue(xml.contains("(removed)"))
        assertTrue(xml.contains("w:val=\"808080\""))
        assertTrue(xml.contains("Active Member"))
        // The active member's name run stays black; only the removed mark is grey.
        val greyMarkRun = Regex("<w:r><w:rPr><w:color w:val=\"808080\"/>.*?\\(removed\\)</w:t></w:r>")
        assertTrue(greyMarkRun.containsMatchIn(xml))

        // With the label switched off the DOCX lists the removed member
        // without the "(removed)" mark (no grey run at all).
        val docxNoLabel = DocxWriter.write(
            templateBytes(),
            ExportPeriod.Monthly(YearMonth.of(2026, 12), showRemovedLabel = false),
            pages
        )
        val xmlNoLabel = readDocumentXml(docxNoLabel)
        assertTrue(xmlNoLabel.contains("Removed Attender"))
        assertFalse(xmlNoLabel.contains("(removed)"))
        assertFalse(xmlNoLabel.contains("w:val=\"808080\""))

        // A weekly sheet honours the same switch.
        val weeklyNoLabel = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(sunday, showRemovedLabel = false)
        )
        assertEquals("Removed Attender", sheetDisplayName(weeklyNoLabel.first { it.name == "Removed Attender" }, false))

        // Weekly sheet: removed member marked present that Sunday stays, with their check.
        val weekly = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(sunday)
        )
        assertEquals(listOf("Active Member", "Removed Attender"), weekly.map { it.name })
        assertTrue(weekly.first { it.name == "Removed Attender" }.isRemoved)
        assertFalse(weekly.first { it.name == "Active Member" }.isRemoved)
    }

    @Test
    fun removedMembersStillSortByProfileNameAndAttendance() {
        val deletedAt = 1_800_000_000_000L
        val members = listOf(
            member(1, "Zoe Active", Profile.W),
            member(2, "Aaron Removed", Profile.VISIT, deletedAt = deletedAt),
            member(3, "Mia Removed", Profile.VISIT, deletedAt = deletedAt)
        )
        val week1 = LocalDate.of(2026, 12, 6).toEpochDay()
        val week2 = LocalDate.of(2026, 12, 13).toEpochDay()
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = week1),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = week2),
            LegacyAttendance(personUuid = "person-3", dateEpochDay = week1)
        )
        val month = YearMonth.of(2026, 12)
        fun names(sort: SheetSort) = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(month, sort = sort)
        ).map { it.name }

        assertEquals(listOf("Zoe Active", "Aaron Removed", "Mia Removed"), names(SheetSort.PROFILE))
        assertEquals(listOf("Aaron Removed", "Mia Removed", "Zoe Active"), names(SheetSort.NAME))
        assertEquals(listOf("Aaron Removed", "Mia Removed", "Zoe Active"), names(SheetSort.ATTENDANCE))
    }

    @Test
    fun rowsExcludePersonsNotActiveDuringMonth() {
        fun millis(date: LocalDate): Long =
            date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

        val members = listOf(
            member(1, "Active", Profile.M, createdAt = millis(LocalDate.of(2026, 1, 1))),
            member(2, "Joined Later", Profile.M, createdAt = millis(LocalDate.of(2027, 1, 5))),
            member(
                3, "Archived Before", Profile.W,
                createdAt = millis(LocalDate.of(2026, 1, 1)),
                archivedAt = millis(LocalDate.of(2026, 11, 1)),
                isArchived = true
            ),
            member(
                4, "Archived During", Profile.W,
                createdAt = millis(LocalDate.of(2026, 1, 1)),
                archivedAt = millis(LocalDate.of(2026, 12, 20)),
                isArchived = true
            )
        )
        val sunday = LocalDate.of(2026, 12, 6).toEpochDay()
        val attendance = listOf(1, 3, 4).map {
            LegacyAttendance(personUuid = "person-$it", dateEpochDay = sunday)
        }
        val rows = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(YearMonth.of(2026, 12))
        )
        assertEquals(listOf("Active", "Archived During"), rows.map { it.name })
    }

    @Test
    fun weeksAndAgeComputed() {
        val members = listOf(
            member(1, "Maria Santos", Profile.W, birthdate = LocalDate.of(1990, 6, 15), phone = "0917 111 2222")
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 20).toEpochDay()),
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 11, 29).toEpochDay())
        )
        val rows = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(YearMonth.of(2026, 12))
        )
        assertEquals(setOf(1, 3), rows[0].attendedWeeks)
        assertEquals(36, rows[0].age)
        assertEquals("06/15/1990", rows[0].birthdateText)
        assertEquals("0917 111 2222", rows[0].phone)
    }

    @Test
    fun monthlyRowsExcludePersonsWithNoAttendance() {
        val members = listOf(
            member(1, "Present Person", Profile.M),
            member(2, "Absent Person", Profile.W)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        )
        val rows = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Monthly(YearMonth.of(2026, 12))
        )
        assertEquals(listOf("Present Person"), rows.map { it.name })
    }

    @Test
    fun weeklyRowsIncludeOnlyPersonsPresentOnSelectedSunday() {
        val members = listOf(
            member(1, "Present First Week", Profile.M, createdAt = 0L),
            member(2, "Present Second Week", Profile.W, createdAt = 0L),
            member(3, "Never Present", Profile.YA, createdAt = 0L)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay())
        )
        val firstWeek = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(LocalDate.of(2026, 12, 6))
        )
        assertEquals(listOf("Present First Week"), firstWeek.map { it.name })
        assertEquals(setOf(1), firstWeek[0].attendedWeeks)

        val secondWeek = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(LocalDate.of(2026, 12, 13))
        )
        assertEquals(listOf("Present Second Week"), secondWeek.map { it.name })
        assertEquals(setOf(2), secondWeek[0].attendedWeeks)
    }

    @Test
    fun weeklyRowsIncludePersonAddedAfterSelectedSunday() {
        fun millis(date: LocalDate): Long =
            date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

        val members = listOf(
            member(
                1, "Added Later", Profile.YA,
                createdAt = millis(LocalDate.of(2026, 12, 15))
            )
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay())
        )
        val rows = AttendanceSheetBuilder.buildRows(
            members, attendance, ExportPeriod.Weekly(LocalDate.of(2026, 12, 13))
        )
        assertEquals(listOf("Added Later"), rows.map { it.name })
    }

    @Test
    fun weeklyExportUsesSingleAttendanceColumnAndOwnFile() {
        val members = listOf(
            member(1, "Maria Clara Santos", Profile.W, createdAt = 0L),
            member(2, "Juan Dela Cruz", Profile.M, createdAt = 0L)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay())
        )
        val period = ExportPeriod.Weekly(LocalDate.of(2026, 12, 6))
        assertEquals("JILN_Attendance_December_2026_Week_1.docx", period.fileName)
        assertEquals("For the Week of: December 6, 2026", period.heading)
        assertEquals(
            "JILN_Attendance_December_2026.docx",
            ExportPeriod.Monthly(YearMonth.of(2026, 12)).fileName
        )

        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        assertEquals(listOf("Maria Clara Santos"), rows.map { it.name })
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)

        assertTrue(xml.contains("For the Week of: December 6, 2026"))
        assertFalse(xml.contains("For the Month of:"))
        assertTrue(xml.contains(">ATTENDANCE<"))
        assertTrue(xml.contains(">DEC 6<"))
        assertFalse(xml.contains(">WEEK<"))
        // Header 2 plus 24 data rows merge the five old week columns.
        assertEquals(
            AttendanceSheetBuilder.ROWS_PER_PAGE + 2,
            Regex("<w:gridSpan w:val=\\\"5\\\"/>" ).findAll(xml).count()
        )
        assertEquals(2, Regex("✓").findAll(xml).count())
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.newDocumentBuilder().parse(xml.byteInputStream())
    }

    @Test
    fun pageCountCalculation() {
        assertEquals(1, AttendanceSheetBuilder.pageCount(0))
        assertEquals(1, AttendanceSheetBuilder.pageCount(24))
        assertEquals(2, AttendanceSheetBuilder.pageCount(25))
        assertEquals(2, AttendanceSheetBuilder.pageCount(48))
        assertEquals(3, AttendanceSheetBuilder.pageCount(49))
    }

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
    fun sheetLayoutMatchesTemplateGrid() {
        // The bundled template grid must follow SHEET_COLUMN_TWIPS exactly,
        // so the preview and the DOCX can never drift apart.
        val xml = readDocumentXml(templateBytes())
        val grid = Regex("<w:gridCol w:w=\"(\\d+)\"/>").findAll(xml)
            .map { it.groupValues[1].toInt() }.toList()
        assertEquals(SHEET_COLUMN_TWIPS, grid)
        assertEquals(17280, SHEET_COLUMN_TWIPS.sum())
        // NAME widened, PROFILE narrowed, WEEK untouched.
        assertEquals(5100, SHEET_COLUMN_TWIPS[1])
        assertTrue(SHEET_COLUMN_TWIPS.subList(10, 17).all { it == 800 })
        assertTrue(SHEET_COLUMN_TWIPS.subList(2, 7).all { it == 420 })
    }

    @Test
    fun monthLineIsCentered() {
        val members = listOf(
            member(1, "Maria Clara Santos", Profile.W, createdAt = 0L)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        )
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)

        // The paragraph holding the month label is centre-aligned, with the
        // old left indent and tab stop/leader gone.
        val monthIndex = xml.indexOf("For the Month of:")
        assertTrue(monthIndex > 0)
        val paragraphStart = xml.lastIndexOf("<w:p ", monthIndex)
        val paragraph = xml.substring(paragraphStart, monthIndex)
        assertTrue("month paragraph should be centred", paragraph.contains("<w:jc w:val=\"center\"/>"))
        assertFalse("left indent must be removed", xml.contains("w:left=\"4600\""))
        assertFalse("tab stop must be removed", xml.contains("<w:tabs>"))
        assertTrue(xml.contains("For the Month of: December 2026"))
    }

    @Test
    fun docxGenerationInjectsDataAndKeepsTemplate() {
        val members = listOf(
            member(
                1, "Maria Clara Santos", Profile.W,
                birthdate = LocalDate.of(1990, 6, 15), phone = "0917 111 2222",
                createdAt = 0L
            ),
            member(2, "Juan Dela Cruz", Profile.M, birthdate = LocalDate.of(1985, 1, 20), createdAt = 0L),
            member(3, "Kid Andres", Profile.KIDS, birthdate = LocalDate.of(2018, 3, 9), createdAt = 0L)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 27).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay()),
            LegacyAttendance(personUuid = "person-3", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        )
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)

        assertTrue(xml.contains("For the Month of: December 2026"))
        assertFalse("tab leader run should be removed", xml.contains("<w:tab />"))
        assertTrue(xml.contains("Maria Clara Santos"))
        assertTrue(xml.contains("0917 111 2222"))
        assertTrue(xml.contains("06/15/1990"))
        // checks: Maria weeks 1,4 + profile W = 3; Juan week 2 + M = 2; Kid week1 + KIDS = 2 => 7
        assertEquals(7, Regex("✓").findAll(xml).count())
        // Template furniture preserved
        assertTrue(xml.contains("CELLPHONE NO."))
        assertTrue(xml.contains("NOTES:"))
        assertTrue(xml.contains("D3DEEF"))
        assertTrue(xml.contains("F4EBC4"))
        // Blank padding rows still numbered (24 rows on the single page)
        assertTrue(Regex("<w:t[^>]*>24</w:t>").containsMatchIn(xml))
    }

    @Test
    fun checkRunsUseSymbolFontSoWordRendersThem() {
        // Arial (the template default) has no U+2713 glyph, so Word could
        // show a missing-character box. Check runs must name a symbol font
        // that contains ✓, at 12 pt, for WEEK and PROFILE cells alike.
        val members = listOf(
            member(1, "Maria Clara Santos", Profile.W, createdAt = 0L)
        )
        val attendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        )
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)

        val checkIndices = Regex("✓").findAll(xml).map { it.range.first }.toList()
        assertEquals(2, checkIndices.size) // week 1 + profile W
        assertEquals("✓", DocxWriter.CHECK_MARK)
        val fontsXml = "<w:rFonts w:ascii=\"Segoe UI Symbol\" w:hAnsi=\"Segoe UI Symbol\" " +
            "w:eastAsia=\"Segoe UI Symbol\" w:cs=\"Segoe UI Symbol\"/>"
        for (index in checkIndices) {
            val runStart = xml.lastIndexOf("<w:r>", index)
            assertTrue("check run not found", runStart >= 0)
            val runXml = xml.substring(runStart, index)
            assertTrue("check run must name the symbol font: $runXml", runXml.contains(fontsXml))
            assertTrue("check run must be 12pt: $runXml", runXml.contains("<w:sz w:val=\"24\"/>"))
            // rFonts must precede b/color/sz in rPr child order.
            assertTrue(runXml.indexOf("<w:rFonts") < runXml.indexOf("<w:color"))
        }
        // Ordinary text keeps the template (Arial) default — no symbol font.
        val nameIndex = xml.indexOf("Maria Clara Santos")
        val nameRunStart = xml.lastIndexOf("<w:r>", nameIndex)
        assertFalse(xml.substring(nameRunStart, nameIndex).contains("Segoe UI Symbol"))
    }

    @Test
    fun docxMultiPageContinuesNumbering() {
        val members = (1..25).map { i ->
            member(
                i, "Person %02d".format(i), Profile.M,
                birthdate = LocalDate.of(1990, 1, i.coerceAtMost(28)), createdAt = 0L
            )
        }
        val attendance = members.map {
            LegacyAttendance(personUuid = it.uuid, dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay())
        }
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        assertEquals(2, AttendanceSheetBuilder.pageCount(rows.size))
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)
        assertTrue("page break expected", xml.contains("<w:br w:type=\"page\"/>"))
        assertTrue("logo/header repeated", xml.split("For the Month of:").size - 1 >= 2)
        assertTrue(Regex("<w:t[^>]*>25</w:t>").containsMatchIn(xml))
        // 25 profile checks (all M) + 25 week checks
        assertEquals(50, Regex("✓").findAll(xml).count())
        // One XML document: continuation pages must not repeat the XML
        // declaration or <w:document>/<w:body> tags (Word refuses files
        // whose document.xml is not well-formed).
        assertEquals(1, Regex("<\\?xml").findAll(xml).count())
        assertEquals(1, Regex("<w:document[\\s>]").findAll(xml).count())
        assertEquals(1, Regex("<w:body[\\s>]").findAll(xml).count())
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.newDocumentBuilder().parse(xml.byteInputStream())
    }

    @Test
    fun longNamesAreWrappedNotTruncatedInDocx() {
        // 70+ character name: the full text stays in the document and the row
        // is allowed to grow (atLeast) instead of clipping the second line.
        val longName = "Bartholomew Maximilian Fernandez-Dela Cruz Villanueva y Santos de los Reyes"
        val members = listOf(
            member(1, longName, Profile.M, manualAge = 40, phone = "+63 917 123 4567 local 890", createdAt = 0L),
            member(2, "Ana Reyes", Profile.W, manualAge = 34, createdAt = 0L)
        )
        val attendance = listOf(LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()))
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val xml = readDocumentXml(docx)
        assertTrue("full long name must be present", xml.contains(longName))
        assertFalse("no ellipsis truncation", xml.contains(longName.take(93) + "…"))
        assertTrue("wrapped rows may grow", xml.contains("<w:trHeight w:hRule=\"atLeast\" w:val=\"350\"/>"))
        assertFalse("no exact-height data rows remain", xml.contains("<w:trHeight w:hRule=\"exact\" w:val=\"350\"/>"))
        // The full phone number is kept too (Word wraps it in the 1900-twip cell).
        assertTrue(xml.contains("+63 917 123 4567 local 890"))
    }
    @Test
    fun generatesSampleDocxFileForVisualCheck() {
        // Deterministic sample used for the Word visual comparison step.
        val names = listOf(
            Triple("Pedro Reyes", Profile.M, LocalDate.of(1978, 4, 12)),
            Triple("Rosa Mendoza", Profile.W, LocalDate.of(1992, 9, 3)),
            Triple("Ana Marie Cruz", Profile.YA, LocalDate.of(2001, 1, 25)),
            Triple("Mark Joseph Santos", Profile.KKB, LocalDate.of(2010, 7, 19)),
            Triple("Althea Joy Ramos", Profile.KIDS, LocalDate.of(2019, 11, 30)),
            Triple("Guest First Timer", Profile.FT, null),
            Triple("Visiting Family", Profile.VISIT, null)
        )
        val members = names.mapIndexed { index, (name, profile, birth) ->
            member(
                (index + 1), name, profile, birthdate = birth,
                phone = if (birth != null) "0917 100 200${index}" else "",
                createdAt = 0L
            )
        }
        val sundays = DateUtils.sundaysOf(YearMonth.of(2026, 12))
        val attendance = mutableListOf<LegacyAttendance>()
        members.forEachIndexed { idx, m ->
            sundays.forEachIndexed { weekIdx, date ->
                if ((idx + weekIdx) % 3 != 0) {
                    attendance += LegacyAttendance(personUuid = m.uuid, dateEpochDay = date.toEpochDay())
                }
            }
        }
        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        val docx = DocxWriter.write(templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows))
        val outDir = File("build/testSample").apply { mkdirs() }
        val out = File(outDir, "JILN_Attendance_December_2026.docx")
        out.writeBytes(docx)
        assertTrue(out.exists() && out.length() > 10_000)
        println("Sample DOCX written to ${out.absolutePath}")
    }

    @Test
    fun generatesThreePageSampleDocxForVisualCheck() {
        // 60 dummy members -> 3 printed pages (24 + 24 + 12), so page 2
        // and page 3 continuation can be inspected visually in Word.
        val members = mutableListOf<Person>()
        val attendance = mutableListOf<LegacyAttendance>()
        val sundays = DateUtils.sundaysOf(YearMonth.of(2026, 12))
        val surnames = listOf(
            "Dela Cruz", "Santos", "Reyes", "Garcia", "Mendoza",
            "Torres", "Flores", "Ramos", "Aquino", "Navarro"
        )

        fun add(
            profile: Profile,
            firstNames: List<String>,
            index: Int,
            birthdate: LocalDate?,
            phone: String
        ) {
            val id = members.size + 1
            val fullName = "${firstNames[index % firstNames.size]} " +
                surnames[index % surnames.size]
            members += member(id, fullName, profile, birthdate = birthdate, phone = phone, createdAt = 0L)
            sundays.forEachIndexed { weekIdx, date ->
                if ((id.toInt() + weekIdx) % 3 != 0) {
                    attendance += LegacyAttendance(personUuid = "person-$id", dateEpochDay = date.toEpochDay())
                }
            }
        }

        val maleNames = listOf(
            "Jose", "Juan", "Pedro", "Paolo", "Marco",
            "Ramon", "Eduardo", "Ricardo", "Antonio", "Fernando"
        )
        val femaleNames = listOf(
            "Maria", "Ana", "Rosa", "Grace", "Luz",
            "Corazon", "Esperanza", "Josephine", "Remedios", "Gloria"
        )
        val youngAdultNames = listOf(
            "Christian", "Sarah", "John", "Mary", "Paul",
            "Ruth", "Mark", "Anna", "Joshua", "Angel"
        )
        val youthNames = listOf(
            "Joshua", "Angel", "Samuel", "Joyce", "Daniel",
            "Faith", "Gabriel", "Hope", "Miguel", "Charity"
        )
        val kidNames = listOf(
            "Enzo", "Mia", "Lucas", "Yna", "Noah", "Zia", "Eli", "Nia"
        )
        val guestNames = listOf("Alex", "Jordan", "Sam", "Jamie", "Robin", "Casey")
        val visitorNames = listOf("Pat", "Chris", "Taylor", "Morgan", "Jamie", "Riley")

        fun phone(): String = "0917 100 ${4001 + members.size}"

        for (i in 0 until 10) add(Profile.M, maleNames, i, LocalDate.of(1975 + i, 1, 15), phone())
        for (i in 0 until 10) add(Profile.W, femaleNames, i, LocalDate.of(1977 + i, 3, 20), phone())
        for (i in 0 until 10) add(Profile.YA, youngAdultNames, i, LocalDate.of(2000 + (i % 4), 6, 10), phone())
        for (i in 0 until 10) add(Profile.KKB, youthNames, i, LocalDate.of(2005 + (i % 8), 9, 5), phone())
        for (i in 0 until 8) add(Profile.KIDS, kidNames, i, LocalDate.of(2015 + i, 11, 25), phone())
        for (i in 0 until 6) {
            add(
                Profile.FT, guestNames, i,
                birthdate = if (i % 2 == 0) LocalDate.of(1990 + i, 2, 14) else null,
                phone = if (i % 3 == 0) "" else phone()
            )
        }
        for (i in 0 until 6) {
            add(
                Profile.VISIT, visitorNames, i,
                birthdate = if (i % 2 == 0) LocalDate.of(1985 + i, 7, 30) else null,
                phone = if (i % 3 == 0) "" else phone()
            )
        }

        val period = ExportPeriod.Monthly(YearMonth.of(2026, 12))
        val rows = AttendanceSheetBuilder.buildRows(members, attendance, period)
        assertEquals(60, rows.size)
        assertEquals(3, AttendanceSheetBuilder.pageCount(rows.size))

        val docx = DocxWriter.write(
            templateBytes(), period, AttendanceSheetBuilder.chunkPages(rows)
        )
        // Must stay a single well-formed XML document across all 3 pages.
        val xml = readDocumentXml(docx)
        assertEquals(3, xml.split("For the Month of:").size - 1)
        assertEquals(1, Regex("<\\?xml").findAll(xml).count())
        assertEquals(1, Regex("<w:body[\\s>]").findAll(xml).count())
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.newDocumentBuilder().parse(xml.byteInputStream())

        val outDir = File("build/testSample").apply { mkdirs() }
        val out = File(outDir, "JILN_Attendance_December_2026_3pages.docx")
        out.writeBytes(docx)
        assertTrue(out.exists() && out.length() > 10_000)
        println("3-page sample DOCX written to ${out.absolutePath}")
    }
}
