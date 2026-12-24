package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared full-screen document preview chrome used by the attendance sheet
 * preview, the report preview and the QR cards preview: dark chrome, title
 * bar with zoom controls and optional actions, a fit-to-viewport page with
 * pinch/pan/double-tap zoom and page swiping, and a page footer with
 * previous/next controls and an optional center action (e.g. Export PDF).
 *
 * [content] draws the page itself inside the already-fitted, already-zoomed
 * white page box; [pageWidth] and [pageHeight] are the page's own units (the
 * preview painters' coordinate space).
 */
@Composable
fun DocumentPreviewScaffold(
    title: String,
    onBack: () -> Unit,
    pageCount: Int,
    pagerState: PagerState,
    pageWidth: Float,
    pageHeight: Float,
    topActions: @Composable RowScope.() -> Unit = {},
    footerAction: (@Composable () -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
    /** Optional one-line caption under the page, e.g. the file name. */
    caption: String? = null,
    showLoading: Boolean = false,
    emptyMessage: String? = null,
    /** Optional pinned bar below the footer (e.g. Export / Print / Share). */
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable (page: Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(Size.Zero) }

    fun applyZoom(targetZoom: Float, focal: Offset, viewport: Size) {
        val (newZoom, newPan) = PreviewZoomMath.zoomAround(
            zoom, panOffset, targetZoom, focal, viewport, pageWidth, pageHeight
        )
        zoom = newZoom
        panOffset = newPan
    }

    fun resetZoom() {
        zoom = 1f
        panOffset = Offset.Zero
    }

    LaunchedEffect(pagerState.currentPage) { resetZoom() }

    fun zoomBy(factor: Float) {
        val centre = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        applyZoom(zoom * factor, centre, viewportSize)
    }

    val canZoomOut = zoom > 1.01f
    val canZoomIn = zoom < PreviewZoomMath.MAX_ZOOM - 0.01f
    val pageCountSafe = pageCount.coerceAtLeast(1)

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
                .background(JilnColors.Chrome)
                .zIndex(1f)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            topActions()
            IconButton(onClick = { zoomBy(1f / 1.3f) }, enabled = canZoomOut) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = "Zoom out",
                    tint = if (canZoomOut) Color.White else JilnColors.ChromeDisabled
                )
            }
            TextButton(onClick = { resetZoom() }) {
                Text(
                    text = "${(zoom * 100).roundToInt()}%",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            IconButton(onClick = { zoomBy(1.3f) }, enabled = canZoomIn) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "Zoom in",
                    tint = if (canZoomIn) Color.White else JilnColors.ChromeDisabled
                )
            }
        }

        // --- Viewport ------------------------------------------------------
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
                .pointerInput(pageWidth, pageHeight) {
                    awaitEachGesture {
                        awaitFirstDown(pass = PointerEventPass.Initial)
                        var event = awaitPointerEvent(PointerEventPass.Initial)
                        while (event.changes.any { it.pressed }) {
                            val viewport = Size(size.width.toFloat(), size.height.toFloat())
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange.isFinite() && (zoomChange != 1f || panChange != Offset.Zero)) {
                                    val centroid = event.calculateCentroid()
                                    val (newZoom, zoomPan) = PreviewZoomMath.zoomAround(
                                        zoom, panOffset, zoom * zoomChange, centroid, viewport, pageWidth, pageHeight
                                    )
                                    zoom = newZoom
                                    panOffset = PreviewZoomMath.panBy(zoomPan, zoom, panChange, viewport, pageWidth, pageHeight)
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    val newPan = PreviewZoomMath.panBy(panOffset, zoom, panChange, viewport, pageWidth, pageHeight)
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
            if (showLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                }
            } else if (emptyMessage != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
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
                        val fit = minOf(maxWidth.value / pageWidth, maxHeight.value / pageHeight)
                        val wDp = (pageWidth * fit).dp
                        val hDp = (pageHeight * fit).dp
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
                            content(page)
                        }
                    }
                }
            }
            overlay()
        }

        // --- Footer --------------------------------------------------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JilnColors.Chrome)
                .zIndex(1f)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (pageCount in 2..12) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until pageCount) {
                        val active = i == pagerState.currentPage
                        Box(
                            Modifier
                                .size(if (active) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(if (active) JilnColors.GoldLight else JilnColors.ChromeDisabled)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (caption != null) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = JilnColors.ChromeMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = "Page ${pagerState.currentPage + 1} of $pageCountSafe · " +
                    if (zoom > 1.01f) "Drag to pan · Double-tap to fit"
                    else if (pageCountSafe > 1) "Swipe to change page · Pinch to zoom"
                    else "Pinch to zoom · Double-tap to fit",
                style = MaterialTheme.typography.bodySmall,
                color = JilnColors.ChromeMuted,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
            Spacer(Modifier.height(4.dp))
            // One-page previews have nothing to navigate: no arrows, just the action.
            if (pageCountSafe > 1 || footerAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasPrev = pagerState.currentPage > 0
                    val hasNext = pagerState.currentPage < pageCountSafe - 1
                    if (pageCountSafe > 1) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                                }
                            },
                            enabled = hasPrev
                        ) {
                            Icon(
                                Icons.Filled.ChevronLeft,
                                contentDescription = "Previous page",
                                tint = if (hasPrev) Color.White else JilnColors.ChromeDisabled
                            )
                        }
                    }
                    if (footerAction != null) {
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                            footerAction()
                        }
                    } else if (pageCountSafe > 1) {
                        Spacer(Modifier.weight(1f))
                    }
                    if (pageCountSafe > 1) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage + 1).coerceAtMost(pageCountSafe - 1)
                                    )
                                }
                            },
                            enabled = hasNext
                        ) {
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = "Next page",
                                tint = if (hasNext) Color.White else JilnColors.ChromeDisabled
                            )
                        }
                    }
                }
            }
        }
        if (bottomBar != null) {
            bottomBar()
        }
    }
}
