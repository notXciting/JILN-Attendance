package ph.jiln.attendance.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What a daily reminder check should post on a given day (all opt-in). */
data class ReminderPlan(
    val serviceToday: Boolean,
    val birthdays: List<String>,
    val backupOverdue: Boolean,
    val packetDay: Boolean
) {
    val isEmpty: Boolean get() = !serviceToday && birthdays.isEmpty() && !backupOverdue && !packetDay
}

/**
 * Pure rules for the opt-in on-device reminders (Q1: local only, no server).
 * Every reminder is off by default; nothing here sends data anywhere.
 */
object NotificationPlanner {
    /** Days without a backup after which "backup overdue" is posted. */
    const val BACKUP_OVERDUE_DAYS = 7L
    const val DEFAULT_TIME_MINUTES = 8 * 60
    val PACKET_DAY = DayOfWeek.MONDAY

    fun backupOverdue(today: LocalDate, lastBackupAt: Long): Boolean {
        if (lastBackupAt <= 0L) return true
        val zone = ZoneId.systemDefault()
        val lastDate = Instant.ofEpochMilli(lastBackupAt).atZone(zone).toLocalDate()
        return lastDate.plusDays(BACKUP_OVERDUE_DAYS).isBefore(today)
    }

    fun plan(
        today: LocalDate,
        weeklyServiceDay: DayOfWeek,
        notifyService: Boolean,
        notifyBirthdays: Boolean,
        notifyBackupOverdue: Boolean,
        notifyPacket: Boolean,
        hasBackupFolder: Boolean,
        lastBackupAt: Long,
        birthdays: List<BirthdayLine>
    ): ReminderPlan {
        val serviceToday = notifyService && today.dayOfWeek == weeklyServiceDay
        val dueBirthdays = if (!notifyBirthdays) emptyList() else birthdays
            .filter { it.month == today.monthValue && it.day == today.dayOfMonth }
            .map { it.name }
        val overdue = notifyBackupOverdue && hasBackupFolder && backupOverdue(today, lastBackupAt)
        val packetDay = notifyPacket && today.dayOfWeek == PACKET_DAY
        return ReminderPlan(serviceToday, dueBirthdays, overdue, packetDay)
    }

    fun anyEnabled(settings: AppSettings): Boolean =
        settings.notifyServiceReminder || settings.notifyBirthdays ||
            settings.notifyBackupOverdue || settings.notifyPacketReminder

    /** The next local date-time at or after [now] whose time-of-day is [timeMinutes]. */
    fun nextTrigger(now: LocalDateTime, timeMinutes: Int): LocalDateTime {
        val clamped = timeMinutes.coerceIn(0, 24 * 60 - 1)
        val target = now.toLocalDate().atTime(clamped / 60, clamped % 60)
        return if (target.isAfter(now)) target else target.plusDays(1)
    }

    fun nextTriggerMillis(now: LocalDateTime, timeMinutes: Int): Long =
        nextTrigger(now, timeMinutes).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun timeLabel(timeMinutes: Int): String {
        val clamped = timeMinutes.coerceIn(0, 24 * 60 - 1)
        val hour24 = clamped / 60
        val minute = clamped % 60
        val suffix = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val minuteText = minute.toString().padStart(2, '0')
        return "$hour12:$minuteText $suffix"
    }

    /** Evening backup check time (kept simple: 8 PM once a day when overdue). */
    const val BACKUP_CHECK_MINUTES = 20 * 60
}
