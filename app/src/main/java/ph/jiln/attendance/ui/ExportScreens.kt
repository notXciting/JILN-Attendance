package ph.jiln.attendance.ui

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrExportSpec
import ph.jiln.attendance.export.SHEET_COLUMN_TWIPS
import ph.jiln.attendance.export.SheetRow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Export (period picker + actions)
// ---------------------------------------------------------------------------

enum class ExportMode(val label: String) {
    MONTHLY("Monthly"),
    WEEKLY("Weekly")
}

enum class ExportSection(val label: String) {
    SHEETS("Sheets"),
    REPORTS("Reports"),
    QR_CARDS("ID cards")
}

/** Export choice kept by AppRoot so it survives opening and closing Preview. */
data class ExportSelection(
    val section: ExportSection = ExportSection.SHEETS,
    val mode: ExportMode = ExportMode.MONTHLY,
    val month: YearMonth = YearMonth.now(),
    val sunday: LocalDate? = DateUtils.defaultSunday(month),
    val qrLayout: QrCardLayout = QrCardLayout.WALLET,
    val qrProfileFilter: Profile? = null,
    val locationUuid: String = SyncIds.mainChurchUuid,
    val weeklyGatheringUuid: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    viewModel: AppViewModel,
    selection: ExportSelection,
    onSelectionChange: (ExportSelection) -> Unit,
    onPreview: (ExportPeriod) -> Unit,
    onChooseFolder: () -> Unit,
    onOpenReport: (ph.jiln.attendance.report.ReportKind) -> Unit = {},
    onOpenQrPreview: (QrExportSpec) -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()

    val mode = selection.mode
    val month = selection.month
    val selectedSunday = selection.sunday
    var rows by remember { mutableStateOf<List<SheetRow>>(emptyList()) }
    var lastExported by remember { mutableStateOf<String?>(null) }

    val sundays = remember(month) { DateUtils.sundaysOf(month) }
    val weekSunday = selectedSunday?.takeIf { YearMonth.from(it) == month } ?: sundays.first()
    val selectedLocationName = locations.firstOrNull { it.uuid == selection.locationUuid }?.name
        ?: if (selection.locationUuid == SyncIds.mainChurchUuid) "Main Church" else null
    val sundayTypeUuids = remember(gatheringTypes) {
        gatheringTypes.filter { it.isSundayService }.map { it.uuid }.toSet()
    }
    val weeklyGatheringOptions = remember(gatherings, selection.locationUuid, weekSunday, sundayTypeUuids) {
        gatherings.filter {
            it.deletedAt == null && it.locationUuid == selection.locationUuid &&
                it.dateEpochDay == weekSunday.toEpochDay() && it.typeUuid in sundayTypeUuids
        }
    }
    val selectedWeeklyGathering = selection.weeklyGatheringUuid
        ?.takeIf { id -> weeklyGatheringOptions.any { it.uuid == id } }
    val period = if (mode == ExportMode.MONTHLY) {
        ExportPeriod.Monthly(month, selection.locationUuid, selectedLocationName)
    } else {
        ExportPeriod.Weekly(weekSunday, selection.locationUuid, selectedLocationName, selectedWeeklyGathering)
    }

    fun selectMonth(newMonth: YearMonth) {
        onSelectionChange(
            selection.copy(
                month = newMonth,
                sunday = DateUtils.defaultSunday(newMonth)
            )
        )
    }

    LaunchedEffect(period, members.size, attendance.size) {
        rows = viewModel.loadSheetRows(period)
    }

    val pages = AttendanceSheetBuilder.pageCount(rows.size)
    val checkCount = rows.sumOf { it.attendedWeeks.size }
    val groupCounts = remember(rows) {
        Profile.entries.map { profile -> profile to rows.count { it.profile == profile } }
            .filter { it.second > 0 }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text("Export", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                when (selection.section) {
                    ExportSection.REPORTS ->
                        "Professional reports with preview, PDF and CSV export."
                    ExportSection.QR_CARDS ->
                        "Printable QR check-in cards and stickers for active members."
                    ExportSection.SHEETS ->
                        "Preview a monthly or weekly sheet exactly as it will print, then export the DOCX."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            for (option in ExportSection.entries) {
                val selected = option == selection.section
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectionChange(selection.copy(section = option)) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        option.label,
                        // Three segments share the width; step down a size so
                        // labels stay on one line even at large text scales.
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        when (selection.section) {
            ExportSection.REPORTS -> {
                ReportsCatalog(onOpen = onOpenReport)
            }
            ExportSection.QR_CARDS -> {
                QrCardsExportPanel(
                    viewModel = viewModel,
                    selection = selection,
                    onSelectionChange = onSelectionChange,
                    onChooseFolder = onChooseFolder,
                    onPreview = onOpenQrPreview
                )
            }
            else -> {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (option in ExportMode.entries) {
                    val selected = option == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectionChange(selection.copy(mode = option)) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (locations.size > 1 || locations.isNotEmpty()) {
                    Text("Location", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    HorizontalChipRow {
                        for (loc in locations) {
                            SelectableChip(loc.name, selected = selection.locationUuid == loc.uuid) {
                                onSelectionChange(
                                    selection.copy(
                                        locationUuid = loc.uuid,
                                        weeklyGatheringUuid = null
                                    )
                                )
                            }
                        }
                    }
                }
                MonthSelector(
                    label = DateUtils.formatMonthYear(month),
                    onPrevious = { selectMonth(month.minusMonths(1)) },
                    onNext = { selectMonth(month.plusMonths(1)) }
                )
                if (mode == ExportMode.WEEKLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (sunday in sundays) {
                            val selected = sunday == weekSunday
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                                    .border(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        onSelectionChange(
                                            selection.copy(sunday = sunday, weeklyGatheringUuid = null)
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "Week ${DateUtils.weekColumn(sunday)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    DateUtils.formatSheetWeekShort(sunday),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    if (weeklyGatheringOptions.size > 1) {
                        Text("Sunday service", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (g in weeklyGatheringOptions) {
                                val label = g.title + (formatGatheringTime(g.timeMinutes).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
                                SelectableChip(label, selected = selectedWeeklyGathering == g.uuid) {
                                    onSelectionChange(selection.copy(weeklyGatheringUuid = g.uuid))
                                }
                            }
                        }
                    }
                }
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${rows.size} members", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("$pages page${if (pages == 1) "" else "s"}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (mode == ExportMode.WEEKLY) "$checkCount present" else "$checkCount Sunday marks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (groupCounts.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("By profile", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for ((profile, count) in groupCounts) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ProfileBadge(profile)
                                Spacer(Modifier.height(3.dp))
                                Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Text(
                    if (mode == ExportMode.WEEKLY) {
                        "Only members present on the selected Sunday are listed. Order on the sheet: M, W, YA, KKB, KIDS, FT, VISIT, then alphabetical. 24 members per page; extra members continue on page 2 with the same logo and notes."
                    } else {
                        "Only members with at least one Sunday mark in the month are listed. Order on the sheet: M, W, YA, KKB, KIDS, FT, VISIT, then alphabetical. 24 members per page; extra members continue on page 2 with the same logo and notes."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("No export folder selected", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Choose the folder where Backups and Exports subfolders will be created.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onChooseFolder,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Choose", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Saving to", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${settings.folderName ?: "Selected folder"}/Exports",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = { onPreview(period) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Filled.Visibility, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Preview sheet", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = { viewModel.export(period) { fileName -> lastExported = fileName } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Exporting…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export DOCX", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }

            if (lastExported != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Exported successfully", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(lastExported!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Find it in the Exports subfolder${settings.folderName?.let { " of $it" } ?: " you selected"}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                "The exported file uses your original sheet: same logo, 13×8.5 inch landscape page, colors, WEEK/ATTENDANCE and PROFILE columns, and NOTES footer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Full-screen preview (follows the phone's orientation, pinch zoom, page swipe)
// ---------------------------------------------------------------------------

@Composable
fun ExportPreviewScreen(
    viewModel: AppViewModel,
    period: ExportPeriod,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var rows by remember { mutableStateOf<List<SheetRow>>(emptyList()) }
    LaunchedEffect(period) {
        rows = viewModel.loadSheetRows(period)
    }
    val pages = remember(rows) { AttendanceSheetBuilder.chunkPages(rows) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { stream ->
                BitmapFactory.decodeStream(stream)
            }?.asImageBitmap()
        }.getOrNull()
    }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    // Size of the pager viewport in pixels; the paper is fitted inside it.
    var viewportSize by remember { mutableStateOf(Size.Zero) }

    fun applyZoom(targetZoom: Float, focal: Offset, viewport: Size) {
        val (newZoom, newPan) = PreviewZoomMath.zoomAround(
            zoom, panOffset, targetZoom, focal, viewport,
            PreviewZoomMath.SHEET_PAGE_WIDTH, PreviewZoomMath.SHEET_PAGE_HEIGHT
        )
        zoom = newZoom
        panOffset = newPan
    }

    fun resetZoom() {
        zoom = 1f
        panOffset = Offset.Zero
    }

    LaunchedEffect(pagerState.currentPage) {
        resetZoom()
    }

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
                period.fileName,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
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

        // Gestures live on this full-viewport wrapper (not on the paper, whose
        // touch bounds stay at the unzoomed size): pinch works anywhere on
        // screen at any zoom, the wrapper clips the scaled paper so it can
        // never cover the header/footer, and events are only consumed when
        // zooming/panning so the pager still receives swipes at 100%.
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
                            val pageW = PreviewZoomMath.SHEET_PAGE_WIDTH
                            val pageH = PreviewZoomMath.SHEET_PAGE_HEIGHT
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
                            // At 100% with one finger nothing can move, so we
                            // consume nothing and HorizontalPager can swipe.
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
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = zoom <= 1.01f
            ) { page ->
                val pageRows = pages.getOrElse(page) { emptyList() }
                val startNumber = page * AttendanceSheetBuilder.ROWS_PER_PAGE + 1
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val availW = maxWidth.value
                    val availH = maxHeight.value
                    val fit = minOf(availW / 936f, availH / 612f)
                    val wDp = (936f * fit).dp
                    val hDp = (612f * fit).dp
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
                        SheetCanvas(
                            rows = pageRows,
                            period = period,
                            startNumber = startNumber,
                            logoBitmap = logoBitmap,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF22304D))
                .zIndex(1f)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                    }
                },
                enabled = pagerState.currentPage > 0
            ) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page", tint = if (pagerState.currentPage > 0) Color.White else Color.Gray)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in pages.indices) {
                        Box(
                            Modifier
                                .size(if (i == pagerState.currentPage) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(if (i == pagerState.currentPage) JilnColors.GoldLight else Color(0xFF8FA3C8))
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Page ${pagerState.currentPage + 1} of ${pages.size} · " +
                        if (zoom > 1.01f) "Drag to pan · Double-tap to fit · Page swipe paused"
                        else "Swipe to change page · Pinch or double-tap to zoom",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB8C4D6),
                    textAlign = TextAlign.Center,
                    maxLines = 3
                )
            }
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(pages.lastIndex))
                    }
                },
                enabled = pagerState.currentPage < pages.lastIndex
            ) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Next page", tint = if (pagerState.currentPage < pages.lastIndex) Color.White else Color.Gray)
            }
        }
    }
}



// ---------------------------------------------------------------------------
// Sheet drawing — mirrors the DOCX measurements (936 x 612 pt page)
// ---------------------------------------------------------------------------

// Shared with the DOCX template grid so preview and export always match.
private val COLUMN_TWIPS = SHEET_COLUMN_TWIPS

@Composable
private fun SheetCanvas(
    rows: List<SheetRow>,
    period: ExportPeriod,
    startNumber: Int,
    logoBitmap: ImageBitmap?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val isWeekly = period is ExportPeriod.Weekly
        val weeklyPeriod = period as? ExportPeriod.Weekly
        val scale = size.width / 936f
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            val canvas = drawContext.canvas.nativeCanvas

            fun paint(sizePt: Float, bold: Boolean = false, color: Color = Color.Black, align: Paint.Align = Paint.Align.LEFT): Paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.textSize = sizePt
                    this.color = color.toArgb()
                    this.textAlign = align
                    typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    else Typeface.SANS_SERIF
                }

            fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Color) {
                canvas.drawRect(x, y, x + w, y + h, paint(1f).apply { this.color = color.toArgb(); style = Paint.Style.FILL })
            }

            fun strokeRect(x: Float, y: Float, w: Float, h: Float) {
                val p = paint(1f).apply {
                    this.color = JilnColors.BorderBlue.toArgb()
                    style = Paint.Style.STROKE
                    strokeWidth = 0.6f
                }
                canvas.drawRect(x, y, x + w, y + h, p)
            }

            fun drawTextCentered(text: String, cx: Float, baseline: Float, sizePt: Float, bold: Boolean, color: Color) {
                canvas.drawText(text, cx, baseline, paint(sizePt, bold, color, Paint.Align.CENTER))
            }

            fun drawTextLeft(text: String, x: Float, baseline: Float, sizePt: Float, bold: Boolean, color: Color) {
                canvas.drawText(text, x, baseline, paint(sizePt, bold, color, Paint.Align.LEFT))
            }

            // Page
            fillRect(0f, 0f, 936f, 612f, Color.White)

            // Logo (docx render box: 334.88, 21.5, 266.25 x 51.75)
            logoBitmap?.let { bmp ->
                drawImage(
                    image = bmp,
                    dstOffset = androidx.compose.ui.unit.IntOffset(334, 21),
                    dstSize = androidx.compose.ui.unit.IntSize(267, 52)
                )
            }

            // Gold rule under logo
            fillRect(34.56f, 77.18f, 866.98f, 1.44f, Color(0xFFD9BF6A))

            // Period line
            drawTextCentered(
                period.heading,
                468f, 94f, 13f, true, Color(0xFF001F5B)
            )

            // Column geometry
            val colX = mutableListOf<Float>()
            var acc = 36f
            for (tw in COLUMN_TWIPS) {
                colX += acc
                acc += tw / 20f
            }
            val tableRight = acc
            fun colCenter(i: Int): Float = colX[i] + COLUMN_TWIPS[i] / 40f
            fun spanCenter(from: Int, to: Int): Float = (colX[from] + (colX[to] + COLUMN_TWIPS[to] / 20f)) / 2f

            val header1Top = 101.66f
            val header1H = 18.96f
            val header2Top = header1Top + header1H
            val header2H = 17.40f
            val dataTop = header2Top + header2H
            val dataRowH = 17.52f

            // Header row 1 fill + merged borders
            fillRect(36f, header1Top, tableRight - 36f, header1H, Color(0xFFD3DEEF))
            val header1Spans = listOf(0 to 0, 1 to 1, 2 to 6, 7 to 7, 8 to 8, 9 to 9, 10 to 16)
            for ((a, b) in header1Spans) {
                val x2 = colX[b] + COLUMN_TWIPS[b] / 20f
                strokeRect(colX[a], header1Top, x2 - colX[a], header1H)
            }
            val header1Baseline = header1Top + header1H / 2f + 3.2f
            val navy = Color(0xFF0B1A3A)
            drawTextCentered("NO.", colCenter(0), header1Baseline, 8f, true, navy)
            drawTextCentered("NAME", colCenter(1), header1Baseline, 10f, true, navy)
            drawTextCentered(
                if (isWeekly) "ATTENDANCE" else "WEEK",
                spanCenter(2, 6), header1Baseline - 1f, 8.5f, true, navy
            )
            drawTextCentered("CELLPHONE NO.", colCenter(7), header1Baseline, 8f, true, navy)
            drawTextCentered("BIRTHDATE", colCenter(8), header1Baseline, 8f, true, navy)
            drawTextCentered("AGE", colCenter(9), header1Baseline, 8f, true, navy)
            drawTextCentered("PROFILE", spanCenter(10, 16), header1Baseline - 1f, 8.5f, true, navy)

            // Header row 2
            fillRect(36f, header2Top, tableRight - 36f, header2H, Color.White)
            val subBaseline = header2Top + header2H / 2f + 3.2f
            val weekRight = colX[6] + COLUMN_TWIPS[6] / 20f
            if (isWeekly) {
                fillRect(colX[2], header2Top, weekRight - colX[2], header2H, Color(0xFFE4EBF6))
                drawTextCentered(
                    weeklyPeriod?.shortWeekLabel ?: "",
                    spanCenter(2, 6), subBaseline, 8f, true, navy
                )
            } else {
                for (i in 2..6) {
                    fillRect(colX[i], header2Top, COLUMN_TWIPS[i] / 20f, header2H, Color(0xFFE4EBF6))
                    drawTextCentered((i - 1).toString(), colCenter(i), subBaseline, 8f, true, navy)
                }
            }
            val profileLabels = listOf("M", "W", "YA", "KKB", "KIDS", "FT", "VISIT")
            for (j in profileLabels.indices) {
                val i = 10 + j
                val fill = if (j >= 5) Color(0xFFF4EBC4) else Color(0xFFE4EBF6)
                fillRect(colX[i], header2Top, COLUMN_TWIPS[i] / 20f, header2H, fill)
                drawTextCentered(profileLabels[j], colCenter(i), subBaseline, 8f, true, navy)
            }
            for (i in 0..16) {
                if (isWeekly && i in 3..6) continue
                if (isWeekly && i == 2) {
                    strokeRect(colX[2], header2Top, weekRight - colX[2], header2H)
                } else {
                    strokeRect(colX[i], header2Top, COLUMN_TWIPS[i] / 20f, header2H)
                }
            }

            // Data rows (always 24 slots)
            for (slot in 0 until AttendanceSheetBuilder.ROWS_PER_PAGE) {
                val globalIndex = (startNumber - 1) + slot
                val top = dataTop + slot * dataRowH
                val baseline = top + dataRowH / 2f + 4f
                val baseFill = if (globalIndex % 2 == 0) Color.White else Color(0xFFF7F9FC)
                fillRect(36f, top, tableRight - 36f, dataRowH, baseFill)
                fillRect(colX[0], top, COLUMN_TWIPS[0] / 20f, dataRowH, Color(0xFFEEF2F8))
                val weekRight = colX[6] + COLUMN_TWIPS[6] / 20f
                for (i in 0..16) {
                    if (isWeekly && i in 3..6) continue
                    if (isWeekly && i == 2) {
                        strokeRect(colX[2], top, weekRight - colX[2], dataRowH)
                    } else {
                        strokeRect(colX[i], top, COLUMN_TWIPS[i] / 20f, dataRowH)
                    }
                }
                drawTextCentered(
                    (globalIndex + 1).toString(), colCenter(0), baseline, 11f, true, navy
                )

                val row = rows.getOrNull(slot) ?: continue
                // Name with shrink-to-fit
                val namePaint = paint(11f, false, Color.Black, Paint.Align.LEFT)
                val maxNameW = COLUMN_TWIPS[1] / 20f - 10f
                var nameSize = 11f
                while (namePaint.measureText(row.name) > maxNameW && nameSize > 6.5f) {
                    nameSize -= 0.5f
                    namePaint.textSize = nameSize
                }
                val displayName = if (namePaint.measureText(row.name) > maxNameW) {
                    var t = row.name
                    while (t.isNotEmpty() && namePaint.measureText("$t…") > maxNameW) t = t.dropLast(1)
                    "$t…"
                } else row.name
                canvas.drawText(displayName, colX[1] + 5f, baseline, namePaint)

                if (isWeekly) {
                    drawTextCentered("✓", spanCenter(2, 6), baseline, 12f, true, navy)
                } else {
                    for (week in row.attendedWeeks) {
                        if (week in 1..5) {
                            drawTextCentered("✓", colCenter(1 + week), baseline, 12f, true, navy)
                        }
                    }
                }
                if (row.phone.isNotEmpty()) {
                    drawTextLeft(row.phone, colX[7] + 5f, baseline, 10f, false, Color.Black)
                }
                if (row.birthdateText.isNotEmpty()) {
                    drawTextCentered(row.birthdateText, colCenter(8), baseline, 9.5f, false, Color.Black)
                }
                row.age?.let {
                    drawTextCentered(it.toString(), colCenter(9), baseline, 10f, false, Color.Black)
                }
                drawTextCentered("✓", colCenter(10 + row.profile.ordinal), baseline, 12f, true, navy)
                row.secondaryProfile?.let { secondary ->
                    if (secondary != row.profile) {
                        drawTextCentered("✓", colCenter(10 + secondary.ordinal), baseline, 12f, true, navy)
                    }
                }
            }

            // NOTES footer
            val notesTop = dataTop + AttendanceSheetBuilder.ROWS_PER_PAGE * dataRowH + 6.64f
            val lineH = 9.84f
            fillRect(44.52f, notesTop, tableRight + 0.66f - 44.52f, lineH, Color(0xFFEEF2F8))
            fillRect(44.52f, notesTop + lineH, tableRight + 0.66f - 44.52f, lineH, Color(0xFFEEF2F8))
            fillRect(33.6f, notesTop, 3f, lineH * 2, Color(0xFF001F5B))

            fun drawMixed(startX: Float, baseline: Float, segments: List<Pair<Boolean, String>>) {
                var x = startX
                for ((bold, text) in segments) {
                    val p = paint(8.5f, bold, if (bold) navy else Color(0xFF1A1A1A), Paint.Align.LEFT)
                    canvas.drawText(text, x, baseline, p)
                    x += p.measureText(text)
                }
            }

            drawMixed(
                45.96f, notesTop + 7.6f,
                listOf(
                    true to "NOTES:  M",
                    false to " = Adult Men (36yrs & Above)     ",
                    true to "W",
                    false to " = Adult Women (36yrs & above)     ",
                    true to "YA",
                    false to " = Young Adult (MEN & WOMEN 23-35yrs old)"
                )
            )
            drawMixed(
                45.96f, notesTop + lineH + 7.6f,
                listOf(
                    true to "KKB",
                    false to " = Young People (13-22yrs old)     ",
                    true to "KIDS",
                    false to " = Children (3-12yrs old)     ",
                    true to "FT",
                    false to " = First Timer     ",
                    true to "VISIT",
                    false to " = Visitors"
                )
            )
    }
}
}
