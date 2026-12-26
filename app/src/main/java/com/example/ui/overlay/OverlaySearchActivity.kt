package com.example.ui.overlay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppSettings
import com.example.data.model.OverlaySessionData
import com.example.data.model.SearchMode
import com.example.data.preferences.SettingsRepository
import com.example.service.ScreenCaptureStore
import com.example.ui.theme.CercleTheme
import kotlinx.coroutines.launch

/**
 * Translucent overlay host launched by CercleAccessibilityService or the Quick Settings tile,
 * allowing circle-to-search and WebView results without leaving the active app.
 */
class OverlaySearchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = SettingsRepository(applicationContext)
        val capturedBitmap = ScreenCaptureStore.getScreenshot()
        val capturedElements = ScreenCaptureStore.getElements()
        val sourceLabel = ScreenCaptureStore.getSourceLabel()

        setContent {
            val settings by repository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            val scope = rememberCoroutineScope()
            var activeSession by remember { mutableStateOf<OverlaySessionData?>(null) }

            CercleTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                BackHandler {
                    if (activeSession != null) {
                        activeSession = null
                    } else {
                        finishOverlay()
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    SelectionOverlayCanvas(
                        backgroundBitmap = capturedBitmap,
                        textElements = capturedElements,
                        sourceLabel = sourceLabel,
                        initialMode = SearchMode.WEB,
                        defaultTargetLanguage = settings.defaultTargetLanguage,
                        preferredTranslationService = settings.defaultTranslationService,
                        hapticEnabled = settings.hapticFeedbackEnabled,
                        lockedSpotlightRect = activeSession?.spotlightRect,
                        isSheetOpen = activeSession != null,
                        onSelectionCompleted = { session ->
                            activeSession = session
                        },
                        onQuickPillSearch = {
                            activeSession = OverlaySessionData(
                                queryText = "",
                                mode = SearchMode.WEB,
                                sourceLabel = sourceLabel
                            )
                        },
                        onDismiss = { finishOverlay() }
                    )

                    activeSession?.let { session ->
                        ResultsBottomSheet(
                            session = session,
                            settings = settings,
                            hasSpotlightBehind = session.spotlightRect != null,
                            onDismiss = { activeSession = null },
                            onRecordHistory = { query, mode, engineName, imagePath ->
                                scope.launch {
                                    repository.addHistoryItem(query, mode, engineName, imagePath)
                                }
                            },
                            onConfirmImageUpload = {
                                scope.launch {
                                    repository.setHasConfirmedImageUpload(true)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun finishOverlay() {
        ScreenCaptureStore.clear()
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    override fun onDestroy() {
        if (isFinishing) {
            ScreenCaptureStore.clear()
        }
        super.onDestroy()
    }
}
