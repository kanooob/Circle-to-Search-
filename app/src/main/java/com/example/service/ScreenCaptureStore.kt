package com.example.service

import android.graphics.Bitmap
import com.example.data.model.ScreenTextElement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Ephemeral in-memory bridge between CercleAccessibilityService and OverlaySearchActivity.
 * Nothing is written to disk or sent externally unless the user explicitly runs a search.
 */
object ScreenCaptureStore {

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    @Volatile
    private var activeScreenshot: Bitmap? = null

    @Volatile
    private var activeElements: List<ScreenTextElement> = emptyList()

    @Volatile
    private var activePackageLabel: String = "Écran actif"

    @Volatile
    private var serviceRef: WeakReference<CercleAccessibilityService>? = null

    fun attachService(service: CercleAccessibilityService) {
        serviceRef = WeakReference(service)
        _isServiceRunning.value = true
    }

    fun detachService() {
        serviceRef = null
        _isServiceRunning.value = false
    }

    fun triggerOverlayFromExternal(): Boolean {
        val service = serviceRef?.get() ?: return false
        service.captureAndLaunchOverlay()
        return true
    }

    fun storeCapture(
        bitmap: Bitmap?,
        elements: List<ScreenTextElement>,
        sourceLabel: String
    ) {
        clear()
        activeScreenshot = bitmap
        activeElements = elements
        activePackageLabel = sourceLabel
    }

    fun getScreenshot(): Bitmap? = activeScreenshot

    fun getElements(): List<ScreenTextElement> = activeElements

    fun getSourceLabel(): String = activePackageLabel

    fun clear() {
        val old = activeScreenshot
        activeScreenshot = null
        activeElements = emptyList()
        activePackageLabel = "Écran actif"
        if (old != null && !old.isRecycled) {
            old.recycle()
        }
    }
}
