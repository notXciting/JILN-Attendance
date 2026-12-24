package ph.jiln.attendance.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrCardPdfWriter
import ph.jiln.attendance.export.QrCardPainter
import ph.jiln.attendance.export.QrCardSelection
import ph.jiln.attendance.export.QrExportSpec
import java.io.FileOutputStream
import java.time.LocalDate
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll

// ---------------------------------------------------------------------------
// ID cards panel (inside the Export tab when "ID cards" is selected)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun QrCardsExportPanel(
    viewModel: AppViewModel,
    selection: ExportSelection,
    onSelectionChange: (ExportSelection) -> Unit,
    onChooseFolder: () -> Unit,
    onPreview: (QrExportSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val members by viewModel.members.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val busy by viewModel.busy.collectAsState()

    var lastExported by remember { mutableStateOf<String?>(null) }
    var showExportConfirm by remember { mutableStateOf(false) }
    var showImageConfirm by remember { mutableStateOf(false) }
    var showMemberPicker by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showLayoutSheet by remember { mutableStateOf(false) }
    var lostCardExpanded by remember { mutableStateOf(false) }
    var memberQuery by remember { mutableStateOf("") }

    val spec = QrExportSpec(
        layout = selection.qrLayout,
        profileFilter = selection.qrProfileFilter,
        memberUuids = selection.qrSelectedMemberUuids,
        asOf = LocalDate.now()
    )
    val activeMembers = remember(members) { members.filter { !it.isArchived && it.deletedAt == null } }
    val profileCounts = remember(activeMembers) {
        Profile.entries.associateWith { profile -> activeMembers.count { it.hasProfile(profile) } }
    }
    val profileMembers = remember(activeMembers, spec.profileFilter) {
        activeMembers.filter { spec.profileFilter == null || it.hasProfile(spec.profileFilter) }
    }
    val chosenIds = selection.qrSelectedMemberUuids
    val selectedCount = if (chosenIds == null) profileMembers.size else profileMembers.count { it.uuid in chosenIds }
    fun toggleMember(uuid: String) {
        val current = chosenIds ?: activeMembers.map { it.uuid }.toSet()
        val next = if (uuid in current) current - uuid else current + uuid
        onSelectionChange(selection.copy(qrSelectedMemberUuids = next))
    }
    val selectedMembers = remember(members, spec) { QrCardSelection.select(members, spec) }
    val pages = spec.layout.pageCount(selectedMembers.size)
    val layouts = QrCardLayout.entries.toList()
    // With five or more layouts the stacked radio cards get long, so the
    // picker moves behind a single "Layout" row + bottom sheet instead.
    val useLayoutSheet = layouts.size >= 5
    val profileSummary = selection.qrProfileFilter?.let { "${it.code} — ${it.title}" } ?: "All profiles"
    val memberSummary = if (selectedMembers.isEmpty()) {
        "No members selected"
    } else {
        "${selectedMembers.size} member${if (selectedMembers.size == 1) "" else "s"}, " +
            "$pages page${if (pages == 1) "" else "s"}"
    }

    Column(modifier.fillMaxSize()) {
        // Scrollable content: the settings and the preview entry point. The
        // pinned Export footer is a sibling below, so it never covers content.
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Members scan their card at the door. Anyone without one can be marked by hand.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // ---- Layout ------------------------------------------------------
            if (useLayoutSheet) {
                JilnCard(padding = 0.dp) {
                    SettingsRow(
                        icon = Icons.Filled.Description,
                        title = "Layout",
                        subtitle = "${spec.layout.label} · ${spec.layout.sizeLabel}",
                        onClick = { showLayoutSheet = true }
                    )
                }
            } else {
                SectionLabel("Layout", Modifier.padding(start = 4.dp, top = 4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (layout in layouts) {
                        QrLayoutRadioCard(
                            layout = layout,
                            selected = selection.qrLayout == layout,
                            onClick = { onSelectionChange(selection.copy(qrLayout = layout)) }
                        )
                    }
                }
            }

            // ---- Who to print -------------------------------------------------
            JilnCard(padding = 0.dp) {
                SettingsRow(
                    icon = Icons.Filled.People,
                    title = "Profile",
                    subtitle = "$profileSummary · ${profileMembers.size} member${if (profileMembers.size == 1) "" else "s"}",
                    onClick = { showProfileSheet = true }
                )
                SettingsRowDivider()
                SettingsRow(
                    icon = Icons.Filled.PersonAdd,
                    title = "Choose members",
                    subtitle = "$selectedCount of ${profileMembers.size} selected",
                    onClick = {
                        memberQuery = ""
                        showMemberPicker = true
                    }
                )
            }

            // ---- Lost a card? ---------------------------------------------------
            JilnCard(padding = 0.dp) {
                LostCardRow(expanded = lostCardExpanded, onToggle = { lostCardExpanded = !lostCardExpanded })
            }

            // ---- Saving to ------------------------------------------------------
            SectionLabel("Saving to", Modifier.padding(start = 4.dp, top = 4.dp))
            if (!settings.hasFolder) {
                StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "No export folder selected",
                    message = "Choose the folder where Backups and Exports subfolders will be created. Preview, share and print still work without one.",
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
                            Text(
                                "${settings.folderName ?: "Selected folder"}/Exports",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "PDF, printouts and PNG images are saved here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ---- Preview cards ---------------------------------------------------
            JilnSecondaryButton(
                text = "Preview cards",
                icon = Icons.Filled.Visibility,
                enabled = selectedMembers.isNotEmpty(),
                onClick = { onPreview(spec) },
                modifier = Modifier.fillMaxWidth()
            )

            JilnSecondaryButton(
                text = "Export PNG images (one per member)",
                icon = Icons.Filled.Description,
                enabled = !busy && selectedMembers.isNotEmpty() && settings.hasFolder,
                onClick = { showImageConfirm = true },
                modifier = Modifier.fillMaxWidth()
            )

            if (lastExported != null) {
                StatusBanner(
                    tone = BannerTone.SUCCESS,
                    title = "Exported successfully",
                    message = "${lastExported!!} — find it in the Exports subfolder" +
                        (settings.folderName?.let { " of $it" } ?: " you selected") + "."
                )
            }
        }

        // ---- Pinned Export footer (above the bottom navigation) ----------------
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
        ) {
            Text(
                memberSummary,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            JilnPrimaryButton(
                text = if (busy) "Preparing…" else "Export ${spec.layout.label} PDF",
                icon = if (busy) null else Icons.Filled.Share,
                enabled = !busy && selectedMembers.isNotEmpty() && settings.hasFolder,
                onClick = { showExportConfirm = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    if (showMemberPicker) {
        val listed = profileMembers.filter {
            memberQuery.isBlank() || it.name.contains(memberQuery.trim(), ignoreCase = true)
        }
        val chosen = chosenIds ?: activeMembers.map { it.uuid }.toSet()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showMemberPicker = false },
            title = { Text("Choose members", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = memberQuery,
                        onValueChange = { memberQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search members…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$selectedCount of ${profileMembers.size} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            onSelectionChange(selection.copy(qrSelectedMemberUuids = listed.map { it.uuid }.toSet()))
                        }) { Text("Select all") }
                        TextButton(onClick = {
                            onSelectionChange(selection.copy(qrSelectedMemberUuids = emptySet()))
                        }) { Text("Clear") }
                    }
                    if (listed.isEmpty()) {
                        Text(
                            "No members match.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(listed, key = { it.uuid }) { member ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { toggleMember(member.uuid) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = member.uuid in chosen,
                                        onCheckedChange = { toggleMember(member.uuid) }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(member.name, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            member.profileDisplayCode,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMemberPicker = false }) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showExportConfirm) {
        ConfirmDialog(
            title = "Export ${spec.layout.label.lowercase()}?",
            message = "This PDF encodes each member's current QR code. If you regenerate a member's QR code later, their printed card or sticker will stop working and should be reprinted.",
            confirmLabel = "Export PDF",
            onConfirm = {
                showExportConfirm = false
                viewModel.exportQrCards(spec) { fileName -> lastExported = fileName }
            },
            onDismiss = { showExportConfirm = false }
        )
    }

    if (showImageConfirm) {
        ConfirmDialog(
            title = "Export ${spec.layout.label.lowercase()} as images?",
            message = "This saves one PNG image for each of the ${selectedMembers.size} selected member${if (selectedMembers.size == 1) "" else "s"} into one folder in Exports/. Each image has the same ${spec.layout.label.lowercase()} layout as the PDF, and carries the member's current QR code — regenerating their QR code later makes the old image stop working.",
            confirmLabel = "Export PNG images",
            onConfirm = {
                showImageConfirm = false
                viewModel.exportQrCardImages(spec) { folderName ->
                    lastExported = "$folderName/ (${selectedMembers.size} image${if (selectedMembers.size == 1) "" else "s"})"
                }
            },
            onDismiss = { showImageConfirm = false }
        )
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
                    "Counts include active members only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SheetRadioRow(
                    label = "All profiles",
                    count = activeMembers.size,
                    selected = selection.qrProfileFilter == null,
                    onClick = {
                        onSelectionChange(selection.copy(qrProfileFilter = null))
                        showProfileSheet = false
                    }
                )
                for (profile in Profile.entries) {
                    SheetRadioRow(
                        label = "${profile.code} — ${profile.title}",
                        count = profileCounts[profile] ?: 0,
                        selected = selection.qrProfileFilter == profile,
                        onClick = {
                            onSelectionChange(selection.copy(qrProfileFilter = profile))
                            showProfileSheet = false
                        }
                    )
                }
            }
        }
    }

    if (showLayoutSheet) {
        ModalBottomSheet(onDismissRequest = { showLayoutSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Layout", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                for (layout in layouts) {
                    QrLayoutRadioCard(
                        layout = layout,
                        selected = selection.qrLayout == layout,
                        onClick = {
                            onSelectionChange(selection.copy(qrLayout = layout))
                            showLayoutSheet = false
                        }
                    )
                }
            }
        }
    }
}

/** Full-width radio card for one print layout: shape glyph, name, size + per page. */
@Composable
private fun QrLayoutRadioCard(layout: QrCardLayout, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(JilnTokens.Radius.lg)
    val highlighted = selected
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
            )
            .border(
                if (highlighted) 2.dp else 1.dp,
                if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape
            )
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QrLayoutGlyph(layout, active = highlighted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                layout.label,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
            Text(
                "${layout.sizeText} · ${layout.perPage} per page",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline
            )
        )
    }
}

/** Small shape icon hinting at a layout's arrangement on the page. */
@Composable
private fun QrLayoutGlyph(layout: QrCardLayout, active: Boolean) {
    val container = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant
    val ink = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(JilnTokens.Radius.sm))
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(26.dp)) {
            val strokeWidth = 1.4.dp.toPx()
            val stroke = Stroke(width = strokeWidth)
            when (layout) {
                QrCardLayout.WALLET -> {
                    // Wide ID card with a header band line.
                    val top = size.height * 0.22f
                    val h = size.height * 0.56f
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(0f, top),
                        size = Size(size.width, h),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                        style = stroke
                    )
                    drawLine(
                        color = ink,
                        start = Offset(2.dp.toPx(), top + h * 0.28f),
                        end = Offset(size.width - 2.dp.toPx(), top + h * 0.28f),
                        strokeWidth = strokeWidth
                    )
                }
                QrCardLayout.ID_CARD_30 -> {
                    // Small card with a filled header bar.
                    val top = size.height * 0.30f
                    val h = size.height * 0.40f
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(size.width * 0.08f, top),
                        size = Size(size.width * 0.84f, h),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = stroke
                    )
                    drawRect(
                        color = ink,
                        topLeft = Offset(size.width * 0.16f, top + h * 0.18f),
                        size = Size(size.width * 0.68f, h * 0.22f)
                    )
                }
                QrCardLayout.STICKER -> {
                    // Horizontal strip with a side bar and a QR square.
                    val top = size.height * 0.36f
                    val h = size.height * 0.28f
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(size.width * 0.05f, top),
                        size = Size(size.width * 0.9f, h),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = stroke
                    )
                    drawRect(
                        color = ink,
                        topLeft = Offset(size.width * 0.10f, top + h * 0.2f),
                        size = Size(h * 0.55f, h * 0.6f)
                    )
                }
                else -> {
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(size.width * 0.1f, size.height * 0.25f),
                        size = Size(size.width * 0.8f, size.height * 0.5f),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                        style = stroke
                    )
                }
            }
        }
    }
}

/** One option inside a bottom sheet: radio dot, label and optional count/detail. */
@Composable
private fun SheetRadioRow(
    label: String,
    count: Int? = null,
    detail: String? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(JilnTokens.Radius.md))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline
            )
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (count != null) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Collapsible "Lost a card?" note: one compact row, expands to the full text. */
@Composable
private fun LostCardRow(expanded: Boolean, onToggle: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(
                icon = Icons.Filled.Refresh,
                container = MaterialTheme.colorScheme.surfaceVariant,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "Lost a card?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Hide details" else "Show details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier.padding(start = 74.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "Printed cards carry each member's current QR code.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "If a member loses their card, regenerate their QR code in Member detail — the old card will stop working and a new one should be printed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// QR cards preview (Letter, pinch zoom, page swipe) + share / print / export
// ---------------------------------------------------------------------------

@Composable
fun QrCardsPreviewScreen(
    viewModel: AppViewModel,
    spec: QrExportSpec,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val busy by viewModel.busy.collectAsState()

    var members by remember(spec) { mutableStateOf<List<Pair<Person, String>>>(emptyList()) }
    var loaded by remember(spec) { mutableStateOf(false) }
    LaunchedEffect(spec) {
        members = viewModel.loadQrCards(spec)
        loaded = true
    }
    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    val locations by viewModel.locations.collectAsState()
    val cardLocationName = (locations.firstOrNull { it.deletedAt == null }
        ?: locations.firstOrNull())?.name ?: ""
    val painter = remember(members, spec, logoBitmap, cardLocationName) {
        QrCardPainter(members, spec.layout, logoBitmap, cardLocationName)
    }
    val pageCount = painter.pageCount()
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val hasCards = loaded && members.isNotEmpty()

    DocumentPreviewScaffold(
        title = spec.fileName,
        onBack = onBack,
        pageCount = pageCount,
        pagerState = pagerState,
        pageWidth = QrCardPainter.PAGE_WIDTH,
        pageHeight = QrCardPainter.PAGE_HEIGHT,
        showLoading = !loaded,
        emptyMessage = if (loaded && members.isEmpty()) "No active members to print." else null,
        caption = "File: ${spec.fileName}",
        topActions = {
            IconButton(
                onClick = {
                    val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    manager?.print(
                        spec.fileName,
                        QrPrintAdapter(members, spec, logoBitmap, cardLocationName),
                        PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.NA_LETTER)
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                            .build()
                    )
                },
                enabled = hasCards
            ) {
                Icon(
                    Icons.Filled.Print,
                    contentDescription = "Print cards",
                    tint = if (hasCards) Color.White else JilnColors.ChromeDisabled
                )
            }
            IconButton(
                onClick = {
                    viewModel.prepareQrShare(spec) { file, _ ->
                        if (file != null) {
                            runCatching {
                                val uri = FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", file
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, spec.fileName)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share cards"))
                            }
                        }
                    }
                },
                enabled = hasCards && !busy
            ) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = "Share cards",
                    tint = if (hasCards) Color.White else JilnColors.ChromeDisabled
                )
            }
        },
        footerAction = {
            Button(
                onClick = { viewModel.exportQrCards(spec) },
                enabled = !busy && hasCards,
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
        Canvas(Modifier.fillMaxSize()) {
            val scale = size.width / QrCardPainter.PAGE_WIDTH
            withTransform({ scale(scale, scale, Offset.Zero) }) {
                painter.drawPage(drawContext.canvas.nativeCanvas, page)
            }
        }
    }
}


/** Print adapter: renders the same PDF bytes the export writes. */
private class QrPrintAdapter(
    private val cards: List<Pair<Person, String>>,
    private val spec: QrExportSpec,
    private val logo: Bitmap?,
    private val locationName: String = ""
) : PrintDocumentAdapter() {

    private var pdfBytes: ByteArray? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        val painter = QrCardPainter(cards, spec.layout, logo, locationName)
        val info = PrintDocumentInfo.Builder(spec.fileName)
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
        val bytes = pdfBytes ?: QrCardPdfWriter.write(cards, spec.layout, logo, locationName).also { pdfBytes = it }
        try {
            FileOutputStream(destination!!.fileDescriptor).use { out -> out.write(bytes) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}
