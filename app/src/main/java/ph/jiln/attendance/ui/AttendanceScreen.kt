package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Member
import ph.jiln.attendance.data.Profile
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun AttendanceScreen(
    viewModel: AppViewModel,
    onQuickAdd: (profileCode: String, dateEpochDay: Long) -> Unit,
    onScanQr: (dateEpochDay: Long) -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()

    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedSunday by remember { mutableStateOf<LocalDate?>(null) }
    var query by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(month) {
        selectedSunday = DateUtils.defaultSunday(month)
    }

    val sundays = remember(month) { DateUtils.sundaysOf(month) }
    val activeMembers = remember(members) {
        members.filter { !it.isArchived }
            .sortedWith(
                compareBy<Member> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }
            )
    }
    val presentIds = remember(attendance, selectedSunday) {
        val date = selectedSunday ?: return@remember emptySet()
        attendance.filter { it.dateEpochDay == date.toEpochDay() }.map { it.memberId }.toSet()
    }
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
    val selected = selectedSunday
    val haptics = LocalHapticFeedback.current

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
                    "Tap the check to mark someone present, or scan their QR card.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "month") {
            MonthSelector(
                label = DateUtils.formatMonthYear(month),
                onPrevious = { month = month.minusMonths(1) },
                onNext = { month = month.plusMonths(1) }
            )
        }

        item(key = "sundays") {
            // Sunday chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (sunday in sundays) {
                    val count = attendance.count { it.dateEpochDay == sunday.toEpochDay() }
                    val isSelected = sunday == selectedSunday
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { selectedSunday = sunday }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Week ${DateUtils.weekColumn(sunday)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            sunday.dayOfMonth.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (count == 0) "—" else "$count present",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (selected != null) {
            item(key = "summary") {
                val presentCount = presentIds.size
                val progress = if (activeMembers.isEmpty()) 0f else presentCount.toFloat() / activeMembers.size
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        DateUtils.formatDisplay(selected),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "$presentCount of ${activeMembers.size} present",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = { viewModel.markAllPresent(activeMembers.map { it.id }, selected.toEpochDay()) },
                            enabled = activeMembers.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "Mark all present",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        }
                        TextButton(
                            onClick = { showClearConfirm = true },
                            enabled = presentCount > 0,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "Clear",
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }

        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search members…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
        }

        // Quick add first-timer / visitor
        if (selected != null) {
            item(key = "quick-add") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onQuickAdd(Profile.FT.code, selected.toEpochDay()) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("First timer", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                    OutlinedButton(
                        onClick = { onQuickAdd(Profile.VISIT.code, selected.toEpochDay()) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Visitor", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
            }
        }

        if (activeMembers.isEmpty()) {
            item(key = "empty-members") {
                EmptyState(
                    title = "No active members yet",
                    message = "Add members from the Members tab, or quickly add a first timer or visitor above — they'll be marked present right away."
                )
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty-search") {
                EmptyState("No matches", "No members match \"$query\".")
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
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        val groupPresent = group.count { it.id in presentIds }
                        Text(
                            "$groupPresent/${group.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(group, key = { it.id }) { member ->
                    val date = selectedSunday
                    val isPresent = member.id in presentIds
                    AttendanceMemberRow(
                        member = member,
                        isPresent = isPresent,
                        today = LocalDate.now(),
                        onToggle = {
                            if (date != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPresent(member.id, date.toEpochDay(), !isPresent)
                            }
                        }
                    )
                }
            }
        }
    }

    if (selectedSunday != null) {
        ExtendedFloatingActionButton(
            onClick = { selectedSunday?.let { onScanQr(it.toEpochDay()) } },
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

    if (showClearConfirm && selectedSunday != null) {
        ConfirmDialog(
            title = "Clear this Sunday?",
            message = "All attendance marks for ${DateUtils.formatDisplay(selectedSunday!!)} will be removed.",
            confirmLabel = "Clear all",
            destructive = true,
            onConfirm = {
                showClearConfirm = false
                selectedSunday?.let { viewModel.clearDate(it.toEpochDay()) }
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}

@Composable
private fun AttendanceMemberRow(
    member: Member,
    isPresent: Boolean,
    today: LocalDate,
    onToggle: () -> Unit
) {
    val age = DateUtils.ageOf(member, today)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isPresent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (isPresent) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onToggle)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MemberAvatar(member, sizeDp = 48)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                member.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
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
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 64.dp, minHeight = 52.dp)
                .clip(CircleShape)
                .background(if (isPresent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                .border(2.dp, if (isPresent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isPresent) {
                Icon(Icons.Filled.Check, contentDescription = "Present", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
            } else {
                Text(
                    "Present",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
