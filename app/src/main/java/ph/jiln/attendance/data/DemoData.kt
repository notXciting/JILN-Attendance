package ph.jiln.attendance.data

/** One sample person created by "Explore with sample data". */
data class DemoMember(
    val name: String,
    val profileCode: String,
    val age: Int,
    val phone: String = "",
    val gender: String = "",
    val nickname: String = "",
    val birthMonth: Int = 1,
    val birthDay: Int = 1,
    val note: String = "",
    /** Indices of the seeded past services (0 = oldest) this person attended. */
    val attended: List<Int> = emptyList()
)

/**
 * Temporary sample data offered on first-run setup (5.5) and in Settings.
 * Everything created by the demo is tagged so one tap removes it and leaves
 * real data untouched: the location name and gathering titles start with
 * [TITLE_PREFIX] and every demo member's notes carry [NOTE_TAG].
 *
 * The records are filled in like real ones (phone, birthday, gender, nickname,
 * home location, pastoral note) and attendance varies from service to service,
 * so reports, the Pulse, the calendar and the ID cards all have something
 * realistic to show.
 */
object DemoData {
    const val LOCATION_NAME = "DEMO · Sample Church"
    const val NOTE_TAG = "[DEMO]"
    const val TITLE_PREFIX = "DEMO · "

    /** How many past services the demo fills with attendance. */
    const val PAST_SERVICES = 3

    /** Sunday service time used for the demo gatherings (9:00 AM). */
    const val SERVICE_TIME_MINUTES = 9 * 60

    val MEMBERS: List<DemoMember> = listOf(
        DemoMember(
            name = "Juan Dela Cruz", profileCode = Profile.M.code, age = 42,
            phone = "0917 555 0142", gender = Gender.MALE.name, nickname = "Juan",
            birthMonth = 3, birthDay = 12,
            note = "Choir member, serves every Sunday. Sample record - safe to remove.",
            attended = listOf(0, 1, 2)
        ),
        DemoMember(
            name = "Maria Santos", profileCode = Profile.W.code, age = 39,
            phone = "0917 555 0187", gender = Gender.FEMALE.name, nickname = "Maria",
            birthMonth = 7, birthDay = 25,
            note = "Women's ministry. Joined the church last year. Sample record - safe to remove.",
            attended = listOf(0, 2)
        ),
        DemoMember(
            name = "Ana Reyes", profileCode = Profile.YA.code, age = 27,
            phone = "0917 555 0127", gender = Gender.FEMALE.name, nickname = "Ana",
            birthMonth = 11, birthDay = 3,
            note = "Young adult, helps with the youth. Sample record - safe to remove.",
            attended = listOf(1, 2)
        ),
        DemoMember(
            name = "Ben Cruz", profileCode = Profile.KKB.code, age = 17,
            phone = "0917 555 0117", gender = Gender.MALE.name, nickname = "Ben",
            birthMonth = 5, birthDay = 19,
            note = "Young people. Uses the family phone. Sample record - safe to remove.",
            attended = listOf(1)
        ),
        DemoMember(
            name = "Bea Cruz", profileCode = Profile.KIDS.code, age = 8,
            phone = "0917 555 0117", gender = Gender.FEMALE.name, nickname = "Bea",
            birthMonth = 9, birthDay = 8,
            note = "Children's class, Ben's sister. Sample record - safe to remove.",
            attended = listOf(0)
        ),
        DemoMember(
            name = "Carlo Mendoza", profileCode = Profile.FT.code, age = 31,
            phone = "0918 555 0131", gender = Gender.MALE.name, nickname = "Carlo",
            birthMonth = 1, birthDay = 21,
            note = "First-timer, invited by Juan. Follow up this week. Sample record - safe to remove.",
            attended = listOf(2)
        )
    )

    fun isDemoPerson(person: Person): Boolean = person.notes.contains(NOTE_TAG)

    fun isDemoGathering(gathering: Gathering): Boolean =
        gathering.title.startsWith(TITLE_PREFIX)

    fun isDemoLocation(location: Location): Boolean = location.name.startsWith("DEMO")

    /**
     * Birth date for a demo member whose [DemoMember.age] reads exactly as
     * given on [today].
     */
    fun birthdateEpochDay(member: DemoMember, today: java.time.LocalDate): Long {
        val thisYear = java.time.LocalDate.of(today.year, member.birthMonth, member.birthDay)
        val year = if (thisYear.isAfter(today)) today.year - member.age - 1 else today.year - member.age
        return java.time.LocalDate.of(year, member.birthMonth, member.birthDay).toEpochDay()
    }
}
