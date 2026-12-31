package ph.jiln.attendance.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportPainter

/**
 * Preview for the event list exports (PDF / CSV / XLSX). Every format is
 * chosen and saved from this screen - the gathering list never exports a file
 * without showing the list first. PDF paints the pages as they will print;
 * CSV and XLSX hold the same table the preview shows.
 */
@Composable
fun EventListPreviewScreen(
    viewModel: AppViewModel,
    gatheringUuid: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val busy by viewModel.busy.collectAsState()

    var document by remember(gatheringUuid) { mutableStateOf<ReportDocument?>(null) }
    var loaded by remember(gatheringUuid) { mutableStateOf(false) }
    var format by remember(gatheringUuid) { mutableStateOf(ReportFormat.PDF) }
    var savedName by remember(gatheringUuid) { mutableStateOf<String?>(null) }

    LaunchedEffect(gatheringUuid) {
        document = runCatching { viewModel.loadEventList(gatheringUuid) }.getOrNull()
        savedName = null
        loaded = true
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
    val currentDocument = document
    val title = currentDocument?.title?.takeIf { it.isNotBlank() } ?: "Event list"

    DocumentPreviewScaffold(
        title = title,
        onBack = onBack,
        pageCount = pageCount,
        pagerState = pagerState,
        pageWidth = painter?.pageWidth ?: ReportPainter.PAGE_WIDTH,
        pageHeight = painter?.pageHeight ?: ReportPainter.PAGE_HEIGHT,
        showLoading = !loaded || painter == null,
        emptyMessage = if (loaded && currentDocument == null) {
            "Could not build this event list."
        } else null,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JilnColors.Chrome)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Format",
                        style = MaterialTheme.typography.labelMedium,
                        color = JilnColors.ChromeMuted
                    )
                    for (option in ReportFormat.entries) {
                        SelectableChip(
                            text = option.name,
                            selected = option == format,
                            onClick = {
                                format = option
                                savedName = null
                            }
                        )
                    }
                }
                Text(
                    text = if (format == ReportFormat.PDF) {
                        "The pages above are the report exactly as the PDF will save it."
                    } else {
                        "The preview shows the report content; the ${format.name} file contains the same table."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted
                )
                val saved = savedName
                if (saved != null) {
                    Text(
                        text = "Saved: $saved",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
                Button(
                    onClick = {
                        viewModel.exportEventList(gatheringUuid, format) { fileName ->
                            savedName = fileName
                        }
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
                        text = if (busy) "Exporting\u2026" else "Export ${format.name}",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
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
}
