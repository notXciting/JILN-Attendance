package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.BackupSchedule
import java.time.LocalDateTime
import java.time.ZoneId

class BackupScheduleTest {

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val mondayMorning = millis(LocalDateTime.of(2026, 12, 14, 9, 0))

    @Test
    fun everyChangeOnlyWhenThereAreChanges() {
        assertTrue(
            BackupSchedule.shouldBackup(
                BackupFrequency.EVERY_CHANGE, mondayMorning, mondayMorning + 60_000, hasChanges = true
            )
        )
        assertFalse(
            BackupSchedule.shouldBackup(
                BackupFrequency.EVERY_CHANGE, mondayMorning, mondayMorning + 60_000, hasChanges = false
            )
        )
        assertFalse(
            BackupSchedule.shouldBackup(
                BackupFrequency.EVERY_CHANGE, 0L, mondayMorning, hasChanges = false
            )
        )
        assertTrue(
            BackupSchedule.shouldBackup(
                BackupFrequency.EVERY_CHANGE, 0L, mondayMorning, hasChanges = true
            )
        )
    }

    @Test
    fun dailyOncePerCalendarDay() {
        val tuesdayMorning = millis(LocalDateTime.of(2026, 12, 15, 8, 0))
        val tuesdayEvening = millis(LocalDateTime.of(2026, 12, 15, 20, 0))
        val wednesdayMorning = millis(LocalDateTime.of(2026, 12, 16, 7, 0))

        // Never backed up: due.
        assertTrue(BackupSchedule.shouldBackup(BackupFrequency.DAILY, 0L, tuesdayMorning, hasChanges = false))
        // Backed up earlier today: not due again, even with changes.
        assertFalse(
            BackupSchedule.shouldBackup(BackupFrequency.DAILY, tuesdayMorning, tuesdayEvening, hasChanges = true)
        )
        // Next calendar day: due again.
        assertTrue(
            BackupSchedule.shouldBackup(BackupFrequency.DAILY, tuesdayMorning, wednesdayMorning, hasChanges = false)
        )
        // Yesterday evening to today morning: due (different date).
        val mondayEvening = millis(LocalDateTime.of(2026, 12, 14, 22, 0))
        assertTrue(BackupSchedule.shouldBackup(BackupFrequency.DAILY, mondayEvening, tuesdayMorning, hasChanges = true))
    }

    @Test
    fun weeklyAfterSevenDays() {
        val sixDaysLater = mondayMorning + 6 * 24 * 60 * 60 * 1000L
        val sevenDaysLater = mondayMorning + BackupSchedule.WEEK_MILLIS
        val eightDaysLater = mondayMorning + 8 * 24 * 60 * 60 * 1000L

        assertTrue(BackupSchedule.shouldBackup(BackupFrequency.WEEKLY, 0L, mondayMorning, hasChanges = false))
        assertFalse(
            BackupSchedule.shouldBackup(BackupFrequency.WEEKLY, mondayMorning, sixDaysLater, hasChanges = true)
        )
        assertTrue(
            BackupSchedule.shouldBackup(BackupFrequency.WEEKLY, mondayMorning, sevenDaysLater, hasChanges = false)
        )
        assertTrue(
            BackupSchedule.shouldBackup(BackupFrequency.WEEKLY, mondayMorning, eightDaysLater, hasChanges = true)
        )
    }

    @Test
    fun frequencyNamesRoundTripWithFallback() {
        for (frequency in BackupFrequency.entries) {
            assertEquals(frequency, BackupFrequency.fromName(frequency.name))
        }
        assertEquals(BackupFrequency.EVERY_CHANGE, BackupFrequency.fromName(null))
        assertEquals(BackupFrequency.EVERY_CHANGE, BackupFrequency.fromName("SOMETHING_ELSE"))
        assertEquals(
            listOf("Every change", "Daily", "Weekly"),
            BackupFrequency.entries.map { it.label }
        )
    }
}
