package ph.jiln.attendance.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
    val onboardingDone: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentTheme = AccentTheme.NAVY_GOLD,
    val textSize: TextSizeOption = TextSizeOption.SYSTEM,
    val uiSize: UiSizeOption = UiSizeOption.STANDARD,
    val tabLabelMode: TabLabelMode = TabLabelMode.AUTO,
    // Phase 1 foundation: permanent device identity/version counter. These are
    // local-only and are never restored from (or written to) a backup file.
    val deviceId: String? = null,
    val localCounter: Long = 0L,
    val syncEpoch: String? = null,
    val deviceRole: String? = null,
    val assignedLocationUuid: String? = null,
    val teamBaselineLoaded: Boolean = false,
    val needsMainRefresh: Boolean = false
) {
    val hasFolder: Boolean get() = folderUriString != null

    /** Short human summary shown on the Settings appearance card. */
    val appearanceSummary: String
        get() = "${themeMode.label} theme · ${textSize.label} text · ${accent.label}"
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
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val UI_SIZE = stringPreferencesKey("ui_size")
        val TAB_LABELS = stringPreferencesKey("tab_labels")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LOCAL_COUNTER = longPreferencesKey("local_counter")
        val SYNC_EPOCH = stringPreferencesKey("sync_epoch")
        val DEVICE_ROLE = stringPreferencesKey("device_role")
        val ASSIGNED_LOCATION_UUID = stringPreferencesKey("assigned_location_uuid")
        val TEAM_BASELINE_LOADED = booleanPreferencesKey("team_baseline_loaded")
        val NEEDS_MAIN_REFRESH = booleanPreferencesKey("needs_main_refresh")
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
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            accent = AccentTheme.fromName(prefs[Keys.ACCENT]),
            textSize = TextSizeOption.fromName(prefs[Keys.TEXT_SIZE]),
            uiSize = UiSizeOption.fromName(prefs[Keys.UI_SIZE]),
            tabLabelMode = TabLabelMode.fromName(prefs[Keys.TAB_LABELS]),
            deviceId = prefs[Keys.DEVICE_ID],
            localCounter = prefs[Keys.LOCAL_COUNTER] ?: 0L,
            syncEpoch = prefs[Keys.SYNC_EPOCH],
            deviceRole = prefs[Keys.DEVICE_ROLE],
            assignedLocationUuid = prefs[Keys.ASSIGNED_LOCATION_UUID],
            teamBaselineLoaded = prefs[Keys.TEAM_BASELINE_LOADED] ?: false,
            needsMainRefresh = prefs[Keys.NEEDS_MAIN_REFRESH] ?: false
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

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccent(accent: AccentTheme) {
        context.dataStore.edit { it[Keys.ACCENT] = accent.name }
    }

    suspend fun setTextSize(option: TextSizeOption) {
        context.dataStore.edit { it[Keys.TEXT_SIZE] = option.name }
    }

    suspend fun setUiSize(option: UiSizeOption) {
        context.dataStore.edit { it[Keys.UI_SIZE] = option.name }
    }

    suspend fun setTabLabelMode(mode: TabLabelMode) {
        context.dataStore.edit { it[Keys.TAB_LABELS] = mode.name }
    }

    /** Applies settings carried in a restored backup; null fields are left unchanged. */
    suspend fun applyBackupSettings(settings: BackupSettings) {
        context.dataStore.edit {
            settings.themeMode?.let { mode -> it[Keys.THEME_MODE] = mode.name }
            settings.accent?.let { accent -> it[Keys.ACCENT] = accent.name }
            settings.textSize?.let { option -> it[Keys.TEXT_SIZE] = option.name }
            settings.uiSize?.let { option -> it[Keys.UI_SIZE] = option.name }
            settings.tabLabelMode?.let { mode -> it[Keys.TAB_LABELS] = mode.name }
            settings.autoBackup?.let { enabled -> it[Keys.AUTO_BACKUP] = enabled }
            settings.autoBackupFrequency?.let { frequency ->
                it[Keys.AUTO_BACKUP_FREQUENCY] = frequency.name
            }
            settings.keepBackups?.let { count -> it[Keys.KEEP_BACKUPS] = count }
        }
    }

    suspend fun resetAppearance() {
        context.dataStore.edit {
            it[Keys.THEME_MODE] = ThemeMode.SYSTEM.name
            it[Keys.ACCENT] = AccentTheme.NAVY_GOLD.name
            it[Keys.TEXT_SIZE] = TextSizeOption.SYSTEM.name
            it[Keys.UI_SIZE] = UiSizeOption.STANDARD.name
            it[Keys.TAB_LABELS] = TabLabelMode.AUTO.name
        }
    }

    suspend fun recordBackup(atMillis: Long, fileName: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_AT] = atMillis
            it[Keys.LAST_BACKUP_FILE] = fileName
        }
    }

    /** Returns the permanent device id, generating one on first use. */
    suspend fun ensureDeviceId(): String {
        val current = context.dataStore.data.first()[Keys.DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val generated = SyncIds.newUuid()
        context.dataStore.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    suspend fun getDeviceId(): String = ensureDeviceId()

    /**
     * Increments the local version-vector counter and returns the new value.
     * A local edit bumps this device's component in that record's vector.
     */
    suspend fun bumpLocalCounter(base: Long = 0L): Long {
        var next = base
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_COUNTER] ?: 0L
            next = maxOf(current, base) + 1L
            prefs[Keys.LOCAL_COUNTER] = next
        }
        return next
    }

    /** Raises the local counter to at least [minimum] (after imports/restores). */
    suspend fun raiseLocalCounter(minimum: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_COUNTER] ?: 0L
            if (minimum > current) prefs[Keys.LOCAL_COUNTER] = minimum
        }
    }

    suspend fun getOrCreateSyncEpoch(): String {
        val current = context.dataStore.data.first()[Keys.SYNC_EPOCH]
        if (!current.isNullOrBlank()) return current
        val generated = SyncIds.newUuid()
        context.dataStore.edit { it[Keys.SYNC_EPOCH] = generated }
        return generated
    }

    suspend fun regenerateSyncEpoch(): String {
        val generated = SyncIds.newUuid()
        context.dataStore.edit { it[Keys.SYNC_EPOCH] = generated }
        return generated
    }

    suspend fun setSyncMeta(
        epoch: String? = null,
        baselineLoaded: Boolean? = null,
        needsRefresh: Boolean? = null
    ) {
        context.dataStore.edit { prefs ->
            epoch?.let { prefs[Keys.SYNC_EPOCH] = it }
            baselineLoaded?.let { prefs[Keys.TEAM_BASELINE_LOADED] = it }
            needsRefresh?.let { prefs[Keys.NEEDS_MAIN_REFRESH] = it }
        }
    }

    suspend fun setDeviceRole(role: String, assignedLocationUuid: String? = null) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEVICE_ROLE] = role
            if (role == "TEAM") {
                if (assignedLocationUuid != null) prefs[Keys.ASSIGNED_LOCATION_UUID] = assignedLocationUuid
                prefs[Keys.TEAM_BASELINE_LOADED] = false
                prefs[Keys.NEEDS_MAIN_REFRESH] = false
            } else {
                prefs.remove(Keys.ASSIGNED_LOCATION_UUID)
                prefs[Keys.TEAM_BASELINE_LOADED] = false
                prefs[Keys.NEEDS_MAIN_REFRESH] = false
            }
        }
    }

    suspend fun setAssignedLocation(locationUuid: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ASSIGNED_LOCATION_UUID] = locationUuid
            prefs[Keys.TEAM_BASELINE_LOADED] = false
        }
    }
}
