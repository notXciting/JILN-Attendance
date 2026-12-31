package ph.jiln.attendance.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek

private val Context.dataStore by preferencesDataStore(name = "jiln_settings")

/** Parses a stored weekday name, falling back to Sunday. */
private fun parseDayOfWeek(name: String?): DayOfWeek =
    runCatching { DayOfWeek.valueOf(name ?: "") }.getOrDefault(DayOfWeek.SUNDAY)

data class AppSettings(
    val folderUriString: String? = null,
    val folderName: String? = null,
    val autoBackup: Boolean = true,
    val autoBackupFrequency: BackupFrequency = BackupFrequency.EVERY_CHANGE,
    val keepBackups: Int = 5,
    val lastBackupAt: Long = 0L,
    val lastBackupFileName: String? = null,
    /** Optional password used to encrypt new backups; null means plain JSON. */
    val backupPassword: String? = null,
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
    /** Care Queue items the user already handled or snoozed (survives restarts). */
    val careHandledIds: Set<String> = emptySet(),
    val careSnoozedIds: Set<String> = emptySet(),
    /** Consecutive missed recorded services before someone appears in the Care Queue. */
    val careAbsentThreshold: Int = CareSettings.DEFAULT_ABSENT_THRESHOLD,
    /**
     * Weekday of the weekly service (default Sunday). Home, the attendance
     * calendar, weekly exports and the weekly reports all follow it; other
     * gatherings (prayer meeting, events) stay extras.
     */
    val weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY,
    /** Door scanner: success beep, vibration, and whether the torch starts on. */
    val doorSound: Boolean = true,
    val doorHaptics: Boolean = true,
    val doorTorch: Boolean = false,
    // 1.7 App lock, privacy mode and safe defaults. Everything is off by default.
    val appLockEnabled: Boolean = false,
    /** True when a PIN verifier is stored (the PIN itself is never saved). */
    val hasAppLockPin: Boolean = false,
    val appLockTimeout: LockTimeout = LockTimeout.IMMEDIATE,
    /** True when a one-time recovery code verifier is stored. */
    val hasRecoveryCode: Boolean = false,
    val privacyMode: Boolean = false,
    val blockScreenshots: Boolean = false,
    // 5.1 attendance goals (0 = not set). Device-local; shown on Home, Pulse
    // and as goal KPIs. Never restored from a backup.
    val weeklyAttendanceGoal: Int = 0,
    val monthlyAttendanceGoal: Int = 0,
    val rateTargetPercent: Int = 0,
    // 5.1 report packets: the ISO week whose weekly packet nudge was handled
    // (null = never) and the recipe the nudge suggests next time.
    val packetNudgeWeek: String? = null,
    val packetLastRecipe: String = ph.jiln.attendance.report.PacketRecipe.MONDAY_SHEPHERD.name,
    // 5.1 share cards: whether a card may list member names (default off).
    val shareCardAllowNames: Boolean = false,
    // 5.2 appearance: Material You (wallpaper) colors and a custom accent seed
    // (0 = none). Device-local; never restored from a backup.
    val useMaterialYou: Boolean = false,
    val customAccentSeed: Int = 0,
    // 5.2 opt-in on-device reminders (Q1): everything off by default.
    val notifyServiceReminder: Boolean = false,
    val notifyBirthdays: Boolean = false,
    val notifyBackupOverdue: Boolean = false,
    val notifyPacketReminder: Boolean = false,
    val notifyTimeMinutes: Int = NotificationPlanner.DEFAULT_TIME_MINUTES,
    // 5.2 onboarding sample data (clearly marked DEMO, removable in one tap),
    // the "What's new" marker and the display language (Q3: English only).
    val demoActive: Boolean = false,
    val lastSeenWhatsNew: Int = 0,
    val languageTag: String = AppLanguage.ENGLISH.tag
) {
    val goals: AttendanceGoals
        get() = AttendanceGoals(weeklyAttendanceGoal, monthlyAttendanceGoal, rateTargetPercent)

    /** Recipe last used for a packet; falls back to the Monday Shepherd Packet. */
    val packetRecipe: ph.jiln.attendance.report.PacketRecipe
        get() = runCatching { ph.jiln.attendance.report.PacketRecipe.valueOf(packetLastRecipe) }
            .getOrDefault(ph.jiln.attendance.report.PacketRecipe.MONDAY_SHEPHERD)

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
        /** Legacy plain-text password key (older builds); migrated to [BACKUP_PASSWORD_PROTECTED]. */
        val BACKUP_PASSWORD = stringPreferencesKey("backup_password")
        /** Keystore-protected envelope of the backup password (never plain text). */
        val BACKUP_PASSWORD_PROTECTED = stringPreferencesKey("backup_password_protected")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val UI_SIZE = stringPreferencesKey("ui_size")
        val TAB_LABELS = stringPreferencesKey("tab_labels")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LOCAL_COUNTER = longPreferencesKey("local_counter")
        val REPORT_LAST_FILTERS = stringPreferencesKey("report_last_filters")
        val CARE_HANDLED = stringSetPreferencesKey("care_handled")
        val CARE_SNOOZED = stringSetPreferencesKey("care_snoozed")
        val CARE_ABSENT_THRESHOLD = intPreferencesKey("care_absent_threshold")
        val WEEKLY_SERVICE_DAY = stringPreferencesKey("weekly_service_day")
        val DOOR_SOUND = booleanPreferencesKey("door_sound")
        val DOOR_HAPTICS = booleanPreferencesKey("door_haptics")
        val DOOR_TORCH = booleanPreferencesKey("door_torch")
        val MERGE_AUDIT = stringPreferencesKey("merge_audit")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        /** SecretStore envelope of the salted PIN verifier (never the PIN). */
        val APP_LOCK_PIN = stringPreferencesKey("app_lock_pin")
        /** SecretStore envelope of the salted recovery-code verifier. */
        val APP_LOCK_RECOVERY = stringPreferencesKey("app_lock_recovery")
        val APP_LOCK_TIMEOUT = stringPreferencesKey("app_lock_timeout")
        /** Last time the lock timer restarted: an unlock or leaving the app (ms since epoch). */
        val APP_LOCK_LAST_ACTIVE = longPreferencesKey("app_lock_last_active")
        val PRIVACY_MODE = booleanPreferencesKey("privacy_mode")
        val BLOCK_SCREENSHOTS = booleanPreferencesKey("block_screenshots")
        val WEEKLY_ATTENDANCE_GOAL = intPreferencesKey("weekly_attendance_goal")
        val MONTHLY_ATTENDANCE_GOAL = intPreferencesKey("monthly_attendance_goal")
        val RATE_TARGET_PERCENT = intPreferencesKey("rate_target_percent")
        val PACKET_NUDGE_WEEK = stringPreferencesKey("packet_nudge_week")
        val PACKET_LAST_RECIPE = stringPreferencesKey("packet_last_recipe")
        val SHARE_CARD_ALLOW_NAMES = booleanPreferencesKey("share_card_allow_names")
        val USE_MATERIAL_YOU = booleanPreferencesKey("use_material_you")
        val CUSTOM_ACCENT_SEED = intPreferencesKey("custom_accent_seed")
        val NOTIFY_SERVICE = booleanPreferencesKey("notify_service")
        val NOTIFY_BIRTHDAYS = booleanPreferencesKey("notify_birthdays")
        val NOTIFY_BACKUP = booleanPreferencesKey("notify_backup_overdue")
        val NOTIFY_PACKET = booleanPreferencesKey("notify_packet")
        val NOTIFY_TIME = intPreferencesKey("notify_time_minutes")
        val DEMO_ACTIVE = booleanPreferencesKey("demo_active")
        val LAST_SEEN_WHATS_NEW = intPreferencesKey("last_seen_whats_new")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            folderUriString = prefs[Keys.FOLDER_URI],
            folderName = prefs[Keys.FOLDER_NAME],
            autoBackup = prefs[Keys.AUTO_BACKUP] ?: true,
            autoBackupFrequency = BackupFrequency.fromName(prefs[Keys.AUTO_BACKUP_FREQUENCY]),
            keepBackups = prefs[Keys.KEEP_BACKUPS] ?: 5,
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            lastBackupFileName = prefs[Keys.LAST_BACKUP_FILE],
            backupPassword = readBackupPassword(prefs),
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            accent = AccentTheme.fromName(prefs[Keys.ACCENT]),
            textSize = TextSizeOption.fromName(prefs[Keys.TEXT_SIZE]),
            uiSize = UiSizeOption.fromName(prefs[Keys.UI_SIZE]),
            tabLabelMode = TabLabelMode.fromName(prefs[Keys.TAB_LABELS]),
            deviceId = prefs[Keys.DEVICE_ID],
            localCounter = prefs[Keys.LOCAL_COUNTER] ?: 0L,
            careHandledIds = prefs[Keys.CARE_HANDLED] ?: emptySet(),
            careSnoozedIds = prefs[Keys.CARE_SNOOZED] ?: emptySet(),
            careAbsentThreshold = (prefs[Keys.CARE_ABSENT_THRESHOLD]
                ?: CareSettings.DEFAULT_ABSENT_THRESHOLD).coerceIn(1, 12),
            weeklyServiceDay = parseDayOfWeek(prefs[Keys.WEEKLY_SERVICE_DAY]),
            doorSound = prefs[Keys.DOOR_SOUND] ?: true,
            doorHaptics = prefs[Keys.DOOR_HAPTICS] ?: true,
            doorTorch = prefs[Keys.DOOR_TORCH] ?: false,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            hasAppLockPin = !prefs[Keys.APP_LOCK_PIN].isNullOrBlank(),
            appLockTimeout = LockTimeout.fromName(prefs[Keys.APP_LOCK_TIMEOUT]),
            hasRecoveryCode = !prefs[Keys.APP_LOCK_RECOVERY].isNullOrBlank(),
            privacyMode = prefs[Keys.PRIVACY_MODE] ?: false,
            blockScreenshots = prefs[Keys.BLOCK_SCREENSHOTS] ?: false,
            weeklyAttendanceGoal = (prefs[Keys.WEEKLY_ATTENDANCE_GOAL] ?: 0).coerceIn(0, 100000),
            monthlyAttendanceGoal = (prefs[Keys.MONTHLY_ATTENDANCE_GOAL] ?: 0).coerceIn(0, 100000),
            rateTargetPercent = (prefs[Keys.RATE_TARGET_PERCENT] ?: 0).coerceIn(0, 100),
            packetNudgeWeek = prefs[Keys.PACKET_NUDGE_WEEK],
            packetLastRecipe = prefs[Keys.PACKET_LAST_RECIPE]
                ?: ph.jiln.attendance.report.PacketRecipe.MONDAY_SHEPHERD.name,
            shareCardAllowNames = prefs[Keys.SHARE_CARD_ALLOW_NAMES] ?: false,
            useMaterialYou = prefs[Keys.USE_MATERIAL_YOU] ?: false,
            customAccentSeed = prefs[Keys.CUSTOM_ACCENT_SEED] ?: 0,
            notifyServiceReminder = prefs[Keys.NOTIFY_SERVICE] ?: false,
            notifyBirthdays = prefs[Keys.NOTIFY_BIRTHDAYS] ?: false,
            notifyBackupOverdue = prefs[Keys.NOTIFY_BACKUP] ?: false,
            notifyPacketReminder = prefs[Keys.NOTIFY_PACKET] ?: false,
            notifyTimeMinutes = (prefs[Keys.NOTIFY_TIME] ?: NotificationPlanner.DEFAULT_TIME_MINUTES)
                .coerceIn(0, 24 * 60 - 1),
            demoActive = prefs[Keys.DEMO_ACTIVE] ?: false,
            lastSeenWhatsNew = prefs[Keys.LAST_SEEN_WHATS_NEW] ?: 0,
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: AppLanguage.ENGLISH.tag
        )
    }

    suspend fun setFolder(uriString: String, name: String?) {
        // Choosing a folder is NOT setup completion: setup finishes only
        // once this phone's location exists (typed name or loaded backup).
        // Marking onboarding done here used to exit setup before any
        // location was created, leaving Settings with "Not set up yet".
        context.dataStore.edit {
            it[Keys.FOLDER_URI] = uriString
            it[Keys.FOLDER_NAME] = name ?: uriString.substringAfterLast('/')
            // Choosing (or changing) a backup folder turns automatic backups on.
            it[Keys.AUTO_BACKUP] = true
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

    /**
     * Reads the saved backup password. Only the Keystore-protected envelope
     * is written by current builds; a legacy plain value is still honoured
     * until [migrateLegacyBackupPassword] upgrades it.
     */
    private fun readBackupPassword(prefs: Preferences): String? {
        prefs[Keys.BACKUP_PASSWORD_PROTECTED]?.takeIf { it.isNotEmpty() }?.let { envelope ->
            return SecretStore.open(envelope)
        }
        return prefs[Keys.BACKUP_PASSWORD]?.takeIf { it.isNotEmpty() }
    }

    /**
     * Sets (or clears with null/blank) the password used to encrypt new
     * backups. The password is protected by the Android Keystore before it is
     * written — never stored as plain text.
     */
    suspend fun setBackupPassword(password: String?) {
        if (password.isNullOrEmpty()) {
            context.dataStore.edit {
                it.remove(Keys.BACKUP_PASSWORD)
                it.remove(Keys.BACKUP_PASSWORD_PROTECTED)
            }
            return
        }
        val envelope = SecretStore.protect(password)
        context.dataStore.edit {
            it[Keys.BACKUP_PASSWORD_PROTECTED] = envelope
            it.remove(Keys.BACKUP_PASSWORD)
        }
    }

    /**
     * One-time upgrade: a password saved as plain text by an older build is
     * encrypted with the Android Keystore and the plain value removed. Safe
     * to call on every launch.
     */
    suspend fun migrateLegacyBackupPassword() {
        val prefs = context.dataStore.data.first()
        // Reading the current value warms the in-memory decrypted cache off
        // the main thread, so later settings emissions never touch the
        // Keystore on it.
        readBackupPassword(prefs)
        val legacy = prefs[Keys.BACKUP_PASSWORD]
        if (legacy.isNullOrEmpty()) return
        val envelope = SecretStore.protect(legacy)
        context.dataStore.edit {
            it[Keys.BACKUP_PASSWORD_PROTECTED] = envelope
            it.remove(Keys.BACKUP_PASSWORD)
        }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    /** Last-used filters per report page (JSON map), so pages reopen with them. */
    suspend fun reportLastFiltersJson(): String? =
        context.dataStore.data.first()[Keys.REPORT_LAST_FILTERS]

    suspend fun setReportLastFiltersJson(json: String) {
        context.dataStore.edit { it[Keys.REPORT_LAST_FILTERS] = json }
    }

    suspend fun setCareHandledIds(ids: Set<String>) {
        context.dataStore.edit { it[Keys.CARE_HANDLED] = ids }
    }

    suspend fun setCareSnoozedIds(ids: Set<String>) {
        context.dataStore.edit { it[Keys.CARE_SNOOZED] = ids }
    }

    suspend fun setCareAbsentThreshold(count: Int) {
        context.dataStore.edit { it[Keys.CARE_ABSENT_THRESHOLD] = count.coerceIn(1, 12) }
    }

    /** Merge 2.0 audit records with their undo snapshots, newest first. */
    suspend fun mergeAudits(): List<ph.jiln.attendance.data.MergeAudit> =
        ph.jiln.attendance.data.MergeAudit.listFromJson(context.dataStore.data.first()[Keys.MERGE_AUDIT])

    suspend fun saveMergeAudits(audits: List<ph.jiln.attendance.data.MergeAudit>) {
        context.dataStore.edit { it[Keys.MERGE_AUDIT] = ph.jiln.attendance.data.MergeAudit.listToJson(audits) }
    }

    suspend fun setDoorSound(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOOR_SOUND] = enabled }
    }

    suspend fun setDoorHaptics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOOR_HAPTICS] = enabled }
    }

    suspend fun setDoorTorch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOOR_TORCH] = enabled }
    }

    /** Sets the weekly service day; the weekly rhythm in the app follows it. */
    suspend fun setWeeklyServiceDay(day: DayOfWeek) {
        context.dataStore.edit { it[Keys.WEEKLY_SERVICE_DAY] = day.name }
    }

    /** Sets the target number of members present per weekly service (0 clears it). */
    suspend fun setWeeklyAttendanceGoal(goal: Int) {
        context.dataStore.edit { it[Keys.WEEKLY_ATTENDANCE_GOAL] = goal.coerceIn(0, 100000) }
    }

    /** Sets the target total attendances for the current month (0 clears it). */
    suspend fun setMonthlyAttendanceGoal(goal: Int) {
        context.dataStore.edit { it[Keys.MONTHLY_ATTENDANCE_GOAL] = goal.coerceIn(0, 100000) }
    }

    /** Sets the attendance rate target percent (0 clears it). */
    suspend fun setRateTargetPercent(target: Int) {
        context.dataStore.edit { it[Keys.RATE_TARGET_PERCENT] = target.coerceIn(0, 100) }
    }

    /** Remembers that this week's packet nudge was handled (key from PacketNudge.weekKey). */
    suspend fun setPacketNudgeWeek(weekKey: String) {
        context.dataStore.edit { it[Keys.PACKET_NUDGE_WEEK] = weekKey }
    }

    /** Remembers the recipe the user last made, so the weekly nudge suggests it. */
    suspend fun setPacketLastRecipe(recipe: ph.jiln.attendance.report.PacketRecipe) {
        context.dataStore.edit { it[Keys.PACKET_LAST_RECIPE] = recipe.name }
    }

    /** Whether a share card may list member names (default off). */
    suspend fun setShareCardAllowNames(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHARE_CARD_ALLOW_NAMES] = enabled }
    }

    // ---------- 5.2 appearance, reminders, demo, what's new, language ----------

    /** Material You (wallpaper) colors, Android 12 and newer. Off by default. */
    suspend fun setUseMaterialYou(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_MATERIAL_YOU] = enabled }
    }

    /** A custom accent seed (ARGB int), or 0 for none. */
    suspend fun setCustomAccentSeed(seedArgb: Int) {
        context.dataStore.edit {
            it[Keys.CUSTOM_ACCENT_SEED] = if (seedArgb == 0) 0 else AccentPalette.normalize(seedArgb)
        }
    }

    suspend fun setNotifyServiceReminder(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_SERVICE] = enabled }
    }

    suspend fun setNotifyBirthdays(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_BIRTHDAYS] = enabled }
    }

    suspend fun setNotifyBackupOverdue(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_BACKUP] = enabled }
    }

    suspend fun setNotifyPacketReminder(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_PACKET] = enabled }
    }

    /** Time of day the daily reminder check runs, as minutes after midnight. */
    suspend fun setNotifyTimeMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.NOTIFY_TIME] = minutes.coerceIn(0, 24 * 60 - 1) }
    }

    /** True while the optional DEMO sample data is on this phone. */
    suspend fun setDemoActive(active: Boolean) {
        context.dataStore.edit { it[Keys.DEMO_ACTIVE] = active }
    }

    /** The version code whose "What's new" dialog the user has already seen. */
    suspend fun setLastSeenWhatsNew(versionCode: Int) {
        context.dataStore.edit { it[Keys.LAST_SEEN_WHATS_NEW] = versionCode }
    }

    /** The display language tag (Q3: English only in 5.x). */
    suspend fun setLanguageTag(tag: String) {
        context.dataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    // ---------- App lock / privacy / safe defaults (1.7) ----------

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockTimeout(timeout: LockTimeout) {
        context.dataStore.edit { it[Keys.APP_LOCK_TIMEOUT] = timeout.name }
    }

    /** Records when the lock timer last restarted (an unlock or leaving the app). */
    suspend fun markAppLockActive(at: Long = System.currentTimeMillis()) {
        context.dataStore.edit { it[Keys.APP_LOCK_LAST_ACTIVE] = at }
    }

    /** The persisted [markAppLockActive] time, or null when it was never recorded. */
    suspend fun lastAppLockActiveAt(): Long? =
        context.dataStore.data.first()[Keys.APP_LOCK_LAST_ACTIVE]

    /**
     * Stores a fresh salted verifier for [pin], never the PIN itself. The
     * verifier is hashed with PBKDF2 and then wrapped by [SecretStore] so the
     * Keystore key backs it as well.
     */
    suspend fun setAppLockPin(pin: String) {
        val envelope = SecretStore.protect(PinVerifier.wrap(pin))
        context.dataStore.edit { it[Keys.APP_LOCK_PIN] = envelope }
    }

    /** Stores a fresh salted verifier for the one-time [code]. */
    suspend fun setAppLockRecoveryCode(code: String) {
        val envelope = SecretStore.protect(RecoveryCode.wrap(code))
        context.dataStore.edit { it[Keys.APP_LOCK_RECOVERY] = envelope }
    }

    /** True when [pin] matches the stored verifier. Runs PBKDF2 off the main thread. */
    suspend fun verifyAppLockPin(pin: String): Boolean {
        val envelope = context.dataStore.data.first()[Keys.APP_LOCK_PIN] ?: return false
        val stored = SecretStore.open(envelope) ?: return false
        return PinVerifier.verify(pin, stored)
    }

    /** True when [code] matches the stored one-time recovery code. */
    suspend fun verifyAppLockRecoveryCode(code: String): Boolean {
        val envelope = context.dataStore.data.first()[Keys.APP_LOCK_RECOVERY] ?: return false
        val stored = SecretStore.open(envelope) ?: return false
        return RecoveryCode.verify(code, stored)
    }

    /** Turns the lock off and forgets the PIN, recovery code and timeout. */
    suspend fun clearAppLock() {
        context.dataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = false
            it.remove(Keys.APP_LOCK_PIN)
            it.remove(Keys.APP_LOCK_RECOVERY)
            it.remove(Keys.APP_LOCK_TIMEOUT)
            it.remove(Keys.APP_LOCK_LAST_ACTIVE)
        }
    }

    suspend fun setPrivacyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRIVACY_MODE] = enabled }
    }

    suspend fun setBlockScreenshots(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_SCREENSHOTS] = enabled }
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
            it[Keys.USE_MATERIAL_YOU] = false
            it[Keys.CUSTOM_ACCENT_SEED] = 0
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
}
