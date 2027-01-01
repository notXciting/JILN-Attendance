package ph.jiln.attendance.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.export.QrCardImageWriter
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrCardSelection
import ph.jiln.attendance.export.QrExportSpec

/**
 * Full-screen preview of the one-PNG-per-member ID card export. Each page is
 * rendered with [QrCardImageWriter.writeCard] - the same writer the export
 * uses - so what is swiped through here is the image that gets saved. The
 * export only runs from the footer button on this screen.
 */
@Composable
fun QrImagePreviewScreen(
    viewModel: AppViewModel,
    spec: QrExportSpec,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val busy by viewModel.busy.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val locations by viewModel.locations.collectAsState()
    val cardLocationName = (locations.firstOrNull { it.deletedAt == null }
        ?: locations.firstOrNull())?.name ?: ""

    var cards by remember(spec) { mutableStateOf<List<Pair<Person, String>>>(emptyList()) }
    var selected by remember(spec) { mutableStateOf<List<Person>>(emptyList()) }
    var loaded by remember(spec) { mutableStateOf(false) }
    var savedMessage by remember(spec) { mutableStateOf<String?>(null) }

    LaunchedEffect(spec) {
        cards = runCatching { viewModel.loadQrCards(spec) }.getOrDefault(emptyList())
        selected = runCatching { viewModel.loadQrMembers(spec) }.getOrDefault(emptyList())
        savedMessage = null
        loaded = true
    }
    // Selected people with no usable QR code: the export skips them and the
    // screen says who, so it never looks like a full export.
    val missing = remember(cards, selected) { QrCardSelection.withoutToken(selected, cards) }
    val missingLabel = if (missing.isEmpty()) "" else
        missing.take(4).joinToString(", ") { it.name } +
            (if (missing.size > 4) " +${missing.size - 4} more" else "")
    val logoBitmap = remember {
        runCatching {
            context.assets.open("logo_embedded.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    val pageCount = cards.size
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val currentIndex = if (pageCount == 0) 0 else pagerState.currentPage.coerceIn(0, pageCount - 1)
    val currentName = cards.getOrNull(currentIndex)?.first?.name ?: ""
    val imageCountLabel = "$pageCount PNG image${if (pageCount == 1) "" else "s"}"
    val hasCards = loaded && pageCount > 0

    Column(
        Modifier
            .fillMaxSize()
            .background(JilnColors.Chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // --- Top bar -------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            Text(
                text = "${spec.layout.label} preview",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (hasCards) {
                Text(
                    text = "${currentIndex + 1} / $pageCount",
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = JilnColors.ChromeMuted,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
        }

        // --- Cards ---------------------------------------------------------
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when {
                !loaded -> CircularProgressIndicator(color = Color.White)
                pageCount == 0 -> Text(
                    text = if (selected.isNotEmpty()) "None of the selected members has a usable QR code."
                    else "No active members to print.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp)
                )
                else -> HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    pageSpacing = 16.dp,
                    verticalAlignment = Alignment.CenterVertically
                ) { page ->
                    val card = cards.getOrNull(page)
                    if (card != null) {
                        QrCardImagePage(
                            person = card.first,
                            token = card.second,
                            layout = spec.layout,
                            logo = logoBitmap,
                            locationName = cardLocationName
                        )
                    }
                }
            }
        }

        // --- Caption + hint ------------------------------------------------
        if (hasCards) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Card ${currentIndex + 1} of $pageCount \u00B7 $currentName",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Swipe to see the next card",
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted,
                    textAlign = TextAlign.Center
                )
            }
        }

        // --- Export footer -------------------------------------------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JilnColors.Chrome)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val saved = savedMessage
            if (saved != null) {
                Text(
                    text = "Saved $saved - find it in the Exports subfolder" +
                        (settings.folderName?.let { " of $it" } ?: " you selected") + ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            } else if (hasCards && !settings.hasFolder) {
                Text(
                    text = "Choose an export folder in Export first - the PNG images are saved in its Exports subfolder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted,
                    textAlign = TextAlign.Center
                )
            }
            if (missing.isNotEmpty()) {
                Text(
                    text = "No working QR for ${missing.size} member${if (missing.size == 1) "" else "s"}: " +
                        "$missingLabel \u2014 regenerate their QR code in Member detail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
            if (hasCards) {
                Text(
                    text = "One PNG per member \u00B7 ${spec.layout.label} layout \u00B7 same image the export saves",
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted,
                    textAlign = TextAlign.Center
                )
            }
            Button(
                onClick = {
                    viewModel.exportQrCardImages(spec) { folderName ->
                        savedMessage = "$folderName/ ($imageCountLabel)"
                    }
                },
                enabled = !busy && hasCards && settings.hasFolder,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(JilnTokens.Radius.lg),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Text(
                    text = if (busy) "Exporting\u2026" else "Export $imageCountLabel",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

/** One card page: the PNG bytes the export writes, decoded and shown as-is. */
@Composable
private fun QrCardImagePage(
    person: Person,
    token: String,
    layout: QrCardLayout,
    logo: Bitmap?,
    locationName: String
) {
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        person.uuid,
        token,
        layout,
        logo,
        locationName
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching { QrCardImageWriter.writeCard(person, token, layout, logo, locationName) }
                .getOrNull()
                ?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        }
    }
    val ratio = layout.cardWidthPt / layout.cardHeightPt
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val fittedWidth = minOf(maxWidth, maxHeight * ratio)
        val cardWidth = fittedWidth
        val cardHeight = fittedWidth / ratio
        Box(
            modifier = Modifier
                .size(cardWidth, cardHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "ID card for ${person.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = JilnColors.ChromeMuted,
                    strokeWidth = 2.dp
                )
            }
        }
    }
}
