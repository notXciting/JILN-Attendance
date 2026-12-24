package ph.jiln.attendance

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BackupCrypto
import ph.jiln.attendance.data.BackupException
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
 * Backup password carry-over on restore:
 * - restoring a password-protected backup on a phone without a password keeps
 *   the entered password for all new backups;
 * - a phone that already has a password keeps it;
 * - an unencrypted backup never removes the saved password;
 * - a wrong password or failed restore changes neither data nor password;
 * - the saved password is never stored as plain text.
 */
@RunWith(AndroidJUnit4::class)
class BackupPasswordCarryOverTest {

    private val context: android.content.Context =
        ApplicationProvider.getApplicationContext()
    private val repository = AppRepository(context)

    private var originalOnboarding = false
    private var originalPassword: String? = null

    @Before
    fun rememberState() = runBlocking {
        val s = repository.settingsRepository.settings.first()
        originalOnboarding = s.onboardingDone
        originalPassword = s.backupPassword
    }

    @After
    fun restoreState() = runBlocking {
        repository.settingsRepository.setBackupPassword(originalPassword)
        repository.settingsRepository.setOnboardingDone(originalOnboarding)
    }

    private fun payload(locationName: String, memberName: String): BackupPayload {
        val sunday = LocalDate.of(2026, 12, 20)
        val gatheringUuid = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, sunday.toEpochDay())
        val personUuid = "carry-over-person"
        return BackupPayload(
            version = BackupManager.CURRENT_VERSION,
            locations = listOf(
                Location(
                    uuid = SyncIds.mainChurchUuid, name = locationName,
                    isMainChurch = true, sortOrder = 0, createdAt = 1L,
                    updatedAt = 2L, updatedByDevice = "carry-test"
                )
            ),
            gatheringTypes = GatheringType.defaults(1L),
            people = listOf(
                Person(
                    uuid = personUuid, name = memberName,
                    profile = "YA", homeLocationUuid = SyncIds.mainChurchUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "carry-test"
                )
            ),
            qrTokens = listOf(
                PersonQrToken(
                    token = "C".repeat(22), personUuid = personUuid, isPrimary = true,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "carry-test"
                )
            ),
            gatherings = listOf(
                Gathering(
                    uuid = gatheringUuid, typeUuid = SyncIds.sundayServiceTypeUuid,
                    locationUuid = SyncIds.mainChurchUuid, dateEpochDay = sunday.toEpochDay(),
                    title = "Sunday Service", createdAt = 1L, updatedAt = 2L,
                    updatedByDevice = "carry-test"
                )
            ),
            attendance = listOf(
                AttendanceRecord(
                    uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
                    personUuid = personUuid, gatheringUuid = gatheringUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "carry-test"
                )
            )
        )
    }

    private fun backupFile(name: String, locationName: String, memberName: String, password: String?): Uri {
        val json = repository.backupManager.buildJson(payload(locationName, memberName))
        val text = if (password != null) BackupCrypto.encrypt(json, password) else json
        val file = File(context.cacheDir, name)
        file.writeText(text)
        return Uri.fromFile(file)
    }

    private fun datastoreContains(text: String): Boolean {
        val file = File(context.filesDir, "datastore/jiln_settings.preferences_pb")
        if (!file.exists()) return false
        val bytes = file.readBytes()
        val needle = text.toByteArray(Charsets.UTF_8)
        if (needle.isEmpty() || bytes.size < needle.size) return false
        outer@ for (i in 0..bytes.size - needle.size) {
            for (j in needle.indices) if (bytes[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    @Test
    fun protectedBackupCarriesPasswordOverWhenThePhoneHasNone() = runBlocking {
        repository.settingsRepository.setBackupPassword(null)
        repository.settingsRepository.setOnboardingDone(false)
        val uri = backupFile("carry_encrypted.json", "Carry Church", "Carry Member", "secret-123")

        val kept = repository.setupFromBackup(uri, "secret-123")
        assertTrue("the entered password must be kept for new backups", kept)
        val settings = repository.settingsRepository.settings.first()
        assertEquals("secret-123", settings.backupPassword)
        assertTrue(settings.onboardingDone)
        assertEquals("Carry Church", repository.locations.first().firstOrNull()?.name)
        // Never stored as plain text in the DataStore file.
        assertFalse("the password must not be written in plain text", datastoreContains("secret-123"))
    }

    @Test
    fun existingPasswordIsKeptEvenWhenTheImportedFileUsedAnother() = runBlocking {
        repository.settingsRepository.setBackupPassword("phone-password")
        val uri = backupFile("carry_other.json", "Other Church", "Other Member", "file-password")

        val kept = repository.restoreFromUri(uri, "file-password")
        assertFalse("an existing phone password must not be replaced", kept)
        assertEquals("phone-password", repository.settingsRepository.settings.first().backupPassword)
    }

    @Test
    fun unencryptedBackupDoesNotRemoveTheSavedPassword() = runBlocking {
        repository.settingsRepository.setBackupPassword("keep-me")
        val uri = backupFile("carry_plain.json", "Plain Church", "Plain Member", null)

        val kept = repository.restoreFromUri(uri, null)
        assertFalse(kept)
        assertEquals("keep-me", repository.settingsRepository.settings.first().backupPassword)
    }

    @Test
    fun wrongPasswordChangesNeitherPasswordNorData() = runBlocking {
        repository.settingsRepository.setBackupPassword(null)
        repository.settingsRepository.setOnboardingDone(false)
        val beforeLocation = repository.locations.first().firstOrNull()?.name
        val uri = backupFile("carry_wrong.json", "Right Church", "Right Member", "right-password")

        try {
            repository.setupFromBackup(uri, "wrong-password")
            fail("a wrong password must be refused")
        } catch (e: BackupException) {
            // expected
        }
        val settings = repository.settingsRepository.settings.first()
        assertNull("a wrong password must not save the password", settings.backupPassword)
        assertFalse(settings.onboardingDone)
        assertEquals(beforeLocation, repository.locations.first().firstOrNull()?.name)
    }

    @Test
    fun invalidFileChangesNeitherPasswordNorData() = runBlocking {
        repository.settingsRepository.setBackupPassword(null)
        val bad = File(context.cacheDir, "carry_invalid.json")
        bad.writeText("not a backup")
        try {
            repository.restoreFromUri(Uri.fromFile(bad), null)
            fail("an invalid file must be refused")
        } catch (e: BackupException) {
            // expected
        }
        assertNull(repository.settingsRepository.settings.first().backupPassword)
    }
}
