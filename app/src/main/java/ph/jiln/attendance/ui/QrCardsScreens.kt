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

// ---------------------------------------------------------------------------
// ID cards panel (inside the Export tab when "ID cards" is selected)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QrCardsExportPanel(
    viewModel: AppViewModel,
    selection: ExportSelection,
    onSelectionChange: (ExportSelection) -> Unit,
    onChooseFolder: () -> Unit,
    onPreview: (QrExportSpec) -> Unit
) {
    val members by viewModel.members.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val busy by viewModel.busy.collectAsState()

    var lastExported by remember { mutableStateOf<String?>(null) }
    var showExportConfirm by remember { mutableStateOf(false) }
    var showImageConfirm by remember { mutableStateOf(false) }
    var showMemberPicker by remember { mutableStateOf(false) }
    var memberQuery by remember { mutableStateOf("") }

    val spec = QrExportSpec(
        layout = selection.qrLayout,
        profileFilter = selection.qrProfileFilter,
        memberUuids = selection.qrSelectedMemberUuids,
        asOf = LocalDate.now()
    )
    val activeMembers = remember(members) { members.filter { !it.isArchived && it.deletedAt == null } }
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

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Print a QR card or sticker for each active member. Members scan their card at the door to be marked present — first-timers, visitors, and anyone without a card can still be marked by hand.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SettingsCard {
            Text(
                "Layout",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (layout in QrCardLayout.entries) {
                    FilterChip(
                        selected = selection.qrLayout == layout,
                        onClick = { onSelectionChange(selection.copy(qrLayout = layout)) },
                        label = { Text("${layout.label} · ${layout.sizeLabel}") },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Profile (optional)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selection.qrProfileFilter == null,
                    onClick = { onSelectionChange(selection.copy(qrProfileFilter = null)) },
                    label = { Text("All profiles") },
                    shape = RoundedCornerShape(12.dp)
                )
                for (profile in Profile.entries) {
                    FilterChip(
                        selected = selection.qrProfileFilter == profile,
                        onClick = { onSelectionChange(selection.copy(qrProfileFilter = profile)) },
                        label = { Text("${profile.code} — ${profile.title}") },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "${selectedMembers.size} active member${if (selectedMembers.size == 1) "" else "s"} · " +
                    "$pages page${if (pages == 1) "" else "s"} · ${spec.layout.perPage} per page",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "File name: ${spec.fileName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Choose members",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "$selectedCount of ${profileMembers.size} selected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        memberQuery = ""
                        showMemberPicker = true
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Choose", fontWeight = FontWeight.Bold) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "Printed cards carry each member's current QR code.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "If a member loses their card, regenerate their QR code in Member detail — the old card will stop working and a new one should be printed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("No export folder selected", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Choose the folder where Backups and Exports subfolders will be created. Preview, share and print still work without one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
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
            onClick = { onPreview(spec) },
            enabled = selectedMembers.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            Icon(Icons.Filled.Visibility, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Preview cards", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }

        Button(
            onClick = { showExportConfirm = true },
            enabled = !busy && selectedMembers.isNotEmpty() && settings.hasFolder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Preparing…", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Export ${spec.layout.label} PDF",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        OutlinedButton(
            onClick = { showImageConfirm = true },
            enabled = !busy && selectedMembers.isNotEmpty() && settings.hasFolder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            Icon(Icons.Filled.Description, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                "Export PNG images (one per member)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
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
    val scope = rememberCoroutineScope()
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

    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(Size.Zero) }

    fun applyZoom(targetZoom: Float, focal: Offset, viewport: Size) {
        val (newZoom, newPan) = PreviewZoomMath.zoomAround(
            zoom, panOffset, targetZoom, focal, viewport,
            QrCardPainter.PAGE_WIDTH, QrCardPainter.PAGE_HEIGHT
        )
        zoom = newZoom
        panOffset = newPan
    }

    fun resetZoom() {
        zoom = 1f
        panOffset = Offset.Zero
    }

    LaunchedEffect(pagerState.currentPage) { resetZoom() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF22304D))
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
                spec.fileName,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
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
                enabled = loaded && members.isNotEmpty()
            ) {
                Icon(
                    Icons.Filled.Print, contentDescription = "Print cards",
                    tint = if (loaded && members.isNotEmpty()) Color.White else Color.Gray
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
                enabled = loaded && members.isNotEmpty() && !busy
            ) {
                Icon(
                    Icons.Filled.Share, contentDescription = "Share cards",
                    tint = if (loaded && members.isNotEmpty()) Color.White else Color.Gray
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
                            val pageW = QrCardPainter.PAGE_WIDTH
                            val pageH = QrCardPainter.PAGE_HEIGHT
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
            if (!loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else if (members.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No active members to print.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        modifier = Modifier.padding(24.dp)
                    )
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
                        val fit = minOf(maxWidth.value / QrCardPainter.PAGE_WIDTH, maxHeight.value / QrCardPainter.PAGE_HEIGHT)
                        val wDp = (QrCardPainter.PAGE_WIDTH * fit).dp
                        val hDp = (QrCardPainter.PAGE_HEIGHT * fit).dp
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
                                val scale = size.width / QrCardPainter.PAGE_WIDTH
                                withTransform({ scale(scale, scale, Offset.Zero) }) {
                                    painter.drawPage(drawContext.canvas.nativeCanvas, page)
                                }
                            }
                        }
                    }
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
                    onClick = { viewModel.exportQrCards(spec) },
                    enabled = !busy && loaded && members.isNotEmpty(),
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
                            pagerState.animateScrollToPage(
                                (pagerState.currentPage + 1).coerceAtMost((pageCount - 1).coerceAtLeast(0))
                            )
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
