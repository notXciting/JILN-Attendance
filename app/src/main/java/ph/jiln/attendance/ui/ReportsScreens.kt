package ph.jiln.attendance.ui

import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.text.style.TextAlign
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
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.OverallReportBuilder
import ph.jiln.attendance.report.PdfWriter
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportLocationLabel
import ph.jiln.attendance.report.ReportPainter
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.reportKindDescription
import ph.jiln.attendance.report.reportKindTitle
import ph.jiln.attendance.report.PublicCopy
import ph.jiln.attendance.report.ReportAudience
import ph.jiln.attendance.report.reportSetupIssue
import ph.jiln.attendance.report.reportSetupSummary
import java.io.FileOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Reports catalog (shown inside the Export tab when "Reports" is selected)
// ---------------------------------------------------------------------------

@Composable
fun ReportsCatalog(
    onOpen: (ReportKind) -> Unit,
    weeklyDay: DayOfWeek = DayOfWeek.SUNDAY,
    onOpenPulse: (() -> Unit)? = null,
    onOpenPackets: (() -> Unit)? = null
) {
    if (onOpenPackets != null) {
        JilnCard(onClick = onOpenPackets, padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Filled.Description, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Report packets", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Several reports in one PDF with a cover and contents: Monday Shepherd, Monthly Board or Quarterly Review.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = "Open report packets", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (onOpenPulse != null) {
        JilnCard(onClick = onOpenPulse, padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(reportKindIcon(ReportKind.OVERALL), size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pulse", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Attendance insights: trends, engagement groups, newcomer cohorts and care pulse.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = "Open Pulse", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    // Two groups, in display order: attendance numbers first, then people lists.
    val groups = listOf(
        "Attendance" to listOf(
            ReportKind.MONTHLY_SUMMARY,
            ReportKind.SUNDAY_SERVICE,
            ReportKind.TRENDS,
            ReportKind.OVERALL,
            ReportKind.GATHERING_SUMMARY,
            ReportKind.ANNUAL_YEARBOOK
        ),
        "People" to listOf(
            ReportKind.ROSTER,
            ReportKind.FOLLOW_UP,
            ReportKind.FIRST_TIMER_RETENTION,
            ReportKind.MEMBER_ATTENDANCE_SUMMARY,
            ReportKind.BIRTHDAY_CALENDAR
        ),
        "Care & data" to listOf(ReportKind.CARE_STATUS, ReportKind.DATA_QUALITY)
    )
    for ((label, kinds) in groups) {
        SectionLabel(label, Modifier.padding(start = 4.dp, top = 6.dp))
        for (kind in kinds) {
            JilnCard(onClick = { onOpen(kind) }, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(reportKindIcon(kind), size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(reportKindTitle(kind, weeklyDay), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            reportKindDescription(kind, weeklyDay),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight, contentDescription = "Open ${reportKindTitle(kind, weeklyDay)}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** One distinct icon per report kind (Monthly Summary and Overall no longer share one). */
private fun reportKindIcon(kind: ReportKind) = when (kind) {
    ReportKind.MONTHLY_SUMMARY -> Icons.Filled.Assessment
    ReportKind.SUNDAY_SERVICE -> Icons.Filled.CalendarMonth
    ReportKind.ROSTER -> Icons.Filled.People
    ReportKind.TRENDS -> Icons.AutoMirrored.Filled.ShowChart
    ReportKind.FOLLOW_UP -> Icons.Filled.Search
    ReportKind.OVERALL -> Icons.Filled.Insights
    ReportKind.FIRST_TIMER_RETENTION -> Icons.Filled.PersonAdd
    ReportKind.MEMBER_ATTENDANCE_SUMMARY -> Icons.Filled.TableChart
    ReportKind.CARE_STATUS -> Icons.Filled.Favorite
    ReportKind.BIRTHDAY_CALENDAR -> Icons.Filled.Cake
    ReportKind.DATA_QUALITY -> Icons.Filled.FactCheck
    ReportKind.GATHERING_SUMMARY -> Icons.Filled.Event
    ReportKind.ANNUAL_YEARBOOK -> Icons.Filled.EmojiEvents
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
    onPreview: (ReportSpec, ReportFormat) -> Unit
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val weeklyDay = settings.weeklyServiceDay
    val weeklyDayName = DateUtils.dayName(weeklyDay)
    val weeklyDayPlural = DateUtils.dayNamePlural(weeklyDay)
    val busy by viewModel.busy.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()

    var lastExported by remember { mutableStateOf<String?>(null) }
    var presets by remember { mutableStateOf<List<ph.jiln.attendance.data.ReportPreset>>(emptyList()) }
    var showSavePreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var presetMenuFor by remember { mutableStateOf<ph.jiln.attendance.data.ReportPreset?>(null) }
    var presetRenameFor by remember { mutableStateOf<ph.jiln.attendance.data.ReportPreset?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showTypesSheet by remember { mutableStateOf(false) }
    var showMoreOptions by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        presets = runCatching { viewModel.loadReportPresets() }.getOrDefault(emptyList())
    }

    val month = state.month
    val sunday = state.effectiveWeeklyDay(weeklyDay)
    val baseSpec = ReportSpec(
        kind = kind,
        month = month,
        // Follow-up is always "as of today"; the service-day picker is only
        // for the weekly service report.
        sunday = if (kind == ReportKind.FOLLOW_UP) null else sunday,
        weeklyServiceDay = weeklyDay,
        monthsBack = state.monthsBack,
        absentThreshold = state.absentThreshold,
        includeArchived = state.includeArchived,
        profileFilter = state.profileFilter,
        overallPeriod = state.overallPeriod,
        startDate = state.startDate,
        endDate = state.endDate,
        gatheringTypeUuids = state.gatheringTypeUuids,
        includeGuests = state.includeGuests,
        includeGlossary = state.includeGlossary,
        audience = state.audience
    )
    // The repository re-resolves the label from the database before building.
    val spec = baseSpec.copy(locationLabel = locations.firstOrNull()?.name)
    val sundays = remember(month, weeklyDay) { DateUtils.weeklyDaysOf(month, weeklyDay) }

    fun update(transform: (ReportSetupState) -> ReportSetupState) {
        onStateChange(transform(state))
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = reportKindTitle(kind, weeklyDay), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScreenScrollState("reportSetup.${kind.name}"))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                reportKindDescription(kind, weeklyDay),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Period picking (roster/follow-up are "as of today" reports)
            val monthSelected = kind == ReportKind.MONTHLY_SUMMARY || kind == ReportKind.TRENDS ||
                kind == ReportKind.SUNDAY_SERVICE || kind == ReportKind.FIRST_TIMER_RETENTION ||
                kind == ReportKind.MEMBER_ATTENDANCE_SUMMARY || kind == ReportKind.BIRTHDAY_CALENDAR ||
                kind == ReportKind.GATHERING_SUMMARY || kind == ReportKind.ANNUAL_YEARBOOK
            val yearStep = kind == ReportKind.ANNUAL_YEARBOOK
            if (monthSelected) {
                SettingsCard {
                    MonthSelector(
                        label = if (yearStep) month.year.toString() else DateUtils.formatMonthYear(month),
                        onPrevious = {
                            val newMonth = if (yearStep) month.minusMonths(12) else month.minusMonths(1)
                            update { it.copy(month = newMonth, sunday = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)) }
                        },
                        onNext = {
                            val newMonth = if (yearStep) month.plusMonths(12) else month.plusMonths(1)
                            update { it.copy(month = newMonth, sunday = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)) }
                        }
                    )
                    if (kind == ReportKind.SUNDAY_SERVICE) {
                        Spacer(Modifier.height(10.dp))
                        SectionLabel(weeklyDayName)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (d in sundays) {
                                WeekPill(modifier = Modifier.weight(1f), dense = true,
                                    caption = "Week ${DateUtils.weekColumn(d)}",
                                    main = DateUtils.formatSheetWeekShort(d),
                                    selected = d == sunday,
                                    onClick = { update { it.copy(sunday = d) } }
                                )
                            }
                        }
                    }
                    if (kind == ReportKind.TRENDS || kind == ReportKind.FIRST_TIMER_RETENTION ||
                        kind == ReportKind.MEMBER_ATTENDANCE_SUMMARY
                    ) {
                        val monthOptions = if (kind == ReportKind.MEMBER_ATTENDANCE_SUMMARY) listOf(3, 6, 12) else listOf(6, 12)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Months to include (ending ${DateUtils.formatMonthYear(month)})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in monthOptions) {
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

            if (kind == ReportKind.MEMBER_ATTENDANCE_SUMMARY && showMoreOptions) {
                JilnCard(padding = 0.dp) {
                    SettingsRow(
                        icon = Icons.Filled.People,
                        title = "Profile",
                        subtitle = state.profileFilter?.let { "${it.code} - ${it.title}" } ?: "All profiles",
                        onClick = { showProfileSheet = true }
                    )
                    SettingsRowDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Include guests", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "List guest-status people alongside members.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.includeGuests,
                            onCheckedChange = { checked -> update { it.copy(includeGuests = checked) } },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
            if (kind == ReportKind.GATHERING_SUMMARY && showMoreOptions) {
                val selectedTypeNames = state.gatheringTypeUuids
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { ids -> gatheringTypes.filter { it.uuid in ids }.map { it.name } }
                    .orEmpty()
                val typesSummary = if (selectedTypeNames.isEmpty()) "All types" else selectedTypeNames.joinToString(", ")
                JilnCard(padding = 0.dp) {
                    SettingsRow(
                        icon = Icons.Filled.Event,
                        title = "Gathering types",
                        subtitle = typesSummary,
                        onClick = { showTypesSheet = true }
                    )
                }
            }
            if (kind == ReportKind.ROSTER && showMoreOptions) {
                JilnCard(padding = 0.dp) {
                    SettingsRow(
                        icon = Icons.Filled.People,
                        title = "Profile",
                        subtitle = state.profileFilter?.let { "${it.code} — ${it.title}" } ?: "All profiles",
                        onClick = { showProfileSheet = true }
                    )
                    SettingsRowDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Include archived members", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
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
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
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
                                label = { Text("$option $weeklyDayPlural in a row") },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Only $weeklyDayPlural with attendance recorded count — a $weeklyDayName nobody marked is skipped, not counted as an absence.",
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
                        for (option in OverallPeriod.entries) {
                            FilterChip(
                                selected = state.overallPeriod == option,
                                onClick = {
                                    val today = LocalDate.now()
                                    update { current ->
                                        current.copy(
                                            overallPeriod = option,
                                            // Relative periods point at the current
                                            // month, so a saved preset stays current.
                                            month = when (option) {
                                                OverallPeriod.THIS_MONTH -> YearMonth.from(today)
                                                OverallPeriod.LAST_MONTH -> YearMonth.from(today).minusMonths(1)
                                                else -> current.month
                                            },
                                            startDate = if (option == OverallPeriod.CUSTOM) current.startDate else null,
                                            endDate = if (option == OverallPeriod.CUSTOM) current.endDate else null
                                        )
                                    }
                                },
                                label = { Text(option.label) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                    when {
                        state.overallPeriod.isRelative -> {
                            Spacer(Modifier.height(10.dp))
                            val (from, to) = OverallReportBuilder.effectiveRange(baseSpec)
                            Text(
                                "Covers ${DateUtils.formatShort(from)} – ${DateUtils.formatShort(to)}. Follows today's date, so a saved preset stays current.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        state.overallPeriod == OverallPeriod.CUSTOM -> {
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
                        else -> {
                            Spacer(Modifier.height(10.dp))
                            MonthSelector(
                                label = DateUtils.formatMonthYear(month),
                                onPrevious = {
                                    val newMonth = month.minusMonths(1)
                                    update { it.copy(month = newMonth, sunday = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)) }
                                },
                                onNext = {
                                    val newMonth = month.plusMonths(1)
                                    update { it.copy(month = newMonth, sunday = DateUtils.defaultWeeklyDay(newMonth, weeklyDay)) }
                                }
                            )
                        }
                    }
                }
                if (showMoreOptions) {
                val selectedTypeNames = state.gatheringTypeUuids
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { ids -> gatheringTypes.filter { it.uuid in ids }.map { it.name } }
                    .orEmpty()
                val typesSummary = if (selectedTypeNames.isEmpty()) "All types" else selectedTypeNames.joinToString(", ")
                SettingsCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(JilnTokens.Radius.md))
                            .clickable { showTypesSheet = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Gathering types", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                typesSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Choose gathering types",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
                }
            }
            // Rarely changed filters stay tucked under "More options".
            val hasMoreOptions = kind == ReportKind.MEMBER_ATTENDANCE_SUMMARY ||
                kind == ReportKind.GATHERING_SUMMARY || kind == ReportKind.ROSTER ||
                kind == ReportKind.OVERALL
            if (hasMoreOptions) {
                TextButton(
                    onClick = { showMoreOptions = !showMoreOptions },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        if (showMoreOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (showMoreOptions) "Fewer options" else "More options")
                }
            }
            // Saved presets are only offered where the page has filters worth
            // reusing (ReportPresets.supports), kept per report kind: save, load,
            // rename, duplicate or delete. Single-period reports like Monthly
            // Attendance Summary have no preset card.
            if (ph.jiln.attendance.data.ReportPresets.supports(kind)) {
            val kindPresets = presets.filter {
                ph.jiln.attendance.data.ReportPresetCodec.kindOf(it.specJson) == kind
            }
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Presets", modifier = Modifier.weight(1f))
                    TextButton(onClick = { presetName = ""; showSavePreset = true }) {
                        Text("Save preset", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (kindPresets.isEmpty()) {
                    Text(
                        "Save this page's period and filters as a named preset to reuse later. Relative periods like “This month” always follow today's date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (preset in kindPresets) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onStateChange(ph.jiln.attendance.data.ReportPresetCodec.decode(preset.specJson))
                                    },
                                    label = { Text(preset.name) },
                                    shape = RoundedCornerShape(JilnTokens.PillPercent)
                                )
                                IconButton(onClick = { presetMenuFor = preset }) {
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = "Preset options for ${preset.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            // Audience: only reports that can show personal detail columns
            // (phone, age, birthday, notes) offer a public copy; the rest have
            // nothing to hide, so the switch is not shown.
            if (PublicCopy.hidesDetails(kind)) {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Public copy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Hides phone numbers, birthdays, ages and private notes, and labels the file “Public copy”.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = state.audience == ReportAudience.PUBLIC,
                        onCheckedChange = { checked ->
                            update {
                                it.copy(
                                    audience = if (checked) ReportAudience.PUBLIC else ReportAudience.INTERNAL
                                )
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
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
                val reportHasCharts = kind == ReportKind.MONTHLY_SUMMARY ||
                    kind == ReportKind.TRENDS || kind == ReportKind.OVERALL
                Text(
                    when (state.format) {
                        ReportFormat.PDF ->
                            if (reportHasCharts) "PDF prints exactly like the preview (A4, charts included)."
                            else "PDF prints exactly like the preview (A4)."
                        ReportFormat.CSV ->
                            "CSV contains the report's main table for Excel or Google Sheets."
                        ReportFormat.XLSX ->
                            "XLSX opens in Excel or Google Sheets: a Summary sheet plus one sheet per table."
                    },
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

        // Pinned footer: Preview and Export stay at the bottom without covering
        // the scrolling content above.
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        val setupIssue = reportSetupIssue(kind, state)
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
        ) {
            Text(
                reportSetupSummary(kind, state, weeklyDay),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${state.format.label} · ${spec.fileName(state.format)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (setupIssue != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    setupIssue,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(6.dp))
            // Exporting opens the preview for the chosen format; the preview's
            // own button saves the file, so there is no separate Preview button.
            JilnPrimaryButton(
                text = if (busy) "Preparing…" else "Preview & export ${state.format.label}",
                icon = if (busy) null else Icons.Filled.Description,
                enabled = !busy && setupIssue == null,
                onClick = { onPreview(spec, state.format) },
                modifier = Modifier.fillMaxWidth()
            )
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
                        viewModel.saveReportPreset(name, state, kind) {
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

    presetMenuFor?.let { preset ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { presetMenuFor = null },
            title = { Text(preset.name, color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = {
                            presetMenuFor = null
                            renameText = preset.name
                            presetRenameFor = preset
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Rename") }
                    TextButton(
                        onClick = {
                            presetMenuFor = null
                            viewModel.duplicateReportPreset(preset.uuid) {
                                scope.launch {
                                    presets = runCatching { viewModel.loadReportPresets() }.getOrDefault(emptyList())
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Duplicate") }
                    TextButton(
                        onClick = {
                            presetMenuFor = null
                            viewModel.deleteReportPreset(preset.uuid) {
                                presets = presets.filter { it.uuid != preset.uuid }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { presetMenuFor = null }) { Text("Cancel") }
            }
        )
    }

    presetRenameFor?.let { preset ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { presetRenameFor = null },
            title = { Text("Rename preset", color = MaterialTheme.colorScheme.primary) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = renameText.trim()
                    if (name.isNotEmpty()) {
                        viewModel.renameReportPreset(preset.uuid, name) {
                            presetRenameFor = null
                            scope.launch {
                                presets = runCatching { viewModel.loadReportPresets() }.getOrDefault(emptyList())
                            }
                        }
                    }
                }) { Text("Rename", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { presetRenameFor = null }) { Text("Cancel") }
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

    if (showProfileSheet) {
        ModalBottomSheet(onDismissRequest = { showProfileSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
            ) {
                Text("Profile", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Limit a roster to one profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SheetRadioRow(
                    label = "All profiles",
                    selected = state.profileFilter == null,
                    onClick = {
                        update { it.copy(profileFilter = null) }
                        showProfileSheet = false
                    }
                )
                for (profile in Profile.entries) {
                    SheetRadioRow(
                        label = "${profile.code} — ${profile.title}",
                        detail = profile.description,
                        selected = state.profileFilter == profile,
                        onClick = {
                            update { it.copy(profileFilter = profile) }
                            showProfileSheet = false
                        }
                    )
                }
            }
        }
    }

    if (showTypesSheet) {
        val allTypesSelected = state.gatheringTypeUuids.isNullOrEmpty()
        fun toggleType(uuid: String) {
            val current = state.gatheringTypeUuids ?: emptySet()
            val next = if (uuid in current) current - uuid else current + uuid
            update { it.copy(gatheringTypeUuids = next.takeIf { s -> s.isNotEmpty() && s.size < gatheringTypes.size }) }
        }
        ModalBottomSheet(onDismissRequest = { showTypesSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
            ) {
                Text("Gathering types", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Pick one or more types. Choose All types to include every gathering.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(JilnTokens.Radius.md))
                        .selectable(selected = allTypesSelected, onClick = { update { it.copy(gatheringTypeUuids = null) } }, role = Role.RadioButton)
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.RadioButton(
                        selected = allTypesSelected,
                        onClick = null,
                        colors = androidx.compose.material3.RadioButtonDefaults.colors(
                            selectedColor = MaterialTheme.colorScheme.primary,
                            unselectedColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("All types", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                for (type in gatheringTypes) {
                    val selected = state.gatheringTypeUuids?.contains(type.uuid) == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(JilnTokens.Radius.md))
                            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { toggleType(type.uuid) })
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(type.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.height(10.dp))
                JilnPrimaryButton(
                    text = "Done",
                    onClick = { showTypesSheet = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
// ---------------------------------------------------------------------------
// Report preview (A4, portrait or landscape; pinch zoom, page swipe) + share / print / export
// ---------------------------------------------------------------------------

@Composable
fun ReportPreviewScreen(
    viewModel: AppViewModel,
    spec: ReportSpec,
    format: ReportFormat,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val busy by viewModel.busy.collectAsState()
    val isPdf = format == ReportFormat.PDF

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
    var showGlossary by remember { mutableStateOf(false) }
    var showCardDialog by remember { mutableStateOf(false) }
    // Share cards are only offered on the trend reports (Trends, Overall,
    // Annual Yearbook); other previews keep Print and Share only.
    val cardOffered = ph.jiln.attendance.export.ShareCardBuilder.supports(spec.kind)
    var shareDraft by remember(spec) { mutableStateOf<ShareDraft?>(null) }
    var savedName by remember(spec, format) { mutableStateOf<String?>(null) }
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val currentDocument = document
    // CSV and XLSX hold the same report tables the pages above paint; the
    // note says so under the pages instead of the PDF-only Print / Share.
    val formatNote: (@Composable () -> Unit)? = if (isPdf) null else {
        {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JilnColors.Chrome)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "The preview shows the report content. The ${format.label} file contains the same tables.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    DocumentPreviewScaffold(
        title = spec.fileName(format),
        onBack = onBack,
        pageCount = pageCount,
        pagerState = pagerState,
        pageWidth = painter?.pageWidth ?: ReportPainter.PAGE_WIDTH,
        pageHeight = painter?.pageHeight ?: ReportPainter.PAGE_HEIGHT,
        showLoading = painter == null || currentDocument == null,
        caption = savedName?.let { "Saved: $it" },
        topActions = {
            if (cardOffered) {
                IconButton(onClick = { showCardDialog = true }, enabled = currentDocument != null) {
                    Icon(
                        Icons.Filled.Image,
                        contentDescription = "Share summary card",
                        tint = if (currentDocument != null) Color.White else JilnColors.ChromeDisabled
                    )
                }
            }
            if (isPdf) {
                IconButton(
                    onClick = {
                        if (currentDocument != null) {
                            val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                            manager?.print(
                                spec.fileName(ReportFormat.PDF),
                                ReportPrintAdapter(currentDocument, logoBitmap),
                                PrintAttributes.Builder()
                                    .setMediaSize(
                                        if (ReportPainter(currentDocument, logoBitmap).isLandscape) {
                                            PrintAttributes.MediaSize.ISO_A4.asLandscape()
                                        } else {
                                            PrintAttributes.MediaSize.ISO_A4
                                        }
                                    )
                                    .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                    .build()
                            )
                        }
                    },
                    enabled = currentDocument != null
                ) {
                    Icon(
                        Icons.Filled.Print,
                        contentDescription = "Print report",
                        tint = if (currentDocument != null) Color.White else JilnColors.ChromeDisabled
                    )
                }
                IconButton(
                    onClick = {
                        viewModel.prepareReportShare(spec, ReportFormat.PDF) { file, _ ->
                            if (file != null) {
                                shareDraft = ShareDraft.Document(
                                    file = file,
                                    mime = ReportFormat.PDF.mimeType,
                                    subject = spec.fileName(ReportFormat.PDF),
                                    note = "Page 1 of the report is shown. Share opens the phone's share menu."
                                )
                            }
                        }
                    },
                    enabled = currentDocument != null && !busy
                ) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = "Share report",
                        tint = if (currentDocument != null) Color.White else JilnColors.ChromeDisabled
                    )
                }
            }
        },
        footerAction = {
            Button(
                onClick = {
                    viewModel.exportReport(spec, format) { fileName -> savedName = fileName }
                },
                enabled = !busy && currentDocument != null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(JilnTokens.Radius.lg),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Text(
                    text = if (busy) "Exporting…" else "Export ${format.label}",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        },
        bottomBar = formatNote,
        overlay = {
            if (currentDocument != null && currentDocument.glossary.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { showGlossary = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .zIndex(2f),
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Icon(Icons.AutoMirrored.Filled.Help, contentDescription = "What the numbers mean")
                }
            }
        }
    ) { page ->
        val activePainter = painter
        if (activePainter != null) {
            Canvas(Modifier.fillMaxSize()) {
                val scale = size.width / activePainter.pageWidth
                withTransform({ scale(scale, scale, Offset.Zero) }) {
                    activePainter.drawPage(drawContext.canvas.nativeCanvas, page)
                }
            }
        }
    }

    if (showGlossary && currentDocument != null) {
        ReportGlossaryDialog(document = currentDocument, onDismiss = { showGlossary = false })
    }
    if (showCardDialog && cardOffered && currentDocument != null) {
        ShareCardPreviewDialog(
            initialAllowNames = settings.shareCardAllowNames,
            onDismiss = { showCardDialog = false },
            buildCard = { allow, callback -> viewModel.prepareReportCardShare(spec, allow, callback) },
            onAllowNamesChange = { allow -> viewModel.setShareCardAllowNames(allow) },
            chooserTitle = "Share report card"
        )
    }
    shareDraft?.let { draft ->
        SharePreviewDialog(
            draft = draft,
            title = "Share report preview",
            chooserTitle = "Share report",
            onDismiss = { shareDraft = null }
        )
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
