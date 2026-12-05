package com.imei.inventory.ui.dialogs

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

data class ScannedBarcodeResult(
    val primaryImei: String,
    val secondaryImei: String? = null,
    val eid: String? = null,
    val rawText: String,
    val isExplicitPrimary: Boolean = false
)

data class OcrLineInfo(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

data class BarcodeInfo(
    val rawValue: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

/**
 * Supermarket Barcode Scanner Sound & Haptic Manager.
 * Uses high-priority AudioTrack with pre-buffered 2850Hz pure PCM tone (70ms)
 * to replicate the exact, iconic retail cash counter barcode scanner chirp.
 */
object ScannerFeedbackHelper {
    private var supermarketBeepTrack: AudioTrack? = null

    init {
        try {
            val sampleRate = 44100
            val durationMs = 70 // 70ms crisp supermarket laser chirp
            val frequency = 2850.0 // 2850 Hz classic retail scanner pitch
            val numSamples = (sampleRate * durationMs) / 1000
            val buffer = ShortArray(numSamples)

            val attackSamples = (sampleRate * 0.003).toInt() // 3ms attack
            val decaySamples = (sampleRate * 0.006).toInt() // 6ms decay

            for (i in 0 until numSamples) {
                val envelope = when {
                    i < attackSamples -> i.toFloat() / attackSamples
                    i > numSamples - decaySamples -> (numSamples - i).toFloat() / decaySamples
                    else -> 1.0f
                }
                val angle = 2.0 * Math.PI * i * frequency / sampleRate
                buffer[i] = (Math.sin(angle) * Short.MAX_VALUE * 0.95f * envelope).toInt().toShort()
            }

            supermarketBeepTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(buffer.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            supermarketBeepTrack?.write(buffer, 0, buffer.size)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun playBeep() {
        try {
            supermarketBeepTrack?.let { track ->
                track.stop()
                track.reloadStaticData()
                track.play()
                return
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100).startTone(ToneGenerator.TONE_PROP_BEEP, 70)
        } catch (_: Exception) {}
    }

    fun vibrate(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(VibrationEffect.createOneShot(55, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(55)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

/**
 * Validates a 15-digit number against the international Luhn IMEI checksum algorithm.
 */
fun isValidLuhn(number: String): Boolean {
    if (number.length != 15 || !number.all { it.isDigit() }) return false
    var sum = 0
    for (i in 0 until 15) {
        var digit = number[i] - '0'
        if (i % 2 == 1) { // odd index: 1, 3, 5, 7, 9, 11, 13
            digit *= 2
            if (digit > 9) digit -= 9
        }
        sum += digit
    }
    return sum % 10 == 0
}

/**
 * Converts a 14-digit MEID into a 15-digit IMEI by calculating the matching Luhn check digit.
 */
fun meidToImei15(meid14: String): String {
    if (meid14.length != 14 || !meid14.all { it.isDigit() }) return meid14
    for (d in 0..9) {
        val candidate = meid14 + d
        if (isValidLuhn(candidate)) return candidate
    }
    return meid14
}

/**
 * STRICT Primary IMEI1-only Parser & Spatial Barcode Arbitrator.
 * Strictly captures ONLY Primary IMEI1.
 * Explicitly rejects and blacklists:
 * - IMEI2 / Secondary / eSIM / Digital SIM / Available SIM (same line, same row, or label above)
 * - EID / ICCID / SEID / UDID / ECID / Serial / Model / Part No
 * - Non-Luhn 15-digit numbers and >15-digit numbers
 */
private enum class LabelKind { PRIMARY, SECONDARY, NON_IMEI, MEID }

private data class DetectedLabel(
    val line: OcrLineInfo,
    val kind: LabelKind,
    val startIdx: Int
)

private val SECONDARY_LABEL_REGEX = Regex(
    """(?i)(?:^|[^a-z0-9])(IMEI\s*2|IMEI2|IMEI\s*\(2\)|2\.\s*IMEI|2nd\s*IMEI|Secondary(?:\s*IMEI)?|eSIM|Digital\s*SIM|Available\s*SIM)(?:[^a-z0-9]|$)"""
)
private val NON_IMEI_LABEL_REGEX = Regex(
    """(?i)(?:^|[^a-z0-9])(EID|ICCID|SEID|UDID|ECID|S\s*/?\s*N|Serial(?:\s*No\.?)?|Part\s*No\.?|Model(?:\s*No\.?)?|Wi-?Fi|Bluetooth)(?:[^a-z0-9]|$)"""
)
private val PRIMARY_LABEL_REGEX = Regex(
    """(?i)(?:^|[^a-z0-9])(Primary\s*IMEI|IMEI\s*1|IMEI1|IMEI\s*\(1\)|1\.\s*IMEI|IMEI)(?:[^a-z0-9]|$)"""
)
private val MEID_LABEL_REGEX = Regex(
    """(?i)(?:^|[^a-z0-9])MEID(?:[^a-z0-9]|$)"""
)
private val IMEI_NUMBER_TOKEN_REGEX = Regex(
    """(?<!\d)(?:\d{15}|\d{2}[\s.-]+\d{6}[\s.-]+\d{6}[\s.-]+\d|\d{6}[\s.-]+\d{6}[\s.-]+\d{3}|\d{3,5}[\s.-]+\d{3,6}[\s.-]+\d{3,6}[\s.-]+\d{1,3})(?!\d)"""
)
private val MEID_NUMBER_TOKEN_REGEX = Regex("""(?<!\d)\d{14}(?!\d)""")

private fun classifyLineLabels(line: OcrLineInfo): List<DetectedLabel> {
    val labels = mutableListOf<DetectedLabel>()
    val text = line.text

    for (m in SECONDARY_LABEL_REGEX.findAll(text)) {
        labels.add(DetectedLabel(line, LabelKind.SECONDARY, m.range.first))
    }
    for (m in NON_IMEI_LABEL_REGEX.findAll(text)) {
        labels.add(DetectedLabel(line, LabelKind.NON_IMEI, m.range.first))
    }
    for (m in PRIMARY_LABEL_REGEX.findAll(text)) {
        // Avoid matching "IMEI" inside an already-matched "IMEI2" / "IMEI 2" / "Secondary IMEI"
        val overlapsSecondary = labels.any {
            it.kind == LabelKind.SECONDARY &&
                m.range.first >= it.startIdx &&
                m.range.first <= it.startIdx + 16
        }
        if (!overlapsSecondary) {
            labels.add(DetectedLabel(line, LabelKind.PRIMARY, m.range.first))
        }
    }
    for (m in MEID_LABEL_REGEX.findAll(text)) {
        labels.add(DetectedLabel(line, LabelKind.MEID, m.range.first))
    }
    return labels.sortedBy { it.startIdx }
}

private fun findSpatialLabel(
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    allLabels: List<DetectedLabel>
): LabelKind? {
    if (allLabels.isEmpty() || (top == 0 && bottom == 0 && left == 0 && right == 0)) return null

    val targetCenterY = (top + bottom) / 2.0
    val targetHeight = (bottom - top).coerceAtLeast(20)

    var bestSameRowKind: LabelKind? = null
    var bestSameRowDist = Double.MAX_VALUE

    var bestAboveKind: LabelKind? = null
    var bestAboveDist = Double.MAX_VALUE

    for (lbl in allLabels) {
        val b = lbl.line
        if (b.top == 0 && b.bottom == 0 && b.left == 0 && b.right == 0) continue

        val lblHeight = (b.bottom - b.top).coerceAtLeast(20)
        val lblCenterY = (b.top + b.bottom) / 2.0
        val rowThreshold = maxOf(targetHeight, lblHeight, 20) * 0.85

        // Same horizontal row (label to the left of or overlapping target)
        val dy = kotlin.math.abs(targetCenterY - lblCenterY)
        if (dy <= rowThreshold && b.left <= right + 20) {
            val horizGap = (left - b.right).coerceAtLeast(0)
            val score = dy * 2.0 + horizGap
            if (score < bestSameRowDist) {
                bestSameRowDist = score
                bestSameRowKind = lbl.kind
            }
        }

        // Label immediately above target
        val verticalGap = top - b.bottom
        val horizOverlap = minOf(right, b.right) >= maxOf(left, b.left) - 80
        if (b.bottom <= top + 8 && verticalGap <= maxOf(lblHeight, 20) * 2.2 && horizOverlap) {
            val score = verticalGap.toDouble().coerceAtLeast(0.0)
            if (score < bestAboveDist) {
                bestAboveDist = score
                bestAboveKind = lbl.kind
            }
        }
    }

    return bestSameRowKind ?: bestAboveKind
}

fun extractPrimaryImeiFromFrame(
    ocrLines: List<OcrLineInfo>,
    barcodes: List<BarcodeInfo> = emptyList(),
    rawText: String = ocrLines.joinToString("\n") { it.text }
): ScannedBarcodeResult? {
    val forbiddenImeis = mutableSetOf<String>()

    data class OcrCandidate(
        val imei: String,
        val top: Int,
        val isExplicitPrimary: Boolean
    )

    val ocrCandidates = mutableListOf<OcrCandidate>()
    val meidFallbacks = mutableListOf<OcrCandidate>()
    val allLabels = ocrLines.flatMap { classifyLineLabels(it) }

    // Pass 1: Extract all valid 15-digit IMEIs and classify via same-line or spatial labels
    for (line in ocrLines) {
        val raw = line.text.trim()
        if (raw.isBlank()) continue

        val lineLabels = classifyLineLabels(line)
        val spatialKind by lazy {
            findSpatialLabel(
                line.left, line.top, line.right, line.bottom,
                allLabels.filter { it.line !== line }
            )
        }

        for (match in IMEI_NUMBER_TOKEN_REGEX.findAll(raw)) {
            val digits = match.value.filter { it.isDigit() }
            if (digits.length != 15 || !isValidLuhn(digits)) continue

            val precedingLabel = lineLabels.lastOrNull { it.startIdx <= match.range.first }?.kind
            val lineFallbackLabel = lineLabels.firstOrNull()?.kind
            val effectiveKind = precedingLabel ?: lineFallbackLabel ?: spatialKind

            when (effectiveKind) {
                LabelKind.SECONDARY, LabelKind.NON_IMEI -> {
                    forbiddenImeis.add(digits)
                }
                LabelKind.PRIMARY -> {
                    ocrCandidates.add(OcrCandidate(digits, line.top, isExplicitPrimary = true))
                }
                else -> {
                    ocrCandidates.add(OcrCandidate(digits, line.top, isExplicitPrimary = false))
                }
            }
        }

        // Check 14-digit MEID only when explicitly labeled MEID and not secondary/non-IMEI
        val lineHasMeid = lineLabels.any { it.kind == LabelKind.MEID } &&
            lineLabels.none { it.kind == LabelKind.SECONDARY || it.kind == LabelKind.NON_IMEI }
        if (lineHasMeid) {
            for (match in MEID_NUMBER_TOKEN_REGEX.findAll(raw)) {
                val converted = meidToImei15(match.value)
                if (converted.length == 15 && isValidLuhn(converted) && !forbiddenImeis.contains(converted)) {
                    meidFallbacks.add(OcrCandidate(converted, line.top, isExplicitPrimary = false))
                }
            }
        }
    }

    // Pass 2: Evaluate barcodes strictly (must be 15 digits, Luhn-valid, and NEVER secondary/forbidden)
    data class BarcodeCandidate(
        val imei: String,
        val top: Int,
        val isExplicitPrimary: Boolean
    )

    val validBarcodes = mutableListOf<BarcodeCandidate>()
    for (b in barcodes) {
        val clean = b.rawValue.filter { !it.isWhitespace() }
        if (clean.length != 15 || !clean.all { it.isDigit() } || !isValidLuhn(clean)) continue

        if (forbiddenImeis.contains(clean)) continue

        val spatialKind = findSpatialLabel(b.left, b.top, b.right, b.bottom, allLabels)
        if (spatialKind == LabelKind.SECONDARY || spatialKind == LabelKind.NON_IMEI) {
            forbiddenImeis.add(clean)
            continue
        }

        val ocrMarkedPrimary = ocrCandidates.any { it.imei == clean && it.isExplicitPrimary }
        validBarcodes.add(
            BarcodeCandidate(
                imei = clean,
                top = b.top,
                isExplicitPrimary = (spatialKind == LabelKind.PRIMARY || ocrMarkedPrimary)
            )
        )
    }

    val validOcrCandidates = ocrCandidates
        .filter { !forbiddenImeis.contains(it.imei) }
        .sortedBy { it.top }

    val filteredBarcodes = validBarcodes
        .filter { !forbiddenImeis.contains(it.imei) }
        .sortedBy { it.top }

    // Strict Priority:
    // 1. Barcode explicitly labeled IMEI / IMEI1 (or matching OCR's explicit IMEI1)
    val explicitPrimaryBarcode = filteredBarcodes.firstOrNull { it.isExplicitPrimary }
    if (explicitPrimaryBarcode != null) {
        return ScannedBarcodeResult(
            primaryImei = explicitPrimaryBarcode.imei,
            rawText = explicitPrimaryBarcode.imei,
            isExplicitPrimary = true
        )
    }

    // 2. OCR explicitly labeled IMEI / IMEI1 with valid Luhn (topmost)
    val explicitPrimaryOcr = validOcrCandidates.firstOrNull { it.isExplicitPrimary }
    if (explicitPrimaryOcr != null) {
        return ScannedBarcodeResult(
            primaryImei = explicitPrimaryOcr.imei,
            rawText = rawText,
            isExplicitPrimary = true
        )
    }

    // 3. Luhn-valid barcode not near IMEI2/Secondary/Non-IMEI (topmost)
    val anyValidBarcode = filteredBarcodes.firstOrNull()
    if (anyValidBarcode != null) {
        return ScannedBarcodeResult(
            primaryImei = anyValidBarcode.imei,
            rawText = anyValidBarcode.imei,
            isExplicitPrimary = false
        )
    }

    // 4. Unlabeled Luhn-valid OCR IMEI (prioritizing standard TAC prefixes, topmost)
    val tacOcr = validOcrCandidates.firstOrNull {
        it.imei.startsWith("35") || it.imei.startsWith("01") || it.imei.startsWith("86") || it.imei.startsWith("99")
    } ?: validOcrCandidates.firstOrNull()
    if (tacOcr != null) {
        return ScannedBarcodeResult(
            primaryImei = tacOcr.imei,
            rawText = rawText,
            isExplicitPrimary = false
        )
    }

    // 5. Fallback: 14-digit MEID converted to 15-digit IMEI if no 15-digit IMEI1 existed
    val meidFallback = meidFallbacks.firstOrNull { !forbiddenImeis.contains(it.imei) }
    if (meidFallback != null) {
        return ScannedBarcodeResult(
            primaryImei = meidFallback.imei,
            rawText = rawText,
            isExplicitPrimary = false
        )
    }

    return null
}

fun parseVisionText(visionText: Text): ScannedBarcodeResult? {
    val fullRawText = visionText.text
    if (fullRawText.isBlank()) return null

    val ocrLines = visionText.textBlocks.flatMap { block ->
        block.lines.map { line ->
            val box = line.boundingBox
            OcrLineInfo(
                text = line.text,
                left = box?.left ?: 0,
                top = box?.top ?: 0,
                right = box?.right ?: 0,
                bottom = box?.bottom ?: 0
            )
        }
    }

    return extractPrimaryImeiFromFrame(ocrLines, emptyList(), fullRawText)
        ?: parseScannedBarcodeText(fullRawText)
}

fun parseScannedBarcodeText(raw: String): ScannedBarcodeResult? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val lines = trimmed.lines().map { OcrLineInfo(text = it) }
    return extractPrimaryImeiFromFrame(lines, emptyList(), trimmed)
}

@Composable
fun CameraBarcodeScannerDialog(
    onDismiss: () -> Unit,
    onBarcodeScanned: (ScannedBarcodeResult) -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasCameraPermission = granted
        }
    )

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    var manualInput by remember { mutableStateOf("") }
    var flashEnabled by remember { mutableStateOf(false) }
    var cameraControl by remember { mutableStateOf<CameraControl?>(null) }
    var lockingCandidate by remember { mutableStateOf<String?>(null) }
    var lockingProgress by remember { mutableFloatStateOf(0f) }
    var isConfirmed by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (hasCameraPermission) {
                CameraPreviewView(
                    onBarcodeDetected = { result ->
                        isConfirmed = true
                        onBarcodeScanned(result)
                    },
                    onLockProgress = { candidate, progress ->
                        lockingCandidate = candidate
                        lockingProgress = progress
                    },
                    onCameraReady = { control ->
                        cameraControl = control
                    }
                )

                // Laser Scanner Animation
                val infiniteTransition = rememberInfiniteTransition(label = "laser")
                val laserPosition by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1500, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "laser_anim"
                )

                val borderColor by animateColorAsState(
                    targetValue = when {
                        isConfirmed -> Color(0xFF10B981) // Emerald locked
                        lockingCandidate != null -> Color(0xFF22C55E) // Green verifying
                        else -> Color(0xFF3B82F6) // Blue searching
                    },
                    animationSpec = tween(140),
                    label = "border_color"
                )

                // Viewfinder Target Overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 110.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Viewfinder Box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .border(
                                    width = if (lockingCandidate != null || isConfirmed) 3.dp else 2.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .background(if (lockingCandidate != null) Color(0xFF22C55E).copy(alpha = 0.08f) else Color.Transparent)
                        ) {
                            // Animated Scanning Line (only when searching)
                            if (lockingCandidate == null && !isConfirmed) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .offset(y = (220 * laserPosition).dp)
                                        .background(Color(0xFF60A5FA))
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Target Status Pill: Only shown when locking/verifying or confirmed
                        AnimatedVisibility(
                            visible = lockingCandidate != null || isConfirmed,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(150))
                        ) {
                            Surface(
                                color = Color(0xEE16A34A),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isConfirmed) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "IMEI1 Captured!",
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else if (lockingCandidate != null) {
                                        Text(
                                            text = "Targeting IMEI1...",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = lockingCandidate ?: "",
                                            color = Color.White,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { lockingProgress },
                                            color = Color.White,
                                            trackColor = Color.White.copy(alpha = 0.3f),
                                            modifier = Modifier
                                                .width(160.dp)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Camera Permission Required",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Camera access is required to scan IMEI barcodes or text directly from device screens and packaging.",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = { launcher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Grant Permission", color = Color.White)
                    }
                }
            }

            // Top Bar Overlay: Clean layout without upper text
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color(0x88000000), CircleShape)
                        .size(42.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }

                IconButton(
                    onClick = {
                        flashEnabled = !flashEnabled
                        cameraControl?.enableTorch(flashEnabled)
                    },
                    modifier = Modifier
                        .background(if (flashEnabled) Color(0xFFF59E0B) else Color(0x88000000), CircleShape)
                        .size(42.dp)
                ) {
                    Icon(
                        imageVector = if (flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Flashlight",
                        tint = Color.White
                    )
                }
            }

            // Bottom Manual Entry Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .background(Color(0xEE1E293B), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "Point camera at IMEI or enter manually:",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        placeholder = { Text("Enter 15-digit IMEI...", color = Color(0xFF64748B), fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color(0xFF475569)
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Button(
                        onClick = {
                            val clean = manualInput.filter { it.isDigit() }
                            if (clean.length in 14..16) {
                                val full = if (clean.length == 14) meidToImei15(clean) else clean
                                ScannerFeedbackHelper.playBeep()
                                ScannerFeedbackHelper.vibrate(context)
                                onBarcodeScanned(
                                    ScannedBarcodeResult(
                                        primaryImei = full,
                                        rawText = manualInput
                                    )
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text("Search", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun CameraPreviewView(
    onBarcodeDetected: (ScannedBarcodeResult) -> Unit,
    onLockProgress: (candidate: String?, progress: Float) -> Unit = { _, _ -> },
    onCameraReady: (CameraControl) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasDetected by remember { mutableStateOf(false) }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val barcodeScanner = BarcodeScanning.getClient(
                    BarcodeScannerOptions.Builder()
                        .setBarcodeFormats(
                            Barcode.FORMAT_CODE_128,
                            Barcode.FORMAT_CODE_39,
                            Barcode.FORMAT_QR_CODE,
                            Barcode.FORMAT_DATA_MATRIX,
                            Barcode.FORMAT_EAN_13,
                            Barcode.FORMAT_ITF,
                            Barcode.FORMAT_UPC_A
                        )
                        .build()
                )
                val executor = Executors.newSingleThreadExecutor()

                // Stabilization & Verification tracking
                var currentCandidateResult: ScannedBarcodeResult? = null
                var candidateFirstSeenMs: Long = 0L
                var lastSeenCandidateMs: Long = 0L
                val BARCODE_CONFIRMATION_MS = 60L  // Fast 60ms confirmation for verified IMEI1 barcodes
                val OCR_CONFIRMATION_MS = 100L      // Fast 100ms confirmation for verified IMEI1 OCR
                val GRACE_PERIOD_MS = 250L

                fun handleCandidateMatch(result: ScannedBarcodeResult, isBarcode: Boolean) {
                    val candidate = result.primaryImei
                    val now = System.currentTimeMillis()
                    val requiredMs = if (isBarcode) BARCODE_CONFIRMATION_MS else OCR_CONFIRMATION_MS

                    val shouldUpgradeImmediately =
                        currentCandidateResult != null &&
                            currentCandidateResult?.primaryImei != candidate &&
                            result.isExplicitPrimary &&
                            currentCandidateResult?.isExplicitPrimary != true

                    if (currentCandidateResult == null || shouldUpgradeImmediately) {
                        currentCandidateResult = result
                        candidateFirstSeenMs = now
                        lastSeenCandidateMs = now
                        ContextCompat.getMainExecutor(ctx).execute {
                            onLockProgress(candidate, 0.35f)
                        }
                    } else if (currentCandidateResult?.primaryImei == candidate) {
                        lastSeenCandidateMs = now
                        val elapsed = now - candidateFirstSeenMs
                        val progress = (elapsed.toFloat() / requiredMs).coerceIn(0f, 1f)
                        ContextCompat.getMainExecutor(ctx).execute {
                            onLockProgress(candidate, progress)
                        }

                        if (elapsed >= requiredMs && !hasDetected) {
                            hasDetected = true
                            // Trigger authentic supermarket scanner beep & tactile vibration
                            ScannerFeedbackHelper.playBeep()
                            ScannerFeedbackHelper.vibrate(ctx)
                            ContextCompat.getMainExecutor(ctx).execute {
                                onBarcodeDetected(result)
                            }
                        }
                    } else {
                        if (now - lastSeenCandidateMs > GRACE_PERIOD_MS) {
                            currentCandidateResult = result
                            candidateFirstSeenMs = now
                            lastSeenCandidateMs = now
                            ContextCompat.getMainExecutor(ctx).execute {
                                onLockProgress(candidate, 0.35f)
                            }
                        }
                    }
                }

                imageAnalysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null && !hasDetected) {
                        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

                        // Run BOTH Barcode and OCR simultaneously on the live frame
                        val barcodeTask = barcodeScanner.process(inputImage)
                        val textTask = textRecognizer.process(inputImage)

                        // Safely synchronize: ONLY close imageProxy after BOTH engines have finished reading the frame
                        Tasks.whenAllComplete(barcodeTask, textTask)
                            .addOnSuccessListener {
                                if (hasDetected) return@addOnSuccessListener

                                val barcodes = try { barcodeTask.result } catch (_: Exception) { null }
                                val visionText = try { textTask.result } catch (_: Exception) { null }

                                val ocrLines = visionText?.textBlocks?.flatMap { block ->
                                    block.lines.map { line ->
                                        val box = line.boundingBox
                                        OcrLineInfo(
                                            text = line.text,
                                            left = box?.left ?: 0,
                                            top = box?.top ?: 0,
                                            right = box?.right ?: 0,
                                            bottom = box?.bottom ?: 0
                                        )
                                    }
                                } ?: emptyList()

                                val barcodeInfos = barcodes?.mapNotNull { b ->
                                    val rawVal = b.rawValue ?: return@mapNotNull null
                                    val box = b.boundingBox
                                    BarcodeInfo(
                                        rawValue = rawVal,
                                        left = box?.left ?: 0,
                                        top = box?.top ?: 0,
                                        right = box?.right ?: 0,
                                        bottom = box?.bottom ?: 0
                                    )
                                } ?: emptyList()

                                val result = extractPrimaryImeiFromFrame(
                                    ocrLines = ocrLines,
                                    barcodes = barcodeInfos,
                                    rawText = visionText?.text ?: ""
                                )

                                if (result != null && result.primaryImei.isNotBlank()) {
                                    val matchedBarcode = barcodeInfos.any {
                                        it.rawValue.filter { ch -> !ch.isWhitespace() } == result.primaryImei
                                    }
                                    handleCandidateMatch(result, isBarcode = matchedBarcode)
                                    return@addOnSuccessListener
                                }

                                // Reset candidate tracking if lost
                                val now = System.currentTimeMillis()
                                if (currentCandidateResult != null && (now - lastSeenCandidateMs > GRACE_PERIOD_MS) && !hasDetected) {
                                    currentCandidateResult = null
                                    candidateFirstSeenMs = 0L
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        onLockProgress(null, 0f)
                                    }
                                }
                            }
                            .addOnCompleteListener {
                                imageProxy.close()
                            }
                    } else {
                        imageProxy.close()
                    }
                }

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                try {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        imageAnalysis
                    )
                    onCameraReady(camera.cameraControl)
                } catch (exc: Exception) {
                    exc.printStackTrace()
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
