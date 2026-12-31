package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.CareCard
import ph.jiln.attendance.data.CareQueueModel
import ph.jiln.attendance.data.CareSettings
import ph.jiln.attendance.data.ContactMethod
import ph.jiln.attendance.data.FollowUpStatus
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PrivacyMask
import java.time.LocalDate

private enum class CareBucket(val label: String) {
    OPEN("Open"),
    SNOOZED("Snoozed"),
    DONE("Done")
}

/**
 * Care Queue — turns attendance history into a short, sorted list of people
 * who need a shepherd's attention.
 *
 * The rules are pure and unit-tested in [ph.jiln.attendance.data.CareRules];
 * the cards join them with durable follow-up tasks and the contact log
 * (schema v6) via [CareQueueModel]. Contacted / Snoozed / Done and every
 * logged call, text or visit are stored in the database, so they survive
 * restarts and travel with backups.
 */
@Composable
fun CareQueueScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onOpenMember: (String) -> Unit
) {
    val members by viewModel.members.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val tasks by viewModel.followUpTasks.collectAsState()
    val contacts by viewModel.contactLogs.collectAsState()
    val context = LocalContext.current

    var bucket by remember { mutableStateOf(CareBucket.OPEN) }
    var logFor by remember { mutableStateOf<CareCard?>(null) }
    val today = remember { LocalDate.now() }

    // Keep the durable tasks in step with attendance and the threshold.
    LaunchedEffect(members.size, gatherings.size, attendance.size, settings.careAbsentThreshold) {
        viewModel.reconcileCareTasks()
    }

    val careSettings = remember(settings.careAbsentThreshold) {
        CareSettings(absentThreshold = settings.careAbsentThreshold)
    }
    val cards = remember(members, gatherings, attendance, careSettings, tasks, contacts) {
        CareQueueModel.build(
            today = today,
            people = members,
            gatherings = gatherings,
            attendance = attendance,
            settings = careSettings,
            tasks = tasks,
            contacts = contacts
        )
    }
    val personByUuid = remember(members) { members.associateBy { it.uuid } }

    val open = cards.filter { it.status == FollowUpStatus.OPEN }
    val snoozedCards = cards.filter { it.status == FollowUpStatus.SNOOZED }
    val doneCards = cards.filter { it.status == FollowUpStatus.DONE }
    val shown = when (bucket) {
        CareBucket.OPEN -> open
        CareBucket.SNOOZED -> snoozedCards
        CareBucket.DONE -> doneCards
    }

    fun moveTo(card: CareCard, status: FollowUpStatus, outcome: String? = null) {
        val uuid = card.taskUuid ?: return
        viewModel.setCareTaskStatus(uuid, status, outcome)
    }

    fun dial(phone: String) {
        val number = phone.trim()
        if (number.isEmpty()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        }
    }

    fun text(phone: String) {
        val number = phone.trim()
        if (number.isEmpty()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Care queue", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = when {
                    open.isEmpty() -> "Everyone is cared for. No open follow-ups right now."
                    open.size == 1 -> "1 person needs care today."
                    else -> "${open.size} people need care today."
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Generated from attendance: absent members, guests to welcome or promote, and coming birthdays. Follow-ups and contact history are saved with your data and backups.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectableChip(
                    text = "Open ${open.size}",
                    selected = bucket == CareBucket.OPEN,
                    modifier = Modifier.weight(1f),
                    onClick = { bucket = CareBucket.OPEN }
                )
                SelectableChip(
                    text = "Snoozed ${snoozedCards.size}",
                    selected = bucket == CareBucket.SNOOZED,
                    modifier = Modifier.weight(1f),
                    onClick = { bucket = CareBucket.SNOOZED }
                )
                SelectableChip(
                    text = "Done ${doneCards.size}",
                    selected = bucket == CareBucket.DONE,
                    modifier = Modifier.weight(1f),
                    onClick = { bucket = CareBucket.DONE }
                )
            }

            JilnCard(padding = 12.dp) {
                Text(
                    "Flag members after missing this many services in a row",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (count in listOf(2, 3, 4, 5)) {
                        SelectableChip(
                            text = "$count",
                            selected = settings.careAbsentThreshold == count,
                            onClick = {
                                if (settings.careAbsentThreshold != count) {
                                    viewModel.setCareAbsentThreshold(count)
                                }
                            }
                        )
                    }
                }
            }

            if (shown.isEmpty()) {
                EmptyState(
                    title = when (bucket) {
                        CareBucket.OPEN -> "No open follow-ups"
                        CareBucket.SNOOZED -> "Nothing snoozed"
                        CareBucket.DONE -> "Nothing finished yet"
                    },
                    message = when (bucket) {
                        CareBucket.OPEN -> "When someone misses several services in a row, or a guest needs a welcome, they will appear here."
                        CareBucket.SNOOZED -> "Snoozed people come back here so you can follow up later."
                        CareBucket.DONE -> "Follow-ups you log contact for, or that close by themselves, appear here with how they ended."
                    },
                    icon = Icons.Filled.Favorite
                )
            } else {
                for (card in shown) {
                    val person = personByUuid[card.personUuid]
                    CareCardView(
                        card = card,
                        person = person,
                        bucket = bucket,
                        privacy = settings.privacyMode,
                        onOpen = { onOpenMember(card.personUuid) },
                        onCall = { dial(person?.phone.orEmpty()) },
                        onText = { text(person?.phone.orEmpty()) },
                        onLog = { logFor = card },
                        onContacted = { moveTo(card, FollowUpStatus.DONE, "Contacted") },
                        onSnooze = { moveTo(card, FollowUpStatus.SNOOZED) },
                        onReopen = { moveTo(card, FollowUpStatus.OPEN) }
                    )
                }
            }
        }
    }

    val logging = logFor
    if (logging != null) {
        LogContactDialog(
            personName = logging.personName,
            onDismiss = { logFor = null },
            onSave = { method, summary, nextStep ->
                viewModel.logCareContact(
                    personUuid = logging.personUuid,
                    taskUuid = logging.taskUuid,
                    method = method,
                    summary = summary,
                    nextStep = nextStep,
                    closeTask = true
                )
                logFor = null
            }
        )
    }
}

@Composable
private fun CareCardView(
    card: CareCard,
    person: Person?,
    bucket: CareBucket,
    privacy: Boolean = false,
    onOpen: () -> Unit,
    onCall: () -> Unit,
    onText: () -> Unit,
    onLog: () -> Unit,
    onContacted: () -> Unit,
    onSnooze: () -> Unit,
    onReopen: () -> Unit
) {
    JilnCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (person != null) {
                MemberAvatar(person, sizeDp = 42)
            } else {
                IconTile(Icons.Filled.Person, size = 42.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = card.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = card.kindLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        val phone = person?.phone?.trim().orEmpty()
        Spacer(Modifier.height(4.dp))
        Text(
            // Privacy mode masks the number on the card; Call / Text still
            // dial the real saved number.
            text = when {
                phone.isEmpty() -> "No phone number saved"
                privacy -> PrivacyMask.phone(phone)
                else -> phone
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val outcome = card.outcome
        if (bucket == CareBucket.DONE && !outcome.isNullOrBlank()) {
            Text(
                text = "Outcome: $outcome",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        card.latestContactLabel?.let { label ->
            Text(
                text = "Last contact: $label",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (bucket == CareBucket.OPEN && phone.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCall) { Text("Call") }
                TextButton(onClick = onText) { Text("Text") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (bucket) {
                CareBucket.OPEN -> {
                    TextButton(onClick = onSnooze) { Text("Snooze") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onLog) { Text("Log contact") }
                    TextButton(onClick = onContacted) { Text("Contacted", fontWeight = FontWeight.Bold) }
                }
                CareBucket.SNOOZED -> {
                    if (phone.isNotEmpty()) {
                        TextButton(onClick = onCall) { Text("Call") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onReopen) { Text("Move to open") }
                    TextButton(onClick = onLog) { Text("Log contact") }
                }
                CareBucket.DONE -> {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onLog) { Text("Log contact") }
                    TextButton(onClick = onReopen) { Text("Reopen") }
                }
            }
        }
    }
}

@Composable
internal fun AddFollowUpDialog(
    personName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add follow-up for $personName", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("What needs following up?") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Text(
                    "Saved as an open follow-up on this person. Hand-made follow-ups stay open until you mark them done.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(note) },
                enabled = note.isNotBlank()
            ) {
                Text("Save follow-up", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun LogContactDialog(
    personName: String,
    closesTask: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (ContactMethod, String, String) -> Unit
) {
    var method by remember { mutableStateOf(ContactMethod.CALL) }
    var summary by remember { mutableStateOf("") }
    var nextStep by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log contact with $personName", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "How did you reach out?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (option in ContactMethod.entries) {
                        SelectableChip(
                            text = option.label,
                            selected = method == option,
                            modifier = Modifier.weight(1f),
                            onClick = { method = option }
                        )
                    }
                }
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("What happened?") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                OutlinedTextField(
                    value = nextStep,
                    onValueChange = { nextStep = it },
                    label = { Text("Next step (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Text(
                    if (closesTask) {
                        "Saving closes this follow-up and keeps the note in the contact history."
                    } else {
                        "Saving keeps the note in the contact history on this phone and in backups."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(method, summary, nextStep) }) {
                Text("Save contact", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
