package ph.jiln.attendance.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.DecodedQr
import ph.jiln.attendance.data.DoorLog
import ph.jiln.attendance.data.QrScanEngine
import ph.jiln.attendance.data.QrScanResult
import ph.jiln.attendance.data.QrScanStatus
import ph.jiln.attendance.data.ScanGate
import java.util.concurrent.Executors

private data class ScanBanner(
    val status: QrScanStatus,
    val title: String,
    val message: String
)

/**
 * Full-screen door scanner (Scanner 2.0). Continuous checking-in: every
 * recognized JILN card marks that person present for [gatheringUuid] (never
 * toggles off) and is added to the "Checked in" list with its time. The same
 * card held in front of the lens is debounced by [ScanGate]; a later rescan
 * calmly reports "Already present · 10:42 AM" and changes nothing. The last
 * scan that marked someone present can be undone. [gatheringTitle] is shown
 * in the header/banners; falls back to the date. "New here" opens the fast
 * visitor form for this gathering. People without a card keep using manual
 * search.
 */
@Composable
fun ScanQrScreen(
    viewModel: AppViewModel,
    gatheringUuid: String,
    gatheringTitle: String? = null,
    onNewVisitor: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val gatherings by viewModel.gatherings.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: AppSettings()
    val soundOn = settings.doorSound
    val hapticsOn = settings.doorHaptics
    val gathering = gatherings.firstOrNull { it.uuid == gatheringUuid }
    val targetDate = gathering?.let { DateUtils.fromEpochDay(it.dateEpochDay) }
    val headerLabel = gatheringTitle
        ?: gathering?.title
        ?: targetDate?.let { DateUtils.formatDisplay(it) }
        ?: "This gathering"

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var deniedOnce by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (!granted) {
            deniedOnce = true
            val activity = context as? Activity
            permanentlyDenied = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // A door phone stays awake while the scanner is on screen.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Scanner + feedback plumbing (created unconditionally, used only with permission).
    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }
    DisposableEffect(Unit) {
        onDispose { toneGenerator.release() }
    }

    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            barcodeScanner.close()
            analysisExecutor.shutdown()
        }
    }

    var banner by remember { mutableStateOf<ScanBanner?>(null) }
    var log by remember { mutableStateOf(DoorLog()) }
    var undoNote by remember { mutableStateOf<String?>(null) }
    val gate = remember { ScanGate() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var torchRestored by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var frontAvailable by remember { mutableStateOf(false) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    // The torch choice is remembered between visits to the door.
    LaunchedEffect(settings.doorTorch) {
        if (!torchRestored) {
            torchOn = settings.doorTorch
            torchRestored = true
        }
    }

    fun feedbackFor(status: QrScanStatus) {
        if (soundOn) {
            when (status) {
                QrScanStatus.PRESENT -> {
                    toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
                }
                QrScanStatus.ALREADY_PRESENT -> {
                    toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                }
                QrScanStatus.INACTIVE, QrScanStatus.EXPIRED, QrScanStatus.LOCKED, QrScanStatus.UNKNOWN -> {
                    toneGenerator.startTone(ToneGenerator.TONE_PROP_NACK, 180)
                }
            }
        }
        if (hapticsOn) {
            when (status) {
                QrScanStatus.PRESENT -> {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
                QrScanStatus.ALREADY_PRESENT -> {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                }
                QrScanStatus.INACTIVE, QrScanStatus.EXPIRED, QrScanStatus.LOCKED, QrScanStatus.UNKNOWN -> {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
            }
        }
    }

    fun showResult(result: QrScanResult, atMs: Long) {
        undoNote = null
        banner = ScanBanner(
            result.status,
            QrScanEngine.titleFor(result.status, result.memberName),
            QrScanEngine.messageFor(
                result.status,
                headerLabel,
                QrScanEngine.clockLabel(result.checkedInAt)
            )
        )
        // Every outcome about a person is listed; foreign codes are not.
        if (result.status != QrScanStatus.UNKNOWN) {
            log = log.record(
                personUuid = result.personUuid,
                name = result.memberName,
                status = result.status,
                atMs = atMs,
                checkedInAt = result.checkedInAt
            )
        }
        feedbackFor(result.status)
    }

    fun handlePayload(payload: String, atMs: Long) {
        when (val decoded = QrScanEngine.decode(payload)) {
            is DecodedQr.Token -> {
                viewModel.scanQrInGathering(decoded.token, gatheringUuid) { result ->
                    gate.done()
                    android.util.Log.i("JILN-QRSCAN", "scan result: ${result.status}")
                    showResult(result, atMs)
                }
            }
            DecodedQr.Garbled -> {
                gate.done()
                android.util.Log.i(
                    "JILN-QRSCAN",
                    "unreadable payload (jilnLike=true, length=${payload.length})"
                )
                undoNote = null
                banner = ScanBanner(
                    QrScanStatus.UNKNOWN,
                    "Card could not be read clearly",
                    "This looks like a JILN card but the code was garbled. Hold the card steady in the frame, closer and straight on, then try again."
                )
                feedbackFor(QrScanStatus.UNKNOWN)
            }
            DecodedQr.Foreign -> {
                gate.done()
                showResult(QrScanResult(QrScanStatus.UNKNOWN), atMs)
            }
        }
    }

    fun analyze(imageProxy: androidx.camera.core.ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                if (raw != null) {
                    val now = SystemClock.elapsedRealtime()
                    if (gate.offer(raw, now)) handlePayload(raw, System.currentTimeMillis())
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    LaunchedEffect(previewView, hasPermission, useFrontCamera) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                runCatching {
                    val provider = future.get()
                    val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                    else CameraSelector.DEFAULT_BACK_CAMERA
                    frontAvailable = runCatching {
                        provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    }.getOrDefault(false)
                    if (!provider.hasCamera(selector)) return@addListener
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(view.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(android.util.Size(1280, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy) } }
                    provider.unbindAll()
                    val bound = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    camera = bound
                    if (torchOn && bound.cameraInfo.hasFlashUnit()) {
                        runCatching { bound.cameraControl.enableTorch(true) }
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    fun undoLastScan() {
        val entry = log.lastUndoable ?: return
        val personUuid = entry.personUuid ?: return
        val checkedInAt = entry.checkedInAt ?: return
        viewModel.undoDoorScan(personUuid, gatheringUuid, checkedInAt) { removed ->
            if (removed) {
                log = log.withoutSeq(entry.seq)
                gate.forget()
                banner = null
                undoNote = "Removed ${entry.name ?: "the last person"}'s check-in. Their card can be scanned again."
            } else {
                undoNote = "That check-in was changed since the scan, so it was left as it is."
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (hasPermission) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }.also { previewView = it }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Viewfinder frame.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(260.dp)
                    .border(3.dp, JilnColors.Gold, RoundedCornerShape(24.dp))
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Camera permission needed",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (permanentlyDenied) {
                        "QR scanning needs the camera. Permission was declined — you can allow it in system Settings, or keep marking attendance by search."
                    } else {
                        "QR scanning needs the camera so an usher can scan member cards at the door. The camera is used only inside the app, offline."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                if (permanentlyDenied) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Open app settings", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Try again", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(if (deniedOnce) "Allow camera" else "Allow camera", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Back to manual attendance", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Top bar: back, date, torch, camera switch, close.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Scan QR",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1
                )
                Text(
                    headerLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB8C4D6),
                    maxLines = 1
                )
            }
            if (hasPermission && camera?.cameraInfo?.hasFlashUnit() != false) {
                IconButton(
                    onClick = {
                        val enable = !torchOn
                        runCatching { camera?.cameraControl?.enableTorch(enable) }
                        torchOn = enable
                        viewModel.setDoorTorch(enable)
                    }
                ) {
                    Icon(
                        if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = if (torchOn) "Turn flash off" else "Turn flash on",
                        tint = Color.White
                    )
                }
            }
            if (hasPermission && frontAvailable) {
                IconButton(onClick = { useFrontCamera = !useFrontCamera }) {
                    Icon(
                        Icons.Filled.Cameraswitch,
                        contentDescription = if (useFrontCamera) "Switch to back camera"
                        else "Switch to front camera",
                        tint = Color.White
                    )
                }
            }
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
            }
        }

        // Result banner, door session list and quick visitor capture, stacked
        // at the bottom above the camera preview.
        val currentBanner = banner
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        when (currentBanner?.status) {
                            QrScanStatus.PRESENT -> Color(0xFF14532D)
                            QrScanStatus.ALREADY_PRESENT -> Color(0xFFF4EBC4)
                            QrScanStatus.INACTIVE, QrScanStatus.EXPIRED, QrScanStatus.LOCKED, QrScanStatus.UNKNOWN ->
                                MaterialTheme.colorScheme.errorContainer
                            null -> Color.Black.copy(alpha = 0.65f)
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Column {
                    Text(
                        currentBanner?.title ?: "Point the camera at a member's QR card",
                        style = MaterialTheme.typography.titleMedium,
                        color = when (currentBanner?.status) {
                            QrScanStatus.PRESENT -> Color.White
                            QrScanStatus.ALREADY_PRESENT -> Color(0xFF6B5B00)
                            QrScanStatus.INACTIVE, QrScanStatus.EXPIRED, QrScanStatus.LOCKED, QrScanStatus.UNKNOWN ->
                                MaterialTheme.colorScheme.onErrorContainer
                            null -> Color.White
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                    Text(
                        currentBanner?.message
                            ?: "Scanning marks them present for this Sunday. No card? Go back and search their name.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (currentBanner?.status) {
                            QrScanStatus.PRESENT -> Color(0xFFD1FAE5)
                            QrScanStatus.ALREADY_PRESENT -> Color(0xFF6B5B00)
                            QrScanStatus.INACTIVE, QrScanStatus.EXPIRED, QrScanStatus.LOCKED, QrScanStatus.UNKNOWN ->
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            null -> Color(0xFFB8C4D6)
                        },
                        maxLines = 3
                    )
                }
            }

            // Door session list: live count, newest first, undo the last scan.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Checked in (${log.checkedInCount})",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (log.lastUndoable != null) {
                        TextButton(onClick = { undoLastScan() }) {
                            Icon(
                                Icons.Filled.Undo,
                                contentDescription = null,
                                tint = JilnColors.Gold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Undo last", color = JilnColors.Gold, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                undoNote?.let { note ->
                    Text(note, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1FAE5))
                }
                if (log.entries.isEmpty()) {
                    Text(
                        "Scans appear here as people come through the door.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB8C4D6)
                    )
                } else {
                    for (entry in log.newestFirst.take(4)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                entry.name ?: "Someone",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            val timeLabel = QrScanEngine.clockLabel(entry.checkedInAt ?: entry.atMs)
                            val label = if (entry.status == QrScanStatus.PRESENT && timeLabel != null) {
                                "Checked in · $timeLabel"
                            } else {
                                QrScanEngine.statusLabel(entry.status, entry.checkedInAt)
                            }
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.status == QrScanStatus.PRESENT) Color(0xFFD1FAE5)
                                else Color(0xFFB8C4D6),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Quick visitor capture: the fast guest form pre-set to this gathering.
            if (hasPermission) {
                OutlinedButton(
                    onClick = onNewVisitor,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.65f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New here? Add a first-timer or visitor", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}


/**
 * Reads the first QR payload from an image picked from the gallery.
 * The callback runs once on the main thread with null when no QR is found.
 */
internal fun decodeQrFromImage(context: Context, uri: Uri, onResult: (String?) -> Unit) {
    val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    )
    val image = try {
        InputImage.fromFilePath(context, uri)
    } catch (e: Exception) {
        scanner.close()
        onResult(null)
        return
    }
    scanner.process(image)
        .addOnSuccessListener { barcodes ->
            onResult(barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue)
        }
        .addOnFailureListener { onResult(null) }
        .addOnCompleteListener { scanner.close() }
}

/**
 * Full-screen camera dialog for importing an old member card. It returns the
 * first QR payload it reads, then closes. Used from Member detail.
 */
@Composable
fun QrImportScannerDialog(
    memberName: String,
    onPayload: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val barcodeScanner = remember {
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
            .let { BarcodeScanning.getClient(it) }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            barcodeScanner.close()
            analysisExecutor.shutdown()
        }
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var handled by remember { mutableStateOf(false) }

    fun analyze(imageProxy: androidx.camera.core.ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || handled) {
            imageProxy.close()
            return
        }
        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                if (raw != null && !handled) {
                    handled = true
                    onPayload(raw)
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    LaunchedEffect(previewView, hasPermission) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(view.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(android.util.Size(1280, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy) } }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            if (hasPermission) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }.also { previewView = it }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(260.dp)
                        .border(3.dp, JilnColors.Gold, RoundedCornerShape(24.dp))
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Camera permission needed",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "The camera is used only to read the member's old card, offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Allow camera", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Scan old QR code",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        "For $memberName",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB8C4D6),
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Text(
                    "Hold the member's old printed card or sticker inside the frame.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8C4D6)
                )
            }
        }
    }
}
