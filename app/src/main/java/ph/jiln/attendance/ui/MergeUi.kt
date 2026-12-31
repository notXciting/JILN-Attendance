package ph.jiln.attendance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import ph.jiln.attendance.data.MergeAudit
import ph.jiln.attendance.data.MergeChoice
import ph.jiln.attendance.data.MergeField
import ph.jiln.attendance.data.MergeModel
import ph.jiln.attendance.data.MergeSource
import ph.jiln.attendance.data.Person
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One field's value from one side of a merge, as shown on the choice chip. */
private fun mergeValue(person: Person, field: MergeField): String = when (field) {
    MergeField.NAME -> person.name.ifBlank { "—" }
    MergeField.PHONE -> person.phone.ifBlank { "—" }
    MergeField.BIRTHDATE -> person.birthdateEpochDay
        ?.let { DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it)) } ?: "—"
    MergeField.NOTES -> person.notes.ifBlank { "—" }
    MergeField.PROFILES -> person.allProfileEnums.joinToString(" + ") { it.code }.ifBlank { "—" }
}

private fun mergeAuditDate(audit: MergeAudit): String =
    runCatching {
        Instant.ofEpochMilli(audit.mergedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
    }.getOrDefault("")

/**
 * Duplicate review (1.4, Merge 2.0): candidate pairs detected from normalized
 * names and phone numbers, the recent merge history with Undo, and a
 * field-by-field merge dialog. Nothing is merged without confirmation.
 */
@Composable
fun DuplicateReviewDialog(
    viewModel: AppViewModel,
    pairs: List<Pair<Person, Person>>,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPair by remember { mutableStateOf<Pair<Person, Person>?>(null) }
    var audits by remember { mutableStateOf<List<MergeAudit>>(emptyList()) }
    val now = remember(pairs) { System.currentTimeMillis() }

    LaunchedEffect(pairs) {
        viewModel.loadMergeAudits { audits = it }
    }

    val pending = selectedPair
    if (pending != null) {
        MergeFieldChoiceDialog(
            viewModel = viewModel,
            first = pending.first,
            second = pending.second,
            onMerged = {
                selectedPair = null
                onRefresh()
            },
            onDismiss = { selectedPair = null }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Duplicate review", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (pairs.isEmpty()) {
                    Text("No likely duplicate people found.")
                } else {
                    Text(
                        "Review and confirm before merging. Names are compared ignoring accents, spacing and Jr./Sr. suffixes; phone numbers by digits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    pairs.take(20).forEach { (a, b) ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(
                                "${a.name}  ↔  ${b.name}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                listOfNotNull(
                                    a.phone.takeIf { it.isNotBlank() },
                                    b.phone.takeIf { it.isNotBlank() },
                                    a.birthdateEpochDay?.let { DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it)) }
                                ).distinct().joinToString(" · ").ifBlank { "No phone on file" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { selectedPair = a to b },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Review merge", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        HorizontalDivider()
                    }
                }
                if (audits.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Recent merges",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    for (audit in audits.take(10)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${audit.duplicateName.ifBlank { "?" }} → ${audit.survivorName.ifBlank { "?" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    when {
                                        audit.undoneAt != null -> "Undone"
                                        audit.canUndo(now) -> "Merged ${mergeAuditDate(audit)} · undo available"
                                        else -> "Merged ${mergeAuditDate(audit)} · undo expired"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (audit.canUndo(now)) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    onClick = {
                                        viewModel.undoMerge(audit.uuid) {
                                            viewModel.loadMergeAudits { audits = it }
                                            onRefresh()
                                        }
                                    }
                                ) { Text("Undo", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", fontWeight = FontWeight.Bold) }
        }
    )
}

/**
 * Field-by-field merge: pick which person stays, then pick the value for
 * each field from either side. Attendance, QR cards and care records from
 * both people are always kept.
 */
@Composable
private fun MergeFieldChoiceDialog(
    viewModel: AppViewModel,
    first: Person,
    second: Person,
    onMerged: () -> Unit,
    onDismiss: () -> Unit
) {
    var keepFirst by remember { mutableStateOf(true) }
    val survivor = if (keepFirst) first else second
    val duplicate = if (keepFirst) second else first
    var choice by remember(survivor.uuid) { mutableStateOf(MergeModel.suggestedChoice(survivor, duplicate)) }
    val fields = MergeModel.preview(survivor, duplicate, choice)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge duplicates", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Which person should stay?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip(
                        text = first.name.take(16).ifBlank { "First" },
                        selected = keepFirst,
                        modifier = Modifier.weight(1f),
                        onClick = { keepFirst = true }
                    )
                    SelectableChip(
                        text = second.name.take(16).ifBlank { "Second" },
                        selected = !keepFirst,
                        modifier = Modifier.weight(1f),
                        onClick = { keepFirst = false }
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "The other person's attendance, QR cards and care records move into the person who stays.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                for (field in MergeField.entries) {
                    val source = choice.sourceFor(field)
                    Text(
                        field.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChip(
                            text = mergeValue(survivor, field).take(20),
                            selected = source == MergeSource.SURVIVOR,
                            modifier = Modifier.weight(1f),
                            onClick = { choice = choice.with(field, MergeSource.SURVIVOR) }
                        )
                        SelectableChip(
                            text = mergeValue(duplicate, field).take(20),
                            selected = source == MergeSource.DUPLICATE,
                            modifier = Modifier.weight(1f),
                            onClick = { choice = choice.with(field, MergeSource.DUPLICATE) }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Text(
                    "Merged result",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    fields.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    listOfNotNull(
                        fields.phone.takeIf { it.isNotBlank() },
                        fields.birthdateEpochDay?.let {
                            DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it))
                        },
                        "${fields.profile}${fields.secondaryProfile?.let { " + $it" } ?: ""}"
                    ).joinToString(" · ").ifBlank { "No phone or birthdate" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (fields.notes.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Notes: ${fields.notes.take(80)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "You can undo this merge for 7 days from Duplicate review.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                viewModel.combinePeople(survivor.uuid, duplicate.uuid, choice) { onMerged() }
            }) { Text("Merge", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
