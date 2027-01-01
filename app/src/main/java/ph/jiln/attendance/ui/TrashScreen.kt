package ph.jiln.attendance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Person
import java.time.Instant
import java.time.ZoneId

/**
 * Trash (1.4): recently deleted members (soft-deleted, not merged into
 * anyone). A deleted member can be restored with their attendance and care
 * history, or removed forever with a confirmation.
 */
@Composable
fun TrashScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val trashed by viewModel.trashedPeople.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    var pendingRemove by remember { mutableStateOf<Person?>(null) }
    var showEmptyTrash by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Trash", onBack = onBack)
        if (trashed.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(24.dp))
                EmptyState(
                    title = "Trash is empty",
                    message = "Deleted members stay here until you remove them forever. You can restore them to the directory at any time."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "Deleted members stay here until you remove them forever. Restoring puts them back in the directory with their attendance and care history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(trashed, key = { it.uuid }) { person ->
                    JilnCard(padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MemberAvatar(person)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = person.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val deletedText = person.deletedAt?.let { millis ->
                                    runCatching {
                                        DateUtils.formatDisplay(
                                            Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
                                        )
                                    }.getOrNull()
                                }
                                Text(
                                    text = listOfNotNull(
                                        "${person.profileEnum.code} — ${person.profileEnum.title}",
                                        deletedText?.let { "Deleted $it" }
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.restorePerson(person.uuid) },
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { pendingRemove = person },
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remove forever", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showEmptyTrash = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Empty trash (${trashed.size})", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    pendingRemove?.let { person ->
        val records = attendance.count { it.personUuid == person.uuid }
        val recordsText = when (records) {
            0 -> "They have no attendance records."
            1 -> "This also deletes 1 attendance record."
            else -> "This also deletes $records attendance records."
        }
        ConfirmDialog(
            title = "Remove forever?",
            message = "\"${person.name}\", their QR codes and care records will be permanently deleted from this phone. $recordsText This cannot be undone.",
            confirmLabel = "Remove forever",
            destructive = true,
            onConfirm = {
                pendingRemove = null
                viewModel.removePersonForever(person.uuid)
            },
            onDismiss = { pendingRemove = null }
        )
    }
    if (showEmptyTrash) {
        val trashRecords = attendance.count { record -> trashed.any { it.uuid == record.personUuid } }
        ConfirmDialog(
            title = "Empty trash?",
            message = "All ${trashed.size} deleted member${if (trashed.size == 1) "" else "s"} and their $trashRecords attendance record${if (trashRecords == 1) "" else "s"}, QR codes and care records will be permanently deleted from this phone. This cannot be undone.",
            confirmLabel = "Empty trash",
            destructive = true,
            onConfirm = {
                showEmptyTrash = false
                viewModel.emptyTrash()
            },
            onDismiss = { showEmptyTrash = false }
        )
    }
}
