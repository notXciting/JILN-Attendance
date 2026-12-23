package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AttendanceRole
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate
import java.time.YearMonth

data class AttendanceSelection(
    val locationUuid: String? = null,
    val month: YearMonth = YearMonth.now(),
    val sunday: LocalDate? = null,
    val gatheringUuid: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceScreen(
    viewModel: AppViewModel,
    selection: AttendanceSelection,
    onSelectionChange: (AttendanceSelection) -> Unit,
    onQuickAddGathering: (profileCode: String, gatheringUuid: String) -> Unit = { _, _ -> },
    onScanQr: (gatheringUuid: String) -> Unit = {},
    onNewGathering: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val settings by viewModel.settings.collectAsState()
    val gateSettings = settings
    if (gateSettings?.deviceRole == "TEAM" &&
        (!gateSettings.teamBaselineLoaded || gateSettings.needsMainRefresh)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Attendance", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            EmptyState(
                title = "Load main phone data first",
                message = "This is a team phone. Before recording attendance, go to Settings → Sync & devices, send any unsent changes if needed, then import the main phone's update file. This keeps people and QR codes from being created twice."
            )
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Open Settings → Sync & devices", fontWeight = FontWeight.Bold) }
        }
        return
    }
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val types by viewModel.gatheringTypes.collectAsState()

    val month = selection.month
    val selectedLocationUuid = selection.locationUuid
    val selectedGatheringUuid = selection.gatheringUuid
    var query by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    fun updateSelection(transform: (AttendanceSelection) -> AttendanceSelection) {
        onSelectionChange(transform(selection))
    }

    // Null until settings load, so a Team phone never settles on Main Church first.
    val defaultLocationUuid = LocationDefaults.defaultLocationUuid(locations, settings)
    LaunchedEffect(defaultLocationUuid) {
        if (selection.locationUuid == null && defaultLocationUuid != null) {
            val date = selection.sunday ?: DateUtils.defaultSunday(selection.month)
            updateSelection {
                it.copy(
                    locationUuid = defaultLocationUuid,
                    sunday = date,
                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(defaultLocationUuid, d.toEpochDay()) }
                )
            }
        }
    }

    val sundays = remember(month) { DateUtils.sundaysOf(month) }
    val sundayTypeUuids = remember(types) { types.filter { it.isSundayService }.map { it.uuid }.toSet() }
    val gatheringsInMonth = remember(gatherings, month, selectedLocationUuid) {
        gatherings
            .filter { it.deletedAt == null }
            .filter { selectedLocationUuid == null || it.locationUuid == selectedLocationUuid }
            .filter { YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month }
            .sortedWith(
                compareBy<Gathering> { it.dateEpochDay }
                    .thenBy { it.timeMinutes ?: -1 }
                    .thenBy { it.title.lowercase() }
            )
    }
    fun canonicalSundayUuid(date: LocalDate): String =
        SyncIds.sundayGatheringUuid(selectedLocationUuid ?: SyncIds.mainChurchUuid, date.toEpochDay())

    // If there is still no selection (e.g. after app start), pick the default Sunday.
    LaunchedEffect(selectedGatheringUuid, selectedLocationUuid, month) {
        val loc = selectedLocationUuid ?: return@LaunchedEffect
        if (selectedGatheringUuid == null) {
            val date = selection.sunday ?: DateUtils.defaultSunday(month)
            updateSelection {
                it.copy(
                    sunday = date,
                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(loc, d.toEpochDay()) }
                )
            }
        }
    }

    val selectedGathering = gatherings.firstOrNull { it.uuid == selectedGatheringUuid }
    val selectedDate: LocalDate? = selectedGathering?.let { DateUtils.fromEpochDay(it.dateEpochDay) }
        ?: selection.sunday

    // Make sure a canonical Sunday gathering actually exists before any
    // attendance mark is written (prevents a missing-gathering FK error).
    LaunchedEffect(selectedGatheringUuid, selectedGathering, selectedDate, selectedLocationUuid) {
        val locUuid = selectedLocationUuid
        if (selectedGatheringUuid != null && selectedGathering == null &&
            selectedDate != null && locUuid != null
        ) {
            viewModel.ensureSundayGathering(locUuid, selectedDate.toEpochDay())
        }
    }

    val activeMembers = remember(members) {
        members.filter { !it.isArchived }
            .sortedWith(compareBy<Person> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() })
    }
    val recordsByPerson = remember(attendance, selectedGatheringUuid) {
        val uuid = selectedGatheringUuid ?: return@remember emptyMap()
        attendance.filter { it.gatheringUuid == uuid }.associateBy { it.personUuid }
    }
    val attendeeIds = remember(recordsByPerson) {
        recordsByPerson.values.filter { it.deletedAt == null && !it.isServing }.map { it.personUuid }.toSet()
    }
    val servingIds = remember(recordsByPerson) {
        recordsByPerson.values.filter { it.deletedAt == null && it.isServing }.map { it.personUuid }.toSet()
    }
    // Headcount and progress are members only; guests are shown separately.
    val peopleById = remember(activeMembers) { activeMembers.associateBy { it.uuid } }
    val memberPresentCount = attendeeIds.count { peopleById[it]?.isGuest == false }
    val guestPresentCount = attendeeIds.count { peopleById[it]?.isGuest == true }
    val memberActiveCount = activeMembers.count { !it.isGuest }
    val filtered = remember(activeMembers, query) {
        if (query.isBlank()) activeMembers
        else activeMembers.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    val grouped = remember(filtered) {
        Profile.entries.mapNotNull { profile ->
            val group = filtered.filter { it.profileEnum == profile }
            if (group.isEmpty()) null else profile to group
        }
    }
    val haptics = LocalHapticFeedback.current
    val locationByUuid = locations.associateBy { it.uuid }
    val typeByUuid = types.associateBy { it.uuid }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "heading") {
                Column {
                    Text("Attendance", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Choose a location and gathering, tap to mark present, or scan a QR card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item(key = "location") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Location", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    HorizontalChipRow {
                        for (loc in locations) {
                            SelectableChip(loc.name, selected = selectedLocationUuid == loc.uuid) {
                                val newLoc = loc.uuid
                                // Keep the selected week/date when switching locations.
                                val date = selection.sunday ?: DateUtils.defaultSunday(month)
                                val canonical = date?.let {
                                    SyncIds.sundayGatheringUuid(newLoc, it.toEpochDay())
                                }
                                val existing = if (date != null) {
                                    gatherings.firstOrNull {
                                        it.locationUuid == newLoc &&
                                            it.dateEpochDay == date.toEpochDay() &&
                                            it.uuid == canonical
                                    } ?: gatherings.firstOrNull {
                                        it.locationUuid == newLoc &&
                                            it.dateEpochDay == date.toEpochDay() &&
                                            it.deletedAt == null
                                    }
                                } else null
                                updateSelection {
                                    it.copy(
                                        locationUuid = newLoc,
                                        sunday = date,
                                        gatheringUuid = existing?.uuid ?: canonical
                                    )
                                }
                            }
                        }
                        if (locations.isEmpty()) Text("Main Church", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item(key = "month") {
                MonthSelector(
                    label = DateUtils.formatMonthYear(month),
                    onPrevious = {
                        val newMonth = month.minusMonths(1)
                        val date = DateUtils.defaultSunday(newMonth)
                        val loc = selectedLocationUuid
                        updateSelection {
                            it.copy(
                                month = newMonth,
                                sunday = date,
                                gatheringUuid = if (loc != null && date != null) {
                                    SyncIds.sundayGatheringUuid(loc, date.toEpochDay())
                                } else null
                            )
                        }
                    },
                    onNext = {
                        val newMonth = month.plusMonths(1)
                        val date = DateUtils.defaultSunday(newMonth)
                        val loc = selectedLocationUuid
                        updateSelection {
                            it.copy(
                                month = newMonth,
                                sunday = date,
                                gatheringUuid = if (loc != null && date != null) {
                                    SyncIds.sundayGatheringUuid(loc, date.toEpochDay())
                                } else null
                            )
                        }
                    }
                )
            }
            item(key = "gatherings") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gatherings", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (sunday in sundays) {
                            val uuid = canonicalSundayUuid(sunday)
                            val dayGatherings = gatheringsInMonth.filter { it.dateEpochDay == sunday.toEpochDay() }
                            val count = attendance.count { it.gatheringUuid == uuid && it.deletedAt == null && !it.isServing }
                            val isSelected = selectedGatheringUuid == uuid
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                                    .border(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                                    .clickable {
                                        updateSelection {
                                            it.copy(sunday = sunday, gatheringUuid = uuid)
                                        }
                                        selectedLocationUuid?.let {
                                            viewModel.ensureSundayGathering(it, sunday.toEpochDay())
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Week ${DateUtils.weekColumn(sunday)}", style = MaterialTheme.typography.labelSmall, color = if (isSelected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                                Text(sunday.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                Text(if (count == 0) "—" else "$count present", style = MaterialTheme.typography.labelSmall, color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant)
                                if (dayGatherings.size > 1) {
                                    Text("${dayGatherings.size} gatherings", style = MaterialTheme.typography.labelSmall, color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    val otherGatherings = gatheringsInMonth.filter {
                        it.typeUuid !in sundayTypeUuids || it.uuid != canonicalSundayUuid(DateUtils.fromEpochDay(it.dateEpochDay))
                    }
                    if (otherGatherings.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (g in otherGatherings) {
                                val count = attendance.count { it.gatheringUuid == g.uuid && it.deletedAt == null && !it.isServing }
                                val label = "${g.title} · ${DateUtils.formatShort(DateUtils.fromEpochDay(g.dateEpochDay))}" +
                                    (formatGatheringTime(g.timeMinutes).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "") + " · $count"
                                SelectableChip(label, selected = selectedGatheringUuid == g.uuid) {
                                    val gDate = DateUtils.fromEpochDay(g.dateEpochDay)
                                    updateSelection {
                                        it.copy(
                                            month = YearMonth.from(gDate),
                                            sunday = gDate,
                                            gatheringUuid = g.uuid
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = onNewGathering, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New gathering", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (selectedGatheringUuid != null) {
                item(key = "summary") {
                    val progress = if (memberActiveCount == 0) 0f else memberPresentCount.toFloat() / memberActiveCount
                    val gatheringLabel = selectedGathering?.let { g ->
                        val loc = locationByUuid[g.locationUuid]?.name ?: "Gathering"
                        val type = typeByUuid[g.typeUuid]?.name ?: ""
                        listOf(g.title, loc, type).filter { it.isNotBlank() }.joinToString(" · ")
                    } ?: selectedDate?.let { DateUtils.formatDisplay(it) } ?: "Gathering"
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(gatheringLabel, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        selectedDate?.let { date ->
                            Text(
                                DateUtils.formatDisplay(date) + (selectedGathering?.let { formatGatheringTime(it.timeMinutes) }?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "$memberPresentCount of $memberActiveCount present" +
                                (if (guestPresentCount > 0) " · $guestPresentCount guest${if (guestPresentCount == 1) "" else "s"}" else "") +
                                (if (servingIds.isNotEmpty()) " · ${servingIds.size} serving" else ""),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Serving team members are marked separately and not counted above.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = {
                                    selectedGatheringUuid?.let {
                                        viewModel.markAllInGathering(
                                            AttendanceBulk.memberIdsForMarkAll(activeMembers), it
                                        )
                                    }
                                },
                                enabled = activeMembers.any { !it.isGuest },
                                modifier = Modifier.weight(1f)
                            ) { Text("Mark all present", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
                            TextButton(
                                onClick = { showClearConfirm = true },
                                enabled = recordsByPerson.values.any { it.deletedAt == null },
                                modifier = Modifier.weight(1f)
                            ) { Text("Clear", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                        }
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }

            item(key = "search") {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search members…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }

            if (selectedGatheringUuid != null) {
                item(key = "quick-add") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { onQuickAddGathering(Profile.FT.code, selectedGatheringUuid!!) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("First timer", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        }
                        OutlinedButton(onClick = { onQuickAddGathering(Profile.VISIT.code, selectedGatheringUuid!!) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Visitor", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        }
                    }
                }
            }

            if (activeMembers.isEmpty()) {
                item(key = "empty-members") {
                    EmptyState("No active members yet", "Add members from the Members tab, or quickly add a first timer or visitor above — they'll be marked present right away.")
                }
            } else if (filtered.isEmpty()) {
                item(key = "empty-search") { EmptyState("No matches", "No members match \"$query\".") }
            } else {
                for ((profile, group) in grouped) {
                    item(key = "header-${profile.code}") {
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            ProfileBadge(profile)
                            Spacer(Modifier.width(8.dp))
                            Text(profile.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(8.dp))
                            val groupPresent = group.count { it.uuid in attendeeIds }
                            Text("$groupPresent/${group.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(group, key = { it.uuid }) { member ->
                        val record = recordsByPerson[member.uuid]
                        val isAttendee = record != null && record.deletedAt == null && !record.isServing
                        val isServing = record != null && record.deletedAt == null && record.isServing
                        AttendanceGatheringRow(
                            member = member, isAttendee = isAttendee, isServing = isServing, today = LocalDate.now(),
                            onToggleAttendee = {
                                val g = selectedGatheringUuid
                                if (g != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAttendance(member.uuid, g, !isAttendee, AttendanceRole.ATTENDEE)
                                }
                            },
                            onToggleServing = {
                                val g = selectedGatheringUuid
                                if (g != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAttendance(member.uuid, g, !isServing, AttendanceRole.SERVING)
                                }
                            }
                        )
                    }
                }
            }
        }

        if (selectedGatheringUuid != null) {
            ExtendedFloatingActionButton(
                onClick = { selectedGatheringUuid?.let { onScanQr(it) } },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR")
                Spacer(Modifier.width(8.dp))
                Text("Scan QR", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showClearConfirm && selectedGatheringUuid != null) {
        val label = selectedGathering?.title ?: selectedDate?.let { DateUtils.formatDisplay(it) } ?: "this gathering"
        ConfirmDialog(
            title = "Clear this gathering?",
            message = "All attendance marks for $label will be removed.",
            confirmLabel = "Clear all", destructive = true,
            onConfirm = { showClearConfirm = false; selectedGatheringUuid?.let { viewModel.clearGathering(it) } },
            onDismiss = { showClearConfirm = false }
        )
    }
}

@Composable
private fun AttendanceGatheringRow(
    member: Person, isAttendee: Boolean, isServing: Boolean, today: LocalDate,
    onToggleAttendee: () -> Unit, onToggleServing: () -> Unit
) {
    val age = DateUtils.ageOf(member, today)
    val isPresent = isAttendee || isServing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isPresent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (isPresent) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                RoundedCornerShape(20.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(member, sizeDp = 48)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        member.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (member.isGuest) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "Guest",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
                Text(
                    listOfNotNull(
                        age?.let { "Age $it" },
                        member.profileEnum.title.takeIf { it.isNotEmpty() },
                        member.secondaryProfileEnum?.title
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RoleActionButton(
                label = "Present",
                selected = isAttendee,
                onClick = onToggleAttendee,
                modifier = Modifier.weight(1f)
            )
            RoleActionButton(
                label = "Serving",
                selected = isServing,
                onClick = onToggleServing,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RoleActionButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false
        )
    }
}
