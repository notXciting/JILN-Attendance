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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AttendanceSession
import ph.jiln.attendance.data.AttendanceSessionSummary
import ph.jiln.attendance.data.AttendanceStatus

/**
 * Row quick sheet (long-press a member): Present, Excused, Not marked and a
 * free-form note. [currentStatus] is null when the person is not marked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceRowSheet(
    personName: String,
    currentStatus: AttendanceStatus?,
    currentNote: String?,
    checkedInAt: Long?,
    methodLabel: String?,
    onSelect: (status: AttendanceStatus?, note: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var note by remember(personName) { mutableStateOf(currentNote ?: "") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                personName,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            val detail = listOfNotNull(
                checkedInAt?.let { AttendanceSession.formatCheckedInTime(it) }?.let { "Checked in $it" },
                methodLabel
            ).joinToString(" - ")
            if (detail.isNotEmpty() && currentStatus == AttendanceStatus.PRESENT) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            StatusOptionRow(
                label = "Present",
                hint = "Attended this gathering",
                selected = currentStatus == AttendanceStatus.PRESENT,
                onClick = { onSelect(AttendanceStatus.PRESENT, note.trim().ifBlank { null }) }
            )
            StatusOptionRow(
                label = "Excused",
                hint = "Told us in advance; not counted absent",
                selected = currentStatus == AttendanceStatus.EXCUSED,
                onClick = { onSelect(AttendanceStatus.EXCUSED, note.trim().ifBlank { null }) }
            )
            StatusOptionRow(
                label = "Not marked",
                hint = "Neither present nor excused",
                selected = currentStatus == null,
                onClick = { onSelect(null, null) }
            )

            Spacer(Modifier.height(8.dp))
            JilnTextField(
                value = note,
                onValueChange = { if (it.length <= 300) note = it },
                label = "Note (optional)",
                placeholder = "e.g. On holiday, will be back next week",
                singleLine = false,
                maxLines = 3
            )
            if (currentStatus != null) {
                TextButton(
                    onClick = { onSelect(currentStatus, note.trim().ifBlank { null }) },
                    modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                ) { Text("Save note") }
            }
        }
    }
}

@Composable
private fun StatusOptionRow(
    label: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = JilnTokens.Size.touchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * "Review & finish service" sheet: summarizes a gathering without locking it.
 * Present / excused / absent names, anonymous walk-in stepper, gathering
 * notes, and shortcuts to follow up and back up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceReviewSheet(
    gatheringLabel: String,
    dateLabel: String,
    summary: AttendanceSessionSummary,
    presentNames: List<String>,
    excusedNames: List<String>,
    absentNames: List<String>,
    notes: String,
    onWalkInChange: (Int) -> Unit,
    onSaveNotes: (String) -> Unit,
    onBackupNow: (() -> Unit)?,
    onOpenCare: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var notesInput by remember(gatheringLabel) { mutableStateOf(notes) }
    var walkIns by remember(gatheringLabel) { mutableStateOf(summary.walkInCount) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Review & finish",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                listOf(gatheringLabel, dateLabel).filter { it.isNotBlank() }.joinToString(" - "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            JilnCard(tonal = true, padding = 14.dp) {
                SummaryLine("Members present", "${summary.presentMembers}")
                SummaryLine("Members excused", "${summary.excusedMembers}")
                SummaryLine("Members absent", "${summary.absentMembers}")
                SummaryLine("Guests present", "${summary.presentGuests}")
                SummaryLine("First-timers present", "${summary.firstTimersPresent}")
                SummaryLine("Visitors present", "${summary.visitorsPresent}")
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Anonymous walk-ins",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Visitors and children counted at the door without a record",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        if (walkIns > 0) {
                            walkIns -= 1
                            onWalkInChange(walkIns)
                        }
                    },
                    enabled = walkIns > 0
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Fewer walk-ins")
                }
                Text(
                    "$walkIns",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = {
                        walkIns += 1
                        onWalkInChange(walkIns)
                    }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "More walk-ins")
                }
            }

            JilnTextField(
                value = notesInput,
                onValueChange = { if (it.length <= 500) notesInput = it },
                label = "Gathering notes (optional)",
                placeholder = "e.g. Guest speaker, 2 baptisms",
                singleLine = false,
                maxLines = 3
            )
            if (notesInput.trim() != notes.trim()) {
                TextButton(
                    onClick = { onSaveNotes(notesInput.trim()) },
                    modifier = Modifier.heightIn(min = JilnTokens.Size.touchTarget)
                ) { Text("Save notes") }
            }

            if (presentNames.isNotEmpty()) {
                ReviewNames("Present (${presentNames.size})", presentNames)
            }
            if (excusedNames.isNotEmpty()) {
                ReviewNames("Excused (${excusedNames.size})", excusedNames)
            }
            if (absentNames.isNotEmpty()) {
                ReviewNames("Absent (${absentNames.size})", absentNames)
            }

            if (onOpenCare != null) {
                JilnSecondaryButton(
                    text = "Create follow-up tasks",
                    onClick = onOpenCare,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (onBackupNow != null) {
                JilnPrimaryButton(
                    text = "Back up now",
                    onClick = onBackupNow,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = JilnTokens.Size.touchTarget)
            ) { Text("Done") }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.tabular(),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ReviewNames(title: String, names: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel(title)
        Text(
            names.joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
