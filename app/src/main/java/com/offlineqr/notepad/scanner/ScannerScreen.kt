package com.offlineqr.notepad.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.offlineqr.notepad.data.NotepadFormatter
import com.offlineqr.notepad.data.NotepadRepository
import com.offlineqr.notepad.data.SaveStatus
import com.offlineqr.notepad.data.ScannedEntry
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

sealed interface ScanBannerState {
    data object Idle : ScanBannerState
    data class Saved(val entry: ScannedEntry, val syncedPublic: Boolean) : ScanBannerState
    data class Duplicate(val existingEntry: ScannedEntry) : ScanBannerState
    data class PendingManualSave(val detected: DetectedBarcode) : ScanBannerState
}

@Composable
fun ScannerScreen(
    repository: NotepadRepository,
    onOpenNotepad: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val entries by repository.entries.collectAsState()
    val autoSaveEnabled by repository.autoSaveEnabled.collectAsState()
    val skipDuplicates by repository.skipDuplicatesEnabled.collectAsState()
    val feedbackEnabled by repository.feedbackEnabled.collectAsState()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var isTorchOn by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var bannerState by remember { mutableStateOf<ScanBannerState>(ScanBannerState.Idle) }
    var bannerNonce by remember { mutableStateOf(0) }

    // Auto-hide saved / duplicate confirmation banner after 4.5 seconds
    LaunchedEffect(bannerNonce, bannerState) {
        if (bannerState is ScanBannerState.Saved || bannerState is ScanBannerState.Duplicate) {
            delay(4500L)
            bannerState = ScanBannerState.Idle
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionPrompt(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) }
        )
        return
    }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        BarcodeAnalyzer(
            isPausedProvider = { isPaused || bannerState is ScanBannerState.PendingManualSave },
            onBarcodeDetected = { detected ->
                ContextCompat.getMainExecutor(context).execute {
                    if (repository.autoSaveEnabled.value) {
                        val result = repository.addEntry(detected.rawValue, detected.formatLabel)
                        when (result.status) {
                            SaveStatus.SAVED -> {
                                if (repository.feedbackEnabled.value) {
                                    FeedbackHelper.notifyScanSaved(context)
                                }
                                result.entry?.let {
                                    bannerState = ScanBannerState.Saved(it, result.syncedToPublicDocuments)
                                    bannerNonce++
                                }
                            }

                            SaveStatus.DUPLICATE_SKIPPED -> {
                                result.entry?.let {
                                    bannerState = ScanBannerState.Duplicate(it)
                                    bannerNonce++
                                }
                            }

                            SaveStatus.EMPTY_IGNORED -> Unit
                        }
                    } else {
                        if (repository.feedbackEnabled.value) {
                            FeedbackHelper.notifyScanSaved(context)
                        }
                        bannerState = ScanBannerState.PendingManualSave(detected)
                    }
                }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            cameraExecutor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Live CameraX Preview
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                        val resolutionSelector = ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1280, 720),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                )
                            )
                            .build()

                        val imageAnalysis = ImageAnalysis.Builder()
                            .setResolutionSelector(resolutionSelector)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also {
                                it.setAnalyzer(cameraExecutor, analyzer)
                            }

                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis
                        )
                        boundCamera = camera
                    } catch (_: Exception) {
                        // Camera binding failed on emulator or restricted device
                    }
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Scanner viewfinder cutout + animated laser line
        ScannerViewfinderOverlay(
            isPaused = isPaused,
            isSavedFlash = bannerState is ScanBannerState.Saved
        )

        // Top controls bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xCC0F172A)
                ) {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = onOpenNotepad)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(Color(0xFF34D399), CircleShape)
                        )
                        Column {
                            Text(
                                text = "অফলাইন • সেভ: ${NotepadFormatter.toBengaliDigits(entries.size)}টি",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "ডেভেলপার রমজান • developeramjan",
                                color = Color(0xFF99F6E4),
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = if (isTorchOn) Color(0xFF14B8A6) else Color(0xCC0F172A)
                    ) {
                        IconButton(onClick = {
                            val next = !isTorchOn
                            isTorchOn = next
                            boundCamera?.cameraControl?.enableTorch(next)
                        }) {
                            Icon(
                                imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = "ফ্ল্যাশলাইট",
                                tint = Color.White
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (isPaused) Color(0xFFF59E0B) else Color(0xCC0F172A)
                    ) {
                        IconButton(onClick = { isPaused = !isPaused }) {
                            Icon(
                                imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (isPaused) "চালু করুন" else "বিরতি",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Quick mode chips (Auto-Save & Duplicate Filter)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = autoSaveEnabled,
                    onClick = { repository.setAutoSave(!autoSaveEnabled) },
                    label = {
                        Text(
                            text = if (autoSaveEnabled) "অটো সেভ: চালু" else "ম্যানুয়াল সেভ",
                            fontSize = 12.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color(0xB30F172A),
                        labelColor = Color.White,
                        selectedContainerColor = Color(0xDD0F766E),
                        selectedLabelColor = Color.White
                    )
                )

                FilterChip(
                    selected = skipDuplicates,
                    onClick = { repository.setSkipDuplicates(!skipDuplicates) },
                    label = {
                        Text(
                            text = if (skipDuplicates) "ডুপ্লিকেট বাদ: চালু" else "সব সেভ হবে",
                            fontSize = 12.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color(0xB30F172A),
                        labelColor = Color.White,
                        selectedContainerColor = Color(0xDD1E40AF),
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Bottom live confirmation banner & recent serial strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Instant confirmation banner right over the scanner!
            AnimatedVisibility(
                visible = bannerState !is ScanBannerState.Idle,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut()
            ) {
                when (val state = bannerState) {
                    is ScanBannerState.Saved -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF065F46)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF6EE7B7),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "হ্যাঁ, লিংক সেভ হয়েছে!",
                                            color = Color.White,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "সিরিয়াল #${NotepadFormatter.toBengaliDigits(state.entry.serial)} • নোটপ্যাডে সংরক্ষিত",
                                            color = Color(0xFFA7F3D0),
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0x33000000),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${state.entry.serial}. ${state.entry.content}",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            repository.deleteBySerial(state.entry.serial)
                                            analyzer.resetCooldown()
                                            bannerState = ScanBannerState.Idle
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = null,
                                            tint = Color(0xFFFDE68A),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("বাদ দিন", color = Color(0xFFFDE68A), fontSize = 12.sp)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(onClick = onOpenNotepad) {
                                        Text(
                                            "নোটপ্যাড দেখুন →",
                                            color = Color(0xFF6EE7B7),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is ScanBannerState.Duplicate -> {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF92400E)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = Color(0xFFFDE68A),
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "এই লিংকটি আগেই সেভ করা আছে (সিরিয়াল #${NotepadFormatter.toBengaliDigits(state.existingEntry.serial)})",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = state.existingEntry.content,
                                        color = Color(0xFFFEF3C7),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    is ScanBannerState.PendingManualSave -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xEE0F172A)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${state.detected.formatLabel} পাওয়া গেছে:",
                                    color = Color(0xFF5EEAD4),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = state.detected.rawValue,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            analyzer.resetCooldown()
                                            bannerState = ScanBannerState.Idle
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("বাতিল", color = Color.White)
                                    }
                                    Button(
                                        onClick = {
                                            val result = repository.addEntry(
                                                state.detected.rawValue,
                                                state.detected.formatLabel
                                            )
                                            when (result.status) {
                                                SaveStatus.SAVED -> {
                                                    if (feedbackEnabled) {
                                                        FeedbackHelper.notifyScanSaved(context)
                                                    }
                                                    result.entry?.let {
                                                        bannerState = ScanBannerState.Saved(
                                                            it,
                                                            result.syncedToPublicDocuments
                                                        )
                                                        bannerNonce++
                                                    }
                                                }

                                                SaveStatus.DUPLICATE_SKIPPED -> {
                                                    result.entry?.let {
                                                        bannerState = ScanBannerState.Duplicate(it)
                                                        bannerNonce++
                                                    }
                                                }

                                                SaveStatus.EMPTY_IGNORED -> {
                                                    bannerState = ScanBannerState.Idle
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF059669)
                                        ),
                                        modifier = Modifier.weight(1.4f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Save,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("নোটপ্যাডে সেভ করুন", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    ScanBannerState.Idle -> Unit
                }
            }

            // Compact live helper bar when Idle
            if (bannerState is ScanBannerState.Idle) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xB80F172A),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isPaused) {
                                "স্ক্যানিং বিরতিতে আছে — চালু করতে প্লে বাটন চাপুন"
                            } else if (autoSaveEnabled) {
                                "যেকোনো QR কোড বা বারকোড ধরুন — অটো সিরিয়ালে নোটপ্যাডে সেভ হবে"
                            } else {
                                "QR বা বারকোড ধরুন, তারপর 'নোটপ্যাডে সেভ করুন' বাটন চাপুন"
                            },
                            color = Color.White,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val latest = entries.lastOrNull()
                        if (latest != null) {
                            Text(
                                text = "সর্বশেষ সেভ: ${latest.serial}. ${latest.content}",
                                color = Color(0xFF99F6E4),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenNotepad)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerViewfinderOverlay(
    isPaused: Boolean,
    isSavedFlash: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanLine")
    val lineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lineProgress"
    )

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
        val boxSize = size.minDimension * 0.68f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2.2f
        val right = left + boxSize
        val bottom = top + boxSize

        // Dimmed backdrop around scan frame
        drawRect(color = Color(0x88000000))

        // Clear viewfinder cutout
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(boxSize, boxSize),
            cornerRadius = CornerRadius(24f, 24f),
            blendMode = BlendMode.Clear
        )

        val borderColor = when {
            isSavedFlash -> Color(0xFF34D399)
            isPaused -> Color(0xFFF59E0B)
            else -> Color(0xFF2DD4BF)
        }

        // Subtle outer border
        drawRoundRect(
            color = borderColor.copy(alpha = 0.45f),
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(boxSize, boxSize),
            cornerRadius = CornerRadius(24f, 24f),
            style = Stroke(width = 3f)
        )

        // Bright corner brackets
        val cornerLen = boxSize * 0.14f
        val stroke = 9f
        // Top-left
        drawLine(borderColor, Offset(left, top + cornerLen), Offset(left, top), stroke, StrokeCap.Round)
        drawLine(borderColor, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Round)
        // Top-right
        drawLine(borderColor, Offset(right - cornerLen, top), Offset(right, top), stroke, StrokeCap.Round)
        drawLine(borderColor, Offset(right, top), Offset(right, top + cornerLen), stroke, StrokeCap.Round)
        // Bottom-left
        drawLine(borderColor, Offset(left, bottom - cornerLen), Offset(left, bottom), stroke, StrokeCap.Round)
        drawLine(borderColor, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Round)
        // Bottom-right
        drawLine(borderColor, Offset(right - cornerLen, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
        drawLine(borderColor, Offset(right, bottom), Offset(right, bottom - cornerLen), stroke, StrokeCap.Round)

        // Animated laser line while active
        if (!isPaused) {
            val laserY = top + 18f + (boxSize - 36f) * lineProgress
            drawLine(
                color = borderColor.copy(alpha = 0.85f),
                start = Offset(left + 16f, laserY),
                end = Offset(right - 16f, laserY),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CameraPermissionPrompt(
    onRequestPermission: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Text(
                    text = "ক্যামেরার অনুমতি প্রয়োজন",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "অফলাইনে QR কোড ও বারকোড স্ক্যান করে আপনার ফোনের নোটপ্যাডে সিরিয়াল অনুযায়ী সেভ করার জন্য ক্যামেরা ব্যবহার করা হবে। এই অ্যাপটি ১০০% অফলাইন এবং কোনো ইন্টারনেট ব্যবহার করে না।",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("ক্যামেরা অনুমতি দিন", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
