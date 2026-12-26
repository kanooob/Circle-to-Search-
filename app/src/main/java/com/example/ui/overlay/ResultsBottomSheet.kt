package com.example.ui.overlay

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AppSettings
import com.example.data.model.OverlaySessionData
import com.example.data.model.SearchMode
import com.example.data.model.TranslationLanguage
import com.example.util.BrowserLauncher
import com.example.util.ParsedResultsPage
import com.example.util.ResultPageExtractor
import com.example.util.ReverseImageHelper
import com.example.util.ReverseImageSearchClient
import com.example.util.ReverseSearchResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Language
import androidx.compose.ui.graphics.graphicsLayer
import java.io.File

private enum class ImageUploadStatus {
    IDLE,
    AWAITING_CONSENT,
    UPLOADING,
    RESULTS_READY,
    FALLBACK_MANUAL
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ResultsBottomSheet(
    session: OverlaySessionData,
    settings: AppSettings,
    hasSpotlightBehind: Boolean = false,
    onDismiss: () -> Unit,
    onRecordHistory: (query: String, mode: SearchMode, engineName: String, imagePath: String?) -> Unit,
    onConfirmImageUpload: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    // Engines strictly come from Settings (Réglages)
    val webEngine = settings.defaultWebEngine
    val imageEngine = settings.defaultImageEngine
    val translationService = settings.defaultTranslationService
    val preferredBrowser = settings.externalBrowser

    var activeMode by remember(session) { mutableStateOf(session.mode) }
    var queryText by remember(session) { mutableStateOf(session.queryText) }
    var committedQuery by remember(session) { mutableStateOf(session.queryText) }

    var sourceLang by remember { mutableStateOf(TranslationLanguage.AUTO) }
    var targetLang by remember(settings.defaultTargetLanguage) {
        mutableStateOf(settings.defaultTargetLanguage)
    }

    var isExpanded by remember { mutableStateOf(false) }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var currentLoadedUrl by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Real reverse image multipart upload state
    var uploadStatus by remember(session.croppedImagePath, activeMode) {
        mutableStateOf(ImageUploadStatus.IDLE)
    }
    var uploadMessage by remember(session.croppedImagePath, activeMode) {
        mutableStateOf<String?>(null)
    }
    var resolvedImageResultUrl by remember(session.croppedImagePath, imageEngine) {
        mutableStateOf<String?>(null)
    }
    var resolvedImageHtml by remember(session.croppedImagePath, imageEngine) {
        mutableStateOf<Pair<String, String>?>(null)
    }
    var fallbackBase64 by remember(session.croppedImagePath) { mutableStateOf<String?>(null) }
    var usedAutoChooserOnce by remember(session.croppedImagePath) { mutableStateOf(false) }
    var showImageConsentDialog by remember { mutableStateOf(false) }
    var localConsentGranted by remember(settings.hasConfirmedImageUpload) {
        mutableStateOf(settings.hasConfirmedImageUpload)
    }
    var pendingShareAfterConsent by remember { mutableStateOf(false) }

    // Vue Cercle (native redesigned results extracted from the live WebView DOM)
    var useCercleView by remember(session) {
        mutableStateOf(session.mode != SearchMode.TRANSLATE)
    }
    var isBrowsingArticle by remember(session) { mutableStateOf(false) }
    var parsedResults by remember(session.croppedImagePath, activeMode, committedQuery, imageEngine, webEngine) {
        mutableStateOf<ParsedResultsPage?>(null)
    }
    var isExtractingResults by remember(session.croppedImagePath, activeMode, committedQuery, imageEngine, webEngine) {
        mutableStateOf(false)
    }
    var extractionAttemptToken by remember { mutableIntStateOf(0) }

    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val imageChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback != null) {
            callback.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        }
    }

    val activeEngineName = when (activeMode) {
        SearchMode.WEB -> webEngine.displayName
        SearchMode.IMAGE -> imageEngine.displayName
        SearchMode.TRANSLATE -> translationService.displayName
    }

    fun triggerDomExtraction(view: WebView?, pageUrl: String) {
        if (view == null || activeMode == SearchMode.TRANSLATE || isBrowsingArticle) return
        val token = ++extractionAttemptToken
        val isVisual = activeMode == SearchMode.IMAGE
        val engineNameAtCall = activeEngineName
        val script = ResultPageExtractor.buildDomExtractionScript(isVisualSearch = isVisual)

        scope.launch {
            isExtractingResults = true
            val delays = listOf(250L, 850L, 1750L, 2600L)
            var foundAny = false
            for (waitMs in delays) {
                delay(waitMs)
                if (token != extractionAttemptToken) return@launch
                if (isBrowsingArticle || activeMode == SearchMode.TRANSLATE) {
                    isExtractingResults = false
                    return@launch
                }
                val currentWv = webViewRef ?: return@launch
                currentWv.evaluateJavascript(script) { raw ->
                    if (token != extractionAttemptToken) return@evaluateJavascript
                    val parsed = ResultPageExtractor.parseEvaluateJavascriptResult(
                        rawJsResult = raw,
                        sourceUrl = currentWv.url.orEmpty().ifBlank { pageUrl },
                        engineLabel = engineNameAtCall,
                        isVisualSearch = isVisual
                    )
                    if (parsed != null && parsed.hasContent) {
                        val prevCount = (parsedResults?.visualMatches?.size ?: 0) + (parsedResults?.webResults?.size ?: 0)
                        val newCount = parsed.visualMatches.size + parsed.webResults.size
                        if (parsedResults == null || newCount >= prevCount) {
                            parsedResults = parsed
                        }
                        foundAny = true
                        isExtractingResults = false
                    }
                }
                if (foundAny && parsedResults != null &&
                    ((parsedResults?.visualMatches?.size ?: 0) + (parsedResults?.webResults?.size ?: 0)) >= 4
                ) {
                    break
                }
            }
            if (token == extractionAttemptToken) {
                isExtractingResults = false
            }
        }
    }

    fun performReverseImageUpload(forceBypassConsent: Boolean = false) {
        val path = session.croppedImagePath
        if (path.isNullOrBlank()) return
        if (!localConsentGranted && !forceBypassConsent) {
            uploadStatus = ImageUploadStatus.AWAITING_CONSENT
            uploadMessage = "Confirmation requise avant l’envoi vers ${imageEngine.displayName}"
            showImageConsentDialog = true
            return
        }
        scope.launch {
            uploadStatus = ImageUploadStatus.UPLOADING
            uploadMessage = "Envoi de l’image vers ${imageEngine.displayName}…"
            resolvedImageHtml = null
            resolvedImageResultUrl = null
            parsedResults = null
            isBrowsingArticle = false
            loadError = null
            webViewRef?.tag = null

            when (val res = ReverseImageSearchClient.uploadImage(path, imageEngine)) {
                is ReverseSearchResult.RedirectUrl -> {
                    val safeUrl = res.url.takeIf {
                        it.startsWith("https://", ignoreCase = true) ||
                            it.startsWith("http://", ignoreCase = true)
                    }
                    if (safeUrl != null) {
                        resolvedImageResultUrl = safeUrl
                        currentLoadedUrl = safeUrl
                        uploadStatus = ImageUploadStatus.RESULTS_READY
                        uploadMessage = "Résultats visuels de ${imageEngine.displayName}"
                        isExtractingResults = true
                        webViewRef?.let { wv ->
                            wv.tag = safeUrl
                            wv.loadUrl(safeUrl)
                        }
                    } else {
                        uploadStatus = ImageUploadStatus.FALLBACK_MANUAL
                        uploadMessage = "URL de redirection invalide — ouverture de la page d’envoi."
                        currentLoadedUrl = imageEngine.uploadUrl
                        fallbackBase64 = ReverseImageHelper.encodeImageToBase64(path)
                        useCercleView = false
                        webViewRef?.let { wv ->
                            wv.tag = imageEngine.uploadUrl
                            wv.loadUrl(imageEngine.uploadUrl)
                        }
                    }
                }
                is ReverseSearchResult.HtmlContent -> {
                    resolvedImageHtml = res.baseUrl to res.html
                    currentLoadedUrl = res.baseUrl
                    uploadStatus = ImageUploadStatus.RESULTS_READY
                    uploadMessage = "Résultats visuels de ${imageEngine.displayName}"
                    isExtractingResults = true
                    val htmlTag = "html_${res.baseUrl}_${res.html.length}"
                    webViewRef?.let { wv ->
                        wv.tag = htmlTag
                        wv.loadDataWithBaseURL(res.baseUrl, res.html, "text/html", "UTF-8", null)
                    }
                }
                is ReverseSearchResult.FallbackUploadPage -> {
                    uploadStatus = ImageUploadStatus.FALLBACK_MANUAL
                    uploadMessage = res.reason
                    currentLoadedUrl = res.url
                    fallbackBase64 = ReverseImageHelper.encodeImageToBase64(path)
                    useCercleView = false
                    webViewRef?.let { wv ->
                        wv.tag = res.url
                        wv.loadUrl(res.url)
                    }
                }
            }
        }
    }

    // Compute URL for Web & Translate modes (Image mode uses real multipart upload!)
    val directUrl = remember(
        activeMode,
        committedQuery,
        webEngine,
        imageEngine,
        translationService,
        sourceLang,
        targetLang
    ) {
        when (activeMode) {
            SearchMode.WEB -> webEngine.buildUrl(committedQuery.ifBlank { "recherche" })
            SearchMode.TRANSLATE -> translationService.buildUrl(
                committedQuery.ifBlank { "Bonjour" },
                sourceLang.code,
                targetLang.code
            )
            SearchMode.IMAGE -> imageEngine.uploadUrl
        }
    }

    LaunchedEffect(activeMode, directUrl, session.croppedImagePath, imageEngine) {
        loadError = null
        isBrowsingArticle = false
        if (activeMode == SearchMode.IMAGE && !session.croppedImagePath.isNullOrBlank()) {
            useCercleView = true
            if (!localConsentGranted) {
                uploadStatus = ImageUploadStatus.AWAITING_CONSENT
                uploadMessage = "Confirmation requise avant l’envoi vers ${imageEngine.displayName}"
                showImageConsentDialog = true
            } else if (resolvedImageResultUrl == null && resolvedImageHtml == null && uploadStatus != ImageUploadStatus.UPLOADING) {
                onRecordHistory("Recherche visuelle", activeMode, imageEngine.displayName, session.croppedImagePath)
                performReverseImageUpload()
            }
        } else {
            currentLoadedUrl = directUrl
            if (activeMode == SearchMode.WEB) {
                useCercleView = true
                isExtractingResults = true
            } else {
                useCercleView = false
            }
            onRecordHistory(committedQuery, activeMode, activeEngineName, session.croppedImagePath)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("results_bottom_sheet_backdrop")
    ) {
        val fullHeight = maxHeight
        val peekRatio = if (hasSpotlightBehind) 0.56f else 0.68f
        val targetSheetHeight by animateDpAsState(
            targetValue = if (isExpanded) fullHeight * 0.94f else fullHeight * peekRatio,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "sheet_height"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (hasSpotlightBehind) Color.Transparent else Color(0x7A060A14))
                .clickable(onClick = onDismiss)
        )

        AnimatedVisibility(
            visible = true,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(targetSheetHeight)
                    .clickable(enabled = false) {}
                    .testTag("results_bottom_sheet")
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Drag handle
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragAccum = 0f },
                                    onVerticalDrag = { _, dragAmount -> dragAccum += dragAmount },
                                    onDragEnd = {
                                        when {
                                            dragAccum < -55f -> isExpanded = true
                                            dragAccum > 130f && isExpanded -> isExpanded = false
                                            dragAccum > 140f && !isExpanded -> onDismiss()
                                        }
                                    }
                                )
                            }
                            .clickable { isExpanded = !isExpanded }
                            .padding(top = 10.dp, bottom = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }

                    // Multisearch Pill Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                if (!session.croppedImagePath.isNullOrBlank() && File(session.croppedImagePath).exists()) {
                                    AsyncImage(
                                        model = File(session.croppedImagePath),
                                        contentDescription = "Zone sélectionnée",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant,
                                                RoundedCornerShape(10.dp)
                                            )
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .size(20.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                if (activeMode == SearchMode.IMAGE) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Recherche par image",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = uploadMessage ?: "Via $activeEngineName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (uploadStatus == ImageUploadStatus.UPLOADING) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp)
                                                .size(18.dp)
                                        )
                                    } else {
                                        IconButton(
                                            onClick = { performReverseImageUpload() },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = "Relancer la recherche visuelle",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                } else {
                                    BasicTextField(
                                        value = queryText,
                                        onValueChange = { queryText = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                committedQuery = queryText
                                                focusManager.clearFocus()
                                            }
                                        ),
                                        decorationBox = { innerTextField ->
                                            if (queryText.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.panel_search_hint),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            innerTextField()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 6.dp)
                                            .testTag("sheet_query_input")
                                    )

                                    IconButton(
                                        onClick = {
                                            committedQuery = queryText
                                            focusManager.clearFocus()
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Search,
                                            contentDescription = "Rechercher",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("sheet_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.panel_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Mode & action pills (NO engine switchers — engines are configured in Réglages!)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        ModeActionPill(
                            label = "Tout",
                            icon = Icons.Outlined.Public,
                            selected = activeMode == SearchMode.WEB,
                            accent = MaterialTheme.colorScheme.primary,
                            tag = "sheet_tab_web",
                            onClick = {
                                if (queryText.isBlank() && session.ocrText.isNotBlank()) {
                                    queryText = session.ocrText
                                    committedQuery = session.ocrText
                                }
                                activeMode = SearchMode.WEB
                            }
                        )
                        ModeActionPill(
                            label = "Visuel",
                            icon = Icons.Outlined.ImageSearch,
                            selected = activeMode == SearchMode.IMAGE,
                            accent = MaterialTheme.colorScheme.secondary,
                            tag = "sheet_tab_image",
                            onClick = { activeMode = SearchMode.IMAGE }
                        )
                        ModeActionPill(
                            label = "Traduire",
                            icon = Icons.Outlined.Translate,
                            selected = activeMode == SearchMode.TRANSLATE,
                            accent = MaterialTheme.colorScheme.tertiary,
                            tag = "sheet_tab_translate",
                            onClick = {
                                if (queryText.isBlank() && session.ocrText.isNotBlank()) {
                                    queryText = session.ocrText
                                    committedQuery = session.ocrText
                                }
                                activeMode = SearchMode.TRANSLATE
                            }
                        )

                        if (activeMode != SearchMode.IMAGE && queryText.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { BrowserLauncher.copyText(context, queryText) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = stringResource(R.string.panel_copy_query),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Copier",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (activeMode == SearchMode.IMAGE && !session.croppedImagePath.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        if (!localConsentGranted) {
                                            pendingShareAfterConsent = true
                                            showImageConsentDialog = true
                                        } else {
                                            BrowserLauncher.shareImageToEngine(
                                                context,
                                                session.croppedImagePath,
                                                imageEngine
                                            )
                                        }
                                    }
                                    .testTag("sheet_share_image_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Envoyer à ${imageEngine.displayName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        if (activeMode != SearchMode.TRANSLATE) {
                            ModeActionPill(
                                label = if (useCercleView && !isBrowsingArticle) "Site original" else "Vue Cercle",
                                icon = if (useCercleView && !isBrowsingArticle) Icons.Outlined.Language else Icons.Outlined.AutoAwesome,
                                selected = useCercleView && !isBrowsingArticle,
                                accent = MaterialTheme.colorScheme.primary,
                                tag = "sheet_toggle_cercle_view",
                                onClick = {
                                    if (isBrowsingArticle) {
                                        isBrowsingArticle = false
                                        useCercleView = true
                                    } else {
                                        useCercleView = !useCercleView
                                    }
                                }
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = activeEngineName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Show OCR text read from image with quick actions
                    if (activeMode == SearchMode.IMAGE && session.ocrText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Texte lu : « ${session.ocrText} »",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { BrowserLauncher.copyText(context, session.ocrText) }) {
                                    Text("Copier", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    onClick = {
                                        queryText = session.ocrText
                                        committedQuery = session.ocrText
                                        activeMode = SearchMode.WEB
                                    }
                                ) {
                                    Text("Chercher", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    onClick = {
                                        queryText = session.ocrText
                                        committedQuery = session.ocrText
                                        activeMode = SearchMode.TRANSLATE
                                    }
                                ) {
                                    Text("Traduire", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    if (activeMode == SearchMode.TRANSLATE) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            LanguageDropdownChip(
                                selected = sourceLang,
                                options = TranslationLanguage.entries,
                                modifier = Modifier.weight(1f),
                                onSelect = { sourceLang = it }
                            )
                            IconButton(
                                onClick = {
                                    if (sourceLang != TranslationLanguage.AUTO) {
                                        val prevSrc = sourceLang
                                        sourceLang = targetLang
                                        targetLang = prevSrc
                                    }
                                },
                                modifier = Modifier.testTag("swap_languages_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SwapHoriz,
                                    contentDescription = stringResource(R.string.panel_swap_languages),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            LanguageDropdownChip(
                                selected = targetLang,
                                options = TranslationLanguage.targets(),
                                modifier = Modifier.weight(1f),
                                onSelect = { targetLang = it }
                            )
                        }
                    }

                    // Progress bar
                    if ((isLoading && loadProgress in 1..99) || uploadStatus == ImageUploadStatus.UPLOADING) {
                        if (uploadStatus == ImageUploadStatus.UPLOADING) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { loadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp),
                                color = when (activeMode) {
                                    SearchMode.WEB -> MaterialTheme.colorScheme.primary
                                    SearchMode.IMAGE -> MaterialTheme.colorScheme.secondary
                                    SearchMode.TRANSLATE -> MaterialTheme.colorScheme.tertiary
                                }
                            )
                        }
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    // Embedded WebView (always alive underneath for JS hydration & DOM extraction) + Vue Cercle native overlay
                    val showNativeOverlay =
                        useCercleView &&
                            !isBrowsingArticle &&
                            activeMode != SearchMode.TRANSLATE &&
                            uploadStatus != ImageUploadStatus.UPLOADING &&
                            uploadStatus != ImageUploadStatus.AWAITING_CONSENT

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    val webSettings = getSettings()
                                    webSettings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        loadWithOverviewMode = true
                                        useWideViewPort = true
                                        builtInZoomControls = true
                                        displayZoomControls = false
                                        allowFileAccess = false
                                        allowContentAccess = true
                                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                        setSupportMultipleWindows(false)
                                        userAgentString =
                                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            isLoading = true
                                            loadError = null
                                            if (!url.isNullOrBlank()) currentLoadedUrl = url
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                            if (!url.isNullOrBlank()) currentLoadedUrl = url

                                            // Trigger live DOM extraction into Cercle's native DA view
                                            if (activeMode != SearchMode.TRANSLATE && !isBrowsingArticle &&
                                                uploadStatus != ImageUploadStatus.FALLBACK_MANUAL
                                            ) {
                                                triggerDomExtraction(view, url.orEmpty())
                                            }

                                            // Backup JS injection ONLY when direct HTTP multipart returned FallbackUploadPage
                                            if (activeMode == SearchMode.IMAGE &&
                                                uploadStatus == ImageUploadStatus.FALLBACK_MANUAL &&
                                                !fallbackBase64.isNullOrBlank()
                                            ) {
                                                view?.evaluateJavascript(
                                                    ReverseImageHelper.buildAutoUploadScript(fallbackBase64!!),
                                                    null
                                                )
                                            }
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                isLoading = false
                                                isExtractingResults = false
                                                loadError = "Connexion impossible dans le panneau intégré."
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri = request?.url ?: return false
                                            val scheme = uri.scheme?.lowercase().orEmpty()
                                            if (scheme == "http" || scheme == "https") return false
                                            BrowserLauncher.openUrl(ctx, uri.toString(), preferredBrowser)
                                            return true
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgress = newProgress
                                            if (newProgress == 100) isLoading = false
                                        }

                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            callback: ValueCallback<Array<Uri>>?,
                                            params: FileChooserParams?
                                        ): Boolean {
                                            val cropPath = session.croppedImagePath
                                            if (activeMode == SearchMode.IMAGE && !usedAutoChooserOnce && !cropPath.isNullOrBlank()) {
                                                val uri = BrowserLauncher.getFileProviderUri(ctx, cropPath)
                                                if (uri != null && callback != null) {
                                                    usedAutoChooserOnce = true
                                                    callback.onReceiveValue(arrayOf(uri))
                                                    return true
                                                }
                                            }
                                            filePathCallback?.onReceiveValue(null)
                                            filePathCallback = callback
                                            imageChooserLauncher.launch("image/*")
                                            return true
                                        }
                                    }
                                    webViewRef = this
                                    if (activeMode != SearchMode.IMAGE || session.croppedImagePath.isNullOrBlank()) {
                                        loadUrl(directUrl)
                                    }
                                }
                            },
                            update = { webView ->
                                if (isBrowsingArticle) return@AndroidView
                                if (activeMode != SearchMode.IMAGE) {
                                    if (webView.tag != directUrl) {
                                        webView.tag = directUrl
                                        webView.loadUrl(directUrl)
                                    }
                                } else {
                                    val htmlPair = resolvedImageHtml
                                    val resUrl = resolvedImageResultUrl
                                    when {
                                        htmlPair != null && webView.tag != "html_${htmlPair.first}_${htmlPair.second.length}" -> {
                                            webView.tag = "html_${htmlPair.first}_${htmlPair.second.length}"
                                            webView.loadDataWithBaseURL(htmlPair.first, htmlPair.second, "text/html", "UTF-8", null)
                                        }
                                        resUrl != null && webView.tag != resUrl -> {
                                            webView.tag = resUrl
                                            webView.loadUrl(resUrl)
                                        }
                                        uploadStatus == ImageUploadStatus.FALLBACK_MANUAL &&
                                            currentLoadedUrl.isNotBlank() &&
                                            webView.tag != currentLoadedUrl -> {
                                            webView.tag = currentLoadedUrl
                                            webView.loadUrl(currentLoadedUrl)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (showNativeOverlay) 0f else 1f }
                                .testTag("results_webview")
                        )

                        // Redesigned native "Vue Cercle" matching the app's exact artistic direction
                        if (showNativeOverlay) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                NativeResultsView(
                                    parsedPage = parsedResults,
                                    isExtracting = isExtractingResults || isLoading,
                                    isVisualSearch = activeMode == SearchMode.IMAGE,
                                    croppedImagePath = session.croppedImagePath,
                                    engineName = activeEngineName,
                                    onOpenInWebView = { targetUrl ->
                                        isBrowsingArticle = true
                                        useCercleView = false
                                        currentLoadedUrl = targetUrl
                                        webViewRef?.let { wv ->
                                            wv.tag = targetUrl
                                            wv.loadUrl(targetUrl)
                                        }
                                    },
                                    onOpenExternal = { targetUrl ->
                                        BrowserLauncher.openUrl(context, targetUrl, preferredBrowser)
                                    },
                                    onSearchRelatedQuery = { related ->
                                        queryText = related
                                        committedQuery = related
                                        parsedResults = null
                                        isBrowsingArticle = false
                                        activeMode = SearchMode.WEB
                                        useCercleView = true
                                    },
                                    onSwitchToOriginalSite = {
                                        useCercleView = false
                                    }
                                )
                            }
                        }

                        // Waiting state when user has not yet confirmed first external image upload
                        if (activeMode == SearchMode.IMAGE && uploadStatus == ImageUploadStatus.AWAITING_CONSENT) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("image_upload_waiting_state")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                ) {
                                    if (!session.croppedImagePath.isNullOrBlank() && File(session.croppedImagePath).exists()) {
                                        AsyncImage(
                                            model = File(session.croppedImagePath),
                                            contentDescription = "Aperçu de la zone recadrée",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clip(RoundedCornerShape(20.dp))
                                                .border(
                                                    1.5.dp,
                                                    MaterialTheme.colorScheme.outlineVariant,
                                                    RoundedCornerShape(20.dp)
                                                )
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                    Text(
                                        text = "Envoi en attente de confirmation",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "L’image recadrée sera envoyée vers ${imageEngine.displayName}. L’OCR reste local sur l’appareil.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(
                                        onClick = { showImageConsentDialog = true },
                                        modifier = Modifier.testTag("image_upload_request_consent_button")
                                    ) {
                                        Text(stringResource(R.string.image_upload_consent_accept))
                                    }
                                }
                            }
                        }

                        // Visual scanning overlay while multipart upload runs
                        if (activeMode == SearchMode.IMAGE && uploadStatus == ImageUploadStatus.UPLOADING) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                ) {
                                    if (!session.croppedImagePath.isNullOrBlank() && File(session.croppedImagePath).exists()) {
                                        AsyncImage(
                                            model = File(session.croppedImagePath),
                                            contentDescription = "Image en cours d’analyse",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clip(RoundedCornerShape(20.dp))
                                                .border(
                                                    2.dp,
                                                    MaterialTheme.colorScheme.secondary,
                                                    RoundedCornerShape(20.dp)
                                                )
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Envoi réel de l’image vers ${imageEngine.displayName}…",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Recherche visuelle sur les pixels recadrés",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (loadError != null && uploadStatus != ImageUploadStatus.UPLOADING) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WifiOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = loadError ?: "",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Button(
                                        onClick = {
                                            if (activeMode == SearchMode.IMAGE && !session.croppedImagePath.isNullOrBlank()) {
                                                BrowserLauncher.shareImageToEngine(
                                                    context,
                                                    session.croppedImagePath,
                                                    imageEngine
                                                )
                                            } else {
                                                BrowserLauncher.openUrl(
                                                    context,
                                                    currentLoadedUrl.ifBlank { directUrl },
                                                    preferredBrowser
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (activeMode == SearchMode.IMAGE) {
                                                "Ouvrir dans ${imageEngine.displayName}"
                                            } else {
                                                stringResource(
                                                    R.string.panel_open_external,
                                                    preferredBrowser.displayName
                                                )
                                            }
                                        )
                                    }
                                    TextButton(onClick = {
                                        loadError = null
                                        if (activeMode == SearchMode.IMAGE) {
                                            performReverseImageUpload()
                                        } else {
                                            webViewRef?.reload()
                                        }
                                    }) {
                                        Text("Réessayer")
                                    }
                                }
                            }
                        }
                    }

                    // Bottom browser bar
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (isBrowsingArticle) {
                                        isBrowsingArticle = false
                                        useCercleView = true
                                    } else {
                                        webViewRef?.goBack()
                                    }
                                },
                                enabled = canGoBack || isBrowsingArticle
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = stringResource(R.string.panel_back),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                enabled = canGoForward
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = stringResource(R.string.panel_forward),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    loadError = null
                                    if (activeMode == SearchMode.IMAGE) {
                                        performReverseImageUpload()
                                    } else {
                                        webViewRef?.reload()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.panel_reload),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    if (activeMode == SearchMode.IMAGE && !session.croppedImagePath.isNullOrBlank()) {
                                        if (!localConsentGranted) {
                                            pendingShareAfterConsent = true
                                            showImageConsentDialog = true
                                        } else {
                                            BrowserLauncher.shareImageToEngine(
                                                context,
                                                session.croppedImagePath,
                                                imageEngine
                                            )
                                        }
                                    } else {
                                        BrowserLauncher.openUrl(
                                            context,
                                            currentLoadedUrl.ifBlank { directUrl },
                                            preferredBrowser
                                        )
                                    }
                                }
                                .testTag("open_external_browser_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (activeMode == SearchMode.IMAGE) {
                                        imageEngine.displayName
                                    } else {
                                        preferredBrowser.displayName
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showImageConsentDialog) {
            AlertDialog(
                onDismissRequest = {
                    showImageConsentDialog = false
                    pendingShareAfterConsent = false
                },
                title = {
                    Text(
                        text = stringResource(R.string.image_upload_consent_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.image_upload_consent_body, imageEngine.displayName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showImageConsentDialog = false
                            localConsentGranted = true
                            onConfirmImageUpload()
                            onRecordHistory("Recherche visuelle", activeMode, imageEngine.displayName, session.croppedImagePath)
                            if (pendingShareAfterConsent && !session.croppedImagePath.isNullOrBlank()) {
                                pendingShareAfterConsent = false
                                BrowserLauncher.shareImageToEngine(
                                    context,
                                    session.croppedImagePath,
                                    imageEngine
                                )
                            } else {
                                performReverseImageUpload(forceBypassConsent = true)
                            }
                        },
                        modifier = Modifier.testTag("image_upload_consent_accept")
                    ) {
                        Text(stringResource(R.string.image_upload_consent_accept))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showImageConsentDialog = false
                            pendingShareAfterConsent = false
                        },
                        modifier = Modifier.testTag("image_upload_consent_cancel")
                    ) {
                        Text(stringResource(R.string.image_upload_consent_cancel))
                    }
                },
                modifier = Modifier.testTag("image_upload_consent_dialog")
            )
        }
    }
}

@Composable
private fun ModeActionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.dp,
            color = if (selected) accent else Color.Transparent
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LanguageDropdownChip(
    selected: TranslationLanguage,
    options: List<TranslationLanguage>,
    onSelect: (TranslationLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = true }
        ) {
            Text(
                text = selected.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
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
