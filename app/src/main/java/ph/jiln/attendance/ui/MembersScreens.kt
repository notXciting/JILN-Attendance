package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.QrImportCheck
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
    onOpenMember: (String) -> Unit,
    onAddMember: () -> Unit
) {
    val members by viewModel.members.collectAsState()
    var query by remember { mutableStateOf("") }
    var profileFilter by remember { mutableStateOf<Profile?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    var showGuests by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    val visible = remember(members, query, profileFilter, showArchived, showGuests) {
        members
            .filter { if (showArchived) it.isArchived else !it.isArchived }
            .filter { if (showGuests) it.isGuest else !it.isGuest }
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
                compareBy<Person> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }
            )
    }
    val activeCount = members.count { !it.isArchived && !it.isGuest }
    val guestCount = members.count { !it.isArchived && it.isGuest }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            Text("Members", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "$activeCount active · ${members.size - activeCount - guestCount} archived" +
                    if (guestCount > 0) " · $guestCount guests" else "",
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
                    SelectableChip("Guests", selected = showGuests && !showArchived) {
                        showGuests = true; showArchived = false
                    }
                }
                item {
                    SelectableChip("All", selected = profileFilter == null && !showArchived && !showGuests) {
                        profileFilter = null; showArchived = false; showGuests = false
                    }
                }
                items(Profile.entries.toList()) { profile ->
                    SelectableChip(profile.code, selected = profileFilter == profile && !showArchived && !showGuests) {
                        profileFilter = profile; showArchived = false; showGuests = false
                    }
                }
                item {
                    SelectableChip("Archived", selected = showArchived) {
                        showArchived = true; profileFilter = null; showGuests = false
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
                    items(visible, key = { it.uuid }) { member ->
                        MemberCard(member = member, today = today) { onOpenMember(member.uuid) }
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
private fun MemberCard(member: Person, today: LocalDate, onClick: () -> Unit) {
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
    personUuid: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onDeleted: () -> Unit,
    onMakeIdCard: (String) -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val gatheringDateByUuid = gatherings.associate { it.uuid to it.dateEpochDay }
    val member = members.firstOrNull { it.uuid == personUuid }
    val context = LocalContext.current
    val memberName = member?.name ?: "this member"

    var showDelete by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showConvert by remember { mutableStateOf(false) }
    var showRegenerateQr by remember { mutableStateOf(false) }
    var hasQrToken by remember(personUuid) { mutableStateOf<Boolean?>(null) }
    var importQrState by remember(personUuid) { mutableStateOf<ImportQrUiState?>(null) }
    LaunchedEffect(personUuid) {
        hasQrToken = viewModel.primaryTokenFor(personUuid) != null
    }

    fun handleImportedPayload(payload: String?) {
        if (payload == null) {
            importQrState = ImportQrUiState.Message(
                "No QR code found",
                "No readable QR code was found. Try again with a clearer image or scan the card with the camera."
            )
            return
        }
        viewModel.checkImportQr(personUuid, payload) { check ->
            importQrState = when (check) {
                QrImportCheck.Invalid -> ImportQrUiState.Message(
                    "Not a JILN QR code",
                    "This QR code is not a member card from this app. Use the member's old JILN card."
                )
                is QrImportCheck.Blocked -> ImportQrUiState.Message(
                    "QR code belongs to another member",
                    "This QR code belongs to ${check.ownerName}. It cannot be saved for $memberName."
                )
                is QrImportCheck.AlreadyCurrent -> ImportQrUiState.Message(
                    "Already the current QR code",
                    "This is already $memberName's current QR code. Nothing changed."
                )
                is QrImportCheck.Ready -> ImportQrUiState.Confirm(check.token, check.restoring)
            }
        }
    }

    val importImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            decodeQrFromImage(context, uri) { payload -> handleImportedPayload(payload) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Member detail",
            onBack = onBack,
            actions = {
                if (member != null) {
                    IconButton(onClick = { onEdit(member.uuid) }) {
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
        val memberAttendance = attendance.filter { it.personUuid == member.uuid }
        val attendedDates = memberAttendance.mapNotNull { record ->
            gatheringDateByUuid[record.gatheringUuid]?.let { DateUtils.fromEpochDay(it) }
        }
        val thisMonthPresent = attendedDates.count { YearMonth.from(it) == YearMonth.from(today) }
        val lastAttended = attendedDates.filter { !it.isAfter(today) }.maxOrNull()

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
                Box(Modifier.fillMaxWidth()) {
                    InfoRow(
                        "Cellphone",
                        member.phone.ifBlank { "—" },
                        valueModifier = Modifier.padding(end = 48.dp)
                    )
                    if (member.phone.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${member.phone}"))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Call ${member.name}", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                InfoRow(
                    "Member since",
                    Instant.ofEpochMilli(member.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
                        .format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                )
                InfoRow("Type", if (member.isGuest) "Guest" else "Member")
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
                    if (hasQrToken == false) {
                        "This member does not have a QR code yet. One is issued automatically when you save the member."
                    } else {
                        "Print ${member.name}'s card or sticker from the Export tab (ID cards). Scanning it at the door marks them present."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showRegenerateQr = true },
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Regenerate QR",
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    OutlinedButton(
                        onClick = { importQrState = ImportQrUiState.Choose },
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Import old QR",
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onMakeIdCard(member.uuid) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Make ID card", fontWeight = FontWeight.Bold)
                }
            }

            if (member.isGuest) {
                Button(
                    onClick = { viewModel.promoteGuest(member.uuid) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Promote guest to member", fontWeight = FontWeight.Bold)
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
                    onClick = { if (member.isArchived) viewModel.setArchived(member.uuid, false) else showArchiveConfirm = true },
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
                "Archived members are hidden from attendance and exports, but stay in backups. Deleted members are removed from lists and reports; their attendance records stay on the device and in backups.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (member != null) {
        if (showDelete) {
            ConfirmDialog(
                title = "Delete member?",
                message = "\"${member.name}\" will be removed from lists and reports. Their attendance records stay on this device and in backups.",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = {
                    showDelete = false
                    viewModel.deleteMember(member.uuid) { onDeleted() }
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
                    viewModel.setArchived(member.uuid, true)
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
                        member.copy(
                            profile = newProfile.code,
                            secondaryProfile = null,
                            // Converting also ends guest status.
                            status = ph.jiln.attendance.data.PersonStatus.MEMBER.name
                        )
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
                    viewModel.regenerateQr(member.uuid)
                },
                onDismiss = { showRegenerateQr = false }
            )
        }
    }

    when (val importState = importQrState) {
        null -> {}
        ImportQrUiState.Choose -> {
            AlertDialog(
                onDismissRequest = { importQrState = null },
                title = { Text("Import old QR code", color = MaterialTheme.colorScheme.primary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Save an old QR code for $memberName so their printed card or sticker works again. The current QR code keeps working too.")
                        OutlinedButton(
                            onClick = { importQrState = ImportQrUiState.Scanning },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Scan old card with camera", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                importQrState = null
                                importImagePicker.launch("image/*")
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Pick an image of the card", fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { importQrState = null }) { Text("Cancel") }
                }
            )
        }
        ImportQrUiState.Scanning -> {
            QrImportScannerDialog(
                memberName = memberName,
                onPayload = { payload ->
                    importQrState = null
                    handleImportedPayload(payload)
                },
                onDismiss = { importQrState = null }
            )
        }
        is ImportQrUiState.Confirm -> {
            ConfirmDialog(
                title = "Use this old QR code?",
                message = if (importState.restoring) {
                    "This is an old QR code of $memberName. It will be saved and their old printed card will work again. The current QR code keeps working too."
                } else {
                    "This old QR code will be saved for $memberName. Their old printed card will work again. The current QR code keeps working too."
                },
                confirmLabel = "Save QR code",
                onConfirm = {
                    val token = importState.token
                    importQrState = null
                    viewModel.importQr(personUuid, token) { ok ->
                        if (ok) hasQrToken = true
                    }
                },
                onDismiss = { importQrState = null }
            )
        }
        is ImportQrUiState.Message -> {
            AlertDialog(
                onDismissRequest = { importQrState = null },
                title = { Text(importState.title, color = MaterialTheme.colorScheme.primary) },
                text = { Text(importState.message) },
                confirmButton = {
                    TextButton(onClick = { importQrState = null }) {
                        Text("OK", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    }
}

/** UI steps for importing an old member QR code on Member detail. */
private sealed interface ImportQrUiState {
    data object Choose : ImportQrUiState
    data object Scanning : ImportQrUiState
    data class Confirm(val token: String, val restoring: Boolean) : ImportQrUiState
    data class Message(val title: String, val message: String) : ImportQrUiState
}

@Composable
private fun ConvertMemberDialog(
    member: Person,
    onDismiss: () -> Unit,
    onConfirm: (Profile) -> Unit
) {
    val today = LocalDate.now()
    val age = DateUtils.ageOf(member, today)
    val suggested = DateUtils.suggestedProfile(age, member.genderEnum)
    var selected by remember(member.uuid) { mutableStateOf(suggested ?: Profile.YA) }
    // With a known age the main profile is derived, not chosen (36+ needs
    // M/W). Without any age, any main profile can be picked manually.
    val fromBirthdate = suggested != null
    val options = if ((age ?: 0) >= 36) {
        listOf(Profile.M, Profile.W)
    } else {
        Profile.mainProfiles
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convert to regular member", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${member.name} will keep their attendance history and simply change profile. The first-timer/visitor check will be cleared.")
                Spacer(Modifier.height(10.dp))
                if (suggested != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfileBadge(suggested)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(suggested.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            Text("${if (member.birthdateEpochDay != null) "From birthdate" else "From age"}${age?.let { " · age $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** Optional-profile picker: only FT/VISIT can ride beside a main (age-band) profile. */
@Composable
private fun SecondaryProfilePicker(selected: Profile?, onSelect: (Profile?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Optional profile",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip("None", selected = selected == null) { onSelect(null) }
            SelectableChip("First Timer", selected = selected == Profile.FT) { onSelect(Profile.FT) }
            SelectableChip("Visitor", selected = selected == Profile.VISIT) { onSelect(Profile.VISIT) }
        }
        Text(
            "You can also mark this member as a First Timer or Visitor, alongside any main profile.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------------------
// Add / edit member form
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MemberFormScreen(
    viewModel: AppViewModel,
    existingPersonUuid: String?,
    presetProfile: String?,
    guestMode: Boolean = false,
    onDone: (String) -> Unit,
    onCancel: () -> Unit
) {
    val members by viewModel.members.collectAsState()
    val existing = existingPersonUuid?.let { id -> members.firstOrNull { it.uuid == id } }
    val isEditing = existingPersonUuid != null

    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var birthdate by remember { mutableStateOf<LocalDate?>(null) }
    var manualAgeText by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf<Gender?>(null) }
    val preset = presetProfile?.let { Profile.fromCode(it) }
    var status by remember {
        mutableStateOf(
            if (guestMode) ph.jiln.attendance.data.PersonStatus.GUEST
            else ph.jiln.attendance.data.PersonStatus.MEMBER
        )
    }
    var profile by remember {
        mutableStateOf(
            when {
                preset == null -> Profile.YA
                preset.isGuest && guestMode -> preset
                preset.isAgeBand -> preset
                else -> Profile.YA
            }
        )
    }
    var secondaryProfile by remember {
        mutableStateOf(
            if (preset != null && preset.isGuest && !guestMode) preset else null
        )
    }
    var notes by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var profileError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var pendingMember by remember { mutableStateOf<Person?>(null) }
    var populated by remember { mutableStateOf(existingPersonUuid == null) }

    val today = LocalDate.now()
    LaunchedEffect(existing) {
        if (existing != null && !populated) {
            name = existing.name
            phone = existing.phone
            birthdate = existing.birthdateEpochDay?.let { DateUtils.fromEpochDay(it) }
            manualAgeText = existing.manualAge?.toString() ?: ""
            gender = existing.genderEnum
            status = existing.statusEnum
            if (existing.isGuest) {
                profile = existing.profileEnum
                secondaryProfile = null
            } else if (existing.profileEnum.isGuest) {
                // Legacy guest-primary member: FT/VISIT is now optional-only,
                // so move it to the optional check and start from a main profile.
                profile = DateUtils.suggestedProfile(DateUtils.ageOf(existing, today), existing.genderEnum)
                    ?: Profile.YA
                secondaryProfile = existing.profileEnum
            } else {
                profile = existing.profileEnum
                secondaryProfile = existing.secondaryProfileEnum
            }
            notes = existing.notes
            populated = true
        }
    }

    val computedAge = birthdate?.let { DateUtils.ageOn(it, today) }
        ?: manualAgeText.toIntOrNull()
    // Age (birthdate or manual) derives the main profile, never a free
    // choice; FT/VISIT stay selectable only as the optional profile.
    val derivedProfile = if (status == ph.jiln.attendance.data.PersonStatus.GUEST) null
        else DateUtils.suggestedProfile(computedAge, gender)
    LaunchedEffect(derivedProfile, status) {
        derivedProfile?.let { profile = it }
    }
    val needsAdultChoice = computedAge != null && (computedAge ?: 0) >= 36 && derivedProfile == null

    fun buildMember(): Person {
        val now = System.currentTimeMillis()
        val effectiveProfile = if (status == ph.jiln.attendance.data.PersonStatus.GUEST) {
            if (profile.isGuest) profile else Profile.FT
        } else derivedProfile ?: profile
        val effectiveSecondary = if (effectiveProfile.isGuest) null else secondaryProfile
        return Person(
            uuid = existingPersonUuid ?: "",
            name = name.trim(),
            phone = phone.trim(),
            birthdateEpochDay = birthdate?.toEpochDay(),
            manualAge = if (birthdate == null) manualAgeText.toIntOrNull() else null,
            gender = gender?.name,
            profile = effectiveProfile.code,
            secondaryProfile = effectiveSecondary?.code,
            status = status.name,
            notes = notes.trim(),
            isArchived = existing?.isArchived ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            updatedByDevice = existing?.updatedByDevice ?: ph.jiln.attendance.data.LEGACY_DEVICE_ID,
            versionVector = existing?.versionVector ?: "",
            deletedAt = existing?.deletedAt,
            mergedIntoUuid = existing?.mergedIntoUuid,
            archivedAt = existing?.archivedAt
        )
    }

    fun saveIgnoringDuplicate() {
        val member = pendingMember ?: buildMember()
        if (isEditing) {
            viewModel.updateMember(member) { onDone(member.uuid) }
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
        viewModel.checkDuplicateThen(member.name, existingPersonUuid ?: "") { duplicate ->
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

            // Status: MEMBER or GUEST (separate from FT/VISIT profiles).
            Text("Status", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectableChip(
                    "Member",
                    selected = status == ph.jiln.attendance.data.PersonStatus.MEMBER
                ) {
                    status = ph.jiln.attendance.data.PersonStatus.MEMBER
                    if (profile.isGuest) profile = Profile.YA
                }
                SelectableChip(
                    "Guest",
                    selected = status == ph.jiln.attendance.data.PersonStatus.GUEST
                ) {
                    status = ph.jiln.attendance.data.PersonStatus.GUEST
                    if (!profile.isGuest) profile = Profile.FT
                    secondaryProfile = null
                }
            }
            Text(
                "Guests are excluded from member lists, roster and absentee reports, but appear on Sunday sheets under First Timer / Visitor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (status == ph.jiln.attendance.data.PersonStatus.GUEST) {
                Text("Guest profile *", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip("First Timer", selected = profile == Profile.FT) { profile = Profile.FT }
                    SelectableChip("Visitor", selected = profile == Profile.VISIT) { profile = Profile.VISIT }
                }
            } else {
            // Profile selector: main profiles are the age bands; FT/VISIT
            // are optional-only and ride beside any main profile.
            Text("Main profile *", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (derivedProfile != null) {
                val derived = derivedProfile!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (birthdate != null) "Profile from birthdate" else "Profile from age",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold
                        )
                        Text("${derived.title} · ${derived.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        computedAge?.let { age ->
                            Text(
                                if (birthdate != null) {
                                    "Age $age — this profile updates automatically from the birthdate."
                                } else {
                                    "Age $age — derived from the age entered below."
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    ProfileBadge(derived)
                }
                SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }
            } else if (needsAdultChoice) {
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
            for (option in Profile.mainProfiles) {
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
            SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }
            }
            }

            // Gender (used with age to derive the main profile)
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
