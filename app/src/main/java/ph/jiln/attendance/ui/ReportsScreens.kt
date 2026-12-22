package ph.jiln.attendance.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.PdfWriter
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportLocationLabel
import ph.jiln.attendance.report.ReportPainter
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import java.io.FileOutputStream
import java.time.YearMonth
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Reports catalog (shown inside the Export tab when "Reports" is selected)
// ---------------------------------------------------------------------------

@Composable
fun ReportsCatalog(onOpen: (ReportKind) -> Unit) {
    Text(
        "Professional reports drawn from your attendance data. Preview each report exactly as it will print, then export a PDF or CSV into your Exports folder.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    for (kind in ReportKind.entries) {
        val icon = when (kind) {
            ReportKind.MONTHLY_SUMMARY -> Icons.Filled.Assessment
            ReportKind.SUNDAY_SERVICE -> Icons.Filled.CalendarMonth
            ReportKind.ROSTER -> Icons.Filled.People
            ReportKind.TRENDS -> Icons.AutoMirrored.Filled.ShowChart
            ReportKind.FOLLOW_UP -> Icons.Filled.Search
            ReportKind.OVERALL -> Icons.Filled.Assessment
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .clickable { onOpen(kind) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(kind.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    kind.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Filled.ChevronRight, contentDescription = "Open ${kind.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Report setup (period, options, format) → preview / export
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReportSetupScreen(
    viewModel: AppViewModel,
    kind: ReportKind,
    state: ReportSetupState,
    onStateChange: (ReportSetupState) -> Unit,
    onBack: () -> Unit,
    onPreview: (ReportSpec) -> Unit
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val busy by viewModel.busy.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()

    var lastExported by remember { mutableStateOf<String?>(null) }
    var presets by remember { mutableStateOf<List<ph.jiln.attendance.data.ReportPreset>>(emptyList()) }
    var showSavePreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        presets = runCatching { viewModel.loadReportPresets() }.getOrDefault(emptyList())
    }

    val month = state.month
    val sunday = state.effectiveSunday
    val baseSpec = ReportSpec(
        kind = kind,
        month = month,
        // Follow-up is always "as of today"; the Sunday picker is only for
        // the Sunday Service report.
        sunday = if (kind == ReportKind.FOLLOW_UP) null else sunday,
        monthsBack = state.monthsBack,
        absentThreshold = state.absentThreshold,
        includeArchived = state.includeArchived,
        profileFilter = state.profileFilter,
        locationUuid = state.locationUuid ?: ph.jiln.attendance.data.SyncIds.mainChurchUuid,
        overallPeriod = state.overallPeriod,
        startDate = state.startDate,
        endDate = state.endDate,
        locationUuids = state.locationUuids,
        gatheringTypeUuids = state.gatheringTypeUuids,
        includeGuests = state.includeGuests,
        includeServing = state.includeServing,
        includeGlossary = state.includeGlossary
    )
    // Resolved from the current location list so headers/file names update
    // immediately when a location chip is tapped (repository re-resolves
    // authoritatively before building/exporting).
    val spec = baseSpec.copy(locationLabel = ReportLocationLabel.forSpec(baseSpec, locations))
    val sundays = remember(month) { DateUtils.sundaysOf(month) }

    fun update(transform: (ReportSetupState) -> ReportSetupState) {
        onStateChange(transform(state))
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = kind.title, onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                kind.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Period picking (roster/follow-up are "as of today" reports)
            if (kind == ReportKind.MONTHLY_SUMMARY || kind == ReportKind.TRENDS ||
                kind == ReportKind.SUNDAY_SERVICE
            ) {
                SettingsCard {
                    MonthSelector(
                        label = DateUtils.formatMonthYear(month),
                        onPrevious = {
                            val newMonth = month.minusMonths(1)
                            update { it.copy(month = newMonth, sunday = DateUtils.defaultSunday(newMonth)) }
                        },
                        onNext = {
                            val newMonth = month.plusMonths(1)
                            update { it.copy(month = newMonth, sunday = DateUtils.defaultSunday(newMonth)) }
                        }
                    )
                    if (kind == ReportKind.SUNDAY_SERVICE) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Sunday",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (d in sundays) {
                                val selected = d == sunday
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surface
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { update { it.copy(sunday = d) } }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        "Week ${DateUtils.weekColumn(d)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        DateUtils.formatSheetWeekShort(d),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    if (kind == ReportKind.TRENDS) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Months to include (ending ${DateUtils.formatMonthYear(month)})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in listOf(6, 12)) {
                                FilterChip(
                                    selected = state.monthsBack == option,
                                    onClick = { update { it.copy(monthsBack = option) } },
                                    label = { Text("$option months") },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (kind == ReportKind.ROSTER) {
                SettingsCard {
                    Text(
                        "Profile",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.profileFilter == null,
                            onClick = { update { it.copy(profileFilter = null) } },
                            label = { Text("All profiles") },
                            shape = RoundedCornerShape(12.dp)
                        )
                        for (profile in Profile.entries) {
                            FilterChip(
                                selected = state.profileFilter == profile,
                                onClick = { update { it.copy(profileFilter = profile) } },
                                label = { Text("${profile.code} — ${profile.title}") },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include archived members", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "Archived members keep their history but are hidden by default.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.includeArchived,
                            onCheckedChange = { checked -> update { it.copy(includeArchived = checked) } },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            if (kind == ReportKind.FOLLOW_UP) {
                SettingsCard {
                    Text(
                        "Flag members absent for at least",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in listOf(2, 3, 4, 5)) {
                            FilterChip(
                                selected = state.absentThreshold == option,
                                onClick = { update { it.copy(absentThreshold = option) } },
                                label = { Text("$option Sundays in a row") },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Only Sundays with attendance recorded count — a Sunday nobody marked is skipped, not counted as an absence.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (kind == ReportKind.OVERALL) {
                SettingsCard {
                    Text("Period", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in ph.jiln.attendance.report.OverallPeriod.entries) {
                            FilterChip(
                                selected = state.overallPeriod == option,
                                onClick = { update { it.copy(overallPeriod = option) } },
                                label = { Text(option.label) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    if (state.overallPeriod != ph.jiln.attendance.report.OverallPeriod.CUSTOM) {
                        Spacer(Modifier.height(10.dp))
                        MonthSelector(
                            label = DateUtils.formatMonthYear(month),
                            onPrevious = {
                                val newMonth = month.minusMonths(1)
                                update { it.copy(month = newMonth, sunday = DateUtils.defaultSunday(newMonth)) }
                            },
                            onNext = {
                                val newMonth = month.plusMonths(1)
                                update { it.copy(month = newMonth, sunday = DateUtils.defaultSunday(newMonth)) }
                            }
                        )
                    } else {
                        Spacer(Modifier.height(10.dp))
                        val start = state.startDate ?: month.atDay(1)
                        val end = state.endDate ?: month.atEndOfMonth()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showStartPicker = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("From ${DateUtils.formatShort(start)}") }
                            OutlinedButton(
                                onClick = { showEndPicker = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("To ${DateUtils.formatShort(end)}") }
                        }
                    }
                }
                SettingsCard {
                    Text("Locations", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    HorizontalChipRow {
                        FilterChip(
                            selected = state.locationUuids == null || state.locationUuids.isEmpty(),
                            onClick = { update { it.copy(locationUuids = null) } },
                            label = { Text("All locations") },
                            shape = RoundedCornerShape(12.dp)
                        )
                        for (loc in locations) {
                            val selected = state.locationUuids?.contains(loc.uuid) == true
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val current = state.locationUuids ?: emptySet()
                                    val next = if (selected) current - loc.uuid else current + loc.uuid
                                    update { it.copy(locationUuids = next.takeIf { s -> s.isNotEmpty() && s.size < locations.size }) }
                                },
                                label = { Text(loc.name) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Gathering types", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.gatheringTypeUuids == null || state.gatheringTypeUuids.isEmpty(),
                            onClick = { update { it.copy(gatheringTypeUuids = null) } },
                            label = { Text("All types") },
                            shape = RoundedCornerShape(12.dp)
                        )
                        for (type in gatheringTypes) {
                            val selected = state.gatheringTypeUuids?.contains(type.uuid) == true
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val current = state.gatheringTypeUuids ?: emptySet()
                                    val next = if (selected) current - type.uuid else current + type.uuid
                                    update { it.copy(gatheringTypeUuids = next.takeIf { s -> s.isNotEmpty() && s.size < gatheringTypes.size }) }
                                },
                                label = { Text(type.name) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include guests", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Count guest-status people in totals.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.includeGuests,
                            onCheckedChange = { checked -> update { it.copy(includeGuests = checked) } },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include serving team", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Count Serving marks in totals (excluded by default).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.includeServing,
                            onCheckedChange = { checked -> update { it.copy(includeServing = checked) } },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            } else if (kind != ReportKind.ROSTER) {
                SettingsCard {
                    Text("Location", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    HorizontalChipRow {
                        for (loc in locations) {
                            val current = state.locationUuid ?: ph.jiln.attendance.data.SyncIds.mainChurchUuid
                            FilterChip(
                                selected = current == loc.uuid,
                                onClick = { update { it.copy(locationUuid = loc.uuid) } },
                                label = { Text(loc.name) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }
            } else if (kind == ReportKind.ROSTER) {
                SettingsCard {
                    Text("Home location", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    HorizontalChipRow {
                        for (loc in locations) {
                            val current = state.locationUuid ?: ph.jiln.attendance.data.SyncIds.mainChurchUuid
                            FilterChip(
                                selected = current == loc.uuid,
                                onClick = { update { it.copy(locationUuid = loc.uuid) } },
                                label = { Text(loc.name) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }
            }

            // Savable report presets
            SettingsCard {
                Text("Report presets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                if (presets.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (preset in presets) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onStateChange(ph.jiln.attendance.data.ReportPresetCodec.decode(preset.specJson))
                                    },
                                    label = { Text(preset.name) },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                TextButton(onClick = {
                                    viewModel.deleteReportPreset(preset.uuid) {
                                        presets = presets.filter { it.uuid != preset.uuid }
                                    }
                                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                } else {
                    Text("Save your period and filters as a named preset to reuse later.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { presetName = ""; showSavePreset = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Save current setup as preset", fontWeight = FontWeight.Bold) }
            }

            // Format
            SettingsCard {
                Text(
                    "Export format",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in ReportFormat.entries) {
                        FilterChip(
                            selected = state.format == option,
                            onClick = { update { it.copy(format = option) } },
                            label = { Text(option.label) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (state.format == ReportFormat.PDF) {
                        "PDF prints exactly like the preview (portrait A4, charts included)."
                    } else {
                        "CSV contains the report's main table for Excel or Google Sheets."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "File name: ${spec.fileName(state.format)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.format == ReportFormat.PDF) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include explanations in PDF", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "Adds a “What the numbers mean” page explaining every total and column.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.includeGlossary,
                            onCheckedChange = { checked -> update { it.copy(includeGlossary = checked) } },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            if (!settings.hasFolder) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.FolderOpen, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Choose an export folder in Settings first — reports are saved in its Exports subfolder.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            OutlinedButton(
                onClick = { onPreview(spec) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text("Preview report", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    viewModel.exportReport(spec, state.format) { fileName -> lastExported = fileName }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Preparing…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.Description, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Export ${state.format.label}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (lastExported != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Description, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Report exported successfully", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(lastExported!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Find it in the Exports subfolder${settings.folderName?.let { " of $it" } ?: " you selected"}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showSavePreset) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSavePreset = false },
            title = { Text("Save report preset", color = MaterialTheme.colorScheme.primary) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = presetName.trim()
                    if (name.isNotEmpty()) {
                        viewModel.saveReportPreset(name, state) {
                            showSavePreset = false
                            scope.launch {
                                presets = runCatching { viewModel.loadReportPresets() }.getOrDefault(emptyList())
                            }
                        }
                    }
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showSavePreset = false }) { Text("Cancel") }
            }
        )
    }

    if (showStartPicker) {
        val initial = (state.startDate ?: month.atDay(1))
            .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initial)
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val d = java.time.Instant.ofEpochMilli(millis)
                            .atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        update { it.copy(startDate = d) }
                    }
                    showStartPicker = false
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showStartPicker = false }) { Text("Cancel") } }
        ) { androidx.compose.material3.DatePicker(state = pickerState) }
    }

    if (showEndPicker) {
        val initial = (state.endDate ?: month.atEndOfMonth())
            .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initial)
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val d = java.time.Instant.ofEpochMilli(millis)
                            .atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        update { it.copy(endDate = d) }
                    }
                    showEndPicker = false
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showEndPicker = false }) { Text("Cancel") } }
        ) { androidx.compose.material3.DatePicker(state = pickerState) }
    }
}

// ---------------------------------------------------------------------------
// Report preview (portrait A4, pinch zoom, page swipe) + share / print / export
// ---------------------------------------------------------------------------

@Composable
fun ReportPreviewScreen(
    viewModel: AppViewModel,
    spec: ReportSpec,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by viewModel.busy.collectAsState()

    var document by remember(spec) { mutableStateOf<ReportDocument?>(null) }
    LaunchedEffect(spec) {
        document = viewModel.loadReport(spec)
    }
    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    val painter = remember(document, logoBitmap) {
        document?.let { ReportPainter(it, logoBitmap) }
    }
    val pageCount = painter?.pageCount() ?: 1
    val pagerState = rememberPagerState(pageCount = { pageCount })

    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(Size.Zero) }
    var showGlossary by remember { mutableStateOf(false) }

    fun applyZoom(targetZoom: Float, focal: Offset, viewport: Size) {
        val (newZoom, newPan) = PreviewZoomMath.zoomAround(
            zoom, panOffset, targetZoom, focal, viewport,
            ReportPainter.PAGE_WIDTH, ReportPainter.PAGE_HEIGHT
        )
        zoom = newZoom
        panOffset = newPan
    }

    fun resetZoom() {
        zoom = 1f
        panOffset = Offset.Zero
    }

    LaunchedEffect(pagerState.currentPage) { resetZoom() }

    val currentDocument = document

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF22304D))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF22304D))
                .zIndex(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                spec.fileName(ReportFormat.PDF),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(
                onClick = {
                    if (currentDocument != null) {
                        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                        manager?.print(
                            spec.fileName(ReportFormat.PDF),
                            ReportPrintAdapter(currentDocument, logoBitmap),
                            PrintAttributes.Builder()
                                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                .build()
                        )
                    }
                },
                enabled = currentDocument != null
            ) {
                Icon(
                    Icons.Filled.Print, contentDescription = "Print report",
                    tint = if (currentDocument != null) Color.White else Color.Gray
                )
            }
            IconButton(
                onClick = {
                    viewModel.prepareReportShare(spec, ReportFormat.PDF) { file, error ->
                        if (file != null) {
                            runCatching {
                                val uri = FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", file
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = ReportFormat.PDF.mimeType
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, spec.fileName(ReportFormat.PDF))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(intent, "Share report")
                                )
                            }
                        } else if (error != null) {
                            // Snackbars live in AppRoot; surface via chooser-less toast path is
                            // skipped — the busy state already ended.
                        }
                    }
                },
                enabled = currentDocument != null && !busy
            ) {
                Icon(
                    Icons.Filled.Share, contentDescription = "Share report",
                    tint = if (currentDocument != null) Color.White else Color.Gray
                )
            }
            IconButton(
                onClick = {
                    val centre = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                    applyZoom(zoom / 1.3f, centre, viewportSize)
                },
                enabled = zoom > 1.01f
            ) {
                Icon(
                    Icons.Filled.Remove, contentDescription = "Zoom out",
                    tint = if (zoom > 1.01f) Color.White else Color.Gray
                )
            }
            TextButton(onClick = { resetZoom() }) {
                Text(
                    "${(zoom * 100).roundToInt()}%",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            IconButton(
                onClick = {
                    val centre = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                    applyZoom(zoom * 1.3f, centre, viewportSize)
                },
                enabled = zoom < PreviewZoomMath.MAX_ZOOM - 0.01f
            ) {
                Icon(
                    Icons.Filled.Add, contentDescription = "Zoom in",
                    tint = if (zoom < PreviewZoomMath.MAX_ZOOM - 0.01f) Color.White else Color.Gray
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { viewportSize = Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(pass = PointerEventPass.Initial)
                        var event = awaitPointerEvent(PointerEventPass.Initial)
                        while (event.changes.any { it.pressed }) {
                            val viewport = Size(size.width.toFloat(), size.height.toFloat())
                            val pressedCount = event.changes.count { it.pressed }
                            val pageW = ReportPainter.PAGE_WIDTH
                            val pageH = ReportPainter.PAGE_HEIGHT
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange.isFinite() && (zoomChange != 1f || panChange != Offset.Zero)) {
                                    val centroid = event.calculateCentroid()
                                    val (newZoom, zoomPan) = PreviewZoomMath.zoomAround(
                                        zoom, panOffset, zoom * zoomChange, centroid, viewport, pageW, pageH
                                    )
                                    zoom = newZoom
                                    panOffset = PreviewZoomMath.panBy(zoomPan, zoom, panChange, viewport, pageW, pageH)
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    val newPan = PreviewZoomMath.panBy(panOffset, zoom, panChange, viewport, pageW, pageH)
                                    if (newPan != panOffset) {
                                        panOffset = newPan
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                            event = awaitPointerEvent(PointerEventPass.Initial)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { tapOffset ->
                            val viewport = Size(size.width.toFloat(), size.height.toFloat())
                            if (zoom > 1.01f) {
                                resetZoom()
                            } else {
                                applyZoom(PreviewZoomMath.DOUBLE_TAP_ZOOM, tapOffset, viewport)
                            }
                        }
                    )
                }
        ) {
            if (painter == null || currentDocument == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = zoom <= 1.01f
                ) { page ->
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val fit = minOf(maxWidth.value / ReportPainter.PAGE_WIDTH, maxHeight.value / ReportPainter.PAGE_HEIGHT)
                        val wDp = (ReportPainter.PAGE_WIDTH * fit).dp
                        val hDp = (ReportPainter.PAGE_HEIGHT * fit).dp
                        Box(
                            Modifier
                                .size(wDp, hDp)
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                                .background(Color.White, RoundedCornerShape(6.dp))
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val scale = size.width / ReportPainter.PAGE_WIDTH
                                withTransform({ scale(scale, scale, Offset.Zero) }) {
                                    painter.drawPage(drawContext.canvas.nativeCanvas, page)
                                }
                            }
                        }
                    }
                }
            }
            if (currentDocument != null && currentDocument.glossary.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { showGlossary = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .zIndex(2f),
                    shape = CircleShape,
                    containerColor = Color(0xFFC9A227),
                    contentColor = Color.White
                ) {
                    Icon(Icons.AutoMirrored.Filled.Help, contentDescription = "What the numbers mean")
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF22304D))
                .zIndex(1f)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Page ${pagerState.currentPage + 1} of $pageCount · " +
                    if (zoom > 1.01f) "Drag to pan · Double-tap to fit" else "Swipe to change page · Pinch to zoom",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB8C4D6),
                maxLines = 2
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                        }
                    },
                    enabled = pagerState.currentPage > 0
                ) {
                    Icon(
                        Icons.Filled.ChevronLeft, contentDescription = "Previous page",
                        tint = if (pagerState.currentPage > 0) Color.White else Color.Gray
                    )
                }
                Button(
                    onClick = { viewModel.exportReport(spec, ReportFormat.PDF) },
                    enabled = !busy && currentDocument != null,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFC9A227), contentColor = Color.White
                    )
                ) {
                    Text(
                        if (busy) "Exporting…" else "Export PDF",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(pagesLast(pageCount)))
                        }
                    },
                    enabled = pagerState.currentPage < pageCount - 1
                ) {
                    Icon(
                        Icons.Filled.ChevronRight, contentDescription = "Next page",
                        tint = if (pagerState.currentPage < pageCount - 1) Color.White else Color.Gray
                    )
                }
            }
        }
    }

    if (showGlossary && currentDocument != null) {
        val doc = currentDocument
        Dialog(
            onDismissRequest = { showGlossary = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .width(GlossaryDialogSizing.widthDp(maxWidth.value).dp)
                        .heightIn(max = GlossaryDialogSizing.maxHeightDp(maxHeight.value).dp),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(modifier = Modifier.heightIn(max = GlossaryDialogSizing.maxHeightDp(maxHeight.value).dp)) {
                        Text(
                            "What the numbers mean",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (entry in doc.glossary) {
                                Column {
                                    Text(entry.term, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        entry.meaning,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (doc.footnotes.isNotEmpty()) {
                                Text(
                                    "Notes",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                for (footnote in doc.footnotes) {
                                    Text(
                                        "•  $footnote",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                if (doc.includeGlossary) {
                                    "These explanations are included at the end of the PDF."
                                } else {
                                    "Tip: turn on “Include explanations in PDF” in the report setup to print these explanations with the report."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { showGlossary = false }) { Text("Close") }
                        }
                    }
                }
            }
        }
    }
}

private fun pagesLast(pageCount: Int): Int = (pageCount - 1).coerceAtLeast(0)

/** Print adapter: renders the same PDF bytes the export writes. */
private class ReportPrintAdapter(
    private val document: ReportDocument,
    private val logo: android.graphics.Bitmap?
) : PrintDocumentAdapter() {

    private var pdfBytes: ByteArray? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        val painter = ReportPainter(document, logo)
        val info = PrintDocumentInfo.Builder(document.title)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(painter.pageCount())
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val bytes = pdfBytes ?: PdfWriter.write(document, logo).also { pdfBytes = it }
        try {
            FileOutputStream(destination!!.fileDescriptor).use { out -> out.write(bytes) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}
