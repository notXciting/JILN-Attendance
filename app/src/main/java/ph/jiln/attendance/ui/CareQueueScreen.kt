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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.CareItem
import ph.jiln.attendance.data.CareKind
import ph.jiln.attendance.data.CareRules
import ph.jiln.attendance.data.CareSettings
import ph.jiln.attendance.data.Person
import java.time.LocalDate

private enum class CareBucket(val label: String) {
    OPEN("Open"),
    SNOOZED("Snoozed"),
    HANDLED("Handled")
}

/**
 * Care Queue — turns attendance history into a short, sorted list of people
 * who need a shepherd's attention. The rules are pure and unit-tested in
 * [CareRules]; this screen only presents them and records the user's
 * contacted / snoozed choices (persisted in DataStore settings).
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
    val context = LocalContext.current

    var bucket by remember { mutableStateOf(CareBucket.OPEN) }
    val today = remember { LocalDate.now() }

    val careSettings = remember(settings.careAbsentThreshold) {
        CareSettings(absentThreshold = settings.careAbsentThreshold)
    }
    val items = remember(members, gatherings, attendance, careSettings) {
        CareRules.build(today, members, gatherings, attendance, careSettings)
    }
    val handled = settings.careHandledIds
    val snoozed = settings.careSnoozedIds
    val personByUuid = remember(members) { members.associateBy { it.uuid } }

    val open = items.filter { it.id !in handled && it.id !in snoozed }
    val snoozedItems = items.filter { it.id in snoozed && it.id !in handled }
    val handledItems = items.filter { it.id in handled }
    val shown = when (bucket) {
        CareBucket.OPEN -> open
        CareBucket.SNOOZED -> snoozedItems
        CareBucket.HANDLED -> handledItems
    }

    fun markContacted(item: CareItem) {
        val nextHandled = handled + item.id
        val nextSnoozed = snoozed - item.id
        viewModel.setCareHandledIds(nextHandled)
        viewModel.setCareSnoozedIds(nextSnoozed)
    }

    fun snooze(item: CareItem) {
        viewModel.setCareSnoozedIds(snoozed + item.id)
        viewModel.setCareHandledIds(handled - item.id)
    }

    fun restore(item: CareItem) {
        viewModel.setCareHandledIds(handled - item.id)
        viewModel.setCareSnoozedIds(snoozed - item.id)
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
                "Generated from attendance: absent members, guests to welcome or promote, and coming birthdays.",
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
                    text = "Snoozed ${snoozedItems.size}",
                    selected = bucket == CareBucket.SNOOZED,
                    modifier = Modifier.weight(1f),
                    onClick = { bucket = CareBucket.SNOOZED }
                )
                SelectableChip(
                    text = "Done ${handledItems.size}",
                    selected = bucket == CareBucket.HANDLED,
                    modifier = Modifier.weight(1f),
                    onClick = { bucket = CareBucket.HANDLED }
                )
            }

            JilnCard(padding = 12.dp) {
                Text(
                    "Flag members after missing this many Sundays in a row",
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
                        CareBucket.HANDLED -> "Nothing marked contacted yet"
                    },
                    message = when (bucket) {
                        CareBucket.OPEN -> "When someone misses several Sundays in a row, or a guest needs a welcome, they will appear here."
                        CareBucket.SNOOZED -> "Snoozed people come back here so you can follow up later."
                        CareBucket.HANDLED -> "People you mark as contacted or done appear here."
                    },
                    icon = Icons.Filled.Favorite
                )
            } else {
                for (item in shown) {
                    val person = personByUuid[item.personUuid]
                    CareItemCard(
                        item = item,
                        person = person,
                        bucket = bucket,
                        onOpen = { onOpenMember(item.personUuid) },
                        onCall = { dial(person?.phone.orEmpty()) },
                        onText = { text(person?.phone.orEmpty()) },
                        onContacted = { markContacted(item) },
                        onSnooze = { snooze(item) },
                        onRestore = { restore(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CareItemCard(
    item: CareItem,
    person: Person?,
    bucket: CareBucket,
    onOpen: () -> Unit,
    onCall: () -> Unit,
    onText: () -> Unit,
    onContacted: () -> Unit,
    onSnooze: () -> Unit,
    onRestore: () -> Unit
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
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = careKindLabel(item.kind),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        val phone = person?.phone?.trim().orEmpty()
        Spacer(Modifier.height(4.dp))
        Text(
            text = phone.ifEmpty { "No phone number saved" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (bucket) {
                CareBucket.OPEN -> {
                    if (phone.isNotEmpty()) {
                        TextButton(onClick = onCall) { Text("Call") }
                        TextButton(onClick = onText) { Text("Text") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onSnooze) { Text("Snooze") }
                    TextButton(onClick = onContacted) { Text("Contacted", fontWeight = FontWeight.Bold) }
                }
                CareBucket.SNOOZED -> {
                    if (phone.isNotEmpty()) {
                        TextButton(onClick = onCall) { Text("Call") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRestore) { Text("Move to open") }
                    TextButton(onClick = onContacted) { Text("Contacted", fontWeight = FontWeight.Bold) }
                }
                CareBucket.HANDLED -> {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRestore) { Text("Reopen") }
                }
            }
        }
    }
}

private fun careKindLabel(kind: CareKind): String = when (kind) {
    CareKind.ABSENT_STREAK -> "ABSENT"
    CareKind.PROMOTE_CANDIDATE -> "PROMOTE"
    CareKind.RETURNING_GUEST -> "RETURNING"
    CareKind.WELCOME_GUEST -> "WELCOME"
    CareKind.BIRTHDAY -> "BIRTHDAY"
}
