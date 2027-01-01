package ph.jiln.attendance.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/** One gathering's attendance pulse. Pure data. */
data class GatheringPulse(
    val gatheringUuid: String,
    val dateEpochDay: Long,
    val title: String,
    val present: Int,
    val total: Int,
    val recorded: Boolean
) {
    /** 0..100, or null when there are no members to count. */
    val ratePercent: Int?
        get() = if (total <= 0) null else ((present * 100.0) / total).roundToInt().coerceIn(0, 100)
}

/** One item of the first-run setup checklist. */
data class SetupStep(
    val id: String,
    val title: String,
    val detail: String,
    val done: Boolean
)

/** Everything the Home command center shows, computed once per data change. */
data class HomeSnapshot(
    val locationName: String,
    val todayEpochDay: Long,
    /** A gathering happening today, if any. */
    val todayGathering: GatheringPulse?,
    /** The next gathering on or after today (a real one, or the next Sunday). */
    val nextGathering: GatheringPulse,
    /** The Sunday highlighted on Home (this week's Sunday). */
    val thisSunday: GatheringPulse,
    /** Every Sunday of the current month, in order. */
    val monthSundays: List<GatheringPulse>,
    val activeMemberCount: Int,
    val guestCount: Int,
    val careItems: List<CareItem>,
    val setupSteps: List<SetupStep>
) {
    val setupComplete: Boolean get() = setupSteps.all { it.done }
    val caresToDo: List<CareItem> get() = careItems
}

/**
 * Pure builder for the Home command center. Shares [MemberMetrics] and
 * [CareRules] so Home, Member 360 and the Care Queue never disagree.
 */
object HomeModel {

    fun build(
        today: LocalDate,
        location: Location?,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        careSettings: CareSettings = CareSettings(),
        hasBackupFolder: Boolean = false,
        backupFolderName: String? = null,
        weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY
    ): HomeSnapshot {
        val locationUuid = location?.uuid ?: SyncIds.mainChurchUuid
        val locationName = location?.name?.ifBlank { null } ?: "Location"
        val todayEpoch = today.toEpochDay()

        val activePeople = people.filter { it.deletedAt == null && !it.isArchived && it.mergedIntoUuid == null }
        val activeMembers = activePeople.filter { !it.isGuest }
        val activeMemberIds = activeMembers.map { it.uuid }.toSet()
        val guestCount = activePeople.count { it.isGuest }

        val activeGatherings = gatherings
            .filter { it.deletedAt == null && it.locationUuid == locationUuid }
            .sortedWith(compareBy({ it.dateEpochDay }, { it.timeMinutes ?: Int.MAX_VALUE }, { it.uuid }))

        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        val presentByGathering = recorded.associate { it.uuid to it.presentPersonUuids }

        fun pulseFor(gatheringUuid: String, dateEpochDay: Long, title: String, presentIds: Set<String>): GatheringPulse {
            val present = activeMemberIds.count { it in presentIds }
            val recordedFlag = presentIds.isNotEmpty()
            return GatheringPulse(
                gatheringUuid = gatheringUuid,
                dateEpochDay = dateEpochDay,
                title = title,
                present = present,
                total = activeMembers.size,
                recorded = recordedFlag
            )
        }

        fun sundayPulse(date: LocalDate): GatheringPulse {
            val uuid = SyncIds.sundayGatheringUuid(locationUuid, date.toEpochDay())
            val real = activeGatherings.firstOrNull { it.dateEpochDay == date.toEpochDay() && it.typeUuid == SyncIds.sundayServiceTypeUuid }
                ?: activeGatherings.firstOrNull { it.uuid == uuid }
            val gatheringUuid = real?.uuid ?: uuid
            val title = real?.title ?: DateUtils.weeklyServiceTitle(date)
            return pulseFor(gatheringUuid, date.toEpochDay(), title, presentByGathering[gatheringUuid].orEmpty())
        }

        // This week's service: today when today is the weekly service day,
        // otherwise the coming one.
        val nextSunday = DateUtils.nextWeeklyDay(today, weeklyServiceDay)
        val thisSunday = sundayPulse(nextSunday)

        val todayGathering: GatheringPulse? = activeGatherings
            .firstOrNull { it.dateEpochDay == todayEpoch }
            ?.let { g -> pulseFor(g.uuid, g.dateEpochDay, g.title, presentByGathering[g.uuid].orEmpty()) }
            ?: if (today.dayOfWeek == weeklyServiceDay) thisSunday else null

        // Next gathering: the earliest real gathering from today; if the next
        // real one is not this Sunday, still prefer the real schedule but never
        // skip a Sunday that is sooner than it.
        val firstReal = activeGatherings.firstOrNull { it.dateEpochDay >= todayEpoch }
        val nextGathering = when {
            firstReal == null -> thisSunday
            firstReal.dateEpochDay <= nextSunday.toEpochDay() -> pulseFor(
                firstReal.uuid, firstReal.dateEpochDay, firstReal.title,
                presentByGathering[firstReal.uuid].orEmpty()
            )
            else -> thisSunday
        }

        val yearMonth = YearMonth.from(today)
        val monthSundays = DateUtils.weeklyDaysOf(yearMonth, weeklyServiceDay).map { sundayPulse(it) }

        val careItems = CareRules.build(today, people, gatherings, attendance, careSettings)

        val hasFirstMember = activeMembers.isNotEmpty()
        val hasAttendance = recorded.isNotEmpty()
        val steps = listOf(
            SetupStep(
                id = "location",
                title = "Name your church location",
                detail = "Shown on reports and QR cards.",
                done = locationName.isNotBlank() && locationName != "Location"
            ),
            SetupStep(
                id = "first-member",
                title = "Add your first member",
                detail = "Members appear on the attendance sheet and QR cards.",
                done = hasFirstMember
            ),
            SetupStep(
                id = "first-attendance",
                title = "Take attendance",
                detail = "Mark present on a service day to start the record.",
                done = hasAttendance
            ),
            SetupStep(
                id = "backup-folder",
                title = "Choose a backup folder",
                detail = if (backupFolderName != null) "Saving to $backupFolderName" else "Keep a copy outside the phone.",
                done = hasBackupFolder
            )
        )

        return HomeSnapshot(
            locationName = locationName,
            todayEpochDay = todayEpoch,
            todayGathering = todayGathering,
            nextGathering = nextGathering,
            thisSunday = thisSunday,
            monthSundays = monthSundays,
            activeMemberCount = activeMembers.size,
            guestCount = guestCount,
            careItems = careItems,
            setupSteps = steps
        )
    }
}
