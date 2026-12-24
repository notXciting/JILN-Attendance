package ph.jiln.attendance

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BackupManager
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.SyncIds
import java.io.File
import java.time.LocalDate

/**
 * Restore regression (reported: restore shows the backup's location but zero
 * members/attendance): a backup file built from a snapshot with a member, a
 * gathering and an attendance mark must come back whole through
 * [AppRepository.restoreFromUri] — location, people, gatherings and
 * attendance all present afterwards.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreRoundTripTest {

    private val context: android.content.Context =
        ApplicationProvider.getApplicationContext()
    private val repository = AppRepository(context)

    @Test
    fun restoreBringsBackLocationMembersAndAttendance() = runBlocking {
        repository.settingsRepository.clearFolder()

        val personUuid = "restore-roundtrip-person"
        val gatheringUuid = SyncIds.sundayGatheringUuid(
            SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 20).toEpochDay()
        )
        val token = "R".repeat(22)
        val payload = BackupPayload(
            version = BackupManager.CURRENT_VERSION,
            locations = listOf(
                Location(
                    uuid = SyncIds.mainChurchUuid, name = "Restore Church",
                    isMainChurch = true, sortOrder = 0, createdAt = 1L,
                    updatedAt = 2L, updatedByDevice = "restore-test"
                )
            ),
            gatheringTypes = GatheringType.defaults(1L),
            people = listOf(
                Person(
                    uuid = personUuid, name = "Restore Test Member",
                    profile = "YA", homeLocationUuid = SyncIds.mainChurchUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "restore-test"
                )
            ),
            qrTokens = listOf(
                PersonQrToken(
                    token = token, personUuid = personUuid, isPrimary = true,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "restore-test"
                )
            ),
            gatherings = listOf(
                Gathering(
                    uuid = gatheringUuid, typeUuid = SyncIds.sundayServiceTypeUuid,
                    locationUuid = SyncIds.mainChurchUuid,
                    dateEpochDay = LocalDate.of(2026, 12, 20).toEpochDay(),
                    title = "Sunday Service", createdAt = 1L, updatedAt = 2L,
                    updatedByDevice = "restore-test"
                )
            ),
            attendance = listOf(
                AttendanceRecord(
                    uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
                    personUuid = personUuid, gatheringUuid = gatheringUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "restore-test"
                )
            )
        )

        val file = File(context.cacheDir, "restore_roundtrip_backup.json")
        file.writeText(repository.backupManager.buildJson(payload))
        repository.restoreFromUri(Uri.fromFile(file))

        val locations = repository.locations.first()
        assertEquals("Restore Church", locations.firstOrNull()?.name)

        val people = repository.people.first()
        assertTrue(
            "Restored member must be listed, got: ${people.map { it.name }}",
            people.any { it.uuid == personUuid }
        )

        val gatherings = repository.gatherings.first()
        assertTrue(gatherings.any { it.uuid == gatheringUuid })

        val attendance = repository.attendance.first()
        assertTrue(
            "Restored attendance mark must exist",
            attendance.any { it.personUuid == personUuid && it.gatheringUuid == gatheringUuid }
        )
        Unit
    }
}
