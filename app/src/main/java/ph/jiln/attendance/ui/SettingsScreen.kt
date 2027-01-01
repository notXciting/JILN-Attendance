package ph.jiln.attendance.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ph.jiln.attendance.data.Person
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.BackupFileInfo
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.FolderAccessState
import ph.jiln.attendance.data.LockTimeout
import ph.jiln.attendance.data.PinVerifier
import ph.jiln.attendance.data.RecoveryCode
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onChooseFolder: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenGatheringTypes: () -> Unit = {},
    onOpenGatherings: () -> Unit = {},
    onOpenBackups: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenCare: () -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()

    var refreshTick by remember { mutableStateOf(0) }
    var duplicatePairs by remember { mutableStateOf<List<Pair<Person, Person>>>(emptyList()) }
    var showDuplicates by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    var showWeeklyDay by remember { mutableStateOf(false) }
    var showGoals by remember { mutableStateOf(false) }
    var showLockPastWarn by remember { mutableStateOf(false) }
    var showUnlockPastConfirm by remember { mutableStateOf(false) }
    var weeklyGoalText by remember { mutableStateOf("") }
    var monthlyGoalText by remember { mutableStateOf("") }
    var rateGoalText by remember { mutableStateOf("") }
    var showReissueCards by remember { mutableStateOf(false) }
    var showAppLockSetup by remember { mutableStateOf(false) }
    var showAppLockDisable by remember { mutableStateOf(false) }
    var recoveryCodeToShow by remember { mutableStateOf<String?>(null) }
    var diagShare by remember { mutableStateOf<ShareDraft?>(null) }
    var showWhatsNew by remember { mutableStateOf(false) }

    fun loadDuplicates() {
        viewModel.loadDuplicateCandidates { list ->
            duplicatePairs = list
            showDuplicates = true
        }
    }

    var folderAccess by remember { mutableStateOf<FolderAccessState?>(null) }
    LaunchedEffect(settings.folderUriString, refreshTick) {
        folderAccess = if (settings.folderUriString == null) FolderAccessState.NO_FOLDER
        else viewModel.folderAccessState()
    }

    // Only Sundays (gathering dates) that actually have attendance recorded.
    val distinctSundays = remember(attendance, gatherings) {
        val dayByGathering = gatherings.associate { it.uuid to it.dateEpochDay }
        attendance.filter { it.deletedAt == null }
            .mapNotNull { dayByGathering[it.gatheringUuid] }
            .toSet()
            .size
    }
    val activeCount = members.count { !it.isArchived }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScreenScrollState("settings"))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "Appearance, this phone's data, and backups.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Appearance -----------------------------------------------------
        SectionLabel("Appearance", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Palette,
                title = "Theme & text size",
                subtitle = settings.appearanceSummary,
                onClick = onOpenAppearance
            )
        }

        // ---- This phone -----------------------------------------------------
        SectionLabel("This phone", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Place,
                title = "Location",
                subtitle = locations.firstOrNull()?.name ?: "Not set up yet",
                onClick = {
                    renameText = locations.firstOrNull()?.name.orEmpty()
                    renameError = null
                    showRename = true
                }
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.CalendarMonth,
                title = "Weekly service day",
                subtitle = "${DateUtils.dayName(settings.weeklyServiceDay)} · Home, calendar and weekly reports follow this day",
                onClick = { showWeeklyDay = true }
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.Favorite,
                title = "Attendance goals",
                subtitle = listOfNotNull(
                    settings.weeklyAttendanceGoal.takeIf { it > 0 }?.let { "$it per service" },
                    settings.monthlyAttendanceGoal.takeIf { it > 0 }?.let { "$it per month" },
                    settings.rateTargetPercent.takeIf { it > 0 }?.let { "$it% rate target" }
                ).joinToString(" · ").ifBlank { "Not set · weekly, monthly and rate targets" },
                onClick = {
                    weeklyGoalText = settings.weeklyAttendanceGoal.takeIf { it > 0 }?.toString().orEmpty()
                    monthlyGoalText = settings.monthlyAttendanceGoal.takeIf { it > 0 }?.toString().orEmpty()
                    rateGoalText = settings.rateTargetPercent.takeIf { it > 0 }?.toString().orEmpty()
                    showGoals = true
                }
            )
            SettingsRowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(
                    icon = Icons.Filled.Lock,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Read-only past attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (settings.pastAttendanceLock)
                            "Past gatherings are locked. In Attendance you can unlock one gathering, week or month — or turn the lock off here."
                        else "Past gatherings can be edited in Attendance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.pastAttendanceLock,
                    onCheckedChange = { on ->
                        if (on) showLockPastWarn = true else showUnlockPastConfirm = true
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.CalendarMonth,
                title = "Gathering types",
                subtitle = "${gatheringTypes.size} type${if (gatheringTypes.size == 1) "" else "s"} · Weekly services, events",
                onClick = onOpenGatheringTypes
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.CalendarMonth,
                title = "Gatherings",
                subtitle = "${gatherings.size} gathering${if (gatherings.size == 1) "" else "s"}",
                onClick = onOpenGatherings
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.People,
                title = "Possible duplicates",
                subtitle = "Combine people with the same name or phone",
                onClick = { loadDuplicates() }
            )
        }

        // ---- Door scanner (Scanner 2.0) ---------------------------------------
        SectionLabel("Door scanner", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sound on check-in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Beep when a card is scanned. Inactive, expired or unknown cards get a different tone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.doorSound,
                    onCheckedChange = { viewModel.setDoorSound(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Vibrate on check-in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "A short vibration for each scan, so the door works in a noisy hall.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.doorHaptics,
                    onCheckedChange = { viewModel.setDoorHaptics(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "The scanner keeps the screen awake and remembers whether the torch was on.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            JilnSecondaryButton(
                text = "Retire and reissue all cards",
                icon = Icons.Filled.QrCodeScanner,
                onClick = { showReissueCards = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Emergency action: every printed QR card and sticker stops working, and each active member gets a new card to print.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Backup folder --------------------------------------------------
        SectionLabel("Backup", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.FolderOpen,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Backup & export folder", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        settings.folderName ?: "No folder selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (settings.folderName == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (settings.folderName != null && folderAccess == FolderAccessState.LOST) {
                Spacer(Modifier.height(10.dp))
                StatusBanner(
                    tone = BannerTone.ERROR,
                    title = "Folder access lost",
                    message = "Backups can't be written until you choose the folder again."
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Backups go to ${settings.folderName ?: "the folder you choose"}/Backups; exports go to ${settings.folderName ?: "it"}/Exports.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            JilnPrimaryButton(
                text = if (settings.hasFolder) "Change folder" else "Choose folder",
                icon = Icons.Filled.FolderOpen,
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth()
            )
            if (settings.hasFolder) {
                Spacer(Modifier.height(8.dp))
                JilnSecondaryButton(
                    text = "Check folder access",
                    onClick = { refreshTick++; viewModel.checkFolderAccess() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ---- Automatic backup ------------------------------------------------
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-backup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (settings.autoBackup) frequencyHelpText(settings.autoBackupFrequency)
                        else "Automatic backups are off. You can still back up any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoBackup,
                    onCheckedChange = { viewModel.setAutoBackup(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            SectionLabel("Frequency")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (frequency in BackupFrequency.entries) {
                    FilterChip(
                        selected = settings.autoBackupFrequency == frequency,
                        onClick = { viewModel.setAutoBackupFrequency(frequency) },
                        enabled = settings.autoBackup,
                        label = { Text(frequency.label) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionLabel("Keep recent backups")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (count in listOf(3, 5, 10, 20)) {
                    FilterChip(
                        selected = settings.keepBackups == count,
                        onClick = { if (settings.keepBackups != count) viewModel.setKeepBackups(count) },
                        label = { Text(count.toString()) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Older backup files in the Backups folder are deleted automatically. Exported sheets are never deleted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            JilnSecondaryButton(
                text = if (busy) "Backing up…" else "Back up now",
                icon = if (busy) null else Icons.Filled.Backup,
                enabled = !busy && settings.hasFolder,
                onClick = { viewModel.backupNow { refreshTick++ } },
                modifier = Modifier.fillMaxWidth()
            )
            if (!settings.hasFolder) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Auto-backup and export need a folder first. Your data stays safely on this device until then.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- Backups page (restore, recent backups, share, password) ---------
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Restore,
                title = "Backups & restore",
                subtitle = "Restore, recent backups, share latest, password",
                onClick = onOpenBackups
            )
        }
        // ---- Security & privacy (Wave 1.7) -----------------------------------
        SectionLabel("Security & privacy", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("App lock", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (settings.appLockEnabled)
                            "On · ${settings.appLockTimeout.label.lowercase(Locale.ROOT)}" +
                                if (settings.hasRecoveryCode) "" else " · no recovery code yet"
                        else "Ask for a PIN when the app opens",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.appLockEnabled,
                    onCheckedChange = { on ->
                        if (on) showAppLockSetup = true else showAppLockDisable = true
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            if (settings.appLockEnabled) {
                Spacer(Modifier.height(12.dp))
                SectionLabel("Ask for the PIN")
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (timeout in LockTimeout.entries) {
                        FilterChip(
                            selected = settings.appLockTimeout == timeout,
                            onClick = { viewModel.setAppLockTimeout(timeout) },
                            label = { Text(timeout.label) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showAppLockSetup = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Change PIN")
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.regenerateRecoveryCode { code ->
                                if (code != null) recoveryCodeToShow = code
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New code")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "There is no lockout. Your PIN, your phone's own screen lock (fingerprint or pattern) and the one-time recovery code all unlock the app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        JilnCard(padding = 0.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(
                    icon = Icons.Filled.VisibilityOff,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Privacy mode", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Masks phone numbers and notes until you tap to reveal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.privacyMode,
                    onCheckedChange = { viewModel.setPrivacyMode(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            SettingsRowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(
                    icon = Icons.Filled.Block,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Block screenshots", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Hides the app in screenshots and the recent-apps view",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.blockScreenshots,
                    onCheckedChange = { viewModel.setBlockScreenshots(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            SettingsRowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(
                    icon = Icons.Filled.People,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Names on the Pulse card", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Off: the Pulse share card shows totals only, never member names",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.shareCardAllowNames,
                    onCheckedChange = { viewModel.setShareCardAllowNames(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        // ---- Sample data & language (5.5 / Q3) --------------------------------
        SectionLabel("Sample data & language", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            SampleDataCard(viewModel = viewModel, settings = settings)
        }
        JilnCard {
            LanguageSettingsCard(viewModel = viewModel, settings = settings)
        }

        // ---- Care & help (5.0) ------------------------------------------------
        SectionLabel("Care & help", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Favorite,
                title = "Care queue",
                subtitle = "People to follow up with, from attendance history",
                onClick = onOpenCare
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.HelpOutline,
                title = "Help & guides",
                subtitle = "How-to guides for every part of the app",
                onClick = onOpenHelp
            )
        }
        // ---- About -----------------------------------------------------------
        SectionLabel("About", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            SettingsRow(
                icon = Icons.Filled.Info,
                title = "What's new in ${ph.jiln.attendance.BuildConfig.VERSION_NAME}",
                subtitle = "See what changed in this update",
                onClick = { showWhatsNew = true }
            )
        }
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Info,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Text("Your data on this device", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(6.dp))
            InfoRow("Members", "${members.size} total · $activeCount active · ${members.size - activeCount} archived")
            InfoRow("Attendance records", attendance.size.toString())
            InfoRow("Services covered", distinctSundays.toString())
            InfoRow("Current month", DateUtils.formatMonthYear(YearMonth.now()))
            val nextServiceDay = DateUtils.nextWeeklyDay(java.time.LocalDate.now(), settings.weeklyServiceDay)
            InfoRow("Next ${DateUtils.dayName(settings.weeklyServiceDay)}", DateUtils.formatDisplay(nextServiceDay))
        }
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Info,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Text("Diagnostics", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            DiagnosticsCard(onExport = {
                viewModel.prepareDiagnosticsShare { file, _ ->
                    if (file != null) {
                        diagShare = ShareDraft.Document(
                            file = file,
                            mime = "application/zip",
                            subject = file.name,
                            note = "A redacted report: app version, device model, record counts and recent errors. No names, phones or QR tokens."
                        )
                    }
                }
            })
        }
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Lock,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Text("Private & offline", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "JILN Attendance works completely offline. It has no internet permission, no accounts, no ads and no tracking. " +
                    "Member data is stored only on this device, plus the plain-text JSON backups and exported DOCX files in the folder you choose. " +
                    "Backup files are not encrypted — keep your chosen folder in a safe place.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        JilnCard(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.logo_header),
                contentDescription = "Jesus Is Lord Church Nabua",
                modifier = Modifier.fillMaxWidth().height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(6.dp),
                contentScale = ContentScale.Fit
            )
            Spacer(Modifier.height(10.dp))
            Text("JILN Attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "Version ${ph.jiln.attendance.BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Developed by notXciting · Sunday attendance, 100% offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showWhatsNew) {
        WhatsNewDialog(
            versionCode = ph.jiln.attendance.data.WhatsNew.VERSION_CODE,
            onDismiss = { showWhatsNew = false }
        )
    }

    diagShare?.let { draft ->
        SharePreviewDialog(
            draft = draft,
            title = "Share diagnostics preview",
            chooserTitle = "Share diagnostics",
            onDismiss = { diagShare = null }
        )
    }

    if (showDuplicates) {
        DuplicateReviewDialog(
            viewModel = viewModel,
            pairs = duplicatePairs,
            onRefresh = { loadDuplicates() },
            onDismiss = { showDuplicates = false }
        )
    }

    if (showRename) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename location", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    Text("This name appears on sheets, reports and file names.")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = {
                            renameText = it
                            renameError = null
                        },
                        label = { Text("Location name") },
                        singleLine = true,
                        isError = renameError != null,
                        supportingText = {
                            renameError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val error = ph.jiln.attendance.data.SetupRules.locationNameError(renameText)
                    if (error != null) {
                        renameError = error
                    } else {
                        showRename = false
                        viewModel.renameLocation(renameText)
                    }
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("Cancel") }
            }
        )
    }

    if (showLockPastWarn) {
        ConfirmDialog(
            title = "Lock past attendance?",
            message = "Gatherings dated before today become read-only: attendance, notes, walk-ins and QR check-in can't be changed on past dates. Today's gathering stays editable. You can turn the lock off any time, with a confirmation.",
            confirmLabel = "Lock it",
            destructive = false,
            onConfirm = {
                showLockPastWarn = false
                viewModel.setPastAttendanceLock(true)
            },
            onDismiss = { showLockPastWarn = false }
        )
    }
    if (showUnlockPastConfirm) {
        ConfirmDialog(
            title = "Unlock past attendance?",
            message = "Past gatherings can be edited again until you lock them. Removed and archived members stay view-only; restore them from Trash to edit.",
            confirmLabel = "Unlock",
            destructive = true,
            onConfirm = {
                showUnlockPastConfirm = false
                viewModel.setPastAttendanceLock(false)
            },
            onDismiss = { showUnlockPastConfirm = false }
        )
    }
    if (showWeeklyDay) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showWeeklyDay = false },
            title = { Text("Weekly service day", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "The day your main weekly service is held. Home, the attendance calendar, the weekly sheet and the weekly reports follow this day. Other gatherings (prayer meeting, events) stay extras.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    for (day in java.time.DayOfWeek.values()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showWeeklyDay = false
                                    viewModel.setWeeklyServiceDay(day)
                                }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.weeklyServiceDay == day,
                                onClick = {
                                    showWeeklyDay = false
                                    viewModel.setWeeklyServiceDay(day)
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                DateUtils.dayName(day),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWeeklyDay = false }) { Text("Done", fontWeight = FontWeight.Bold) }
            }
        )
    }

    if (showGoals) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showGoals = false },
            title = { Text("Attendance goals", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Optional targets. Leave blank or 0 for none. Progress shows on Home and Pulse.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = weeklyGoalText,
                        onValueChange = { weeklyGoalText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Weekly goal — present per service") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = monthlyGoalText,
                        onValueChange = { monthlyGoalText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Monthly goal — total attendances") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rateGoalText,
                        onValueChange = { rateGoalText = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("Attendance rate target (%)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setWeeklyAttendanceGoal(weeklyGoalText.toIntOrNull() ?: 0)
                    viewModel.setMonthlyAttendanceGoal(monthlyGoalText.toIntOrNull() ?: 0)
                    viewModel.setRateTargetPercent((rateGoalText.toIntOrNull() ?: 0).coerceIn(0, 100))
                    showGoals = false
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showGoals = false }) { Text("Cancel") }
            }
        )
    }

    if (showAppLockSetup) {
        AppLockSetupDialog(
            viewModel = viewModel,
            isChange = settings.appLockEnabled,
            initialTimeout = settings.appLockTimeout,
            onDismiss = { showAppLockSetup = false },
            onEnabled = { code ->
                showAppLockSetup = false
                recoveryCodeToShow = code
            }
        )
    }

    if (showAppLockDisable) {
        AppLockDisableDialog(
            viewModel = viewModel,
            onDismiss = { showAppLockDisable = false },
            onDisabled = {
                showAppLockDisable = false
                viewModel.disableAppLock()
            }
        )
    }

    recoveryCodeToShow?.let { code ->
        RecoveryCodeDialog(
            code = code,
            onDismiss = { recoveryCodeToShow = null }
        )
    }

    if (showReissueCards) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReissueCards = false },
            title = { Text("Retire and reissue all cards?", color = MaterialTheme.colorScheme.primary) },
            text = {
                Text(
                    "Every printed QR card and sticker stops working right away. " +
                        "Each active member gets a new card that you print again. " +
                        "Use this only if the old cards were lost or misused."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showReissueCards = false
                    viewModel.retireAndReissueQrCards { refreshTick++ }
                }) { Text("Reissue all cards", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showReissueCards = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    JilnCard { content() }
}

@Composable
internal fun CardIcon(icon: ImageVector) {
    IconTile(icon)
}

fun frequencyHelpText(frequency: BackupFrequency): String = when (frequency) {
    BackupFrequency.EVERY_CHANGE ->
        "Saves a backup a few seconds after every change, and when you leave the app."
    BackupFrequency.DAILY ->
        "Saves once a day, the first time you open the app each day (or when you leave it with changes)."
    BackupFrequency.WEEKLY ->
        "Saves once a week, the first time you open the app after 7 days since the last backup."
}

fun formatMillis(millis: Long): String {
    if (millis <= 0) return "—"
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US)
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(fmt)
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
