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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.QrScanResult
import ph.jiln.attendance.data.QrScanStatus
import ph.jiln.attendance.data.QrTokens
import java.util.concurrent.Executors

private data class ScanBanner(
    val status: QrScanStatus,
    val title: String,
    val message: String
)

private const val RESCAN_DEBOUNCE_MS = 2_500L

/**
 * Full-screen door scanner. Each recognized JILN QR code marks that person
 * present for [gatheringUuid] (never toggles off), beeps/vibrates, and shows
 * a brief result banner. The same code rescanned within a few seconds is
 * ignored so a held-up card does not spam; a later rescan correctly reports
 * "Already present". People without a card keep using manual search.
 * [gatheringTitle] is shown in the header/banners; falls back to the date.
 */
@Composable
fun ScanQrScreen(
    viewModel: AppViewModel,
    gatheringUuid: String,
    gatheringTitle: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val gatherings by viewModel.gatherings.collectAsState()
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
    var lastPayload by remember { mutableStateOf<String?>(null) }
    var lastScanAt by remember { mutableLongStateOf(0L) }
    var processing by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    fun feedbackFor(status: QrScanStatus) {
        when (status) {
            QrScanStatus.PRESENT -> {
                toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            QrScanStatus.ALREADY_PRESENT -> {
                toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            }
            QrScanStatus.INACTIVE, QrScanStatus.UNKNOWN -> {
                toneGenerator.startTone(ToneGenerator.TONE_PROP_NACK, 180)
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
    }

    fun showResult(result: QrScanResult) {
        val name = result.memberName
        banner = when (result.status) {
            QrScanStatus.PRESENT -> ScanBanner(
                result.status,
                "Present${name?.let { " — $it" } ?: ""}",
                "Marked present for $headerLabel."
            )
            QrScanStatus.ALREADY_PRESENT -> ScanBanner(
                result.status,
                "Already present${name?.let { " — $it" } ?: ""}",
                "Already marked for $headerLabel. Nothing changed."
            )
            QrScanStatus.INACTIVE -> ScanBanner(
                result.status,
                "Card inactive${name?.let { " — $it" } ?: ""}",
                "This member is archived, so they were not marked."
            )
            QrScanStatus.UNKNOWN -> ScanBanner(
                result.status,
                "Card not recognized",
                "This QR code is not a current JILN member card. Ask if they have a newer card, or mark them by search."
            )
        }
        feedbackFor(result.status)
    }

    fun handlePayload(payload: String) {
        val token = QrTokens.tokenFromPayload(payload)
        if (token == null) {
            // Distinguish a misread JILN code (looks like ours but the token
            // was garbled/unreadable) from a genuinely foreign QR code, so
            // ushers know to re-aim instead of treating it as a wrong card.
            val looksLikeJiln = payload.trim().startsWith(QrTokens.PAYLOAD_PREFIX)
            android.util.Log.i(
                "JILN-QRSCAN",
                "unreadable payload (jilnLike=$looksLikeJiln, length=${payload.length})"
            )
            if (looksLikeJiln) {
                banner = ScanBanner(
                    QrScanStatus.UNKNOWN,
                    "Card could not be read clearly",
                    "This looks like a JILN card but the code was garbled. Hold the card steady in the frame, closer and straight on, then try again."
                )
                feedbackFor(QrScanStatus.UNKNOWN)
            } else {
                showResult(QrScanResult(QrScanStatus.UNKNOWN))
            }
            return
        }
        processing = true
        viewModel.scanQrInGathering(token, gatheringUuid) { result ->
            android.util.Log.i("JILN-QRSCAN", "scan result: ${result.status}")
            processing = false
            showResult(result)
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
                if (raw != null && !processing) {
                    val now = SystemClock.elapsedRealtime()
                    val isSameCard = raw == lastPayload && now - lastScanAt < RESCAN_DEBOUNCE_MS
                    if (!isSameCard) {
                        lastPayload = raw
                        lastScanAt = now
                        handlePayload(raw)
                    }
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
                    camera = provider.bindToLifecycle(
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

        // Top bar: back, date, torch.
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
            if (hasPermission) {
                IconButton(
                    onClick = {
                        val enable = !torchOn
                        runCatching { camera?.cameraControl?.enableTorch(enable) }
                        torchOn = enable
                    }
                ) {
                    Icon(
                        if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = if (torchOn) "Turn flash off" else "Turn flash on",
                        tint = Color.White
                    )
                }
            }
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
            }
        }

        // Result / instruction banner.
        val currentBanner = banner
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clip(RoundedCornerShape(20.dp))
                .background(
                    when (currentBanner?.status) {
                        QrScanStatus.PRESENT -> Color(0xFF14532D)
                        QrScanStatus.ALREADY_PRESENT -> Color(0xFFF4EBC4)
                        QrScanStatus.INACTIVE, QrScanStatus.UNKNOWN ->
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
                        QrScanStatus.INACTIVE, QrScanStatus.UNKNOWN ->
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
                        QrScanStatus.INACTIVE, QrScanStatus.UNKNOWN ->
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        null -> Color(0xFFB8C4D6)
                    },
                    maxLines = 3
                )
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
