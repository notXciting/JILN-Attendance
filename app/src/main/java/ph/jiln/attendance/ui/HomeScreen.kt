package ph.jiln.attendance.ui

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.SyncIds
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onTakeAttendance: () -> Unit,
    onAddMember: () -> Unit,
    onExport: () -> Unit,
    onTakeAttendanceForGathering: (AttendanceTarget) -> Unit = { onTakeAttendance() },
    selectedLocationUuid: String? = null,
    onSelectLocation: (String?) -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()

    val today = remember { LocalDate.now() }
    val nextSunday = remember {
        var d = today
        while (d.dayOfWeek != java.time.DayOfWeek.SUNDAY) d = d.plusDays(1)
        d
    }
    // Null until settings load, so a Team phone never settles on Main Church first.
    val defaultLocationUuid = LocationDefaults.defaultLocationUuid(locations, settingsOrNull)
    androidx.compose.runtime.LaunchedEffect(defaultLocationUuid) {
        if (selectedLocationUuid == null && defaultLocationUuid != null) {
            onSelectLocation(defaultLocationUuid)
        }
    }
    // A manual pick stays selected; the default only fills an empty selection.
    val homeLocationUuid = LocationDefaults.resolveSelection(selectedLocationUuid, locations, settingsOrNull)
        ?: SyncIds.mainChurchUuid
    val homeLocationName = locations.firstOrNull { it.uuid == homeLocationUuid }?.name ?: "Main Church"
    val active = members.filter { !it.isArchived && (it.homeLocationUuid == homeLocationUuid || it.homeLocationUuid == null) }
    val allActiveCount = members.count { !it.isArchived }
    val nextSundayGatheringUuid = SyncIds.sundayGatheringUuid(
        homeLocationUuid, nextSunday.toEpochDay()
    )
    val presentNextSunday = attendance.count {
        it.gatheringUuid == nextSundayGatheringUuid && it.deletedAt == null && !it.isServing
    }
    val servingNextSunday = attendance.count {
        it.gatheringUuid == nextSundayGatheringUuid && it.deletedAt == null && it.isServing
    }
    val progress = if (active.isEmpty()) 0f else presentNextSunday.toFloat() / active.size

    var homeMonth by remember { mutableStateOf(YearMonth.now()) }
    val monthSundays = DateUtils.sundaysOf(homeMonth)
    val gatheringByUuid = gatherings.associateBy { it.uuid }
    val monthAttendees = attendance
        .filter { record ->
            val g = gatheringByUuid[record.gatheringUuid] ?: return@filter false
            g.locationUuid == homeLocationUuid &&
                YearMonth.from(DateUtils.fromEpochDay(g.dateEpochDay)) == homeMonth &&
                !record.isServing
        }
        .map { it.personUuid }
        .toSet()
        .size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Branding card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.logo_header),
                contentDescription = "Jesus Is Lord Church Nabua",
                // The navy logo needs its white backdrop in dark theme too.
                modifier = Modifier.fillMaxWidth().height(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(4.dp),
                contentScale = ContentScale.Fit
            )
        }

        // This Sunday
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(JilnColors.Navy)
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (nextSunday == today) "This Sunday — today" else "This Sunday",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = DateUtils.formatDisplay(nextSunday),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = homeLocationName + if (servingNextSunday > 0) " · $servingNextSunday serving" else "",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD3DEEF)
            )
            if (locations.size > 1) {
                Spacer(Modifier.height(10.dp))
                HorizontalChipRow {
                    for (loc in locations) {
                        HeroSelectableChip(loc.name, selected = selectedLocationUuid == loc.uuid) {
                            onSelectLocation(loc.uuid)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$presentNextSunday of ${active.size} present",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFD3DEEF),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = Color(0xFF2A4A7F)
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    onTakeAttendanceForGathering(
                        AttendanceTarget(
                            gatheringUuid = nextSundayGatheringUuid,
                            locationUuid = homeLocationUuid,
                            sunday = nextSunday
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = Color.White),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Take attendance", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }

        // Quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickAction(
                icon = Icons.Filled.Add,
                label = "Add member",
                modifier = Modifier.weight(1f),
                onClick = onAddMember
            )
            QuickAction(
                icon = Icons.Filled.Share,
                label = "Export month",
                modifier = Modifier.weight(1f),
                onClick = onExport
            )
            QuickAction(
                icon = Icons.Filled.Backup,
                label = if (busy) "Backing up…" else "Back up now",
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = { viewModel.backupNow() }
            )
        }

        // Month snapshot
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            MonthSelector(
                label = DateUtils.formatMonthYear(homeMonth),
                onPrevious = { homeMonth = homeMonth.minusMonths(1) },
                onNext = { homeMonth = homeMonth.plusMonths(1) }
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${active.size} active members", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$monthAttendees attended this month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            for (sunday in monthSundays) {
                val gatheringUuid = SyncIds.sundayGatheringUuid(
                    homeLocationUuid, sunday.toEpochDay()
                )
                val count = attendance.count {
                    it.gatheringUuid == gatheringUuid && it.deletedAt == null && !it.isServing
                }
                val week = DateUtils.weekColumn(sunday)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onTakeAttendanceForGathering(
                                AttendanceTarget(
                                    gatheringUuid = gatheringUuid,
                                    locationUuid = homeLocationUuid,
                                    sunday = sunday
                                )
                            )
                        }
                        .padding(vertical = 10.dp, horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("W$week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text("${sunday.dayOfMonth}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(DateUtils.formatDisplay(sunday), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (count == 0) "Not taken yet" else "$count present",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (count == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (count > 0) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Taken", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
            if (monthSundays.isEmpty()) {
                Text("No Sundays in this month.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Backup status
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = settings.folderName ?: "No backup folder selected",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = backupStatusText(
                        settings.lastBackupAt, settings.lastBackupFileName, settings.hasFolder,
                        settings.autoBackupFrequency.label, settings.autoBackup
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.People, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "100% offline · ${members.size} members · ${attendance.size} attendance records",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

fun backupStatusText(
    lastBackupAt: Long,
    lastBackupFileName: String?,
    hasFolder: Boolean,
    frequencyLabel: String = "Every change",
    autoEnabled: Boolean = true
): String {
    if (!hasFolder) return "Choose a folder in Settings to enable backups."
    val schedule = if (autoEnabled) "$frequencyLabel auto-backup" else "Auto-backup off"
    if (lastBackupAt <= 0L) return "$schedule · No backup yet — tap Back up now."
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US)
    val whenText = Instant.ofEpochMilli(lastBackupAt).atZone(ZoneId.systemDefault()).format(fmt)
    return "$schedule · Last backup: $whenText${lastBackupFileName?.let { " · $it" } ?: ""}"
}
