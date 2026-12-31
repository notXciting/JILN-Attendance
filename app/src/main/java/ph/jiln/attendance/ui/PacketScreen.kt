package ph.jiln.attendance.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.report.PacketRecipe
import ph.jiln.attendance.report.ReportPacketBuilder
import ph.jiln.attendance.report.ReportPacketSpec
import java.io.File
import java.time.LocalDate

/**
 * Report packets (5.1): pick a recipe, optionally fill in the cover block,
 * and make one paginated PDF (cover, contents, then every report laid out as
 * usual) saved to Exports/Packets. Also reachable from the Home nudge, which
 * offers a one-tap "Make packet" of the recipe used last.
 */
@Composable
fun PacketScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val busy by viewModel.busy.collectAsState()
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val weeklyDay = settings.weeklyServiceDay

    var recipeName by rememberSaveable { mutableStateOf(settings.packetRecipe.name) }
    val recipe = remember(recipeName) {
        runCatching { PacketRecipe.valueOf(recipeName) }.getOrDefault(PacketRecipe.MONDAY_SHEPHERD)
    }
    var preparedBy by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var includeGoals by rememberSaveable { mutableStateOf(true) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var shareDraft by remember { mutableStateOf<ShareDraft?>(null) }

    val spec = ReportPacketSpec(
        recipe = recipe,
        today = today,
        weeklyServiceDay = weeklyDay,
        notes = notes,
        preparedBy = preparedBy,
        includeGoalProgress = includeGoals
    )
    val sections = remember(spec) { ReportPacketBuilder.sectionTitles(spec) }
    val periodLine = remember(spec) {
        ReportPacketBuilder.coverSubtitle(spec, null).removeSuffix(" · Location: Location")
    }
    val goalsSet = settings.goals.isSet

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Report packets",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = {
                        viewModel.preparePacketShare(spec) { file, _, error ->
                            if (file != null) shareDraft = ShareDraft.Document(
                                file = file,
                                mime = "application/pdf",
                                subject = file.name,
                                note = "Page 1 of the packet is shown. Share opens the phone's share menu."
                            )
                            else if (error != null) {
                                runCatching { Toast.makeText(context, error, Toast.LENGTH_SHORT).show() }
                            }
                        }
                    },
                    enabled = !busy
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "Share packet PDF")
                }
            }
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScreenScrollState("packets"))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Pick a recipe and all its reports are built together into one PDF: a cover page, a contents page with page numbers, then each report in its usual layout. Saved to Exports/Packets.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (option in PacketRecipe.entries) {
                    RecipeCard(
                        option = option,
                        selected = option == recipe,
                        onClick = {
                            recipeName = option.name
                            savedName = null
                        }
                    )
                }
            }

            JilnCard {
                Text(
                    "Inside this packet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    periodLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                sections.forEachIndexed { index, title ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Text(
                            "${index + 1}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(24.dp)
                        )
                        Text(
                            title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "A contents page with page numbers is added after the cover.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            JilnCard {
                Text(
                    "Cover options",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                JilnTextField(
                    value = preparedBy,
                    onValueChange = { preparedBy = it.take(60) },
                    label = "Prepared by (optional)",
                    placeholder = "e.g. Bro. Juan, Care Team"
                )
                Spacer(Modifier.height(10.dp))
                JilnTextField(
                    value = notes,
                    onValueChange = { notes = it.take(1500) },
                    label = "Notes (optional)",
                    placeholder = "A short note for the reader",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 6
                )
                Spacer(Modifier.height(10.dp))
                if (goalsSet) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Show attendance goals on the cover",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Your weekly, monthly and rate goals from Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = includeGoals, onCheckedChange = { includeGoals = it })
                    }
                } else {
                    Text(
                        "Attendance goals are not set yet. Add them in Settings → Attendance goals to show goal progress on the cover.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val saved = savedName
            if (saved != null) {
                JilnCard {
                    Text(
                        "Packet saved",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        saved,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "In the folder's Exports/Packets subfolder. Use Share to send or print it from another app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                JilnPrimaryButton(
                    text = if (busy) "Making…" else "Make packet",
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        viewModel.makePacket(spec) { fileName -> savedName = fileName }
                    }
                )
                JilnSecondaryButton(
                    text = "Share PDF",
                    icon = Icons.Filled.Share,
                    enabled = !busy,
                    onClick = {
                        viewModel.preparePacketShare(spec) { file, _, error ->
                            if (file != null) shareDraft = ShareDraft.Document(
                                file = file,
                                mime = "application/pdf",
                                subject = file.name,
                                note = "Page 1 of the packet is shown. Share opens the phone's share menu."
                            )
                            else if (error != null) {
                                runCatching { Toast.makeText(context, error, Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                )
            }
        }
    }

    shareDraft?.let { draft ->
        SharePreviewDialog(
            draft = draft,
            title = "Share packet preview",
            chooserTitle = "Share packet",
            onDismiss = { shareDraft = null }
        )
    }
}

@Composable
private fun RecipeCard(
    option: PacketRecipe,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(JilnTokens.Radius.card)
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.surface
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    option.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    option.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
