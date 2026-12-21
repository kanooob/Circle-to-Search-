package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.ExternalBrowser
import com.example.data.model.ImageSearchEngine
import com.example.data.preferences.SettingsRepository
import com.example.service.CercleAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object BrowserLauncher {

    fun isPackageInstalled(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return true
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun openUrl(
        context: Context,
        url: String,
        preferredBrowser: ExternalBrowser
    ) {
        val safeUrl = if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "https://$url"
        }
        val uri = Uri.parse(safeUrl)
        val pkg = preferredBrowser.packageName

        if (!pkg.isNullOrBlank() && isPackageInstalled(context, pkg)) {
            val targeted = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(targeted)
                return
            } catch (_: Exception) {
                // Fall back to default browser below
            }
        } else if (!pkg.isNullOrBlank()) {
            Toast.makeText(
                context,
                context.getString(R.string.panel_no_browser_fallback),
                Toast.LENGTH_SHORT
            ).show()
        }

        val generic = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(generic)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Aucun navigateur compatible trouvé",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun copyText(context: Context, text: String) {
        if (text.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Cercle", text))
        Toast.makeText(context, context.getString(R.string.panel_copied_toast), Toast.LENGTH_SHORT).show()
    }

    fun shareImageToEngine(
        context: Context,
        imagePath: String,
        engine: ImageSearchEngine
    ) {
        val file = File(imagePath)
        if (!file.exists()) {
            Toast.makeText(context, "Image temporaire introuvable", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        // Direct handoff to Google Lens if installed and selected
        if (engine.targetPackage != null && isPackageInstalled(context, engine.targetPackage)) {
            sendIntent.setPackage(engine.targetPackage)
            try {
                context.startActivity(sendIntent)
                return
            } catch (_: Exception) {
                sendIntent.setPackage(null)
            }
        }

        val chooser = Intent.createChooser(
            sendIntent,
            "Envoyer l’image vers ${engine.displayName}"
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Impossible de partager l’image", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Impossible d’ouvrir les réglages d’accessibilité", Toast.LENGTH_SHORT).show()
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (CercleAccessibilityService.isRunning.value) return true
        val expectedComponent = "${context.packageName}/${CercleAccessibilityService::class.java.name}"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = splitter.next()
            if (component.equals(expectedComponent, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    suspend fun saveCroppedBitmap(
        context: Context,
        source: Bitmap,
        normalizedRect: RectF,
        viewportWidth: Float = 0f,
        viewportHeight: Float = 0f
    ): String? = withContext(Dispatchers.IO) {
        try {
            val bw = source.width.toFloat()
            val bh = source.height.toFloat()
            val leftPx: Int
            val topPx: Int
            val rightPx: Int
            val bottomPx: Int

            if (viewportWidth > 0f && viewportHeight > 0f && bw > 0f && bh > 0f) {
                val scale = maxOf(viewportWidth / bw, viewportHeight / bh)
                val offsetX = (viewportWidth - bw * scale) / 2f
                val offsetY = (viewportHeight - bh * scale) / 2f
                leftPx = (((normalizedRect.left * viewportWidth) - offsetX) / scale).toInt().coerceIn(0, source.width - 1)
                topPx = (((normalizedRect.top * viewportHeight) - offsetY) / scale).toInt().coerceIn(0, source.height - 1)
                rightPx = (((normalizedRect.right * viewportWidth) - offsetX) / scale).toInt().coerceIn(1, source.width)
                bottomPx = (((normalizedRect.bottom * viewportHeight) - offsetY) / scale).toInt().coerceIn(1, source.height)
            } else {
                leftPx = (normalizedRect.left.coerceIn(0f, 1f) * source.width).toInt()
                topPx = (normalizedRect.top.coerceIn(0f, 1f) * source.height).toInt()
                rightPx = (normalizedRect.right.coerceIn(0f, 1f) * source.width).toInt()
                bottomPx = (normalizedRect.bottom.coerceIn(0f, 1f) * source.height).toInt()
            }

            val left = leftPx.coerceIn(0, (source.width - 1).coerceAtLeast(0))
            val top = topPx.coerceIn(0, (source.height - 1).coerceAtLeast(0))
            val width = (rightPx - left).coerceAtLeast(32).coerceAtMost(source.width - left)
            val height = (bottomPx - top).coerceAtLeast(32).coerceAtMost(source.height - top)
            if (width <= 0 || height <= 0) return@withContext null

            val cropped = Bitmap.createBitmap(source, left, top, width, height)
            val dir = File(context.cacheDir, SettingsRepository.CAPTURES_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()

            // Keep cache tidy (max 8 recent temp captures)
            dir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(7)
                ?.forEach { it.delete() }

            val outFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 94, fos)
            }
            if (cropped !== source) {
                cropped.recycle()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun getFileProviderUri(context: Context, imagePath: String): Uri? {
        val file = File(imagePath)
        if (!file.exists()) return null
        return try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveUriToTempCapture(context: Context, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream)
                }
            } catch (_: Exception) {
                null
            }
        }
}
