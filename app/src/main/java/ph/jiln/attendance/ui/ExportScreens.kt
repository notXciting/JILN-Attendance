package ph.jiln.attendance.ui

import java.io.File
import java.io.FileOutputStream
import android.content.Context
import ph.jiln.attendance.export.SheetRenderer
import androidx.core.content.FileProvider
import androidx.compose.material.icons.filled.Print
import android.print.PrintManager
import android.print.PrintDocumentInfo
import android.print.PrintDocumentAdapter
import android.print.PrintAttributes
import android.print.PageRange
import android.os.ParcelFileDescriptor
import android.os.CancellationSignal
import android.os.Bundle
import android.content.Intent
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
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import ph.jiln.attendance.export.SheetSort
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
    /** Explicitly chosen ID-card members; null means every active member. */
    val qrSelectedMemberUuids: Set<String>? = null,
    val weeklyGatheringUuid: String? = null,
    /** Row order for monthly and weekly sheets. */
    val sheetSort: SheetSort = SheetSort.PROFILE,
    /** Print the grey "(removed)" mark after removed members' names. */
    val sheetShowRemovedLabel: Boolean = true
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(
    viewModel: AppViewModel,
    selection: ExportSelection,
    onSelectionChange: (ExportSelection) -> Unit,
    onPreview: (ExportPeriod) -> Unit,
    onChooseFolder: () -> Unit,
    onOpenReport: (ph.jiln.attendance.report.ReportKind) -> Unit = {},
    onOpenQrPreview: (QrExportSpec) -> Unit = {},
    onOpenQrImagePreview: (QrExportSpec) -> Unit = {},
    onOpenPulse: () -> Unit = {},
    onOpenPackets: () -> Unit = {}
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

    val weeklyDay = settings.weeklyServiceDay
    val weeklyDayName = DateUtils.dayName(weeklyDay)
    val sundays = remember(month, weeklyDay) { DateUtils.weeklyDaysOf(month, weeklyDay) }
    val weekSunday = selectedSunday?.takeIf { YearMonth.from(it) == month && it.dayOfWeek == weeklyDay }
        ?: sundays.first()
    // This phone serves one location.
    val locationUuid = locations.firstOrNull()?.uuid ?: SyncIds.mainChurchUuid
    val locationName = locations.firstOrNull()?.name
    val sundayTypeUuids = remember(gatheringTypes) {
        gatheringTypes.filter { it.isSundayService }.map { it.uuid }.toSet()
    }
    val weeklyGatheringOptions = remember(gatherings, locationUuid, weekSunday, sundayTypeUuids) {
        gatherings.filter {
            it.deletedAt == null && it.locationUuid == locationUuid &&
                it.dateEpochDay == weekSunday.toEpochDay() && it.typeUuid in sundayTypeUuids
        }
    }
    val selectedWeeklyGathering = selection.weeklyGatheringUuid
        ?.takeIf { id -> weeklyGatheringOptions.any { it.uuid == id } }
    // A weekly sheet has one attendance column, so "Most/Least attendance" has
    // no meaning there: switching to Weekly falls back to the profile order.
    val weeklyAttendanceSorts = setOf(SheetSort.ATTENDANCE, SheetSort.ATTENDANCE_FEWEST)
    val sheetSort = if (mode == ExportMode.MONTHLY) selection.sheetSort else
        selection.sheetSort.takeIf { it !in weeklyAttendanceSorts } ?: SheetSort.PROFILE
    val period = if (mode == ExportMode.MONTHLY) {
        ExportPeriod.Monthly(
            month, locationName, sort = sheetSort,
            showRemovedLabel = selection.sheetShowRemovedLabel
        )
    } else {
        ExportPeriod.Weekly(
            weekSunday, locationName, selectedWeeklyGathering, sort = sheetSort,
            showRemovedLabel = selection.sheetShowRemovedLabel
        )
    }
    // Seeded from the last loaded rows so returning from Preview keeps the
    // scroll position while fresh rows load in the background.
    var rows by remember { mutableStateOf(viewModel.cachedSheetRows(period) ?: emptyList()) }

    fun selectMonth(newMonth: YearMonth) {
        onSelectionChange(
            selection.copy(
                month = newMonth,
                sunday = DateUtils.defaultWeeklyDay(newMonth, settings.weeklyServiceDay)
            )
        )
    }

    LaunchedEffect(period, members.size, attendance.size) {
        rows = viewModel.loadSheetRows(period)
    }

    val pages = AttendanceSheetBuilder.pageCount(rows.size)
    val checkCount = rows.sumOf { it.attendedWeeks.size }
    val removedCount = remember(rows) { rows.count { it.isRemoved } }
    val groupCounts = remember(rows) {
        Profile.entries.map { profile -> profile to rows.count { it.profile == profile } }
            .filter { it.second > 0 }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)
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
            Spacer(Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ExportSection.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selection.section,
                    onClick = { onSelectionChange(selection.copy(section = option)) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ExportSection.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                        inactiveContentColor = MaterialTheme.colorScheme.primary
                    ),
                    icon = {},
                    label = {
                        Text(
                            option.label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }
        }

        // ID cards keeps its Export button pinned above the bottom bar: the
        // panel owns a scrolling area plus a fixed footer, so the button never
        // covers content. The other sections stay one scrolling column.
        if (selection.section == ExportSection.QR_CARDS) {
            QrCardsExportPanel(
                viewModel = viewModel,
                selection = selection,
                onSelectionChange = onSelectionChange,
                onChooseFolder = onChooseFolder,
                onPreview = onOpenQrPreview,
                onOpenQrImagePreview = onOpenQrImagePreview,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScreenScrollState("export.${selection.section.name}"))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (selection.section == ExportSection.REPORTS) {
                    ReportsCatalog(onOpen = onOpenReport, weeklyDay = weeklyDay, onOpenPulse = onOpenPulse, onOpenPackets = onOpenPackets)
                } else {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ExportMode.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = option == mode,
                        onClick = {
                            val attendanceSorts = setOf(SheetSort.ATTENDANCE, SheetSort.ATTENDANCE_FEWEST)
                            val nextSort = if (option == ExportMode.WEEKLY && selection.sheetSort in attendanceSorts) {
                                SheetSort.PROFILE
                            } else selection.sheetSort
                            onSelectionChange(selection.copy(mode = option, sheetSort = nextSort))
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ExportMode.entries.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.primary
                        ),
                        icon = {},
                        label = { Text(option.label, style = MaterialTheme.typography.labelLarge) }
                    )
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
                MonthSelector(
                    label = DateUtils.formatMonthYear(month),
                    onPrevious = { selectMonth(month.minusMonths(1)) },
                    onNext = { selectMonth(month.plusMonths(1)) }
                )
                if (mode == ExportMode.WEEKLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (sunday in sundays) {
                            WeekPill(modifier = Modifier.weight(1f), dense = true,
                                caption = "Week ${DateUtils.weekColumn(sunday)}",
                                main = DateUtils.formatSheetWeekShort(sunday),
                                selected = sunday == weekSunday,
                                onClick = {
                                    onSelectionChange(
                                        selection.copy(sunday = sunday, weeklyGatheringUuid = null)
                                    )
                                }
                            )
                        }
                    }
                    if (weeklyGatheringOptions.size > 1) {
                        SectionLabel("$weeklyDayName service")
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (g in weeklyGatheringOptions) {
                                val label = g.title + (formatGatheringTime(g.timeMinutes).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
                                SelectableChip(label, selected = selectedWeeklyGathering == g.uuid) {
                                    onSelectionChange(selection.copy(weeklyGatheringUuid = g.uuid))
                                }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Sort rows")
                    // One horizontal row that scrolls sideways, so the four
                    // options never wrap onto a second line.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val attendanceSorts = setOf(SheetSort.ATTENDANCE, SheetSort.ATTENDANCE_FEWEST)
                        val sortOptions = if (mode == ExportMode.MONTHLY) SheetSort.entries.toList()
                        else SheetSort.entries.filter { it !in attendanceSorts }
                        for (option in sortOptions) {
                            SelectableChip(option.label, selected = sheetSort == option) {
                                onSelectionChange(selection.copy(sheetSort = option))
                            }
                        }
                    }
                    Text(
                        when (sheetSort) {
                            SheetSort.PROFILE -> "M, W, YA, KKB, KIDS, FT, VISIT — then name."
                            SheetSort.NAME -> "A to Z by name."
                            SheetSort.NAME_DESC -> "Z to A by name."
                            SheetSort.AGE -> "Oldest first; members without an age go last."
                            SheetSort.AGE_YOUNGEST -> "Youngest first; members without an age go last."
                            SheetSort.ATTENDANCE -> "Most ${weeklyDayName}s attended this month first, then name."
                            SheetSort.ATTENDANCE_FEWEST -> "Fewest ${weeklyDayName}s attended this month first, then name."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Show the \"(removed)\" label",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (selection.sheetShowRemovedLabel)
                                    "Removed members are marked in grey after their name on the sheet."
                                else
                                    "Removed members are listed like everyone else, without a mark.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = selection.sheetShowRemovedLabel,
                            onCheckedChange = { onSelectionChange(selection.copy(sheetShowRemovedLabel = it)) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        value = rows.size.toString(),
                        label = if (rows.size == 1) "member" else "members",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        value = pages.toString(),
                        label = if (pages == 1) "page" else "pages",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        value = checkCount.toString(),
                        label = if (mode == ExportMode.WEEKLY) "present" else "attendance records",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (groupCounts.isNotEmpty()) {
                    SectionLabel("By profile")
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for ((profile, count) in groupCounts) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProfileBadge(profile)
                                Text(count.toString(), style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Text(
                    if (mode == ExportMode.WEEKLY)
                        "Lists members present on the selected $weeklyDayName, including removed (Trash) members who were marked present and shown as \"(removed)\"."
                    else
                        "Lists members with at least one $weeklyDayName mark this month, including removed (Trash) members who attended and shown as \"(removed)\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (removedCount > 0) {
                    Text(
                        "Includes $removedCount removed ${if (removedCount == 1) "member" else "members"} kept from past attendance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (!settings.hasFolder) {
                StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "No export folder selected",
                    message = "Choose the folder where Backups and Exports subfolders will be created.",
                    icon = Icons.Filled.FolderOpen,
                    action = {
                        TextButton(onClick = onChooseFolder) {
                            Text("Choose", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                )
            } else {
                JilnCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(
                            icon = Icons.Filled.FolderOpen,
                            size = 40.dp,
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            tint = MaterialTheme.colorScheme.primary
                        )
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
            }

            val activeMemberCount = members.count { !it.isArchived && !it.isGuest }
            if (rows.isEmpty()) {
                StatusBanner(
                    tone = BannerTone.INFO,
                    title = if (activeMemberCount == 0) "No members to export" else "Nothing to export yet",
                    message = if (activeMemberCount == 0) {
                        "Add members in the Members tab first — a sheet lists the members who attended this period, so Export stays off until there is someone to list."
                    } else {
                        "No member has attendance recorded for this period. Mark attendance or pick another month or week to export a sheet."
                    }
                )
            }

            // One button: the sheet preview shows every page first and its own
            // footer button writes the DOCX, so nothing is saved unseen.
            JilnPrimaryButton(
                text = if (busy) "Preparing…" else "Preview & export DOCX",
                icon = if (busy) null else Icons.Filled.Visibility,
                enabled = !busy && rows.isNotEmpty(),
                onClick = { onPreview(period) },
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                "The exported file uses your original sheet: same logo, 13×8.5 inch landscape page, colors, WEEK/ATTENDANCE and PROFILE columns, and NOTES footer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
                }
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
    val scope = rememberCoroutineScope()
    val busy by viewModel.busy.collectAsState()
    var preparedPdf by remember(period) { mutableStateOf<ByteArray?>(null) }
    var shareDraft by remember(period) { mutableStateOf<ShareDraft?>(null) }
    var savedName by remember(period) { mutableStateOf<String?>(null) }

    var rows by remember { mutableStateOf<List<SheetRow>>(emptyList()) }
    LaunchedEffect(period) {
        rows = viewModel.loadSheetRows(period)
    }
    val pages = remember(rows) { AttendanceSheetBuilder.chunkPages(rows) }
    val pagerState = rememberPagerState(pageCount = { pages.size })

    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }

    fun printSheet() {
        scope.launch {
            val bytes = preparedPdf ?: runCatching { viewModel.sheetPdfBytes(period) }.getOrNull() ?: return@launch
            preparedPdf = bytes
            val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return@launch
            manager.print(
                period.fileName.removeSuffix(".docx") + ".pdf",
                SheetPrintAdapter(bytes, pages.size),
                PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.NA_LETTER)
                    .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
            )
        }
    }

    fun shareSheet() {
        scope.launch {
            val docx = viewModel.sheetShareFile(period) ?: return@launch
            // The print PDF shows the same sheet, so it stands in for the Word file in the preview.
            val previewPdf = runCatching {
                val bytes = preparedPdf ?: viewModel.sheetPdfBytes(period).also { preparedPdf = it }
                File(docx.parentFile, docx.name.removeSuffix(".docx") + "_preview.pdf").apply {
                    parentFile?.mkdirs()
                    writeBytes(bytes)
                }
            }.getOrNull()
            shareDraft = ShareDraft.Document(
                file = docx,
                mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                subject = docx.name,
                note = "Page 1 of the sheet is shown. The shared file is a Word document with the same table.",
                previewFile = previewPdf
            )
        }
    }

    DocumentPreviewScaffold(
        title = period.fileName,
        onBack = onBack,
        pageCount = pages.size,
        pagerState = pagerState,
        pageWidth = 936f,
        pageHeight = 612f,
        caption = savedName?.let { "Saved: $it" } ?: "File: ${period.fileName}",
        topActions = {
            IconButton(onClick = { printSheet() }, enabled = rows.isNotEmpty() && !busy) {
                Icon(
                    Icons.Filled.Print,
                    contentDescription = "Print sheet",
                    tint = if (rows.isNotEmpty() && !busy) Color.White else JilnColors.ChromeDisabled
                )
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JilnColors.Chrome)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { shareSheet() },
                    enabled = rows.isNotEmpty() && !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(JilnTokens.Radius.lg),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                Button(
                    onClick = { viewModel.export(period) { fileName -> savedName = fileName } },
                    enabled = !busy && rows.isNotEmpty(),
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(JilnTokens.Radius.lg),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSecondary, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        if (busy) "Exporting…" else "Export DOCX",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    ) { page ->
        val pageRows = pages.getOrElse(page) { emptyList() }
        val startNumber = page * AttendanceSheetBuilder.ROWS_PER_PAGE + 1
        SheetCanvas(
            rows = pageRows,
            period = period,
            startNumber = startNumber,
            logoBitmap = logoBitmap,
            modifier = Modifier.fillMaxSize()
        )
    }
    shareDraft?.let { draft ->
        SharePreviewDialog(
            draft = draft,
            title = "Share sheet preview",
            chooserTitle = "Share attendance sheet",
            onDismiss = { shareDraft = null }
        )
    }
}

/** Print adapter that hands the platform the same sheet PDF the preview draws. */
private class SheetPrintAdapter(
    private val bytes: ByteArray,
    private val pageCount: Int
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        val info = PrintDocumentInfo.Builder("JILN_Attendance_Sheet.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount.coerceAtLeast(1))
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        try {
            FileOutputStream(destination!!.fileDescriptor).use { out -> out.write(bytes) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}

// ---------------------------------------------------------------------------
// Sheet drawing - mirrors the DOCX measurements (936 x 612 pt page)
// ---------------------------------------------------------------------------

@Composable
private fun SheetCanvas(
    rows: List<SheetRow>,
    period: ExportPeriod,
    startNumber: Int,
    logoBitmap: android.graphics.Bitmap?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        SheetRenderer.drawPage(
            canvas = drawContext.canvas.nativeCanvas,
            widthPx = size.width,
            rows = rows,
            period = period,
            startNumber = startNumber,
            logo = logoBitmap
        )
    }
}

