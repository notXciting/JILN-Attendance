package ph.jiln.attendance

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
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
import ph.jiln.attendance.ui.AppViewModel
import ph.jiln.attendance.ui.JilnTheme
import ph.jiln.attendance.ui.SetupScreen
import java.io.File
import java.time.LocalDate

/**
 * First-run "Set up this phone" screen checks: card order and wording,
 * Start button disabled on blank input, folder name + Change after choosing,
 * auto-backup turned on by choosing a folder, and password-protected /
 * invalid backups never changing data before they are verified.
 */
@RunWith(AndroidJUnit4::class)
class SetupFlowCheckTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: android.content.Context =
        ApplicationProvider.getApplicationContext()
    private val repository = AppRepository(context)

    private var originalOnboarding = false
    private var originalFolderUri: String? = null
    private var originalFolderName: String? = null
    private var originalAutoBackup = true
    private var originalLocationName: String? = null

    @Before
    fun rememberState() = runBlocking {
        val s = repository.settingsRepository.settings.first()
        originalOnboarding = s.onboardingDone
        originalFolderUri = s.folderUriString
        originalFolderName = s.folderName
        originalAutoBackup = s.autoBackup
        originalLocationName = repository.locations.first().firstOrNull()?.name
    }

    @After
    fun restoreState() = runBlocking {
        repository.settingsRepository.setOnboardingDone(originalOnboarding)
        repository.settingsRepository.setAutoBackup(originalAutoBackup)
        if (originalFolderUri != null) {
            repository.settingsRepository.setFolder(originalFolderUri!!, originalFolderName)
        } else {
            repository.settingsRepository.clearFolder()
        }
        repository.settingsRepository.setAutoBackup(originalAutoBackup)
        val current = repository.locations.first().firstOrNull()?.name
        if (originalLocationName != null && current != null && current != originalLocationName) {
            repository.renameLocation(originalLocationName!!)
            repository.settingsRepository.setOnboardingDone(originalOnboarding)
        }
    }

    private fun showSetup(onChooseFolder: () -> Unit = {}, scale: Pair<Float, Float>? = null) {
        val viewModel = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent {
            JilnTheme(
                textScale = scale?.first ?: 1f,
                uiScale = scale?.second ?: 1f
            ) {
                SetupScreen(viewModel = viewModel, onChooseFolder = onChooseFolder)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun folderCardIsFirstRecommendedAndStartNeedsRealText(): Unit = runBlocking {
        repository.settingsRepository.clearFolder()
        repository.settingsRepository.setOnboardingDone(false)
        showSetup()

        compose.onNodeWithText("Each phone records one location. Enter its name or load a backup.").assertIsDisplayed()
        compose.onNodeWithText("Backup folder · Recommended").assertIsDisplayed()
        compose.onNodeWithText("Auto-backup turns on once you choose a folder.", substring = true).assertIsDisplayed()

        // The folder card sits above the location name card.
        val folderY = compose.onNodeWithText("Backup folder · Recommended").getUnclippedBoundsInRoot().top
        val locationY = compose.onNodeWithText("The church or extension this phone records attendance for.").getUnclippedBoundsInRoot().top
        assertTrue("folder card ($folderY) must be above location card ($locationY)", folderY < locationY)
        assertTrue(compose.onAllNodesWithText("Location name").fetchSemanticsNodes().isNotEmpty())
        compose.onNode(hasSetTextAction()).performScrollTo().assertIsDisplayed()

        // Blank or spaces only: the Start button is disabled.
        compose.onNodeWithText("Start with this name").assertIsNotEnabled()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("   ")
        compose.waitForIdle()
        compose.onNodeWithText("Start with this name").assertIsNotEnabled()
        field.performTextClearance()
        field.performTextInput("Main Church")
        compose.waitForIdle()
        compose.onNodeWithText("Start with this name").assertIsEnabled()
    }

    @Test
    fun choosingFolderShowsItsNameWithChangeAndTurnsAutoBackupOn() = runBlocking {
        repository.settingsRepository.setOnboardingDone(false)
        repository.settingsRepository.setAutoBackup(false)
        repository.settingsRepository.setFolder("content://test/setup-folder", "My Backup Folder")
        val updated = repository.settingsRepository.settings.first()
        assertTrue("choosing a folder must turn auto-backup on", updated.autoBackup)
        assertFalse("choosing a folder must not finish setup", updated.onboardingDone)

        var changeClicked = false
        showSetup(onChooseFolder = { changeClicked = true })
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("My Backup Folder").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("My Backup Folder").assertIsDisplayed()
        compose.onNodeWithText("Change").assertIsDisplayed().performClick()
        assertTrue("the Change option opens folder selection", changeClicked)
        assertTrue(
            "Choose folder button is replaced once a folder exists",
            compose.onAllNodesWithText("Choose folder").fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun passwordProtectedBackupNeedsRightPasswordAndWrongOrInvalidChangesNothing() = runBlocking {
        repository.settingsRepository.setOnboardingDone(false)
        val sunday = LocalDate.of(2026, 12, 20)
        val gatheringUuid = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, sunday.toEpochDay())
        val personUuid = "setup-check-person"
        val token = "S".repeat(22)
        val payload = BackupPayload(
            version = BackupManager.CURRENT_VERSION,
            locations = listOf(
                Location(
                    uuid = SyncIds.mainChurchUuid, name = "Encrypted Church",
                    isMainChurch = true, sortOrder = 0, createdAt = 1L,
                    updatedAt = 2L, updatedByDevice = "setup-test"
                )
            ),
            gatheringTypes = GatheringType.defaults(1L),
            people = listOf(
                Person(
                    uuid = personUuid, name = "Encrypted Member",
                    profile = "YA", homeLocationUuid = SyncIds.mainChurchUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "setup-test"
                )
            ),
            qrTokens = listOf(
                PersonQrToken(
                    token = token, personUuid = personUuid, isPrimary = true,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "setup-test"
                )
            ),
            gatherings = listOf(
                Gathering(
                    uuid = gatheringUuid, typeUuid = SyncIds.sundayServiceTypeUuid,
                    locationUuid = SyncIds.mainChurchUuid, dateEpochDay = sunday.toEpochDay(),
                    title = "Sunday Service", createdAt = 1L, updatedAt = 2L,
                    updatedByDevice = "setup-test"
                )
            ),
            attendance = listOf(
                AttendanceRecord(
                    uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
                    personUuid = personUuid, gatheringUuid = gatheringUuid,
                    createdAt = 1L, updatedAt = 2L, updatedByDevice = "setup-test"
                )
            )
        )
        val json = repository.backupManager.buildJson(payload)
        val encryptedFile = File(context.cacheDir, "setup_check_encrypted.json")
        encryptedFile.writeText(BackupCrypto.encrypt(json, "secret-123"))
        val encryptedUri = Uri.fromFile(encryptedFile)

        // Detected as encrypted; nothing opens without the password.
        assertTrue(repository.backupIsEncrypted(encryptedUri))
        try {
            repository.inspectBackup(encryptedUri)
            fail("encrypted backup must not open without a password")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("password", ignoreCase = true))
        }
        try {
            repository.inspectBackup(encryptedUri, "wrong-password")
            fail("wrong password must be refused")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("password", ignoreCase = true))
        }
        val (summary, names) = repository.inspectBackup(encryptedUri, "secret-123")
        assertEquals(1, summary.memberCount)
        assertEquals(listOf("Encrypted Church"), names)

        // Invalid file: refused, data unchanged.
        val badFile = File(context.cacheDir, "setup_check_invalid.json")
        badFile.writeText("this is not a backup file")
        val locationBefore = repository.locations.first().firstOrNull()?.name
        val settingsBefore = repository.settingsRepository.settings.first()
        try {
            repository.setupFromBackup(Uri.fromFile(badFile))
            fail("an invalid file must be refused")
        } catch (e: BackupException) {
            // expected
        }
        assertEquals(locationBefore, repository.locations.first().firstOrNull()?.name)
        assertFalse(repository.settingsRepository.settings.first().onboardingDone)

        // Wrong password during setup: refused, data unchanged.
        try {
            repository.setupFromBackup(encryptedUri, "wrong-password")
            fail("wrong password must not restore")
        } catch (e: BackupException) {
            // expected
        }
        assertEquals(locationBefore, repository.locations.first().firstOrNull()?.name)
        assertEquals(settingsBefore.onboardingDone, repository.settingsRepository.settings.first().onboardingDone)

        // Right password: restored and setup finishes.
        repository.setupFromBackup(encryptedUri, "secret-123")
        assertTrue(repository.settingsRepository.settings.first().onboardingDone)
        assertEquals("Encrypted Church", repository.locations.first().firstOrNull()?.name)
        assertTrue(repository.people.first().any { it.name == "Encrypted Member" })
    }

    @Test
    fun setupScreenStaysUsableAtLargestTextSize(): Unit = runBlocking {
        repository.settingsRepository.clearFolder()
        repository.settingsRepository.setOnboardingDone(false)
        showSetup(scale = 1.3f to 1.15f)
        compose.onNodeWithText("Set up this phone").assertIsDisplayed()
        compose.onNodeWithText("Start with this name").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Load backup file").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Choose folder").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeShowsBackupReminderUntilAFolderIsChosen() {
        runBlocking { repository.settingsRepository.clearFolder() }
        var chooseClicks = 0
        val viewModel = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent {
            JilnTheme {
                ph.jiln.attendance.ui.HomeScreen(
                    viewModel = viewModel,
                    onTakeAttendance = {},
                    onAddMember = {},
                    onExport = {},
                    onOpenSettings = {},
                    onChooseFolder = { chooseClicks++ }
                )
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Backups are off. Choose a backup folder.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Backups are off. Choose a backup folder.").assertIsDisplayed().performClick()
        assertEquals(1, chooseClicks)

        // Choosing a folder turns the reminder off.
        runBlocking { repository.settingsRepository.setFolder("content://test/home-folder", "Home Folder") }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Backups are off. Choose a backup folder.").fetchSemanticsNodes().isEmpty()
        }
        runBlocking { repository.settingsRepository.clearFolder() }
    }
}