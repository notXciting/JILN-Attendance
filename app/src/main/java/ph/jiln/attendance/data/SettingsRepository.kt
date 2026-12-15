package ph.jiln.attendance.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "jiln_settings")

data class AppSettings(
    val folderUriString: String? = null,
    val folderName: String? = null,
    val autoBackup: Boolean = true,
    val autoBackupFrequency: BackupFrequency = BackupFrequency.EVERY_CHANGE,
    val keepBackups: Int = 20,
    val lastBackupAt: Long = 0L,
    val lastBackupFileName: String? = null,
    val onboardingDone: Boolean = false
) {
    val hasFolder: Boolean get() = folderUriString != null
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val FOLDER_URI = stringPreferencesKey("folder_uri")
        val FOLDER_NAME = stringPreferencesKey("folder_name")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val AUTO_BACKUP_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val KEEP_BACKUPS = intPreferencesKey("keep_backups")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_FILE = stringPreferencesKey("last_backup_file")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            folderUriString = prefs[Keys.FOLDER_URI],
            folderName = prefs[Keys.FOLDER_NAME],
            autoBackup = prefs[Keys.AUTO_BACKUP] ?: true,
            autoBackupFrequency = BackupFrequency.fromName(prefs[Keys.AUTO_BACKUP_FREQUENCY]),
            keepBackups = prefs[Keys.KEEP_BACKUPS] ?: 20,
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            lastBackupFileName = prefs[Keys.LAST_BACKUP_FILE],
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false
        )
    }

    suspend fun setFolder(uriString: String, name: String?) {
        context.dataStore.edit {
            it[Keys.FOLDER_URI] = uriString
            it[Keys.FOLDER_NAME] = name ?: uriString.substringAfterLast('/')
            it[Keys.ONBOARDING_DONE] = true
        }
    }

    suspend fun clearFolder() {
        context.dataStore.edit {
            it.remove(Keys.FOLDER_URI)
            it.remove(Keys.FOLDER_NAME)
        }
    }

    suspend fun setAutoBackup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
    }

    suspend fun setAutoBackupFrequency(frequency: BackupFrequency) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP_FREQUENCY] = frequency.name }
    }

    suspend fun setKeepBackups(count: Int) {
        context.dataStore.edit { it[Keys.KEEP_BACKUPS] = count }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun recordBackup(atMillis: Long, fileName: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_AT] = atMillis
            it[Keys.LAST_BACKUP_FILE] = fileName
        }
    }
}
