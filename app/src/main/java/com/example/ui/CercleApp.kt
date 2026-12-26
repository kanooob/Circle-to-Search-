package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.ActivationGesture
import com.example.data.model.FloatingSide
import com.example.data.model.SearchMode
import com.example.ui.overlay.ResultsBottomSheet
import com.example.ui.overlay.SelectionOverlayCanvas
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.HaloMid
import com.example.ui.theme.HaloStart
import com.example.util.BrowserLauncher
import kotlin.math.roundToInt

@Composable
fun CercleApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val isServiceRunning by viewModel.isServiceRunning.collectAsStateWithLifecycle()
    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val overlayState by viewModel.overlayState.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val showDisclosure by viewModel.showDisclosureDialog.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var isAccessibilityEnabled by remember {
        mutableStateOf(BrowserLauncher.isAccessibilityServiceEnabled(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled = BrowserLauncher.isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isServiceRunning) {
        if (isServiceRunning) isAccessibilityEnabled = true
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Back stack behavior for overlays and secondary tabs
    BackHandler(enabled = activeSession != null || overlayState.visible || destination != MainDestination.HOME) {
        when {
            activeSession != null -> viewModel.dismissResultsSheet()
            overlayState.visible -> viewModel.dismissOverlay()
            destination != MainDestination.HOME -> viewModel.navigateTo(MainDestination.HOME)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val maxHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        var floatingOffsetY by remember { mutableFloatStateOf(maxHeightPx * 0.48f) }

        val showInAppFloatingBubble = !overlayState.visible &&
            activeSession == null &&
            settings.floatingButtonEnabled &&
            (settings.activationGesture == ActivationGesture.FLOATING_BUTTON ||
                settings.activationGesture == ActivationGesture.BOTH)

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = dest == destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = when (dest) {
                                            MainDestination.HOME -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
                                            MainDestination.HISTORY -> if (selected) Icons.Filled.History else Icons.Outlined.History
                                            MainDestination.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
                                        },
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        MainDestination.entries.forEach { dest ->
                            val selected = dest == destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = when (dest) {
                                            MainDestination.HOME -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
                                            MainDestination.HISTORY -> if (selected) Icons.Filled.History else Icons.Outlined.History
                                            MainDestination.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
                                        },
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (destination) {
                        MainDestination.HOME -> HomeScreen(
                            settings = settings,
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            onLaunchOverlay = { mode -> viewModel.launchDemoOverlay(mode) },
                            onPickImageUri = { uri -> viewModel.launchOverlayForPickedImage(uri) },
                            onQuickSearch = { query, mode -> viewModel.openQuickSearch(query, mode) },
                            onOpenAccessibilityDisclosure = { viewModel.openDisclosureDialog() },
                            onOpenSettings = { viewModel.navigateTo(MainDestination.SETTINGS) }
                        )

                        MainDestination.HISTORY -> HistoryScreen(
                            history = history,
                            saveLocalHistory = settings.saveLocalHistory,
                            onItemClick = { item -> viewModel.reopenHistoryItem(item) },
                            onDeleteItem = { id -> viewModel.deleteHistoryItem(id) },
                            onClearAll = { viewModel.clearHistory() }
                        )

                        MainDestination.SETTINGS -> SettingsScreen(
                            settings = settings,
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            onSetWebEngine = viewModel::setDefaultWebEngine,
                            onSetImageEngine = viewModel::setDefaultImageEngine,
                            onSetTranslationService = viewModel::setDefaultTranslationService,
                            onSetTargetLanguage = viewModel::setDefaultTargetLanguage,
                            onSetExternalBrowser = viewModel::setExternalBrowser,
                            onSetActivationGesture = viewModel::setActivationGesture,
                            onSetFloatingEnabled = viewModel::setFloatingButtonEnabled,
                            onSetFloatingSide = viewModel::setFloatingSide,
                            onSetFloatingOpacity = viewModel::setFloatingOpacity,
                            onSetHapticEnabled = viewModel::setHapticFeedbackEnabled,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetDynamicColor = viewModel::setDynamicColor,
                            onSetSaveLocalHistory = viewModel::setSaveLocalHistory,
                            onClearHistory = viewModel::clearHistory,
                            onClearTempCache = viewModel::clearTemporaryCache,
                            onOpenAccessibilityDisclosure = viewModel::openDisclosureDialog
                        )
                    }
                }
            }
        }

        // Draggable in-app Floating Trigger Bubble (mirrors the system-wide Accessibility bubble)
        if (showInAppFloatingBubble) {
            val alignment = if (settings.floatingSide == FloatingSide.LEFT) {
                Alignment.TopStart
            } else {
                Alignment.TopEnd
            }
            val safeMinY = with(LocalDensity.current) { 96.dp.toPx() }
            val safeMaxY = (maxHeightPx - with(LocalDensity.current) { 180.dp.toPx() }).coerceAtLeast(safeMinY)

            Box(
                modifier = Modifier
                    .align(alignment)
                    .offset {
                        IntOffset(
                            x = if (settings.floatingSide == FloatingSide.LEFT) 22 else -22,
                            y = floatingOffsetY.coerceIn(safeMinY, safeMaxY).roundToInt()
                        )
                    }
                    .pointerInput(maxHeightPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            floatingOffsetY = (floatingOffsetY + dragAmount.y).coerceIn(safeMinY, safeMaxY)
                        }
                    }
                    .alpha(settings.floatingOpacity)
                    .shadow(10.dp, CircleShape)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(HaloStart, HaloMid))
                    )
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    .clickable { viewModel.launchDemoOverlay(SearchMode.WEB) }
                    .testTag("in_app_floating_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_tile_cercle),
                    contentDescription = "Déclencher Cercle",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Interactive Circle to Search Overlay (stays alive behind the 56% sheet to keep the circled object spotlighted!)
        AnimatedVisibility(
            visible = overlayState.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            SelectionOverlayCanvas(
                backgroundBitmap = overlayState.bitmap,
                textElements = overlayState.elements,
                sourceLabel = overlayState.sourceLabel,
                initialMode = overlayState.initialMode,
                defaultTargetLanguage = settings.defaultTargetLanguage,
                preferredTranslationService = settings.defaultTranslationService,
                hapticEnabled = settings.hapticFeedbackEnabled,
                lockedSpotlightRect = activeSession?.spotlightRect,
                isSheetOpen = activeSession != null,
                onSelectionCompleted = { session -> viewModel.onOverlaySelectionCompleted(session) },
                onQuickPillSearch = { viewModel.openQuickSearch("", SearchMode.WEB) },
                onOpenSettings = { viewModel.navigateTo(MainDestination.SETTINGS) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        // Sliding Results Bottom Sheet with embedded WebView
        activeSession?.let { session ->
            ResultsBottomSheet(
                session = session,
                settings = settings,
                hasSpotlightBehind = overlayState.visible && session.spotlightRect != null,
                onDismiss = { viewModel.dismissResultsSheet() },
                onRecordHistory = viewModel::recordHistory,
                onConfirmImageUpload = { viewModel.setHasConfirmedImageUpload(true) }
            )
        }

        // Prominent Accessibility Disclosure Modal
        if (showDisclosure) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissDisclosureDialog() },
                icon = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(24.dp)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.disclosure_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.disclosure_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.dismissDisclosureDialog()
                            BrowserLauncher.openAccessibilitySettings(context)
                        },
                        modifier = Modifier.testTag("disclosure_accept_button")
                    ) {
                        Text(stringResource(R.string.disclosure_accept))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissDisclosureDialog() }) {
                        Text(stringResource(R.string.disclosure_cancel))
                    }
                },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
            )
        }
    }
}
