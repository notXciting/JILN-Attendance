package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.content.Intent
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.EngagementSegment
import ph.jiln.attendance.data.GoalProgress
import ph.jiln.attendance.data.Insights
import ph.jiln.attendance.data.MonthPoint
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.GlossaryEntry
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Insights / Pulse (5.1): deterministic, local, explainable numbers with a
 * short plain-language sentence per card and a "How this is calculated"
 * glossary. Nothing here is AI or cloud — [ph.jiln.attendance.data.InsightsEngine]
 * computes everything from people, gatherings and attendance.
 */
@Composable
fun InsightsScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onOpenMember: (String) -> Unit,
    onOpenCare: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val people by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val tasks by viewModel.followUpTasks.collectAsState()
    val logs by viewModel.contactLogs.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()

    var insights by remember { mutableStateOf<Insights?>(null) }
    var showGlossary by remember { mutableStateOf(false) }
    var showCardDialog by remember { mutableStateOf(false) }
    var showShareChooser by remember { mutableStateOf(false) }
    var shareTextPreview by remember { mutableStateOf<String?>(null) }
    var openSegment by remember { mutableStateOf<EngagementSegment?>(null) }
    var showCsvPreview by remember { mutableStateOf(false) }

    LaunchedEffect(
        people, attendance, gatherings, tasks, logs,
        settings.weeklyServiceDay, settings.careAbsentThreshold,
        settings.weeklyAttendanceGoal, settings.monthlyAttendanceGoal, settings.rateTargetPercent
    ) {
        insights = runCatching { viewModel.loadInsights() }.getOrNull()
    }

    val nameByUuid = remember(people) { people.associate { it.uuid to it.name } }
    val data = insights

    // Always preview the text before the share sheet opens.
    fun shareSummary(current: Insights) {
        shareTextPreview = ph.jiln.attendance.data.InsightsEngine.shareText(current)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Pulse",
            onBack = onBack,
            actions = {
                IconButton(onClick = { if (data != null) showShareChooser = true }, enabled = data != null) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
                IconButton(onClick = { showGlossary = true }) {
                    Icon(Icons.AutoMirrored.Filled.Help, contentDescription = "How this is calculated")
                }
            }
        )
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScreenScrollState("insights"))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HeadlineCard(data)
                GoalsCard(data, onOpenSettings)
                TrendCard(data)
                SegmentsCard(data, onOpenSegment = { openSegment = it })
                CohortsCard(data)
                ProfileMixCard(data)
                CarePulseCard(data, onOpenCare)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JilnSecondaryButton(
                        text = "Share summary",
                        icon = Icons.Filled.Share,
                        onClick = { shareSummary(data) },
                        modifier = Modifier.weight(1f)
                    )
                    JilnSecondaryButton(
                        text = "Export CSV",
                        icon = Icons.Filled.FileDownload,
                        onClick = { showCsvPreview = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                JilnSecondaryButton(
                    text = "Share card (PNG)",
                    icon = Icons.Filled.Image,
                    onClick = { showCardDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { showGlossary = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("How this is calculated", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (showCsvPreview && data != null) {
        val csvText = remember(data) { ph.jiln.attendance.data.InsightsEngine.csv(data) }
        InsightsCsvPreviewDialog(
            csv = csvText,
            onDismiss = { showCsvPreview = false },
            onConfirm = {
                showCsvPreview = false
                viewModel.exportInsightsCsv()
            }
        )
    }
    if (showGlossary && data != null) {
        InsightsGlossaryDialog(data.glossary, onDismiss = { showGlossary = false })
    }
    val pendingSummary = shareTextPreview
    if (pendingSummary != null && data != null) {
        SharePreviewDialog(
            draft = ShareDraft.Text(
                subject = "Pulse — ${data.today}",
                body = pendingSummary
            ),
            title = "Share summary text",
            chooserTitle = "Share Pulse summary",
            onDismiss = { shareTextPreview = null }
        )
    }
    if (showCardDialog && data != null) {
        ShareCardPreviewDialog(
            initialAllowNames = settings.shareCardAllowNames,
            onDismiss = { showCardDialog = false },
            buildCard = { allow, callback -> viewModel.prepareInsightsCardShare(allow, callback) },
            onAllowNamesChange = { allow -> viewModel.setShareCardAllowNames(allow) },
            chooserTitle = "Share Pulse card"
        )
    }
    if (showShareChooser && data != null) {
        AlertDialog(
            onDismissRequest = { showShareChooser = false },
            title = { Text("Share Pulse") },
            text = {
                Column {
                    Text(
                        "Both show a preview before anything is shared: a short text summary for a chat, or a picture card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showShareChooser = false
                                shareSummary(data)
                            }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Summary text", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Preview the text first. Numbers only — no names or phone numbers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showShareChooser = false
                                showCardDialog = true
                            }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Picture card (PNG)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Preview the image first; you can turn names on or off.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showShareChooser = false }) { Text("Cancel") }
            }
        )
    }
    val segment = openSegment
    if (segment != null && data != null) {
        val summary = data.segments.firstOrNull { it.segment == segment }
        val names = summary?.memberUuids.orEmpty().mapNotNull { nameByUuid[it] }.sorted()
        AlertDialog(
            onDismissRequest = { openSegment = null },
            title = { Text(segment.label, color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(summary?.description ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (names.isEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Nobody is in this group right now.", style = MaterialTheme.typography.bodyMedium)
                    }
                    for (uuid in summary?.memberUuids.orEmpty()) {
                        val name = nameByUuid[uuid] ?: continue
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    openSegment = null
                                    onOpenMember(uuid)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { openSegment = null }) { Text("Done", fontWeight = FontWeight.Bold) } }
        )
    }
}

/**
 * Preview for the Pulse CSV export. The exact CSV text is shown before the
 * file is written, and it says plainly that the CSV holds aggregate numbers
 * only - no names, phones or per-person attendance.
 */
@Composable
private fun InsightsCsvPreviewDialog(
    csv: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export CSV preview", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The CSV holds aggregate numbers only - no names, phone numbers or individual attendance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    Text(
                        text = csv,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                    )
                }
                Text(
                    "This is the CSV the export will save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Export CSV", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun oneDecimal(value: Double): String =
    if (kotlin.math.abs(value - kotlin.math.round(value)) < 0.05) kotlin.math.round(value).toInt().toString()
    else "%.1f".format(Locale.US, value)

@Composable
private fun HeadlineCard(data: Insights) {
    val extras = LocalJilnExtras.current
    JilnCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Filled.Insights)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Pulse", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    data.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (data.hasData) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    value = data.trend8.avgPresent?.let { oneDecimal(it) } ?: "—",
                    label = "Avg per service (last ${data.trend8.points.size})",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = data.trend8.avgRatePercent?.let { "${kotlin.math.round(it).toInt()}%" } ?: "—",
                    label = "Avg rate",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            val delta = data.trend8.deltaPresent
            if (delta != null) {
                DeltaPill(
                    delta = kotlin.math.round(delta).toInt(),
                    suffix = "vs the previous ${data.trend8.previousCount} services"
                )
            }
            Spacer(Modifier.height(10.dp))
            val trendColor = if ((data.trend8.deltaPresent ?: 0.0) >= 0) extras.success else extras.warning
            Sparkline(
                values = data.trend8.points.map { it.present.toFloat() },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                color = trendColor
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(data.activeMembers.toString(), "Active members", Modifier.weight(1f))
            StatTile(data.activeGuests.toString(), "Guests", Modifier.weight(1f))
            StatTile(data.newMembersLast30.toString(), "New (30 days)", Modifier.weight(1f))
        }
    }
}

@Composable
private fun GoalsCard(data: Insights, onOpenSettings: () -> Unit) {
    if (data.goals.isEmpty()) {
        JilnCard(onClick = onOpenSettings) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Attendance goals", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Set a weekly, monthly or rate goal in Settings to track progress here and on Home.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = "Open Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    JilnCard {
        Text("Goals", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        for (goal in data.goals) GoalRow(goal)
    }
}

@Composable
private fun GoalRow(goal: GoalProgress) {
    val extras = LocalJilnExtras.current
    val color = if (goal.achieved) extras.success else MaterialTheme.colorScheme.primary
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                goal.label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${goal.current} / ${goal.target}",
                style = MaterialTheme.typography.titleSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (goal.percentOfTarget / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(JilnTokens.PillPercent)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            drawStopIndicator = {}
        )
        Spacer(Modifier.height(4.dp))
        Text(goal.sentence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrendCard(data: Insights) {
    JilnCard {
        Text("Last 12 months", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "Average members present per recorded service, month by month.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        MonthBars(data.months)
        Spacer(Modifier.height(12.dp))
        val best = data.bestMonth
        val lowest = data.lowestMonth
        if (best != null && lowest != null) {
            val fmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
            Text(
                "Best month: ${fmt.format(best.month)} (${oneDecimal(best.avgPresent ?: 0.0)} per service) · " +
                    "Lowest month: ${fmt.format(lowest.month)} (${oneDecimal(lowest.avgPresent ?: 0.0)} per service)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        val t12 = data.trend12
        Text(
            "Last 12 services: ${t12.avgPresent?.let { "${oneDecimal(it)} per service" } ?: "no data yet"}" +
                (t12.avgRatePercent?.let { " · ${kotlin.math.round(it).toInt()}% rate" } ?: "") +
                (t12.deltaPresent?.let { " (${if (it >= 0) "up" else "down"} ${oneDecimal(kotlin.math.abs(it))} vs the previous ${t12.previousCount})" } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MonthBars(months: List<MonthPoint>) {
    val maxAvg = months.mapNotNull { it.avgPresent }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    val fmt = remember { DateTimeFormatter.ofPattern("MMM", Locale.US) }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().height(84.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (m in months) {
                val avg = m.avgPresent
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (avg != null && m.services > 0) {
                        Text(
                            oneDecimal(avg),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (avg != null && m.services > 0) ((avg / maxAvg) * 56.0).coerceAtLeast(4.0).dp else 3.dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (avg != null && m.services > 0) barColor else emptyColor)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (m in months) {
                Text(
                    fmt.format(m.month),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SegmentsCard(data: Insights, onOpenSegment: (EngagementSegment) -> Unit) {
    JilnCard {
        Text("Engagement", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "Active members over the last ${ph.jiln.attendance.data.InsightsEngine.SEGMENT_WINDOW} recorded services. Tap a group to see who is in it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        for (seg in data.segments) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenSegment(seg.segment) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(seg.segment.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(seg.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    seg.count.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Icon(Icons.Filled.ChevronRight, contentDescription = "See members", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CohortsCard(data: Insights) {
    val fmt = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.US) }
    val withVisits = data.cohorts.filter { it.firstVisits > 0 }
    JilnCard {
        Text("Newcomer cohorts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "People grouped by the month of their first recorded visit — did they come back?",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        if (withVisits.isEmpty()) {
            Text(
                "No first visits in the last 6 months yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@JilnCard
        }
        CohortHeader()
        for (c in data.cohorts) {
            if (c.firstVisits == 0) continue
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmt.format(c.month), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1.3f), maxLines = 1)
                CohortCell("${c.firstVisits}", Modifier.weight(1f))
                CohortCell("${c.returnedWithin30}", Modifier.weight(1f))
                CohortCell("${c.twoPlusVisits}", Modifier.weight(1f))
                CohortCell("${c.becameMember}", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Returned = came back within 30 days of the first visit. Members now = not a guest any more.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CohortHeader() {
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
        Text("Month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1.3f))
        CohortCell("First", Modifier.weight(1f), header = true)
        CohortCell("Back ≤30d", Modifier.weight(1f), header = true)
        CohortCell("2+ visits", Modifier.weight(1f), header = true)
        CohortCell("Members", Modifier.weight(1f), header = true)
    }
}

@Composable
private fun CohortCell(text: String, modifier: Modifier = Modifier, header: Boolean = false) {
    Text(
        text,
        style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
        color = if (header) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun ProfileMixCard(data: Insights) {
    JilnCard {
        Text("Profile mix", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "${data.activeMembers} active members by profile.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        if (data.profileMix.isEmpty()) {
            Text("No active members yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@JilnCard
        }
        val maxCount = data.profileMix.maxOf { it.count }.coerceAtLeast(1)
        for (slice in data.profileMix) {
            val profile = Profile.entries.firstOrNull { it.code == slice.code }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (profile != null) {
                    ProfileBadge(profile)
                } else {
                    Text(slice.title, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(JilnTokens.PillPercent))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(slice.count.toFloat() / maxCount)
                            .height(10.dp)
                            .clip(RoundedCornerShape(JilnTokens.PillPercent))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text("${slice.count}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CarePulseCard(data: Insights, onOpenCare: () -> Unit) {
    JilnCard(onClick = onOpenCare) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Care pulse", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ChevronRight, contentDescription = "Open Care Queue", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(data.carePulse.openTasks.toString(), "Open tasks", Modifier.weight(1f))
            StatTile(data.carePulse.contactedThisWeek.toString(), "Contacted (7 days)", Modifier.weight(1f))
            StatTile(data.carePulse.firstTimersAwaitingWelcome.toString(), "Awaiting welcome", Modifier.weight(1f))
        }
    }
}

@Composable
private fun InsightsGlossaryDialog(entries: List<GlossaryEntry>, onDismiss: () -> Unit) {
    val document = ReportDocument(
        kind = ReportKind.OVERALL,
        title = "Pulse",
        subtitle = "",
        generatedAtMillis = 0L,
        sections = listOf(KpiSection(emptyList())),
        glossary = entries
    )
    ReportGlossaryDialog(document = document, onDismiss = onDismiss)
}
