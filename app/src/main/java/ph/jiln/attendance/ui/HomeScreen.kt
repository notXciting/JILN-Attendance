package ph.jiln.attendance.ui

import androidx.compose.material.icons.filled.Warning
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.CareSettings
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.HomeModel
import ph.jiln.attendance.data.SyncIds
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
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
    onOpenSettings: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenCare: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onOpenPackets: () -> Unit = {},
    onOpenPacketPreview: (ph.jiln.attendance.report.ReportPacketSpec) -> Unit = {},
    onChooseFolder: () -> Unit = onOpenSettings
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()
    val extras = LocalJilnExtras.current

    val today = remember { LocalDate.now() }
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val weeklyDay = settings.weeklyServiceDay
    val dayLabel = if (weeklyDay == java.time.DayOfWeek.SUNDAY) "Sunday" else DateUtils.dayName(weeklyDay)
    val dayLabelPlural = DateUtils.dayNamePlural(weeklyDay)
    val nextSunday = remember(today, weeklyDay) { DateUtils.nextWeeklyDay(today, weeklyDay) }
    // One location per phone: everything on Home belongs to it.
    val locationUuid = locations.firstOrNull()?.uuid ?: SyncIds.mainChurchUuid
    val homeLocationName = locations.firstOrNull()?.name ?: "Location"
    // Guests are visitors, not members: member counts and progress exclude them.
    val active = members.filter { !it.isArchived && !it.isGuest }
    val activeIds = remember(active) { active.map { it.uuid }.toSet() }
    val nonGuestIds = remember(members) { members.filter { !it.isGuest }.map { it.uuid }.toSet() }
    val nextSundayGatheringUuid = SyncIds.sundayGatheringUuid(
        locationUuid, nextSunday.toEpochDay()
    )
    val presentNextSunday = attendance.count {
        it.isPresent && it.gatheringUuid == nextSundayGatheringUuid &&
            it.personUuid in activeIds
    }
    val progress = if (active.isEmpty()) 0f else presentNextSunday.toFloat() / active.size
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        label = "sundayProgress"
    )
    val attendanceState = when {
        active.isEmpty() -> "No members yet"
        presentNextSunday == 0 -> "Not yet taken"
        presentNextSunday >= active.size -> "All present"
        else -> "In progress"
    }

    val homeSnapshot = remember(
        today, members, gatherings, attendance, locations,
        settings.careAbsentThreshold, settings.hasFolder, settings.folderName, weeklyDay
    ) {
        HomeModel.build(
            today = today,
            location = locations.firstOrNull(),
            people = members,
            gatherings = gatherings,
            attendance = attendance,
            careSettings = CareSettings(absentThreshold = settings.careAbsentThreshold),
            hasBackupFolder = settings.hasFolder,
            backupFolderName = settings.folderName,
            weeklyServiceDay = weeklyDay
        )
    }

    // Goal progress for Home (5.1): only computed when goals are set.
    val goals = settings.goals
    val homeGoalProgress = remember(goals, members, gatherings, attendance, weeklyDay, settings.careAbsentThreshold, today) {
        if (!goals.isSet) emptyList() else runCatching {
            ph.jiln.attendance.data.InsightsEngine.build(
                today = today,
                people = members,
                gatherings = gatherings,
                attendance = attendance,
                goals = goals,
                careSettings = CareSettings(absentThreshold = settings.careAbsentThreshold),
                weeklyServiceDay = weeklyDay
            ).goals
        }.getOrDefault(emptyList())
    }

    var homeMonth by remember { mutableStateOf(YearMonth.now()) }
    val monthSundays = remember(homeMonth, weeklyDay) { DateUtils.weeklyDaysOf(homeMonth, weeklyDay) }
    val gatheringByUuid = gatherings.associateBy { it.uuid }
    val monthAttendees = attendance
        .filter { record ->
            val g = gatheringByUuid[record.gatheringUuid] ?: return@filter false
            g.locationUuid == locationUuid &&
                YearMonth.from(DateUtils.fromEpochDay(g.dateEpochDay)) == homeMonth &&
                record.personUuid in nonGuestIds
        }
        .map { it.personUuid }
        .toSet()
        .size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScreenScrollState("home"))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand logo shown directly (no card): full width at its own 4.6:1
        // aspect so it is large and readable. Only in dark theme does it keep
        // a white rounded backdrop, because the navy artwork needs it.
        val darkLogoBackdrop = LocalIsDark.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (darkLogoBackdrop) {
                        Modifier
                            .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                            .background(Color.White)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.logo_header),
                contentDescription = "Jesus Is Lord Church Nabua",
                modifier = Modifier.fillMaxWidth(0.66f).aspectRatio(1400f / 303f),
                contentScale = ContentScale.Fit
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = DateUtils.formatDisplay(today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenSearch) {
                Icon(Icons.Filled.Search, contentDescription = "Search everything")
            }
        }

        // This Sunday: accent-aware hero card.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(JilnTokens.Radius.xl))
                .background(Brush.verticalGradient(listOf(extras.heroTop, extras.heroBottom)))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = extras.onHero,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (nextSunday == today) "This $dayLabel — today" else "This $dayLabel",
                    style = MaterialTheme.typography.titleMedium,
                    color = extras.onHero,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(JilnTokens.PillPercent))
                        .background(extras.onHero.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = attendanceState,
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.onHero
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = DateUtils.formatDisplay(nextSunday),
                style = MaterialTheme.typography.headlineMedium,
                color = extras.onHero
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = homeLocationName,
                style = MaterialTheme.typography.bodyMedium,
                color = extras.onHero.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$presentNextSunday of ${active.size} present",
                    style = MaterialTheme.typography.bodyLarge,
                    color = extras.onHero.copy(alpha = 0.9f),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = extras.onHero
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(JilnTokens.PillPercent)),
                color = extras.heroAccent,
                trackColor = extras.onHero.copy(alpha = 0.22f),
                drawStopIndicator = {}
            )
            Spacer(Modifier.height(18.dp))
            JilnPrimaryButton(
                text = "Take attendance",
                icon = Icons.Filled.CheckCircle,
                onClick = {
                    onTakeAttendanceForGathering(
                        AttendanceTarget(
                            gatheringUuid = nextSundayGatheringUuid,
                            sunday = nextSunday
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                // Gold container with navy ink: white on gold is only 2.4:1.
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            )
        }

        // Today / Next gathering (5.0 command center)
        val focusGathering = homeSnapshot.todayGathering ?: homeSnapshot.nextGathering
        val focusDate = LocalDate.ofEpochDay(focusGathering.dateEpochDay)
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.CalendarMonth,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (homeSnapshot.todayGathering != null) "Today" else "Next gathering",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${focusGathering.title} · ${DateUtils.formatDisplay(focusDate)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = when {
                            focusGathering.total == 0 -> "No members yet"
                            focusGathering.recorded -> "${focusGathering.present} of ${focusGathering.total} present"
                            else -> "Not yet recorded"
                        },
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    onTakeAttendanceForGathering(
                        AttendanceTarget(
                            gatheringUuid = focusGathering.gatheringUuid,
                            sunday = focusDate
                        )
                    )
                }) { Text("Open") }
            }
        }

        // Care today: follow-up suggestions from attendance history.
        val careItems = homeSnapshot.careItems
        if (careItems.isNotEmpty()) {
            JilnCard(onClick = onOpenCare) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Favorite,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (careItems.size == 1) "1 person needs care" else "${careItems.size} people need care",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Follow-up suggestions from attendance",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                for (item in careItems.take(3)) {
                    Text(
                        text = "• ${item.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Month pulse mini chart: one bar per Sunday.
        JilnCard {
            Text(
                text = "Month pulse",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${homeSnapshot.activeMemberCount} active ${if (homeSnapshot.activeMemberCount == 1) "member" else "members"} · $dayLabelPlural in ${DateUtils.formatMonthYear(YearMonth.now())}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            PulseBars(
                pulses = homeSnapshot.monthSundays,
                onTap = { pulse ->
                    onTakeAttendanceForGathering(
                        AttendanceTarget(
                            gatheringUuid = pulse.gatheringUuid,
                            sunday = LocalDate.ofEpochDay(pulse.dateEpochDay)
                        )
                    )
                }
            )
        }

        // Setup checklist only while incomplete.
        if (!homeSnapshot.setupComplete) {
            JilnCard {
                Text(
                    text = "Get started",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                for (step in homeSnapshot.setupSteps) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (step.done) "\u2713" else "\u25CB",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (step.done) extras.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = step.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        // Quick actions: the two things Home is for. Backing up lives on the
        // backup card below instead of competing for this row.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickAction(
                icon = Icons.Filled.PersonAdd,
                label = "Add member",
                modifier = Modifier.weight(1f),
                onClick = onAddMember
            )
            QuickAction(
                icon = Icons.Filled.FileDownload,
                label = "Export month",
                modifier = Modifier.weight(1f),
                onClick = onExport
            )
        }

        // Attendance goals (5.1), only when at least one goal is set.
        if (homeGoalProgress.isNotEmpty()) {
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Attendance goals",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenInsights) { Text("Pulse", style = MaterialTheme.typography.labelLarge) }
                }
                for (goal in homeGoalProgress) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            goal.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${goal.current} / ${goal.target}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { (goal.percentOfTarget / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(JilnTokens.PillPercent)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        drawStopIndicator = {}
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(goal.sentence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Month snapshot
        JilnCard {
            MonthSelector(
                label = DateUtils.formatMonthYear(homeMonth),
                onPrevious = { homeMonth = homeMonth.minusMonths(1) },
                onNext = { homeMonth = homeMonth.plusMonths(1) }
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${active.size} active ${if (active.size == 1) "member" else "members"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "$monthAttendees attended this month",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            for (sunday in monthSundays) {
                val gatheringUuid = SyncIds.sundayGatheringUuid(
                    locationUuid, sunday.toEpochDay()
                )
                val count = attendance.count {
                    it.gatheringUuid == gatheringUuid && it.isPresent
                }
                val week = DateUtils.weekColumn(sunday)
                val isToday = sunday == today
                val badgeContainer = if (isToday) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                val badgeContent = if (isToday) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                        .clickable(
                            onClick = {
                                onTakeAttendanceForGathering(
                                    AttendanceTarget(
                                        gatheringUuid = gatheringUuid,
                                        sunday = sunday
                                    )
                                )
                            }
                        )
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(JilnTokens.Radius.md))
                            .background(badgeContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "W$week",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeContent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${sunday.dayOfMonth}",
                                style = MaterialTheme.typography.titleSmall,
                                color = badgeContent
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = DateUtils.formatDisplay(sunday),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                count > 0 -> "$count present"
                                sunday.isAfter(today) -> "Upcoming"
                                else -> "No record"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (count == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (count > 0) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Taken",
                            tint = extras.success,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            if (monthSundays.isEmpty()) {
                Text(
                    "No $dayLabelPlural in this month.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                    .clickable(onClick = onOpenInsights)
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pulse", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Trends, engagement and newcomers at a glance",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = "Open Pulse", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }

        // Weekly report packet nudge (5.1): appears once this week's service
        // day has passed, with a one-tap generate of the recipe used last.
        val packetRecipe = settings.packetRecipe
        if (ph.jiln.attendance.report.PacketNudge.shouldShow(today, weeklyDay, settings.packetNudgeWeek)) {
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Description,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Time for this week's packet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${packetRecipe.label}: one PDF with a cover and contents, saved to Exports/Packets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    JilnPrimaryButton(
                        text = "Preview & export",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onOpenPacketPreview(
                                ph.jiln.attendance.report.ReportPacketSpec(
                                    recipe = packetRecipe,
                                    today = today,
                                    weeklyServiceDay = weeklyDay
                                )
                            )
                        }
                    )
                    JilnSecondaryButton(
                        text = "Options",
                        onClick = {
                            viewModel.markPacketNudgeShown(today)
                            onOpenPackets()
                        }
                    )
                }
                TextButton(
                    onClick = { viewModel.markPacketNudgeShown(today) },
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Not this week", style = MaterialTheme.typography.labelLarge) }
            }
        }

        if (!settings.hasFolder) {
            // No backup folder yet: backups are off. Tapping the reminder opens
            // folder selection; it disappears as soon as a folder is set.
            val extras = LocalJilnExtras.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(JilnTokens.Radius.card))
                    .background(extras.warningContainer)
                    .clickable(role = Role.Button, onClick = onChooseFolder)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = extras.onWarningContainer,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Backups are off. Choose a backup folder.",
                        style = MaterialTheme.typography.titleSmall,
                        color = extras.onWarningContainer
                    )
                    Text(
                        text = "Tap to choose a folder. Auto-backup turns on once chosen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.onWarningContainer.copy(alpha = 0.9f)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = extras.onWarningContainer
                )
            }
        } else {
        // Backup status: the whole card opens Settings; the button backs up now.
        JilnCard(onClick = onOpenSettings) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.FolderOpen,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (settings.lastBackupAt > 0L) "Last backup" else "No backup yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (settings.lastBackupAt > 0L) {
                            Instant.ofEpochMilli(settings.lastBackupAt).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US))
                        } else {
                            "Folder: ${settings.folderName ?: "not selected"}"
                        },
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                TextButton(onClick = { viewModel.backupNow() }, enabled = !busy) {
                    Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (busy) "Backing up…" else "Back up now",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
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
    val shape = RoundedCornerShape(JilnTokens.Radius.card)
    Column(
        modifier = modifier
            .shadow(elevation = 2.dp, shape = shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconTile(icon, size = 44.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            textAlign = TextAlign.Center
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
