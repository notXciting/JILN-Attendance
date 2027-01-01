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
    /**
     * Days from today to the next birthday; when set it overrides
     * [birthMonth]/[birthDay] so a demo birthday always falls in the next
     * week no matter what day the demo is seeded on.
     */
    val birthdayInDays: Int? = null,
    val note: String = "",
    /** How many days ago the person joined; older records joined years ago. */
    val joinedDaysAgo: Int = 730,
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
 * home location, pastoral note) and attendance varies from service to service
 * over the last three months (13 weekly services), so reports, the Pulse, the
 * calendar, follow-up care and the ID cards all have something realistic to
 * show: regulars who miss a Sunday now and then, young adults and youth who
 * come when they can, first-timers and visitors on the latest Sunday, and one
 * member who stopped attending two months ago.
 */
object DemoData {
    const val LOCATION_NAME = "DEMO · Sample Church"
    const val NOTE_TAG = "[DEMO]"
    const val TITLE_PREFIX = "DEMO · "

    /** How many past services the demo fills with attendance (13 = about 3 months). */
    const val PAST_SERVICES = 13

    /** Sunday service time used for the demo gatherings (9:00 AM). */
    const val SERVICE_TIME_MINUTES = 9 * 60

    /** Anonymous walk-ins counted at the door for each demo service, oldest first. */
    val WALK_INS: List<Int> = listOf(2, 1, 3, 0, 2, 4, 1, 2, 0, 3, 2, 1, 5)

    /** Indices of every demo service, oldest first. */
    private val ALL: List<Int> = (0 until PAST_SERVICES).toList()

    private fun services(vararg missed: Int): List<Int> = ALL.filter { it !in missed }

    private fun since(first: Int, vararg missed: Int): List<Int> =
        (first until PAST_SERVICES).filter { it !in missed }

    private fun until(last: Int, vararg missed: Int): List<Int> =
        (0..last).filter { it !in missed }

    val MEMBERS: List<DemoMember> = listOf(
        // ---- regular members (adult men / women) ----
        DemoMember(
            name = "Juan Dela Cruz", profileCode = Profile.M.code, age = 42,
            phone = "0917 555 0142", gender = Gender.MALE.name, nickname = "Juan",
            birthMonth = 3, birthDay = 12, joinedDaysAgo = 1100,
            note = "Choir member, serves every Sunday. Missed one service when he had the flu. Sample record - safe to remove.",
            attended = services(7)
        ),
        DemoMember(
            name = "Maria Santos", profileCode = Profile.W.code, age = 39,
            phone = "0917 555 0187", gender = Gender.FEMALE.name, nickname = "Maria",
            birthMonth = 7, birthDay = 25, joinedDaysAgo = 760,
            note = "Women's ministry. Joined the church two years ago. Sample record - safe to remove.",
            attended = services(3, 10)
        ),
        DemoMember(
            name = "Ramon Villanueva", profileCode = Profile.M.code, age = 55,
            phone = "0917 555 0155", gender = Gender.MALE.name, nickname = "Ramon",
            birthdayInDays = 4, joinedDaysAgo = 2200,
            note = "Deacon. Opens the church every Sunday. Birthday this week - greet him. Sample record - safe to remove.",
            attended = services()
        ),
        DemoMember(
            name = "Elena Bautista", profileCode = Profile.W.code, age = 47,
            phone = "0917 555 0147", gender = Gender.FEMALE.name, nickname = "Elena",
            birthMonth = 4, birthDay = 18, joinedDaysAgo = 1400,
            note = "Sunday school teacher. Sample record - safe to remove.",
            attended = services(5, 6)
        ),
        DemoMember(
            name = "Mateo Diaz", profileCode = Profile.M.code, age = 61,
            phone = "0917 555 0161", gender = Gender.MALE.name, nickname = "Tito Mateo",
            birthMonth = 11, birthDay = 2, joinedDaysAgo = 1900,
            note = "Usher, retired school teacher. Sample record - safe to remove.",
            attended = services(4)
        ),
        DemoMember(
            name = "Rose Mendoza", profileCode = Profile.W.code, age = 52,
            phone = "0917 555 0152", gender = Gender.FEMALE.name, nickname = "Rose",
            birthMonth = 8, birthDay = 30, joinedDaysAgo = 900,
            note = "Prayer group leader. Sample record - safe to remove.",
            attended = services(1, 4, 8)
        ),
        DemoMember(
            name = "Grace Lim", profileCode = Profile.W.code, age = 41,
            phone = "0917 555 0141", gender = Gender.FEMALE.name, nickname = "Grace",
            birthdayInDays = 2, joinedDaysAgo = 600,
            note = "Worship team. Birthday this week - cake after the service. Sample record - safe to remove.",
            attended = services(2, 7)
        ),

        // ---- young adults ----
        DemoMember(
            name = "Mark Aquino", profileCode = Profile.YA.code, age = 29,
            phone = "0917 555 0129", gender = Gender.MALE.name, nickname = "Mark",
            birthMonth = 6, birthDay = 9, joinedDaysAgo = 380,
            note = "Young adult, works night shifts at a BPO. Comes when his schedule allows. Sample record - safe to remove.",
            attended = services(1, 3, 5, 8, 12)
        ),
        DemoMember(
            name = "Paul Garcia", profileCode = Profile.YA.code, age = 25,
            phone = "0917 555 0125", gender = Gender.MALE.name, nickname = "Paul",
            birthMonth = 10, birthDay = 21, joinedDaysAgo = 260,
            note = "College student, volunteers with the youth on weekends. Sample record - safe to remove.",
            attended = services(0, 2, 4, 6, 9, 11)
        ),
        DemoMember(
            name = "Jessa Ramos", profileCode = Profile.YA.code, age = 24,
            phone = "0917 555 0124", gender = Gender.FEMALE.name, nickname = "Jessa",
            birthMonth = 12, birthDay = 5, joinedDaysAgo = 410,
            note = "Nurse on shifting schedule. Sample record - safe to remove.",
            attended = services(1, 3, 5, 7, 8, 10, 12)
        ),
        DemoMember(
            name = "Alyssa Torres", profileCode = Profile.YA.code, age = 26,
            phone = "0917 555 0126", gender = Gender.FEMALE.name, nickname = "Alyssa",
            birthMonth = 4, birthDay = 27, joinedDaysAgo = 150,
            note = "Joined three months ago, growing steadily. Sample record - safe to remove.",
            attended = since(4, 8)
        ),

        // ---- young people (teens) ----
        DemoMember(
            name = "Ben Cruz", profileCode = Profile.KKB.code, age = 17,
            phone = "0917 555 0117", gender = Gender.MALE.name, nickname = "Ben",
            birthMonth = 5, birthDay = 19, joinedDaysAgo = 900,
            note = "Young people. Uses the family phone. Sample record - safe to remove.",
            attended = services(3, 10)
        ),
        DemoMember(
            name = "Kim Navarro", profileCode = Profile.KKB.code, age = 14,
            phone = "0917 555 0114", gender = Gender.FEMALE.name, nickname = "Kim",
            birthMonth = 3, birthDay = 28, joinedDaysAgo = 480,
            note = "Youth band, plays keys. Sample record - safe to remove.",
            attended = services(2, 6, 9, 12)
        ),
        DemoMember(
            name = "Daniel Flores", profileCode = Profile.KKB.code, age = 16,
            phone = "0917 555 0116", gender = Gender.MALE.name, nickname = "Daniel",
            birthMonth = 9, birthDay = 15, joinedDaysAgo = 700,
            note = "Youth, brings friends to Sunday service. Sample record - safe to remove.",
            attended = services(0, 4, 11)
        ),

        // ---- children ----
        DemoMember(
            name = "Bea Cruz", profileCode = Profile.KIDS.code, age = 8,
            phone = "0917 555 0117", gender = Gender.FEMALE.name, nickname = "Bea",
            birthMonth = 9, birthDay = 8, joinedDaysAgo = 900,
            note = "Children's class, Ben's sister. Shares the family phone. Sample record - safe to remove.",
            attended = services(2, 9, 12)
        ),
        DemoMember(
            name = "Sofia Reyes", profileCode = Profile.KIDS.code, age = 10,
            phone = "0917 555 0110", gender = Gender.FEMALE.name, nickname = "Sofia",
            birthMonth = 1, birthDay = 17, joinedDaysAgo = 520,
            note = "Children's class. Sample record - safe to remove.",
            attended = services(1, 4, 7, 10, 12)
        ),

        // ---- first-timers and visitors (latest services) ----
        DemoMember(
            name = "Carlo Mendoza", profileCode = Profile.FT.code, age = 31,
            phone = "0918 555 0131", gender = Gender.MALE.name, nickname = "Carlo",
            birthMonth = 1, birthDay = 21, joinedDaysAgo = 10,
            note = "First-timer, invited by Juan. Follow up this week. Sample record - safe to remove.",
            attended = listOf(12)
        ),
        DemoMember(
            name = "Noel Castillo", profileCode = Profile.FT.code, age = 35,
            phone = "0918 555 0135", gender = Gender.MALE.name, nickname = "Noel",
            birthMonth = 4, birthDay = 3, joinedDaysAgo = 20,
            note = "First-timer two weeks ago, came back with his wife. Follow up. Sample record - safe to remove.",
            attended = listOf(11, 12)
        ),
        DemoMember(
            name = "Liza Fernandez", profileCode = Profile.VISIT.code, age = 33,
            phone = "0918 555 0133", gender = Gender.FEMALE.name, nickname = "Liza",
            birthMonth = 6, birthDay = 22, joinedDaysAgo = 8,
            note = "Visitor from Cebu, invited by Grace. Returning home next week. Sample record - safe to remove.",
            attended = listOf(12)
        ),

        // ---- stopped attending (for follow-up care) ----
        DemoMember(
            name = "Patrick Ocampo", profileCode = Profile.YA.code, age = 27,
            phone = "0917 555 0127", gender = Gender.MALE.name, nickname = "Patrick",
            birthMonth = 2, birthDay = 11, joinedDaysAgo = 820,
            note = "Stopped attending about two months ago. Follow up with a call. Sample record - safe to remove.",
            attended = until(5)
        )
    )

    fun isDemoPerson(person: Person): Boolean = person.notes.contains(NOTE_TAG)

    fun isDemoGathering(gathering: Gathering): Boolean =
        gathering.title.startsWith(TITLE_PREFIX)

    fun isDemoLocation(location: Location): Boolean = location.name.startsWith("DEMO")

    /**
     * Birth date for a demo member whose [DemoMember.age] reads exactly as
     * given on [today]. Members with [DemoMember.birthdayInDays] get a
     * birthday that falls that many days after [today].
     */
    fun birthdateEpochDay(member: DemoMember, today: java.time.LocalDate): Long {
        val month: Int
        val day: Int
        val offset = member.birthdayInDays
        if (offset != null) {
            val next = today.plusDays(offset.toLong())
            month = next.monthValue
            day = next.dayOfMonth
        } else {
            month = member.birthMonth
            day = member.birthDay
        }
        val thisYear = java.time.LocalDate.of(today.year, month, day)
        val year = if (thisYear.isAfter(today)) today.year - member.age - 1 else today.year - member.age
        return java.time.LocalDate.of(year, month, day).toEpochDay()
    }

    /** Next birthday (this year or next) for a demo member, as days from [today]. */
    fun daysUntilBirthday(member: DemoMember, today: java.time.LocalDate): Int {
        val birth = java.time.LocalDate.ofEpochDay(birthdateEpochDay(member, today))
        var next = java.time.LocalDate.of(today.year, birth.monthValue, birth.dayOfMonth)
        if (next.isBefore(today)) next = java.time.LocalDate.of(today.year + 1, birth.monthValue, birth.dayOfMonth)
        return java.time.temporal.ChronoUnit.DAYS.between(today, next).toInt()
    }
}
