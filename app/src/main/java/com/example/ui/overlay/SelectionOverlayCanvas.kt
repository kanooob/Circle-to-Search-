package com.example.ui.overlay

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import android.speech.tts.TextToSpeech
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.example.R
import com.example.data.model.OverlaySessionData
import com.example.data.model.ScreenTextElement
import com.example.data.model.SearchMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.TranslationService
import com.example.ui.theme.PixelAccentBlue
import com.example.ui.theme.PixelOnSurface
import com.example.ui.theme.PixelOnSurfaceMuted
import com.example.ui.theme.PixelSoftBlue
import com.example.ui.theme.PixelSurfaceDark
import com.example.ui.theme.PixelSurfaceElevated
import com.example.util.BrowserLauncher
import com.example.util.OcrHelper
import com.example.util.ScreenTranslator
import com.example.util.TranslatedOverlayItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class TextActionSelection(
    val text: String,
    val normRect: RectF,
    val pixelRect: RectF
)

@Composable
fun SelectionOverlayCanvas(
    backgroundBitmap: Bitmap?,
    textElements: List<ScreenTextElement>,
    sourceLabel: String,
    initialMode: SearchMode = SearchMode.WEB,
    defaultTargetLanguage: TranslationLanguage = TranslationLanguage.FR,
    preferredTranslationService: TranslationService = TranslationService.DEEPL,
    hapticEnabled: Boolean = true,
    lockedSpotlightRect: RectF? = null,
    isSheetOpen: Boolean = false,
    onSelectionCompleted: (OverlaySessionData) -> Unit,
    onQuickPillSearch: () -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    val strokePoints = remember { mutableStateListOf<Offset>() }
    var selectionRectPx by remember { mutableStateOf<RectF?>(null) }
    var tapRippleCenter by remember { mutableStateOf<Offset?>(null) }
    var isDrawing by remember { mutableStateOf(false) }
    var isHorizontalStroke by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var ocrElements by remember(backgroundBitmap) { mutableStateOf<List<ScreenTextElement>>(emptyList()) }
    var translationBlocks by remember(backgroundBitmap) { mutableStateOf<List<ScreenTextElement>>(emptyList()) }
    var isScanningOcr by remember(backgroundBitmap) { mutableStateOf(false) }
    var quickTextAction by remember { mutableStateOf<TextActionSelection?>(null) }

    // Live full-screen overlaid translation state
    var translateSourceLang by remember { mutableStateOf(TranslationLanguage.AUTO) }
    var translateTargetLang by remember(defaultTargetLanguage) { mutableStateOf(defaultTargetLanguage) }
    var detectedSourceCode by remember(backgroundBitmap, translateSourceLang) { mutableStateOf<String?>(null) }
    var isTranslatingScreen by remember { mutableStateOf(false) }
    var translatedItems by remember(backgroundBitmap) { mutableStateOf<List<TranslatedOverlayItem>>(emptyList()) }
    var inspectedTranslation by remember { mutableStateOf<TranslatedOverlayItem?>(null) }
    var showOriginalInstead by remember { mutableStateOf(false) }
    var translationError by remember { mutableStateOf<String?>(null) }

    // Real on-device Android TTS for listening to translated blocks
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        var localTts: TextToSpeech? = null
        localTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsEngine = localTts
            }
        }
        onDispose {
            localTts?.stop()
            localTts?.shutdown()
            ttsEngine = null
        }
    }

    val allTextElements = remember(textElements, ocrElements) {
        if (ocrElements.isEmpty()) textElements else OcrHelper.deduplicateElements(ocrElements + textElements)
    }

    val allTranslationElements = remember(textElements, translationBlocks) {
        if (translationBlocks.isEmpty()) {
            OcrHelper.deduplicateElements(textElements)
        } else {
            OcrHelper.deduplicateElements(translationBlocks + textElements)
        }
    }

    val textMeasurer = rememberTextMeasurer()

    val entryWave = remember { Animatable(0f) }
    val rippleAnim = remember { Animatable(0f) }
    val bracketSnap = remember { Animatable(1f) }

    val infiniteTransition = rememberInfiniteTransition(label = "cts_pulse")
    val shimmerPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_phase"
    )

    LaunchedEffect(Unit) {
        if (hapticEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        entryWave.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(isSheetOpen) {
        if (!isSheetOpen) quickTextAction = null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("selection_overlay_root")
    ) {
        val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // Automatic 100% on-device ML Kit OCR scan (lines for tap + merged blocks for translation)
        LaunchedEffect(backgroundBitmap, canvasWidthPx, canvasHeightPx) {
            if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
                isScanningOcr = true
                val detected = OcrHelper.recognizeTextElements(
                    bitmap = backgroundBitmap,
                    viewportWidth = canvasWidthPx,
                    viewportHeight = canvasHeightPx
                )
                val blocks = OcrHelper.recognizeTranslationBlocks(
                    bitmap = backgroundBitmap,
                    viewportWidth = canvasWidthPx,
                    viewportHeight = canvasHeightPx
                )
                ocrElements = detected
                translationBlocks = blocks
                isScanningOcr = false
            }
        }

        // Automatically translate EVERY paragraph/heading block across the screen when Translate mode is on
        LaunchedEffect(
            selectedMode,
            allTranslationElements,
            translateSourceLang,
            translateTargetLang,
            isScanningOcr
        ) {
            if (selectedMode != SearchMode.TRANSLATE) {
                translationError = null
                inspectedTranslation = null
                return@LaunchedEffect
            }
            if (isScanningOcr) return@LaunchedEffect
            if (allTranslationElements.isEmpty()) {
                translatedItems = emptyList()
                translationError = "Aucun texte détecté sur cet écran."
                return@LaunchedEffect
            }

            isTranslatingScreen = true
            translationError = null
            showOriginalInstead = false
            inspectedTranslation = null
            val blocks = allTranslationElements.map { it.text }
            val result = ScreenTranslator.translateBlocks(
                blocks = blocks,
                sourceLangCode = translateSourceLang.code,
                targetLangCode = translateTargetLang.code,
                preferredService = preferredTranslationService
            )
            detectedSourceCode = result.detectedSourceCode
            translationError = result.errorMessage

            // If every single block failed, keep the original screen unobscured and display the honest error
            if (result.failedCount > 0 && result.failedCount >= allTranslationElements.count { it.text.isNotBlank() }) {
                translatedItems = emptyList()
                isTranslatingScreen = false
                return@LaunchedEffect
            }

            // Sample true median background color & bold weight heuristic for each block
            val items = withContext(Dispatchers.Default) {
                allTranslationElements.mapIndexed { idx, el ->
                    val styleHint = sampleBlockStyle(
                        bitmap = backgroundBitmap,
                        normRect = el.bounds,
                        viewportWidth = canvasWidthPx,
                        viewportHeight = canvasHeightPx
                    )
                    TranslatedOverlayItem(
                        element = el,
                        translatedText = result.translations.getOrElse(idx) { el.text }.ifBlank { el.text },
                        sampleBgColor = styleHint.bgColor,
                        useDarkText = styleHint.useDarkText,
                        isBoldHint = styleHint.isBold
                    )
                }
            }
            translatedItems = items
            isTranslatingScreen = false
        }

        fun finalizeSelection(
            normRect: RectF,
            matchedNodeText: String,
            forceMode: SearchMode? = null,
            isTextGesture: Boolean = false,
            keepCopyOnlyPill: Boolean = false
        ) {
            if (isProcessing) return
            isProcessing = true
            if (!keepCopyOnlyPill) {
                quickTextAction = null
            }
            if (hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            scope.launch {
                bracketSnap.snapTo(1.16f)
                launch {
                    bracketSnap.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }

                // Smart +12% context margin improves visual matching on Google Lens & Bing Visual Search
                val expandedCropRect = if (forceMode == SearchMode.IMAGE || (!isTextGesture && matchedNodeText.isBlank())) {
                    val mx = normRect.width() * 0.12f
                    val my = normRect.height() * 0.12f
                    RectF(
                        (normRect.left - mx).coerceIn(0f, 1f),
                        (normRect.top - my).coerceIn(0f, 1f),
                        (normRect.right + mx).coerceIn(0f, 1f),
                        (normRect.bottom + my).coerceIn(0f, 1f)
                    )
                } else {
                    normRect
                }

                val cropPath = if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
                    BrowserLauncher.saveCroppedBitmap(
                        context = context,
                        source = backgroundBitmap,
                        normalizedRect = expandedCropRect,
                        viewportWidth = canvasWidthPx,
                        viewportHeight = canvasHeightPx
                    )
                } else {
                    null
                }

                val ocrFromCrop = if (!cropPath.isNullOrBlank()) {
                    OcrHelper.recognizeTextInFile(cropPath)
                } else {
                    ""
                }

                val extractedText = ocrFromCrop.ifBlank { matchedNodeText }.trim()

                val effectiveMode = when {
                    forceMode != null -> forceMode
                    selectedMode == SearchMode.TRANSLATE -> SearchMode.TRANSLATE
                    selectedMode == SearchMode.IMAGE -> SearchMode.IMAGE
                    isTextGesture && extractedText.isNotEmpty() -> SearchMode.WEB
                    cropPath != null -> SearchMode.IMAGE
                    extractedText.isNotEmpty() -> SearchMode.WEB
                    else -> SearchMode.IMAGE
                }

                val queryValue = if (effectiveMode == SearchMode.IMAGE) "" else extractedText

                delay(160L)
                onSelectionCompleted(
                    OverlaySessionData(
                        queryText = queryValue,
                        mode = effectiveMode,
                        croppedImagePath = cropPath,
                        spotlightRect = normRect,
                        ocrText = extractedText,
                        sourceLabel = sourceLabel
                    )
                )
                isProcessing = false
                strokePoints.clear()
                selectionRectPx = null
                tapRippleCenter = null
            }
        }

        // Underlying screen capture / photo / demo scene
        if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
            Image(
                bitmap = backgroundBitmap.asImageBitmap(),
                contentDescription = "Capture de l’écran actif",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (!isSheetOpen) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(PixelSurfaceDark.copy(alpha = 0.88f))
                    .padding(24.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PixelSurfaceElevated.copy(alpha = 0.94f),
                    modifier = Modifier.testTag("overlay_no_screenshot_notice")
                ) {
                    Text(
                        text = stringResource(R.string.overlay_no_screenshot_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PixelOnSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        }

        val activeSpotlightPx = remember(
            selectionRectPx,
            lockedSpotlightRect,
            quickTextAction,
            canvasWidthPx,
            canvasHeightPx
        ) {
            selectionRectPx
                ?: quickTextAction?.pixelRect
                ?: lockedSpotlightRect?.let { r ->
                    RectF(
                        r.left * canvasWidthPx,
                        r.top * canvasHeightPx,
                        r.right * canvasWidthPx,
                        r.bottom * canvasHeightPx
                    )
                }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!isSheetOpen && selectedMode != SearchMode.TRANSLATE) {
                        Modifier.pointerInput(selectedMode, allTextElements, canvasWidthPx, canvasHeightPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                strokePoints.clear()
                                selectionRectPx = null
                                quickTextAction = null
                                isDrawing = true
                                isHorizontalStroke = false
                                strokePoints.add(down.position)
                                var totalDistance = 0f
                                var minX = down.position.x
                                var maxX = down.position.x
                                var minY = down.position.y
                                var maxY = down.position.y
                                var prevPos = down.position

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val step = hypot(
                                        change.position.x - prevPos.x,
                                        change.position.y - prevPos.y
                                    )
                                    if (step > 4f) {
                                        strokePoints.add(change.position)
                                        totalDistance += step
                                        minX = min(minX, change.position.x)
                                        maxX = max(maxX, change.position.x)
                                        minY = min(minY, change.position.y)
                                        maxY = max(maxY, change.position.y)
                                        val dx = maxX - minX
                                        val dy = maxY - minY
                                        isHorizontalStroke = dx > dy * 2.8f && dy < 92f && dx > 48f
                                        prevPos = change.position
                                    }
                                    change.consume()
                                }
                                isDrawing = false

                                if (totalDistance < 28f || strokePoints.size < 4) {
                                    val tap = down.position
                                    tapRippleCenter = tap
                                    scope.launch {
                                        rippleAnim.snapTo(0f)
                                        rippleAnim.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                                    }
                                    val normTapX = tap.x / canvasWidthPx
                                    val normTapY = tap.y / canvasHeightPx
                                    val hit = allTextElements.firstOrNull { el ->
                                        el.bounds.contains(normTapX, normTapY)
                                    } ?: allTextElements.minByOrNull { el ->
                                        hypot(el.bounds.centerX() - normTapX, el.bounds.centerY() - normTapY)
                                    }?.takeIf {
                                        hypot(it.bounds.centerX() - normTapX, it.bounds.centerY() - normTapY) < 0.085f
                                    }

                                    if (hit != null && selectedMode != SearchMode.IMAGE) {
                                        val boxRect = RectF(
                                            (hit.bounds.left * canvasWidthPx - 14f).coerceAtLeast(10f),
                                            (hit.bounds.top * canvasHeightPx - 10f).coerceAtLeast(10f),
                                            (hit.bounds.right * canvasWidthPx + 14f).coerceAtMost(canvasWidthPx - 10f),
                                            (hit.bounds.bottom * canvasHeightPx + 10f).coerceAtMost(canvasHeightPx - 10f)
                                        )
                                        val normRect = RectF(
                                            (boxRect.left / canvasWidthPx).coerceIn(0f, 1f),
                                            (boxRect.top / canvasHeightPx).coerceIn(0f, 1f),
                                            (boxRect.right / canvasWidthPx).coerceIn(0f, 1f),
                                            (boxRect.bottom / canvasHeightPx).coerceIn(0f, 1f)
                                        )
                                        quickTextAction = TextActionSelection(
                                            text = hit.text,
                                            normRect = normRect,
                                            pixelRect = boxRect
                                        )
                                        selectionRectPx = boxRect
                                        // Immediately display web search results while offering only Copier on the text pill
                                        finalizeSelection(
                                            normRect = normRect,
                                            matchedNodeText = hit.text,
                                            forceMode = SearchMode.WEB,
                                            isTextGesture = true,
                                            keepCopyOnlyPill = true
                                        )
                                    } else {
                                        val halfW = canvasWidthPx * 0.23f
                                        val halfH = canvasHeightPx * 0.12f
                                        val boxRect = RectF(
                                            (tap.x - halfW).coerceAtLeast(14f),
                                            (tap.y - halfH).coerceAtLeast(14f),
                                            (tap.x + halfW).coerceAtMost(canvasWidthPx - 14f),
                                            (tap.y + halfH).coerceAtMost(canvasHeightPx - 14f)
                                        )
                                        selectionRectPx = boxRect
                                        val normRect = RectF(
                                            (boxRect.left / canvasWidthPx).coerceIn(0f, 1f),
                                            (boxRect.top / canvasHeightPx).coerceIn(0f, 1f),
                                            (boxRect.right / canvasWidthPx).coerceIn(0f, 1f),
                                            (boxRect.bottom / canvasHeightPx).coerceIn(0f, 1f)
                                        )
                                        finalizeSelection(
                                            normRect = normRect,
                                            matchedNodeText = hit?.text.orEmpty(),
                                            forceMode = SearchMode.IMAGE,
                                            isTextGesture = false
                                        )
                                    }
                                } else {
                                    val padX = if (isHorizontalStroke) 14f else 6f
                                    val padY = if (isHorizontalStroke) 26f else 6f
                                    val boxRect = RectF(
                                        (minX - padX).coerceAtLeast(10f),
                                        (minY - padY).coerceAtLeast(10f),
                                        (maxX + padX).coerceAtMost(canvasWidthPx - 10f),
                                        (maxY + padY).coerceAtMost(canvasHeightPx - 10f)
                                    )
                                    if (boxRect.width() < 64f) {
                                        val cx = boxRect.centerX()
                                        boxRect.left = (cx - 50f).coerceAtLeast(10f)
                                        boxRect.right = (cx + 50f).coerceAtMost(canvasWidthPx - 10f)
                                    }
                                    if (boxRect.height() < 50f) {
                                        val cy = boxRect.centerY()
                                        boxRect.top = (cy - 36f).coerceAtLeast(10f)
                                        boxRect.bottom = (cy + 36f).coerceAtMost(canvasHeightPx - 10f)
                                    }
                                    selectionRectPx = boxRect

                                    val normRect = RectF(
                                        (boxRect.left / canvasWidthPx).coerceIn(0f, 1f),
                                        (boxRect.top / canvasHeightPx).coerceIn(0f, 1f),
                                        (boxRect.right / canvasWidthPx).coerceIn(0f, 1f),
                                        (boxRect.bottom / canvasHeightPx).coerceIn(0f, 1f)
                                    )
                                    val matched = allTextElements
                                        .filter { RectF.intersects(it.bounds, normRect) }
                                        .joinToString(" ") { it.text }
                                        .trim()

                                    finalizeSelection(
                                        normRect = normRect,
                                        matchedNodeText = matched,
                                        forceMode = when {
                                            selectedMode == SearchMode.IMAGE -> SearchMode.IMAGE
                                            isHorizontalStroke && matched.isNotEmpty() -> SearchMode.WEB
                                            else -> null
                                        },
                                        isTextGesture = isHorizontalStroke
                                    )
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            // Authentic Google Circle to Search neutral dim scrim (calm, zero neon border!)
            val scrimAlpha = when {
                isSheetOpen -> 0.50f
                activeSpotlightPx != null -> 0.46f
                selectedMode == SearchMode.TRANSLATE -> 0.14f * entryWave.value
                else -> 0.34f * entryWave.value
            }
            val nativeCanvas = drawContext.canvas.nativeCanvas
            val saveCount = nativeCanvas.saveLayer(0f, 0f, size.width, size.height, null)

            drawRect(color = Color.Black.copy(alpha = scrimAlpha))

            activeSpotlightPx?.let { rect ->
                val cx = rect.centerX()
                val cy = rect.centerY()
                val w = rect.width() * bracketSnap.value
                val h = rect.height() * bracketSnap.value
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(cx - w / 2f, cy - h / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(24f, 24f),
                    blendMode = BlendMode.Clear
                )
            }
            nativeCanvas.restoreToCount(saveCount)

            if (!isSheetOpen && selectedMode != SearchMode.TRANSLATE) {
                // Very subtle whisper of Google pastel blue solely along the bottom edge during entry
                val washHeight = size.height * 0.20f
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            PixelSoftBlue.copy(alpha = 0.08f * entryWave.value),
                            PixelAccentBlue.copy(alpha = 0.14f * entryWave.value)
                        ),
                        startY = size.height - washHeight,
                        endY = size.height
                    ),
                    topLeft = Offset(0f, size.height - washHeight),
                    size = Size(size.width, washHeight)
                )

                // Soft brief entry sweep from the bottom navigation handle (fades away cleanly)
                if (entryWave.value < 0.96f) {
                    val radius = max(size.width, size.height) * 1.1f * entryWave.value
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (1f - entryWave.value) * 0.32f),
                                PixelAccentBlue.copy(alpha = (1f - entryWave.value) * 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height),
                            radius = radius.coerceAtLeast(10f)
                        ),
                        center = Offset(size.width / 2f, size.height),
                        radius = radius.coerceAtLeast(10f)
                    )
                }

                // Barely-there translucent white pill hints on selectable text (NO neon wireframes!)
                if (activeSpotlightPx == null) {
                    allTextElements.forEach { element ->
                        val l = element.bounds.left * size.width
                        val t = element.bounds.top * size.height
                        val w = element.bounds.width() * size.width
                        val h = element.bounds.height() * size.height
                        if (w > 12f && h > 10f) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.07f * entryWave.value),
                                topLeft = Offset(l - 3f, t - 1f),
                                size = Size(w + 6f, h + 2f),
                                cornerRadius = CornerRadius(8f, 8f)
                            )
                        }
                    }
                }
            }

            // Clean tactile Google-style finger stroke (soft white core + whisper outer tint, zero sparkles)
            if (strokePoints.size >= 2) {
                val path = Path().apply {
                    moveTo(strokePoints.first().x, strokePoints.first().y)
                    for (i in 1 until strokePoints.size - 1) {
                        val curr = strokePoints[i]
                        val next = strokePoints[i + 1]
                        quadraticTo(
                            curr.x,
                            curr.y,
                            (curr.x + next.x) / 2f,
                            (curr.y + next.y) / 2f
                        )
                    }
                    lineTo(strokePoints.last().x, strokePoints.last().y)
                }

                if (isHorizontalStroke) {
                    drawPath(
                        path = path,
                        color = PixelAccentBlue.copy(alpha = 0.36f),
                        style = Stroke(width = 52f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = 0.55f),
                        style = Stroke(width = 44f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                } else {
                    drawPath(
                        path = path,
                        color = PixelAccentBlue.copy(alpha = 0.28f),
                        style = Stroke(width = 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = 0.94f),
                        style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            // Subtle Material touch ripple
            tapRippleCenter?.let { center ->
                val r = 14f + 86f * rippleAnim.value
                drawCircle(
                    color = Color.White.copy(alpha = (1f - rippleAnim.value) * 0.65f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 4f)
                )
            }

            // Crisp pure-white Google Lens rounded corner brackets (NO cyan glow, NO floating stars)
            activeSpotlightPx?.let { raw ->
                val cx = raw.centerX()
                val cy = raw.centerY()
                val w = raw.width() * bracketSnap.value
                val h = raw.height() * bracketSnap.value
                val rect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
                val r = min(26f, min(w, h) / 2.5f).coerceAtLeast(12f)
                val cornerLen = min(rect.width(), rect.height()).coerceAtLeast(48f) * 0.22f

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.35f),
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width(), rect.height()),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.5f)
                )

                val bracketStroke = Stroke(width = 6.5f, cap = StrokeCap.Round)
                val bSize = Size(r * 2, r * 2)
                drawArc(Color.White, 180f, 90f, false, Offset(rect.left, rect.top), bSize, style = bracketStroke)
                drawLine(Color.White, Offset(rect.left + r, rect.top), Offset(rect.left + r + cornerLen * 0.35f, rect.top), 6.5f, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.left, rect.top + r), Offset(rect.left, rect.top + r + cornerLen * 0.35f), 6.5f, StrokeCap.Round)
                drawArc(Color.White, 270f, 90f, false, Offset(rect.right - r * 2, rect.top), bSize, style = bracketStroke)
                drawLine(Color.White, Offset(rect.right - r, rect.top), Offset(rect.right - r - cornerLen * 0.35f, rect.top), 6.5f, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.right, rect.top + r), Offset(rect.right, rect.top + r + cornerLen * 0.35f), 6.5f, StrokeCap.Round)
                drawArc(Color.White, 90f, 90f, false, Offset(rect.left, rect.bottom - r * 2), bSize, style = bracketStroke)
                drawLine(Color.White, Offset(rect.left + r, rect.bottom), Offset(rect.left + r + cornerLen * 0.35f, rect.bottom), 6.5f, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.left, rect.bottom - r), Offset(rect.left, rect.bottom - r - cornerLen * 0.35f), 6.5f, StrokeCap.Round)
                drawArc(Color.White, 0f, 90f, false, Offset(rect.right - r * 2, rect.bottom - r * 2), bSize, style = bracketStroke)
                drawLine(Color.White, Offset(rect.right - r, rect.bottom), Offset(rect.right - r - cornerLen * 0.35f, rect.bottom), 6.5f, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.right, rect.bottom - r), Offset(rect.right, rect.bottom - r - cornerLen * 0.35f), 6.5f, StrokeCap.Round)
            }
        }

        // LIVE FULL-SCREEN OVERLAID TRANSLATIONS (paragraph blocks, median BG match, auto-fit font!)
        if (selectedMode == SearchMode.TRANSLATE && !isSheetOpen && !showOriginalInstead) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("live_translated_overlay_layer")
            ) {
                if (isTranslatingScreen && translatedItems.isEmpty()) {
                    // Shimmer placeholders over detected blocks while translating
                    allTranslationElements.forEach { el ->
                        val rect = el.bounds
                        val xPx = (rect.left * canvasWidthPx).roundToInt().coerceAtLeast(2)
                        val yPx = (rect.top * canvasHeightPx).roundToInt().coerceAtLeast(2)
                        val wDp = with(density) { (rect.width() * canvasWidthPx).toDp() }.coerceAtLeast(40.dp)
                        val hDp = with(density) { (rect.height() * canvasHeightPx).toDp() }.coerceAtLeast(20.dp)
                        val pulse = (sin(shimmerPhase * 2f * PI.toFloat()) + 1f) / 2f
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(xPx - 2, yPx - 1) }
                                .size(width = wDp + 4.dp, height = hDp + 2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Color.White.copy(alpha = 0.12f + 0.10f * pulse)
                                )
                        )
                    }
                } else {
                    translatedItems.forEach { item ->
                        val rect = item.element.bounds
                        val padXPx = with(density) { 4.dp.roundToPx() }
                        val padYPx = with(density) { 2.dp.roundToPx() }
                        val boxWPx = (rect.width() * canvasWidthPx).roundToInt().coerceAtLeast(60)
                        val boxHPx = (rect.height() * canvasHeightPx).roundToInt().coerceAtLeast(30)
                        val maxAllowedWPx = ((canvasWidthPx - rect.left * canvasWidthPx) - 12f)
                            .roundToInt()
                            .coerceAtLeast(boxWPx)
                        val renderWPx = boxWPx.coerceAtMost(maxAllowedWPx)
                        val xPx = (rect.left * canvasWidthPx).roundToInt().coerceAtLeast(2)
                        val yPx = (rect.top * canvasHeightPx).roundToInt().coerceAtLeast(2)
                        val wDp = with(density) { renderWPx.toDp() }
                        val hDp = with(density) { boxHPx.toDp() }

                        val weight = if (item.isBoldHint) FontWeight.SemiBold else FontWeight.Medium
                        val fittedSp = remember(item.translatedText, renderWPx, boxHPx, weight) {
                            computeFittedFontSizeSp(
                                text = item.translatedText,
                                widthPx = (renderWPx - padXPx * 2).coerceAtLeast(28),
                                heightPx = (boxHPx + padYPx * 2).coerceAtLeast(20),
                                fontWeight = weight,
                                densityScale = density.fontScale,
                                measureText = { candidateSp ->
                                    textMeasurer.measure(
                                        text = item.translatedText,
                                        style = TextStyle(
                                            fontSize = candidateSp.sp,
                                            lineHeight = (candidateSp * 1.14f).sp,
                                            fontWeight = weight
                                        ),
                                        constraints = Constraints(
                                            maxWidth = (renderWPx - padXPx * 2).coerceAtLeast(28)
                                        )
                                    )
                                }
                            )
                        }

                        val bgColor = Color(item.sampleBgColor).copy(alpha = 0.96f)
                        val textColor = if (item.useDarkText) Color(0xFF0F172A) else Color(0xFFF8FAFC)
                        val isInspected = inspectedTranslation?.element?.id == item.element.id

                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .offset { IntOffset((xPx - padXPx / 2).coerceAtLeast(0), (yPx - padYPx / 2).coerceAtLeast(0)) }
                                .width(wDp + 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bgColor)
                                .then(
                                    if (isInspected) {
                                        Modifier.border(1.5.dp, PixelAccentBlue, RoundedCornerShape(6.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable {
                                    if (hapticEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    inspectedTranslation = if (isInspected) null else item
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.translatedText,
                                color = textColor,
                                fontSize = fittedSp.sp,
                                lineHeight = (fittedSp * 1.14f).sp,
                                fontWeight = weight,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // Tap-to-inspect comparison card (Original vs Translation + Copy / Search / TTS Listen)
        inspectedTranslation?.let { item ->
            AnimatedVisibility(
                visible = selectedMode == SearchMode.TRANSLATE && !isSheetOpen && !showOriginalInstead,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 148.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = PixelSurfaceDark.copy(alpha = 0.96f),
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                        .testTag("translation_inspect_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Bloc traduit",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = PixelAccentBlue
                            )
                            IconButton(
                                onClick = { inspectedTranslation = null },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Fermer le détail",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = item.element.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.translatedText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButtonChip(
                                label = "Copier",
                                icon = Icons.Outlined.ContentCopy,
                                onClick = {
                                    BrowserLauncher.copyText(context, item.translatedText)
                                }
                            )
                            TextButtonChip(
                                label = "Écouter",
                                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                                onClick = {
                                    ttsEngine?.let { tts ->
                                        tts.language = Locale.forLanguageTag(translateTargetLang.code)
                                        tts.speak(
                                            item.translatedText,
                                            TextToSpeech.QUEUE_FLUSH,
                                            null,
                                            "cercle_tts_${System.currentTimeMillis()}"
                                        )
                                    }
                                }
                            )
                            TextButtonChip(
                                label = "Rechercher",
                                icon = Icons.Outlined.Search,
                                onClick = {
                                    inspectedTranslation = null
                                    finalizeSelection(
                                        normRect = item.element.bounds,
                                        matchedNodeText = item.translatedText,
                                        forceMode = SearchMode.WEB,
                                        isTextGesture = true
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Floating Copy-only pill shown right next to tapped text (results open immediately below)
        quickTextAction?.let { sel ->
            val maxVisibleBottom = canvasHeightPx * if (isSheetOpen) 0.36f else 0.84f
            val preferredAbove = sel.pixelRect.top - with(density) { 54.dp.toPx() }
            val pillTopPx = (
                if (preferredAbove < with(density) { 74.dp.toPx() }) {
                    (sel.pixelRect.bottom + with(density) { 10.dp.toPx() }).coerceAtMost(maxVisibleBottom)
                } else {
                    preferredAbove.coerceAtMost(maxVisibleBottom)
                }
            ).coerceAtLeast(with(density) { 58.dp.toPx() })
            val pillCenterOffsetX = (sel.pixelRect.centerX() - canvasWidthPx / 2f)
                .coerceIn(-canvasWidthPx * 0.25f, canvasWidthPx * 0.25f)

            AnimatedVisibility(
                visible = selectedMode != SearchMode.TRANSLATE,
                enter = scaleIn(initialScale = 0.86f) + fadeIn(),
                exit = scaleOut(targetScale = 0.9f) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(pillCenterOffsetX.roundToInt(), pillTopPx.roundToInt()) }
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = PixelSurfaceElevated.copy(alpha = 0.97f),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                        .testTag("inline_copy_only_pill")
                ) {
                    InlineTextActionButton(
                        label = "Copier le texte",
                        icon = Icons.Outlined.ContentCopy,
                        tint = PixelOnSurface,
                        onClick = {
                            BrowserLauncher.copyText(context, sel.text)
                            quickTextAction = null
                        }
                    )
                }
            }
        }

        // Top Bar: Close + status pill + Settings gear
        AnimatedVisibility(
            visible = entryWave.value > 0.25f && !isSheetOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = PixelSurfaceDark.copy(alpha = 0.72f),
                    shadowElevation = 4.dp
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("overlay_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.overlay_close),
                            tint = PixelOnSurface
                        )
                    }
                }

                if (isScanningOcr || isTranslatingScreen || isProcessing) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = PixelSurfaceDark.copy(alpha = 0.88f),
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = PixelAccentBlue,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isTranslatingScreen -> "Traduction…"
                                    isProcessing -> "Recherche…"
                                    else -> "Lecture…"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = PixelOnSurface
                            )
                        }
                    }
                } else if (selectedMode == SearchMode.TRANSLATE && translationError != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = PixelSurfaceDark.copy(alpha = 0.94f),
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .border(0.75.dp, Color(0xFFF59E0B).copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                            .testTag("translation_error_banner")
                    ) {
                        Text(
                            text = translationError ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFFDE68A),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                if (onOpenSettings != null) {
                    Surface(
                        shape = CircleShape,
                        color = PixelSurfaceDark.copy(alpha = 0.72f),
                        shadowElevation = 4.dp
                    ) {
                        IconButton(
                            onClick = {
                                onDismiss()
                                onOpenSettings()
                            },
                            modifier = Modifier.testTag("overlay_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Réglages",
                                tint = PixelOnSurface
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }
        }

        // Bottom Controls: Live Translate Bar OR Google Circle to Search Floating Pill
        AnimatedVisibility(
            visible = entryWave.value > 0.3f && !isSheetOpen && !isDrawing,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            if (selectedMode == SearchMode.TRANSLATE) {
                // Authentic Google Translate bar: calm Material You charcoal pill + soft blue accent
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (translatedItems.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = PixelSurfaceDark.copy(alpha = 0.94f),
                            shadowElevation = 6.dp,
                            modifier = Modifier.border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                TextButtonChip(
                                    label = if (showOriginalInstead) "Afficher la traduction" else "Voir l’original",
                                    icon = if (showOriginalInstead) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    onClick = { showOriginalInstead = !showOriginalInstead }
                                )
                                TextButtonChip(
                                    label = "Tout copier",
                                    icon = Icons.Outlined.ContentCopy,
                                    onClick = {
                                        val all = translatedItems.joinToString("\n") { it.translatedText }
                                        BrowserLauncher.copyText(context, all)
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = PixelSurfaceDark.copy(alpha = 0.96f),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .weight(1f)
                                .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(28.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                OverlayLanguageButton(
                                    selected = translateSourceLang,
                                    overrideLabel = if (translateSourceLang == TranslationLanguage.AUTO && !detectedSourceCode.isNullOrBlank()) {
                                        TranslationLanguage.entries.firstOrNull { it.code.equals(detectedSourceCode, ignoreCase = true) }?.displayName
                                            ?: detectedSourceCode?.uppercase()
                                    } else {
                                        null
                                    },
                                    options = TranslationLanguage.entries,
                                    modifier = Modifier.weight(1f),
                                    onSelect = { translateSourceLang = it }
                                )
                                IconButton(
                                    onClick = {
                                        if (translateSourceLang != TranslationLanguage.AUTO) {
                                            val old = translateSourceLang
                                            translateSourceLang = translateTargetLang
                                            translateTargetLang = old
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SwapHoriz,
                                        contentDescription = "Inverser les langues",
                                        tint = PixelAccentBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                OverlayLanguageButton(
                                    selected = translateTargetLang,
                                    options = TranslationLanguage.targets(),
                                    modifier = Modifier.weight(1f),
                                    onSelect = { translateTargetLang = it }
                                )
                            }
                        }

                        // Exit Translate back to Circle to Search (Google-style soft blue active orb)
                        Surface(
                            shape = CircleShape,
                            color = PixelAccentBlue,
                            shadowElevation = 6.dp
                        ) {
                            IconButton(
                                onClick = { selectedMode = SearchMode.WEB },
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("overlay_mode_translate")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Translate,
                                    contentDescription = "Quitter la traduction",
                                    tint = PixelSurfaceDark
                                )
                            }
                        }
                    }
                }
            } else {
                // Authentic calm Google Circle to Search bottom search pill + Translate orb
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = when (selectedMode) {
                            SearchMode.WEB -> "Entourez ou touchez pour rechercher"
                            SearchMode.IMAGE -> "Entourez l’élément à rechercher"
                            SearchMode.TRANSLATE -> ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelOnSurface.copy(alpha = 0.90f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(32.dp),
                            color = PixelSurfaceDark.copy(alpha = 0.94f),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .weight(1f)
                                .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(32.dp))
                                .clip(RoundedCornerShape(32.dp))
                                .clickable(onClick = onQuickPillSearch)
                                .testTag("overlay_floating_search_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = PixelOnSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Rechercher",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = PixelOnSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        finalizeSelection(
                                            normRect = RectF(0f, 0f, 1f, 1f),
                                            matchedNodeText = "",
                                            forceMode = SearchMode.IMAGE,
                                            isTextGesture = false
                                        )
                                    },
                                    modifier = Modifier.testTag("overlay_mode_image")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ImageSearch,
                                        contentDescription = "Recherche visuelle sur tout l’écran",
                                        tint = PixelOnSurface
                                    )
                                }
                            }
                        }

                        // Calm Pixel round Translate orb (no neon glow)
                        Surface(
                            shape = CircleShape,
                            color = PixelSurfaceDark.copy(alpha = 0.94f),
                            shadowElevation = 8.dp,
                            modifier = Modifier.border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        ) {
                            IconButton(
                                onClick = {
                                    selectedMode = SearchMode.TRANSLATE
                                },
                                modifier = Modifier
                                    .size(56.dp)
                                    .testTag("overlay_mode_translate")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Translate,
                                    contentDescription = "Traduire tout l’écran",
                                    tint = PixelOnSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayLanguageButton(
    selected: TranslationLanguage,
    options: List<TranslationLanguage>,
    onSelect: (TranslationLanguage) -> Unit,
    modifier: Modifier = Modifier,
    overrideLabel: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(
                text = overrideLabel ?: selected.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.displayName) },
                    onClick = {
                        onSelect(lang)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun TextButtonChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = PixelAccentBlue,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = PixelOnSurface
        )
    }
}

@Composable
private fun InlineTextActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1
        )
    }
}

private data class BlockStyleHint(
    val bgColor: Int,
    val useDarkText: Boolean,
    val isBold: Boolean
)

/**
 * Samples a ring of pixels around [normRect] using the MEDIAN RGB channel values so stray
 * neighboring text strokes or icons don't skew the reconstructed background color.
 * Also checks interior contrast stroke density to estimate bold vs regular text weight.
 */
private fun sampleBlockStyle(
    bitmap: Bitmap?,
    normRect: RectF,
    viewportWidth: Float,
    viewportHeight: Float
): BlockStyleHint {
    val fallback = BlockStyleHint(AndroidColor.rgb(15, 23, 42), useDarkText = false, isBold = false)
    if (bitmap == null || bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
        return fallback
    }
    return try {
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val scale = max(viewportWidth / bw, viewportHeight / bh)
        val offsetX = (viewportWidth - bw * scale) / 2f
        val offsetY = (viewportHeight - bh * scale) / 2f

        val left = (((normRect.left * viewportWidth) - offsetX) / scale).toInt().coerceIn(0, bitmap.width - 1)
        val right = (((normRect.right * viewportWidth) - offsetX) / scale).toInt().coerceIn(0, bitmap.width - 1)
        val top = (((normRect.top * viewportHeight) - offsetY) / scale).toInt().coerceIn(0, bitmap.height - 1)
        val bottom = (((normRect.bottom * viewportHeight) - offsetY) / scale).toInt().coerceIn(0, bitmap.height - 1)

        val margin = 3
        val rs = mutableListOf<Int>()
        val gs = mutableListOf<Int>()
        val bs = mutableListOf<Int>()

        fun addPixel(px: Int, py: Int) {
            val c = bitmap.getPixel(
                px.coerceIn(0, bitmap.width - 1),
                py.coerceIn(0, bitmap.height - 1)
            )
            rs.add(AndroidColor.red(c))
            gs.add(AndroidColor.green(c))
            bs.add(AndroidColor.blue(c))
        }

        val steps = 5
        for (i in 0..steps) {
            val frac = i.toFloat() / steps
            val sx = (left + (right - left) * frac).roundToInt()
            val sy = (top + (bottom - top) * frac).roundToInt()
            addPixel(sx, top - margin)
            addPixel(sx, bottom + margin)
            addPixel(left - margin, sy)
            addPixel(right + margin, sy)
        }

        rs.sort()
        gs.sort()
        bs.sort()
        val mid = rs.size / 2
        val bgR = rs[mid]
        val bgG = gs[mid]
        val bgB = bs[mid]
        val bgLum = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB

        // Estimate bold weight from fraction of strong foreground pixels inside the box
        var inkHits = 0
        var total = 0
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        val xStep = max(1, w / 16)
        val yStep = max(1, h / 6)
        var y = top
        while (y <= bottom) {
            var x = left
            while (x <= right) {
                val c = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
                val lum = 0.299f * AndroidColor.red(c) + 0.587f * AndroidColor.green(c) + 0.114f * AndroidColor.blue(c)
                if (kotlin.math.abs(lum - bgLum) > 78f) inkHits++
                total++
                x += xStep
            }
            y += yStep
        }
        val densityRatio = if (total > 0) inkHits.toFloat() / total else 0f

        BlockStyleHint(
            bgColor = AndroidColor.rgb(bgR, bgG, bgB),
            useDarkText = bgLum > 148f,
            isBold = densityRatio > 0.28f
        )
    } catch (_: Exception) {
        fallback
    }
}

private fun computeFittedFontSizeSp(
    text: String,
    widthPx: Int,
    heightPx: Int,
    fontWeight: FontWeight,
    densityScale: Float,
    measureText: (Float) -> androidx.compose.ui.text.TextLayoutResult
): Float {
    val maxCandidate = (heightPx / densityScale.coerceAtLeast(0.8f) * 0.52f).coerceIn(11f, 24f)
    val minCandidate = 9.5f
    if (text.isBlank()) return 12f
    var lo = minCandidate
    var hi = maxCandidate
    var best = minCandidate
    repeat(6) {
        val mid = (lo + hi) / 2f
        val layout = measureText(mid)
        if (!layout.didOverflowHeight && layout.size.height <= heightPx * 1.18f && layout.size.width <= widthPx + 8) {
            best = mid
            lo = mid
        } else {
            hi = mid
        }
    }
    return best
}

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.24f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + inner * 0.4f, center.y - inner * 0.4f, center.x + radius, center.y)
        quadraticTo(center.x + inner * 0.4f, center.y + inner * 0.4f, center.x, center.y + radius)
        quadraticTo(center.x - inner * 0.4f, center.y + inner * 0.4f, center.x - radius, center.y)
        quadraticTo(center.x - inner * 0.4f, center.y - inner * 0.4f, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}
