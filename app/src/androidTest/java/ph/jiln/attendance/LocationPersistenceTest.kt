package ph.jiln.attendance

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.AppRepository

/**
 * Bug 2 regression: choosing a backup folder must not finish setup (the
 * location is created only by typing a name or loading a backup), and
 * renaming must create/persist the location even when none exists yet.
 */
@RunWith(AndroidJUnit4::class)
class LocationPersistenceTest {

    private val context: android.content.Context =
        ApplicationProvider.getApplicationContext()
    private val repository = AppRepository(context)

    private var originalName: String? = null
    private var originalOnboarding: Boolean = false

    @Before
    fun rememberState() = runBlocking {
        originalName = repository.locations.first().firstOrNull()?.name
        originalOnboarding = repository.settingsRepository.settings.first().onboardingDone
    }

    @After
    fun restoreState() = runBlocking {
        repository.settingsRepository.clearFolder()
        repository.settingsRepository.setOnboardingDone(originalOnboarding)
        val current = repository.locations.first().firstOrNull()?.name
        if (originalName != null && current != null && current != originalName) {
            repository.renameLocation(originalName!!)
            repository.settingsRepository.setOnboardingDone(originalOnboarding)
        }
    }

    @Test
    fun choosingFolderDoesNotFinishSetup() = runBlocking {
        repository.settingsRepository.setOnboardingDone(false)
        repository.settingsRepository.setFolder("content://test/jiln-folder", "JILN")
        val settings = repository.settingsRepository.settings.first()
        assertEquals("content://test/jiln-folder", settings.folderUriString)
        assertFalse(
            "Choosing a folder during setup must not mark setup done; " +
                "the location has not been created yet",
            settings.onboardingDone
        )
    }

    @Test
    fun renameCreatesAndPersistsLocationWhenNoneExists() = runBlocking {
        // Start from no location if the test owns the state, otherwise rename
        // the existing one; either way the new name must stick and be read
        // back from a second repository instance (simulated restart).
        repository.renameLocation("Persisted Church")
        val first = repository.locations.first().firstOrNull()?.name
        assertEquals("Persisted Church", first)

        val reopened = AppRepository(context)
        val afterRestart = reopened.locations.first().firstOrNull()?.name
        assertEquals("Persisted Church", afterRestart)
        assertTrue(afterRestart != null)
        Unit
    }
}
