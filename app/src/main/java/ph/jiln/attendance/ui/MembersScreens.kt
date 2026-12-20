package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.Member
import ph.jiln.attendance.data.Profile
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// Members list
// ---------------------------------------------------------------------------

@Composable
fun MembersScreen(
    viewModel: AppViewModel,
    onOpenMember: (Long) -> Unit,
    onAddMember: () -> Unit
) {
    val members by viewModel.members.collectAsState()
    var query by remember { mutableStateOf("") }
    var profileFilter by remember { mutableStateOf<Profile?>(null) }
    var showArchived by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    val visible = remember(members, query, profileFilter, showArchived) {
        members
            .filter { if (showArchived) it.isArchived else !it.isArchived }
            .filter { member ->
                val filter = profileFilter
                filter == null || member.hasProfile(filter)
            }
            .filter {
                query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) ||
                    it.phone.contains(query.trim()) ||
                    it.allProfileEnums.any { profile ->
                        profile.code.contains(query.trim(), ignoreCase = true) ||
                            profile.title.contains(query.trim(), ignoreCase = true)
                    }
            }
            .sortedWith(
                compareBy<Member> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }
            )
    }
    val activeCount = members.count { !it.isArchived }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            Text("Members", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "$activeCount active · ${members.size - activeCount} archived",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search name or cellphone…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SelectableChip("All", selected = profileFilter == null && !showArchived) {
                        profileFilter = null; showArchived = false
                    }
                }
                items(Profile.entries.toList()) { profile ->
                    SelectableChip(profile.code, selected = profileFilter == profile && !showArchived) {
                        profileFilter = profile; showArchived = false
                    }
                }
                item {
                    SelectableChip("Archived", selected = showArchived) {
                        showArchived = true; profileFilter = null
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            if (visible.isEmpty()) {
                if (members.isEmpty()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(24.dp))
                        EmptyState(
                            title = "No members yet",
                            message = "Add your first member — it only takes a name and a profile. Birthdate and cellphone number are optional."
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onAddMember,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add your first member", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    EmptyState(
                        title = "No matches",
                        message = if (showArchived) "No archived members here."
                        else "No members match this search or filter."
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(visible, key = { it.id }) { member ->
                        MemberCard(member = member, today = today) { onOpenMember(member.id) }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddMember,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(50)
        ) {
            Row(
                Modifier.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add member")
                Spacer(Modifier.width(6.dp))
                Text("Add member", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MemberCard(member: Member, today: LocalDate, onClick: () -> Unit) {
    val age = DateUtils.ageOf(member, today)
    val subtitle = buildList {
        age?.let { add("Age $it") }
        if (member.phone.isNotBlank()) add(member.phone)
        member.birthdateEpochDay?.let {
            add("Born " + DateUtils.formatShort(DateUtils.fromEpochDay(it)))
        }
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MemberAvatar(member)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = member.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (member.isArchived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (member.isArchived) TextDecoration.LineThrough else null,
                maxLines = 1
            )
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                member.secondaryProfileEnum?.let { secondary ->
                    "${member.profileEnum.description} · + ${secondary.title}"
                } ?: member.profileEnum.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            ProfileBadge(member.profileEnum)
            member.secondaryProfileEnum?.let { secondary ->
                Spacer(Modifier.height(4.dp))
                ProfileBadge(secondary)
            }
            if (member.isArchived) {
                Spacer(Modifier.height(6.dp))
                Text("Archived", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Member detail
// ---------------------------------------------------------------------------

@Composable
fun MemberDetailScreen(
    viewModel: AppViewModel,
    memberId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onDeleted: () -> Unit
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val member = members.firstOrNull { it.id == memberId }
    val context = LocalContext.current

    var showDelete by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showConvert by remember { mutableStateOf(false) }
    var showRegenerateQr by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Member detail",
            onBack = onBack,
            actions = {
                if (member != null) {
                    IconButton(onClick = { onEdit(member.id) }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit member", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        )

        if (member == null) {
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EmptyState("Member not found", "This member may have been deleted.")
            }
            return@Column
        }

        val today = LocalDate.now()
        val age = DateUtils.ageOf(member, today)
        val memberAttendance = attendance.filter { it.memberId == member.id }
        val thisMonthPresent = memberAttendance.count {
            YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == YearMonth.from(today)
        }
        val lastAttended = memberAttendance.map { DateUtils.fromEpochDay(it.dateEpochDay) }
            .filter { !it.isAfter(today) }
            .maxOrNull()

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MemberAvatar(member, sizeDp = 76)
                Spacer(Modifier.height(12.dp))
                Text(
                    member.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProfileBadge(member.profileEnum)
                    member.secondaryProfileEnum?.let { secondary -> ProfileBadge(secondary) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    member.secondaryProfileEnum?.let { secondary ->
                        "${member.profileEnum.description} · + ${secondary.title}"
                    } ?: member.profileEnum.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (member.isArchived) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("Archived", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Details card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("Details", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                InfoRow(
                    "Profile",
                    member.allProfileEnums.joinToString(" · ") { "${it.code} — ${it.title}" }
                )
                InfoRow("Gender", member.genderEnum?.label ?: "Not specified")
                InfoRow(
                    "Birthdate",
                    member.birthdateEpochDay?.let { DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it)) } ?: "Unknown"
                )
                InfoRow("Age", age?.toString() ?: "—")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InfoRow("Cellphone", member.phone.ifBlank { "—" }, Modifier.weight(1f))
                    if (member.phone.isNotBlank()) {
                        IconButton(onClick = {
                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${member.phone}"))
                            runCatching { context.startActivity(intent) }
                        }) {
                            Icon(Icons.Filled.Call, contentDescription = "Call ${member.name}", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                InfoRow(
                    "Member since",
                    Instant.ofEpochMilli(member.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
                        .format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                )
                InfoRow("Status", if (member.isArchived) "Archived" else "Active")
                if (member.notes.isNotBlank()) {
                    InfoRow("Notes", member.notes)
                }
            }

            // Attendance summary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("Attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                InfoRow("Sundays attended", memberAttendance.size.toString())
                InfoRow("This month", thisMonthPresent.toString())
                InfoRow(
                    "Last attended",
                    lastAttended?.let { DateUtils.formatDisplay(it) } ?: "Never recorded"
                )
            }

            // QR check-in
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("QR check-in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (member.qrToken.isNullOrBlank()) {
                        "This member does not have a QR code yet. One is issued automatically when you save the member."
                    } else {
                        "Print ${member.name}'s card or sticker from the Export tab (ID cards). Scanning it at the door marks them present."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showRegenerateQr = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Regenerate QR code", fontWeight = FontWeight.SemiBold)
                }
            }

            if (member.profileEnum == Profile.FT || member.profileEnum == Profile.VISIT) {
                OutlinedButton(
                    onClick = { showConvert = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Convert to regular member", fontWeight = FontWeight.Bold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (member.isArchived) viewModel.setArchived(member.id, false) else showArchiveConfirm = true },
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(if (member.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (member.isArchived) "Restore" else "Archive", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { showDelete = true },
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                "Archived members are hidden from attendance and exports, but stay in backups. Deleting removes the member and their attendance permanently.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (member != null) {
        if (showDelete) {
            ConfirmDialog(
                title = "Delete member?",
                message = "\"${member.name}\" and all of their attendance records will be permanently deleted. This cannot be undone.",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = {
                    showDelete = false
                    viewModel.deleteMember(member.id) { onDeleted() }
                },
                onDismiss = { showDelete = false }
            )
        }
        if (showArchiveConfirm) {
            ConfirmDialog(
                title = "Archive member?",
                message = "${member.name} will be hidden from attendance and exports. You can restore them anytime.",
                confirmLabel = "Archive",
                onConfirm = {
                    showArchiveConfirm = false
                    viewModel.setArchived(member.id, true)
                },
                onDismiss = { showArchiveConfirm = false }
            )
        }
        if (showConvert) {
            ConvertMemberDialog(
                member = member,
                onDismiss = { showConvert = false },
                onConfirm = { newProfile ->
                    showConvert = false
                    viewModel.updateMember(
                        member.copy(profile = newProfile.code, secondaryProfile = null)
                    )
                }
            )
        }
        if (showRegenerateQr) {
            ConfirmDialog(
                title = "Regenerate QR code?",
                message = "${member.name} will get a new QR code. Their old printed card or sticker will stop working immediately — print a replacement from the Export tab (ID cards).",
                confirmLabel = "Regenerate",
                onConfirm = {
                    showRegenerateQr = false
                    viewModel.regenerateQr(member.id)
                },
                onDismiss = { showRegenerateQr = false }
            )
        }
    }
}

@Composable
private fun ConvertMemberDialog(
    member: Member,
    onDismiss: () -> Unit,
    onConfirm: (Profile) -> Unit
) {
    val today = LocalDate.now()
    val age = DateUtils.ageOf(member, today)
    val suggested = DateUtils.suggestedProfile(age, member.genderEnum)
    var selected by remember(member.id) { mutableStateOf(suggested ?: Profile.YA) }
    // With a birthdate the profile is derived, not chosen (36+ needs M/W).
    // Without one, any age-band profile can be picked manually.
    val fromBirthdate = member.birthdateEpochDay != null && suggested != null
    val options = if (member.birthdateEpochDay != null && (age ?: 0) >= 36) {
        listOf(Profile.M, Profile.W)
    } else {
        listOf(Profile.M, Profile.W, Profile.YA, Profile.KKB, Profile.KIDS)
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convert to regular member", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${member.name} will keep their attendance history and simply change profile. The first-timer/visitor check will be cleared.")
                Spacer(Modifier.height(10.dp))
                if (fromBirthdate && suggested != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfileBadge(suggested)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(suggested.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            Text("From birthdate${age?.let { " · age $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                for (profile in if (fromBirthdate) emptyList() else options) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selected = profile }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == profile, onClick = { selected = profile })
                        ProfileBadge(profile)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(profile.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            Text(profile.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (profile == suggested) {
                            Spacer(Modifier.width(6.dp))
                            Text("Suggested", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) {
                Text("Convert", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Second-check picker: only FT/VISIT can ride beside an age-band primary. */
@Composable
private fun SecondaryProfilePicker(selected: Profile?, onSelect: (Profile?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Also mark as (optional)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip("None", selected = selected == null) { onSelect(null) }
            SelectableChip("First Timer", selected = selected == Profile.FT) { onSelect(Profile.FT) }
            SelectableChip("Visitor", selected = selected == Profile.VISIT) { onSelect(Profile.VISIT) }
        }
        Text(
            "The second check is counted on sheets and reports alongside the age profile.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------------------
// Add / edit member form
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberFormScreen(
    viewModel: AppViewModel,
    existingMemberId: Long?,
    presetProfile: String?,
    onDone: (Long) -> Unit,
    onCancel: () -> Unit
) {
    val members by viewModel.members.collectAsState()
    val existing = existingMemberId?.let { id -> members.firstOrNull { it.id == id } }
    val isEditing = existingMemberId != null

    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var birthdate by remember { mutableStateOf<LocalDate?>(null) }
    var manualAgeText by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf<Gender?>(null) }
    var profile by remember {
        mutableStateOf(presetProfile?.let { Profile.fromCode(it) } ?: Profile.YA)
    }
    var secondaryProfile by remember { mutableStateOf<Profile?>(null) }
    var notes by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var profileError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var pendingMember by remember { mutableStateOf<Member?>(null) }
    var populated by remember { mutableStateOf(existingMemberId == null) }

    LaunchedEffect(existing) {
        if (existing != null && !populated) {
            name = existing.name
            phone = existing.phone
            birthdate = existing.birthdateEpochDay?.let { DateUtils.fromEpochDay(it) }
            manualAgeText = existing.manualAge?.toString() ?: ""
            gender = existing.genderEnum
            profile = existing.profileEnum
            secondaryProfile = existing.secondaryProfileEnum
            notes = existing.notes
            populated = true
        }
    }

    val today = LocalDate.now()
    val computedAge = birthdate?.let { DateUtils.ageOn(it, today) }
        ?: manualAgeText.toIntOrNull()
    val suggested = DateUtils.suggestedProfile(computedAge, gender)
    // With a birthdate the primary is derived (never a free choice); without
    // one the manual selection stands and `suggested` stays only a suggestion.
    val derivedFromBirthdate = birthdate?.let {
        DateUtils.suggestedProfile(DateUtils.ageOn(it, today), gender)
    }
    LaunchedEffect(derivedFromBirthdate) {
        derivedFromBirthdate?.let { profile = it }
    }
    val needsAdultChoice = birthdate != null && derivedFromBirthdate == null &&
        (computedAge ?: 0) >= 36

    fun buildMember(): Member {
        val now = System.currentTimeMillis()
        val effectiveProfile = derivedFromBirthdate ?: profile
        val effectiveSecondary = if (effectiveProfile.isGuest) null else secondaryProfile
        return Member(
            id = existingMemberId ?: 0L,
            name = name.trim(),
            phone = phone.trim(),
            birthdateEpochDay = birthdate?.toEpochDay(),
            manualAge = if (birthdate == null) manualAgeText.toIntOrNull() else null,
            gender = gender?.name,
            profile = effectiveProfile.code,
            secondaryProfile = effectiveSecondary?.code,
            qrToken = existing?.qrToken,
            notes = notes.trim(),
            isArchived = existing?.isArchived ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            archivedAt = existing?.archivedAt
        )
    }

    fun saveIgnoringDuplicate() {
        val member = pendingMember ?: buildMember()
        if (isEditing) {
            viewModel.updateMember(member) { onDone(member.id) }
        } else {
            viewModel.addMember(member) { newId -> onDone(newId) }
        }
    }

    fun attemptSave() {
        if (name.trim().length < 2) {
            nameError = "Please enter the member's name."
            return
        }
        nameError = null
        if (needsAdultChoice && profile != Profile.M && profile != Profile.W) {
            profileError = "Age 36 and above needs M or W — choose Male/Female below, or pick M/W."
            return
        }
        profileError = null
        val member = buildMember()
        pendingMember = member
        // Duplicate check on the IO dispatcher via the ViewModel helper.
        // Launched here through a coroutine scope tied to composition.
        viewModel.checkDuplicateThen(member.name, existingMemberId ?: 0L) { duplicate ->
            if (duplicate != null) {
                showDuplicateDialog = true
            } else {
                saveIgnoringDuplicate()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = if (isEditing) "Edit member" else "Add member",
            onBack = onCancel
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (isEditing) "Update this member's details." else "Add someone to the Sunday attendance list.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Name
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; nameError = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Full name *") },
                placeholder = { Text("e.g. Maria Clara Santos") },
                isError = nameError != null,
                supportingText = { nameError?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = formFieldColors()
            )

            // Profile selector
            Text("Profile *", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (birthdate != null && derivedFromBirthdate != null) {
                val derived = derivedFromBirthdate!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Profile from birthdate", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text("${derived.title} · ${derived.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        computedAge?.let { age ->
                            Text("Age $age — this profile updates automatically from the birthdate.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    ProfileBadge(derived)
                }
                SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }
            } else if (birthdate != null) {
                Text(
                    "Age 36 and above: M or W follows gender. Choose Male or Female, or pick M/W directly.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip("Male", selected = gender == Gender.MALE) { gender = Gender.MALE; profileError = null }
                    SelectableChip("Female", selected = gender == Gender.FEMALE) { gender = Gender.FEMALE; profileError = null }
                }
                for (option in listOf(Profile.M, Profile.W)) {
                    val selected = profile == option
                    val colors = profileColors(option, dark = LocalIsDark.current)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) colors.container.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { profile = option; profileError = null }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(colors.container),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(option.code, color = colors.content, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(option.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selected) {
                            Box(
                                Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                            }
                        } else {
                            Box(Modifier.size(26.dp).clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        }
                    }
                }
                profileError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }
            } else {
            if (suggested != null && suggested != profile) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable { profile = suggested; profileError = null }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Suggested from age${gender?.let { " and gender" } ?: ""}: ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    ProfileBadge(suggested)
                    Spacer(Modifier.width(8.dp))
                    Text("Use", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            for (option in Profile.entries) {
                val selected = profile == option
                val colors = profileColors(option, dark = LocalIsDark.current)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) colors.container.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface)
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            RoundedCornerShape(18.dp)
                        )
                        .clickable {
                            profile = option
                            if (option.isGuest) secondaryProfile = null
                            profileError = null
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(colors.container),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(option.code, color = colors.content, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(option.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(option.ageHint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    if (selected) {
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                        }
                    } else {
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                    }
                }
            }
            if (profile.isGuest) {
                Text(
                    "First Timer and Visitor already use the profile check. Add a birthdate to also count an age profile, or choose M, W, YA, KKB, or KIDS to add a First Timer/Visitor second check.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }
            }
            }

            // Gender (used for the age suggestion)
            Text("Gender", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectableChip("Not specified", selected = gender == null) { gender = null }
                SelectableChip("Male", selected = gender == Gender.MALE) { gender = Gender.MALE }
                SelectableChip("Female", selected = gender == Gender.FEMALE) { gender = Gender.FEMALE }
            }

            // Birthdate
            Text("Birthdate", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .clickable { showDatePicker = true }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        birthdate?.let { DateUtils.formatDisplay(it) } ?: "Select birthdate (optional)",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (birthdate == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    computedAge?.let { age ->
                        Text("Age: $age", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (birthdate != null) {
                    TextButton(onClick = { birthdate = null }) { Text("Clear") }
                }
            }

            if (birthdate == null) {
                OutlinedTextField(
                    value = manualAgeText,
                    onValueChange = { input ->
                        manualAgeText = input.filter { it.isDigit() }.take(3)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Age (if birthdate unknown)") },
                    placeholder = { Text("e.g. 34") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = formFieldColors()
                )
            }

            // Phone
            OutlinedTextField(
                value = phone,
                onValueChange = { input ->
                    phone = input.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(20)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Cellphone number (optional)") },
                placeholder = { Text("e.g. 0917 123 4567") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = formFieldColors()
            )

            // Notes
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Notes (optional, not printed)") },
                placeholder = { Text("Anything helpful to remember…") },
                shape = RoundedCornerShape(16.dp),
                colors = formFieldColors(),
                minLines = 2,
                maxLines = 4
            )
        }

        // Sticky save bar
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            Button(
                onClick = { attemptSave() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Filled.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (isEditing) "Save changes" else "Save member", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showDatePicker) {
        val todayMillis = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val initialMillis = (birthdate ?: today.minusYears(20)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        birthdate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateDialog = false },
            title = { Text("Member already exists", color = MaterialTheme.colorScheme.primary) },
            text = { Text("A member named \"${name.trim()}\" is already in the list. Save anyway?") },
            confirmButton = {
                TextButton(onClick = {
                    showDuplicateDialog = false
                    saveIgnoringDuplicate()
                }) { Text("Save anyway", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) { Text("Go back") }
            }
        )
    }
}

@Composable
private fun formFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface
)
