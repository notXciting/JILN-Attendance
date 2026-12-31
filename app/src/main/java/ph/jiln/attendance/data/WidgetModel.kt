package ph.jiln.attendance.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate

/** One member whose birthday falls on a given month/day (used by reminders). */
data class BirthdayLine(val month: Int, val day: Int, val name: String)

/**
 * What the home-screen widget shows: this week's service attendance and the
 * next gathering, plus the birthday lines the reminder receiver needs.
 * Stored locally in SharedPreferences by the app and read by the widget.
 */
data class WidgetSnapshot(
    val heading: String,
    val serviceTitle: String,
    val serviceDateEpochDay: Long,
    val present: Int,
    val total: Int,
    val ratePercent: Int,
    val recorded: Boolean,
    val nextLabel: String,
    val birthdays: List<BirthdayLine>
) {
    /** Big line on the widget, e.g. "24 of 40 present" or "Not recorded yet". */
    val countLabel: String
        get() = if (total <= 0) "No members yet"
        else if (!recorded) "Not recorded yet"
        else "$present of $total present"
}

object WidgetModel {

    const val DEFAULT_HEADING = "This Sunday"

    fun headingFor(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.SUNDAY -> "This Sunday"
        DayOfWeek.MONDAY -> "This Monday"
        DayOfWeek.TUESDAY -> "This Tuesday"
        DayOfWeek.WEDNESDAY -> "This Wednesday"
        DayOfWeek.THURSDAY -> "This Thursday"
        DayOfWeek.FRIDAY -> "This Friday"
        DayOfWeek.SATURDAY -> "This Saturday"
    }

    /** All active, non-guest, non-archived members whose birthday is today. */
    fun birthdaysOn(people: List<Person>, today: LocalDate): List<String> =
        people.asSequence()
            .filter { it.deletedAt == null && !it.isArchived && !it.isGuest && it.mergedIntoUuid == null }
            .filter { person ->
                val epoch = person.birthdateEpochDay ?: return@filter false
                val date = runCatching { LocalDate.ofEpochDay(epoch) }.getOrNull() ?: return@filter false
                date.monthValue == today.monthValue && date.dayOfMonth == today.dayOfMonth
            }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .toList()

    fun birthdayLines(people: List<Person>): List<BirthdayLine> =
        people.asSequence()
            .filter { it.deletedAt == null && !it.isArchived && !it.isGuest && it.mergedIntoUuid == null }
            .mapNotNull { person ->
                val epoch = person.birthdateEpochDay ?: return@mapNotNull null
                val date = runCatching { LocalDate.ofEpochDay(epoch) }.getOrNull() ?: return@mapNotNull null
                val name = person.name.trim()
                if (name.isEmpty()) null else BirthdayLine(date.monthValue, date.dayOfMonth, name)
            }
            .toList()

    /**
     * Builds the widget snapshot from the same [HomeModel] data Home uses,
     * so the widget and the Home hero never disagree.
     */
    fun build(
        today: LocalDate,
        weeklyServiceDay: DayOfWeek,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>
    ): WidgetSnapshot {
        val home = HomeModel.build(
            today = today,
            location = null,
            people = people,
            gatherings = gatherings,
            attendance = attendance,
            weeklyServiceDay = weeklyServiceDay
        )
        val service = home.thisSunday
        val next = home.nextGathering
        val nextDate = runCatching { LocalDate.ofEpochDay(next.dateEpochDay) }.getOrNull()
        val nextLabel = if (nextDate == null) "" else "Next: ${DateUtils.formatDisplay(nextDate)}"
        return WidgetSnapshot(
            heading = headingFor(weeklyServiceDay),
            serviceTitle = service.title,
            serviceDateEpochDay = service.dateEpochDay,
            present = service.present,
            total = service.total,
            ratePercent = service.ratePercent ?: 0,
            recorded = service.recorded,
            nextLabel = nextLabel,
            birthdays = birthdayLines(people)
        )
    }

    fun toJson(s: WidgetSnapshot): String = JSONObject().apply {
        put("heading", s.heading)
        put("serviceTitle", s.serviceTitle)
        put("serviceDateEpochDay", s.serviceDateEpochDay)
        put("present", s.present)
        put("total", s.total)
        put("ratePercent", s.ratePercent)
        put("recorded", s.recorded)
        put("nextLabel", s.nextLabel)
        put("birthdays", JSONArray().apply {
            for (b in s.birthdays) put(JSONObject().apply {
                put("month", b.month)
                put("day", b.day)
                put("name", b.name)
            })
        })
    }.toString()

    fun fromJson(json: String?): WidgetSnapshot? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(json)
            val arr = o.optJSONArray("birthdays") ?: JSONArray()
            val birthdays = (0 until arr.length()).mapNotNull { i ->
                val b = arr.optJSONObject(i) ?: return@mapNotNull null
                BirthdayLine(b.optInt("month"), b.optInt("day"), b.optString("name"))
            }
            WidgetSnapshot(
                heading = o.optString("heading", DEFAULT_HEADING),
                serviceTitle = o.optString("serviceTitle"),
                serviceDateEpochDay = o.optLong("serviceDateEpochDay"),
                present = o.optInt("present"),
                total = o.optInt("total"),
                ratePercent = o.optInt("ratePercent"),
                recorded = o.optBoolean("recorded"),
                nextLabel = o.optString("nextLabel"),
                birthdays = birthdays
            )
        }.getOrNull()
    }
}
