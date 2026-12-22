package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.SyncIds
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun formFieldBorderColor() = androidx.compose.ui.graphics.Color.Transparent

@Composable
private fun ManageField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
private fun ManageHeader(title: String, subtitle: String) {
    Column {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ManageListRow(title: String, subtitle: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    var showDelete by remember(title) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = { showDelete = true }) {
            Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
        }
    }
    if (showDelete) {
        ConfirmDialog(
            title = "Remove this?",
            message = "\"$title\" will be hidden. Past gatherings and attendance history are kept.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = { showDelete = false; onDelete() },
            onDismiss = { showDelete = false }
        )
    }
}

// ---------------------------------------------------------------------------
// Locations
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocationsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val locations by viewModel.locations.collectAsState()
    var editing by remember { mutableStateOf<Location?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var isMain by remember { mutableStateOf(false) }
    val people by viewModel.people.collectAsState()

    fun startAdd() {
        editing = null
        name = ""
        isMain = false
        showForm = true
    }
    fun startEdit(loc: Location) {
        editing = loc
        name = loc.name
        isMain = loc.isMainChurch
        showForm = true
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Locations", onBack = onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                ManageHeader(
                    "Locations",
                    "Main church and extension services. Each location keeps its own gatherings and attendance."
                )
            }
            if (showForm) {
                item(key = "loc-form") {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(if (editing == null) "Add location" else "Edit location", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        ManageField(value = name, onValueChange = { name = it }, label = "Location name *", placeholder = "e.g. Topas Sogod")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Main church", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            SelectableChip("Main church", selected = isMain) { isMain = !isMain }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val trimmed = name.trim()
                                    if (trimmed.length >= 2) {
                                        val existing = editing
                                        viewModel.saveLocation(
                                            Location(
                                                uuid = existing?.uuid ?: "",
                                                name = trimmed,
                                                isMainChurch = isMain,
                                                sortOrder = existing?.sortOrder ?: locations.size,
                                                createdAt = existing?.createdAt ?: 0L,
                                                updatedAt = existing?.updatedAt ?: 0L,
                                                updatedByDevice = existing?.updatedByDevice ?: "",
                                                versionVector = existing?.versionVector ?: ""
                                            )
                                        ) { showForm = false }
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) { Text(if (editing == null) "Add location" else "Save changes", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { showForm = false },
                                modifier = Modifier.heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Cancel") }
                        }
                    }
                }
            } else {
                item {
                    Button(
                        onClick = { startAdd() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add location", fontWeight = FontWeight.Bold)
                    }
                }
            }
            items(locations, key = { it.uuid }) { loc ->
                val count = people.count { it.homeLocationUuid == loc.uuid && !it.isArchived }
                ManageListRow(
                    title = loc.name + if (loc.isMainChurch) "  ·  Main church" else "",
                    subtitle = "$count active members with this home location",
                    onEdit = { startEdit(loc) },
                    onDelete = { viewModel.deleteLocation(loc.uuid) }
                )
            }
            if (locations.isEmpty()) {
                item { EmptyState("No locations yet", "Add the main church first, then extension locations.") }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Gathering types
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GatheringTypesScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val types by viewModel.gatheringTypes.collectAsState()
    var editing by remember { mutableStateOf<GatheringType?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var isSunday by remember { mutableStateOf(false) }

    fun startAdd() { editing = null; name = ""; isSunday = false; showForm = true }
    fun startEdit(type: GatheringType) {
        editing = type; name = type.name; isSunday = type.isSundayService; showForm = true
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Gathering types", onBack = onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                ManageHeader(
                    "Gathering types",
                    "Sunday Service, prayer meetings, parties and other gatherings. Sunday Service sheets keep the original DOCX columns."
                )
            }
            if (showForm) {
                item(key = "type-form") {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(if (editing == null) "Add gathering type" else "Edit gathering type", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        ManageField(value = name, onValueChange = { name = it }, label = "Type name *", placeholder = "e.g. Prayer Meeting")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sunday service", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            SelectableChip("Sunday service", selected = isSunday) { isSunday = !isSunday }
                        }
                        Text(
                            "Only Sunday Service types appear on the Sunday DOCX sheet. Other types use event lists (Phase 5).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val trimmed = name.trim()
                                    if (trimmed.length >= 2) {
                                        val existing = editing
                                        viewModel.saveGatheringType(
                                            GatheringType(
                                                uuid = existing?.uuid ?: "",
                                                name = trimmed,
                                                isSundayService = isSunday,
                                                sortOrder = existing?.sortOrder ?: types.size,
                                                createdAt = existing?.createdAt ?: 0L,
                                                updatedAt = existing?.updatedAt ?: 0L,
                                                updatedByDevice = existing?.updatedByDevice ?: "",
                                                versionVector = existing?.versionVector ?: ""
                                            )
                                        ) { showForm = false }
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) { Text(if (editing == null) "Add type" else "Save changes", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { showForm = false },
                                modifier = Modifier.heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Cancel") }
                        }
                    }
                }
            } else {
                item {
                    Button(
                        onClick = { startAdd() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add gathering type", fontWeight = FontWeight.Bold)
                    }
                }
            }
            items(types, key = { it.uuid }) { type ->
                ManageListRow(
                    title = type.name,
                    subtitle = if (type.isSundayService) "Sunday service" else "Event / other gathering",
                    onEdit = { startEdit(type) },
                    onDelete = { viewModel.deleteGatheringType(type.uuid) }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Gatherings list + editor
// ---------------------------------------------------------------------------

fun formatGatheringTime(timeMinutes: Int?): String {
    if (timeMinutes == null) return ""
    val h24 = (timeMinutes / 60) % 24
    val m = timeMinutes % 60
    val suffix = if (h24 < 12) "AM" else "PM"
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    return if (m == 0) "$h12 $suffix" else "$h12:${"%02d".format(m)} $suffix"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GatheringsScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onOpenGathering: (String) -> Unit = {}
) {
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val types by viewModel.gatheringTypes.collectAsState()
    val attendance by viewModel.attendance.collectAsState()

    var month by remember { mutableStateOf(java.time.YearMonth.now()) }
    var locationFilter by remember { mutableStateOf<String?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var editingUuid by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var timeText by remember { mutableStateOf("") }
    var selectedLocation by remember { mutableStateOf<String?>(null) }
    var selectedType by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Gathering?>(null) }

    val locationByUuid = locations.associateBy { it.uuid }
    val typeByUuid = types.associateBy { it.uuid }
    val filtered = gatherings
        .filter { (locationFilter == null || it.locationUuid == locationFilter) && it.deletedAt == null }
        .filter { java.time.YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month }
        .sortedWith(compareBy<Gathering> { it.dateEpochDay }.thenBy { it.timeMinutes ?: -1 }.thenBy { it.title.lowercase() })

    fun startAdd() {
        editingUuid = null
        title = ""
        date = LocalDate.now()
        timeText = ""
        selectedLocation = locations.firstOrNull { it.isMainChurch }?.uuid ?: locations.firstOrNull()?.uuid
        selectedType = types.firstOrNull { it.isSundayService }?.uuid ?: types.firstOrNull()?.uuid
        showForm = true
    }
    fun startEdit(g: Gathering) {
        editingUuid = g.uuid
        title = g.title
        date = DateUtils.fromEpochDay(g.dateEpochDay)
        timeText = formatGatheringTime(g.timeMinutes)
        selectedLocation = g.locationUuid
        selectedType = g.typeUuid
        showForm = true
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Gatherings", onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ManageHeader("Gatherings", "Services and events by location and date. Several gatherings can share one day.")
            if (!showForm) {
                Button(
                    onClick = { startAdd() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("New gathering", fontWeight = FontWeight.Bold)
                }
            }
            MonthSelector(
                label = DateUtils.formatMonthYear(month),
                onPrevious = { month = month.minusMonths(1) },
                onNext = { month = month.plusMonths(1) }
            )
            HorizontalChipRow {
                SelectableChip("All locations", selected = locationFilter == null) { locationFilter = null }
                for (loc in locations) {
                    SelectableChip(loc.name, selected = locationFilter == loc.uuid) { locationFilter = loc.uuid }
                }
            }

            if (showForm) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(if (editingUuid == null) "New gathering" else "Edit gathering", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    ManageField(value = title, onValueChange = { title = it }, label = "Title *", placeholder = "e.g. Sunday Service")
                    Text("Location", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    HorizontalChipRow {
                        for (loc in locations) {
                            SelectableChip(loc.name, selected = selectedLocation == loc.uuid) { selectedLocation = loc.uuid }
                        }
                    }
                    Text("Gathering type", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    HorizontalChipRow {
                        for (type in types) {
                            SelectableChip(type.name, selected = selectedType == type.uuid) { selectedType = type.uuid }
                        }
                    }
                    Text("Date", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .clickable { showDatePicker = true }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(DateUtils.formatDisplay(date), style = MaterialTheme.typography.bodyLarge)
                    }
                    ManageField(
                        value = timeText,
                        onValueChange = { timeText = it },
                        label = "Time (optional)",
                        placeholder = "e.g. 2 PM or 14:00"
                    )
                    Text(
                        "The first Sunday Service at a location on a date is created automatically with a shared ID, so two phones cannot duplicate it. Adding another Sunday Service that day is allowed but gets its own ID.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val loc = selectedLocation
                                val typ = selectedType
                                val trimmedTitle = title.trim()
                                if (loc != null && typ != null && trimmedTitle.length >= 2) {
                                    val existing = editingUuid?.let { id -> gatherings.firstOrNull { it.uuid == id } }
                                    viewModel.saveGathering(
                                        Gathering(
                                            uuid = existing?.uuid ?: "",
                                            typeUuid = typ,
                                            locationUuid = loc,
                                            dateEpochDay = date.toEpochDay(),
                                            timeMinutes = parseGatheringTime(timeText),
                                            title = trimmedTitle,
                                            notes = existing?.notes ?: "",
                                            createdAt = existing?.createdAt ?: 0L,
                                            updatedAt = existing?.updatedAt ?: 0L,
                                            updatedByDevice = existing?.updatedByDevice ?: "",
                                            versionVector = existing?.versionVector ?: ""
                                        )
                                    ) { showForm = false }
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) { Text(if (editingUuid == null) "Save gathering" else "Save changes", fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = { showForm = false },
                            modifier = Modifier.heightIn(min = 50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Cancel") }
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyState("No gatherings this month", "Create a gathering, or pick another month or location.")
            } else {
                for (g in filtered) {
                    val locName = locationByUuid[g.locationUuid]?.name ?: "Location"
                    val typeName = typeByUuid[g.typeUuid]?.name ?: "Gathering"
                    val attendeeCount = attendance.count {
                        it.gatheringUuid == g.uuid && it.deletedAt == null && !it.isServing
                    }
                    val servingCount = attendance.count {
                        it.gatheringUuid == g.uuid && it.deletedAt == null && it.isServing
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                            .clickable { onOpenGathering(g.uuid) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(g.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(
                                    DateUtils.formatDisplay(DateUtils.fromEpochDay(g.dateEpochDay)),
                                    formatGatheringTime(g.timeMinutes).ifBlank { null },
                                    locName,
                                    typeName
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "$attendeeCount attending" + if (servingCount > 0) " · $servingCount serving" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (typeByUuid[g.typeUuid]?.isSundayService != true) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.exportEventList(
                                                g.uuid, ph.jiln.attendance.report.ReportFormat.PDF
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("List PDF", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.exportEventList(
                                                g.uuid, ph.jiln.attendance.report.ReportFormat.CSV
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("List CSV", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                        IconButton(onClick = { startEdit(g) }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit gathering", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { pendingDelete = g }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove gathering", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    pendingDelete?.let { g ->
        ConfirmDialog(
            title = "Remove this gathering?",
            message = "\"${g.title}\" on ${DateUtils.formatDisplay(DateUtils.fromEpochDay(g.dateEpochDay))} will be removed, including its attendance marks. Past history in backups is kept.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                pendingDelete = null
                viewModel.deleteGathering(g.uuid)
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (showDatePicker) {
        val todayMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val initialMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis + 366L * 24 * 60 * 60 * 1000L
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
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
}

fun parseGatheringTime(text: String): Int? {
    val raw = text.trim().uppercase()
    if (raw.isEmpty()) return null
    // "2 PM", "2:30 PM", "14:00", "14"
    val meridiem = when {
        raw.endsWith("PM") -> "PM"
        raw.endsWith("AM") -> "AM"
        else -> null
    }
    val body = raw.removeSuffix("PM").removeSuffix("AM").trim()
    val parts = body.split(":")
    val hourRaw = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
    val minute = if (parts.size > 1) parts[1].trim().toIntOrNull() ?: 0 else 0
    if (minute !in 0..59) return null
    val hour24 = when (meridiem) {
        "PM" -> if (hourRaw in 1..11) hourRaw + 12 else if (hourRaw == 12) 12 else return null
        "AM" -> if (hourRaw == 12) 0 else if (hourRaw in 1..11) hourRaw else return null
        else -> if (hourRaw in 0..23) hourRaw else return null
    }
    return hour24 * 60 + minute
}
