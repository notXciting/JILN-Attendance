package ph.jiln.attendance.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Members CSV (5.0): the one member-only file the app can both export and
 * import. The export writes one header row and one person per row; the same
 * file (or one an AI writes in the same shape) imports back.
 *
 * Import is deliberately forgiving about header names, column order, profile
 * names ("Young Adult" / "YA"), gender ("Male" / "M") and dates
 * ("1990-05-14" / "05/14/1990"), and ignores any extra columns. Duplicates
 * (against people already in the app or earlier rows of the same file) are
 * skipped, never overwritten. Every row is reported back with a status so the
 * screen can preview exactly what will happen before anything is saved.
 *
 * Pure JVM (no Android types) so every rule is unit-tested.
 */
object MemberCsv {

    /** Export columns, in order. Import matches headers by name, not position. */
    val headers: List<String> = listOf(
        "Name", "Nickname", "Phone", "Birthdate", "Age", "Gender",
        "Profile", "Second profile", "Status", "Notes", "Archived", "Removed"
    )

    const val MIME = "text/csv"

    /** The one-line format hint shown on the import preview. */
    val formatHint: String = headers.joinToString(", ")

    fun fileName(today: LocalDate = LocalDate.now()): String =
        "JILN_Members_${today.format(DateTimeFormatter.ISO_LOCAL_DATE)}.csv"

    /**
     * One CSV row per person. Merged-away people are always left out; people
     * in the Trash (removed) are written only when [includeRemoved] is true,
     * with the date they were removed in the `Removed` column. Archived
     * people are always written (with Archived = Yes).
     */
    fun export(
        people: List<Person>,
        includeRemoved: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val rows = people
            .filter { it.mergedIntoUuid == null && (includeRemoved || !it.isDeleted) }
            .sortedWith(compareBy({ it.name.lowercase(Locale.ROOT) }, { it.uuid }))
        return buildString {
            append('\uFEFF')
            append(csvLine(headers))
            append("\r\n")
            for (person in rows) {
                append(csvLine(exportRow(person, zone)))
                append("\r\n")
            }
        }
    }

    private fun exportRow(person: Person, zone: ZoneId): List<String> = listOf(
        person.name,
        person.preferredName.orEmpty(),
        person.phone,
        person.birthdateEpochDay
            ?.let { DateTimeFormatter.ISO_LOCAL_DATE.format(LocalDate.ofEpochDay(it)) }
            .orEmpty(),
        // Age is only exported when there is no birthdate: the birthdate wins.
        if (person.birthdateEpochDay == null) person.manualAge?.toString().orEmpty() else "",
        person.genderEnum?.label.orEmpty(),
        person.profileEnum.code,
        person.secondaryProfileEnum?.code.orEmpty(),
        if (person.isGuest) "Guest" else "Member",
        person.notes,
        if (person.isArchived) "Yes" else "No",
        person.deletedAt
            ?.let { DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(it).atZone(zone).toLocalDate()) }
            .orEmpty()
    )

    // ------------------------------------------------------------------
    // Import
    // ------------------------------------------------------------------

    enum class Status {
        NEW,
        DUPLICATE,
        INVALID,
        /** The row is flagged as Removed (in the Trash): left out, never re-added. */
        SKIPPED
    }

    /** One file row, as it will be shown in the import preview. */
    data class Row(
        val line: Int,
        val name: String,
        val summary: String,
        val status: Status,
        val reason: String = ""
    )

    /**
     * What importing [rows] would do: the people that would be added
     * ([people]), duplicates that will be skipped and rows that need fixing.
     */
    data class Plan(
        val rows: List<Row>,
        val people: List<Person>,
        val duplicateCount: Int,
        val invalidCount: Int,
        val fatal: String? = null,
        /** Rows flagged as removed in the file: skipped, not imported. */
        val skippedCount: Int = 0
    ) {
        val newCount: Int get() = people.size
        val canImport: Boolean get() = fatal == null && people.isNotEmpty()
    }

    /** A parsed CSV record with the physical line it starts on (1-based). */
    internal data class CsvRecord(val line: Int, val fields: List<String>)

    /**
     * Reads [text] and says what importing it would do. [existing] is the
     * current member list (archived people included, so an archived name is
     * still recognised as a duplicate). Rows without an age, gender or
     * profile default to Young Adult (YA), the same default the add-member
     * form uses; the preview summary shows the profile that was chosen.
     */
    fun plan(
        text: String,
        existing: List<Person>,
        today: LocalDate = LocalDate.now(),
        homeLocationUuid: String = SyncIds.mainChurchUuid
    ): Plan {
        val records = parseRecords(text)
        if (records.isEmpty()) return fatal("The file is empty.")
        val header = headerIndex(records.first().fields)
        if (header.name < 0) {
            return fatal(
                "No Name column found. The first row should be the header " +
                    "($formatHint). Export members first to get a file in this format."
            )
        }
        val live = existing.filter { !it.isDeleted && it.mergedIntoUuid == null }
        val rows = mutableListOf<Row>()
        val accepted = mutableListOf<Person>()
        var duplicates = 0
        var invalid = 0
        var skipped = 0

        for (record in records.drop(1)) {
            val fields = record.fields
            fun cell(column: Int): String =
                if (column in fields.indices) fields[column].trim() else ""

            val name = cell(header.name)
            if (name.isBlank()) {
                rows += Row(record.line, "(no name)", "", Status.INVALID, "Name is blank.")
                invalid++
                continue
            }

            // 5.0: a row exported from the Trash or flagged Removed is never
            // brought back; it is skipped and said so in the preview.
            val removedCell = cell(header.removed)
            if (removedCell.isNotBlank() && removedCell.lowercase(Locale.ROOT) !in NOT_REMOVED) {
                rows += Row(record.line, name, "", Status.SKIPPED, "Marked removed in file ($removedCell) — skipped.")
                skipped++
                continue
            }

            val problems = mutableListOf<String>()
            val nickname = cell(header.nickname).takeIf { it.isNotBlank() }
            val phone = cell(header.phone).takeIf { it.isNotBlank() && it != "-" }.orEmpty()

            val birthRaw = cell(header.birthdate)
            val birthdate = if (birthRaw.isBlank() || birthRaw == "-") null else parseBirthdate(birthRaw)
            if (birthRaw.isNotBlank() && birthRaw != "-" && birthdate == null) {
                problems += "Birthdate \"$birthRaw\" is not a date (use YYYY-MM-DD)."
            }

            val ageRaw = cell(header.age)
            var manualAge: Int? = null
            if (ageRaw.isNotBlank() && ageRaw != "-") {
                val parsed = ageRaw.toIntOrNull()
                if (parsed == null || parsed !in 0..120) {
                    problems += "Age \"$ageRaw\" is not a number from 0 to 120."
                } else {
                    manualAge = parsed
                }
            }

            val genderRaw = cell(header.gender)
            val gender: Gender? = when {
                genderRaw.isBlank() || genderRaw == "-" -> null
                else -> parseGender(genderRaw)
            }
            if (genderRaw.isNotBlank() && genderRaw != "-" && gender == null) {
                problems += "Gender \"$genderRaw\" is not Male or Female."
            }

            val statusRaw = cell(header.status)
            val status: PersonStatus = when (statusRaw.lowercase(Locale.ROOT)) {
                "", "-", "member", "regular", "active" -> PersonStatus.MEMBER
                "guest", "g" -> PersonStatus.GUEST
                else -> {
                    problems += "Status \"$statusRaw\" is not Member or Guest."
                    PersonStatus.MEMBER
                }
            }

            val profileRaw = cell(header.profile)
            val parsedProfile = if (profileRaw.isBlank() || profileRaw == "-") null else parseProfile(profileRaw)
            if (profileRaw.isNotBlank() && profileRaw != "-" && parsedProfile == null) {
                problems += "Profile \"$profileRaw\" is not one of " +
                    Profile.entries.joinToString(", ") { it.code } + "."
            }
            val secondRaw = cell(header.second)
            val parsedSecond = if (secondRaw.isBlank() || secondRaw == "-") null else parseProfile(secondRaw)
            if (secondRaw.isNotBlank() && secondRaw != "-" && (parsedSecond == null || !parsedSecond.isGuest)) {
                problems += "Second profile \"$secondRaw\" must be First Timer (FT) or Visitor (VISIT)."
            }

            val archived = cell(header.archived).lowercase(Locale.ROOT) in setOf("yes", "y", "true", "1", "x")

            val knownAge = birthdate?.let { DateUtils.ageOn(it, today) } ?: manualAge
            val derived = if (status == PersonStatus.GUEST) null else DateUtils.suggestedProfile(knownAge, gender)
            val primary: Profile? = when (status) {
                PersonStatus.GUEST -> {
                    if (parsedProfile != null && !parsedProfile.isGuest) {
                        problems += "Guests use the First Timer (FT) or Visitor (VISIT) profile — a guest cannot be an age-band profile."
                        null
                    } else {
                        parsedProfile ?: Profile.FT
                    }
                }
                PersonStatus.MEMBER -> when {
                    derived != null -> {
                        // 5.0 fix: an explicit Profile column that disagrees with
                        // the age band is no longer overwritten silently — the
                        // row is flagged in the preview instead.
                        if (parsedProfile?.isAgeBand == true && parsedProfile != derived) {
                            problems += "Profile ${parsedProfile.code} (${parsedProfile.title}) does not match age $knownAge — " +
                                "${derived.title} (${derived.code}) is derived from the birthdate/age. Fix the Profile or the date."
                            null
                        } else {
                            derived
                        }
                    }
                    parsedProfile?.isAgeBand == true -> {
                        if (knownAge != null && knownAge >= 36 && parsedProfile != Profile.M && parsedProfile != Profile.W) {
                            problems += "Age $knownAge is 36 or above: add Gender (Male/Female) or set Profile to M or W."
                            null
                        } else {
                            parsedProfile
                        }
                    }
                    knownAge != null -> {
                        problems += "Age $knownAge is 36 or above: add Gender (Male/Female) or set Profile to M or W."
                        null
                    }
                    // No age at all: the form's own default for a new member
                    // (YA) stands, and the preview shows it so it can be fixed
                    // on the member page later.
                    else -> Profile.YA
                }
            }
            val secondary: Profile? = when {
                status == PersonStatus.GUEST -> null
                primary == null -> null
                else -> {
                    val candidate = parsedSecond ?: parsedProfile?.takeIf { it.isGuest }
                    ProfileRules.secondaryFor(primary, candidate)
                }
            }

            val person = Person(
                uuid = "",
                name = name,
                preferredName = nickname,
                phone = phone,
                birthdateEpochDay = birthdate?.toEpochDay(),
                manualAge = if (birthdate == null) manualAge else null,
                gender = gender?.name,
                profile = (primary ?: Profile.FT).code,
                secondaryProfile = secondary?.code,
                status = status.name,
                notes = cell(header.notes),
                homeLocationUuid = homeLocationUuid,
                isArchived = archived
            )
            val summary = summaryOf(person, today)

            if (problems.isNotEmpty()) {
                rows += Row(record.line, name, summary, Status.INVALID, problems.joinToString(" "))
                invalid++
                continue
            }

            val existingMatch = live.firstOrNull { isDuplicate(person, it) }
            if (existingMatch != null) {
                rows += Row(
                    record.line, name, summary, Status.DUPLICATE,
                    "Already in the app as \"${existingMatch.name}\" — skipped."
                )
                duplicates++
                continue
            }
            val fileMatch = accepted.firstOrNull { isDuplicate(person, it) }
            if (fileMatch != null) {
                rows += Row(
                    record.line, name, summary, Status.DUPLICATE,
                    "Repeats \"${fileMatch.name}\" from line ${rows.firstOrNull { it.name == fileMatch.name }?.line ?: "?"} — skipped."
                )
                duplicates++
                continue
            }
            accepted += person
            rows += Row(record.line, name, summary, Status.NEW)
        }

        return Plan(
            rows = rows,
            people = accepted,
            duplicateCount = duplicates,
            invalidCount = invalid,
            skippedCount = skipped
        )
    }

    private val NOT_REMOVED = setOf("-", "no", "n", "false", "0")

    /** Short preview line: every status count that is not zero. */
    fun summaryLine(plan: Plan): String = buildList {
        add("${plan.newCount} new")
        add("${plan.duplicateCount} duplicate${if (plan.duplicateCount == 1) "" else "s"} skipped")
        if (plan.skippedCount > 0) {
            add("${plan.skippedCount} marked removed skipped")
        }
        add("${plan.invalidCount} need${if (plan.invalidCount == 1) "s" else ""} fixing")
    }.joinToString(" · ")

    private fun fatal(message: String) = Plan(emptyList(), emptyList(), 0, 0, message)

    /** Short readable one-liner for the preview, e.g. "YA+FT · age 24 · 0917 123 4567". */
    private fun summaryOf(person: Person, today: LocalDate): String = buildList {
        add(person.profileDisplayCode)
        DateUtils.ageOf(person, today)?.let { add("age $it") }
        if (person.isGuest) add("guest")
        if (person.phone.isNotBlank()) add(person.phone)
        if (person.isArchived) add("archived")
    }.joinToString(" · ")

    // ------------------------------------------------------------------
    // Duplicate rule
    // ------------------------------------------------------------------

    /**
     * Duplicate when the names match (ignoring case and spacing) and the
     * phone digits or the birthdate match too. A row with no phone and no
     * birthdate matches on name alone; a different phone (or birthdate)
     * proves two people with the same name are different, unless the other
     * detail still matches. When both sides carry a detail but on different
     * fields (one phone only, one birthdate only) nothing proves they are
     * the same person, so the row is treated as new (5.0 fix).
     */
    internal fun isDuplicate(a: Person, b: Person): Boolean {
        if (normName(a.name) != normName(b.name)) return false
        val pa = digits(a.phone)
        val pb = digits(b.phone)
        val ba = a.birthdateEpochDay
        val bb = b.birthdateEpochDay
        val phoneEqual = pa.isNotEmpty() && pb.isNotEmpty() && pa == pb
        val birthEqual = ba != null && bb != null && ba == bb
        if (phoneEqual || birthEqual) return true
        val phoneConflict = pa.isNotEmpty() && pb.isNotEmpty() && pa != pb
        val birthConflict = ba != null && bb != null && ba != bb
        if (phoneConflict || birthConflict) return false
        // Only a side with no phone and no birthdate (a name-only handwritten
        // row, or a name-only existing member) matches on the name alone.
        val aHasDetail = pa.isNotEmpty() || ba != null
        val bHasDetail = pb.isNotEmpty() || bb != null
        return !aHasDetail || !bHasDetail
    }

    private fun normName(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun digits(text: String): String =
        text.filter { it.isDigit() }.trimStart('0')

    // ------------------------------------------------------------------
    // CSV reading
    // ------------------------------------------------------------------

    /** RFC 4180 reading with leniency: BOM, CRLF, quoted fields, blank lines skipped. */
    internal fun parseRecords(text: String): List<CsvRecord> {
        val records = mutableListOf<CsvRecord>()
        val n = text.length
        var i = if (text.startsWith("\uFEFF")) 1 else 0
        var line = 1
        while (i < n) {
            val c0 = text[i]
            if (c0 == '\r' || c0 == '\n') {
                if (c0 == '\r' && i + 1 < n && text[i + 1] == '\n') i++
                i++
                line++
                continue
            }
            val startLine = line
            val fields = mutableListOf<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var done = false
            while (i < n && !done) {
                val c = text[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < n && text[i + 1] == '"') {
                            sb.append('"')
                            i += 2
                        } else {
                            inQuotes = false
                            i++
                        }
                    } else {
                        if (c == '\n') line++
                        sb.append(c)
                        i++
                    }
                } else when (c) {
                    '"' -> {
                        inQuotes = true
                        i++
                    }
                    ',' -> {
                        fields += sb.toString()
                        sb.setLength(0)
                        i++
                    }
                    '\r', '\n' -> {
                        if (c == '\r' && i + 1 < n && text[i + 1] == '\n') i++
                        i++
                        line++
                        done = true
                    }
                    else -> {
                        sb.append(c)
                        i++
                    }
                }
            }
            fields += sb.toString()
            if (fields.all { it.isBlank() }) continue
            records += CsvRecord(startLine, fields)
        }
        return records
    }

    private fun csvLine(fields: List<String>): String = fields.joinToString(",") { escape(it) }

    private fun escape(field: String): String {
        val needsQuotes = field.contains(',') || field.contains('"') ||
            field.contains('\n') || field.contains('\r') || field != field.trim()
        return if (needsQuotes) "\"" + field.replace("\"", "\"\"") + "\"" else field
    }

    // ------------------------------------------------------------------
    // Header and value parsing
    // ------------------------------------------------------------------

    private data class Columns(
        val name: Int = -1,
        val nickname: Int = -1,
        val phone: Int = -1,
        val birthdate: Int = -1,
        val age: Int = -1,
        val gender: Int = -1,
        val profile: Int = -1,
        val second: Int = -1,
        val status: Int = -1,
        val notes: Int = -1,
        val archived: Int = -1,
        val removed: Int = -1
    )

    private fun normKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")

    private fun headerIndex(header: List<String>): Columns {
        var c = Columns()
        header.forEachIndexed { index, raw ->
            when (normKey(raw)) {
                "name", "fullname", "membername", "personname" -> c = c.copy(name = index)
                "nickname", "nick", "preferredname", "preferred", "aka" -> c = c.copy(nickname = index)
                "phone", "phonenumber", "contact", "contactnumber", "mobile", "mobilenumber",
                "cellphone", "cellphonenumber", "number", "tel", "telephone" -> c = c.copy(phone = index)
                "birthdate", "birthday", "birthdaydate", "dateofbirth", "dob", "birth" ->
                    c = c.copy(birthdate = index)
                "age", "years", "yearsold" -> c = c.copy(age = index)
                "gender", "sex" -> c = c.copy(gender = index)
                "profile", "mainprofile", "primaryprofile", "memberprofile" -> c = c.copy(profile = index)
                "secondprofile", "secondaryprofile", "secondcheck", "optionalprofile" ->
                    c = c.copy(second = index)
                "status", "personstatus", "memberstatus", "type" -> c = c.copy(status = index)
                "notes", "note", "remarks", "comment", "comments" -> c = c.copy(notes = index)
                "archived", "isarchived", "archive" -> c = c.copy(archived = index)
                "removed", "isremoved", "removedat", "deleted", "deletedat", "intrash" ->
                    c = c.copy(removed = index)
            }
        }
        return c
    }

    internal fun parseGender(raw: String): Gender? = when (normKey(raw)) {
        "m", "male", "man", "men", "lalaki" -> Gender.MALE
        "f", "female", "woman", "women", "babae" -> Gender.FEMALE
        else -> null
    }

    internal fun parseProfile(raw: String): Profile? {
        val key = normKey(raw)
        if (key.isEmpty()) return null
        Profile.entries.firstOrNull { it.code.lowercase(Locale.ROOT) == key }?.let { return it }
        return when (key) {
            "men", "man", "adultmen", "adultman" -> Profile.M
            "women", "woman", "adultwomen", "adultwoman" -> Profile.W
            "youngadult", "youngadults" -> Profile.YA
            "youngpeople", "youngperson", "youth" -> Profile.KKB
            "children", "child", "kids", "kid" -> Profile.KIDS
            "firsttimer", "firsttimers" -> Profile.FT
            "visitor", "visitors", "visit" -> Profile.VISIT
            else -> null
        }
    }

    private val dateFormats: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("uuuu/M/d", Locale.US),
        DateTimeFormatter.ofPattern("M/d/uuuu", Locale.US),
        DateTimeFormatter.ofPattern("M-d-uuuu", Locale.US),
        DateTimeFormatter.ofPattern("d MMM uuuu", Locale.US),
        DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.US),
        DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US),
        DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.US)
    )

    internal fun parseBirthdate(raw: String): LocalDate? {
        val candidates = listOf(raw.trim(), raw.trim().substringBefore('T').trim()).distinct()
        for (text in candidates) {
            if (text.isEmpty()) continue
            for (format in dateFormats) {
                try {
                    val date = LocalDate.parse(text, format)
                    if (date.year in 1850..2100) return date
                } catch (_: DateTimeParseException) {
                    // try the next shape
                }
            }
        }
        return null
    }
}
