package ph.jiln.attendance.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.report.PacketDraft
import ph.jiln.attendance.report.PacketRecipe
import ph.jiln.attendance.report.ReportPacketBuilder
import ph.jiln.attendance.report.ReportPacketPainter
import ph.jiln.attendance.report.ReportPacketSpec
import java.time.LocalDate

/**
 * Report packets (5.1): pick a recipe, optionally fill in the cover block,
 * then preview the whole packet (cover, contents, every report) before the
 * one PDF is saved to Exports/Packets. The preview screen is where the PDF is
 * exported from, the same way sheets, reports and QR cards work. Also
 * reachable from the Home nudge, which opens the preview of the recipe used
 * last.
 */
@Composable
fun PacketScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onPreview: (ReportPacketSpec) -> Unit = {}
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val today = remember { LocalDate.now() }
    val weeklyDay = settings.weeklyServiceDay

    var recipeName by rememberSaveable { mutableStateOf(settings.packetRecipe.name) }
    val recipe = remember(recipeName) {
        runCatching { PacketRecipe.valueOf(recipeName) }.getOrDefault(PacketRecipe.MONDAY_SHEPHERD)
    }
    var preparedBy by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var includeGoals by rememberSaveable { mutableStateOf(true) }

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
            onBack = onBack
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScreenScrollState("packets"))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Pick a recipe and all its reports are built together into one PDF: a cover page, a contents page with page numbers, then each report in its usual layout. Preview every page first - Export PDF in the preview saves it to Exports/Packets.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (option in PacketRecipe.entries) {
                    RecipeCard(
                        option = option,
                        selected = option == recipe,
                        onClick = { recipeName = option.name }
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

            JilnPrimaryButton(
                text = "Preview & export packet",
                icon = Icons.Filled.Visibility,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onPreview(spec) }
            )
            Text(
                "Nothing is saved until you tap Export PDF in the preview.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

/**
 * Full-screen preview of a report packet: every page the export writes
 * (cover, contents, then each report at its own size) can be swiped, tapped
 * from the page strip or picked from the all-pages grid, with shortcut chips
 * for the cover, contents and each report. The PDF is only written when
 * Export PDF is tapped here.
 */
@Composable
fun PacketPreviewScreen(
    viewModel: AppViewModel,
    spec: ReportPacketSpec,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val busy by viewModel.busy.collectAsState()

    var draft by remember(spec) { mutableStateOf<PacketDraft?>(null) }
    var savedName by remember(spec) { mutableStateOf<String?>(null) }
    var shareDraft by remember(spec) { mutableStateOf<ShareDraft?>(null) }
    LaunchedEffect(spec) {
        savedName = null
        draft = runCatching { viewModel.loadPacket(spec) }.getOrNull()
    }
    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    val painter = remember(draft, logoBitmap) { draft?.painter(logoBitmap) }
    val pageCount = painter?.pageCount() ?: 1
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val current = draft
    val hasPacket = painter != null && current != null
    val pageSizes = remember(painter) {
        if (painter == null) null else { page: Int -> painter.pageWidth(page) to painter.pageHeight(page) }
    }

    DocumentPreviewScaffold(
        title = current?.fileName ?: "Report packet",
        onBack = onBack,
        pageCount = pageCount,
        pagerState = pagerState,
        pageWidth = ReportPacketPainter.PAGE_WIDTH,
        pageHeight = ReportPacketPainter.PAGE_HEIGHT,
        pageSizes = pageSizes,
        jumpTargets = remember(current) { current?.let { PreviewNavigation.packetJumps(it.plan) } ?: emptyList() },
        showLoading = draft == null,
        caption = savedName?.let { "Saved: $it" } ?: current?.let { "File: ${it.fileName}" },
        topActions = {
            IconButton(
                onClick = {
                    viewModel.preparePacketShare(spec) { file, _, _ ->
                        if (file != null) {
                            shareDraft = ShareDraft.Document(
                                file = file,
                                mime = "application/pdf",
                                subject = file.name,
                                note = "Page 1 of the packet is shown. Share opens the phone's share menu."
                            )
                        }
                    }
                },
                enabled = hasPacket && !busy
            ) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = "Share packet PDF",
                    tint = if (hasPacket) Color.White else JilnColors.ChromeDisabled
                )
            }
        },
        footerAction = {
            Button(
                onClick = { viewModel.makePacket(spec) { fileName -> savedName = fileName } },
                enabled = !busy && hasPacket,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(JilnTokens.Radius.lg),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Text(
                    text = if (busy) "Exporting…" else "Export PDF",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    ) { page ->
        val active = painter
        if (active != null) {
            Canvas(Modifier.fillMaxSize()) {
                val scale = size.width / active.pageWidth(page)
                withTransform({ scale(scale, scale, Offset.Zero) }) {
                    active.drawPage(drawContext.canvas.nativeCanvas, page)
                }
            }
        }
    }
    shareDraft?.let { draftShown ->
        SharePreviewDialog(
            draft = draftShown,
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
