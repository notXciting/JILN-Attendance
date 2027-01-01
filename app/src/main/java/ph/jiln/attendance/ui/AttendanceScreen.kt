package ph.jiln.attendance.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AttendanceMethod
import ph.jiln.attendance.data.AttendanceSession
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.PastAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class AttendanceSelection(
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
    /** Opens the Care queue from the Review & finish sheet's follow-up action. */
    onOpenCare: (() -> Unit)? = null,
    /** When opened as its own page (not the Attendance tab), shows a back bar. */
    onBack: (() -> Unit)? = null
) {
    val members by viewModel.members.collectAsState()
    val trashed by viewModel.trashedPeople.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val types by viewModel.gatheringTypes.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val weeklyDay = settingsOrNull?.weeklyServiceDay ?: DayOfWeek.SUNDAY

    // This phone serves one location; every gathering belongs to it.
    val locationUuid = locations.firstOrNull()?.uuid ?: SyncIds.mainChurchUuid
    val month = selection.month
    val selectedGatheringUuid = selection.gatheringUuid
    var query by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showLockPastWarn by remember { mutableStateOf(false) }
    var showUnlockPastConfirm by remember { mutableStateOf(false) }
    var showUnlockSheet by remember { mutableStateOf(false) }
    var summaryMenuOpen by remember { mutableStateOf(false) }
    var rowSheetPersonUuid by remember { mutableStateOf<String?>(null) }
    var reviewOpen by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    val undoCount by viewModel.attendanceUndoCount.collectAsState()
    fun updateSelection(transform: (AttendanceSelection) -> AttendanceSelection) {
        onSelectionChange(transform(selection))
    }

    val sundays = remember(month, weeklyDay) { DateUtils.weeklyDaysOf(month, weeklyDay) }
    val sundayTypeUuids = remember(types) { types.filter { it.isSundayService }.map { it.uuid }.toSet() }
    val gatheringsInMonth = remember(gatherings, month) {
        gatherings
            .filter { it.deletedAt == null }
            .filter { YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month }
            .sortedWith(
                compareBy<Gathering> { it.dateEpochDay }
                    .thenBy { it.timeMinutes ?: -1 }
                    .thenBy { it.title.lowercase() }
            )
    }
    fun canonicalSundayUuid(date: LocalDate): String =
        SyncIds.sundayGatheringUuid(locationUuid, date.toEpochDay())

    // If there is still no selection (e.g. after app start), pick the default service day.
    LaunchedEffect(selectedGatheringUuid, month) {
        if (selectedGatheringUuid == null) {
            val date = selection.sunday ?: DateUtils.defaultWeeklyDay(month, weeklyDay)
            updateSelection {
                it.copy(
                    sunday = date,
                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(locationUuid, d.toEpochDay()) }
                )
            }
        }
    }

    // Changing the weekly service day opens the nearest service of the new day.
    LaunchedEffect(weeklyDay) {
        val current = selection.sunday
        if (current != null && current.dayOfWeek != weeklyDay) {
            val date = DateUtils.defaultWeeklyDay(month, weeklyDay)
            updateSelection {
                it.copy(
                    sunday = date,
                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(locationUuid, d.toEpochDay()) }
                )
            }
        }
    }

    val selectedGathering = gatherings.firstOrNull { it.uuid == selectedGatheringUuid }
    val selectedDate: LocalDate? = selectedGathering?.let { DateUtils.fromEpochDay(it.dateEpochDay) }
        ?: selection.sunday
    // 5.0 read-only past attendance: a gathering dated before today is locked
    // while the phone's lock is on (default). Today stays editable.
    val today = remember { LocalDate.now() }
    val lockEnabled = settingsOrNull?.pastAttendanceLock ?: true
    val gatheringEpochDay = selectedGathering?.dateEpochDay ?: selectedDate?.toEpochDay()
    val gatheringPast = PastAttendance.isPast(gatheringEpochDay, today)
    val scopedUnlocks by viewModel.attendanceUnlocks.collectAsState()
    val pastLocked = PastAttendance.isLocked(lockEnabled, gatheringEpochDay, today, scopedUnlocks)
    // The temporary unlock (gathering / week / month) covering the selected
    // gathering, or null when the lock is off, the gathering is today/future,
    // or it is still locked.
    val activeUnlock = if (lockEnabled && gatheringPast) {
        scopedUnlocks.firstOrNull { it.covers(gatheringEpochDay) }
    } else null
    // 5.0 scoped unlocks last only while this screen is open: leaving
    // Attendance (or closing the app) re-locks every past gathering. A
    // rotation is not leaving, so the unlock survives it.
    val context = LocalContext.current
    DisposableEffect(Unit) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                viewModel.clearPastAttendanceUnlocks()
            }
        }
    }

    // Make sure a canonical Sunday gathering actually exists before any
    // attendance mark is written (prevents a missing-gathering FK error).
    LaunchedEffect(selectedGatheringUuid, selectedGathering, selectedDate) {
        if (selectedGatheringUuid != null && selectedGathering == null && selectedDate != null) {
            viewModel.ensureSundayGathering(locationUuid, selectedDate.toEpochDay())
        }
    }

    // A different gathering starts a fresh selection.
    LaunchedEffect(selectedGatheringUuid) {
        selectMode = false
        selectedIds = emptySet()
    }
    // Locking a past gathering also leaves select mode, which only marks.
    LaunchedEffect(pastLocked) {
        if (pastLocked) {
            selectMode = false
            selectedIds = emptySet()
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
    // 5.0 history-safe roster: past gatherings keep removed (Trash) members who
    // have a record there and archived members, badged and view-only; today's
    // and future rosters are exactly as before.
    val roster = remember(members, trashed, recordsByPerson, gatheringPast, pastLocked) {
        PastAttendance.roster(
            people = members,
            trashed = trashed,
            markedPersonUuids = recordsByPerson.keys,
            past = gatheringPast,
            locked = pastLocked
        )
    }
    val rosterPeople = remember(roster) { roster.map { it.person } }
    val presentIds = remember(recordsByPerson) {
        recordsByPerson.values.filter { it.isPresent }.map { it.personUuid }.toSet()
    }
    // Headcount and progress are members only; guests are shown separately.
    // Past gatherings count the whole roster, so deleting a member never
    // changes numbers that were already reported.
    val countPeople = if (gatheringPast) rosterPeople else activeMembers
    val peopleById = remember(countPeople) { countPeople.associateBy { it.uuid } }
    val memberPresentCount = presentIds.count { peopleById[it]?.isGuest == false }
    val guestPresentCount = presentIds.count { peopleById[it]?.isGuest == true }
    val memberActiveCount = countPeople.count { !it.isGuest }
    val filteredEntries = remember(roster, query) {
        if (query.isBlank()) roster
        else roster.filter { it.person.name.contains(query.trim(), ignoreCase = true) }
    }
    val filtered = remember(filteredEntries) { filteredEntries.map { it.person } }
    val grouped = remember(filteredEntries) {
        Profile.entries.mapNotNull { profile ->
            val group = filteredEntries.filter { it.person.profileEnum == profile }
            if (group.isEmpty()) null else profile to group
        }
    }
    val haptics = LocalHapticFeedback.current
    val listState = rememberScreenLazyListState("attendance.list")
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val calendarCollapsed by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 48
        }
    }

    Column(Modifier.fillMaxSize()) {
    if (onBack != null) {
        ScreenTopBar(title = "Attendance", onBack = onBack)
    }
    Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "heading") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Attendance", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (pastLocked) "Past gathering — read-only. Unlock to edit."
                            else "Tap a member to mark them present.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            // Action chips sit in the scrolling content (not floating), so
            // Scan QR can never cover members while the list scrolls.
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedGatheringUuid != null) {
                        AssistChip(
                            onClick = { selectedGatheringUuid?.let { onScanQr(it) } },
                            label = { Text("Scan QR", style = MaterialTheme.typography.labelLarge) },
                            leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                leadingIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = null,
                            modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                        )
                    }
                    AssistChip(
                        onClick = onNewGathering,
                        label = { Text("New gathering", style = MaterialTheme.typography.labelLarge) },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent),
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.primary,
                            leadingIconContentColor = MaterialTheme.colorScheme.primary
                        ),
                        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = MaterialTheme.colorScheme.outline),
                        modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                    )
                }
            }

            item(key = "month") {
                JilnCard(padding = 8.dp) {
                    MonthSelector(
                        label = DateUtils.formatMonthYear(month),
                        onPrevious = {
                            val newMonth = month.minusMonths(1)
                            val date = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)
                            updateSelection {
                                it.copy(
                                    month = newMonth,
                                    sunday = date,
                                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(locationUuid, d.toEpochDay()) }
                                )
                            }
                        },
                        onNext = {
                            val newMonth = month.plusMonths(1)
                            val date = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)
                            updateSelection {
                                it.copy(
                                    month = newMonth,
                                    sunday = date,
                                    gatheringUuid = date?.let { d -> SyncIds.sundayGatheringUuid(locationUuid, d.toEpochDay()) }
                                )
                            }
                        }
                    )
                    // All 4 or 5 week pills share one row, equal width.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (sunday in sundays) {
                            val uuid = canonicalSundayUuid(sunday)
                            val dayGatherings = gatheringsInMonth.filter { it.dateEpochDay == sunday.toEpochDay() }
                            val count = attendance.count { it.gatheringUuid == uuid && it.isPresent }
                            WeekPill(
                                modifier = Modifier.weight(1f),
                                dense = true,
                                caption = "Week ${DateUtils.weekColumn(sunday)}",
                                main = sunday.dayOfMonth.toString(),
                                footnote = if (count == 0) "—" else "$count present",
                                extra = if (dayGatherings.size > 1) "+${dayGatherings.size} gatherings" else null,
                                selected = selectedGatheringUuid == uuid,
                                onClick = {
                                    updateSelection { it.copy(sunday = sunday, gatheringUuid = uuid) }
                                    viewModel.ensureSundayGathering(locationUuid, sunday.toEpochDay())
                                }
                            )
                        }
                    }
                    val otherGatherings = gatheringsInMonth.filter {
                        it.typeUuid !in sundayTypeUuids || it.uuid != canonicalSundayUuid(DateUtils.fromEpochDay(it.dateEpochDay))
                    }
                    if (otherGatherings.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (g in otherGatherings) {
                                val count = attendance.count { it.gatheringUuid == g.uuid && it.isPresent }
                                val time = formatGatheringTime(g.timeMinutes).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""
                                val countText = if (count == 0) "none yet" else "$count present"
                                val label = "${g.title} · ${DateUtils.formatShort(DateUtils.fromEpochDay(g.dateEpochDay))}$time · $countText"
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
                }
            }

            if (selectedGatheringUuid != null) {
                item(key = "summary") {
                    val progress = if (memberActiveCount == 0) 0f else memberPresentCount.toFloat() / memberActiveCount
                    val animatedProgress by animateFloatAsState(
                        targetValue = progress.coerceIn(0f, 1f),
                        label = "attendanceProgress"
                    )
                    val gatheringLabel = selectedGathering?.let { g ->
                        val loc = locations.firstOrNull { it.uuid == g.locationUuid }?.name ?: "Gathering"
                        val type = types.firstOrNull { it.uuid == g.typeUuid }?.name ?: ""
                        // A canonical Sunday gathering is titled after its type
                        // ("Sunday Service"), so drop a type that repeats the title.
                        val parts = mutableListOf<String>()
                        for (part in listOf(g.title, loc, type)) {
                            if (part.isNotBlank() && parts.none { it.equals(part.trim(), ignoreCase = true) }) {
                                parts.add(part.trim())
                            }
                        }
                        parts.joinToString(" · ")
                    } ?: selectedDate?.let { DateUtils.formatDisplay(it) } ?: "Gathering"
                    val hasMarks = recordsByPerson.values.any { it.deletedAt == null }
                    val canMarkAll = activeMembers.any { !it.isGuest } && !pastLocked
                    JilnCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    gatheringLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                selectedDate?.let { date ->
                                    val time = selectedGathering?.let { formatGatheringTime(it.timeMinutes) }
                                        ?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""
                                    Text(
                                        DateUtils.formatDisplay(date) + time,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Box {
                                IconButton(onClick = { summaryMenuOpen = true }) {
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = "More attendance actions",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DropdownMenu(
                                    expanded = summaryMenuOpen,
                                    onDismissRequest = { summaryMenuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Mark all present") },
                                        enabled = canMarkAll,
                                        onClick = {
                                            summaryMenuOpen = false
                                            selectedGatheringUuid?.let {
                                                viewModel.markAllInGathering(
                                                    AttendanceBulk.memberIdsForMarkAll(activeMembers), it
                                                )
                                            }
                                        }
                                    )
                                    val visibleMemberIds = AttendanceBulk.memberIdsForMarkAll(
                                        filteredEntries.filter { it.editable }.map { it.person }
                                    )
                                    if (!pastLocked && query.isNotBlank() && visibleMemberIds.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Mark visible present (${visibleMemberIds.size})") },
                                            onClick = {
                                                summaryMenuOpen = false
                                                val g = selectedGatheringUuid
                                                if (g != null) {
                                                    viewModel.markAttendanceBulk(
                                                        visibleMemberIds.map { it to g },
                                                        AttendanceStatus.PRESENT
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (selectMode) "Leave select mode" else "Select members") },
                                        enabled = !pastLocked,
                                        onClick = {
                                            summaryMenuOpen = false
                                            selectMode = !selectMode
                                            selectedIds = emptySet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Review & finish") },
                                        onClick = {
                                            summaryMenuOpen = false
                                            reviewOpen = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Clear attendance",
                                                color = if (hasMarks && !pastLocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        enabled = hasMarks && !pastLocked,
                                        onClick = {
                                            summaryMenuOpen = false
                                            showClearConfirm = true
                                        }
                                    )
                                    if (lockEnabled && scopedUnlocks.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Lock past attendance again") },
                                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                            onClick = {
                                                summaryMenuOpen = false
                                                viewModel.clearPastAttendanceUnlocks()
                                            }
                                        )
                                    } else if (lockEnabled) {
                                        DropdownMenuItem(
                                            text = { Text("Unlock past attendance…") },
                                            leadingIcon = { Icon(Icons.Filled.LockOpen, contentDescription = null) },
                                            onClick = {
                                                summaryMenuOpen = false
                                                showUnlockSheet = true
                                            }
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = { Text("Lock past attendance") },
                                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                            onClick = {
                                                summaryMenuOpen = false
                                                showLockPastWarn = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (pastLocked || activeUnlock != null) {
                            Spacer(Modifier.height(8.dp))
                            val bannerColor = if (pastLocked) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.secondaryContainer
                            val bannerTint = if (pastLocked) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSecondaryContainer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bannerColor)
                                    .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (pastLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    contentDescription = null,
                                    tint = bannerTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (pastLocked) "Read-only — past attendance locked"
                                    else "Unlocked: ${unlockScopeTitle(activeUnlock?.scope)} — locks again when you leave Attendance",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = bannerTint,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        if (pastLocked) showUnlockSheet = true
                                        else viewModel.clearPastAttendanceUnlocks()
                                    },
                                    modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                                ) { Text(if (pastLocked) "Unlock" else "Lock again") }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$memberPresentCount of $memberActiveCount present" +
                                    (if (guestPresentCount > 0) " · $guestPresentCount guest${if (guestPresentCount == 1) "" else "s"}" else ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.titleSmall.tabular(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(JilnTokens.PillPercent)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            drawStopIndicator = {}
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { reviewOpen = true },
                                modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                            ) { Text("Review & finish") }
                            if (undoCount > 0) {
                                TextButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.undoAttendance()
                                    },
                                    modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                                ) { Text("Undo ($undoCount)") }
                            }
                        }
                    }
                }
            }

            item(key = "search") {
                JilnTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search members…",
                    leadingIcon = Icons.Filled.Search
                )
            }

            if (selectedGatheringUuid != null && !pastLocked) {
                item(key = "quick-add") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { onQuickAddGathering(Profile.FT.code, selectedGatheringUuid) },
                            label = { Text("First timer", style = MaterialTheme.typography.labelLarge) },
                            leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.primary,
                                leadingIconContentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                        )
                        AssistChip(
                            onClick = { onQuickAddGathering(Profile.VISIT.code, selectedGatheringUuid) },
                            label = { Text("Visitor", style = MaterialTheme.typography.labelLarge) },
                            leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.primary,
                                leadingIconContentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                        )
                    }
                }
            }

            if (selectMode && selectedGatheringUuid != null && !pastLocked) {
                item(key = "select-bar") {
                    val barGathering = selectedGatheringUuid
                    val pairs = if (barGathering == null) emptyList() else selectedIds.map { it to barGathering }
                    JilnCard(tonal = true, padding = 10.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    selectedIds = filteredEntries.filter { it.editable }
                                        .map { it.person.uuid }.toSet()
                                },
                                modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                            ) { Text("All visible") }
                            TextButton(
                                onClick = {
                                    selectMode = false
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                            ) { Text("Done") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    viewModel.markAttendanceBulk(pairs, AttendanceStatus.PRESENT)
                                    selectedIds = emptySet()
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                            ) { Text("Present") }
                            TextButton(
                                onClick = {
                                    viewModel.markAttendanceBulk(pairs, null)
                                    selectedIds = emptySet()
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                            ) { Text("Unmark") }
                        }
                    }
                }
            }

            if (roster.isEmpty()) {
                item(key = "empty-members") {
                    EmptyState(
                        title = "No active members yet",
                        message = "Add members from the Members tab, or quickly add a first timer or visitor above — they'll be marked present right away.",
                        icon = Icons.Filled.PersonAdd
                    )
                }
            } else if (filtered.isEmpty()) {
                item(key = "empty-search") {
                    EmptyState("No matches", "No members match \"$query\".", icon = Icons.Filled.Search)
                }
            } else {
                for ((profile, group) in grouped) {
                    item(key = "header-${profile.code}") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProfileBadge(profile)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                profile.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            val groupPresent = group.count { it.person.uuid in presentIds }
                            Text(
                                "$groupPresent/${group.size}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(group, key = { it.person.uuid }) { entry ->
                        val member = entry.person
                        val record = recordsByPerson[member.uuid]
                        val isPresent = record?.isPresent == true
                        val detailLabel = record?.takeIf { isPresent }?.let { r ->
                            when (r.methodEnum) {
                                AttendanceMethod.QR -> AttendanceSession.formatCheckedInTime(r.checkedInAt)
                                    ?.let { "QR at $it" } ?: "QR scan"
                                AttendanceMethod.KIOSK -> "Kiosk"
                                AttendanceMethod.IMPORT -> "Imported"
                                else -> null
                            }
                        }
                        AttendanceGatheringRow(
                            member = member,
                            isPresent = isPresent,
                            detailLabel = detailLabel,
                            badge = entry.badge,
                            editable = entry.editable,
                            selectMode = selectMode,
                            selected = member.uuid in selectedIds,
                            today = today,
                            modifier = Modifier.animateItem(),
                            onTogglePresent = {
                                val g = selectedGatheringUuid
                                if (g != null && entry.editable) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAttendance(member.uuid, g, !isPresent)
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        val result = snackbarHostState.showSnackbar(
                                            message = if (isPresent) "${member.name} marked not present" else "${member.name} marked present",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (result == SnackbarResult.ActionPerformed) {
                                            viewModel.undoAttendance()
                                        }
                                    }
                                }
                            },
                            onLongPress = { rowSheetPersonUuid = member.uuid },
                            onToggleSelect = {
                                if (entry.editable) {
                                    selectedIds = if (member.uuid in selectedIds) selectedIds - member.uuid
                                    else selectedIds + member.uuid
                                }
                            }
                        )
                    }
                }
            }
        }

        // Collapsed calendar summary: once the list scrolls past the month card
        // it shrinks into this compact bar; tap it to jump back to the calendar.
        androidx.compose.animation.AnimatedVisibility(
            visible = calendarCollapsed,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { scope.launch { listState.animateScrollToItem(0) } }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            DateUtils.formatMonthYear(month),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            selectedDate?.let { d ->
                                "${DateUtils.formatSheetWeekShort(d)} · $memberPresentCount of $memberActiveCount present"
                            } ?: "No gathering selected",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Filled.ExpandMore, contentDescription = "Show calendar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
        )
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
            title = "Unlock all past gatherings?",
            message = "This turns the past-attendance lock off, so every past gathering can be edited again — in Attendance, QR check-in and the review sheet — until you turn the lock back on in ⋮ or Settings. Removed and archived members stay view-only; restore them from Trash to edit.",
            confirmLabel = "Unlock all",
            destructive = true,
            onConfirm = {
                showUnlockPastConfirm = false
                viewModel.setPastAttendanceLock(false)
            },
            onDismiss = { showUnlockPastConfirm = false }
        )
    }
    // 5.0 Unlock sheet: unscoped or this gathering / week / month. A scoped
    // unlock re-locks by itself when Attendance closes; "All past gatherings"
    // asks for confirmation and turns the device lock off until re-locked.
    val unlockAnchor = selectedDate
    if (showUnlockSheet && unlockAnchor != null) {
        PastUnlockSheet(
            anchorDate = unlockAnchor,
            onSelectScope = { scope ->
                showUnlockSheet = false
                viewModel.unlockPastAttendance(scope, unlockAnchor.toEpochDay())
            },
            onAllPast = {
                showUnlockSheet = false
                showUnlockPastConfirm = true
            },
            onDismiss = { showUnlockSheet = false }
        )
    }

    // Row sheet: long-press a member. Editable rows offer Present / Not
    // marked / Note; removed, archived and locked past rows show details only.
    val rowSheetEntry = rowSheetPersonUuid?.let { id -> roster.firstOrNull { it.person.uuid == id } }
    if (rowSheetEntry != null && selectedGatheringUuid != null) {
        val g = selectedGatheringUuid
        val member = rowSheetEntry.person
        val record = recordsByPerson[member.uuid]
        AttendanceRowSheet(
            personName = member.name,
            currentStatus = if (record?.isPresent == true) AttendanceStatus.PRESENT else null,
            currentNote = record?.note,
            checkedInAt = record?.checkedInAt,
            methodLabel = record?.takeIf { it.isPresent }?.methodEnum?.label,
            onSelect = { status, note ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.markAttendance(member.uuid, g, status, note)
                rowSheetPersonUuid = null
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = "${member.name}: ${AttendanceSession.actionLabel(status).lowercase()}",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoAttendance()
                }
            },
            onDismiss = { rowSheetPersonUuid = null },
            readOnly = rowSheetEntry.viewOnly,
            readOnlyReason = when (rowSheetEntry.access) {
                PastAttendance.Access.REMOVED -> "Removed member — restore them from Trash to edit attendance."
                PastAttendance.Access.ARCHIVED -> "Archived member — restore them to the directory to edit attendance."
                PastAttendance.Access.LOCKED -> "Past attendance is locked. Turn the lock off in ⋮ or Settings to edit."
                PastAttendance.Access.EDITABLE -> null
            },
            readOnlyStatusLabel = when {
                record?.isPresent == true -> "Present"
                record != null -> "Absent"
                else -> "Not marked"
            }
        )
    }

    // Review & finish: summarizes the gathering without locking it.
    if (reviewOpen && selectedGatheringUuid != null) {
        val g = selectedGatheringUuid
        val walkIns = selectedGathering?.walkInCount ?: 0
        val summary = AttendanceSession.summarize(countPeople, attendance, g, walkIns)
        val marks = attendance.filter {
            it.gatheringUuid == g && it.deletedAt == null && peopleById.containsKey(it.personUuid)
        }
        val presentNames = marks.filter { it.statusEnum == AttendanceStatus.PRESENT }
            .mapNotNull { peopleById[it.personUuid]?.name }.sorted()
        val absentNames = countPeople
            .filter { !it.isGuest && it.uuid !in presentIds }
            .map { it.name }.sorted()
        val timeLabel = selectedGathering?.let { formatGatheringTime(it.timeMinutes) }
            ?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""
        ServiceReviewSheet(
            gatheringLabel = selectedGathering?.title ?: selectedDate?.let { DateUtils.formatDisplay(it) } ?: "Gathering",
            dateLabel = selectedDate?.let { DateUtils.formatDisplay(it) + timeLabel } ?: "",
            summary = summary,
            presentNames = presentNames,
            absentNames = absentNames,
            notes = selectedGathering?.notes ?: "",
            readOnly = pastLocked,
            onWalkInChange = { viewModel.setWalkInCount(g, it) },
            onSaveNotes = { viewModel.setGatheringNotes(g, it) },
            onBackupNow = { viewModel.backupNow() },
            onOpenCare = onOpenCare?.let { open -> { reviewOpen = false; open() } },
            onDismiss = { reviewOpen = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AttendanceGatheringRow(
    member: Person,
    isPresent: Boolean,
    detailLabel: String?,
    badge: String?,
    editable: Boolean,
    selectMode: Boolean,
    selected: Boolean,
    today: LocalDate,
    modifier: Modifier = Modifier,
    onTogglePresent: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val age = DateUtils.ageOf(member, today)
    val shape = RoundedCornerShape(JilnTokens.Radius.card)
    val animatedContainer by animateColorAsState(
        targetValue = when {
            selected && editable -> MaterialTheme.colorScheme.secondaryContainer
            isPresent && editable -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        label = "presentContainer"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (isPresent || selected) 1f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "presentCheck"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(animatedContainer)
            .border(
                1.dp,
                when {
                    selected && editable -> MaterialTheme.colorScheme.primary
                    isPresent && editable -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
                shape
            )
            .combinedClickable(
                onClick = {
                    if (editable) {
                        if (selectMode) onToggleSelect() else onTogglePresent()
                    }
                },
                onLongClick = {
                    if (selectMode && editable) onToggleSelect() else onLongPress()
                },
                role = if (editable) Role.Checkbox else null,
                onClickLabel = when {
                    !editable -> null
                    selectMode -> if (selected) "Deselect ${member.name}" else "Select ${member.name}"
                    isPresent -> "Mark ${member.name} not present"
                    else -> "Mark ${member.name} present"
                },
                onLongClickLabel = if (selectMode && editable) null else "Details for ${member.name}"
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MemberAvatar(member, sizeDp = 46)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    member.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (editable) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (member.isGuest) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(JilnTokens.PillPercent))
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
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(JilnTokens.PillPercent))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(JilnTokens.PillPercent))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            val subtitle = listOfNotNull(
                age?.let { "Age $it" },
                member.secondaryProfileEnum?.title,
                detailLabel
            ).joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = when {
                        !editable -> MaterialTheme.colorScheme.onSurfaceVariant
                        isPresent -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            selectMode && editable -> {
                Checkbox(checked = selected, onCheckedChange = null)
            }
            editable -> {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                        }
                        .clip(CircleShape)
                        .background(
                            when {
                                isPresent -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                        .border(
                            2.dp,
                            when {
                                isPresent -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outline
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPresent) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Present",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            // 5.0 view-only rows (locked past gathering, archived, removed) read
            // as a plain list: no tap-to-mark circle, just a small check and
            // "Present" when they attended. Long-press still opens details.
            isPresent -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Present",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/** "This gathering" / "This week" / "This month" for the unlock banner. */
private fun unlockScopeTitle(scope: PastAttendance.UnlockScope?): String = when (scope) {
    PastAttendance.UnlockScope.WEEK -> "This week"
    PastAttendance.UnlockScope.MONTH -> "This month"
    PastAttendance.UnlockScope.ALL -> "All past gatherings"
    else -> "This gathering"
}

