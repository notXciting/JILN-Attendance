package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.DirectoryContext
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.MemberDirectory
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.MemberSmartFilter
import ph.jiln.attendance.data.MemberSort
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.PrivacyMask
import ph.jiln.attendance.data.QrImportCheck
import ph.jiln.attendance.data.CareQueueModel
import ph.jiln.attendance.data.CareTaskEngine
import ph.jiln.attendance.data.ContactMethod
import ph.jiln.attendance.data.FollowUpStatus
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
    onAddMember: () -> Unit,
    onOpenTrash: () -> Unit = {},
    initialSmartFilter: String? = null,
    initialQuery: String = ""
) {
    val members by viewModel.members.collectAsState()
    val trashed by viewModel.trashedPeople.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    // Saveable so the list comes back with the same search, filters and
    // scroll position after opening a member or another screen.
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var profileFilter by rememberSaveable { mutableStateOf<Profile?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showGuests by rememberSaveable { mutableStateOf(false) }
    var sortName by rememberSaveable { mutableStateOf(MemberSort.NAME.name) }
    var smartName by rememberSaveable { mutableStateOf(initialSmartFilter) }
    var compact by rememberSaveable { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    val sort = MemberSort.entries.firstOrNull { it.name == sortName } ?: MemberSort.NAME
    val smart = MemberSmartFilter.entries.firstOrNull { it.name == smartName }

    val today = remember { LocalDate.now() }
    val directoryContext = remember(today, members, attendance, gatherings) {
        DirectoryContext.build(
            today = today,
            people = members,
            recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        )
    }
    // Scope toggles (archived / guests) first; search and smart filters live inside them.
    val scope = remember(members, showArchived, showGuests) {
        members
            .filter { if (showArchived) it.isArchived else !it.isArchived }
            .filter { if (showGuests) it.isGuest else !it.isGuest }
    }
    val visible = remember(scope, query, profileFilter, smart, sort, directoryContext) {
        val byProfile = scope.filter { member ->
            val filter = profileFilter
            filter == null || member.hasProfile(filter)
        }
        val bySmart = if (smart == null) byProfile
        else byProfile.filter { MemberDirectory.matchesSmart(it, smart, directoryContext) }
        val byQuery = bySmart.filter { MemberDirectory.matchesQuery(it, query) }
        MemberDirectory.sortPeople(byQuery, sort, directoryContext)
    }
    val activeCount = members.count { !it.isArchived && !it.isGuest }
    val guestCount = members.count { !it.isArchived && it.isGuest }

    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Members", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "$activeCount active · ${members.size - activeCount - guestCount} archived" +
                            if (guestCount > 0) " · $guestCount guests" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    OutlinedButton(
                        onClick = { sortMenuOpen = true },
                        shape = RoundedCornerShape(JilnTokens.PillPercent),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text(
                            "Sort: ${sort.label}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        for (option in MemberSort.entries) {
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    sortName = option.name
                                    sortMenuOpen = false
                                },
                                leadingIcon = if (option == sort) {
                                    { Icon(Icons.Filled.Check, contentDescription = "Selected") }
                                } else null
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(if (compact) "Comfortable rows" else "Compact rows") },
                            onClick = {
                                compact = !compact
                                sortMenuOpen = false
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            JilnTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search name, nickname, phone or notes…",
                leadingIcon = Icons.Filled.Search,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = profileFilter == null,
                        onClick = { profileFilter = null },
                        label = { Text("All") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
                items(Profile.entries.toList()) { profile ->
                    val scopeCount = scope.count { it.hasProfile(profile) }
                    FilterChip(
                        selected = profileFilter == profile,
                        onClick = { profileFilter = if (profileFilter == profile) null else profile },
                        label = { Text("${profile.code} · $scopeCount") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
                // Scope toggles live in the same strip so the filter area is
                // always one horizontally scrollable row.
                item {
                    FilterChip(
                        selected = showGuests,
                        onClick = { showGuests = !showGuests },
                        label = { Text("Guests · $guestCount") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
                item {
                    FilterChip(
                        selected = showArchived,
                        onClick = { showArchived = !showArchived },
                        label = { Text("Archived · ${members.count { it.isArchived }}") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // Smart filters (1.4): one tap finds who the church needs to look after.
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = smart == null,
                        onClick = { smartName = null },
                        label = { Text("Everyone") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
                items(MemberSmartFilter.entries.toList()) { option ->
                    val count = scope.count { member ->
                        val filter = profileFilter
                        (filter == null || member.hasProfile(filter)) &&
                            MemberDirectory.matchesSmart(member, option, directoryContext)
                    }
                    FilterChip(
                        selected = smart == option,
                        onClick = { smartName = if (smart == option) null else option.name },
                        label = { Text(if (count > 0) "${option.label} · $count" else option.label) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = onOpenTrash,
                        label = { Text("Trash · ${trashed.size}") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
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
                        else "No members match this search, filter or sort."
                    )
                }
            } else {
                LazyColumn(
                    state = rememberScreenLazyListState("members.list"),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(visible, key = { it.uuid }) { member ->
                        MemberCard(member = member, today = today, compact = compact) { onOpenMember(member.uuid) }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onAddMember,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(JilnTokens.PillPercent)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Add member", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MemberCard(member: Person, today: LocalDate, compact: Boolean = false, onClick: () -> Unit) {
    val age = DateUtils.ageOf(member, today)
    val subtitle = buildList {
        age?.let { add("Age $it") }
        if (member.phone.isNotBlank()) add(member.phone)
    }.joinToString(" · ")

    JilnCard(onClick = onClick, padding = if (compact) 10.dp else 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(member, sizeDp = if (compact) 40 else 52)
            Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = member.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (member.isArchived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (member.isArchived) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (member.isArchived) {
                        Text("Archived", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (member.isGuest) {
                        Text("Guest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!member.preferredName.isNullOrBlank()) {
                    Text(
                        text = "\"${member.preferredName}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                // Second line: profile badge(s) first, then "Age · phone".
                // The text wraps instead of being cut off, so large text sizes
                // stay readable.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProfileBadge(member.profileEnum)
                    member.secondaryProfileEnum?.let { secondary -> ProfileBadge(secondary) }
                    Text(
                        text = subtitle.ifEmpty { "—" },
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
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
    // Privacy mode (1.7): mask phone and notes until the user taps to reveal.
    val detailSettings by viewModel.settings.collectAsState()
    val privacy = detailSettings?.privacyMode == true
    var revealContact by remember(personUuid) { mutableStateOf(false) }
    val maskOn = privacy && !revealContact

    var showDelete by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showConvert by remember { mutableStateOf(false) }
    var showRegenerateQr by remember { mutableStateOf(false) }
    var hasQrToken by remember(personUuid) { mutableStateOf<Boolean?>(null) }
    var importQrState by remember(personUuid) { mutableStateOf<ImportQrUiState?>(null) }
    // Care card (schema v6): follow-up tasks and contact log for this person.
    val careTasks by viewModel.followUpTasks.collectAsState()
    val careLogs by viewModel.contactLogs.collectAsState()
    var showLogContact by remember(personUuid) { mutableStateOf(false) }
    var showAddTask by remember(personUuid) { mutableStateOf(false) }
    LaunchedEffect(personUuid) {
        hasQrToken = viewModel.primaryTokenFor(personUuid) != null
        viewModel.reconcileCareTasks()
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
        val memberAttendance = attendance.filter { it.personUuid == member.uuid && it.isPresent }
        val attendedDates = memberAttendance.mapNotNull { record ->
            gatheringDateByUuid[record.gatheringUuid]?.let { DateUtils.fromEpochDay(it) }
        }
        val thisMonthPresent = attendedDates.count { YearMonth.from(it) == YearMonth.from(today) }
        val lastAttended = attendedDates.filter { !it.isAfter(today) }.maxOrNull()

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScrollState("memberDetail.$personUuid"))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header card
            JilnCard(padding = 20.dp, horizontalAlignment = Alignment.CenterHorizontally) {
                MemberAvatar(member, sizeDp = 76)
                Spacer(Modifier.height(12.dp))
                Text(
                    member.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (!member.preferredName.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "\"${member.preferredName}\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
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
            JilnCard {
                Text("Details", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                if (!member.preferredName.isNullOrBlank()) {
                    InfoRow("Nickname", member.preferredName)
                }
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
                        if (maskOn) PrivacyMask.phone(member.phone) else member.phone.ifBlank { "—" },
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
                if (privacy && member.phone.isNotBlank() && !revealContact) {
                    TextButton(onClick = { revealContact = true }) {
                        Text(PrivacyMask.REVEAL_LABEL, fontWeight = FontWeight.SemiBold)
                    }
                }
                // Quick actions (1.4): call or text straight from the member page.
                // Both open the phone's dialer / messaging app pre-filled; the
                // app never calls or texts by itself.
                if (member.phone.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${member.phone}"))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Call", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${member.phone}"))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Text", fontWeight = FontWeight.SemiBold)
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
                    InfoRow("Notes", if (maskOn) PrivacyMask.note(member.notes) else member.notes)
                }
            }

            // Attendance summary (Member 360): rate ring, streaks and recent timeline.
            val recordedGatherings = remember(gatherings, attendance) {
                MemberMetrics.recordedGatherings(gatherings, attendance)
            }
            val attendanceSummary = remember(member, recordedGatherings) {
                MemberMetrics.forPerson(member, recordedGatherings)
            }
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (member.isGuest) {
                                val visits = attendanceSummary.guestVisitCount
                                if (visits == 0) "No visits recorded yet" else "$visits visit${if (visits == 1) "" else "s"} as a guest"
                            } else {
                                "${attendanceSummary.attendedCount} of ${attendanceSummary.possibleCount} recorded gatherings"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Sundays attended: ${memberAttendance.size} · This month: $thisMonthPresent",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RateRing(
                        percent = attendanceSummary.ratePercent,
                        caption = "rate"
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (member.isGuest) {
                    val visits = attendanceSummary.guestVisitCount
                    InfoRow(
                        "Guest visits",
                        if (visits >= 2) "$visits (Returning guest)" else visits.toString()
                    )
                }
                InfoRow(
                    "Last 8 gatherings",
                    attendanceSummary.last8.ratePercent?.let {
                        "${attendanceSummary.last8.attended} of ${attendanceSummary.last8.possible} ($it%)"
                    } ?: "No records yet"
                )
                InfoRow(
                    "Last 12 gatherings",
                    attendanceSummary.last12.ratePercent?.let {
                        "${attendanceSummary.last12.attended} of ${attendanceSummary.last12.possible} ($it%)"
                    } ?: "No records yet"
                )
                InfoRow(
                    "Last attended",
                    attendanceSummary.lastAttendedEpochDay?.let { DateUtils.formatDisplay(LocalDate.ofEpochDay(it)) }
                        ?: "Never recorded"
                )
                InfoRow(
                    "Current streak",
                    if (attendanceSummary.currentStreak > 0) "${attendanceSummary.currentStreak} in a row" else "—"
                )
                InfoRow("Longest streak", attendanceSummary.longestStreak.toString())
                if (attendanceSummary.currentAbsentStreak > 0) {
                    InfoRow(
                        "Missed recently",
                        "${attendanceSummary.currentAbsentStreak} recorded gathering${if (attendanceSummary.currentAbsentStreak == 1) "" else "s"} in a row"
                    )
                }
                if (attendanceSummary.recent.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Recent",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    for (mark in attendanceSummary.recent) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (mark.present) "✓" else "○",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (mark.present) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${DateUtils.formatDisplay(LocalDate.ofEpochDay(mark.dateEpochDay))} · ${mark.title}" +
                                    if (mark.excused) " · excused" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                // Per-person report (1.4): a plain-text summary of this member's
                // attendance, shared through the phone's share sheet.
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val text = MemberMetrics.shareText(member, attendanceSummary, today)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Attendance report: ${member.name}")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, "Share report")) }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share attendance report", fontWeight = FontWeight.SemiBold)
                }
            }

            // Care & follow-ups: durable tasks and the contact history for this person.
            val memberTasks = remember(careTasks, member.uuid) {
                careTasks.filter { it.personUuid == member.uuid && it.deletedAt == null }
                    .sortedWith(
                        compareBy<ph.jiln.attendance.data.FollowUpTask>({ it.statusEnum == FollowUpStatus.DONE }, { it.createdAt })
                    )
            }
            val memberLogs = remember(careLogs, member.uuid) {
                careLogs.filter { it.personUuid == member.uuid && it.deletedAt == null }
                    .sortedByDescending { it.at }
            }
            JilnCard {
                Text("Care & follow-ups", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                if (memberTasks.isEmpty()) {
                    Text(
                        "No follow-ups for ${member.name} right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (task in memberTasks) {
                        val statusLabel = when (task.statusEnum) {
                            FollowUpStatus.OPEN -> "OPEN"
                            FollowUpStatus.SNOOZED -> "SNOOZED"
                            FollowUpStatus.DONE -> "DONE"
                        }
                        val detailText = when (task.statusEnum) {
                            FollowUpStatus.DONE -> task.outcome?.ifBlank { null } ?: task.note.ifBlank { "Done" }
                            else -> task.note.ifBlank { "Follow up when you can." }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = CareTaskEngine.title(task.kindEnum, member.name),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (task.statusEnum == FollowUpStatus.DONE) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLogContact = true },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Log contact", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { showAddTask = true },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Add follow-up", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Contact history", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(2.dp))
                if (memberLogs.isEmpty()) {
                    Text(
                        "No contact logged yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (log in memberLogs.take(10)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(
                                text = CareQueueModel.contactLabel(log),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (log.nextStep.isNotBlank()) {
                                Text(
                                    text = "Next: ${log.nextStep}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // QR check-in
            JilnCard {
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
        if (showLogContact) {
            LogContactDialog(
                personName = member.name,
                closesTask = false,
                onDismiss = { showLogContact = false },
                onSave = { method, summary, nextStep ->
                    viewModel.logCareContact(
                        personUuid = member.uuid,
                        taskUuid = null,
                        method = method,
                        summary = summary,
                        nextStep = nextStep,
                        closeTask = false
                    )
                    showLogContact = false
                }
            )
        }
        if (showAddTask) {
            AddFollowUpDialog(
                personName = member.name,
                onDismiss = { showAddTask = false },
                onSave = { note ->
                    viewModel.addCareTask(member.uuid, note)
                    showAddTask = false
                }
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
    var nickname by remember { mutableStateOf("") }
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
            nickname = existing.preferredName ?: ""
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
            preferredName = nickname.trim().ifBlank { null },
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

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(
            title = if (isEditing) "Edit member" else "Add member",
            onBack = onCancel
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(
                    rememberScreenScrollState("memberForm.${existingPersonUuid ?: "new"}")
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (isEditing) "Update this member's details." else "Add someone to the Sunday attendance list.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. Name
            JilnTextField(
                value = name,
                onValueChange = { name = it; nameError = null },
                label = "Full name *",
                placeholder = "e.g. Maria Clara Santos",
                isError = nameError != null,
                supportingText = nameError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } }
            )
            JilnTextField(
                value = nickname,
                onValueChange = { nickname = it.take(40) },
                label = "Nickname (optional)",
                placeholder = "What they like to be called"
            )

            // 2. Status: Member or Guest.
            SectionLabel("Status")
            val statusOptions = listOf(PersonStatus.MEMBER to "Member", PersonStatus.GUEST to "Guest")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                statusOptions.forEachIndexed { index, (option, label) ->
                    SegmentedButton(
                        selected = status == option,
                        onClick = {
                            status = option
                            if (option == PersonStatus.GUEST) {
                                if (!profile.isGuest) profile = Profile.FT
                                secondaryProfile = null
                            } else if (profile.isGuest) {
                                profile = Profile.YA
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = statusOptions.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.primary
                        ),
                        icon = {},
                        label = { Text(label, style = MaterialTheme.typography.labelLarge) }
                    )
                }
            }
            Text(
                if (status == PersonStatus.GUEST) {
                    "Guests appear on Sunday sheets under First Timer / Visitor, but stay out of member lists, roster and absentee reports."
                } else {
                    "Guests are excluded from member lists, roster and absentee reports."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (status == PersonStatus.GUEST) {
                // Guest: First Timer / Visitor, then contact details.
                SectionLabel("Guest profile *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip("First Timer", selected = profile == Profile.FT) { profile = Profile.FT }
                    SelectableChip("Visitor", selected = profile == Profile.VISIT) { profile = Profile.VISIT }
                }

                JilnTextField(
                    value = phone,
                    onValueChange = { input ->
                        phone = input.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(20)
                    },
                    label = "Cellphone number (optional)",
                    placeholder = "e.g. 0917 123 4567",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
            } else {
                // 3. Age inputs first: age + gender decide the main profile.
                SectionLabel("Gender")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectableChip("Not specified", selected = gender == null) { gender = null }
                    SelectableChip("Male", selected = gender == Gender.MALE) { gender = Gender.MALE; profileError = null }
                    SelectableChip("Female", selected = gender == Gender.FEMALE) { gender = Gender.FEMALE; profileError = null }
                }

                SectionLabel("Birthdate")
                JilnCard(onClick = { showDatePicker = true }, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(
                            icon = Icons.Filled.CalendarMonth,
                            size = 40.dp,
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                birthdate?.let { DateUtils.formatDisplay(it) } ?: "Select birthdate (optional)",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (birthdate == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            computedAge?.let { age ->
                                Text(
                                    "Age: $age",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (birthdate != null) {
                            TextButton(onClick = { birthdate = null }) { Text("Clear") }
                        }
                    }
                }
                if (birthdate == null) {
                    JilnTextField(
                        value = manualAgeText,
                        onValueChange = { input ->
                            manualAgeText = input.filter { it.isDigit() }.take(3)
                        },
                        label = "Age (if birthdate unknown)",
                        placeholder = "e.g. 34",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }

                // 4. Main profile: derived automatically; a compact drop-down
                // is shown only when age/gender do not decide it.
                SectionLabel("Main profile")
                if (derivedProfile != null) {
                    val derived = derivedProfile!!
                    JilnCard(tonal = true, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProfileBadge(derived)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    derived.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    computedAge?.let { age ->
                                        if (birthdate != null) "Age $age · set automatically from birthdate"
                                        else "Age $age · set from the age above"
                                    } ?: derived.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    if (needsAdultChoice) {
                        Text(
                            "Age 36 and above: pick M or W below, or set Gender above and it fills in automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Enter birthdate or age above and this fills in automatically, or pick one below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    MainProfileDropdown(
                        selected = profile,
                        options = if (needsAdultChoice) listOf(Profile.M, Profile.W) else Profile.mainProfiles,
                        onSelect = { profile = it; profileError = null },
                        error = profileError
                    )
                }
                SecondaryProfilePicker(selected = secondaryProfile) { secondaryProfile = it }

                JilnTextField(
                    value = phone,
                    onValueChange = { input ->
                        phone = input.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(20)
                    },
                    label = "Cellphone number (optional)",
                    placeholder = "e.g. 0917 123 4567",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
            }

            // Notes
            JilnTextField(
                value = notes,
                onValueChange = { notes = it },
                label = "Notes (optional, not printed)",
                placeholder = "Anything helpful to remember…",
                singleLine = false,
                minLines = 2,
                maxLines = 4
            )
        }

        // Sticky save bar
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            JilnPrimaryButton(
                text = if (isEditing) "Save changes" else "Save member",
                icon = Icons.Filled.Check,
                onClick = { attemptSave() },
                modifier = Modifier.fillMaxWidth()
            )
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

/**
 * Compact drop-down for the manual main-profile fallback (only shown when
 * age + gender do not derive the band on their own, or for 36+ M/W).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainProfileDropdown(
    selected: Profile,
    options: List<Profile>,
    onSelect: (Profile) -> Unit,
    error: String?
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = "${selected.code} — ${selected.title}",
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            label = { Text("Choose main profile") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = formFieldColors()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            for (option in options) {
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                "${option.code} — ${option.title}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${option.description} · ${option.ageHint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    trailingIcon = {
                        if (option == selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            }
        }
    }
}
@Composable
private fun formFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface
)
