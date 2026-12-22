package ph.jiln.attendance.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Pure date helpers (java.time). Kept Android-free so they are unit-testable. */
object DateUtils {

    private val displayFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US)
    private val shortFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val sheetBirthFmt = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US)
    private val monthYearFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val fileMonthFmt = DateTimeFormatter.ofPattern("MMMM_yyyy", Locale.US)
    private val sheetWeekFmt = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
    private val sheetWeekShortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun epochDay(date: LocalDate): Long = date.toEpochDay()
    fun fromEpochDay(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)

    fun formatDisplay(date: LocalDate): String = date.format(displayFmt)
    fun formatShort(date: LocalDate): String = date.format(shortFmt)
    fun formatSheetBirthdate(date: LocalDate): String = date.format(sheetBirthFmt)
    fun formatMonthYear(yearMonth: YearMonth): String = yearMonth.format(monthYearFmt)
    fun formatFileMonth(yearMonth: YearMonth): String = yearMonth.format(fileMonthFmt)
    fun formatSheetWeek(date: LocalDate): String = date.format(sheetWeekFmt)
    fun formatSheetWeekShort(date: LocalDate): String =
        date.format(sheetWeekShortFmt).uppercase(Locale.US)
    fun formatFileWeek(date: LocalDate): String =
        "${YearMonth.from(date).format(fileMonthFmt)}_Week_${weekColumn(date)}"

    /** All Sundays of the month, in order. */
    fun sundaysOf(yearMonth: YearMonth): List<LocalDate> {
        var sunday = yearMonth.atDay(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val result = mutableListOf<LocalDate>()
        while (yearMonth == YearMonth.from(sunday)) {
            result += sunday
            sunday = sunday.plusWeeks(1)
        }
        return result
    }

    /**
     * Sheet column (1..5) for a service date: the calendar-week rule used by
     * the printed sheet. Days 1-7 -> 1, 8-14 -> 2, 15-21 -> 3, 22-28 -> 4, 29-31 -> 5.
     * Sundays always land in distinct columns this way.
     */
    fun weekColumn(date: LocalDate): Int = ((date.dayOfMonth - 1) / 7) + 1

    fun ageOn(birthdate: LocalDate, on: LocalDate): Int {
        var age = on.year - birthdate.year
        if (on.monthValue < birthdate.monthValue ||
            (on.monthValue == birthdate.monthValue && on.dayOfMonth < birthdate.dayOfMonth)
        ) {
            age--
        }
        return age.coerceAtLeast(0)
    }

    fun ageOf(member: Person, on: LocalDate): Int? {
        member.birthdateEpochDay?.let { return ageOn(fromEpochDay(it), on) }
        return member.manualAge
    }

    /** Suggested profile from age bands + gender; FT/VISIT are never auto-suggested. */
    fun suggestedProfile(age: Int?, gender: Gender?): Profile? {
        if (age == null) return null
        return when {
            age <= 2 -> Profile.KIDS
            age in 3..12 -> Profile.KIDS
            age in 13..22 -> Profile.KKB
            age in 23..35 -> Profile.YA
            gender == Gender.MALE -> Profile.M
            gender == Gender.FEMALE -> Profile.W
            else -> null
        }
    }

    fun monthRange(yearMonth: YearMonth): Pair<LocalDate, LocalDate> =
        yearMonth.atDay(1) to yearMonth.atEndOfMonth()

    /** The most relevant Sunday to open attendance on: today if Sunday, else the
     *  latest Sunday in the month up to today, else the first Sunday. */
    fun defaultSunday(yearMonth: YearMonth, today: LocalDate = LocalDate.now()): LocalDate? {
        val sundays = sundaysOf(yearMonth)
        if (sundays.isEmpty()) return null
        if (YearMonth.from(today) == yearMonth && today.dayOfWeek == DayOfWeek.SUNDAY) return today
        return sundays.lastOrNull { !it.isAfter(today) } ?: sundays.first()
    }

    fun isSunday(date: LocalDate): Boolean = date.dayOfWeek == DayOfWeek.SUNDAY
}
