package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.model.ActivationGesture
import com.example.data.model.AppSettings
import com.example.data.model.ExternalBrowser
import com.example.data.model.FloatingSide
import com.example.data.model.ImageSearchEngine
import com.example.data.model.OverlaySessionData
import com.example.data.model.RecentSearchItem
import com.example.data.model.ScreenTextElement
import com.example.data.model.SearchMode
import com.example.data.model.ThemeMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.TranslationService
import com.example.data.model.WebSearchEngine
import com.example.data.preferences.SettingsRepository
import com.example.service.ScreenCaptureStore
import com.example.util.BrowserLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MainDestination(val label: String) {
    HOME("Recherche"),
    HISTORY("Récents"),
    SETTINGS("Réglages")
}

data class OverlayUiState(
    val visible: Boolean = false,
    val bitmap: Bitmap? = null,
    val elements: List<ScreenTextElement> = emptyList(),
    val initialMode: SearchMode = SearchMode.WEB,
    val sourceLabel: String = "Scène de démonstration"
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application.applicationContext)

    val settings: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val history: StateFlow<List<RecentSearchItem>> = repository.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val isServiceRunning: StateFlow<Boolean> = ScreenCaptureStore.isServiceRunning

    private val _currentDestination = MutableStateFlow(MainDestination.HOME)
    val currentDestination: StateFlow<MainDestination> = _currentDestination.asStateFlow()

    private val _overlayState = MutableStateFlow(OverlayUiState())
    val overlayState: StateFlow<OverlayUiState> = _overlayState.asStateFlow()

    private val _activeSession = MutableStateFlow<OverlaySessionData?>(null)
    val activeSession: StateFlow<OverlaySessionData?> = _activeSession.asStateFlow()

    private val _showDisclosureDialog = MutableStateFlow(false)
    val showDisclosureDialog: StateFlow<Boolean> = _showDisclosureDialog.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun navigateTo(destination: MainDestination) {
        _currentDestination.value = destination
    }

    fun openDisclosureDialog() {
        _showDisclosureDialog.value = true
    }

    fun dismissDisclosureDialog() {
        _showDisclosureDialog.value = false
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun launchDemoOverlay(initialMode: SearchMode = SearchMode.WEB) {
        viewModelScope.launch {
            val demoBitmap = withContext(Dispatchers.IO) {
                BitmapFactory.decodeResource(
                    getApplication<Application>().resources,
                    R.drawable.img_demo_scene
                )
            }
            _overlayState.value = OverlayUiState(
                visible = true,
                bitmap = demoBitmap,
                elements = emptyList(),
                initialMode = initialMode,
                sourceLabel = "Scène de démonstration"
            )
        }
    }

    fun launchOverlayForPickedImage(uri: Uri) {
        viewModelScope.launch {
            val bitmap = BrowserLauncher.saveUriToTempCapture(getApplication(), uri)
            if (bitmap != null) {
                _overlayState.value = OverlayUiState(
                    visible = true,
                    bitmap = bitmap,
                    elements = emptyList(),
                    initialMode = SearchMode.IMAGE,
                    sourceLabel = "Image importée"
                )
            } else {
                _snackbarMessage.value = "Impossible d’ouvrir cette image."
            }
        }
    }

    fun launchSystemCaptureOrDemo() {
        val triggered = ScreenCaptureStore.triggerOverlayFromExternal()
        if (!triggered) {
            launchDemoOverlay(SearchMode.WEB)
        }
    }

    fun dismissOverlay() {
        val old = _overlayState.value.bitmap
        _overlayState.value = OverlayUiState(visible = false)
        if (old != null && !old.isRecycled) {
            old.recycle()
        }
    }

    fun onOverlaySelectionCompleted(session: OverlaySessionData) {
        _activeSession.value = session
    }

    fun openQuickSearch(query: String, mode: SearchMode = SearchMode.WEB) {
        _activeSession.value = OverlaySessionData(
            queryText = query,
            mode = mode,
            croppedImagePath = null,
            sourceLabel = "Recherche directe"
        )
    }

    fun reopenHistoryItem(item: RecentSearchItem) {
        val validPath = item.imagePath?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
        _activeSession.value = OverlaySessionData(
            queryText = item.query,
            mode = item.mode,
            croppedImagePath = validPath,
            sourceLabel = "Historique local"
        )
    }

    fun dismissResultsSheet() {
        _activeSession.value = null
    }

    fun recordHistory(query: String, mode: SearchMode, engineName: String, imagePath: String?) {
        viewModelScope.launch {
            repository.addHistoryItem(query, mode, engineName, imagePath)
        }
    }

    fun deleteHistoryItem(id: String) {
        viewModelScope.launch {
            repository.deleteHistoryItem(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _snackbarMessage.value = "Historique local effacé."
        }
    }

    fun clearTemporaryCache() {
        viewModelScope.launch {
            val bytes = repository.clearTemporaryCache()
            val kb = bytes / 1024
            _snackbarMessage.value = if (bytes > 0) {
                "Cache temporaire vidé (${kb.coerceAtLeast(1)} Ko libérés)."
            } else {
                "Aucun fichier temporaire à supprimer."
            }
        }
    }

    fun setDefaultWebEngine(engine: WebSearchEngine) {
        viewModelScope.launch { repository.setDefaultWebEngine(engine) }
    }

    fun setDefaultImageEngine(engine: ImageSearchEngine) {
        viewModelScope.launch { repository.setDefaultImageEngine(engine) }
    }

    fun setDefaultTranslationService(service: TranslationService) {
        viewModelScope.launch { repository.setDefaultTranslationService(service) }
    }

    fun setDefaultTargetLanguage(language: TranslationLanguage) {
        viewModelScope.launch { repository.setDefaultTargetLanguage(language) }
    }

    fun setExternalBrowser(browser: ExternalBrowser) {
        viewModelScope.launch { repository.setExternalBrowser(browser) }
    }

    fun setActivationGesture(gesture: ActivationGesture) {
        viewModelScope.launch { repository.setActivationGesture(gesture) }
    }

    fun setFloatingButtonEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setFloatingButtonEnabled(enabled) }
    }

    fun setFloatingSide(side: FloatingSide) {
        viewModelScope.launch { repository.setFloatingSide(side) }
    }

    fun setFloatingOpacity(opacity: Float) {
        viewModelScope.launch { repository.setFloatingOpacity(opacity) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticFeedbackEnabled(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun setSaveLocalHistory(enabled: Boolean) {
        viewModelScope.launch { repository.setSaveLocalHistory(enabled) }
    }

    fun setHasConfirmedImageUpload(confirmed: Boolean) {
        viewModelScope.launch { repository.setHasConfirmedImageUpload(confirmed) }
    }
}
