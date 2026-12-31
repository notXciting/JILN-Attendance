package ph.jiln.attendance.data

/** One sample person created by "Explore with sample data". */
data class DemoMember(
    val name: String,
    val profileCode: String,
    val age: Int,
    val phone: String = ""
)

/**
 * Temporary sample data offered on first-run setup (5.5). Everything created
 * by the demo is tagged so one tap removes it and leaves real data untouched:
 * the location name and gathering titles start with [TITLE_PREFIX] and every
 * demo member's notes carry [NOTE_TAG].
 */
object DemoData {
    const val LOCATION_NAME = "DEMO · Sample Church"
    const val NOTE_TAG = "[DEMO]"
    const val TITLE_PREFIX = "DEMO · "

    /** How many past services the demo fills with attendance. */
    const val PAST_SERVICES = 3

    val MEMBERS: List<DemoMember> = listOf(
        DemoMember("Demo Member · Juan", Profile.M.code, 42, "0917 000 0001"),
        DemoMember("Demo Member · Maria", Profile.W.code, 39, "0917 000 0002"),
        DemoMember("Demo Member · Ana", Profile.YA.code, 22),
        DemoMember("Demo Member · Ben", Profile.KKB.code, 15),
        DemoMember("Demo Member · Bea", Profile.KIDS.code, 9),
        DemoMember("Demo Visitor · Carlo", Profile.FT.code, 30)
    )

    fun isDemoPerson(person: Person): Boolean = person.notes.contains(NOTE_TAG)

    fun isDemoGathering(gathering: Gathering): Boolean =
        gathering.title.startsWith(TITLE_PREFIX)

    fun isDemoLocation(location: Location): Boolean = location.name.startsWith("DEMO")
}
