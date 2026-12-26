package com.example.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import com.example.R
import com.example.data.model.ActivationGesture
import com.example.data.model.AppSettings
import com.example.data.model.FloatingSide
import com.example.data.model.ScreenTextElement
import com.example.data.preferences.SettingsRepository
import com.example.ui.overlay.OverlaySearchActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

class CercleAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepository: SettingsRepository

    private var currentSettings = AppSettings()
    private var floatingView: View? = null
    private var floatingParams: WindowManager.LayoutParams? = null
    private var navPillView: View? = null
    private var navPillParams: WindowManager.LayoutParams? = null

    private var lastSourcePackage: String = "Écran actif"
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settingsRepository = SettingsRepository(applicationContext)
        ScreenCaptureStore.attachService(this)

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                syncOverlayTriggers(settings)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != packageName) {
            lastSourcePackage = resolveAppLabel(pkg)
        }
    }

    override fun onInterrupt() {
        // No continuous feedback to interrupt.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownOverlays()
        ScreenCaptureStore.detachService()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownOverlays()
        ScreenCaptureStore.detachService()
        serviceScope.cancel()
        super.onDestroy()
    }

    fun captureAndLaunchOverlay() {
        performHapticPulse()

        // Extract visible text nodes first (works on Android 10+ API 29)
        val nodes = collectScreenTextElements()
        val label = lastSourcePackage

        // Hide trigger overlays briefly so they aren't captured
        floatingView?.visibility = View.INVISIBLE
        navPillView?.visibility = View.INVISIBLE

        mainHandler.postDelayed({
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val softBitmap = try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(
                                    screenshot.hardwareBuffer,
                                    screenshot.colorSpace
                                )
                                val copied = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap?.recycle()
                                screenshot.hardwareBuffer.close()
                                copied
                            } catch (_: Exception) {
                                null
                            }
                            restoreTriggerVisibility()
                            ScreenCaptureStore.storeCapture(softBitmap, nodes, label)
                            launchOverlayActivity()
                        }

                        override fun onFailure(errorCode: Int) {
                            restoreTriggerVisibility()
                            ScreenCaptureStore.storeCapture(null, nodes, label)
                            launchOverlayActivity()
                        }
                    }
                )
            } else {
                // Android < 11 (API < 30): AccessibilityService.takeScreenshot is unavailable.
                restoreTriggerVisibility()
                ScreenCaptureStore.storeCapture(null, nodes, label)
                launchOverlayActivity()
            }
        }, 90L)
    }

    private fun restoreTriggerVisibility() {
        floatingView?.visibility = View.VISIBLE
        navPillView?.visibility = View.VISIBLE
    }

    private fun launchOverlayActivity() {
        val intent = Intent(this, OverlaySearchActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        startActivity(intent)
    }

    private fun syncOverlayTriggers(settings: AppSettings) {
        val showFloating = settings.floatingButtonEnabled &&
            (settings.activationGesture == ActivationGesture.FLOATING_BUTTON ||
                settings.activationGesture == ActivationGesture.BOTH)
        val showNavPill =
            settings.activationGesture == ActivationGesture.NAV_BAR_LONG_PRESS ||
                settings.activationGesture == ActivationGesture.BOTH

        if (showFloating) {
            ensureFloatingBubble(settings)
        } else {
            removeFloatingBubble()
        }

        if (showNavPill) {
            ensureNavBarLongPressHandle()
        } else {
            removeNavBarLongPressHandle()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureFloatingBubble(settings: AppSettings) {
        val sizePx = dp(52)
        val existing = floatingView
        if (existing != null) {
            existing.alpha = settings.floatingOpacity
            floatingParams?.let { params ->
                params.gravity = Gravity.TOP or if (settings.floatingSide == FloatingSide.LEFT) {
                    Gravity.START
                } else {
                    Gravity.END
                }
                safeUpdateLayout(existing, params)
            }
            return
        }

        val bubble = ImageView(this).apply {
            contentDescription = getString(R.string.app_name)
            setImageResource(R.drawable.ic_tile_cercle)
            setColorFilter(Color.WHITE)
            val pad = dp(13)
            setPadding(pad, pad, pad, pad)
            alpha = settings.floatingOpacity
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(
                    Color.parseColor("#2563EB"),
                    Color.parseColor("#06B6D4")
                )
                orientation = GradientDrawable.Orientation.TL_BR
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
        }

        val params = buildFloatingButtonLayoutParams(
            sizePx = sizePx,
            side = settings.floatingSide,
            screenHeightPx = screenHeight(),
            horizontalMarginPx = dp(10)
        )

        var initialY = 0
        var initialTouchY = 0f
        var moved = false

        bubble.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dy) > dp(6)) moved = true
                    params.y = (initialY + dy).coerceIn(dp(64), screenHeight() - dp(120))
                    safeUpdateLayout(bubble, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        captureAndLaunchOverlay()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(bubble, params)
            floatingView = bubble
            floatingParams = params
        } catch (_: Exception) {
            // Window attachment rejected gracefully
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureNavBarLongPressHandle() {
        if (navPillView != null) return

        val handle = View(this).apply {
            contentDescription = "Maintenir pour activer Cercle"
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#3322D3EE"))
            }
        }

        val detector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onLongPress(e: MotionEvent) {
                    captureAndLaunchOverlay()
                }
            }
        )

        handle.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }

        val params = buildNavHandleLayoutParams(
            widthPx = dp(136),
            heightPx = dp(22),
            bottomMarginPx = dp(4)
        )

        try {
            windowManager.addView(handle, params)
            navPillView = handle
            navPillParams = params
        } catch (_: Exception) {
            // Ignore gracefully
        }
    }

    private fun removeFloatingBubble() {
        floatingView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatingView = null
        floatingParams = null
    }

    private fun removeNavBarLongPressHandle() {
        navPillView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        navPillView = null
        navPillParams = null
    }

    private fun teardownOverlays() {
        removeFloatingBubble()
        removeNavBarLongPressHandle()
    }

    private fun collectScreenTextElements(): List<ScreenTextElement> {
        val result = mutableListOf<ScreenTextElement>()
        val root = rootInActiveWindow ?: return result
        val seen = HashSet<String>()
        val screenW = screenWidth().coerceAtLeast(1).toFloat()
        val screenH = screenHeight().coerceAtLeast(1).toFloat()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || result.size >= 80) return
            val label = (node.text?.toString() ?: node.contentDescription?.toString())
                ?.trim()
                .orEmpty()
            if (label.length in 2..120 && node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 24 && rect.height() > 16) {
                    val key = "$label@${rect.left},${rect.top}"
                    if (seen.add(key)) {
                        result.add(
                            ScreenTextElement(
                                id = "node_${result.size}",
                                text = label,
                                bounds = RectF(
                                    (rect.left / screenW).coerceIn(0f, 1f),
                                    (rect.top / screenH).coerceIn(0f, 1f),
                                    (rect.right / screenW).coerceIn(0f, 1f),
                                    (rect.bottom / screenH).coerceIn(0f, 1f)
                                ),
                                isNormalized = true
                            )
                        )
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                traverse(child, depth + 1)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("DEPRECATION")
                    child.recycle()
                }
            }
        }

        traverse(root, 0)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            root.recycle()
        }
        return result
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString().ifBlank { "Écran actif" }
        } catch (_: Exception) {
            "Écran actif"
        }
    }

    private fun performHapticPulse() {
        if (!currentSettings.hapticFeedbackEnabled) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(28L)
            }
        } catch (_: Exception) {
        }
    }

    private fun safeUpdateLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun screenWidth(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.width()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1)
        }

    private fun screenHeight(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.getRealMetrics(dm)
            dm.heightPixels.coerceAtLeast(1)
        }

    companion object {
        val isRunning = ScreenCaptureStore.isServiceRunning

        internal fun buildFloatingButtonLayoutParams(
            sizePx: Int,
            side: FloatingSide,
            screenHeightPx: Int,
            horizontalMarginPx: Int
        ): WindowManager.LayoutParams = WindowManager.LayoutParams().apply {
            width = sizePx
            height = sizePx
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.TOP or if (side == FloatingSide.LEFT) {
                Gravity.START
            } else {
                Gravity.END
            }
            x = horizontalMarginPx
            y = (screenHeightPx / 2 - sizePx).coerceAtLeast(0)
        }

        internal fun buildNavHandleLayoutParams(
            widthPx: Int,
            heightPx: Int,
            bottomMarginPx: Int
        ): WindowManager.LayoutParams = WindowManager.LayoutParams().apply {
            width = widthPx
            height = heightPx
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = bottomMarginPx
        }
    }
}
